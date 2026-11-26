package com.ovsplay.app.ui.screens.home

import android.app.Activity
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ovsplay.app.core.permissions.MediaPermissionState
import com.ovsplay.app.core.permissions.MediaPermissionStatus
import com.ovsplay.app.core.preferences.ResumePositionEntry
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.core.preferences.UserSettings
import com.ovsplay.app.core.security.AppLockManager
import com.ovsplay.app.core.updater.GitHubUpdateManager
import com.ovsplay.app.core.updater.UpdateCheckState
import com.ovsplay.app.data.local.repository.MediaLibraryState
import com.ovsplay.app.data.local.repository.MediaRepository
import com.ovsplay.app.data.local.scanner.MediaOpResult
import com.ovsplay.app.data.local.scanner.PendingMediaOperation
import com.ovsplay.app.domain.model.AudioItem
import com.ovsplay.app.domain.model.DuplicateConfidence
import com.ovsplay.app.domain.model.FolderGroup
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.MediaSourceInfo
import com.ovsplay.app.domain.model.SafFolderStatus
import com.ovsplay.app.domain.model.SortConfig
import com.ovsplay.app.domain.model.SortDirection
import com.ovsplay.app.domain.model.SortField
import com.ovsplay.app.domain.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HomeTab(val label: String) {
    VIDEOS("Videos"),
    FOLDERS("Folders"),
    AUDIO("Audio")
}

enum class HomeViewMode {
    LIST,
    GRID
}

sealed interface MediaEntry {
    val id: String
    val contentUri: Uri
    val title: String
    val displayName: String
    val mimeType: String?
    val durationMs: Long
    val sizeBytes: Long
    val dateAddedSec: Long
    val dateModifiedSec: Long
    val folderName: String
    val sourceInfo: MediaSourceInfo
    val duplicateConfidence: DuplicateConfidence?
    val partialSha256: String?

    data class Video(val item: VideoItem) : MediaEntry {
        override val id: String get() = item.id
        override val contentUri: Uri get() = item.contentUri
        override val title: String get() = item.title
        override val displayName: String get() = item.displayName
        override val mimeType: String? get() = item.mimeType
        override val durationMs: Long get() = item.durationMs
        override val sizeBytes: Long get() = item.sizeBytes
        override val dateAddedSec: Long get() = item.dateAddedSec
        override val dateModifiedSec: Long get() = item.dateModifiedSec
        override val folderName: String get() = item.folderName
        override val sourceInfo: MediaSourceInfo get() = item.sourceInfo
        override val duplicateConfidence: DuplicateConfidence? get() = item.duplicateConfidence
        override val partialSha256: String? get() = item.partialSha256
    }

    data class Audio(val item: AudioItem) : MediaEntry {
        override val id: String get() = item.id
        override val contentUri: Uri get() = item.contentUri
        override val title: String get() = item.title
        override val displayName: String get() = item.displayName
        override val mimeType: String? get() = item.mimeType
        override val durationMs: Long get() = item.durationMs
        override val sizeBytes: Long get() = item.sizeBytes
        override val dateAddedSec: Long get() = item.dateAddedSec
        override val dateModifiedSec: Long get() = item.dateModifiedSec
        override val folderName: String get() = item.folderName
        override val sourceInfo: MediaSourceInfo get() = item.sourceInfo
        override val duplicateConfidence: DuplicateConfidence? get() = item.duplicateConfidence
        override val partialSha256: String? get() = item.partialSha256
    }
}

data class ContinueWatchingItem(
    val video: VideoItem,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val remainingMs: Long
        get() = (durationMs - positionMs).coerceAtLeast(0L)
}

