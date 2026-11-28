package com.ovsplay.app.data.local.repository

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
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
 * foreground-scoped ContentObservers (debounced at 400ms), and file operations.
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
            scheduleDebouncedRefresh()
        }
    }

    init {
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
        if (latestRawScan == null || permissionChanged) {
            refreshLibrary()
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        unregisterMediaObservers()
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

                val result = runCatching {
                    scanner.scan(
                        permissionStatus = permissionStatus,
                        safTreeUris = safUris
                    )
                }

                result.onSuccess { scanResult ->
                    latestRawScan = scanResult
                    val built = buildLibraryState(
                        permissionStatus = permissionStatus,
                        scanResult = scanResult,
                        hiddenUris = hiddenUris
                    )
                    _libraryState.value = built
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

    suspend fun deleteMedia(uri: Uri, origin: MediaOrigin): MediaOpResult {
        val result = fileOperator.deleteMedia(uri, origin)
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
        requestedName: String
    ): MediaOpResult {
        val result = fileOperator.renameMedia(uri, origin, currentDisplayName, requestedName)
        if (result is MediaOpResult.Success) {
            executeIncrementalScan()
        }
        return result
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

    companion object {
        private const val OBSERVER_DEBOUNCE_MS = 400L
    }
}
