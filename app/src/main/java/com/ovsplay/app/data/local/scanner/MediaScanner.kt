package com.ovsplay.app.data.local.scanner

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.ovsplay.app.core.permissions.MediaPermissionStatus
import com.ovsplay.app.domain.model.AudioItem
import com.ovsplay.app.domain.model.DuplicateConfidence
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.MediaScanResult
import com.ovsplay.app.domain.model.MediaSourceInfo
import com.ovsplay.app.domain.model.SafFolderStatus
import com.ovsplay.app.domain.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Incremental local media scanner for MediaStore and SAF custom folder trees.
 * All I/O, metadata extraction, and partial SHA-256 hashing run strictly on Dispatchers.IO.
 */
class MediaScanner(private val context: Context) {

    private data class CacheStamp(
        val id: String,
        val dateModifiedSec: Long,
        val sizeBytes: Long
    )

    private data class CachedVideoEntry(
        val stamp: CacheStamp,
        val item: VideoItem,
        val partialSha256: String?
    )

    private data class CachedAudioEntry(
        val stamp: CacheStamp,
        val item: AudioItem,
        val partialSha256: String?
    )

    private data class SafProbeResult(
        val status: SafFolderStatus,
        val rootDocumentId: String?
    )

    private data class SafMediaMetadata(
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val bitrate: Long?,
        val title: String?,
        val artist: String?,
        val album: String?
    )

    private data class CanonicalMediaKey(
        val normalizedRelativePath: String,
        val normalizedDisplayName: String,
        val sizeBytes: Long
    )

    private val cacheMutex = Mutex()
    private val videoCache = LinkedHashMap<String, CachedVideoEntry>()
    private val audioCache = LinkedHashMap<String, CachedAudioEntry>()

    suspend fun scan(
        permissionStatus: MediaPermissionStatus,
        safTreeUris: Set<String>
    ): MediaScanResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val seenVideoIds = HashSet<String>()
        val seenAudioIds = HashSet<String>()

        val scannedVideos = ArrayList<VideoItem>()
        val scannedAudios = ArrayList<AudioItem>()
        val safStatuses = ArrayList<SafFolderStatus>()

        if (permissionStatus.canReadVideos) {
            scanMediaStoreVideos(resolver, seenVideoIds, scannedVideos)
        }

        if (permissionStatus.canReadAudio) {
            scanMediaStoreAudios(resolver, seenAudioIds, scannedAudios)
        }

        val mediaStoreDedupKeys = buildMediaStoreDedupKeys(scannedVideos, scannedAudios)

        for (treeUriString in safTreeUris) {
            val probe = probeSafTree(resolver, treeUriString)
            safStatuses.add(probe.status)
            if (probe.status.isAccessible && probe.rootDocumentId != null) {
                scanSafTree(
                    resolver = resolver,
                    treeUri = Uri.parse(treeUriString),
                    treeDisplayName = probe.status.displayName,
                    rootDocId = probe.rootDocumentId,
                    mediaStoreDedupKeys = mediaStoreDedupKeys,
                    seenVideoIds = seenVideoIds,
                    seenAudioIds = seenAudioIds,
                    outVideos = scannedVideos,
                    outAudios = scannedAudios
                )
            }
        }

        // Stale-entry reconciliation: purge deleted, moved, or inaccessible entries immediately.
        cacheMutex.withLock {
            videoCache.keys.retainAll(seenVideoIds)
            audioCache.keys.retainAll(seenAudioIds)
        }

        val videosWithDuplicates = detectVideoDuplicates(resolver, scannedVideos)
        val audiosWithDuplicates = detectAudioDuplicates(resolver, scannedAudios)

