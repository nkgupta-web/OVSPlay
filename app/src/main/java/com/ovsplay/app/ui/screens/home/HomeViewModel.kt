package com.ovsplay.app.ui.screens.home

import android.app.Activity
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ovsplay.app.core.permissions.MediaPermissionState
import com.ovsplay.app.core.permissions.MediaPermissionStatus
import com.ovsplay.app.core.preferences.BadgePreferences
import com.ovsplay.app.core.preferences.ResumePositionEntry
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.core.preferences.UserPlaylist
import com.ovsplay.app.core.preferences.UserSettings
import com.ovsplay.app.ui.theme.LayoutPreset
import com.ovsplay.app.ui.theme.ThumbnailSize
import com.ovsplay.app.core.security.AppLockManager
import com.ovsplay.app.core.updater.GitHubUpdateManager
import com.ovsplay.app.core.updater.UpdateCheckState
import com.ovsplay.app.data.local.repository.MediaLibraryState
import com.ovsplay.app.data.local.repository.MediaRepository
import com.ovsplay.app.data.local.scanner.MediaOpResult
import com.ovsplay.app.data.local.scanner.PendingMediaOperation
import com.ovsplay.app.data.local.scanner.VaultOriginalDeleteResult
import com.ovsplay.app.data.local.vault.PrivateVaultStorage
import com.ovsplay.app.data.local.vault.VaultEntry
import com.ovsplay.app.data.local.vault.VaultStorageSummary
import com.ovsplay.app.data.local.vault.VaultTransferProgress
import com.ovsplay.app.domain.VideoSeriesGroup
import com.ovsplay.app.domain.VideoSeriesParser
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
import java.io.File

enum class HomeTab(val label: String) {
    VIDEOS("Videos"),
    FOLDERS("Folders"),
    AUDIO("Audio"),
    MORE("More"),
    VAULT("Vault")
}

enum class VideoFilterPreset(val label: String) {
    ALL("All"),
    CONTINUE("Continue"),
    RECENT("Recent"),
    UNWATCHED("Unwatched"),
    SERIES("Series"),
    FOUR_K("4K")
}

enum class AudioSubTab(val label: String) {
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders"),
    PLAYLISTS("Playlists"),
    FAVORITES("Favorites"),
    RECENT("Recent")
}

fun shouldIncludeAudioItem(
    durationMs: Long,
    folderKey: String,
    hideShortClips: Boolean,
    excludedFolderKeys: Set<String>,
    minDurationMs: Long = 30_000L
): Boolean {
    val notExcluded = folderKey !in excludedFolderKeys
    val passesDuration = !hideShortClips || durationMs <= 0L || durationMs >= minDurationMs
    return notExcluded && passesDuration
}

fun filterLibraryAudios(
    audios: List<AudioItem>,
    hideShortClips: Boolean,
    excludedFolderKeys: Set<String>,
    minDurationMs: Long = 30_000L
): List<AudioItem> {
    return audios.filter { audio ->
        shouldIncludeAudioItem(
            durationMs = audio.durationMs,
            folderKey = audio.folderKey,
            hideShortClips = hideShortClips,
            excludedFolderKeys = excludedFolderKeys,
            minDurationMs = minDurationMs
        )
    }
}

data class AudioCollectionGroup(
    val key: String,
    val title: String,
    val subtitle: String?,
    val audios: List<AudioItem>
)

enum class HomeBackAction {
    DISMISS_MODAL_OR_DIALOG,
    EXIT_MULTI_SELECT,
    CLOSE_SEARCH,
    EXIT_PRIVATE_VAULT_FOLDER,
    EXIT_PRIVATE_VAULT,
    POP_SERIES_DETAIL,
    POP_FOLDER_DETAIL,
    POP_AUDIO_SUB_DETAIL,
    RETURN_TO_VIDEOS_TAB,
    ALLOW_SYSTEM_EXIT
}

fun resolveHomeBackAction(
    hasActiveModalOrDialog: Boolean,
    isSelectionMode: Boolean,
    isSearchOpen: Boolean,
    isPrivateVaultUnlocked: Boolean,
    hasPrivateVaultFolder: Boolean,
    hasActiveSeries: Boolean,
    hasActiveFolder: Boolean,
    hasActiveAudioDetail: Boolean,
    selectedTab: HomeTab
): HomeBackAction = when {
    hasActiveModalOrDialog -> HomeBackAction.DISMISS_MODAL_OR_DIALOG
    isSelectionMode -> HomeBackAction.EXIT_MULTI_SELECT
    isSearchOpen -> HomeBackAction.CLOSE_SEARCH
    isPrivateVaultUnlocked && hasPrivateVaultFolder -> HomeBackAction.EXIT_PRIVATE_VAULT_FOLDER
    isPrivateVaultUnlocked -> HomeBackAction.EXIT_PRIVATE_VAULT
    selectedTab == HomeTab.VIDEOS && hasActiveSeries -> HomeBackAction.POP_SERIES_DETAIL
    hasActiveFolder -> HomeBackAction.POP_FOLDER_DETAIL
    selectedTab == HomeTab.AUDIO && hasActiveAudioDetail -> HomeBackAction.POP_AUDIO_SUB_DETAIL
    selectedTab != HomeTab.VIDEOS -> HomeBackAction.RETURN_TO_VIDEOS_TAB
    else -> HomeBackAction.ALLOW_SYSTEM_EXIT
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
    val videoFilter: VideoFilterPreset = VideoFilterPreset.ALL,
    val audioSubTab: AudioSubTab = AudioSubTab.SONGS,
    val selectedFolderKey: String? = null,
    val selectedAudioFolderKey: String? = null,
    val selectedAudioAlbumKey: String? = null,
    val selectedAudioArtistKey: String? = null,
    val selectedPlaylistId: String? = null,
    val selectedSeriesKey: String? = null,
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val videos: List<VideoItem> = emptyList(),
    val videoSeries: List<VideoSeriesGroup> = emptyList(),
    val activeSeries: VideoSeriesGroup? = null,
    val videoProgressByUri: Map<String, ResumePositionEntry> = emptyMap(),
    val audios: List<AudioItem> = emptyList(),
    val audioFolders: List<FolderGroup> = emptyList(),
    val allAudioFolders: List<FolderGroup> = emptyList(),
    val activeAudioFolder: FolderGroup? = null,
    val audioAlbums: List<AudioCollectionGroup> = emptyList(),
    val activeAudioAlbum: AudioCollectionGroup? = null,
    val audioArtists: List<AudioCollectionGroup> = emptyList(),
    val activeAudioArtist: AudioCollectionGroup? = null,
    val favoriteAudios: List<AudioItem> = emptyList(),
    val recentAudios: List<AudioItem> = emptyList(),
    val activeAudioPlaylist: UserPlaylist? = null,
    val activePlaylistAudios: List<AudioItem> = emptyList(),
    val watchedVideoUris: Set<String> = emptySet(),
    val favoriteAudioUris: Set<String> = emptySet(),
    val folders: List<FolderGroup> = emptyList(),
    val activeFolder: FolderGroup? = null,
    val safFolders: List<SafFolderStatus> = emptyList(),
    val hiddenEntries: List<MediaEntry> = emptyList(),
    val hiddenCount: Int = 0,
    val isScanning: Boolean = false,
    val showContinueWatching: Boolean = true,
    val autoPipOnExit: Boolean = true,
    val resumePlaybackAutomatically: Boolean = true,
    val showVaultInBottomBar: Boolean = false,
    val userSettings: UserSettings = UserSettings(),
    val lockedFoldersInVault: List<FolderGroup> = emptyList(),
    val lockedVideosInVault: List<VideoItem> = emptyList(),
    val lockedAudiosInVault: List<AudioItem> = emptyList(),
    val isPrivateVaultUnlocked: Boolean = false,
    val privateVaultFolder: FolderGroup? = null,
    val hasRecoverableOrphanedVault: Boolean = false,
    val vaultStorageSummary: VaultStorageSummary? = null,
    val vaultTransferProgress: VaultTransferProgress? = null,
    val isUpdateAvailable: Boolean = false,
    val updateState: UpdateCheckState = UpdateCheckState(),
    val errorMessage: String? = null
)

