package com.ovsplay.app.playback.model

import android.net.Uri
import com.ovsplay.app.domain.model.AudioItem
import com.ovsplay.app.domain.model.FolderGroup
import com.ovsplay.app.domain.model.MediaSourceInfo
import com.ovsplay.app.domain.model.VideoItem

data class PlaybackQueueItem(
    val id: String,
    val contentUri: Uri,
    val title: String,
    val displayName: String,
    val mimeType: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val bitrate: Long? = null,
    val isAudioOnly: Boolean,
    val artist: String? = null,
    val album: String? = null,
    val directFilePath: String? = null,
    val sourceInfo: MediaSourceInfo,
    val isPrivate: Boolean = false
)

/**
 * Playable media item plus its active queue context.
 */
data class PlaybackMedia(
    val uri: Uri,
    val title: String,
    val displayName: String,
    val mimeType: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val bitrate: Long? = null,
    val isAudioOnly: Boolean,
    val artist: String? = null,
    val album: String? = null,
    val directFilePath: String? = null,
    val sourceInfo: MediaSourceInfo,
    val queueIndex: Int,
    val queueList: List<PlaybackQueueItem>,
    val isPrivate: Boolean = false
) {
    fun withSelectedIndex(index: Int): PlaybackMedia {
        val target = queueList[index]
        return PlaybackMedia(
            uri = target.contentUri,
            title = target.title,
            displayName = target.displayName,
            mimeType = target.mimeType,
            durationMs = target.durationMs,
            sizeBytes = target.sizeBytes,
            width = target.width,
            height = target.height,
            bitrate = target.bitrate,
            isAudioOnly = target.isAudioOnly,
            artist = target.artist,
            album = target.album,
            directFilePath = target.directFilePath,
            sourceInfo = target.sourceInfo,
            queueIndex = index,
            queueList = queueList,
            isPrivate = target.isPrivate || isPrivate
        )
    }

    companion object {
        fun fromVideos(
            videos: List<VideoItem>,
            selectedId: String,
            isPrivate: Boolean = false
        ): PlaybackMedia? {
            if (videos.isEmpty()) return null
            val queue = videos.map { it.toQueueItem(isPrivate = isPrivate) }
            val index = queue.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
            val first = queue[index]
            return PlaybackMedia(
                uri = first.contentUri,
                title = first.title,
                displayName = first.displayName,
                mimeType = first.mimeType,
                durationMs = first.durationMs,
                sizeBytes = first.sizeBytes,
                width = first.width,
                height = first.height,
                bitrate = first.bitrate,
                isAudioOnly = false,
                directFilePath = first.directFilePath,
                sourceInfo = first.sourceInfo,
                queueIndex = index,
                queueList = queue,
                isPrivate = isPrivate
            )
        }

        fun fromAudios(
            audios: List<AudioItem>,
            selectedId: String,
            isPrivate: Boolean = false
        ): PlaybackMedia? {
            if (audios.isEmpty()) return null
            val queue = audios.map { it.toQueueItem(isPrivate = isPrivate) }
            val index = queue.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
            val first = queue[index]
            return PlaybackMedia(
                uri = first.contentUri,
                title = first.title,
                displayName = first.displayName,
                mimeType = first.mimeType,
                durationMs = first.durationMs,
                sizeBytes = first.sizeBytes,
                width = 0,
                height = 0,
                isAudioOnly = true,
                artist = first.artist,
                album = first.album,
                directFilePath = first.directFilePath,
                sourceInfo = first.sourceInfo,
                queueIndex = index,
                queueList = queue,
                isPrivate = isPrivate
            )
        }

        fun fromFolder(
            folder: FolderGroup,
            selectedId: String,
            isPrivate: Boolean = false
        ): PlaybackMedia? {
            val queue = buildList {
                folder.videos.forEach { add(it.toQueueItem(isPrivate = isPrivate)) }
                folder.audios.forEach { add(it.toQueueItem(isPrivate = isPrivate)) }
            }
            if (queue.isEmpty()) return null
            val index = queue.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
            val item = queue[index]
            return PlaybackMedia(
                uri = item.contentUri,
                title = item.title,
                displayName = item.displayName,
                mimeType = item.mimeType,
                durationMs = item.durationMs,
                sizeBytes = item.sizeBytes,
                width = item.width,
                height = item.height,
                bitrate = item.bitrate,
                isAudioOnly = item.isAudioOnly,
                artist = item.artist,
                album = item.album,
                directFilePath = item.directFilePath,
                sourceInfo = item.sourceInfo,
                queueIndex = index,
                queueList = queue,
                isPrivate = isPrivate
            )
        }

        fun VideoItem.toQueueItem(isPrivate: Boolean = false) = PlaybackQueueItem(
            id = id,
            contentUri = contentUri,
            title = title,
            displayName = displayName,
            mimeType = mimeType,
            durationMs = durationMs,
            sizeBytes = sizeBytes,
            width = width,
            height = height,
            bitrate = bitrate,
            isAudioOnly = false,
            directFilePath = directFilePath,
            sourceInfo = sourceInfo,
            isPrivate = isPrivate
        )

        private fun AudioItem.toQueueItem(isPrivate: Boolean = false) = toPlaybackQueueItem(isPrivate)
    }
}

fun VideoItem.toPlaybackQueueItem(isPrivate: Boolean = false) = PlaybackQueueItem(
    id = id,
    contentUri = contentUri,
    title = title,
    displayName = displayName,
    mimeType = mimeType,
    durationMs = durationMs,
    sizeBytes = sizeBytes,
    width = width,
    height = height,
    bitrate = bitrate,
    isAudioOnly = false,
    directFilePath = directFilePath,
    sourceInfo = sourceInfo,
    isPrivate = isPrivate
)

fun AudioItem.toPlaybackQueueItem(isPrivate: Boolean = false) = PlaybackQueueItem(
    id = id,
    contentUri = contentUri,
    title = title,
    displayName = displayName,
    mimeType = mimeType,
    durationMs = durationMs,
    sizeBytes = sizeBytes,
    width = 0,
    height = 0,
    isAudioOnly = true,
    artist = artist,
    album = album,
    directFilePath = directFilePath,
    sourceInfo = sourceInfo,
    isPrivate = isPrivate
)
