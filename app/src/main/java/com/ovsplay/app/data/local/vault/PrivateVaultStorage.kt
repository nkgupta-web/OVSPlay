package com.ovsplay.app.data.local.vault

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.MediaSourceInfo
import com.ovsplay.app.domain.model.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class VaultEntry(
    val vaultId: String,
    val vaultFileName: String,
    val vaultFilePath: String,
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
    val originalUriString: String,
    val originalOrigin: MediaOrigin,
    val originalRelativePath: String?,
    val originalFolderName: String,
    val originalFolderKey: String,
    val originalDirectPath: String?,
    val vaultFolderKey: String? = null,
    val vaultFolderName: String? = null,
    val addedAtMs: Long
) {
    fun toVideoItem(): VideoItem {
        val file = File(vaultFilePath)
        val uri = Uri.fromFile(file)
        val sourceInfo = MediaSourceInfo(
            origin = originalOrigin,
            uriString = uri.toString(),
            authority = "ovsplay.vault",
            volumeName = "Private Vault",
            relativePath = originalRelativePath,
            bucketDisplayName = vaultFolderName ?: "Private Vault",
            safTreeUri = null,
            displayLocation = "Private Vault"
        )
        return VideoItem(
            id = "vault_$vaultId",
            mediaStoreId = null,
            contentUri = uri,
            title = title,
            displayName = displayName,
            mimeType = mimeType,
            durationMs = durationMs,
            sizeBytes = file.takeIf { it.exists() }?.length() ?: sizeBytes,
            dateAddedSec = dateAddedSec,
            dateModifiedSec = dateModifiedSec,
            width = width,
            height = height,
            bitrate = bitrate,
            folderName = vaultFolderName ?: "Private Vault",
            folderKey = vaultFolderKey ?: "vault_root",
            directFilePath = vaultFilePath,
            sourceInfo = sourceInfo
        )
    }
}