data class HomeUiState(
    val permissionStatus: MediaPermissionStatus = MediaPermissionStatus(
        state = MediaPermissionState.DENIED,
        canReadVideos = false,
        canReadAudio = false,
        isPartialVisualAccess = false
    ),
    val selectedTab: HomeTab = HomeTab.VIDEOS,
    val viewMode: HomeViewMode = HomeViewMode.LIST,
    val searchQuery: String = "",
    val sortConfig: SortConfig = SortConfig(),
    val selectedFolderKey: String? = null,
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val videos: List<VideoItem> = emptyList(),
    val audios: List<AudioItem> = emptyList(),
    val folders: List<FolderGroup> = emptyList(),
    val activeFolder: FolderGroup? = null,
    val safFolders: List<SafFolderStatus> = emptyList(),
    val hiddenEntries: List<MediaEntry> = emptyList(),
    val hiddenCount: Int = 0,
    val isScanning: Boolean = false,
    val showContinueWatching: Boolean = true,
    val autoPipOnExit: Boolean = true,
    val resumePlaybackAutomatically: Boolean = true,
    val userSettings: UserSettings = UserSettings(),
    val lockedFoldersInVault: List<FolderGroup> = emptyList(),
    val lockedVideosInVault: List<VideoItem> = emptyList(),
    val isPrivateVaultUnlocked: Boolean = false,
    val privateVaultFolder: FolderGroup? = null,
    val isUpdateAvailable: Boolean = false,
    val updateState: UpdateCheckState = UpdateCheckState(),
    val errorMessage: String? = null
)

sealed interface HomeEvent {
    data class LaunchIntentSender(val intentSender: IntentSender) : HomeEvent
    data class ShowMessage(
        val message: String,
        val undoHideUri: Uri? = null
    ) : HomeEvent
}

private data class HomeFilterControls(
    val selectedTab: HomeTab = HomeTab.VIDEOS,
    val viewMode: HomeViewMode = HomeViewMode.LIST,
    val searchQuery: String = "",
    val sortConfig: SortConfig = SortConfig(),
    val selectedFolderKey: String? = null,
    val isPrivateVaultUnlocked: Boolean = false,
    val privateSelectedFolderKey: String? = null
)

