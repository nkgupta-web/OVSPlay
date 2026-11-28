package com.ovsplay.app.data.local.scanner

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.ovsplay.app.core.permissions.MediaPermissionHelper
import com.ovsplay.app.data.local.vault.atomicMoveFile
import com.ovsplay.app.data.local.vault.copyAndVerifyFileStrict
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.SafFolderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

sealed interface PendingMediaOperation {
    val targetUri: Uri

    data class Delete(override val targetUri: Uri) : PendingMediaOperation

    data class Rename(
        override val targetUri: Uri,
        val newDisplayName: String
    ) : PendingMediaOperation
}

sealed interface MediaOpResult {
    data object Success : MediaOpResult

    data class RequiresUserConsent(
        val intentSender: IntentSender,
        val pendingOperation: PendingMediaOperation
    ) : MediaOpResult

    data class Error(
        val message: String,
        val isUnsupported: Boolean = false
    ) : MediaOpResult
}

sealed interface VaultOriginalDeleteResult {
    data class Finished(
        val deletedUriStrings: Set<String>,
        val failedCount: Int
    ) : VaultOriginalDeleteResult

    data class RequiresConsent(
        val intentSender: IntentSender,
        val consentUriStrings: List<String>,
        val deletedUriStrings: Set<String>,
        val remainingApi29UriStrings: List<String>,
        val isBatchMediaStoreRequest: Boolean,
        val failedCount: Int
    ) : VaultOriginalDeleteResult
}

/**
 * Handles official Android file operations (Delete, Rename) and SAF persistable URI permissions
 * across Android 8–16, adhering to Scoped Storage rules.
 */
class MediaFileOperator(private val context: Context) {

    /**
     * Preserves the existing file extension unless the user already entered the exact same extension,
     * and strips characters disallowed across common Android/FAT filesystems.
     */
    fun buildRenamedDisplayName(currentDisplayName: String, requestedInput: String): String? {
        val sanitizedInput = requestedInput
            .trim()
            .replace(Regex("""[/\\:*?"<>|\u0000]"""), "")
            .trim()
        if (sanitizedInput.isEmpty()) return null

        val lastDot = currentDisplayName.lastIndexOf('.')
        val originalExtension = if (lastDot > 0 && lastDot < currentDisplayName.lastIndex) {
            currentDisplayName.substring(lastDot + 1)
        } else {
            ""
        }

        if (originalExtension.isEmpty()) return sanitizedInput

        val suffix = ".$originalExtension"
        val baseName = if (sanitizedInput.endsWith(suffix, ignoreCase = true)) {
            sanitizedInput.dropLast(suffix.length).trim()
        } else {
            // Strip any mismatched trailing extension only if user typed one? Keep base intact unless empty.
            sanitizedInput
        }
        if (baseName.isEmpty()) return null
        return "$baseName$suffix"
    }

    suspend fun deleteMedia(
        uri: Uri,
        origin: MediaOrigin,
        directFilePath: String? = null
    ): MediaOpResult = withContext(Dispatchers.IO) {
        if (origin == MediaOrigin.SAF_TREE) {
            return@withContext deleteSafDocument(uri)
        }

        if (MediaPermissionHelper.hasAllFilesAccess(context)) {
            val file = resolveDirectFile(uri, directFilePath)
            if (file != null && file.delete()) {
                purgeMediaStoreRowAndScan(uri, file.absolutePath, null, null)
                return@withContext MediaOpResult.Success
            }
        }

        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return@withContext try {
                val pendingIntent = MediaStore.createDeleteRequest(resolver, listOf(uri))
                MediaOpResult.RequiresUserConsent(
                    intentSender = pendingIntent.intentSender,
                    pendingOperation = PendingMediaOperation.Delete(uri)
                )
            } catch (e: Exception) {
                MediaOpResult.Error(e.message ?: "Unable to request media deletion.")
            }
        }

