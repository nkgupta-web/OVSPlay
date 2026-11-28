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
import com.ovsplay.app.core.permissions.MediaPermissionHelper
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
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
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
    val quickSha256: String? = null,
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

data class VaultStorageSummary(
    val vaultPath: String,
    val fileCount: Int,
    val totalBytes: Long,
    val isSharedRootVault: Boolean,
    val isPersistentExternalMedia: Boolean
)

/**
 * Attempts a zero-copy O(1) filesystem rename / atomic move on the same volume.
 * Returns true only when [destFile] exists and [srcFile] was moved cleanly without copying.
 */
internal fun atomicMoveFile(srcFile: File, destFile: File): Boolean {
    if (!srcFile.exists() || !srcFile.isFile) return false
    val parent = destFile.parentFile ?: return false
    if (!parent.exists() && !parent.mkdirs()) return false
    if (destFile.exists()) return false
    return runCatching {
        Files.move(
            srcFile.toPath(),
            destFile.toPath(),
            StandardCopyOption.ATOMIC_MOVE
        )
        destFile.exists() && !srcFile.exists()
    }.getOrElse {
        runCatching {
            srcFile.renameTo(destFile) && destFile.exists() && !srcFile.exists()
        }.getOrDefault(false)
    }
}

/**
 * Computes a deterministic quick SHA-256 over the first 1 MB and last 1 MB of [file]
 * (or the entire file if <= 2 MB) for fast migration and integrity checks.
 */