sealed interface HomeEvent {
    data class LaunchIntentSender(val intentSender: IntentSender) : HomeEvent
    data class ShowMessage(
        val message: String,
        val undoHideUri: Uri? = null,
        val undoHideUris: Set<String> = emptySet(),
        val durationMs: Long = 4_000L
    ) : HomeEvent
}

private data class HomeFilterControls(
    val selectedTab: HomeTab = HomeTab.VIDEOS,
    val viewMode: HomeViewMode = HomeViewMode.LIST,
    val searchQuery: String = "",
    val sortConfig: SortConfig = SortConfig(),
    val videoFilter: VideoFilterPreset = VideoFilterPreset.ALL,
    val audioSubTab: AudioSubTab = AudioSubTab.SONGS,
    val selectedFolderKey: String? = null,
    val selectedAudioFolderKey: String? = null,
    val selectedAudioAlbumKey: String? = null,
    val selectedAudioArtistKey: String? = null,
    val selectedPlaylistId: String? = null,
    val selectedSeriesKey: String? = null,
    val isPrivateVaultUnlocked: Boolean = false,
    val privateSelectedFolderKey: String? = null
)

private data class PendingVaultDelete(
    val stagedEntries: List<VaultEntry>,
    val consentUriStrings: List<String>,
    val remainingApi29UriStrings: List<String>,
    val isBatchMediaStoreRequest: Boolean,
    val alreadyCommittedCount: Int,
    val failedCount: Int,
    val label: String
)