class HomeViewModel(
    private val mediaRepository: MediaRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val appLockManager: AppLockManager,
    private val updateManager: GitHubUpdateManager
) : ViewModel() {

    private val controls = MutableStateFlow(HomeFilterControls())
    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    private var pendingOperation: PendingMediaOperation? = null

    val uiState: StateFlow<HomeUiState> = combine(
        mediaRepository.libraryState,
        preferencesRepository.settingsFlow,
        preferencesRepository.resumePositionsFlow,
        combine(controls, updateManager.state) { ctrl, upd -> ctrl to upd }
    ) { lib, settings: UserSettings, resumeEntries, (ctrl, updateState) ->
        buildUiState(lib, settings, resumeEntries, ctrl, updateState)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(
            permissionStatus = mediaRepository.libraryState.value.permissionStatus
        )
    )

    private fun buildUiState(
        lib: MediaLibraryState,
        settings: UserSettings,
        resumeEntries: List<ResumePositionEntry>,
        ctrl: HomeFilterControls,
        updateState: UpdateCheckState
    ): HomeUiState {
        val lockedFolderSet = settings.lockedFolderKeys
        val lockedMediaSet = settings.lockedMediaUris

        val query = ctrl.searchQuery.trim()
        val filteredVideos = sortVideos(
            lib.videos.filter { video ->
                video.folderKey !in lockedFolderSet &&
                    video.contentUri.toString() !in lockedMediaSet &&
                    (query.isEmpty() ||
                        video.title.contains(query, ignoreCase = true) ||
                        video.displayName.contains(query, ignoreCase = true) ||
                        video.folderName.contains(query, ignoreCase = true))
            },
            ctrl.sortConfig
        )

        val filteredAudios = sortAudios(
            lib.audios.filter { audio ->
                audio.folderKey !in lockedFolderSet &&
                    audio.contentUri.toString() !in lockedMediaSet &&
                    (query.isEmpty() ||
                        audio.title.contains(query, ignoreCase = true) ||
                        audio.displayName.contains(query, ignoreCase = true) ||
                        (audio.artist?.contains(query, ignoreCase = true) == true) ||
                        (audio.album?.contains(query, ignoreCase = true) == true) ||
                        audio.folderName.contains(query, ignoreCase = true))
            },
            ctrl.sortConfig
        )

        // Completely hide locked folders and sanitize out individually locked videos from public folders
        val filteredFolders = sortFolders(
            lib.folders
                .filter { folder -> folder.folderKey !in lockedFolderSet }
                .mapNotNull { folder ->
                    val pubVideos = folder.videos.filter { it.contentUri.toString() !in lockedMediaSet }
                    val pubAudios = folder.audios.filter { it.contentUri.toString() !in lockedMediaSet }
                    if (pubVideos.isEmpty() && pubAudios.isEmpty() && !folder.isSafUnavailable) {
                        null
                    } else {
                        folder.copy(
                            videos = pubVideos,
                            audios = pubAudios,
                            videoCount = pubVideos.size,
                            audioCount = pubAudios.size,
                            totalSizeBytes = pubVideos.sumOf { it.sizeBytes } + pubAudios.sumOf { it.sizeBytes }
                        )
                    }
                }
                .filter { folder ->
                    query.isEmpty() ||
                        folder.name.contains(query, ignoreCase = true) ||
                        (folder.relativePath?.contains(query, ignoreCase = true) == true)
                },
            ctrl.sortConfig
        )

        val rawActiveFolder = ctrl.selectedFolderKey?.let { key ->
            if (key in lockedFolderSet) null
            else lib.folders.firstOrNull { it.folderKey == key }
        }
        val activeFolder = rawActiveFolder?.let { folder ->
            val fVideos = sortVideos(
                folder.videos.filter { video ->
                    video.contentUri.toString() !in lockedMediaSet &&
                        (query.isEmpty() ||
                            video.title.contains(query, ignoreCase = true) ||
                            video.displayName.contains(query, ignoreCase = true))
                },
                ctrl.sortConfig
            )
            val fAudios = sortAudios(
                folder.audios.filter { audio ->
                    audio.contentUri.toString() !in lockedMediaSet &&
                        (query.isEmpty() ||
                            audio.title.contains(query, ignoreCase = true) ||
                            audio.displayName.contains(query, ignoreCase = true) ||
                            (audio.artist?.contains(query, ignoreCase = true) == true))
                },
                ctrl.sortConfig
            )
            folder.copy(videos = fVideos, audios = fAudios)
        }

        val videosByUri = lib.videos
            .filter { it.folderKey !in lockedFolderSet && it.contentUri.toString() !in lockedMediaSet }
            .associateBy { it.contentUri.toString() }
        val continueWatching = if (settings.showContinueWatching) {
            resumeEntries.mapNotNull { entry ->
                val video = videosByUri[entry.uriString] ?: return@mapNotNull null
                val effectiveDuration = video.durationMs.takeIf { it > 0L } ?: entry.durationMs
                if (effectiveDuration <= 0L) return@mapNotNull null
                val ratio = entry.positionMs.toFloat() / effectiveDuration.toFloat()
                if (entry.positionMs > 5_000L && ratio < 0.95f) {
                    ContinueWatchingItem(
                        video = video,
                        positionMs = entry.positionMs,
                        durationMs = effectiveDuration,
                        updatedAtMs = entry.updatedAtMs
                    )
                } else {
                    null
                }
            }.sortedByDescending { it.updatedAtMs }
        } else {
            emptyList()
        }

        val lockedFoldersInVault = lib.folders.filter { it.folderKey in lockedFolderSet }
        val lockedVideosInVault = lib.videos.filter { it.contentUri.toString() in lockedMediaSet }
        val privateVaultFolder = ctrl.privateSelectedFolderKey?.let { key ->
            lib.folders.firstOrNull { it.folderKey == key }
        }

        val hiddenEntries: List<MediaEntry> = (
            lib.hiddenVideos.map { MediaEntry.Video(it) } +
                lib.hiddenAudios.map { MediaEntry.Audio(it) }
            ).sortedBy { it.title.lowercase() }

        return HomeUiState(
            permissionStatus = lib.permissionStatus,
            selectedTab = ctrl.selectedTab,
            viewMode = ctrl.viewMode,
            searchQuery = ctrl.searchQuery,
            sortConfig = ctrl.sortConfig,
            selectedFolderKey = if (rawActiveFolder != null) ctrl.selectedFolderKey else null,
            continueWatching = continueWatching,
            videos = filteredVideos,
            audios = filteredAudios,
            folders = filteredFolders,
            activeFolder = activeFolder,
            safFolders = lib.safFolders,
            hiddenEntries = hiddenEntries,
            hiddenCount = lib.hiddenCount,
            isScanning = lib.isScanning,
            showContinueWatching = settings.showContinueWatching,
            autoPipOnExit = settings.autoPipOnExit,
            resumePlaybackAutomatically = settings.resumePlaybackAutomatically,
            userSettings = settings,
            lockedFoldersInVault = lockedFoldersInVault,
            lockedVideosInVault = lockedVideosInVault,
            isPrivateVaultUnlocked = ctrl.isPrivateVaultUnlocked,
            privateVaultFolder = privateVaultFolder,
            isUpdateAvailable = updateState.isUpdateAvailable,
            updateState = updateState,
            errorMessage = lib.errorMessage
        )
    }

    fun onTabSelected(tab: HomeTab) {
        controls.update {
            it.copy(
                selectedTab = tab,
                selectedFolderKey = if (tab == HomeTab.FOLDERS) it.selectedFolderKey else null
            )
        }
    }

    fun onToggleViewMode() {
        controls.update {
            val next = if (it.viewMode == HomeViewMode.LIST) HomeViewMode.GRID else HomeViewMode.LIST
            it.copy(viewMode = next)
        }
    }

    fun onAutoPipOnExitToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAutoPipOnExit(enabled)
        }
    }

    fun onShowContinueWatchingToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateShowContinueWatching(enabled)
        }
    }

    fun onAutoResumeToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateResumeAutomatically(enabled)
        }
    }

    fun onSavePrivatePin(pin: String, message: String = "Private Folder PIN saved.") {
        viewModelScope.launch {
            val payload = withContext(Dispatchers.Default) {
                appLockManager.createEncryptedPinPayload(pin)
            }
            preferencesRepository.savePrivatePinPayload(payload)
            _events.emit(HomeEvent.ShowMessage(message))
        }
    }

    fun verifyPin(pin: String): Boolean {
        val payload = uiState.value.userSettings.encryptedPinPayload
        return appLockManager.verifyPin(pin, payload)
    }

    fun onBiometricLockToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAppLockBiometric(enabled)
        }
    }

    fun onEnterPrivateVault() {
        controls.update { it.copy(isPrivateVaultUnlocked = true, privateSelectedFolderKey = null) }
    }

    fun onExitPrivateVault() {
        controls.update {
            it.copy(
                isPrivateVaultUnlocked = false,
                privateSelectedFolderKey = null,
                selectedTab = HomeTab.VIDEOS,
                selectedFolderKey = null,
                searchQuery = ""
            )
        }
    }

    fun onStealthBackgroundExit() {
        controls.update { current ->
            if (current.isPrivateVaultUnlocked) {
                current.copy(
                    isPrivateVaultUnlocked = false,
                    privateSelectedFolderKey = null,
                    selectedTab = HomeTab.VIDEOS,
                    selectedFolderKey = null,
                    searchQuery = ""
                )
            } else {
                current.copy(
                    isPrivateVaultUnlocked = false,
                    privateSelectedFolderKey = null
                )
            }
        }
    }

    fun isMediaUriInPrivateVault(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val current = uiState.value
        val settings = current.userSettings
        if (uriString in settings.lockedMediaUris) return true
        val videoFolderKey = mediaRepository.libraryState.value.videos
            .firstOrNull { it.contentUri.toString() == uriString }
            ?.folderKey
        return videoFolderKey != null && videoFolderKey in settings.lockedFolderKeys
    }

    fun onPrivateFolderClicked(folderKey: String) {
        controls.update { it.copy(privateSelectedFolderKey = folderKey) }
    }

    fun onBackFromPrivateFolder() {
        controls.update { it.copy(privateSelectedFolderKey = null) }
    }

    fun onLockFolderToPrivate(folderKey: String, folderName: String) {
        viewModelScope.launch {
            preferencesRepository.lockFolderKey(folderKey)
            _events.emit(HomeEvent.ShowMessage("Moved \"$folderName\" to Private Folder"))
        }
    }

    fun onUnlockFolderFromPrivate(folderKey: String, folderName: String) {
        viewModelScope.launch {
            preferencesRepository.unlockFolderKey(folderKey)
            _events.emit(HomeEvent.ShowMessage("Unlocked \"$folderName\" to public library"))
        }
    }

    fun onLockMediaToPrivate(entry: MediaEntry) {
        viewModelScope.launch {
            preferencesRepository.lockMediaUri(entry.contentUri.toString())
            _events.emit(HomeEvent.ShowMessage("Moved \"${entry.displayName}\" to Private Folder"))
        }
    }

    fun onUnlockVideoFromPrivate(video: VideoItem) {
        viewModelScope.launch {
            preferencesRepository.unlockMediaUri(video.contentUri.toString())
            _events.emit(HomeEvent.ShowMessage("Restored \"${video.displayName}\" to public library"))
        }
    }

    fun onSearchQueryChanged(query: String) {
        controls.update { it.copy(searchQuery = query) }
    }

    fun onSortFieldSelected(field: SortField) {
        controls.update { current ->
            val newDirection = if (current.sortConfig.field == field) {
                if (current.sortConfig.direction == SortDirection.DESCENDING) {
                    SortDirection.ASCENDING
                } else {
                    SortDirection.DESCENDING
                }
            } else {
                if (field == SortField.NAME) SortDirection.ASCENDING else SortDirection.DESCENDING
            }
            current.copy(sortConfig = SortConfig(field = field, direction = newDirection))
        }
    }

    fun onToggleSortDirection() {
        controls.update { current ->
            val nextDir = if (current.sortConfig.direction == SortDirection.DESCENDING) {
                SortDirection.ASCENDING
            } else {
                SortDirection.DESCENDING
            }
            current.copy(sortConfig = current.sortConfig.copy(direction = nextDir))
        }
    }

    fun onFolderClicked(folderKey: String) {
        controls.update { it.copy(selectedFolderKey = folderKey) }
    }

    fun onBackFromFolder() {
        controls.update { it.copy(selectedFolderKey = null) }
    }

    fun onPermissionsResult() {
        mediaRepository.refreshLibrary()
    }

    fun onRefreshRequested() {
        mediaRepository.refreshLibrary()
    }

    fun onSafFolderPicked(treeUri: Uri?) {
        if (treeUri == null) {
            _events.tryEmit(HomeEvent.ShowMessage("Folder selection cancelled."))
            return
        }
        viewModelScope.launch {
            mediaRepository.addSafFolder(treeUri)
                .onSuccess { status ->
                    _events.emit(HomeEvent.ShowMessage("Added folder: ${status.displayName}"))
                }
                .onFailure { error ->
                    _events.emit(
                        HomeEvent.ShowMessage(
                            error.message ?: "Unable to persist folder access."
                        )
                    )
                }
        }
    }

    fun onRemoveSafFolder(treeUriString: String) {
        viewModelScope.launch {
            mediaRepository.removeSafFolder(treeUriString)
            _events.emit(HomeEvent.ShowMessage("Folder removed from library."))
        }
    }

    fun buildRenamedPreview(currentDisplayName: String, requestedName: String): String? {
        return mediaRepository.buildRenamedPreview(currentDisplayName, requestedName)
    }

    fun onRenameRequested(entry: MediaEntry, requestedName: String) {
        viewModelScope.launch {
            when (
                val result = mediaRepository.renameMedia(
                    uri = entry.contentUri,
                    origin = entry.sourceInfo.origin,
                    currentDisplayName = entry.displayName,
                    requestedName = requestedName
                )
            ) {
                is MediaOpResult.Success -> {
                    _events.emit(HomeEvent.ShowMessage("Renamed successfully."))
                }

                is MediaOpResult.RequiresUserConsent -> {
                    pendingOperation = result.pendingOperation
                    _events.emit(HomeEvent.LaunchIntentSender(result.intentSender))
                }

                is MediaOpResult.Error -> {
                    _events.emit(HomeEvent.ShowMessage(result.message))
                }
            }
        }
    }

    fun onDeleteRequested(entry: MediaEntry) {
        viewModelScope.launch {
            when (
                val result = mediaRepository.deleteMedia(
                    uri = entry.contentUri,
                    origin = entry.sourceInfo.origin
                )
            ) {
                is MediaOpResult.Success -> {
                    _events.emit(HomeEvent.ShowMessage("Deleted ${entry.displayName}."))
                }

                is MediaOpResult.RequiresUserConsent -> {
                    pendingOperation = result.pendingOperation
                    _events.emit(HomeEvent.LaunchIntentSender(result.intentSender))
                }

                is MediaOpResult.Error -> {
                    _events.emit(HomeEvent.ShowMessage(result.message))
                }
            }
        }
    }

    fun onConsentResult(resultCode: Int) {
        val op = pendingOperation
        pendingOperation = null

        if (op == null) return

        if (resultCode != Activity.RESULT_OK) {
            _events.tryEmit(HomeEvent.ShowMessage("Operation cancelled."))
            return
        }

        viewModelScope.launch {
            when (val result = mediaRepository.completePendingOperation(op)) {
                is MediaOpResult.Success -> {
                    val msg = when (op) {
                        is PendingMediaOperation.Delete -> "File deleted."
                        is PendingMediaOperation.Rename -> "Renamed to ${op.newDisplayName}."
                    }
                    _events.emit(HomeEvent.ShowMessage(msg))
                }

                is MediaOpResult.RequiresUserConsent -> {
                    pendingOperation = result.pendingOperation
                    _events.emit(HomeEvent.LaunchIntentSender(result.intentSender))
                }

                is MediaOpResult.Error -> {
                    _events.emit(HomeEvent.ShowMessage(result.message))
                }
            }
        }
    }

    fun onHideRequested(entry: MediaEntry) {
        viewModelScope.launch {
            mediaRepository.hideMedia(entry.contentUri)
            _events.emit(
                HomeEvent.ShowMessage(
                    message = "Hidden \"${entry.displayName}\" from OVSPlay",
                    undoHideUri = entry.contentUri
                )
            )
        }
    }

    fun onUndoHide(uri: Uri) {
        viewModelScope.launch {
            mediaRepository.unhideMedia(uri)
        }
    }

    fun onUnhideSelected(uris: Set<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            mediaRepository.unhideMediaUris(uris)
            _events.emit(HomeEvent.ShowMessage("Restored ${uris.size} hidden item(s)."))
        }
    }

    fun onUnhideAll() {
        viewModelScope.launch {
            mediaRepository.unhideAllMedia()
            _events.emit(HomeEvent.ShowMessage("Restored all hidden items."))
        }
    }

    private fun sortVideos(items: List<VideoItem>, config: SortConfig): List<VideoItem> {
        val comparator = when (config.field) {
            SortField.DATE -> compareBy<VideoItem> { it.dateModifiedSec }.thenBy { it.title.lowercase() }
            SortField.NAME -> compareBy<VideoItem> { it.displayName.lowercase() }
            SortField.DURATION -> compareBy<VideoItem> { it.durationMs }.thenBy { it.displayName.lowercase() }
            SortField.SIZE -> compareBy<VideoItem> { it.sizeBytes }.thenBy { it.displayName.lowercase() }
        }
        return if (config.direction == SortDirection.DESCENDING) {
            items.sortedWith(comparator.reversed())
        } else {
            items.sortedWith(comparator)
        }
    }

    private fun sortAudios(items: List<AudioItem>, config: SortConfig): List<AudioItem> {
        val comparator = when (config.field) {
            SortField.DATE -> compareBy<AudioItem> { it.dateModifiedSec }.thenBy { it.title.lowercase() }
            SortField.NAME -> compareBy<AudioItem> { it.displayName.lowercase() }
            SortField.DURATION -> compareBy<AudioItem> { it.durationMs }.thenBy { it.displayName.lowercase() }
            SortField.SIZE -> compareBy<AudioItem> { it.sizeBytes }.thenBy { it.displayName.lowercase() }
        }
        return if (config.direction == SortDirection.DESCENDING) {
            items.sortedWith(comparator.reversed())
        } else {
            items.sortedWith(comparator)
        }
    }

    private fun sortFolders(items: List<FolderGroup>, config: SortConfig): List<FolderGroup> {
        val baseComparator = when (config.field) {
            SortField.DATE -> compareBy<FolderGroup> { it.latestModifiedSec }.thenBy { it.name.lowercase() }
            SortField.NAME -> compareBy<FolderGroup> { it.name.lowercase() }
            SortField.DURATION -> compareBy<FolderGroup> { it.totalItemCount }.thenBy { it.name.lowercase() }
            SortField.SIZE -> compareBy<FolderGroup> { it.totalSizeBytes }.thenBy { it.name.lowercase() }
        }
        val directed = if (config.direction == SortDirection.DESCENDING) {
            baseComparator.reversed()
        } else {
            baseComparator
        }
        return items.sortedWith(
            compareBy<FolderGroup> { it.isSafUnavailable }.then(directed)
        )
    }

    companion object {
        fun provideFactory(
            mediaRepository: MediaRepository,
            preferencesRepository: UserPreferencesRepository,
            appLockManager: AppLockManager,
            updateManager: GitHubUpdateManager
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(
                        mediaRepository = mediaRepository,
                        preferencesRepository = preferencesRepository,
                        appLockManager = appLockManager,
                        updateManager = updateManager
                    ) as T
                }
            }
    }
}
