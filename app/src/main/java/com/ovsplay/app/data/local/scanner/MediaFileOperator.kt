package com.ovsplay.app.data.local.scanner

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.SafFolderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    suspend fun deleteMedia(uri: Uri, origin: MediaOrigin): MediaOpResult = withContext(Dispatchers.IO) {
        if (origin == MediaOrigin.SAF_TREE) {
            return@withContext deleteSafDocument(uri)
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
        requestedName: String
    ): MediaOpResult = withContext(Dispatchers.IO) {
        val targetDisplayName = buildRenamedDisplayName(currentDisplayName, requestedName)
            ?: return@withContext MediaOpResult.Error("Please enter a valid file name.")

        if (targetDisplayName == currentDisplayName) {
            return@withContext MediaOpResult.Success
        }

        if (origin == MediaOrigin.SAF_TREE) {
            return@withContext renameSafDocument(uri, targetDisplayName)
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

    suspend fun releaseSafTreePermission(treeUriString: String) = withContext(Dispatchers.IO) {
        runCatching {
            val treeUri = Uri.parse(treeUriString)
            val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.releasePersistableUriPermission(treeUri, rwFlags)
        }
    }
}