class HomeViewModel(
    private val mediaRepository: MediaRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val appLockManager: AppLockManager,
    private val updateManager: GitHubUpdateManager,
    private val privateVaultStorage: PrivateVaultStorage
) : ViewModel() {

    private val controls = MutableStateFlow(HomeFilterControls())
    private val _vaultTransferProgress = MutableStateFlow<VaultTransferProgress?>(null)
    private val _vaultStorageSummary = MutableStateFlow<VaultStorageSummary?>(null)
    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    private var pendingOperation: PendingMediaOperation? = null
    private var pendingVaultDelete: PendingVaultDelete? = null

    init {
        viewModelScope.launch {
            privateVaultStorage.ensureMigratedAndLoaded()
            _vaultStorageSummary.value = privateVaultStorage.getVaultStorageSummary()
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        mediaRepository.libraryState,
        preferencesRepository.settingsFlow,
        preferencesRepository.resumePositionsFlow,
        combine(controls, updateManager.state) { ctrl, upd -> ctrl to upd },
        combine(
            privateVaultStorage.entries,
            _vaultTransferProgress,
            _vaultStorageSummary
        ) { entries, transfer, summary ->
            Triple(entries, transfer, summary)
        }
    ) { lib, settings: UserSettings, resumeEntries, (ctrl, updateState), (vaultEntries, transferProgress, summary) ->
        buildUiState(lib, settings, resumeEntries, ctrl, updateState, vaultEntries, transferProgress, summary)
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
        updateState: UpdateCheckState,
        vaultEntries: List<VaultEntry>,
        vaultTransferProgress: VaultTransferProgress?,
        vaultStorageSummary: VaultStorageSummary?
    ): HomeUiState {
        val lockedFolderSet = settings.lockedFolderKeys
        val lockedMediaSet = settings.lockedMediaUris

        val query = ctrl.searchQuery.trim()
        val nowSec = System.currentTimeMillis() / 1_000L
        val resumeFinishedUris = resumeEntries
            .asSequence()
            .filter { UserPreferencesRepository.isResumeFinished(it.positionMs, it.durationMs) }
            .map { it.uriString }
            .toHashSet()
        val watchedVideoUris = settings.watchedVideoUris + resumeFinishedUris
        val videoProgressByUri = resumeEntries.associateBy { it.uriString }

        val publicBaseVideos = lib.videos.filter { video ->
            video.folderKey !in lockedFolderSet &&
                video.contentUri.toString() !in lockedMediaSet &&
                (query.isEmpty() ||
                    video.title.contains(query, ignoreCase = true) ||
                    video.displayName.contains(query, ignoreCase = true) ||
                    video.folderName.contains(query, ignoreCase = true))
        }
        val videoSeries = VideoSeriesParser.groupSeries(publicBaseVideos)
        val activeSeries = if (ctrl.videoFilter == VideoFilterPreset.SERIES) {
            ctrl.selectedSeriesKey?.let { key -> videoSeries.firstOrNull { it.seriesKey == key } }
        } else {
            null
        }

        val rawFilteredVideos = publicBaseVideos.filter { video ->
            val uri = video.contentUri.toString()
            when (ctrl.videoFilter) {
                VideoFilterPreset.ALL -> true
                VideoFilterPreset.CONTINUE -> {
                    val entry = videoProgressByUri[uri] ?: return@filter false
                    val effectiveDur = video.durationMs.takeIf { it > 0L } ?: entry.durationMs
                    entry.positionMs > 0L &&
                        effectiveDur > 0L &&
                        !UserPreferencesRepository.isResumeFinished(entry.positionMs, effectiveDur) &&
                        uri !in watchedVideoUris
                }
                VideoFilterPreset.RECENT -> isVideoRecentWithin7Days(video.dateModifiedSec, nowSec)
                VideoFilterPreset.UNWATCHED -> uri !in watchedVideoUris
                VideoFilterPreset.SERIES -> false
                VideoFilterPreset.FOUR_K -> isVideo4K(video.width, video.height)
            }
        }
        val filteredVideos = when (ctrl.videoFilter) {
            VideoFilterPreset.CONTINUE -> {
                rawFilteredVideos.sortedByDescending {
                    videoProgressByUri[it.contentUri.toString()]?.updatedAtMs ?: 0L
                }
            }
            VideoFilterPreset.RECENT -> rawFilteredVideos.sortedByDescending { it.dateModifiedSec }
            else -> sortVideos(rawFilteredVideos, ctrl.sortConfig)
        }

        val publicUnfilteredAudios = lib.audios.filter { audio ->
            audio.folderKey !in lockedFolderSet && audio.contentUri.toString() !in lockedMediaSet
        }
        val allAudioFolders = sortFolders(
            publicUnfilteredAudios
                .groupBy { it.folderKey }
                .map { (folderKey, tracks) ->
                    val first = tracks.first()
                    FolderGroup(
                        folderKey = folderKey,
                        name = first.folderName,
                        origin = first.sourceInfo.origin,
                        relativePath = first.sourceInfo.relativePath,
                        safTreeUri = first.sourceInfo.safTreeUri,
                        videoCount = 0,
                        audioCount = tracks.size,
                        totalSizeBytes = tracks.sumOf { it.sizeBytes },
                        latestModifiedSec = tracks.maxOfOrNull { it.dateModifiedSec } ?: 0L,
                        isSafUnavailable = false,
                        safErrorReason = null,
                        videos = emptyList(),
                        audios = tracks
                    )
                },
            ctrl.sortConfig
        )

        val filteredAudios = sortAudios(
            filterLibraryAudios(
                audios = publicUnfilteredAudios,
                hideShortClips = settings.hideShortAudioClips,
                excludedFolderKeys = settings.excludedAudioFolderKeys
            ).filter { audio ->
                query.isEmpty() ||
                    audio.title.contains(query, ignoreCase = true) ||
                    audio.displayName.contains(query, ignoreCase = true) ||
                    (audio.artist?.contains(query, ignoreCase = true) == true) ||
                    (audio.album?.contains(query, ignoreCase = true) == true) ||
                    audio.folderName.contains(query, ignoreCase = true)
            },
            ctrl.sortConfig
        )

        val publicAudiosByUri = filteredAudios.associateBy { it.contentUri.toString() }
        val audioFolders = sortFolders(
            filteredAudios
                .groupBy { it.folderKey }
                .map { (folderKey, tracks) ->
                    val first = tracks.first()
                    FolderGroup(
                        folderKey = folderKey,
                        name = first.folderName,
                        origin = first.sourceInfo.origin,
                        relativePath = first.sourceInfo.relativePath,
                        safTreeUri = first.sourceInfo.safTreeUri,
                        videoCount = 0,
                        audioCount = tracks.size,
                        totalSizeBytes = tracks.sumOf { it.sizeBytes },
                        latestModifiedSec = tracks.maxOfOrNull { it.dateModifiedSec } ?: 0L,
                        isSafUnavailable = false,
                        safErrorReason = null,
                        videos = emptyList(),
                        audios = tracks
                    )
                },
            ctrl.sortConfig
        )
        val activeAudioFolder = ctrl.selectedAudioFolderKey?.let { key ->
            audioFolders.firstOrNull { it.folderKey == key }
        }
        val favoriteAudios = filteredAudios.filter { it.contentUri.toString() in settings.favoriteAudioUris }
        val recentPlayedAudios = settings.recentAudioUris.mapNotNull { publicAudiosByUri[it] }
        val recentAudioCutoffSec = nowSec - (14L * 86_400L)
        val recentAddedAudios = filteredAudios
            .filter { maxOf(it.dateAddedSec, it.dateModifiedSec) >= recentAudioCutoffSec }
            .sortedByDescending { maxOf(it.dateAddedSec, it.dateModifiedSec) }
        val recentAudios = (recentPlayedAudios + recentAddedAudios).distinctBy { it.id }

        val activeAudioPlaylist = ctrl.selectedPlaylistId?.let { id ->
            settings.playlists.firstOrNull { it.id == id }
        }
        val allPublicAudiosByUri = lib.audios
            .filter { it.folderKey !in lockedFolderSet && it.contentUri.toString() !in lockedMediaSet }
            .associateBy { it.contentUri.toString() }
        val activePlaylistAudios = activeAudioPlaylist
            ?.itemUris
            ?.mapNotNull { uri -> allPublicAudiosByUri[uri] }
            ?: emptyList()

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
                if (entry.positionMs > 5_000L && ratio < 0.90f && entry.uriString !in watchedVideoUris) {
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

        val vaultGroupedFolders = vaultEntries
            .filter { !it.vaultFolderKey.isNullOrBlank() }
            .groupBy { it.vaultFolderKey!! }
            .map { (folderKey, entries) ->
                val videos = entries.map { it.toVideoItem() }
                val first = entries.first()
                FolderGroup(
                    folderKey = folderKey,
                    name = first.vaultFolderName ?: first.originalFolderName,
                    origin = first.originalOrigin,
                    relativePath = "Private Vault",
                    safTreeUri = null,
                    videoCount = videos.size,
                    audioCount = 0,
                    totalSizeBytes = videos.sumOf { it.sizeBytes },
                    latestModifiedSec = videos.maxOfOrNull { it.dateModifiedSec } ?: 0L,
                    isSafUnavailable = false,
                    safErrorReason = null,
                    videos = videos,
                    audios = emptyList()
                )
            }
        val legacyLockedFolders = lib.folders.filter { folder ->
            folder.folderKey in lockedFolderSet && vaultGroupedFolders.none { it.folderKey == folder.folderKey }
        }
        val lockedFoldersInVault = (vaultGroupedFolders + legacyLockedFolders).sortedBy { it.name.lowercase() }

        val vaultStandaloneVideos = vaultEntries
            .filter { it.vaultFolderKey.isNullOrBlank() }
            .map { it.toVideoItem() }
        val legacyLockedVideos = lib.videos.filter { it.contentUri.toString() in lockedMediaSet }
        val lockedVideosInVault = vaultStandaloneVideos + legacyLockedVideos
        val lockedAudiosInVault = lib.audios.filter { it.contentUri.toString() in lockedMediaSet }

        val privateVaultFolder = ctrl.privateSelectedFolderKey?.let { key ->
            lockedFoldersInVault.firstOrNull { it.folderKey == key }
        }

        val hiddenEntries: List<MediaEntry> = (
            lib.hiddenVideos.map { MediaEntry.Video(it) } +
                lib.hiddenAudios.map { MediaEntry.Audio(it) }
            ).sortedBy { it.title.lowercase() }

        val audioAlbums = filteredAudios
            .groupBy { it.album?.trim()?.takeIf { a -> a.isNotBlank() } ?: "Unknown Album" }
            .map { (albumName, tracks) ->
                val artistLabel = tracks.mapNotNull { it.artist?.trim()?.takeIf { a -> a.isNotBlank() } }
                    .distinct()
                    .take(2)
                    .joinToString(", ")
                    .ifBlank { null }
                AudioCollectionGroup(
                    key = "album_${albumName.lowercase()}",
                    title = albumName,
                    subtitle = artistLabel,
                    audios = tracks
                )
            }
            .sortedBy { it.title.lowercase() }
        val activeAudioAlbum = ctrl.selectedAudioAlbumKey?.let { key ->
            audioAlbums.firstOrNull { it.key == key }
        }

        val audioArtists = filteredAudios
            .groupBy { it.artist?.trim()?.takeIf { a -> a.isNotBlank() } ?: "Unknown Artist" }
            .map { (artistName, tracks) ->
                val albumCount = tracks.mapNotNull { it.album?.trim()?.takeIf { a -> a.isNotBlank() } }.distinct().size
                val sub = if (albumCount > 0) "$albumCount album${if (albumCount == 1) "" else "s"}" else null
                AudioCollectionGroup(
                    key = "artist_${artistName.lowercase()}",
                    title = artistName,
                    subtitle = sub,
                    audios = tracks
                )
            }
            .sortedBy { it.title.lowercase() }
        val activeAudioArtist = ctrl.selectedAudioArtistKey?.let { key ->
            audioArtists.firstOrNull { it.key == key }
        }

        return HomeUiState(
            permissionStatus = lib.permissionStatus,
            selectedTab = ctrl.selectedTab,
            viewMode = ctrl.viewMode,
            searchQuery = ctrl.searchQuery,
            sortConfig = ctrl.sortConfig,
            videoFilter = ctrl.videoFilter,
            audioSubTab = ctrl.audioSubTab,
            selectedFolderKey = if (rawActiveFolder != null) ctrl.selectedFolderKey else null,
            selectedAudioFolderKey = activeAudioFolder?.folderKey,
            selectedAudioAlbumKey = activeAudioAlbum?.key,
            selectedAudioArtistKey = activeAudioArtist?.key,
            selectedPlaylistId = activeAudioPlaylist?.id,
            selectedSeriesKey = activeSeries?.seriesKey,
            continueWatching = continueWatching,
            videos = filteredVideos,
            videoSeries = videoSeries,
            activeSeries = activeSeries,
            videoProgressByUri = videoProgressByUri,
            audios = filteredAudios,
            audioFolders = audioFolders,
            allAudioFolders = allAudioFolders,
            activeAudioFolder = activeAudioFolder,
            audioAlbums = audioAlbums,
            activeAudioAlbum = activeAudioAlbum,
            audioArtists = audioArtists,
            activeAudioArtist = activeAudioArtist,
            favoriteAudios = favoriteAudios,
            recentAudios = recentAudios,
            activeAudioPlaylist = activeAudioPlaylist,
            activePlaylistAudios = activePlaylistAudios,
            watchedVideoUris = watchedVideoUris,
            favoriteAudioUris = settings.favoriteAudioUris,
            folders = filteredFolders,
            activeFolder = activeFolder,
            safFolders = lib.safFolders,
            hiddenEntries = hiddenEntries,
            hiddenCount = lib.hiddenCount,
            isScanning = lib.isScanning,
            showContinueWatching = settings.showContinueWatching,
            autoPipOnExit = settings.autoPipOnExit,
            resumePlaybackAutomatically = settings.resumePlaybackAutomatically,
            showVaultInBottomBar = settings.showVaultInBottomBar,
            userSettings = settings,
            lockedFoldersInVault = lockedFoldersInVault,
            lockedVideosInVault = lockedVideosInVault,
            lockedAudiosInVault = lockedAudiosInVault,
            isPrivateVaultUnlocked = ctrl.isPrivateVaultUnlocked,
            privateVaultFolder = privateVaultFolder,
            hasRecoverableOrphanedVault = settings.encryptedPinPayload.isNullOrBlank() && vaultEntries.isNotEmpty(),
            vaultStorageSummary = vaultStorageSummary,
            vaultTransferProgress = vaultTransferProgress,
            isUpdateAvailable = updateState.isUpdateAvailable,
            updateState = updateState,
            errorMessage = lib.errorMessage
        )
    }

    fun onVideoFilterSelected(filter: VideoFilterPreset) {
        controls.update { it.copy(videoFilter = filter, selectedSeriesKey = null) }
    }

    fun onSeriesClicked(seriesKey: String) {
        controls.update { it.copy(selectedSeriesKey = seriesKey) }
    }

    fun onBackFromSeries() {
        controls.update { it.copy(selectedSeriesKey = null) }
    }

    fun onAudioSubTabSelected(subTab: AudioSubTab) {
        controls.update {
            it.copy(
                audioSubTab = subTab,
                selectedAudioFolderKey = null,
                selectedAudioAlbumKey = null,
                selectedAudioArtistKey = null,
                selectedPlaylistId = null
            )
        }
    }

    fun onAudioFolderClicked(folderKey: String) {
        controls.update { it.copy(selectedAudioFolderKey = folderKey) }
    }

    fun onBackFromAudioFolder() {
        controls.update { it.copy(selectedAudioFolderKey = null) }
    }

    fun onAudioAlbumClicked(albumKey: String) {
        controls.update { it.copy(selectedAudioAlbumKey = albumKey) }
    }

    fun onBackFromAudioAlbum() {
        controls.update { it.copy(selectedAudioAlbumKey = null) }
    }

    fun onAudioArtistClicked(artistKey: String) {
        controls.update { it.copy(selectedAudioArtistKey = artistKey) }
    }

    fun onBackFromAudioArtist() {
        controls.update { it.copy(selectedAudioArtistKey = null) }
    }

    fun onToggleHideShortAudioClips(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateHideShortAudioClips(enabled)
        }
    }

    fun onToggleExcludedAudioFolder(folderKey: String) {
        viewModelScope.launch {
            preferencesRepository.toggleExcludedAudioFolderKey(folderKey)
        }
    }

    suspend fun exportPlaylistsJson(): String = preferencesRepository.exportPlaylistsJson()

    fun importPlaylistsJson(rawJson: String) {
        viewModelScope.launch {
            val count = preferencesRepository.importPlaylistsJson(rawJson)
            val msg = if (count > 0) "Imported $count playlist(s)." else "No valid playlists found in file."
            _events.emit(HomeEvent.ShowMessage(msg))
        }
    }

    fun onPlaylistClicked(playlistId: String) {
        controls.update { it.copy(selectedPlaylistId = playlistId) }
    }

    fun onBackFromPlaylist() {
        controls.update { it.copy(selectedPlaylistId = null) }
    }

    fun onShowVaultInBottomBarToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateShowVaultInBottomBar(enabled)
        }
    }

    fun updateShowTopBarLogo(show: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateShowTopBarLogo(show)
        }
    }

    fun updateShowTopBarBrandName(show: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateShowTopBarBrandName(show)
        }
    }

    fun onVideosLayoutSelected(layout: LayoutPreset) {
        controls.update {
            it.copy(viewMode = if (layout == LayoutPreset.GRID) HomeViewMode.GRID else HomeViewMode.LIST)
        }
        viewModelScope.launch {
            preferencesRepository.updateVideosLayout(layout)
        }
    }

    fun onFoldersLayoutSelected(layout: LayoutPreset) {
        viewModelScope.launch {
            preferencesRepository.updateFoldersLayout(layout)
        }
    }

    fun onAudioLayoutSelected(layout: LayoutPreset) {
        viewModelScope.launch {
            preferencesRepository.updateAudioLayout(layout)
        }
    }

    fun onThumbnailSizeSelected(size: ThumbnailSize) {
        viewModelScope.launch {
            preferencesRepository.updateThumbnailSize(size)
        }
    }

    fun onBadgePreferencesChanged(badges: BadgePreferences) {
        viewModelScope.launch {
            preferencesRepository.updateBadgePreferences(badges)
        }
    }

    fun onToggleFavoriteAudio(audio: AudioItem) {
        viewModelScope.launch {
            val isFav = preferencesRepository.toggleFavoriteAudioUri(audio.contentUri.toString())
            _events.emit(
                HomeEvent.ShowMessage(
                    if (isFav) "Added \"${audio.title}\" to Favorites" else "Removed from Favorites"
                )
            )
        }
    }

    fun onToggleWatchedVideo(video: VideoItem, watched: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setVideoWatched(video.contentUri.toString(), watched)
            _events.emit(
                HomeEvent.ShowMessage(
                    if (watched) "Marked as watched" else "Marked as unwatched"
                )
            )
        }
    }

    fun onCreateEmptyPlaylist(name: String) {
        viewModelScope.launch {
            val created = preferencesRepository.createPlaylistAndAdd(name = name, uriStrings = emptyList())
            _events.emit(HomeEvent.ShowMessage("Created playlist \"${created.name}\""))
        }
    }

    fun onRenamePlaylist(playlistId: String, newName: String) {
        viewModelScope.launch {
            val updated = preferencesRepository.renamePlaylist(playlistId, newName)
            if (updated != null) {
                _events.emit(HomeEvent.ShowMessage("Renamed playlist to \"${updated.name}\""))
            }
        }
    }

    fun onDeletePlaylist(playlistId: String) {
        viewModelScope.launch {
            preferencesRepository.deletePlaylist(playlistId)
            controls.update {
                if (it.selectedPlaylistId == playlistId) it.copy(selectedPlaylistId = null) else it
            }
            _events.emit(HomeEvent.ShowMessage("Playlist deleted"))
        }
    }

    fun onRemoveTrackFromPlaylist(playlistId: String, uriString: String) {
        viewModelScope.launch {
            preferencesRepository.removeUriFromPlaylist(playlistId, uriString)
        }
    }

    fun onMovePlaylistTrack(playlistId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            preferencesRepository.movePlaylistItem(playlistId, fromIndex, toIndex)
        }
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
        val currentState = uiState.value
        val appearance = currentState.userSettings.appearance
        val activeLayout = when (currentState.selectedTab) {
            HomeTab.FOLDERS -> appearance.foldersLayout
            HomeTab.AUDIO -> appearance.audioLayout
            else -> appearance.videosLayout
        }
        val nextLayout = if (activeLayout == com.ovsplay.app.ui.theme.LayoutPreset.GRID) {
            com.ovsplay.app.ui.theme.LayoutPreset.LIST
        } else {
            com.ovsplay.app.ui.theme.LayoutPreset.GRID
        }
        controls.update {
            val nextMode = if (nextLayout == com.ovsplay.app.ui.theme.LayoutPreset.GRID) {
                HomeViewMode.GRID
            } else {
                HomeViewMode.LIST
            }
            it.copy(viewMode = nextMode)
        }
        viewModelScope.launch {
            when (currentState.selectedTab) {
                HomeTab.FOLDERS -> preferencesRepository.updateFoldersLayout(nextLayout)
                HomeTab.AUDIO -> preferencesRepository.updateAudioLayout(nextLayout)
                else -> preferencesRepository.updateVideosLayout(nextLayout)
            }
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

    fun onAcknowledgeVaultWarning() {
        viewModelScope.launch {
            preferencesRepository.markVaultWarningAcknowledged()
        }
    }

    fun onResetPinAfterDeviceAuth(pin: String, enableBiometric: Boolean?) {
        viewModelScope.launch {
            val payload = withContext(Dispatchers.Default) {
                appLockManager.createEncryptedPinPayload(pin)
            }
            preferencesRepository.savePrivatePinPayload(payload)
            if (enableBiometric != null) {
                preferencesRepository.updateAppLockBiometric(enableBiometric)
            }
            _events.emit(HomeEvent.ShowMessage("Vault PIN updated."))
        }
    }

    fun verifyPin(pin: String): Boolean {
        val settings = uiState.value.userSettings
        if (System.currentTimeMillis() < settings.vaultLockoutUntilEpochMs) {
            return false
        }
        val matched = appLockManager.verifyPin(pin, settings.encryptedPinPayload)
        if (matched) {
            viewModelScope.launch { preferencesRepository.clearPinLockout() }
        } else {
            viewModelScope.launch { preferencesRepository.recordFailedPinAttempt() }
        }
        return matched
    }

    fun onBiometricLockToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAppLockBiometric(enabled)
        }
    }

    fun onVaultAutoLockDelayChanged(delayMs: Long) {
        viewModelScope.launch {
            preferencesRepository.updateVaultAutoLockDelayMs(delayMs)
        }
    }

    fun onEnterPrivateVault() {
        controls.update { it.copy(isPrivateVaultUnlocked = true, privateSelectedFolderKey = null) }
        viewModelScope.launch {
            privateVaultStorage.ensureMigratedAndLoaded()
            _vaultStorageSummary.value = privateVaultStorage.getVaultStorageSummary()
        }
    }

    fun onLoadVaultStorageSummary() {
        viewModelScope.launch {
            privateVaultStorage.ensureMigratedAndLoaded()
            _vaultStorageSummary.value = privateVaultStorage.getVaultStorageSummary()
        }
    }

    fun onRebuildVaultIndex() {
        viewModelScope.launch {
            val summary = privateVaultStorage.rebuildIndexFromSidecars()
            _vaultStorageSummary.value = summary
            _events.emit(HomeEvent.ShowMessage("Vault index rebuilt: ${summary.fileCount} file(s)."))
        }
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
        val vaultMatches = privateVaultStorage.entries.value.any { entry ->
            entry.vaultFilePath == uriString ||
                entry.originalUriString == uriString ||
                Uri.fromFile(File(entry.vaultFilePath)).toString() == uriString
        }
        if (vaultMatches) return true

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
        val folderVideos = mediaRepository.libraryState.value.folders
            .firstOrNull { it.folderKey == folderKey }
            ?.videos
            .orEmpty()
        viewModelScope.launch {
            if (folderVideos.isEmpty()) {
                _events.emit(HomeEvent.ShowMessage("No videos in \"$folderName\" to move to Private Vault."))
                return@launch
            }
            moveVideosToVault(
                videos = folderVideos,
                vaultFolderKey = folderKey,
                vaultFolderName = folderName,
                label = "\"$folderName\""
            )
        }
    }

    fun onUnlockFolderFromPrivate(folderKey: String, folderName: String) {
        viewModelScope.launch {
            if (_vaultTransferProgress.value != null) return@launch
            val hasVaultEntries = privateVaultStorage.entries.value.any { it.vaultFolderKey == folderKey }
            val hasLegacyFolder = folderKey in uiState.value.userSettings.lockedFolderKeys

            if (hasVaultEntries) {
                try {
                    val entriesInFolder = privateVaultStorage.entries.value.filter { it.vaultFolderKey == folderKey }
                    val totalBytes = entriesInFolder.sumOf { File(it.vaultFilePath).length().coerceAtLeast(0L) }
                    _vaultTransferProgress.value = VaultTransferProgress(
                        title = "Restoring from Private Vault...",
                        fileName = entriesInFolder.firstOrNull()?.displayName ?: folderName,
                        bytesProcessed = 0L,
                        totalBytes = totalBytes,
                        currentIndex = 1,
                        totalCount = entriesInFolder.size.coerceAtLeast(1)
                    )
                    val restoreResult = privateVaultStorage.restoreFolderToPublic(folderKey) { progress ->
                        _vaultTransferProgress.value = progress
                    }
                    restoreResult.onSuccess { restoredCount ->
                        if (hasLegacyFolder) {
                            preferencesRepository.unlockFolderKey(folderKey)
                        }
                        controls.update {
                            if (it.privateSelectedFolderKey == folderKey) {
                                it.copy(privateSelectedFolderKey = null)
                            } else {
                                it
                            }
                        }
                        mediaRepository.refreshLibrary()
                        _events.emit(HomeEvent.ShowMessage("Restored $restoredCount video(s) from \"$folderName\""))
                    }.onFailure { err ->
                        _events.emit(
                            HomeEvent.ShowMessage(err.message ?: "Failed to restore \"$folderName\".")
                        )
                    }
                } finally {
                    _vaultTransferProgress.value = null
                }
            } else if (hasLegacyFolder) {
                preferencesRepository.unlockFolderKey(folderKey)
                _events.emit(HomeEvent.ShowMessage("Unlocked \"$folderName\" to public library"))
            }
        }
    }

    fun onLockMediaToPrivate(entry: MediaEntry) {
        viewModelScope.launch {
            when (entry) {
                is MediaEntry.Video -> {
                    moveVideosToVault(
                        videos = listOf(entry.item),
                        vaultFolderKey = null,
                        vaultFolderName = null,
                        label = "\"${entry.displayName}\""
                    )
                }
                is MediaEntry.Audio -> {
                    preferencesRepository.lockMediaUri(entry.contentUri.toString())
                    _events.emit(HomeEvent.ShowMessage("Locked \"${entry.title}\" in Private Folder"))
                }
            }
        }
    }

    fun onUnlockVideoFromPrivate(video: VideoItem) {
        viewModelScope.launch {
            if (_vaultTransferProgress.value != null) return@launch
            val vaultEntry = findVaultEntry(video.id, video.contentUri.toString())
            if (vaultEntry != null) {
                try {
                    val fileSize = File(vaultEntry.vaultFilePath).length().coerceAtLeast(vaultEntry.sizeBytes)
                    _vaultTransferProgress.value = VaultTransferProgress(
                        title = "Restoring from Private Vault...",
                        fileName = vaultEntry.displayName,
                        bytesProcessed = 0L,
                        totalBytes = fileSize,
                        currentIndex = 1,
                        totalCount = 1
                    )
                    privateVaultStorage.restoreEntryToPublic(vaultEntry) { progress ->
                        _vaultTransferProgress.value = progress
                    }.onSuccess {
                        preferencesRepository.unlockMediaUri(video.contentUri.toString())
                        mediaRepository.refreshLibrary()
                        _events.emit(
                            HomeEvent.ShowMessage("Restored \"${video.displayName}\" to public library")
                        )
                    }.onFailure { err ->
                        _events.emit(
                            HomeEvent.ShowMessage(err.message ?: "Failed to restore \"${video.displayName}\".")
                        )
                    }
                } finally {
                    _vaultTransferProgress.value = null
                }
            } else {
                preferencesRepository.unlockMediaUri(video.contentUri.toString())
                _events.emit(HomeEvent.ShowMessage("Restored \"${video.displayName}\" to public library"))
            }
        }
    }

    private suspend fun moveVideosToVault(
        videos: List<VideoItem>,
        vaultFolderKey: String?,
        vaultFolderName: String?,
        label: String
    ) {
        if (_vaultTransferProgress.value != null) return
        // Fast <1s path: try same-volume ATOMIC_MOVE / renameTo into /storage/emulated/0/.OVSPlayVault/
        val (instantMoved, remainingForCopy) = privateVaultStorage.tryInstantMoveVideosToVault(
            videos = videos,
            vaultFolderKey = vaultFolderKey,
            vaultFolderName = vaultFolderName,
            onProgress = { progress -> _vaultTransferProgress.value = progress }
        )
        _vaultTransferProgress.value = null

        if (instantMoved.isNotEmpty()) {
            _vaultStorageSummary.value = privateVaultStorage.getVaultStorageSummary()
            mediaRepository.refreshLibrary()
        }

        if (remainingForCopy.isEmpty()) {
            if (instantMoved.isNotEmpty()) {
                _events.emit(
                    HomeEvent.ShowMessage("Moved ${instantMoved.size} video(s) to Private Folder (${label.trim('"')})")
                )
            }
            return
        }

        val totalExpectedBytes = remainingForCopy.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val spaceCheck = privateVaultStorage.checkAvailableInternalSpace(totalExpectedBytes)
        if (spaceCheck.isFailure) {
            _events.emit(
                HomeEvent.ShowMessage(
                    spaceCheck.exceptionOrNull()?.message ?: "Not enough internal storage space"
                )
            )
            return
        }

        val stagedEntries = try {
            _vaultTransferProgress.value = VaultTransferProgress(
                title = "Moving to Private Vault...",
                fileName = remainingForCopy.first().displayName,
                bytesProcessed = 0L,
                totalBytes = totalExpectedBytes,
                currentIndex = 1,
                totalCount = remainingForCopy.size
            )
            val stageResult = privateVaultStorage.stageCopyVideosToVault(
                videos = remainingForCopy,
                vaultFolderKey = vaultFolderKey,
                vaultFolderName = vaultFolderName,
                onProgress = { progress -> _vaultTransferProgress.value = progress }
            )
            if (stageResult.isFailure) {
                _events.emit(
                    HomeEvent.ShowMessage(
                        stageResult.exceptionOrNull()?.message ?: "Failed to copy file to Private Vault."
                    )
                )
                return
            }
            stageResult.getOrThrow()
        } finally {
            _vaultTransferProgress.value = null
        }

        if (stagedEntries.isEmpty()) {
            if (instantMoved.isEmpty()) {
                _events.emit(HomeEvent.ShowMessage("No files copied to Private Vault."))
            }
            return
        }

        val targets = stagedEntries.map { Uri.parse(it.originalUriString) to it.originalOrigin }
        when (val deleteResult = mediaRepository.deleteOriginalsAfterVaultCopy(targets)) {
            is VaultOriginalDeleteResult.Finished -> {
                applyVaultDeleteOutcome(
                    stagedEntries = stagedEntries,
                    deletedUriStrings = deleteResult.deletedUriStrings,
                    alreadyCommittedCount = instantMoved.size,
                    failedCount = deleteResult.failedCount,
                    label = label
                )
            }
            is VaultOriginalDeleteResult.RequiresConsent -> {
                val immediateCommitted = stagedEntries.filter { it.originalUriString in deleteResult.deletedUriStrings }
                if (immediateCommitted.isNotEmpty()) {
                    privateVaultStorage.commitStagedEntries(immediateCommitted)
                }
                val remainingForConsent = stagedEntries.filter { it.originalUriString !in deleteResult.deletedUriStrings }
                pendingVaultDelete = PendingVaultDelete(
                    stagedEntries = remainingForConsent,
                    consentUriStrings = deleteResult.consentUriStrings,
                    remainingApi29UriStrings = deleteResult.remainingApi29UriStrings,
                    isBatchMediaStoreRequest = deleteResult.isBatchMediaStoreRequest,
                    alreadyCommittedCount = instantMoved.size + immediateCommitted.size,
                    failedCount = deleteResult.failedCount,
                    label = label
                )
                _events.emit(HomeEvent.LaunchIntentSender(deleteResult.intentSender))
            }
        }
    }

    private suspend fun applyVaultDeleteOutcome(
        stagedEntries: List<VaultEntry>,
        deletedUriStrings: Set<String>,
        alreadyCommittedCount: Int,
        failedCount: Int,
        label: String
    ) {
        val succeeded = stagedEntries.filter { it.originalUriString in deletedUriStrings }
        val failedOrSkipped = stagedEntries.filter { it.originalUriString !in deletedUriStrings }
        if (succeeded.isNotEmpty()) {
            privateVaultStorage.commitStagedEntries(succeeded)
            mediaRepository.refreshLibrary()
        }
        if (failedOrSkipped.isNotEmpty()) {
            privateVaultStorage.discardStagedFiles(failedOrSkipped)
        }
        val totalCommitted = alreadyCommittedCount + succeeded.size
        when {
            totalCommitted > 0 && failedCount == 0 && failedOrSkipped.isEmpty() -> {
                _events.emit(HomeEvent.ShowMessage("Moved $label to Private Folder"))
            }
            totalCommitted > 0 -> {
                _events.emit(
                    HomeEvent.ShowMessage(
                        "Moved $totalCommitted item(s) to Private Folder; ${failedOrSkipped.size} original(s) kept intact."
                    )
                )
            }
            else -> {
                _events.emit(
                    HomeEvent.ShowMessage("Could not remove original file — original kept intact.")
                )
            }
        }
    }

    private fun findVaultEntry(entryId: String, uriString: String): VaultEntry? {
        return privateVaultStorage.entries.value.firstOrNull { entry ->
            "vault_${entry.vaultId}" == entryId ||
                entry.vaultFilePath == uriString ||
                Uri.fromFile(File(entry.vaultFilePath)).toString() == uriString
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
            val vaultEntry = findVaultEntry(entry.id, entry.contentUri.toString())
            if (vaultEntry != null) {
                val newName = buildRenamedPreview(entry.displayName, requestedName)
                if (newName == null) {
                    _events.emit(HomeEvent.ShowMessage("Please enter a valid file name."))
                    return@launch
                }
                privateVaultStorage.renameVaultEntry(vaultEntry, newName)
                _events.emit(HomeEvent.ShowMessage("Renamed to $newName."))
                return@launch
            }
            val directPath = when (entry) {
                is MediaEntry.Video -> entry.item.directFilePath
                is MediaEntry.Audio -> entry.item.directFilePath
            }
            when (
                val result = mediaRepository.renameMedia(
                    uri = entry.contentUri,
                    origin = entry.sourceInfo.origin,
                    currentDisplayName = entry.displayName,
                    requestedName = requestedName,
                    directFilePath = directPath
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
            val vaultEntry = findVaultEntry(entry.id, entry.contentUri.toString())
            if (vaultEntry != null) {
                privateVaultStorage.deleteEntryPermanently(vaultEntry)
                _vaultStorageSummary.value = privateVaultStorage.getVaultStorageSummary()
                _events.emit(HomeEvent.ShowMessage("Deleted \"${entry.displayName}\" from Private Vault."))
                return@launch
            }
            val directPath = when (entry) {
                is MediaEntry.Video -> entry.item.directFilePath
                is MediaEntry.Audio -> entry.item.directFilePath
            }
            when (
                val result = mediaRepository.deleteMedia(
                    uri = entry.contentUri,
                    origin = entry.sourceInfo.origin,
                    directFilePath = directPath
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
        val vaultPending = pendingVaultDelete
        if (vaultPending != null) {
            pendingVaultDelete = null
            viewModelScope.launch {
                if (resultCode != Activity.RESULT_OK) {
                    privateVaultStorage.discardStagedFiles(vaultPending.stagedEntries)
                    if (vaultPending.alreadyCommittedCount > 0) {
                        mediaRepository.refreshLibrary()
                        _events.emit(
                            HomeEvent.ShowMessage(
                                "Moved ${vaultPending.alreadyCommittedCount} video(s); remaining cancelled and kept intact."
                            )
                        )
                    } else {
                        _events.emit(HomeEvent.ShowMessage("Cancelled — original file kept intact."))
                    }
                    return@launch
                }

                if (vaultPending.isBatchMediaStoreRequest) {
                    val consentedSet = vaultPending.consentUriStrings.toSet()
                    applyVaultDeleteOutcome(
                        stagedEntries = vaultPending.stagedEntries,
                        deletedUriStrings = consentedSet,
                        alreadyCommittedCount = vaultPending.alreadyCommittedCount,
                        failedCount = vaultPending.failedCount,
                        label = vaultPending.label
                    )
                    return@launch
                }

                val consentedUri = vaultPending.consentUriStrings.firstOrNull()
                if (consentedUri == null) {
                    privateVaultStorage.discardStagedFiles(vaultPending.stagedEntries)
                    return@launch
                }
                when (
                    val stepResult = mediaRepository.continueApi29VaultDeleteAfterConsent(
                        consentedUriString = consentedUri,
                        remainingUriStrings = vaultPending.remainingApi29UriStrings,
                        priorFailedCount = vaultPending.failedCount
                    )
                ) {
                    is VaultOriginalDeleteResult.Finished -> {
                        applyVaultDeleteOutcome(
                            stagedEntries = vaultPending.stagedEntries,
                            deletedUriStrings = stepResult.deletedUriStrings,
                            alreadyCommittedCount = vaultPending.alreadyCommittedCount,
                            failedCount = stepResult.failedCount,
                            label = vaultPending.label
                        )
                    }
                    is VaultOriginalDeleteResult.RequiresConsent -> {
                        val justDeleted = vaultPending.stagedEntries.filter {
                            it.originalUriString in stepResult.deletedUriStrings
                        }
                        if (justDeleted.isNotEmpty()) {
                            privateVaultStorage.commitStagedEntries(justDeleted)
                        }
                        val remainingEntries = vaultPending.stagedEntries.filter {
                            it.originalUriString !in stepResult.deletedUriStrings &&
                                (it.originalUriString in stepResult.consentUriStrings ||
                                    it.originalUriString in stepResult.remainingApi29UriStrings)
                        }
                        pendingVaultDelete = vaultPending.copy(
                            stagedEntries = remainingEntries,
                            consentUriStrings = stepResult.consentUriStrings,
                            remainingApi29UriStrings = stepResult.remainingApi29UriStrings,
                            isBatchMediaStoreRequest = false,
                            alreadyCommittedCount = vaultPending.alreadyCommittedCount + justDeleted.size,
                            failedCount = stepResult.failedCount
                        )
                        _events.emit(HomeEvent.LaunchIntentSender(stepResult.intentSender))
                    }
                }
            }
            return
        }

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
            if (findVaultEntry(entry.id, entry.contentUri.toString()) != null) {
                _events.emit(HomeEvent.ShowMessage("Already isolated inside Private Vault."))
                return@launch
            }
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

    fun onUndoHideUris(uris: Set<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            mediaRepository.unhideMediaUris(uris)
        }
    }

    fun onMarkAllFilesPromptShown() {
        viewModelScope.launch {
            preferencesRepository.markAllFilesPromptShown()
        }
    }

    fun onBatchHideEntries(entries: List<MediaEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            val publicUris = entries
                .filter { findVaultEntry(it.id, it.contentUri.toString()) == null }
                .map { it.contentUri.toString() }
                .toSet()
            if (publicUris.isEmpty()) {
                _events.emit(HomeEvent.ShowMessage("Selected items are already hidden in Private Vault."))
                return@launch
            }
            mediaRepository.hideMediaUris(publicUris)
            _events.emit(
                HomeEvent.ShowMessage(
                    message = "Hidden ${publicUris.size} item(s) from OVSPlay",
                    undoHideUris = publicUris,
                    durationMs = 8_000L
                )
            )
        }
    }

    fun onHideFolders(folders: List<FolderGroup>) {
        if (folders.isEmpty()) return
        val entries = folders.flatMap { f ->
            f.videos.map { MediaEntry.Video(it) } + f.audios.map { MediaEntry.Audio(it) }
        }
        onBatchHideEntries(entries)
    }

    fun onCreatePlaylistAndAdd(name: String, entries: List<MediaEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            val created = preferencesRepository.createPlaylistAndAdd(
                name = name,
                uriStrings = entries.map { it.contentUri.toString() }
            )
            _events.emit(
                HomeEvent.ShowMessage("Added ${entries.size} item(s) to \"${created.name}\"")
            )
        }
    }

    fun onAddToPlaylist(playlistId: String, entries: List<MediaEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            val updated = preferencesRepository.addUrisToPlaylist(
                playlistId = playlistId,
                uriStrings = entries.map { it.contentUri.toString() }
            )
            if (updated != null) {
                _events.emit(
                    HomeEvent.ShowMessage("Added ${entries.size} item(s) to \"${updated.name}\"")
                )
            }
        }
    }

    fun onLockVideosToPrivate(videos: List<VideoItem>) {
        if (videos.isEmpty()) return
        viewModelScope.launch {
            moveVideosToVault(
                videos = videos,
                vaultFolderKey = null,
                vaultFolderName = null,
                label = "${videos.size} video(s)"
            )
        }
    }

    fun onLockAudiosToPrivate(audios: List<AudioItem>) {
        if (audios.isEmpty()) return
        viewModelScope.launch {
            audios.forEach { audio ->
                preferencesRepository.lockMediaUri(audio.contentUri.toString())
            }
            _events.emit(HomeEvent.ShowMessage("Locked ${audios.size} audio file(s) in Private Folder"))
        }
    }

    fun onUnlockAudioFromPrivate(audio: AudioItem) {
        viewModelScope.launch {
            preferencesRepository.unlockMediaUri(audio.contentUri.toString())
            _events.emit(HomeEvent.ShowMessage("Unlocked \"${audio.title}\""))
        }
    }

    fun onUnlockAudiosFromPrivate(audios: List<AudioItem>) {
        if (audios.isEmpty()) return
        viewModelScope.launch {
            audios.forEach { audio ->
                preferencesRepository.unlockMediaUri(audio.contentUri.toString())
            }
            _events.emit(HomeEvent.ShowMessage("Unlocked ${audios.size} audio file(s)"))
        }
    }

    fun onLockFoldersToPrivate(folders: List<FolderGroup>) {
        if (folders.isEmpty()) return
        viewModelScope.launch {
            for (folder in folders) {
                if (folder.videos.isNotEmpty()) {
                    moveVideosToVault(
                        videos = folder.videos,
                        vaultFolderKey = folder.folderKey,
                        vaultFolderName = folder.name,
                        label = "\"${folder.name}\""
                    )
                }
            }
        }
    }

    fun onUnlockVideosFromPrivate(videos: List<VideoItem>) {
        if (videos.isEmpty()) return
        viewModelScope.launch {
            if (_vaultTransferProgress.value != null) return@launch
            var restoredCount = 0
            try {
                for ((idx, video) in videos.withIndex()) {
                    val entry = findVaultEntry(video.id, video.contentUri.toString())
                    if (entry != null) {
                        val res = privateVaultStorage.restoreEntryToPublic(entry) { prog ->
                            _vaultTransferProgress.value = prog.copy(
                                currentIndex = idx + 1,
                                totalCount = videos.size
                            )
                        }
                        if (res.isSuccess) restoredCount++
                    } else {
                        preferencesRepository.unlockMediaUri(video.contentUri.toString())
                        restoredCount++
                    }
                }
            } finally {
                _vaultTransferProgress.value = null
            }
            _vaultStorageSummary.value = privateVaultStorage.getVaultStorageSummary()
            mediaRepository.refreshLibrary()
            _events.emit(HomeEvent.ShowMessage("Restored $restoredCount video(s) from Private Vault"))
        }
    }

    fun onUnlockFoldersFromPrivate(folders: List<FolderGroup>) {
        if (folders.isEmpty()) return
        folders.forEach { onUnlockFolderFromPrivate(it.folderKey, it.name) }
    }

    fun onBatchMoveEntries(entries: List<MediaEntry>, destDir: File) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            if (_vaultTransferProgress.value != null) return@launch
            val totalBytes = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            var movedCount = 0
            var failCount = 0
            var processedBytes = 0L
            try {
                entries.forEachIndexed { idx, entry ->
                    _vaultTransferProgress.value = VaultTransferProgress(
                        title = "Moving to ${destDir.name}...",
                        fileName = entry.displayName,
                        bytesProcessed = processedBytes,
                        totalBytes = totalBytes.coerceAtLeast(1L),
                        currentIndex = idx + 1,
                        totalCount = entries.size
                    )
                    val vaultEntry = findVaultEntry(entry.id, entry.contentUri.toString())
                    if (vaultEntry != null) {
                        privateVaultStorage.moveVaultEntryToVirtualFolder(
                            entry = vaultEntry,
                            folderKey = destDir.absolutePath,
                            folderName = destDir.name
                        )
                        movedCount++
                    } else {
                        val directPath = when (entry) {
                            is MediaEntry.Video -> entry.item.directFilePath
                            is MediaEntry.Audio -> entry.item.directFilePath
                        }
                        val res = mediaRepository.moveFileToDirectory(
                            uri = entry.contentUri,
                            origin = entry.sourceInfo.origin,
                            directFilePath = directPath,
                            displayName = entry.displayName,
                            mimeType = entry.mimeType,
                            destDir = destDir
                        ) { copied ->
                            _vaultTransferProgress.value = VaultTransferProgress(
                                title = "Moving to ${destDir.name}...",
                                fileName = entry.displayName,
                                bytesProcessed = processedBytes + copied,
                                totalBytes = totalBytes.coerceAtLeast(1L),
                                currentIndex = idx + 1,
                                totalCount = entries.size
                            )
                        }
                        if (res.isSuccess) movedCount++ else failCount++
                    }
                    processedBytes += entry.sizeBytes.coerceAtLeast(0L)
                }
            } finally {
                _vaultTransferProgress.value = null
            }
            val msg = if (failCount == 0) {
                "Moved $movedCount item(s) to ${destDir.name}"
            } else {
                "Moved $movedCount item(s); $failCount failed."
            }
            _events.emit(HomeEvent.ShowMessage(msg))
        }
    }

    fun onBatchCopyEntries(entries: List<MediaEntry>, destDir: File) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            if (_vaultTransferProgress.value != null) return@launch
            val totalBytes = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            var copiedCount = 0
            var failCount = 0
            var processedBytes = 0L
            try {
                entries.forEachIndexed { idx, entry ->
                    _vaultTransferProgress.value = VaultTransferProgress(
                        title = "Copying to ${destDir.name}...",
                        fileName = entry.displayName,
                        bytesProcessed = processedBytes,
                        totalBytes = totalBytes.coerceAtLeast(1L),
                        currentIndex = idx + 1,
                        totalCount = entries.size
                    )
                    val directPath = when (entry) {
                        is MediaEntry.Video -> entry.item.directFilePath
                        is MediaEntry.Audio -> entry.item.directFilePath
                    }
                    val res = mediaRepository.copyFileToDirectory(
                        uri = entry.contentUri,
                        directFilePath = directPath,
                        displayName = entry.displayName,
                        mimeType = entry.mimeType,
                        destDir = destDir
                    ) { copied ->
                        _vaultTransferProgress.value = VaultTransferProgress(
                            title = "Copying to ${destDir.name}...",
                            fileName = entry.displayName,
                            bytesProcessed = processedBytes + copied,
                            totalBytes = totalBytes.coerceAtLeast(1L),
                            currentIndex = idx + 1,
                            totalCount = entries.size
                        )
                    }
                    if (res.isSuccess) copiedCount++ else failCount++
                    processedBytes += entry.sizeBytes.coerceAtLeast(0L)
                }
            } finally {
                _vaultTransferProgress.value = null
            }
            val msg = if (failCount == 0) {
                "Copied $copiedCount item(s) to ${destDir.name}"
            } else {
                "Copied $copiedCount item(s); $failCount failed."
            }
            _events.emit(HomeEvent.ShowMessage(msg))
        }
    }

    fun onDeleteEntriesPermanently(entries: List<MediaEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            var deletedCount = 0
            var failedCount = 0
            val consentTargets = mutableListOf<Pair<Uri, MediaOrigin>>()
            for (entry in entries) {
                val vaultEntry = findVaultEntry(entry.id, entry.contentUri.toString())
                if (vaultEntry != null) {
                    privateVaultStorage.deleteEntryPermanently(vaultEntry)
                    deletedCount++
                } else {
                    val directPath = when (entry) {
                        is MediaEntry.Video -> entry.item.directFilePath
                        is MediaEntry.Audio -> entry.item.directFilePath
                    }
                    when (val op = mediaRepository.deleteMedia(entry.contentUri, entry.sourceInfo.origin, directPath)) {
                        is MediaOpResult.Success -> deletedCount++
                        is MediaOpResult.RequiresUserConsent -> consentTargets += entry.contentUri to entry.sourceInfo.origin
                        is MediaOpResult.Error -> failedCount++
                    }
                }
            }
            _vaultStorageSummary.value = privateVaultStorage.getVaultStorageSummary()
            if (consentTargets.size == 1 && entries.size == 1) {
                val (u, origin) = consentTargets.first()
                when (val op = mediaRepository.deleteMedia(u, origin)) {
                    is MediaOpResult.RequiresUserConsent -> {
                        pendingOperation = op.pendingOperation
                        _events.emit(HomeEvent.LaunchIntentSender(op.intentSender))
                    }
                    else -> Unit
                }
            } else if (consentTargets.isNotEmpty()) {
                when (val res = mediaRepository.deleteOriginalsAfterVaultCopy(consentTargets)) {
                    is VaultOriginalDeleteResult.RequiresConsent -> {
                        _events.emit(HomeEvent.LaunchIntentSender(res.intentSender))
                    }
                    is VaultOriginalDeleteResult.Finished -> {
                        deletedCount += res.deletedUriStrings.size
                        mediaRepository.refreshLibrary()
                    }
                }
            }
            if (deletedCount > 0) {
                _events.emit(HomeEvent.ShowMessage("Permanently deleted $deletedCount item(s)."))
            } else if (failedCount > 0) {
                _events.emit(HomeEvent.ShowMessage("Unable to delete $failedCount item(s)."))
            }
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
            updateManager: GitHubUpdateManager,
            privateVaultStorage: PrivateVaultStorage
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(
                        mediaRepository = mediaRepository,
                        preferencesRepository = preferencesRepository,
                        appLockManager = appLockManager,
                        updateManager = updateManager,
                        privateVaultStorage = privateVaultStorage
                    ) as T
                }
            }

        internal fun isVideo4K(width: Int, height: Int): Boolean =
            width >= 3840 || height >= 2160

        internal fun isVideoRecentWithin7Days(dateModifiedSec: Long, nowSec: Long): Boolean =
            dateModifiedSec >= nowSec - (7L * 86_400L)
    }
}
