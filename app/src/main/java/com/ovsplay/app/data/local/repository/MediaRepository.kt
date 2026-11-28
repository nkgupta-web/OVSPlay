package com.ovsplay.app.data.local.repository

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.ovsplay.app.core.permissions.MediaPermissionHelper
import com.ovsplay.app.core.permissions.MediaPermissionStatus
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.data.local.scanner.MediaFileOperator
import com.ovsplay.app.data.local.scanner.MediaOpResult
import com.ovsplay.app.data.local.scanner.MediaScanner
import com.ovsplay.app.data.local.scanner.PendingMediaOperation
import com.ovsplay.app.domain.model.AudioItem
import com.ovsplay.app.domain.model.FolderGroup
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.MediaScanResult
import com.ovsplay.app.domain.model.MediaSourceInfo
import com.ovsplay.app.domain.model.SafFolderStatus
import com.ovsplay.app.domain.model.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class MediaLibraryState(
    val permissionStatus: MediaPermissionStatus,
    val videos: List<VideoItem> = emptyList(),
    val audios: List<AudioItem> = emptyList(),
    val folders: List<FolderGroup> = emptyList(),
    val safFolders: List<SafFolderStatus> = emptyList(),
    val hiddenVideos: List<VideoItem> = emptyList(),
    val hiddenAudios: List<AudioItem> = emptyList(),
    val hiddenCount: Int = 0,
    val isScanning: Boolean = false,
    val lastScanTimeMs: Long? = null,
    val errorMessage: String? = null
)

/**
 * Lifecycle-aware singleton repository coordinating incremental media scanning,
 * repository-scoped ContentObservers (notifyForDescendants=true, 800ms debounce),
 * MediaStore.getGeneration() checks, and All-files fallback scanning.
 */
