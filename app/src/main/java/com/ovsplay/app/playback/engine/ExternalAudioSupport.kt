package com.ovsplay.app.playback.engine

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.media3.common.MimeTypes

data class ExternalAudioTrackEntry(
    val uri: Uri,
    val label: String,
    val mimeType: String?,
    val durationMs: Long = 0L
)

sealed interface ExternalAudioValidationResult {
    data class Valid(
        val displayName: String,
        val mimeType: String?
    ) : ExternalAudioValidationResult

    data class Invalid(
        val reason: String
    ) : ExternalAudioValidationResult
}

object ExternalAudioSupport {
    const val MAX_PERSISTED_AUDIO_URIS = 64
    const val EXTERNAL_AUDIO_MEDIA_ID = "ovs_external_audio"

    val SUPPORTED_EXTENSIONS: Set<String> = setOf(
        "mp3", "m4a", "aac", "ac3", "eac3", "dts", "flac", "ogg", "wav", "opus"
    )

    fun extractExtension(nameOrPath: String?): String? {
        if (nameOrPath.isNullOrBlank()) return null
        val clean = nameOrPath.substringAfterLast('/').substringBefore('?').substringBefore('#')
        val dotIdx = clean.lastIndexOf('.')
        if (dotIdx < 0 || dotIdx == clean.lastIndex) return null
        return clean.substring(dotIdx + 1).lowercase()
    }

    fun isSupportedExtension(nameOrPath: String?): Boolean {
        val ext = extractExtension(nameOrPath) ?: return false
        return ext in SUPPORTED_EXTENSIONS
    }

    fun guessMimeTypeFromExtension(ext: String?): String? = when (ext?.lowercase()) {
        "mp3" -> MimeTypes.AUDIO_MPEG
        "m4a" -> MimeTypes.AUDIO_MP4
        "aac" -> MimeTypes.AUDIO_AAC
        "ac3" -> MimeTypes.AUDIO_AC3
        "eac3" -> MimeTypes.AUDIO_E_AC3
        "dts" -> MimeTypes.AUDIO_DTS
        "flac" -> MimeTypes.AUDIO_FLAC
        "ogg" -> MimeTypes.AUDIO_OGG
        "opus" -> MimeTypes.AUDIO_OPUS
        "wav" -> MimeTypes.AUDIO_WAV
        else -> null
    }

    fun hasSupportedAudioHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF

        // ID3v2 tag (MP3/AAC)
        if (b0 == 0x49 && b1 == 0x44 && b2 == 0x33) return true
        // fLaC
        if (b0 == 0x66 && b1 == 0x4C && b2 == 0x61 && b3 == 0x43) return true
        // OggS (Ogg / Opus)
        if (b0 == 0x4F && b1 == 0x67 && b2 == 0x67 && b3 == 0x53) return true
        // RIFF....WAVE
        if (bytes.size >= 12 &&
            b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
            (bytes[8].toInt() and 0xFF) == 0x57 &&
            (bytes[9].toInt() and 0xFF) == 0x41 &&
            (bytes[10].toInt() and 0xFF) == 0x56 &&
            (bytes[11].toInt() and 0xFF) == 0x45
        ) return true
        // AC-3 / E-AC-3 syncword 0x0B77
        if (b0 == 0x0B && b1 == 0x77) return true
        // DTS syncwords (big-endian / little-endian 16-bit & 14-bit)
        if ((b0 == 0x7F && b1 == 0xFE && b2 == 0x80 && b3 == 0x01) ||
            (b0 == 0xFE && b1 == 0x7F && b2 == 0x01 && b3 == 0x80) ||
            (b0 == 0x1F && b1 == 0xFF && b2 == 0xE8 && b3 == 0x00) ||
            (b0 == 0xFF && b1 == 0x1F && b2 == 0x00 && b3 == 0xE8)
        ) return true
        // M4A / MP4 ISO BMFF 'ftyp' box at offset 4 (only accept if not video-only; caller checks ext/mime too)
        if (bytes.size >= 8 &&
            (bytes[4].toInt() and 0xFF) == 0x66 &&
            (bytes[5].toInt() and 0xFF) == 0x74 &&
            (bytes[6].toInt() and 0xFF) == 0x79 &&
            (bytes[7].toInt() and 0xFF) == 0x70
        ) return true
        // ADTS AAC or MPEG audio frame sync (0xFFFx or 0xFFEx)
        if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) return true

        return false
    }

    fun resolveDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    fun resolveAudioDurationMs(context: Context, uri: Uri): Long {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L)
                    ?: 0L
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrDefault(0L)
    }

    fun isUriReadable(context: Context, uri: Uri): Boolean {
        return isUriReadable(context.contentResolver, uri)
    }

    fun isUriReadable(contentResolver: ContentResolver, uri: Uri): Boolean {
        return runCatching {
            contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun validateExternalAudioUri(context: Context, uri: Uri): ExternalAudioValidationResult {
        if (!isUriReadable(context, uri)) {
            return ExternalAudioValidationResult.Invalid("Cannot read selected audio file.")
        }
        val displayName = resolveDisplayName(context, uri) ?: "External Audio"
        val ext = extractExtension(displayName) ?: extractExtension(uri.lastPathSegment)
        if (ext != null && ext in SUPPORTED_EXTENSIONS) {
            return ExternalAudioValidationResult.Valid(
                displayName = displayName,
                mimeType = guessMimeTypeFromExtension(ext)
            )
        }

        val resolverMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val headerBytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(16)
                val read = stream.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }
        }.getOrNull() ?: ByteArray(0)

        val isSupportedByHeader = hasSupportedAudioHeader(headerBytes)
        val isExplicitNonAudioMime = resolverMime != null &&
            resolverMime != "application/octet-stream" &&
            !resolverMime.startsWith("audio/")

        if (isSupportedByHeader && !isExplicitNonAudioMime) {
            return ExternalAudioValidationResult.Valid(
                displayName = displayName,
                mimeType = resolverMime?.takeIf { it.startsWith("audio/") }
            )
        }

        if (resolverMime != null && resolverMime.startsWith("audio/")) {
            return ExternalAudioValidationResult.Valid(
                displayName = displayName,
                mimeType = resolverMime
            )
        }

        return ExternalAudioValidationResult.Invalid(
            "Unsupported audio format. Supported: .mp3, .m4a, .aac, .ac3, .eac3, .dts, .flac, .ogg, .wav, .opus"
        )
    }

    fun takePersistableReadPermission(context: Context, uri: Uri): Boolean {
        return runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            true
        }.getOrDefault(false)
    }

    /**
     * Computes which oldest external audio URIs should be released so total persisted URIs
     * stay within [maxPersisted], returning `(retainedNewestFirst, urisToRelease)`.
     */
    fun planPersistedUriPruning(
        existingNewestFirst: List<String>,
        newUri: String,
        totalPersistedCount: Int,
        protectedUris: Set<String> = emptySet(),
        maxPersisted: Int = MAX_PERSISTED_AUDIO_URIS
    ): Pair<List<String>, List<String>> {
        val deduped = listOf(newUri) + existingNewestFirst.filterNot { it == newUri }
        val nonProtected = deduped.filterNot { it in protectedUris }
        val overflowByTotal = (totalPersistedCount - maxPersisted).coerceAtLeast(0)
        val overflowByList = (nonProtected.size - maxPersisted).coerceAtLeast(0)
        val releaseCount = maxOf(overflowByTotal, overflowByList).coerceAtMost((nonProtected.size - 1).coerceAtLeast(0))
        if (releaseCount <= 0) {
            return deduped to emptyList()
        }
        val toRelease = nonProtected.takeLast(releaseCount)
        val releaseSet = toRelease.toSet()
        val retained = deduped.filterNot { it in releaseSet }
        return retained to toRelease
    }

    fun releasePersistableReadPermissions(context: Context, uris: List<String>) {
        uris.forEach { raw ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(raw),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }
}
