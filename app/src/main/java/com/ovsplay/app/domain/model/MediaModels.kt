package com.ovsplay.app.domain.model

import android.net.Uri

enum class MediaOrigin {
    MEDIA_STORE,
    SAF_TREE
}

enum class MediaKind {
    VIDEO,
    AUDIO
}

/**
 * Duplicate confidence levels:
 * - EXACT_CANDIDATE: Stage 1 match on identical sizeBytes and durationMs (±500ms).
 * - LIKELY_DUPLICATE: Stage 2 partial SHA-256 content hash match (first/middle/last 64KB chunks).
 */
enum class DuplicateConfidence {
    EXACT_CANDIDATE,
    LIKELY_DUPLICATE
}

/**
 * Factual provenance metadata derived strictly from actual URI, volumeName, relativePath,
 * bucketDisplayName, or SAF tree URI. Never guesses or fabricates storage paths.
 */
data class MediaSourceInfo(
    val origin: MediaOrigin,
    val uriString: String,
    val authority: String?,
    val volumeName: String?,
    val relativePath: String?,
    val bucketDisplayName: String?,
    val safTreeUri: String?,
    val displayLocation: String
) {
    companion object {
        fun fromMediaStore(
            uri: Uri,
            volumeName: String?,
            relativePath: String?,
            bucketDisplayName: String?
        ): MediaSourceInfo {
            val cleanRelPath = relativePath?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
            val cleanVolume = volumeName?.trim()?.takeIf { it.isNotEmpty() }
            val cleanBucket = bucketDisplayName?.trim()?.takeIf { it.isNotEmpty() }

            val location = buildString {
                if (cleanVolume != null) {
                    append(cleanVolume)
                    append(" • ")
                }
                when {
                    cleanRelPath != null -> append(cleanRelPath)
                    cleanBucket != null -> append(cleanBucket)
                    else -> append("MediaStore")
                }
            }

            return MediaSourceInfo(
                origin = MediaOrigin.MEDIA_STORE,
                uriString = uri.toString(),
                authority = uri.authority,
                volumeName = cleanVolume,
                relativePath = cleanRelPath,
                bucketDisplayName = cleanBucket,
                safTreeUri = null,
                displayLocation = location
            )
        }

        fun fromSafTree(
            docUri: Uri,
            treeUri: Uri,
            treeDisplayName: String,
            relativeSubPath: String?
        ): MediaSourceInfo {
            val cleanSubPath = relativeSubPath?.trim()?.trim('/')?.takeIf { it.isNotEmpty() }
            val location = if (cleanSubPath != null) {
                "SAF • $treeDisplayName/$cleanSubPath"
            } else {
                "SAF • $treeDisplayName"
            }

            return MediaSourceInfo(
                origin = MediaOrigin.SAF_TREE,
                uriString = docUri.toString(),
                authority = docUri.authority,
                volumeName = null,
                relativePath = cleanSubPath,
                bucketDisplayName = treeDisplayName,
                safTreeUri = treeUri.toString(),
                displayLocation = location
            )
        }
    }
}

data class VideoItem(
    val id: String,
    val mediaStoreId: Long?,
    val contentUri: Uri,
    val title: String,
    val displayName: String,
    val mimeType: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val width: Int,
    val height: Int,
    val bitrate: Long? = null,
    val folderName: String,
    val folderKey: String,
    val directFilePath: String? = null,
    val sourceInfo: MediaSourceInfo,
    val partialSha256: String? = null,
    val duplicateConfidence: DuplicateConfidence? = null,
    val duplicateGroupKey: String? = null
) {
    val isDuplicate: Boolean
        get() = duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE
}

data class AudioItem(
    val id: String,
    val mediaStoreId: Long?,
    val contentUri: Uri,
    val title: String,
    val displayName: String,
    val artist: String?,
    val album: String?,
    val mimeType: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val folderName: String,
    val folderKey: String,
    val directFilePath: String? = null,
    val sourceInfo: MediaSourceInfo,
    val partialSha256: String? = null,
    val duplicateConfidence: DuplicateConfidence? = null,
    val duplicateGroupKey: String? = null
) {
    val isDuplicate: Boolean
        get() = duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE
}

data class FolderGroup(
    val folderKey: String,
    val name: String,
    val origin: MediaOrigin,
    val relativePath: String?,
    val safTreeUri: String?,
    val videoCount: Int,
    val audioCount: Int,
    val totalSizeBytes: Long,
    val latestModifiedSec: Long,
    val isSafUnavailable: Boolean = false,
    val safErrorReason: String? = null,
    val videos: List<VideoItem> = emptyList(),
    val audios: List<AudioItem> = emptyList()
) {
    val totalItemCount: Int get() = videoCount + audioCount
}

enum class FolderMediaFilter(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    AUDIO("Audio")
}

fun filterFoldersByMediaType(
    folders: List<FolderGroup>,
    filter: FolderMediaFilter
): List<FolderGroup> = when (filter) {
    FolderMediaFilter.ALL -> folders
    FolderMediaFilter.VIDEOS -> folders.filter { it.videoCount > 0 || it.isSafUnavailable }
    FolderMediaFilter.AUDIO -> folders.filter { it.audioCount > 0 || it.isSafUnavailable }
}

fun formatFolderDisambiguationPath(folder: FolderGroup): String {
    val cleaned = folder.relativePath
        ?.trim('/')
        ?.takeIf { it.isNotBlank() }
    if (cleaned != null) return cleaned
    return if (folder.origin == MediaOrigin.SAF_TREE) "SAF Storage" else "Internal Storage"
}

fun disambiguateFolderSubtitles(folders: List<FolderGroup>): Map<String, String?> {
    val nameCounts = folders.groupingBy { it.name.lowercase() }.eachCount()
    return folders.associate { folder ->
        val isDuplicateName = (nameCounts[folder.name.lowercase()] ?: 0) > 1
        folder.folderKey to if (isDuplicateName) formatFolderDisambiguationPath(folder) else null
    }
}

data class SafFolderStatus(
    val treeUri: String,
    val displayName: String,
    val isAccessible: Boolean,
    val errorReason: String? = null
)

enum class SortField(val label: String) {
    DATE("Date"),
    NAME("Name"),
    DURATION("Duration"),
    SIZE("Size")
}

enum class SortDirection(val label: String) {
    DESCENDING("Descending"),
    ASCENDING("Ascending")
}

data class SortConfig(
    val field: SortField = SortField.DATE,
    val direction: SortDirection = SortDirection.DESCENDING
)

data class MediaScanResult(
    val videos: List<VideoItem>,
    val audios: List<AudioItem>,
    val safStatuses: List<SafFolderStatus>,
    val scannedAtMs: Long
)