class MediaRepository(
    private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val scanner: MediaScanner = MediaScanner(context),
    private val fileOperator: MediaFileOperator = MediaFileOperator(context)
) : DefaultLifecycleObserver {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val scanMutex = Mutex()

    @Volatile
    private var pendingRescan = false

    @Volatile
    private var isObserverRegistered = false

    @Volatile
    private var lastObservedPermissionStatus: MediaPermissionStatus? = null

    @Volatile
    private var lastScannedGeneration: Long? = null

    @Volatile
    private var lastScannedFolderSignature: Long = 0L

    @Volatile
    private var observerDirtyWhileAway: Boolean = false

    private var debounceJob: Job? = null
    private var latestRawScan: MediaScanResult? = null
    private var latestHiddenUris: Set<String> = emptySet()
    private var latestSafUris: Set<String> = emptySet()

    private val _libraryState = MutableStateFlow(
        MediaLibraryState(
            permissionStatus = MediaPermissionHelper.getPermissionStatus(context)
        )
    )
    val libraryState: StateFlow<MediaLibraryState> = _libraryState.asStateFlow()

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            onChange(selfChange, null)
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            observerDirtyWhileAway = true
            scheduleDebouncedRefresh()
        }
    }

    init {
        registerMediaObservers()
        scope.launch(Dispatchers.IO) {
            loadCachedLibrarySnapshot()
        }
        scope.launch {
            preferencesRepository.hiddenMediaUrisFlow.collectLatest { hidden ->
                latestHiddenUris = hidden
                recomputeVisibleState()
            }
        }
        scope.launch {
            preferencesRepository.safTreeUrisFlow.collectLatest { safUris ->
                val changed = safUris != latestSafUris
                latestSafUris = safUris
                if (changed && latestRawScan != null) {
                    refreshLibrary()
                }
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        registerMediaObservers()
    }

    override fun onResume(owner: LifecycleOwner) {
        val currentPermission = MediaPermissionHelper.getPermissionStatus(context)
        val permissionChanged = lastObservedPermissionStatus != currentPermission
        lastObservedPermissionStatus = currentPermission

        val currentGeneration = readExternalMediaStoreGeneration()
        val generationChanged = currentGeneration != null && currentGeneration != lastScannedGeneration
        val currentFolderSig = if (currentPermission.hasAllFilesAccess) {
            scanner.computeQuickFolderSignature()
        } else {
            0L
        }
        val folderChanged = currentPermission.hasAllFilesAccess &&
            currentFolderSig != lastScannedFolderSignature

        val legacyRescanNeeded = Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            (System.currentTimeMillis() - (latestRawScan?.scannedAtMs ?: 0L)) > 5_000L

        if (latestRawScan == null ||
            permissionChanged ||
            generationChanged ||
            folderChanged ||
            observerDirtyWhileAway ||
            legacyRescanNeeded
        ) {
            refreshLibrary()
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        // Keep repository-scoped ContentObservers alive across backgrounding so Chrome/downloads
        // trigger the debounced rescan without missing events. Call release() on teardown.
    }

    fun release() {
        unregisterMediaObservers()
    }

    private fun readExternalMediaStoreGeneration(): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL)
        }.getOrNull()
    }

    private fun registerMediaObservers() {
        if (isObserverRegistered) return
        runCatching {
            val resolver = context.contentResolver
            resolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            )
            resolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            )
            isObserverRegistered = true
        }
    }

    private fun unregisterMediaObservers() {
        debounceJob?.cancel()
        debounceJob = null
        if (!isObserverRegistered) return
        runCatching {
            context.contentResolver.unregisterContentObserver(mediaObserver)
        }
        isObserverRegistered = false
    }

    private fun scheduleDebouncedRefresh() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(OBSERVER_DEBOUNCE_MS)
            refreshLibrary()
        }
    }

    fun refreshLibrary() {
        scope.launch {
            executeIncrementalScan()
        }
    }

    private suspend fun executeIncrementalScan() {
        if (scanMutex.isLocked) {
            pendingRescan = true
            return
        }

        scanMutex.withLock {
            do {
                pendingRescan = false
                val permissionStatus = MediaPermissionHelper.getPermissionStatus(context)
                val safUris = preferencesRepository.safTreeUrisFlow.first()
                val hiddenUris = preferencesRepository.hiddenMediaUrisFlow.first()
                latestSafUris = safUris
                latestHiddenUris = hiddenUris

                _libraryState.update {
                    it.copy(
                        permissionStatus = permissionStatus,
                        isScanning = true,
                        errorMessage = null
                    )
                }

                val scanGeneration = readExternalMediaStoreGeneration()
                val scanFolderSig = if (permissionStatus.hasAllFilesAccess) {
                    scanner.computeQuickFolderSignature()
                } else {
                    0L
                }

                val result = runCatching {
                    scanner.scan(
                        permissionStatus = permissionStatus,
                        safTreeUris = safUris
                    )
                }

                result.onSuccess { scanResult ->
                    latestRawScan = scanResult
                    lastScannedGeneration = scanGeneration
                    lastScannedFolderSignature = scanFolderSig
                    lastObservedPermissionStatus = permissionStatus
                    observerDirtyWhileAway = false
                    val built = buildLibraryState(
                        permissionStatus = permissionStatus,
                        scanResult = scanResult,
                        hiddenUris = hiddenUris
                    )
                    _libraryState.value = built
                    scope.launch(Dispatchers.IO) {
                        saveCachedLibrarySnapshot(scanResult)
                    }
                }.onFailure { throwable ->
                    _libraryState.update {
                        it.copy(
                            permissionStatus = permissionStatus,
                            isScanning = false,
                            errorMessage = throwable.message ?: "Failed to scan local media."
                        )
                    }
                }
            } while (pendingRescan)
        }
    }

    private fun recomputeVisibleState() {
        val scan = latestRawScan ?: return
        val permissionStatus = MediaPermissionHelper.getPermissionStatus(context)
        _libraryState.value = buildLibraryState(
            permissionStatus = permissionStatus,
            scanResult = scan,
            hiddenUris = latestHiddenUris
        )
    }

    private fun buildLibraryState(
        permissionStatus: MediaPermissionStatus,
        scanResult: MediaScanResult,
        hiddenUris: Set<String>
    ): MediaLibraryState {
        val (hiddenVideos, visibleVideos) = scanResult.videos.partition {
            it.contentUri.toString() in hiddenUris
        }
        val (hiddenAudios, visibleAudios) = scanResult.audios.partition {
            it.contentUri.toString() in hiddenUris
        }
        val hiddenCount = hiddenVideos.size + hiddenAudios.size

        val folders = buildFolderGroups(
            videos = visibleVideos,
            audios = visibleAudios,
            safStatuses = scanResult.safStatuses
        )

        return MediaLibraryState(
            permissionStatus = permissionStatus,
            videos = visibleVideos,
            audios = visibleAudios,
            folders = folders,
            safFolders = scanResult.safStatuses,
            hiddenVideos = hiddenVideos,
            hiddenAudios = hiddenAudios,
            hiddenCount = hiddenCount,
            isScanning = false,
            lastScanTimeMs = scanResult.scannedAtMs,
            errorMessage = null
        )
    }

    private fun buildFolderGroups(
        videos: List<VideoItem>,
        audios: List<AudioItem>,
        safStatuses: List<SafFolderStatus>
    ): List<FolderGroup> {
        val videosByFolder = videos.groupBy { it.folderKey }
        val audiosByFolder = audios.groupBy { it.folderKey }
        val safByKey = safStatuses.associateBy { "saf_folder_${it.treeUri}" }

        val allKeys = LinkedHashSet<String>().apply {
            addAll(videosByFolder.keys)
            addAll(audiosByFolder.keys)
            addAll(safByKey.keys)
        }

        return allKeys.map { key ->
            val folderVideos = videosByFolder[key].orEmpty()
            val folderAudios = audiosByFolder[key].orEmpty()
            val safStatus = safByKey[key]

            val firstVideo = folderVideos.firstOrNull()
            val firstAudio = folderAudios.firstOrNull()

            val name = safStatus?.displayName
                ?: firstVideo?.folderName
                ?: firstAudio?.folderName
                ?: "Folder"

            val origin = if (safStatus != null) {
                MediaOrigin.SAF_TREE
            } else {
                firstVideo?.sourceInfo?.origin ?: firstAudio?.sourceInfo?.origin ?: MediaOrigin.MEDIA_STORE
            }

            val relativePath = firstVideo?.sourceInfo?.relativePath ?: firstAudio?.sourceInfo?.relativePath
            val totalSize = folderVideos.sumOf { it.sizeBytes } + folderAudios.sumOf { it.sizeBytes }
            val latestMod = maxOf(
                folderVideos.maxOfOrNull { it.dateModifiedSec } ?: 0L,
                folderAudios.maxOfOrNull { it.dateModifiedSec } ?: 0L
            )

            FolderGroup(
                folderKey = key,
                name = name,
                origin = origin,
                relativePath = relativePath,
                safTreeUri = safStatus?.treeUri,
                videoCount = folderVideos.size,
                audioCount = folderAudios.size,
                totalSizeBytes = totalSize,
                latestModifiedSec = latestMod,
                isSafUnavailable = safStatus != null && !safStatus.isAccessible,
                safErrorReason = safStatus?.errorReason,
                videos = folderVideos,
                audios = folderAudios
            )
        }.sortedWith(
            compareByDescending<FolderGroup> { !it.isSafUnavailable }
                .thenByDescending { it.latestModifiedSec }
                .thenBy { it.name.lowercase() }
        )
    }

    suspend fun deleteMedia(
        uri: Uri,
        origin: MediaOrigin,
        directFilePath: String? = null
    ): MediaOpResult {
        val result = fileOperator.deleteMedia(uri, origin, directFilePath)
        if (result is MediaOpResult.Success) {
            executeIncrementalScan()
        }
        return result
    }

    suspend fun deleteOriginalsAfterVaultCopy(
        targets: List<Pair<Uri, MediaOrigin>>
    ) = fileOperator.deleteOriginalsAfterVaultCopy(targets)

    suspend fun continueApi29VaultDeleteAfterConsent(
        consentedUriString: String,
        remainingUriStrings: List<String>,
        priorFailedCount: Int
    ) = fileOperator.continueApi29VaultDeleteAfterConsent(
        consentedUriString = consentedUriString,
        remainingUriStrings = remainingUriStrings,
        priorFailedCount = priorFailedCount
    )

    suspend fun renameMedia(
        uri: Uri,
        origin: MediaOrigin,
        currentDisplayName: String,
        requestedName: String,
        directFilePath: String? = null
    ): MediaOpResult {
        val result = fileOperator.renameMedia(uri, origin, currentDisplayName, requestedName, directFilePath)
        if (result is MediaOpResult.Success) {
            executeIncrementalScan()
        }
        return result
    }

    suspend fun moveFileToDirectory(
        uri: Uri,
        origin: MediaOrigin,
        directFilePath: String?,
        displayName: String,
        mimeType: String?,
        destDir: File,
        onBytesCopied: (Long) -> Unit = {}
    ): Result<File> {
        val res = fileOperator.moveFileToDirectory(
            uri = uri,
            origin = origin,
            directFilePath = directFilePath,
            displayName = displayName,
            mimeType = mimeType,
            destDir = destDir,
            onBytesCopied = onBytesCopied
        )
        if (res.isSuccess) {
            executeIncrementalScan()
        }
        return res
    }

    suspend fun copyFileToDirectory(
        uri: Uri,
        directFilePath: String?,
        displayName: String,
        mimeType: String?,
        destDir: File,
        onBytesCopied: (Long) -> Unit = {}
    ): Result<File> {
        val res = fileOperator.copyFileToDirectory(
            uri = uri,
            directFilePath = directFilePath,
            displayName = displayName,
            mimeType = mimeType,
            destDir = destDir,
            onBytesCopied = onBytesCopied
        )
        if (res.isSuccess) {
            executeIncrementalScan()
        }
        return res
    }

    fun resolveDirectFile(uri: Uri, directFilePath: String?): File? =
        fileOperator.resolveDirectFile(uri, directFilePath)

    suspend fun hideMediaUris(uris: Collection<String>) {
        uris.forEach { uriStr ->
            preferencesRepository.hideMediaUri(uriStr)
        }
    }

    suspend fun completePendingOperation(operation: PendingMediaOperation): MediaOpResult {
        val result = when (operation) {
            is PendingMediaOperation.Delete -> fileOperator.completePendingDelete(operation.targetUri)
            is PendingMediaOperation.Rename -> fileOperator.completePendingRename(
                uri = operation.targetUri,
                newDisplayName = operation.newDisplayName
            )
        }
        if (result is MediaOpResult.Success) {
            executeIncrementalScan()
        }
        return result
    }

    fun buildRenamedPreview(currentDisplayName: String, requestedName: String): String? {
        return fileOperator.buildRenamedDisplayName(currentDisplayName, requestedName)
    }

    suspend fun addSafFolder(treeUri: Uri): Result<SafFolderStatus> {
        val statusResult = fileOperator.takeSafTreePermission(treeUri)
        statusResult.onSuccess { status ->
            preferencesRepository.addSafTreeUri(status.treeUri)
            executeIncrementalScan()
        }
        return statusResult
    }

    suspend fun removeSafFolder(treeUriString: String) {
        fileOperator.releaseSafTreePermission(treeUriString)
        preferencesRepository.removeSafTreeUri(treeUriString)
        executeIncrementalScan()
    }

    suspend fun hideMedia(uri: Uri) {
        preferencesRepository.hideMediaUri(uri.toString())
    }

    suspend fun unhideMedia(uri: Uri) {
        preferencesRepository.unhideMediaUri(uri.toString())
    }

    suspend fun unhideMediaUris(uris: Set<String>) {
        preferencesRepository.unhideMediaUris(uris)
    }

    suspend fun unhideAllMedia() {
        preferencesRepository.clearHiddenMediaUris()
    }

    private suspend fun loadCachedLibrarySnapshot() {
        val cacheFile = File(context.filesDir, LIBRARY_CACHE_FILE_NAME)
        if (!cacheFile.exists()) return
        val cachedScan = runCatching {
            val raw = cacheFile.readText()
            if (raw.isBlank()) return@runCatching null
            val root = JSONObject(raw)
            val videos = parseCachedVideos(root.optJSONArray("videos"))
            val audios = parseCachedAudios(root.optJSONArray("audios"))
            MediaScanResult(
                videos = videos,
                audios = audios,
                safStatuses = emptyList(),
                scannedAtMs = root.optLong("scannedAtMs", 0L)
            )
        }.getOrNull() ?: return

        val hidden = runCatching { preferencesRepository.hiddenMediaUrisFlow.first() }.getOrDefault(emptySet())
        val perm = MediaPermissionHelper.getPermissionStatus(context)
        withContext(Dispatchers.Main.immediate) {
            if (latestRawScan == null) {
                latestRawScan = cachedScan
                latestHiddenUris = hidden
                _libraryState.value = buildLibraryState(
                    permissionStatus = perm,
                    scanResult = cachedScan,
                    hiddenUris = hidden
                )
            }
        }
    }

    private fun saveCachedLibrarySnapshot(scanResult: MediaScanResult) {
        runCatching {
            val root = JSONObject().apply {
                put("scannedAtMs", scanResult.scannedAtMs)
                put("videos", serializeCachedVideos(scanResult.videos))
                put("audios", serializeCachedAudios(scanResult.audios))
            }
            val target = File(context.filesDir, LIBRARY_CACHE_FILE_NAME)
            val tmp = File(context.filesDir, "$LIBRARY_CACHE_FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString())
                tmp.delete()
            }
        }
    }

    private fun serializeCachedVideos(items: List<VideoItem>): JSONArray {
        return JSONArray().apply {
            items.take(MAX_CACHED_ITEMS).forEach { v ->
                put(
                    JSONObject().apply {
                        put("id", v.id)
                        put("msId", v.mediaStoreId ?: -1L)
                        put("uri", v.contentUri.toString())
                        put("title", v.title)
                        put("name", v.displayName)
                        put("mime", v.mimeType ?: "")
                        put("dur", v.durationMs)
                        put("size", v.sizeBytes)
                        put("added", v.dateAddedSec)
                        put("mod", v.dateModifiedSec)
                        put("w", v.width)
                        put("h", v.height)
                        put("br", v.bitrate ?: -1L)
                        put("fn", v.folderName)
                        put("fk", v.folderKey)
                        put("path", v.directFilePath ?: "")
                        put("orig", v.sourceInfo.origin.name)
                        put("vol", v.sourceInfo.volumeName ?: "")
                        put("rel", v.sourceInfo.relativePath ?: "")
                        put("buck", v.sourceInfo.bucketDisplayName ?: "")
                        put("saf", v.sourceInfo.safTreeUri ?: "")
                        put("loc", v.sourceInfo.displayLocation)
                    }
                )
            }
        }
    }

    private fun parseCachedVideos(arr: JSONArray?): List<VideoItem> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val uriStr = o.optString("uri")
                if (uriStr.isBlank()) continue
                val uri = Uri.parse(uriStr)
                val origin = runCatching {
                    MediaOrigin.valueOf(o.optString("orig", MediaOrigin.MEDIA_STORE.name))
                }.getOrDefault(MediaOrigin.MEDIA_STORE)
                add(
                    VideoItem(
                        id = o.optString("id"),
                        mediaStoreId = o.optLong("msId", -1L).takeIf { it >= 0L },
                        contentUri = uri,
                        title = o.optString("title"),
                        displayName = o.optString("name"),
                        mimeType = o.optString("mime").takeIf { it.isNotBlank() },
                        durationMs = o.optLong("dur", 0L),
                        sizeBytes = o.optLong("size", 0L),
                        dateAddedSec = o.optLong("added", 0L),
                        dateModifiedSec = o.optLong("mod", 0L),
                        width = o.optInt("w", 0),
                        height = o.optInt("h", 0),
                        bitrate = o.optLong("br", -1L).takeIf { it > 0L },
                        folderName = o.optString("fn", "Movies"),
                        folderKey = o.optString("fk"),
                        directFilePath = o.optString("path").takeIf { it.isNotBlank() },
                        sourceInfo = MediaSourceInfo(
                            origin = origin,
                            uriString = uriStr,
                            authority = uri.authority,
                            volumeName = o.optString("vol").takeIf { it.isNotBlank() },
                            relativePath = o.optString("rel").takeIf { it.isNotBlank() },
                            bucketDisplayName = o.optString("buck").takeIf { it.isNotBlank() },
                            safTreeUri = o.optString("saf").takeIf { it.isNotBlank() },
                            displayLocation = o.optString("loc", "Storage")
                        )
                    )
                )
            }
        }
    }

    private fun serializeCachedAudios(items: List<AudioItem>): JSONArray {
        return JSONArray().apply {
            items.take(MAX_CACHED_ITEMS).forEach { a ->
                put(
                    JSONObject().apply {
                        put("id", a.id)
                        put("msId", a.mediaStoreId ?: -1L)
                        put("uri", a.contentUri.toString())
                        put("title", a.title)
                        put("name", a.displayName)
                        put("artist", a.artist ?: "")
                        put("album", a.album ?: "")
                        put("mime", a.mimeType ?: "")
                        put("dur", a.durationMs)
                        put("size", a.sizeBytes)
                        put("added", a.dateAddedSec)
                        put("mod", a.dateModifiedSec)
                        put("fn", a.folderName)
                        put("fk", a.folderKey)
                        put("path", a.directFilePath ?: "")
                        put("orig", a.sourceInfo.origin.name)
                        put("vol", a.sourceInfo.volumeName ?: "")
                        put("rel", a.sourceInfo.relativePath ?: "")
                        put("buck", a.sourceInfo.bucketDisplayName ?: "")
                        put("saf", a.sourceInfo.safTreeUri ?: "")
                        put("loc", a.sourceInfo.displayLocation)
                    }
                )
            }
        }
    }

    private fun parseCachedAudios(arr: JSONArray?): List<AudioItem> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val uriStr = o.optString("uri")
                if (uriStr.isBlank()) continue
                val uri = Uri.parse(uriStr)
                val origin = runCatching {
                    MediaOrigin.valueOf(o.optString("orig", MediaOrigin.MEDIA_STORE.name))
                }.getOrDefault(MediaOrigin.MEDIA_STORE)
                add(
                    AudioItem(
                        id = o.optString("id"),
                        mediaStoreId = o.optLong("msId", -1L).takeIf { it >= 0L },
                        contentUri = uri,
                        title = o.optString("title"),
                        displayName = o.optString("name"),
                        artist = o.optString("artist").takeIf { it.isNotBlank() },
                        album = o.optString("album").takeIf { it.isNotBlank() },
                        mimeType = o.optString("mime").takeIf { it.isNotBlank() },
                        durationMs = o.optLong("dur", 0L),
                        sizeBytes = o.optLong("size", 0L),
                        dateAddedSec = o.optLong("added", 0L),
                        dateModifiedSec = o.optLong("mod", 0L),
                        folderName = o.optString("fn", "Audio"),
                        folderKey = o.optString("fk"),
                        directFilePath = o.optString("path").takeIf { it.isNotBlank() },
                        sourceInfo = MediaSourceInfo(
                            origin = origin,
                            uriString = uriStr,
                            authority = uri.authority,
                            volumeName = o.optString("vol").takeIf { it.isNotBlank() },
                            relativePath = o.optString("rel").takeIf { it.isNotBlank() },
                            bucketDisplayName = o.optString("buck").takeIf { it.isNotBlank() },
                            safTreeUri = o.optString("saf").takeIf { it.isNotBlank() },
                            displayLocation = o.optString("loc", "Storage")
                        )
                    )
                )
            }
        }
    }

    companion object {
        private const val OBSERVER_DEBOUNCE_MS = 800L
        private const val LIBRARY_CACHE_FILE_NAME = "media_library_cache.json"
        private const val MAX_CACHED_ITEMS = 600
    }
}
