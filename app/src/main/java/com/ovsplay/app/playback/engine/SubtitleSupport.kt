package com.ovsplay.app.playback.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue

sealed interface ExternalSubtitleValidationResult {
    data class Valid(
        val displayName: String,
        val mimeType: String
    ) : ExternalSubtitleValidationResult

    data class Invalid(
        val reason: String
    ) : ExternalSubtitleValidationResult
}

object ExternalSubtitleSupport {
    val SUPPORTED_EXTENSIONS: Set<String> = setOf("srt", "ass", "ssa", "vtt")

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
        "srt" -> MimeTypes.APPLICATION_SUBRIP
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "vtt" -> MimeTypes.TEXT_VTT
        else -> null
    }

    fun detectSubtitleMimeFromHeader(sampleText: String): String? {
        val normalized = sampleText.removePrefix("\uFEFF").trimStart()
        if (normalized.isEmpty()) return null
        if (normalized.startsWith("WEBVTT", ignoreCase = true)) {
            return MimeTypes.TEXT_VTT
        }
        if (normalized.contains("[Script Info]", ignoreCase = true) ||
            normalized.contains("Dialogue:", ignoreCase = true)
        ) {
            return MimeTypes.TEXT_SSA
        }
        if (SRT_ARROW_REGEX.containsMatchIn(normalized)) {
            return MimeTypes.APPLICATION_SUBRIP
        }
        return null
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

    fun isUriReadable(context: Context, uri: Uri): Boolean {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun validateExternalSubtitleUri(context: Context, uri: Uri): ExternalSubtitleValidationResult {
        if (!isUriReadable(context, uri)) {
            return ExternalSubtitleValidationResult.Invalid("Cannot read selected subtitle file.")
        }
        val displayName = resolveDisplayName(context, uri) ?: "External Subtitle"
        val ext = extractExtension(displayName) ?: extractExtension(uri.lastPathSegment)
        val mimeByExt = guessMimeTypeFromExtension(ext)
        if (mimeByExt != null) {
            return ExternalSubtitleValidationResult.Valid(
                displayName = displayName,
                mimeType = mimeByExt
            )
        }

        val headerText = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(1024)
                val read = stream.read(buf)
                if (read > 0) String(buf, 0, read, Charsets.UTF_8) else ""
            }
        }.getOrNull().orEmpty()

        val mimeByHeader = detectSubtitleMimeFromHeader(headerText)
        if (mimeByHeader != null) {
            return ExternalSubtitleValidationResult.Valid(
                displayName = displayName,
                mimeType = mimeByHeader
            )
        }

        return ExternalSubtitleValidationResult.Invalid(
            "Unsupported subtitle format. Supported: .srt, .ass, .ssa, .vtt"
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

    private val SRT_ARROW_REGEX = Regex("""\d{1,2}:\d{2}:\d{2}[,.]\d{3}\s*-->\s*\d{1,2}:\d{2}:\d{2}[,.]\d{3}""")
}

data class ShiftedCueWindow(
    val startTimeUs: Long,
    val endTimeUs: Long
)

data class TimedSubtitleCue(
    val startTimeUs: Long,
    val endTimeUs: Long,
    val cue: Cue
)

/**
 * Cue-level presentation timestamp shifter (-10.0s to +10.0s in 100ms steps).
 * Clamps negative shifted start times safely to >= 0us while preserving valid spanning cues
 * and discarding cues whose shifted end time is <= 0us.
 */
object SubtitleCueSyncEngine {
    const val MIN_DELAY_MS = -10_000L
    const val MAX_DELAY_MS = 10_000L
    const val STEP_MS = 100L

    fun clampDelayMs(delayMs: Long): Long = delayMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)

    fun shiftCueWindow(
        startTimeUs: Long,
        endTimeUs: Long,
        delayMs: Long
    ): ShiftedCueWindow? {
        if (endTimeUs <= startTimeUs) return null
        val offsetUs = clampDelayMs(delayMs) * 1_000L
        val shiftedStart = startTimeUs + offsetUs
        val shiftedEnd = endTimeUs + offsetUs
        if (shiftedEnd <= 0L) return null
        val clampedStart = shiftedStart.coerceAtLeast(0L)
        if (shiftedEnd <= clampedStart) return null
        return ShiftedCueWindow(
            startTimeUs = clampedStart,
            endTimeUs = shiftedEnd
        )
    }

    fun activeCuesAt(
        cues: List<TimedSubtitleCue>,
        positionUs: Long,
        delayMs: Long
    ): List<Cue> {
        val pos = positionUs.coerceAtLeast(0L)
        if (cues.isEmpty()) return emptyList()
        return buildList {
            for (entry in cues) {
                val window = shiftCueWindow(entry.startTimeUs, entry.endTimeUs, delayMs) ?: continue
                if (pos >= window.startTimeUs && pos < window.endTimeUs) {
                    add(entry.cue)
                }
            }
        }
    }
}

data class SubtitleAppearanceOverrides(
    val fontScale: Float? = null,
    val textColorArgb: Long? = null,
    val backgroundOpacity: Float? = null,
    val bottomMarginDp: Int? = null
)

data class ResolvedSubtitleAppearance(
    val fontScale: Float,
    val useNativeTextColor: Boolean,
    val textColorArgb: Long,
    val backgroundOpacity: Float,
    val bottomMarginDp: Int?
)

fun resolveSubtitleAppearance(
    overrides: SubtitleAppearanceOverrides,
    defaultFontScale: Float = 1.0f,
    defaultTextColorArgb: Long = 0xFFFFFFFFL,
    defaultBackgroundOpacity: Float = 0f
): ResolvedSubtitleAppearance {
    return ResolvedSubtitleAppearance(
        fontScale = (overrides.fontScale ?: defaultFontScale).coerceIn(0.75f, 2.0f),
        useNativeTextColor = overrides.textColorArgb == null,
        textColorArgb = overrides.textColorArgb ?: defaultTextColorArgb,
        backgroundOpacity = (overrides.backgroundOpacity ?: defaultBackgroundOpacity).coerceIn(0f, 1f),
        bottomMarginDp = overrides.bottomMarginDp?.coerceIn(0, 120)
    )
}