        return@withContext try {
            val deleted = resolver.delete(uri, null, null)
            if (deleted > 0) {
                MediaOpResult.Success
            } else {
                MediaOpResult.Error("File could not be deleted or was already removed.")
            }
        } catch (se: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && se is RecoverableSecurityException) {
                MediaOpResult.RequiresUserConsent(
                    intentSender = se.userAction.actionIntent.intentSender,
                    pendingOperation = PendingMediaOperation.Delete(uri)
                )
            } else {
                MediaOpResult.Error("Permission denied to delete this file.")
            }
        } catch (e: Exception) {
            MediaOpResult.Error(e.message ?: "Failed to delete file.")
        }
    }

    /**
     * Completes a delete after user consent on Android 10 (RecoverableSecurityException).
     * On Android 11+, MediaStore.createDeleteRequest already performs the deletion on RESULT_OK.
     */
    suspend fun completePendingDelete(uri: Uri): MediaOpResult = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return@withContext MediaOpResult.Success
        }
        return@withContext try {
            val deleted = context.contentResolver.delete(uri, null, null)
            if (deleted > 0) MediaOpResult.Success
            else MediaOpResult.Error("File was not deleted.")
        } catch (e: Exception) {
            MediaOpResult.Error(e.message ?: "Delete failed after consent.")
        }
    }

    /**
     * Deletes original public media files after they have been copied and verified inside
     * the private vault. Uses batch MediaStore.createDeleteRequest on Android 11+,
     * RecoverableSecurityException continuation on Android 10, direct delete on API < 29,
     * and DocumentsContract.deleteDocument for SAF files.
     */
    suspend fun deleteOriginalsAfterVaultCopy(
        targets: List<Pair<Uri, MediaOrigin>>
    ): VaultOriginalDeleteResult = withContext(Dispatchers.IO) {
        val deleted = linkedSetOf<String>()
        var failedCount = 0
        val mediaStoreUris = mutableListOf<Uri>()

        targets.forEach { (uri, origin) ->
            if (origin == MediaOrigin.SAF_TREE) {
                when (deleteSafDocument(uri)) {
                    MediaOpResult.Success -> deleted.add(uri.toString())
                    else -> failedCount++
                }
            } else {
                mediaStoreUris.add(uri)
            }
        }

        if (mediaStoreUris.isEmpty()) {
            return@withContext VaultOriginalDeleteResult.Finished(
                deletedUriStrings = deleted,
                failedCount = failedCount
            )
        }

        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return@withContext try {
                val pendingIntent = MediaStore.createDeleteRequest(resolver, mediaStoreUris)
                VaultOriginalDeleteResult.RequiresConsent(
                    intentSender = pendingIntent.intentSender,
                    consentUriStrings = mediaStoreUris.map { it.toString() },
                    deletedUriStrings = deleted,
                    remainingApi29UriStrings = emptyList(),
                    isBatchMediaStoreRequest = true,
                    failedCount = failedCount
                )
            } catch (_: Exception) {
                VaultOriginalDeleteResult.Finished(
                    deletedUriStrings = deleted,
                    failedCount = failedCount + mediaStoreUris.size
                )
            }
        }

        return@withContext deleteApi29MediaStoreUris(
            uris = mediaStoreUris,
            initialDeleted = deleted,
            initialFailedCount = failedCount
        )
    }

    suspend fun continueApi29VaultDeleteAfterConsent(
        consentedUriString: String,
        remainingUriStrings: List<String>,
        priorFailedCount: Int
    ): VaultOriginalDeleteResult = withContext(Dispatchers.IO) {
        val deleted = linkedSetOf<String>()
        var failed = priorFailedCount
        runCatching {
            if (context.contentResolver.delete(Uri.parse(consentedUriString), null, null) > 0) {
                deleted.add(consentedUriString)
            } else {
                failed++
            }
        }.onFailure {
            failed++
        }

        if (remainingUriStrings.isEmpty()) {
            return@withContext VaultOriginalDeleteResult.Finished(
                deletedUriStrings = deleted,
                failedCount = failed
            )
        }

        return@withContext deleteApi29MediaStoreUris(
            uris = remainingUriStrings.map { Uri.parse(it) },
            initialDeleted = deleted,
            initialFailedCount = failed
        )
    }

    private fun deleteApi29MediaStoreUris(
        uris: List<Uri>,
        initialDeleted: MutableSet<String>,
        initialFailedCount: Int
    ): VaultOriginalDeleteResult {
        val resolver = context.contentResolver
        var failedCount = initialFailedCount
        for (i in uris.indices) {
            val uri = uris[i]
            try {
                if (resolver.delete(uri, null, null) > 0) {
                    initialDeleted.add(uri.toString())
                } else {
                    failedCount++
                }
            } catch (se: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && se is RecoverableSecurityException) {
                    return VaultOriginalDeleteResult.RequiresConsent(
                        intentSender = se.userAction.actionIntent.intentSender,
                        consentUriStrings = listOf(uri.toString()),
                        deletedUriStrings = initialDeleted,
                        remainingApi29UriStrings = uris.drop(i + 1).map { it.toString() },
                        isBatchMediaStoreRequest = false,
                        failedCount = failedCount
                    )
                } else {
                    failedCount++
                }
            } catch (_: Exception) {
                failedCount++
            }
        }
        return VaultOriginalDeleteResult.Finished(
            deletedUriStrings = initialDeleted,
            failedCount = failedCount
        )
    }

    suspend fun renameMedia(
        uri: Uri,
        origin: MediaOrigin,
        currentDisplayName: String,
        requestedName: String,
        directFilePath: String? = null
    ): MediaOpResult = withContext(Dispatchers.IO) {
        val targetDisplayName = buildRenamedDisplayName(currentDisplayName, requestedName)
            ?: return@withContext MediaOpResult.Error("Please enter a valid file name.")

        if (targetDisplayName == currentDisplayName) {
            return@withContext MediaOpResult.Success
        }

        if (origin == MediaOrigin.SAF_TREE) {
            return@withContext renameSafDocument(uri, targetDisplayName)
        }

        // Fast <1s same-volume rename when All Files Access is granted
        if (MediaPermissionHelper.hasAllFilesAccess(context)) {
            val srcFile = resolveDirectFile(uri, directFilePath)
            val parent = srcFile?.parentFile
            if (srcFile != null && parent != null) {
                val destFile = File(parent, targetDisplayName)
                if (destFile.exists()) {
                    return@withContext MediaOpResult.Error("A file named \"$targetDisplayName\" already exists here.")
                }
                if (atomicMoveFile(srcFile, destFile)) {
                    purgeMediaStoreRowAndScan(uri, srcFile.absolutePath, destFile.absolutePath, null)
                    return@withContext MediaOpResult.Success
                }
            }
        }

        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return@withContext try {
                val pendingIntent = MediaStore.createWriteRequest(resolver, listOf(uri))
                MediaOpResult.RequiresUserConsent(
                    intentSender = pendingIntent.intentSender,
                    pendingOperation = PendingMediaOperation.Rename(uri, targetDisplayName)
                )
            } catch (e: Exception) {
                MediaOpResult.Error(e.message ?: "Unable to request write permission for rename.")
            }
        }

        return@withContext performMediaStoreRename(uri, targetDisplayName, allowConsentRequest = true)
    }

    /**
     * Executes the actual MediaColumns.DISPLAY_NAME update after write consent (RESULT_OK).
     */
    suspend fun completePendingRename(uri: Uri, newDisplayName: String): MediaOpResult =
        withContext(Dispatchers.IO) {
            performMediaStoreRename(uri, newDisplayName, allowConsentRequest = false)
        }

    private fun performMediaStoreRename(
        uri: Uri,
        newDisplayName: String,
        allowConsentRequest: Boolean
    ): MediaOpResult {
        val resolver = context.contentResolver
        val newTitle = newDisplayName.substringBeforeLast('.').trim().ifEmpty { newDisplayName }
        val valuesWithTitle = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, newDisplayName)
            put(MediaStore.MediaColumns.TITLE, newTitle)
        }
        val displayNameOnlyValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, newDisplayName)
        }

        return try {
            val updated = try {
                resolver.update(uri, valuesWithTitle, null, null)
            } catch (_: IllegalArgumentException) {
                // Some providers reject direct TITLE updates; fall back to DISPLAY_NAME only.
                resolver.update(uri, displayNameOnlyValues, null, null)
            }
            if (updated > 0) {
                MediaOpResult.Success
            } else {
                MediaOpResult.Error("MediaStore did not apply the rename. Name may already exist.")
            }
        } catch (se: SecurityException) {
            if (allowConsentRequest &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                se is RecoverableSecurityException
            ) {
                MediaOpResult.RequiresUserConsent(
                    intentSender = se.userAction.actionIntent.intentSender,
                    pendingOperation = PendingMediaOperation.Rename(uri, newDisplayName)
                )
            } else {
                MediaOpResult.Error("Write permission denied for this file.")
            }
        } catch (iae: IllegalArgumentException) {
            MediaOpResult.Error("Invalid file name or conflicting target in Scoped Storage.")
        } catch (e: Exception) {
            MediaOpResult.Error(e.message ?: "Rename failed.")
        }
    }

    private fun deleteSafDocument(uri: Uri): MediaOpResult {
        return try {
            if (!supportsSafFlag(uri, DocumentsContract.Document.FLAG_SUPPORTS_DELETE)) {
                return MediaOpResult.Error(
                    message = "This folder provider does not allow deleting files.",
                    isUnsupported = true
                )
            }
            val deleted = DocumentsContract.deleteDocument(context.contentResolver, uri)
            if (deleted) MediaOpResult.Success
            else MediaOpResult.Error("Document provider could not delete this file.")
        } catch (uoe: UnsupportedOperationException) {
            MediaOpResult.Error("Delete is not supported by this folder provider.", isUnsupported = true)
        } catch (se: SecurityException) {
            MediaOpResult.Error("Permission denied by folder provider.")
        } catch (e: Exception) {
            MediaOpResult.Error(e.message ?: "Failed to delete SAF file.")
        }
    }

    private fun renameSafDocument(uri: Uri, newDisplayName: String): MediaOpResult {
        return try {
            if (!supportsSafFlag(uri, DocumentsContract.Document.FLAG_SUPPORTS_RENAME)) {
                return MediaOpResult.Error(
                    message = "This folder provider does not allow renaming files.",
                    isUnsupported = true
                )
            }
            val renamedUri = DocumentsContract.renameDocument(context.contentResolver, uri, newDisplayName)
            if (renamedUri != null) MediaOpResult.Success
            else MediaOpResult.Error("Document provider could not rename this file.")
        } catch (uoe: UnsupportedOperationException) {
            MediaOpResult.Error("Rename is not supported by this folder provider.", isUnsupported = true)
        } catch (se: SecurityException) {
            MediaOpResult.Error("Permission denied by folder provider.")
        } catch (e: Exception) {
            MediaOpResult.Error(e.message ?: "Failed to rename SAF file.")
        }
    }

    private fun supportsSafFlag(uri: Uri, flag: Int): Boolean {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use false
                val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                if (idx < 0 || cursor.isNull(idx)) return@use true
                (cursor.getInt(idx) and flag) != 0
            } ?: false
        }.getOrDefault(false)
    }

    suspend fun takeSafTreePermission(treeUri: Uri): Result<SafFolderStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                resolver.takePersistableUriPermission(treeUri, rwFlags)
            } catch (_: SecurityException) {
                // Some SAF providers only allow read-only persistence.
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val displayName = resolver.query(
                rootDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?: "SAF Folder"

            SafFolderStatus(
                treeUri = treeUri.toString(),
                displayName = displayName,
                isAccessible = true,
                errorReason = null
            )
        }
    }

    /**
     * Moves a file to [destDir] using instant O(1) ATOMIC_MOVE / renameTo when possible,
     * or strict copy-verify-delete across volumes, and purges/rescans MediaStore immediately.
     */
    suspend fun moveFileToDirectory(
        uri: Uri,
        origin: MediaOrigin,
        directFilePath: String?,
        displayName: String,
        mimeType: String?,
        destDir: File,
        onBytesCopied: (Long) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destDir.exists() && !destDir.mkdirs()) {
                throw IllegalStateException("Unable to create folder ${destDir.name}")
            }
            val targetFile = resolveUniqueFile(destDir, displayName)
            val srcFile = resolveDirectFile(uri, directFilePath)
            if (srcFile != null) {
                val moved = atomicMoveFile(srcFile, targetFile) ||
                    copyAndVerifyFileStrict(srcFile, targetFile)
                if (!moved) {
                    throw IllegalStateException("Unable to move ${srcFile.name}")
                }
                if (srcFile.exists()) srcFile.delete()
                purgeMediaStoreRowAndScan(uri, srcFile.absolutePath, targetFile.absolutePath, mimeType)
                targetFile
            } else {
                // Fallback stream copy for SAF / content-only URIs
                copyStreamToFile(uri, targetFile, onBytesCopied)
                val deleted = deleteMedia(uri, origin, null)
                if (deleted !is MediaOpResult.Success) {
                    throw IllegalStateException("Copied file, but source requires manual confirmation to remove.")
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(targetFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
                targetFile
            }
        }
    }

    suspend fun copyFileToDirectory(
        uri: Uri,
        directFilePath: String?,
        displayName: String,
        mimeType: String?,
        destDir: File,
        onBytesCopied: (Long) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destDir.exists() && !destDir.mkdirs()) {
                throw IllegalStateException("Unable to create folder ${destDir.name}")
            }
            val targetFile = resolveUniqueFile(destDir, displayName)
            val srcFile = resolveDirectFile(uri, directFilePath)?.takeIf { it.canRead() }
            val tmpFile = File(destDir, "${targetFile.name}.copy.tmp")
            try {
                if (srcFile != null) {
                    FileInputStream(srcFile).use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            copyWithProgress(input, output, onBytesCopied)
                            runCatching { output.fd.sync() }
                        }
                    }
                    if (tmpFile.length() != srcFile.length() || !tmpFile.renameTo(targetFile)) {
                        throw IllegalStateException("Copy verification failed for $displayName")
                    }
                } else {
                    copyStreamToFile(uri, tmpFile, onBytesCopied)
                    if (!tmpFile.renameTo(targetFile)) {
                        throw IllegalStateException("Copy rename failed for $displayName")
                    }
                }
            } catch (t: Throwable) {
                runCatching { tmpFile.delete() }
                runCatching { targetFile.delete() }
                throw t
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(mimeType),
                null
            )
            targetFile
        }
    }

    @Suppress("DEPRECATION")
    fun resolveDirectFile(uri: Uri, directFilePath: String?): File? {
        directFilePath?.let { path ->
            File(path).takeIf { it.exists() && it.isFile }?.let { return it }
        }
        if (uri.scheme == "file") {
            uri.path?.let { File(it).takeIf { f -> f.exists() && f.isFile } }?.let { return it }
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.let(::File)?.takeIf { it.exists() && it.isFile }
                } else null
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    fun purgeMediaStoreRowAndScan(
        oldUri: Uri,
        oldPath: String?,
        newPath: String?,
        mimeType: String?
    ) {
        val resolver = context.contentResolver
        runCatching {
            if (oldUri.scheme == "content") {
                resolver.delete(oldUri, null, null)
            }
        }
        if (!oldPath.isNullOrBlank()) {
            runCatching {
                resolver.delete(
                    MediaStore.Files.getContentUri("external"),
                    "${MediaStore.MediaColumns.DATA} = ?",
                    arrayOf(oldPath)
                )
            }
        }
        val toScan = listOfNotNull(oldPath, newPath).distinct()
        if (toScan.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    toScan.toTypedArray(),
                    toScan.map { if (it == newPath) mimeType else null }.toTypedArray(),
                    null
                )
            }
        }
    }

    private fun copyStreamToFile(uri: Uri, destFile: File, onBytesCopied: (Long) -> Unit): Long {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to open source stream.")
        return input.use { inStream ->
            FileOutputStream(destFile).use { outStream ->
                val copied = copyWithProgress(inStream, outStream, onBytesCopied)
                runCatching { outStream.fd.sync() }
                copied
            }
        }
    }

    private fun copyWithProgress(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        onBytesCopied: (Long) -> Unit
    ): Long {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        var lastEmit = 0L
        while (true) {
            val r = input.read(buf)
            if (r == -1) break
            output.write(buf, 0, r)
            total += r
            if (total - lastEmit >= 512L * 1024L) {
                lastEmit = total
                onBytesCopied(total)
            }
        }
        output.flush()
        onBytesCopied(total)
        return total
    }

    private fun resolveUniqueFile(dir: File, displayName: String): File {
        val candidate = File(dir, displayName)
        if (!candidate.exists()) return candidate
        val dot = displayName.lastIndexOf('.')
        val base = if (dot > 0) displayName.substring(0, dot) else displayName
        val ext = if (dot > 0) displayName.substring(dot) else ""
        var i = 1
        while (true) {
            val next = File(dir, "${base}_$i$ext")
            if (!next.exists()) return next
            i++
        }
    }

    suspend fun releaseSafTreePermission(treeUriString: String) = withContext(Dispatchers.IO) {
        runCatching {
            val treeUri = Uri.parse(treeUriString)
            val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.releasePersistableUriPermission(treeUri, rwFlags)
        }
    }
}