        MediaScanResult(
            videos = videosWithDuplicates,
            audios = audiosWithDuplicates,
            safStatuses = safStatuses,
            scannedAtMs = System.currentTimeMillis()
        )
    }

    private suspend fun scanMediaStoreVideos(
        resolver: ContentResolver,
        seenIds: MutableSet<String>,
        outVideos: MutableList<VideoItem>
    ) {
        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.BUCKET_ID)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.MediaColumns.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
                add(MediaStore.MediaColumns.VOLUME_NAME)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.BITRATE)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"

        runCatching {
            resolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val addedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                val modCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1
                val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BITRATE)
                } else -1

                while (cursor.moveToNext()) {
                    val msId = cursor.getLong(idCol)
                    val id = "ms_video_$msId"
                    seenIds.add(id)

                    val sizeBytes = cursor.getLongOrDefault(sizeCol, 0L)
                    val dateModifiedSec = cursor.getLongOrDefault(modCol, 0L)
                    val displayName = cursor.getStringOrNull(nameCol)
                        ?: cursor.getStringOrNull(titleCol)
                        ?: "Video_$msId"

                    val stamp = CacheStamp(id, dateModifiedSec, sizeBytes)
                    val cached = cacheMutex.withLock { videoCache[id] }
                    if (cached != null && cached.stamp == stamp && cached.item.displayName == displayName) {
                        outVideos.add(cached.item)
                        continue
                    }

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        msId
                    )
                    val title = deriveTitleFromDisplayName(
                        displayName = displayName,
                        fallbackTitle = cursor.getStringOrNull(titleCol)
                    )
                    val mimeType = cursor.getStringOrNull(mimeCol)
                    val durationMs = cursor.getLongOrDefault(durCol, 0L).coerceAtLeast(0L)
                    val dateAddedSec = cursor.getLongOrDefault(addedCol, 0L)
                    val width = cursor.getIntOrDefault(widthCol, 0)
                    val height = cursor.getIntOrDefault(heightCol, 0)
                    val bitrate = cursor.getLongOrNull(bitrateCol)?.takeIf { it > 0L }
                    val bucketId = cursor.getStringOrNull(bucketIdCol)
                    val bucketName = cursor.getStringOrNull(bucketNameCol)

                    val volumeName = cursor.getStringOrNull(volumeCol)
                    val rawDataPath = cursor.getStringOrNull(dataCol)
                    val directFilePath = rawDataPath?.takeIf { path ->
                        path.isNotBlank() && runCatching { File(path).canRead() }.getOrDefault(false)
                    }
                    val rawRelPath = cursor.getStringOrNull(relPathCol)
                        ?: rawDataPath?.let { File(it).parent }

                    val folderName = bucketName?.takeIf { it.isNotBlank() }
                        ?: rawRelPath?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                        ?: "Device Videos"
                    val folderKey = "ms_folder_${bucketId ?: folderName}"

                    val sourceInfo = MediaSourceInfo.fromMediaStore(
                        uri = contentUri,
                        volumeName = volumeName,
                        relativePath = rawRelPath,
                        bucketDisplayName = bucketName
                    )

                    val item = VideoItem(
                        id = id,
                        mediaStoreId = msId,
                        contentUri = contentUri,
                        title = title,
                        displayName = displayName,
                        mimeType = mimeType,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                        dateAddedSec = dateAddedSec,
                        dateModifiedSec = dateModifiedSec,
                        width = width,
                        height = height,
                        bitrate = bitrate,
                        folderName = folderName,
                        folderKey = folderKey,
                        directFilePath = directFilePath,
                        sourceInfo = sourceInfo,
                        partialSha256 = if (cached?.stamp == stamp) cached.partialSha256 else null
                    )

                    cacheMutex.withLock {
                        videoCache[id] = CachedVideoEntry(
                            stamp = stamp,
                            item = item,
                            partialSha256 = item.partialSha256
                        )
                    }
                    outVideos.add(item)
                }
            }
        }
    }

    private suspend fun scanMediaStoreAudios(
        resolver: ContentResolver,
        seenIds: MutableSet<String>,
        outAudios: MutableList<AudioItem>
    ) {
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            @Suppress("DEPRECATION")
            add(MediaStore.MediaColumns.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.BUCKET_ID)
                add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                add(MediaStore.MediaColumns.RELATIVE_PATH)
                add(MediaStore.MediaColumns.VOLUME_NAME)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.SIZE} > 0"
        val sortOrder = "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"

        runCatching {
            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val modCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val bucketIdCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_ID)
                } else -1
                val bucketNameCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1
                val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)

                while (cursor.moveToNext()) {
                    val msId = cursor.getLong(idCol)
                    val id = "ms_audio_$msId"
                    seenIds.add(id)

                    val sizeBytes = cursor.getLongOrDefault(sizeCol, 0L)
                    val dateModifiedSec = cursor.getLongOrDefault(modCol, 0L)
                    val displayName = cursor.getStringOrNull(nameCol)
                        ?: cursor.getStringOrNull(titleCol)
                        ?: "Audio_$msId"

                    val stamp = CacheStamp(id, dateModifiedSec, sizeBytes)
                    val cached = cacheMutex.withLock { audioCache[id] }
                    if (cached != null && cached.stamp == stamp && cached.item.displayName == displayName) {
                        outAudios.add(cached.item)
                        continue
                    }

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        msId
                    )
                    val title = deriveTitleFromDisplayName(
                        displayName = displayName,
                        fallbackTitle = cursor.getStringOrNull(titleCol)
                    )
                    val artist = cursor.getStringOrNull(artistCol)
                        ?.takeUnless { it.equals("<unknown>", ignoreCase = true) }
                    val album = cursor.getStringOrNull(albumCol)
                        ?.takeUnless { it.equals("<unknown>", ignoreCase = true) }
                    val mimeType = cursor.getStringOrNull(mimeCol)
                    val durationMs = cursor.getLongOrDefault(durCol, 0L).coerceAtLeast(0L)
                    val dateAddedSec = cursor.getLongOrDefault(addedCol, 0L)

                    val bucketId = cursor.getStringOrNull(bucketIdCol)
                    val bucketName = cursor.getStringOrNull(bucketNameCol)
                    val volumeName = cursor.getStringOrNull(volumeCol)
                    val rawDataPath = cursor.getStringOrNull(dataCol)
                    val directFilePath = rawDataPath?.takeIf { path ->
                        path.isNotBlank() && runCatching { File(path).canRead() }.getOrDefault(false)
                    }
                    val rawRelPath = cursor.getStringOrNull(relPathCol)
                        ?: rawDataPath?.let { File(it).parent }

                    val folderName = bucketName?.takeIf { it.isNotBlank() }
                        ?: rawRelPath?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                        ?: "Device Audio"
                    val folderKey = "ms_folder_${bucketId ?: folderName}"

                    val sourceInfo = MediaSourceInfo.fromMediaStore(
                        uri = contentUri,
                        volumeName = volumeName,
                        relativePath = rawRelPath,
                        bucketDisplayName = bucketName
                    )

                    val item = AudioItem(
                        id = id,
                        mediaStoreId = msId,
                        contentUri = contentUri,
                        title = title,
                        displayName = displayName,
                        artist = artist,
                        album = album,
                        mimeType = mimeType,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                        dateAddedSec = dateAddedSec,
                        dateModifiedSec = dateModifiedSec,
                        folderName = folderName,
                        folderKey = folderKey,
                        directFilePath = directFilePath,
                        sourceInfo = sourceInfo,
                        partialSha256 = if (cached?.stamp == stamp) cached.partialSha256 else null
                    )

                    cacheMutex.withLock {
                        audioCache[id] = CachedAudioEntry(
                            stamp = stamp,
                            item = item,
                            partialSha256 = item.partialSha256
                        )
                    }
                    outAudios.add(item)
                }
            }
        }
    }

    private fun probeSafTree(resolver: ContentResolver, treeUriString: String): SafProbeResult {
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull()
            ?: return SafProbeResult(
                SafFolderStatus(treeUriString, "Invalid Folder", false, "Malformed folder URI"),
                null
            )

        val fallbackName = treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() } ?: "SAF Folder"

        val hasPersistedPermission = resolver.persistedUriPermissions.any { perm ->
            perm.uri == treeUri && perm.isReadPermission
        }
        if (!hasPersistedPermission) {
            return SafProbeResult(
                SafFolderStatus(treeUriString, fallbackName, false, "Folder permission revoked"),
                null
            )
        }

        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            var resolvedName = fallbackName
            var found = false

            resolver.query(
                rootDocUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    found = true
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    resolvedName = cursor.getStringOrNull(nameIdx) ?: fallbackName
                }
            }

            if (found) {
                SafProbeResult(
                    SafFolderStatus(treeUriString, resolvedName, true, null),
                    rootDocId
                )
            } else {
                SafProbeResult(
                    SafFolderStatus(treeUriString, fallbackName, false, "Folder unavailable or moved"),
                    null
                )
            }
        } catch (se: SecurityException) {
            SafProbeResult(
                SafFolderStatus(treeUriString, fallbackName, false, "Access permission lost"),
                null
            )
        } catch (e: Exception) {
            SafProbeResult(
                SafFolderStatus(treeUriString, fallbackName, false, e.message ?: "Folder inaccessible"),
                null
            )
        }
    }

    private suspend fun scanSafTree(
        resolver: ContentResolver,
        treeUri: Uri,
        treeDisplayName: String,
        rootDocId: String,
        mediaStoreDedupKeys: Set<CanonicalMediaKey>,
        seenVideoIds: MutableSet<String>,
        seenAudioIds: MutableSet<String>,
        outVideos: MutableList<VideoItem>,
        outAudios: MutableList<AudioItem>
    ) {
        val visitedDirs = HashSet<String>()
        val queue = ArrayDeque<Pair<String, String>>() // (documentId, relativeSubPath)
        queue.add(rootDocId to "")

        val childProjection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        while (queue.isNotEmpty()) {
            val (currentDocId, relSubPath) = queue.removeFirst()
            if (!visitedDirs.add(currentDocId)) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
            runCatching {
                resolver.query(childrenUri, childProjection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val docId = cursor.getStringOrNull(idCol) ?: continue
                        val displayName = cursor.getStringOrNull(nameCol) ?: continue
                        val mimeType = cursor.getStringOrNull(mimeCol) ?: continue

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val nextPath = if (relSubPath.isEmpty()) displayName else "$relSubPath/$displayName"
                            queue.add(docId to nextPath)
                            continue
                        }

                        val isVideo = mimeType.startsWith("video/")
                        val isAudio = mimeType.startsWith("audio/")
                        if (!isVideo && !isAudio) continue

                        val sizeBytes = cursor.getLongOrDefault(sizeCol, 0L).coerceAtLeast(0L)
                        if (isAlreadyIndexedInMediaStore(
                                docId = docId,
                                treeDisplayName = treeDisplayName,
                                relSubPath = relSubPath,
                                displayName = displayName,
                                sizeBytes = sizeBytes,
                                mediaStoreDedupKeys = mediaStoreDedupKeys
                            )
                        ) {
                            continue
                        }

                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val dateModifiedSec = (cursor.getLongOrDefault(modCol, 0L) / 1000L).coerceAtLeast(0L)
                        val folderKey = "saf_folder_$treeUri"

                        if (isVideo) {
                            val id = "saf_video_$docUri"
                            seenVideoIds.add(id)
                            val stamp = CacheStamp(id, dateModifiedSec, sizeBytes)
                            val cached = cacheMutex.withLock { videoCache[id] }
                            if (cached != null && cached.stamp == stamp && cached.item.displayName == displayName) {
                                outVideos.add(cached.item)
                                continue
                            }

                            val meta = if (cached != null && cached.stamp == stamp) {
                                SafMediaMetadata(
                                    durationMs = cached.item.durationMs,
                                    width = cached.item.width,
                                    height = cached.item.height,
                                    bitrate = cached.item.bitrate,
                                    title = cached.item.title,
                                    artist = null,
                                    album = null
                                )
                            } else {
                                extractSafMetadata(docUri)
                            }

                            val sourceInfo = MediaSourceInfo.fromSafTree(
                                docUri = docUri,
                                treeUri = treeUri,
                                treeDisplayName = treeDisplayName,
                                relativeSubPath = relSubPath
                            )

                            val item = VideoItem(
                                id = id,
                                mediaStoreId = null,
                                contentUri = docUri,
                                title = deriveTitleFromDisplayName(
                                    displayName = displayName,
                                    fallbackTitle = meta.title
                                ),
                                displayName = displayName,
                                mimeType = mimeType,
                                durationMs = meta.durationMs,
                                sizeBytes = sizeBytes,
                                dateAddedSec = dateModifiedSec,
                                dateModifiedSec = dateModifiedSec,
                                width = meta.width,
                                height = meta.height,
                                bitrate = meta.bitrate,
                                folderName = treeDisplayName,
                                folderKey = folderKey,
                                sourceInfo = sourceInfo,
                                partialSha256 = if (cached?.stamp == stamp) cached.partialSha256 else null
                            )

                            cacheMutex.withLock {
                                videoCache[id] = CachedVideoEntry(
                                    stamp = stamp,
                                    item = item,
                                    partialSha256 = item.partialSha256
                                )
                            }
                            outVideos.add(item)
                        } else {
                            val id = "saf_audio_$docUri"
                            seenAudioIds.add(id)
                            val stamp = CacheStamp(id, dateModifiedSec, sizeBytes)
                            val cached = cacheMutex.withLock { audioCache[id] }
                            if (cached != null && cached.stamp == stamp && cached.item.displayName == displayName) {
                                outAudios.add(cached.item)
                                continue
                            }

                            val meta = if (cached != null && cached.stamp == stamp) {
                                SafMediaMetadata(
                                    durationMs = cached.item.durationMs,
                                    width = 0,
                                    height = 0,
                                    bitrate = null,
                                    title = cached.item.title,
                                    artist = cached.item.artist,
                                    album = cached.item.album
                                )
                            } else {
                                extractSafMetadata(docUri)
                            }

                            val sourceInfo = MediaSourceInfo.fromSafTree(
                                docUri = docUri,
                                treeUri = treeUri,
                                treeDisplayName = treeDisplayName,
                                relativeSubPath = relSubPath
                            )

                            val item = AudioItem(
                                id = id,
                                mediaStoreId = null,
                                contentUri = docUri,
                                title = deriveTitleFromDisplayName(
                                    displayName = displayName,
                                    fallbackTitle = meta.title
                                ),
                                displayName = displayName,
                                artist = meta.artist,
                                album = meta.album,
                                mimeType = mimeType,
                                durationMs = meta.durationMs,
                                sizeBytes = sizeBytes,
                                dateAddedSec = dateModifiedSec,
                                dateModifiedSec = dateModifiedSec,
                                folderName = treeDisplayName,
                                folderKey = folderKey,
                                sourceInfo = sourceInfo,
                                partialSha256 = if (cached?.stamp == stamp) cached.partialSha256 else null
                            )

                            cacheMutex.withLock {
                                audioCache[id] = CachedAudioEntry(
                                    stamp = stamp,
                                    item = item,
                                    partialSha256 = item.partialSha256
                                )
                            }
                            outAudios.add(item)
                        }
                    }
                }
            }
        }
    }

    private fun buildMediaStoreDedupKeys(
        videos: List<VideoItem>,
        audios: List<AudioItem>
    ): Set<CanonicalMediaKey> {
        val keys = HashSet<CanonicalMediaKey>(videos.size + audios.size)
        for (video in videos) {
            keys.add(
                CanonicalMediaKey(
                    normalizedRelativePath = normalizeRelativePath(
                        video.sourceInfo.relativePath ?: video.folderName
                    ),
                    normalizedDisplayName = video.displayName.trim().lowercase(),
                    sizeBytes = video.sizeBytes
                )
            )
        }
        for (audio in audios) {
            keys.add(
                CanonicalMediaKey(
                    normalizedRelativePath = normalizeRelativePath(
                        audio.sourceInfo.relativePath ?: audio.folderName
                    ),
                    normalizedDisplayName = audio.displayName.trim().lowercase(),
                    sizeBytes = audio.sizeBytes
                )
            )
        }
        return keys
    }

    private fun isAlreadyIndexedInMediaStore(
        docId: String,
        treeDisplayName: String,
        relSubPath: String,
        displayName: String,
        sizeBytes: Long,
        mediaStoreDedupKeys: Set<CanonicalMediaKey>
    ): Boolean {
        if (mediaStoreDedupKeys.isEmpty()) return false
        val normalizedName = displayName.trim().lowercase()

        // 1. Canonical path extracted from SAF documentId (e.g. "primary:TEST/Sub/file.mp4").
        val docRelativeParent = docId.substringAfter(':', "")
            .takeIf { it.isNotBlank() }
            ?.let { pathPart ->
                if (pathPart.contains('/')) pathPart.substringBeforeLast('/') else ""
            }
        if (docRelativeParent != null) {
            val docKey = CanonicalMediaKey(
                normalizedRelativePath = normalizeRelativePath(docRelativeParent),
                normalizedDisplayName = normalizedName,
                sizeBytes = sizeBytes
            )
            if (docKey in mediaStoreDedupKeys) return true
        }

        // 2. Fallback relative path combining tree display name and relative subfolder path.
        val combinedTreePath = if (relSubPath.isBlank()) {
            treeDisplayName
        } else {
            "$treeDisplayName/$relSubPath"
        }
        val treeKey = CanonicalMediaKey(
            normalizedRelativePath = normalizeRelativePath(combinedTreePath),
            normalizedDisplayName = normalizedName,
            sizeBytes = sizeBytes
        )
        return treeKey in mediaStoreDedupKeys
    }

    private fun normalizeRelativePath(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var cleaned = raw.trim().replace('\\', '/')
        // Strip pre-Q DATA storage prefixes like /storage/emulated/0/ or /storage/1234-5678/
        cleaned = cleaned
            .replace(Regex("^/storage/emulated/\\d+/?", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^/storage/[^/]+/?", RegexOption.IGNORE_CASE), "")
        return cleaned
            .replace(Regex("/+"), "/")
            .trim('/')
            .lowercase()
    }

    private fun deriveTitleFromDisplayName(displayName: String, fallbackTitle: String?): String {
        val cleanName = displayName.trim()
        if (cleanName.isNotEmpty()) {
            val withoutExt = cleanName.substringBeforeLast('.').trim()
            return if (withoutExt.isNotEmpty()) withoutExt else cleanName
        }
        return fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled"
    }

    private fun extractSafMetadata(uri: Uri): SafMediaMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull()?.takeIf { it > 0L }
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            SafMediaMetadata(durationMs, width, height, bitrate, title, artist, album)
        } catch (_: Exception) {
            SafMediaMetadata(0L, 0, 0, null, null, null, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun detectVideoDuplicates(
        resolver: ContentResolver,
        videos: List<VideoItem>
    ): List<VideoItem> {
        val results = detectDuplicatesGeneric(
            items = videos,
            idOf = { it.id },
            sizeOf = { it.sizeBytes },
            durationOf = { it.durationMs },
            uriOf = { it.contentUri },
            cachedHashOf = { it.partialSha256 },
            resolver = resolver,
            onHashComputed = { item, hash ->
                cacheMutex.withLock {
                    videoCache[item.id]?.let { entry ->
                        videoCache[item.id] = entry.copy(
                            item = entry.item.copy(partialSha256 = hash),
                            partialSha256 = hash
                        )
                    }
                }
            }
        )
        return videos.map { item ->
            val dup = results[item.id]
            item.copy(
                partialSha256 = dup?.hash ?: item.partialSha256,
                duplicateConfidence = dup?.confidence,
                duplicateGroupKey = dup?.groupKey
            )
        }
    }

    private suspend fun detectAudioDuplicates(
        resolver: ContentResolver,
        audios: List<AudioItem>
    ): List<AudioItem> {
        val results = detectDuplicatesGeneric(
            items = audios,
            idOf = { it.id },
            sizeOf = { it.sizeBytes },
            durationOf = { it.durationMs },
            uriOf = { it.contentUri },
            cachedHashOf = { it.partialSha256 },
            resolver = resolver,
            onHashComputed = { item, hash ->
                cacheMutex.withLock {
                    audioCache[item.id]?.let { entry ->
                        audioCache[item.id] = entry.copy(
                            item = entry.item.copy(partialSha256 = hash),
                            partialSha256 = hash
                        )
                    }
                }
            }
        )
        return audios.map { item ->
            val dup = results[item.id]
            item.copy(
                partialSha256 = dup?.hash ?: item.partialSha256,
                duplicateConfidence = dup?.confidence,
                duplicateGroupKey = dup?.groupKey
            )
        }
    }

    private data class DuplicateOutcome(
        val hash: String?,
        val confidence: DuplicateConfidence?,
        val groupKey: String?
    )

    /**
     * Two-stage duplicate detection:
     * Stage 1: Group by identical sizeBytes (> 0) and durationMs within ±500ms.
     * Stage 2: Compute partial SHA-256 (first, middle, last 64KB chunks) on Dispatchers.IO for candidates only.
     */
    private suspend fun <T> detectDuplicatesGeneric(
        items: List<T>,
        idOf: (T) -> String,
        sizeOf: (T) -> Long,
        durationOf: (T) -> Long,
        uriOf: (T) -> Uri,
        cachedHashOf: (T) -> String?,
        resolver: ContentResolver,
        onHashComputed: suspend (T, String) -> Unit
    ): Map<String, DuplicateOutcome> {
        if (items.size < 2) return emptyMap()

        // Stage 1: identical sizeBytes & durationMs within ±500ms
        val stage1Candidates = ArrayList<T>()
        val bySize = items.filter { sizeOf(it) > 0L }.groupBy(sizeOf)
        for ((_, group) in bySize) {
            if (group.size < 2) continue
            val sorted = group.sortedBy(durationOf)
            for (i in sorted.indices) {
                val dur = durationOf(sorted[i])
                val matchesPrev = i > 0 && abs(dur - durationOf(sorted[i - 1])) <= DURATION_TOLERANCE_MS
                val matchesNext = i < sorted.lastIndex && abs(durationOf(sorted[i + 1]) - dur) <= DURATION_TOLERANCE_MS
                if (matchesPrev || matchesNext) {
                    stage1Candidates.add(sorted[i])
                }
            }
        }

        if (stage1Candidates.isEmpty()) return emptyMap()

        // Stage 2: partial SHA-256 for Stage 1 candidates only
        val hashedItems = ArrayList<Pair<T, String?>>(stage1Candidates.size)
        for (candidate in stage1Candidates) {
            val existingHash = cachedHashOf(candidate)?.takeIf { it.isNotBlank() }
            val hash = existingHash ?: computePartialSha256(resolver, uriOf(candidate), sizeOf(candidate))
                ?.takeIf { it.isNotBlank() }
                ?.also { onHashComputed(candidate, it) }
            hashedItems.add(candidate to hash)
        }

        val hashGroups = hashedItems
            .filter { !it.second.isNullOrBlank() }
            .groupBy { sizeOf(it.first) to it.second!! }

        val outcomes = HashMap<String, DuplicateOutcome>(hashedItems.size)
        for ((item, hash) in hashedItems) {
            val id = idOf(item)
            if (hash.isNullOrBlank()) {
                // Strict requirement: if hashing fails or returns null/empty, never mark as duplicate.
                outcomes[id] = DuplicateOutcome(hash = null, confidence = null, groupKey = null)
                continue
            }
            val group = hashGroups[sizeOf(item) to hash].orEmpty()
            if (group.size >= 2) {
                outcomes[id] = DuplicateOutcome(
                    hash = hash,
                    confidence = DuplicateConfidence.LIKELY_DUPLICATE,
                    groupKey = "dup_${sizeOf(item)}_${hash.take(12)}"
                )
            } else {
                // Hash mismatch rules out duplication while preserving the computed hash in cache.
                outcomes[id] = DuplicateOutcome(hash = hash, confidence = null, groupKey = null)
            }
        }

        return outcomes
    }

    private fun computePartialSha256(
        resolver: ContentResolver,
        uri: Uri,
        knownSizeBytes: Long
    ): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val chunkSize = CHUNK_SIZE_BYTES
            var bytesHashed = 0L

            val fdSucceeded = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    val actualLength = afd.length.takeIf { it > 0L } ?: knownSizeBytes
                    if (actualLength <= 0L) return@use false

                    FileInputStream(afd.fileDescriptor).use { fis ->
                        val channel = fis.channel
                        val buffer = ByteBuffer.allocate(chunkSize)

                        if (actualLength <= chunkSize * 3L) {
                            channel.position(0L)
                            while (true) {
                                buffer.clear()
                                val read = channel.read(buffer)
                                if (read <= 0) break
                                buffer.flip()
                                digest.update(buffer)
                                bytesHashed += read
                            }
                        } else {
                            val offsets = longArrayOf(
                                0L,
                                (actualLength / 2L) - (chunkSize / 2L),
                                actualLength - chunkSize
                            )
                            for (offset in offsets) {
                                channel.position(offset.coerceAtLeast(0L))
                                bytesHashed += readUpTo(channel, buffer, digest, chunkSize)
                            }
                        }
                    }
                    bytesHashed > 0L
                } ?: false
            }.getOrDefault(false)

            if (!fdSucceeded) {
                digest.reset()
                bytesHashed = 0L
                // Fallback for non-seekable document providers
                resolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(8192)
                    if (knownSizeBytes <= chunkSize * 3L || knownSizeBytes <= 0L) {
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            digest.update(buf, 0, read)
                            bytesHashed += read
                        }
                    } else {
                        val offsets = longArrayOf(
                            0L,
                            (knownSizeBytes / 2L) - (chunkSize / 2L),
                            knownSizeBytes - chunkSize
                        )
                        var currentPos = 0L
                        for (targetOffset in offsets) {
                            val toSkip = (targetOffset - currentPos).coerceAtLeast(0L)
                            if (toSkip > 0L) {
                                currentPos += skipFully(input, toSkip)
                            }
                            var remaining = chunkSize
                            while (remaining > 0) {
                                val read = input.read(buf, 0, minOf(buf.size, remaining))
                                if (read <= 0) break
                                digest.update(buf, 0, read)
                                remaining -= read
                                currentPos += read
                                bytesHashed += read
                            }
                        }
                    }
                } ?: return null
            }

            if (bytesHashed <= 0L) return null
            digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        } catch (_: Exception) {
            null
        }
    }

    private fun readUpTo(
        channel: java.nio.channels.FileChannel,
        buffer: ByteBuffer,
        digest: MessageDigest,
        maxBytes: Int
    ): Long {
        var remaining = maxBytes
        var totalRead = 0L
        while (remaining > 0) {
            buffer.clear()
            if (remaining < buffer.capacity()) {
                buffer.limit(remaining)
            }
            val read = channel.read(buffer)
            if (read <= 0) break
            buffer.flip()
            digest.update(buffer)
            remaining -= read
            totalRead += read
        }
        return totalRead
    }

    private fun skipFully(input: java.io.InputStream, bytesToSkip: Long): Long {
        var remaining = bytesToSkip
        val skipScratch = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(skipScratch, 0, minOf(skipScratch.size.toLong(), remaining).toInt())
                if (read <= 0) break
                remaining -= read
            }
        }
        return bytesToSkip - remaining
    }

    private fun Cursor.getStringOrNull(colIndex: Int): String? {
        if (colIndex < 0 || isNull(colIndex)) return null
        return getString(colIndex)
    }

    private fun Cursor.getLongOrDefault(colIndex: Int, default: Long): Long {
        if (colIndex < 0 || isNull(colIndex)) return default
        return getLong(colIndex)
    }

    private fun Cursor.getLongOrNull(colIndex: Int): Long? {
        if (colIndex < 0 || isNull(colIndex)) return null
        return getLong(colIndex)
    }

    private fun Cursor.getIntOrDefault(colIndex: Int, default: Int): Int {
        if (colIndex < 0 || isNull(colIndex)) return default
        return getInt(colIndex)
    }

    companion object {
        private const val CHUNK_SIZE_BYTES = 64 * 1024
        private const val DURATION_TOLERANCE_MS = 500L
    }
}