data class VaultTransferProgress(
    val title: String,
    val fileName: String,
    val bytesProcessed: Long,
    val totalBytes: Long,
    val currentIndex: Int = 1,
    val totalCount: Int = 1
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) {
            (bytesProcessed.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Manages true app-private storage under `${context.filesDir}/vault/`.
 * Files stored here are invisible to MediaStore, Gallery, and external file managers.
 */
class PrivateVaultStorage(private val context: Context) {

    private val vaultDir: File
        get() = File(context.filesDir, VAULT_DIR_NAME).apply { mkdirs() }

    private val indexFile: File
        get() = File(vaultDir, INDEX_FILE_NAME)

    private val indexMutex = Mutex()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var hasLoadedInitial = false
    private val _entries = MutableStateFlow<List<VaultEntry>>(emptyList())
    val entries: StateFlow<List<VaultEntry>> = _entries.asStateFlow()

    private val initialLoadJob: Job = ioScope.launch {
        indexMutex.withLock {
            if (!hasLoadedInitial) {
                _entries.value = loadEntriesSync()
                hasLoadedInitial = true
            }
        }
    }

    private fun ensureLoadedLocked() {
        if (!hasLoadedInitial) {
            _entries.value = loadEntriesSync()
            hasLoadedInitial = true
        }
    }

    private fun loadEntriesSync(): List<VaultEntry> {
        val idx = File(File(context.filesDir, VAULT_DIR_NAME), INDEX_FILE_NAME)
        if (!idx.exists()) return emptyList()
        return runCatching {
            val raw = idx.readText()
            if (raw.isBlank()) return emptyList()
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val path = obj.optString("vaultFilePath", "")
                    if (path.isBlank() || !File(path).exists()) continue
                    add(
                        VaultEntry(
                            vaultId = obj.optString("vaultId"),
                            vaultFileName = obj.optString("vaultFileName"),
                            vaultFilePath = path,
                            title = obj.optString("title"),
                            displayName = obj.optString("displayName"),
                            mimeType = obj.optString("mimeType").takeIf { it.isNotBlank() },
                            durationMs = obj.optLong("durationMs", 0L),
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            dateAddedSec = obj.optLong("dateAddedSec", 0L),
                            dateModifiedSec = obj.optLong("dateModifiedSec", 0L),
                            width = obj.optInt("width", 0),
                            height = obj.optInt("height", 0),
                            bitrate = obj.optLong("bitrate", -1L).takeIf { it > 0L },
                            originalUriString = obj.optString("originalUriString"),
                            originalOrigin = runCatching {
                                MediaOrigin.valueOf(obj.optString("originalOrigin", MediaOrigin.MEDIA_STORE.name))
                            }.getOrDefault(MediaOrigin.MEDIA_STORE),
                            originalRelativePath = obj.optString("originalRelativePath").takeIf { it.isNotBlank() },
                            originalFolderName = obj.optString("originalFolderName", "Movies"),
                            originalFolderKey = obj.optString("originalFolderKey", ""),
                            originalDirectPath = obj.optString("originalDirectPath").takeIf { it.isNotBlank() },
                            vaultFolderKey = obj.optString("vaultFolderKey").takeIf { it.isNotBlank() },
                            vaultFolderName = obj.optString("vaultFolderName").takeIf { it.isNotBlank() },
                            addedAtMs = obj.optLong("addedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistEntriesSync(list: List<VaultEntry>) {
        val array = JSONArray()
        list.forEach { entry ->
            val obj = JSONObject().apply {
                put("vaultId", entry.vaultId)
                put("vaultFileName", entry.vaultFileName)
                put("vaultFilePath", entry.vaultFilePath)
                put("title", entry.title)
                put("displayName", entry.displayName)
                put("mimeType", entry.mimeType ?: "")
                put("durationMs", entry.durationMs)
                put("sizeBytes", entry.sizeBytes)
                put("dateAddedSec", entry.dateAddedSec)
                put("dateModifiedSec", entry.dateModifiedSec)
                put("width", entry.width)
                put("height", entry.height)
                put("bitrate", entry.bitrate ?: -1L)
                put("originalUriString", entry.originalUriString)
                put("originalOrigin", entry.originalOrigin.name)
                put("originalRelativePath", entry.originalRelativePath ?: "")
                put("originalFolderName", entry.originalFolderName)
                put("originalFolderKey", entry.originalFolderKey)
                put("originalDirectPath", entry.originalDirectPath ?: "")
                put("vaultFolderKey", entry.vaultFolderKey ?: "")
                put("vaultFolderName", entry.vaultFolderName ?: "")
                put("addedAtMs", entry.addedAtMs)
            }
            array.put(obj)
        }
        val tmpFile = File(vaultDir, "$INDEX_FILE_NAME.tmp")
        tmpFile.writeText(array.toString())
        if (!tmpFile.renameTo(indexFile)) {
            indexFile.writeText(array.toString())
            tmpFile.delete()
        }
    }

    suspend fun checkAvailableInternalSpace(requiredBytes: Long): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stat = StatFs(context.filesDir.path)
                val availableBytes = stat.availableBytes
                if (availableBytes < requiredBytes + STORAGE_SAFETY_BUFFER_BYTES) {
                    throw IllegalStateException("Not enough internal storage space")
                }
            }
        }

    suspend fun stageCopyVideosToVault(
        videos: List<VideoItem>,
        vaultFolderKey: String?,
        vaultFolderName: String?,
        onProgress: (VaultTransferProgress) -> Unit
    ): Result<List<VaultEntry>> = withContext(Dispatchers.IO) {
        if (videos.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No videos selected."))
        }
        val totalBatchBytes = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val spaceCheck = checkAvailableInternalSpace(totalBatchBytes)
        if (spaceCheck.isFailure) {
            return@withContext Result.failure(
                spaceCheck.exceptionOrNull() ?: IllegalStateException("Not enough internal storage space")
            )
        }

        val stagedEntries = mutableListOf<VaultEntry>()
        var cumulativeCopied = 0L

        try {
            videos.forEachIndexed { idx, video ->
                val uuid = UUID.randomUUID().toString()
                val safeName = sanitizeFileName(video.displayName)
                val vaultFileName = "${uuid}_$safeName"
                val destFile = File(vaultDir, vaultFileName)
                val expectedSize = resolveExpectedSourceSize(video)

                onProgress(
                    VaultTransferProgress(
                        title = "Moving to Private Vault...",
                        fileName = video.displayName,
                        bytesProcessed = cumulativeCopied,
                        totalBytes = totalBatchBytes.coerceAtLeast(expectedSize),
                        currentIndex = idx + 1,
                        totalCount = videos.size
                    )
                )

                val copiedThisFile = copyVideoToFile(video, destFile) { bytesSoFar ->
                    onProgress(
                        VaultTransferProgress(
                            title = "Moving to Private Vault...",
                            fileName = video.displayName,
                            bytesProcessed = cumulativeCopied + bytesSoFar,
                            totalBytes = totalBatchBytes.coerceAtLeast(expectedSize),
                            currentIndex = idx + 1,
                            totalCount = videos.size
                        )
                    )
                }

                val sizeVerified = destFile.exists() && if (expectedSize > 0L) {
                    destFile.length() == expectedSize
                } else {
                    destFile.length() > 0L && destFile.length() == copiedThisFile
                }

                if (!sizeVerified) {
                    destFile.delete()
                    throw IllegalStateException("Copy verification failed for ${video.displayName}")
                }

                cumulativeCopied += destFile.length()
                stagedEntries.add(
                    VaultEntry(
                        vaultId = uuid,
                        vaultFileName = vaultFileName,
                        vaultFilePath = destFile.absolutePath,
                        title = video.title,
                        displayName = video.displayName,
                        mimeType = video.mimeType,
                        durationMs = video.durationMs,
                        sizeBytes = destFile.length(),
                        dateAddedSec = video.dateAddedSec,
                        dateModifiedSec = video.dateModifiedSec,
                        width = video.width,
                        height = video.height,
                        bitrate = video.bitrate,
                        originalUriString = video.contentUri.toString(),
                        originalOrigin = video.sourceInfo.origin,
                        originalRelativePath = video.sourceInfo.relativePath,
                        originalFolderName = video.folderName,
                        originalFolderKey = video.folderKey,
                        originalDirectPath = video.directFilePath,
                        vaultFolderKey = vaultFolderKey,
                        vaultFolderName = vaultFolderName,
                        addedAtMs = System.currentTimeMillis()
                    )
                )
            }
            Result.success(stagedEntries)
        } catch (t: Throwable) {
            stagedEntries.forEach { runCatching { File(it.vaultFilePath).delete() } }
            Result.failure(t)
        }
    }

    suspend fun commitStagedEntries(newEntries: List<VaultEntry>) {
        if (newEntries.isEmpty()) return
        withContext(Dispatchers.IO) {
            indexMutex.withLock {
                ensureLoadedLocked()
                val updated = _entries.value + newEntries
                persistEntriesSync(updated)
                _entries.value = updated
            }
        }
    }

    suspend fun discardStagedFiles(stagedEntries: List<VaultEntry>) {
        withContext(Dispatchers.IO) {
            stagedEntries.forEach { entry ->
                runCatching { File(entry.vaultFilePath).delete() }
            }
        }
    }

    suspend fun restoreEntryToPublic(
        entry: VaultEntry,
        onProgress: (VaultTransferProgress) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val vaultFile = File(entry.vaultFilePath)
        if (!vaultFile.exists()) {
            removeEntryFromIndex(entry.vaultId)
            return@withContext Result.failure(IllegalStateException("Vaulted file is missing on disk."))
        }

        val expectedSize = vaultFile.length()
        val restoreResult = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            restoreViaMediaStoreQPlus(entry, vaultFile, expectedSize, onProgress)
        } else {
            restoreViaLegacyPublicStorage(entry, vaultFile, expectedSize, onProgress)
        }

        if (restoreResult.isSuccess) {
            removeEntryFromIndex(entry.vaultId)
            runCatching { vaultFile.delete() }
        }
        restoreResult
    }

    suspend fun restoreFolderToPublic(
        folderKey: String,
        onProgress: (VaultTransferProgress) -> Unit
    ): Result<Int> {
        initialLoadJob.join()
        val folderEntries = _entries.value.filter { it.vaultFolderKey == folderKey }
        if (folderEntries.isEmpty()) return Result.success(0)
        var restoredCount = 0
        for ((idx, entry) in folderEntries.withIndex()) {
            val res = restoreEntryToPublic(entry) { prog ->
                onProgress(
                    prog.copy(
                        currentIndex = idx + 1,
                        totalCount = folderEntries.size
                    )
                )
            }
            if (res.isFailure) {
                return Result.failure(
                    res.exceptionOrNull() ?: IllegalStateException("Failed restoring ${entry.displayName}")
                )
            }
            restoredCount++
        }
        return Result.success(restoredCount)
    }

    suspend fun deleteEntryPermanently(entry: VaultEntry) {
        withContext(Dispatchers.IO) {
            runCatching { File(entry.vaultFilePath).delete() }
            removeEntryFromIndex(entry.vaultId)
        }
    }

    private suspend fun removeEntryFromIndex(vaultId: String) {
        indexMutex.withLock {
            ensureLoadedLocked()
            val updated = _entries.value.filterNot { it.vaultId == vaultId }
            persistEntriesSync(updated)
            _entries.value = updated
        }
    }

    private fun restoreViaMediaStoreQPlus(
        entry: VaultEntry,
        vaultFile: File,
        expectedSize: Long,
        onProgress: (VaultTransferProgress) -> Unit
    ): Result<Unit> {
        val resolver = context.contentResolver
        val candidateRelPath = sanitizeMediaStoreRelativePath(entry.originalRelativePath)
        val mime = entry.mimeType ?: "video/*"

        fun insertEntry(relPath: String): Uri? {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, entry.displayName)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, relPath)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            return resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        }

        val insertedUri = runCatching {
            insertEntry(candidateRelPath)
        }.getOrElse {
            runCatching { insertEntry(FALLBACK_RESTORE_REL_PATH) }.getOrNull()
        } ?: runCatching {
            insertEntry(FALLBACK_RESTORE_REL_PATH)
        }.getOrNull() ?: return Result.failure(
            IllegalStateException("Unable to allocate public storage entry for restore.")
        )

        return try {
            resolver.openOutputStream(insertedUri, "w")?.use { output ->
                FileInputStream(vaultFile).use { input ->
                    copyStreamWithProgress(input, output) { copied ->
                        onProgress(
                            VaultTransferProgress(
                                title = "Restoring from Private Vault...",
                                fileName = entry.displayName,
                                bytesProcessed = copied,
                                totalBytes = expectedSize
                            )
                        )
                    }
                }
            } ?: throw IllegalStateException("Unable to open public destination stream.")

            val pendingClear = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            resolver.update(insertedUri, pendingClear, null, null)

            val restoredSize = queryRestoredUriSize(insertedUri)
            if (restoredSize != expectedSize) {
                runCatching { resolver.delete(insertedUri, null, null) }
                throw IllegalStateException("Restored file verification failed.")
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            runCatching { resolver.delete(insertedUri, null, null) }
            Result.failure(t)
        }
    }

    @Suppress("DEPRECATION")
    private fun restoreViaLegacyPublicStorage(
        entry: VaultEntry,
        vaultFile: File,
        expectedSize: Long,
        onProgress: (VaultTransferProgress) -> Unit
    ): Result<Unit> {
        val targetDir = entry.originalDirectPath
            ?.let { File(it).parentFile }
            ?.takeIf { dir -> dir.exists() || dir.mkdirs() }
            ?: File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "OVSPlay_Restored"
            ).apply { mkdirs() }

        val targetFile = resolveUniqueTargetFile(targetDir, entry.displayName)
        return try {
            FileOutputStream(targetFile).use { output ->
                FileInputStream(vaultFile).use { input ->
                    copyStreamWithProgress(input, output) { copied ->
                        onProgress(
                            VaultTransferProgress(
                                title = "Restoring from Private Vault...",
                                fileName = entry.displayName,
                                bytesProcessed = copied,
                                totalBytes = expectedSize
                            )
                        )
                    }
                }
            }
            if (!targetFile.exists() || targetFile.length() != expectedSize) {
                runCatching { targetFile.delete() }
                throw IllegalStateException("Restored file verification failed.")
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(entry.mimeType ?: "video/*"),
                null
            )
            Result.success(Unit)
        } catch (t: Throwable) {
            runCatching { targetFile.delete() }
            Result.failure(t)
        }
    }

    private fun queryRestoredUriSize(uri: Uri): Long {
        val resolver = context.contentResolver
        val pfdSize = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
        }.getOrDefault(-1L)
        if (pfdSize > 0L) return pfdSize

        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else -1L
            } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun resolveExpectedSourceSize(video: VideoItem): Long {
        val direct = video.directFilePath?.let { File(it) }
        if (direct != null && direct.exists() && direct.length() > 0L) {
            return direct.length()
        }
        val pfdSize = runCatching {
            context.contentResolver.openFileDescriptor(video.contentUri, "r")?.use { it.statSize } ?: -1L
        }.getOrDefault(-1L)
        if (pfdSize > 0L) return pfdSize
        return video.sizeBytes
    }

    private fun copyVideoToFile(
        video: VideoItem,
        destFile: File,
        onBytesCopied: (Long) -> Unit
    ): Long {
        val directFile = video.directFilePath?.let { File(it) }?.takeIf { it.exists() && it.canRead() }
        val inputStream = if (directFile != null) {
            FileInputStream(directFile)
        } else {
            context.contentResolver.openInputStream(video.contentUri)
                ?: throw IllegalStateException("Unable to read source media stream.")
        }
        return inputStream.use { input ->
            FileOutputStream(destFile).use { output ->
                copyStreamWithProgress(input, output, onBytesCopied)
            }
        }
    }

    private fun copyStreamWithProgress(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        onBytesCopied: (Long) -> Unit
    ): Long {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var totalCopied = 0L
        var lastEmitAt = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            totalCopied += read
            if (totalCopied - lastEmitAt >= PROGRESS_EMIT_STEP_BYTES) {
                lastEmitAt = totalCopied
                onBytesCopied(totalCopied)
            }
        }
        output.flush()
        onBytesCopied(totalCopied)
        return totalCopied
    }

    private fun sanitizeMediaStoreRelativePath(raw: String?): String {
        val clean = raw?.trim()?.trim('/') ?: ""
        val isAllowedRoot = clean.startsWith("Movies", ignoreCase = true) ||
            clean.startsWith("DCIM", ignoreCase = true)
        return if (isAllowedRoot && clean.isNotEmpty()) "$clean/" else FALLBACK_RESTORE_REL_PATH
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("""[/\\:*?"<>|\u0000]"""), "_")
            .trim()
            .ifBlank { "media_file.mp4" }
    }

    private fun resolveUniqueTargetFile(dir: File, displayName: String): File {
        val candidate = File(dir, displayName)
        if (!candidate.exists()) return candidate
        val dot = displayName.lastIndexOf('.')
        val base = if (dot > 0) displayName.substring(0, dot) else displayName
        val ext = if (dot > 0) displayName.substring(dot) else ""
        var index = 1
        while (true) {
            val next = File(dir, "${base}_$index$ext")
            if (!next.exists()) return next
            index++
        }
    }

    companion object {
        private const val VAULT_DIR_NAME = "vault"
        private const val INDEX_FILE_NAME = "vault_index.json"
        private const val FALLBACK_RESTORE_REL_PATH = "Movies/OVSPlay_Restored/"
        private const val STORAGE_SAFETY_BUFFER_BYTES = 50L * 1024L * 1024L
        private const val COPY_BUFFER_BYTES = 64 * 1024
        private const val PROGRESS_EMIT_STEP_BYTES = 512L * 1024L
    }
}