internal fun computeQuickSha256(file: File): String? {
    if (!file.exists() || !file.isFile) return null
    return runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val length = file.length()
        val buf = ByteArray(64 * 1024)
        RandomAccessFile(file, "r").use { raf ->
            val headBytes = minOf(length, QUICK_HASH_CHUNK_BYTES)
            var remaining = headBytes
            while (remaining > 0L) {
                val read = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (read <= 0) break
                digest.update(buf, 0, read)
                remaining -= read
            }
            if (length > QUICK_HASH_CHUNK_BYTES) {
                val tailStart = maxOf(QUICK_HASH_CHUNK_BYTES, length - QUICK_HASH_CHUNK_BYTES)
                raf.seek(tailStart)
                var tailRemaining = length - tailStart
                while (tailRemaining > 0L) {
                    val read = raf.read(buf, 0, minOf(buf.size.toLong(), tailRemaining).toInt())
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                    tailRemaining -= read
                }
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
}

internal fun serializeVaultEntrySidecar(entry: VaultEntry): JSONObject {
    return JSONObject().apply {
        put("version", SIDECAR_SCHEMA_VERSION)
        put("vaultId", entry.vaultId)
        put("vaultFileName", entry.vaultFileName)
        put("originalFileName", entry.displayName)
        put("displayName", entry.displayName)
        put("title", entry.title)
        put("mimeType", entry.mimeType ?: "")
        put("durationMs", entry.durationMs)
        put("sizeBytes", entry.sizeBytes)
        put("quickSha256", entry.quickSha256 ?: "")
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
}

internal fun parseVaultEntrySidecar(obj: JSONObject, vaultDir: File): VaultEntry? {
    val rawVaultId = obj.optString("vaultId", "").trim()
    val rawFileName = obj.optString("vaultFileName", "").trim().ifBlank { rawVaultId }
    val vaultId = rawVaultId.ifBlank { rawFileName }
    if (vaultId.isBlank() || rawFileName.isBlank()) return null

    val mediaFile = File(vaultDir, rawFileName)
    if (!mediaFile.exists() || !mediaFile.isFile) return null

    val displayName = obj.optString("originalFileName", "")
        .ifBlank { obj.optString("displayName", "") }
        .ifBlank { "Private Video" }
    val title = obj.optString("title", "").ifBlank { displayName.substringBeforeLast('.') }

    return VaultEntry(
        vaultId = vaultId,
        vaultFileName = rawFileName,
        vaultFilePath = mediaFile.absolutePath,
        title = title,
        displayName = displayName,
        mimeType = obj.optString("mimeType", "").takeIf { it.isNotBlank() },
        durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
        sizeBytes = mediaFile.length().takeIf { it > 0L } ?: obj.optLong("sizeBytes", 0L),
        quickSha256 = obj.optString("quickSha256", "").takeIf { it.isNotBlank() },
        dateAddedSec = obj.optLong("dateAddedSec", 0L),
        dateModifiedSec = obj.optLong("dateModifiedSec", 0L),
        width = obj.optInt("width", 0),
        height = obj.optInt("height", 0),
        bitrate = obj.optLong("bitrate", -1L).takeIf { it > 0L },
        originalUriString = obj.optString("originalUriString", ""),
        originalOrigin = runCatching {
            MediaOrigin.valueOf(obj.optString("originalOrigin", MediaOrigin.MEDIA_STORE.name))
        }.getOrDefault(MediaOrigin.MEDIA_STORE),
        originalRelativePath = obj.optString("originalRelativePath", "").takeIf { it.isNotBlank() },
        originalFolderName = obj.optString("originalFolderName", "Movies"),
        originalFolderKey = obj.optString("originalFolderKey", ""),
        originalDirectPath = obj.optString("originalDirectPath", "").takeIf { it.isNotBlank() },
        vaultFolderKey = obj.optString("vaultFolderKey", "").takeIf { it.isNotBlank() },
        vaultFolderName = obj.optString("vaultFolderName", "").takeIf { it.isNotBlank() },
        addedAtMs = obj.optLong("addedAtMs", 0L)
    )
}

internal fun copyAndVerifyFileStrict(srcFile: File, destFile: File, expectedHash: String? = null): Boolean {
    val expectedSize = srcFile.length()
    if (!srcFile.exists() || !srcFile.isFile) return false
    val sourceHash = expectedHash ?: computeQuickSha256(srcFile) ?: return false

    if (destFile.exists() &&
        destFile.length() == expectedSize &&
        computeQuickSha256(destFile) == sourceHash
    ) {
        return true
    }

    val parent = destFile.parentFile ?: return false
    if (!parent.exists()) parent.mkdirs()
    val tmpFile = File(parent, "${destFile.name}.copy.tmp")
    return try {
        FileInputStream(srcFile).use { input ->
            FileOutputStream(tmpFile).use { output ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    output.write(buf, 0, read)
                }
                output.flush()
                runCatching { output.fd.sync() }
            }
        }
        val tmpHash = computeQuickSha256(tmpFile)
        if (!tmpFile.exists() || tmpFile.length() != expectedSize || tmpHash != sourceHash) {
            tmpFile.delete()
            false
        } else {
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.delete()
                false
            } else {
                destFile.exists() &&
                    destFile.length() == expectedSize &&
                    computeQuickSha256(destFile) == sourceHash
            }
        }
    } catch (_: Throwable) {
        runCatching { tmpFile.delete() }
        false
    }
}

private const val QUICK_HASH_CHUNK_BYTES = 1024L * 1024L
private const val SIDECAR_SCHEMA_VERSION = 1

/**
 * Manages the Private Vault at `/storage/emulated/0/.OVSPlayVault/` via
 * `Environment.getExternalStorageDirectory()` when All Files Access (`MANAGE_EXTERNAL_STORAGE`)
 * is granted (zero wipe on full app uninstall), falling back to `Android/media/com.ovsplay.app/.vault/`
 * and then `filesDir/vault/` otherwise.
 *
 * Uses O(1) `Files.move(ATOMIC_MOVE)` / `renameTo` on same-volume moves and writes
 * `.nomedia`, extensionless UUID filenames, and atomic `<uuid>.json` sidecars.
 */
class PrivateVaultStorage(private val context: Context) {

    @Volatile
    private var usingSharedRootVault: Boolean = false

    @Volatile
    private var usingPersistentExternalMedia: Boolean = false

    private val legacyInternalVaultDir: File
        get() = File(context.filesDir, LEGACY_VAULT_DIR_NAME)

    val vaultDir: File
        get() = resolveVaultDir().also { ensureNoMediaFile(it) }

    private val indexMutex = Mutex()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var hasLoadedInitial = false
    private val _entries = MutableStateFlow<List<VaultEntry>>(emptyList())
    val entries: StateFlow<List<VaultEntry>> = _entries.asStateFlow()

    private val initialLoadJob: Job = ioScope.launch {
        indexMutex.withLock {
            if (!hasLoadedInitial) {
                migratePriorVaultsLocked()
                _entries.value = loadEntriesFromSidecarsSync(vaultDir)
                hasLoadedInitial = true
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveVaultDir(): File {
        if (MediaPermissionHelper.hasAllFilesAccess(context)) {
            val sharedRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            if (sharedRoot != null && (sharedRoot.exists() || sharedRoot.mkdirs())) {
                val candidate = File(sharedRoot, SHARED_VAULT_DIR_NAME)
                if ((candidate.exists() || candidate.mkdirs()) && candidate.canWrite()) {
                    ensureNoMediaFile(candidate)
                    usingSharedRootVault = true
                    usingPersistentExternalMedia = false
                    return candidate
                }
            }
        }

        val mediaDirs = runCatching { context.externalMediaDirs }.getOrNull().orEmpty()
        for (base in mediaDirs) {
            if (base == null) continue
            val mounted = runCatching {
                Environment.getExternalStorageState(base) == Environment.MEDIA_MOUNTED
            }.getOrDefault(true)
            if (!mounted) continue
            val candidate = File(base, APP_MEDIA_VAULT_DIR_NAME)
            if ((candidate.exists() || candidate.mkdirs()) && candidate.canWrite()) {
                ensureNoMediaFile(candidate)
                usingSharedRootVault = false
                usingPersistentExternalMedia = true
                return candidate
            }
        }

        val fallback = legacyInternalVaultDir.apply { mkdirs() }
        ensureNoMediaFile(fallback)
        usingSharedRootVault = false
        usingPersistentExternalMedia = false
        return fallback
    }

    private fun candidatePriorVaultDirs(activeDir: File): List<File> {
        val activeCanonical = runCatching { activeDir.canonicalPath }.getOrElse { activeDir.absolutePath }
        val dirs = linkedMapOf<String, File>()
        fun addIfDifferent(dir: File?) {
            if (dir == null || !dir.exists() || !dir.isDirectory) return
            val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
            if (canonical != activeCanonical) {
                dirs[canonical] = dir
            }
        }
        addIfDifferent(legacyInternalVaultDir)
        @Suppress("DEPRECATION")
        runCatching { context.externalMediaDirs }.getOrNull()?.forEach { base ->
            if (base != null) addIfDifferent(File(base, APP_MEDIA_VAULT_DIR_NAME))
        }
        return dirs.values.toList()
    }

    private fun ensureNoMediaFile(dir: File) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) {
                nomedia.createNewFile()
            }
        }
    }

    private fun ensureLoadedLocked() {
        if (!hasLoadedInitial) {
            migratePriorVaultsLocked()
            _entries.value = loadEntriesFromSidecarsSync(vaultDir)
            hasLoadedInitial = true
        }
    }

    suspend fun ensureMigratedAndLoaded() {
        initialLoadJob.join()
        withContext(Dispatchers.IO) {
            indexMutex.withLock {
                migratePriorVaultsLocked()
                _entries.value = loadEntriesFromSidecarsSync(vaultDir)
                hasLoadedInitial = true
            }
        }
    }

    suspend fun rebuildIndexFromSidecars(): VaultStorageSummary = withContext(Dispatchers.IO) {
        initialLoadJob.join()
        indexMutex.withLock {
            val targetDir = vaultDir
            ensureNoMediaFile(targetDir)
            migratePriorVaultsLocked()
            val rebuilt = loadEntriesFromSidecarsSync(targetDir)
            persistLegacyCompatibilityMirrorIfNeeded(targetDir, rebuilt)
            _entries.value = rebuilt
            hasLoadedInitial = true
            VaultStorageSummary(
                vaultPath = targetDir.absolutePath,
                fileCount = rebuilt.size,
                totalBytes = rebuilt.sumOf { File(it.vaultFilePath).takeIf(File::exists)?.length() ?: it.sizeBytes },
                isSharedRootVault = usingSharedRootVault,
                isPersistentExternalMedia = usingPersistentExternalMedia
            )
        }
    }

    suspend fun getVaultStorageSummary(): VaultStorageSummary = withContext(Dispatchers.IO) {
        initialLoadJob.join()
        val dir = vaultDir
        val list = _entries.value
        VaultStorageSummary(
            vaultPath = dir.absolutePath,
            fileCount = list.size,
            totalBytes = list.sumOf { File(it.vaultFilePath).takeIf(File::exists)?.length() ?: it.sizeBytes },
            isSharedRootVault = usingSharedRootVault,
            isPersistentExternalMedia = usingPersistentExternalMedia
        )
    }

    /**
     * Migrates any prior vaults (`filesDir/vault/` and `Android/media/<pkg>/.vault/`)
     * into the active persistent root (`/storage/emulated/0/.OVSPlayVault/`) using
     * instant same-volume `ATOMIC_MOVE` / `renameTo` when possible, or strict
     * copy -> flush -> verify size & quick SHA-256 -> sidecar -> delete source across volumes.
     */
    private fun migratePriorVaultsLocked() {
        val dstDir = vaultDir
        ensureNoMediaFile(dstDir)

        for (srcDir in candidatePriorVaultDirs(dstDir)) {
            migrateSinglePriorDirectoryLocked(srcDir, dstDir)
        }
    }

    private fun migrateSinglePriorDirectoryLocked(srcDir: File, dstDir: File) {
        val sidecarFiles = srcDir.listFiles { file ->
            file.isFile &&
                file.name.endsWith(".json", ignoreCase = true) &&
                file.name != INDEX_FILE_NAME &&
                !file.name.endsWith(".tmp")
        }.orEmpty()

        for (sidecarFile in sidecarFiles) {
            val obj = runCatching { JSONObject(sidecarFile.readText()) }.getOrNull() ?: continue
            val oldFileName = obj.optString("vaultFileName", "").trim()
                .ifBlank { obj.optString("vaultId", "").trim() }
            if (oldFileName.isBlank()) continue
            val srcFile = File(srcDir, oldFileName)
            if (!srcFile.exists() || !srcFile.isFile) continue

            val newUuid = obj.optString("vaultId", "").trim()
                .takeIf { isValidUuid(it) }
                ?: UUID.randomUUID().toString()
            val destFile = File(dstDir, newUuid)
            val expectedHash = obj.optString("quickSha256", "").takeIf { it.isNotBlank() }
                ?: computeQuickSha256(srcFile)

            val moved = atomicMoveFile(srcFile, destFile) ||
                copyAndVerifyFileStrict(srcFile, destFile, expectedHash)
            if (!moved) continue

            val migratedObj = JSONObject(obj.toString()).apply {
                put("version", SIDECAR_SCHEMA_VERSION)
                put("vaultId", newUuid)
                put("vaultFileName", newUuid)
                put("originalFileName", obj.optString("originalFileName", obj.optString("displayName", srcFile.name)))
                put("sizeBytes", destFile.length())
                put("quickSha256", expectedHash ?: computeQuickSha256(destFile) ?: "")
            }
            if (writeSidecarAtomicSync(dstDir, newUuid, migratedObj)) {
                runCatching { sidecarFile.delete() }
                if (srcFile.exists()) runCatching { srcFile.delete() }
            }
        }

        // Legacy v1.1.0 vault_index.json migration
        val legacyIdx = File(srcDir, INDEX_FILE_NAME)
        if (!legacyIdx.exists()) return
        val remainingEntries = JSONArray()
        val existingList = runCatching { JSONArray(legacyIdx.readText()) }.getOrNull() ?: JSONArray()

        for (i in 0 until existingList.length()) {
            val obj = existingList.optJSONObject(i) ?: continue
            val legacyFileName = obj.optString("vaultFileName", "").trim()
            val legacyPath = obj.optString("vaultFilePath", "").trim()
            val srcFile = listOfNotNull(
                legacyFileName.takeIf { it.isNotBlank() }?.let { File(srcDir, it) },
                legacyPath.takeIf { it.isNotBlank() }?.let(::File)
            ).firstOrNull { it.exists() && it.isFile } ?: continue

            val newUuid = obj.optString("vaultId", "").trim()
                .takeIf { isValidUuid(it) }
                ?: UUID.randomUUID().toString()
            val destFile = File(dstDir, newUuid)
            val expectedHash = computeQuickSha256(srcFile)

            val moved = atomicMoveFile(srcFile, destFile) ||
                copyAndVerifyFileStrict(srcFile, destFile, expectedHash)
            if (!moved) {
                remainingEntries.put(obj)
                continue
            }

            val migratedObj = JSONObject(obj.toString()).apply {
                put("version", SIDECAR_SCHEMA_VERSION)
                put("vaultId", newUuid)
                put("vaultFileName", newUuid)
                put("originalFileName", obj.optString("displayName", srcFile.name))
                put("sizeBytes", destFile.length())
                put("quickSha256", expectedHash ?: computeQuickSha256(destFile) ?: "")
            }
            if (writeSidecarAtomicSync(dstDir, newUuid, migratedObj)) {
                if (srcFile.exists()) runCatching { srcFile.delete() }
            } else {
                remainingEntries.put(obj)
            }
        }

        if (remainingEntries.length() == 0) {
            runCatching { legacyIdx.delete() }
            runCatching { File(srcDir, ".nomedia").delete() }
            if (srcDir.listFiles().isNullOrEmpty()) {
                runCatching { srcDir.delete() }
            }
        } else {
            val tmp = File(srcDir, "$INDEX_FILE_NAME.tmp")
            runCatching {
                tmp.writeText(remainingEntries.toString())
                if (!tmp.renameTo(legacyIdx)) {
                    legacyIdx.writeText(remainingEntries.toString())
                    tmp.delete()
                }
            }
        }
    }

    private fun isValidUuid(value: String): Boolean {
        return runCatching { UUID.fromString(value); true }.getOrDefault(false)
    }

    private fun loadEntriesFromSidecarsSync(targetDir: File): List<VaultEntry> {
        if (!targetDir.exists()) return emptyList()
        ensureNoMediaFile(targetDir)
        val sidecars = targetDir.listFiles { file ->
            file.isFile &&
                file.name.endsWith(".json", ignoreCase = true) &&
                file.name != INDEX_FILE_NAME &&
                !file.name.endsWith(".tmp")
        }.orEmpty()

        val parsed = sidecars.mapNotNull { sidecar ->
            runCatching {
                val obj = JSONObject(sidecar.readText())
                parseVaultEntrySidecar(obj, targetDir)
            }.getOrNull()
        }

        if (parsed.isEmpty()) {
            val legacyIdx = File(targetDir, INDEX_FILE_NAME)
            if (legacyIdx.exists()) {
                val array = runCatching { JSONArray(legacyIdx.readText()) }.getOrNull()
                if (array != null) {
                    val migratedSidecars = mutableListOf<VaultEntry>()
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val entry = parseVaultEntrySidecar(obj, targetDir) ?: continue
                        val mediaFile = File(entry.vaultFilePath)
                        val enriched = entry.copy(quickSha256 = entry.quickSha256 ?: computeQuickSha256(mediaFile))
                        writeSidecarAtomicSync(targetDir, enriched.vaultId, serializeVaultEntrySidecar(enriched))
                        migratedSidecars += enriched
                    }
                    return migratedSidecars.sortedByDescending { it.addedAtMs }
                }
            }
        }

        return parsed.sortedByDescending { it.addedAtMs }
    }

    private fun writeSidecarAtomicSync(dir: File, vaultId: String, json: JSONObject): Boolean {
        val target = File(dir, "$vaultId.json")
        val tmp = File(dir, "$vaultId.json.tmp")
        return runCatching {
            FileOutputStream(tmp).use { out ->
                out.write(json.toString(2).toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(json.toString(2), Charsets.UTF_8)
                tmp.delete()
            }
            target.exists()
        }.getOrElse {
            runCatching { tmp.delete() }
            false
        }
    }

    private fun deleteSidecarSync(dir: File, vaultId: String) {
        runCatching { File(dir, "$vaultId.json").delete() }
        runCatching { File(dir, "$vaultId.json.tmp").delete() }
    }

    private fun persistLegacyCompatibilityMirrorIfNeeded(dir: File, list: List<VaultEntry>) {
        if (usingSharedRootVault || usingPersistentExternalMedia) return
        val array = JSONArray()
        list.forEach { array.put(serializeVaultEntrySidecar(it)) }
        val indexFile = File(dir, INDEX_FILE_NAME)
        val tmpFile = File(dir, "$INDEX_FILE_NAME.tmp")
        runCatching {
            tmpFile.writeText(array.toString())
            if (!tmpFile.renameTo(indexFile)) {
                indexFile.writeText(array.toString())
                tmpFile.delete()
            }
        }
    }

    suspend fun checkAvailableInternalSpace(requiredBytes: Long): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stat = StatFs(vaultDir.path)
                val availableBytes = stat.availableBytes
                if (availableBytes < requiredBytes + STORAGE_SAFETY_BUFFER_BYTES) {
                    throw IllegalStateException("Not enough storage space for Private Vault")
                }
            }
        }

    /**
     * Attempts instant O(1) same-volume atomic moves into `.OVSPlayVault/` when All Files Access is granted
     * and returns the videos moved immediately alongside any leftovers needing copy+consent fallback.
     */
    suspend fun tryInstantMoveVideosToVault(
        videos: List<VideoItem>,
        vaultFolderKey: String?,
        vaultFolderName: String?,
        onProgress: (VaultTransferProgress) -> Unit
    ): Pair<List<VaultEntry>, List<VideoItem>> = withContext(Dispatchers.IO) {
        if (videos.isEmpty() || !MediaPermissionHelper.hasAllFilesAccess(context)) {
            return@withContext emptyList<VaultEntry>() to videos
        }
        val targetDir = vaultDir
        ensureNoMediaFile(targetDir)
        val movedEntries = mutableListOf<VaultEntry>()
        val fallbackVideos = mutableListOf<VideoItem>()
        val stalePaths = mutableListOf<String>()

        videos.forEachIndexed { idx, video ->
            onProgress(
                VaultTransferProgress(
                    title = "Locking in Private Vault...",
                    fileName = video.displayName,
                    bytesProcessed = 0L,
                    totalBytes = video.sizeBytes.coerceAtLeast(0L),
                    currentIndex = idx + 1,
                    totalCount = videos.size
                )
            )
            val srcFile = resolveReadableDirectFile(video)
            val uuid = UUID.randomUUID().toString()
            val destFile = File(targetDir, uuid)

            if (srcFile != null && atomicMoveFile(srcFile, destFile)) {
                stalePaths += srcFile.absolutePath
                purgeMediaStoreRow(video.contentUri, srcFile.absolutePath)
                val quickHash = computeQuickSha256(destFile)
                movedEntries += VaultEntry(
                    vaultId = uuid,
                    vaultFileName = uuid,
                    vaultFilePath = destFile.absolutePath,
                    title = video.title,
                    displayName = video.displayName,
                    mimeType = video.mimeType,
                    durationMs = video.durationMs,
                    sizeBytes = destFile.length(),
                    quickSha256 = quickHash,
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
                    originalDirectPath = srcFile.absolutePath,
                    vaultFolderKey = vaultFolderKey,
                    vaultFolderName = vaultFolderName,
                    addedAtMs = System.currentTimeMillis()
                )
            } else {
                fallbackVideos += video
            }
        }

        if (movedEntries.isNotEmpty()) {
            commitStagedEntries(movedEntries)
            scanPathsQuietly(stalePaths)
        }
        movedEntries to fallbackVideos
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
        val targetDir = vaultDir
        ensureNoMediaFile(targetDir)
        val totalBatchBytes = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val spaceCheck = checkAvailableInternalSpace(totalBatchBytes)
        if (spaceCheck.isFailure) {
            return@withContext Result.failure(
                spaceCheck.exceptionOrNull() ?: IllegalStateException("Not enough storage space for Private Vault")
            )
        }

        val stagedEntries = mutableListOf<VaultEntry>()
        var cumulativeCopied = 0L

        try {
            videos.forEachIndexed { idx, video ->
                val uuid = UUID.randomUUID().toString()
                val vaultFileName = uuid
                val destFile = File(targetDir, vaultFileName)
                val tmpDestFile = File(targetDir, "$vaultFileName.copy.tmp")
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

                val copiedThisFile = copyVideoToFile(video, tmpDestFile) { bytesSoFar ->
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

                val sizeVerified = tmpDestFile.exists() && if (expectedSize > 0L) {
                    tmpDestFile.length() == expectedSize
                } else {
                    tmpDestFile.length() > 0L && tmpDestFile.length() == copiedThisFile
                }

                if (!sizeVerified || !tmpDestFile.renameTo(destFile)) {
                    runCatching { tmpDestFile.delete() }
                    runCatching { destFile.delete() }
                    throw IllegalStateException("Copy verification failed for ${video.displayName}")
                }

                val quickHash = computeQuickSha256(destFile)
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
                        quickSha256 = quickHash,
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
            stagedEntries.forEach {
                runCatching { File(it.vaultFilePath).delete() }
                deleteSidecarSync(targetDir, it.vaultId)
            }
            Result.failure(t)
        }
    }

    suspend fun commitStagedEntries(newEntries: List<VaultEntry>) {
        if (newEntries.isEmpty()) return
        withContext(Dispatchers.IO) {
            indexMutex.withLock {
                ensureLoadedLocked()
                val dir = vaultDir
                newEntries.forEach { entry ->
                    writeSidecarAtomicSync(dir, entry.vaultId, serializeVaultEntrySidecar(entry))
                }
                val updated = (_entries.value + newEntries)
                    .distinctBy { it.vaultId }
                    .sortedByDescending { it.addedAtMs }
                persistLegacyCompatibilityMirrorIfNeeded(dir, updated)
                _entries.value = updated
            }
        }
    }

    suspend fun discardStagedFiles(stagedEntries: List<VaultEntry>) {
        withContext(Dispatchers.IO) {
            val dir = vaultDir
            stagedEntries.forEach { entry ->
                runCatching { File(entry.vaultFilePath).delete() }
                deleteSidecarSync(dir, entry.vaultId)
            }
        }
    }

    suspend fun insertRestoredVaultEntry(entry: VaultEntry) {
        commitStagedEntries(listOf(entry))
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

        // Fast <1s same-volume ATOMIC_MOVE when All Files Access is granted
        if (MediaPermissionHelper.hasAllFilesAccess(context)) {
            val targetDir = resolvePublicRestoreTargetDir(entry)
            if (targetDir != null && (targetDir.exists() || targetDir.mkdirs())) {
                val targetFile = resolveUniqueTargetFile(targetDir, entry.displayName)
                if (atomicMoveFile(vaultFile, targetFile)) {
                    removeEntryFromIndex(entry.vaultId)
                    scanPathsQuietly(listOf(targetFile.absolutePath), listOf(entry.mimeType ?: "video/*"))
                    return@withContext Result.success(Unit)
                }
            }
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

    suspend fun moveVaultEntryToVirtualFolder(
        entry: VaultEntry,
        folderKey: String?,
        folderName: String?
    ) {
        withContext(Dispatchers.IO) {
            indexMutex.withLock {
                ensureLoadedLocked()
                val dir = vaultDir
                val updated = _entries.value.map { current ->
                    if (current.vaultId == entry.vaultId) {
                        current.copy(
                            vaultFolderKey = folderKey,
                            vaultFolderName = folderName
                        ).also {
                            writeSidecarAtomicSync(dir, it.vaultId, serializeVaultEntrySidecar(it))
                        }
                    } else {
                        current
                    }
                }
                persistLegacyCompatibilityMirrorIfNeeded(dir, updated)
                _entries.value = updated
            }
        }
    }

    suspend fun renameVaultEntry(entry: VaultEntry, newDisplayName: String) {
        val cleanName = newDisplayName.trim()
        if (cleanName.isBlank()) return
        val newTitle = cleanName.substringBeforeLast('.').trim().ifEmpty { cleanName }
        withContext(Dispatchers.IO) {
            indexMutex.withLock {
                ensureLoadedLocked()
                val dir = vaultDir
                val updated = _entries.value.map { current ->
                    if (current.vaultId == entry.vaultId) {
                        current.copy(
                            displayName = cleanName,
                            title = newTitle
                        ).also {
                            writeSidecarAtomicSync(dir, it.vaultId, serializeVaultEntrySidecar(it))
                        }
                    } else {
                        current
                    }
                }
                persistLegacyCompatibilityMirrorIfNeeded(dir, updated)
                _entries.value = updated
            }
        }
    }

    suspend fun removeEntryFromIndexOnly(vaultId: String) {
        removeEntryFromIndex(vaultId)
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
            val dir = vaultDir
            deleteSidecarSync(dir, vaultId)
            val updated = _entries.value.filterNot { it.vaultId == vaultId }
            persistLegacyCompatibilityMirrorIfNeeded(dir, updated)
            _entries.value = updated
        }
    }

    @Suppress("DEPRECATION")
    private fun resolvePublicRestoreTargetDir(entry: VaultEntry): File? {
        entry.originalDirectPath?.let { path ->
            File(path).parentFile?.let { return it }
        }
        val rel = entry.originalRelativePath?.trim()?.trim('/')?.takeIf { it.isNotBlank() }
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        if (rel != null && extRoot != null) {
            return File(extRoot, rel)
        }
        return File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "OVSPlay_Restored"
        )
    }

    @Suppress("DEPRECATION")
    private fun resolveReadableDirectFile(video: VideoItem): File? {
        video.directFilePath?.let { path ->
            File(path).takeIf { it.exists() && it.isFile }?.let { return it }
        }
        if (video.contentUri.scheme == "file") {
            video.contentUri.path?.let { File(it).takeIf { f -> f.exists() && f.isFile } }?.let { return it }
        }
        return runCatching {
            context.contentResolver.query(
                video.contentUri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val dataPath = cursor.getString(0)
                    dataPath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
                } else null
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun purgeMediaStoreRow(uri: Uri, directPath: String) {
        val resolver = context.contentResolver
        runCatching {
            if (uri.scheme == "content") {
                resolver.delete(uri, null, null)
            }
        }
        runCatching {
            resolver.delete(
                MediaStore.Files.getContentUri("external"),
                "${MediaStore.MediaColumns.DATA} = ?",
                arrayOf(directPath)
            )
        }
    }

    private fun scanPathsQuietly(paths: List<String>, mimeTypes: List<String?>? = null) {
        if (paths.isEmpty()) return
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                paths.toTypedArray(),
                mimeTypes?.toTypedArray(),
                null
            )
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
                val copied = copyStreamWithProgress(input, output, onBytesCopied)
                runCatching { output.fd.sync() }
                copied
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
        private const val SHARED_VAULT_DIR_NAME = ".OVSPlayVault"
        private const val APP_MEDIA_VAULT_DIR_NAME = ".vault"
        private const val LEGACY_VAULT_DIR_NAME = "vault"
        private const val INDEX_FILE_NAME = "vault_index.json"
        private const val FALLBACK_RESTORE_REL_PATH = "Movies/OVSPlay_Restored/"
        private const val STORAGE_SAFETY_BUFFER_BYTES = 50L * 1024L * 1024L
        private const val COPY_BUFFER_BYTES = 64 * 1024
        private const val PROGRESS_EMIT_STEP_BYTES = 512L * 1024L
    }
}
