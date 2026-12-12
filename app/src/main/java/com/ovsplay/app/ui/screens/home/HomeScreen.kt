package com.ovsplay.app.ui.screens.home

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import com.ovsplay.app.core.preferences.BadgePreferences
import com.ovsplay.app.ui.theme.ChipVisualStyle
import com.ovsplay.app.ui.theme.LayoutPreset
import com.ovsplay.app.ui.theme.ThumbnailSize
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ovsplay.app.R
import com.ovsplay.app.core.permissions.MediaPermissionHelper
import com.ovsplay.app.core.permissions.MediaPermissionState
import com.ovsplay.app.core.security.AppLockManager
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.data.local.vault.VaultTransferProgress
import com.ovsplay.app.domain.VideoSeriesParser
import com.ovsplay.app.domain.model.AudioItem
import com.ovsplay.app.domain.model.DuplicateConfidence
import com.ovsplay.app.domain.model.FolderGroup
import com.ovsplay.app.domain.model.FolderMediaFilter
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.SortConfig
import com.ovsplay.app.domain.model.SortDirection
import com.ovsplay.app.domain.model.SortField
import com.ovsplay.app.domain.model.VideoItem
import com.ovsplay.app.domain.model.disambiguateFolderSubtitles
import com.ovsplay.app.domain.model.filterFoldersByMediaType
import com.ovsplay.app.playback.engine.PlaybackEngineState
import com.ovsplay.app.playback.engine.PlaybackStatus
import com.ovsplay.app.playback.model.PlaybackMedia
import com.ovsplay.app.playback.model.toPlaybackQueueItem
import com.ovsplay.app.ui.components.AudioArtworkBox
import com.ovsplay.app.ui.components.BrandLogo
import com.ovsplay.app.ui.components.BrandWordmark
import com.ovsplay.app.ui.screens.lock.PrivateFolderPinScreen
import com.ovsplay.app.ui.screens.lock.PrivatePinSetupScreen
import com.ovsplay.app.ui.theme.CardVisualStyle
import com.ovsplay.app.ui.theme.LocalDesignStyle
import com.ovsplay.app.ui.theme.LocalSemanticColors
import com.ovsplay.app.ui.theme.NavVisualStyle
import com.ovsplay.app.ui.theme.OVSPlayForcedDarkTheme
import com.ovsplay.app.ui.theme.OvsIcons
import com.ovsplay.app.ui.theme.cardBorderFor
import com.ovsplay.app.ui.theme.cardSurfaceColorFor
import com.ovsplay.app.ui.theme.sheetBorderFor
import com.ovsplay.app.ui.theme.sheetSurfaceColorFor
import com.ovsplay.app.core.branding.BrandConfig
import kotlinx.coroutines.flow.SharedFlow
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface PendingPinSetupAction {
    data object EnterPrivateVault : PendingPinSetupAction
    data class LockFolder(val folderKey: String, val folderName: String) : PendingPinSetupAction
    data class LockMedia(val entry: MediaEntry) : PendingPinSetupAction
}

private sealed interface PendingVaultMoveAction {
    data class LockFolder(val folderKey: String, val folderName: String) : PendingVaultMoveAction
    data class LockMedia(val entry: MediaEntry) : PendingVaultMoveAction
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    events: SharedFlow<HomeEvent>,
    onTabSelected: (HomeTab) -> Unit,
    onToggleViewMode: () -> Unit,
    onVideosLayoutSelected: (LayoutPreset) -> Unit = {},
    onFoldersLayoutSelected: (LayoutPreset) -> Unit = {},
    onAudioLayoutSelected: (LayoutPreset) -> Unit = {},
    onThumbnailSizeSelected: (ThumbnailSize) -> Unit = {},
    onBadgePreferencesChanged: (BadgePreferences) -> Unit = {},
    onShowTopBarLogoChanged: (Boolean) -> Unit = {},
    onShowTopBarBrandNameChanged: (Boolean) -> Unit = {},
    onAutoPipOnExitToggled: (Boolean) -> Unit,
    onShowContinueWatchingToggled: (Boolean) -> Unit,
    onAutoResumeToggled: (Boolean) -> Unit,
    onSavePrivatePin: (String, String) -> Unit,
    onAcknowledgeVaultWarning: () -> Unit = {},
    onResetPinAfterDeviceAuth: (String, Boolean?) -> Unit = { _, _ -> },
    onVerifyPin: (String) -> Boolean,
    onBiometricLockToggled: (Boolean) -> Unit,
    onVaultAutoLockDelayChanged: (Long) -> Unit = {},
    onEnterPrivateVault: () -> Unit,
    onExitPrivateVault: () -> Unit,
    onLoadVaultStorageSummary: () -> Unit = {},
    onRebuildVaultIndex: () -> Unit = {},
    onMarkAllFilesPromptShown: () -> Unit = {},
    onPrivateFolderClicked: (String) -> Unit,
    onBackFromPrivateFolder: () -> Unit,
    onLockFolderToPrivate: (String, String) -> Unit,
    onUnlockFolderFromPrivate: (String, String) -> Unit,
    onLockMediaToPrivate: (MediaEntry) -> Unit,
    onUnlockVideoFromPrivate: (VideoItem) -> Unit,
    onLockVideosToPrivate: (List<VideoItem>) -> Unit = {},
    onLockFoldersToPrivate: (List<FolderGroup>) -> Unit = {},
    onUnlockVideosFromPrivate: (List<VideoItem>) -> Unit = {},
    onUnlockFoldersFromPrivate: (List<FolderGroup>) -> Unit = {},
    onBatchMoveEntries: (List<MediaEntry>, java.io.File) -> Unit = { _, _ -> },
    onBatchCopyEntries: (List<MediaEntry>, java.io.File) -> Unit = { _, _ -> },
    onDeleteEntriesPermanently: (List<MediaEntry>) -> Unit = {},
    onVideoFilterSelected: (VideoFilterPreset) -> Unit = {},
    onSeriesClicked: (String) -> Unit = {},
    onBackFromSeries: () -> Unit = {},
    onAudioSubTabSelected: (AudioSubTab) -> Unit = {},
    onAudioFolderClicked: (String) -> Unit = {},
    onBackFromAudioFolder: () -> Unit = {},
    onAudioAlbumClicked: (String) -> Unit = {},
    onBackFromAudioAlbum: () -> Unit = {},
    onAudioArtistClicked: (String) -> Unit = {},
    onBackFromAudioArtist: () -> Unit = {},
    onPlaylistClicked: (String) -> Unit = {},
    onBackFromPlaylist: () -> Unit = {},
    onToggleHideShortAudioClips: (Boolean) -> Unit = {},
    onToggleExcludedAudioFolder: (String) -> Unit = {},
    onExportPlaylists: () -> Unit = {},
    onImportPlaylists: () -> Unit = {},
    onShowVaultInBottomBarToggled: (Boolean) -> Unit = {},
    onToggleFavoriteAudio: (AudioItem) -> Unit = {},
    onToggleWatchedVideo: (VideoItem, Boolean) -> Unit = { _, _ -> },
    onCreateEmptyPlaylist: (String) -> Unit = {},
    onRenamePlaylist: (String, String) -> Unit = { _, _ -> },
    onDeletePlaylist: (String) -> Unit = {},
    onRemoveTrackFromPlaylist: (String, String) -> Unit = { _, _ -> },
    onMovePlaylistTrack: (String, Int, Int) -> Unit = { _, _, _ -> },
    onLockAudiosToPrivate: (List<AudioItem>) -> Unit = {},
    onUnlockAudioFromPrivate: (AudioItem) -> Unit = {},
    onUnlockAudiosFromPrivate: (List<AudioItem>) -> Unit = {},
    onPlayAudioNext: (AudioItem) -> Unit = {},
    onAddAudioToQueue: (AudioItem) -> Unit = {},
    onOpenUpdateReleaseInBrowser: () -> Unit = {},
    onBatchHideEntries: (List<MediaEntry>) -> Unit = {},
    onHideFolders: (List<FolderGroup>) -> Unit = {},
    onUndoHideUris: (Set<String>) -> Unit = {},
    onCreatePlaylistAndAdd: (String, List<MediaEntry>) -> Unit = { _, _ -> },
    onAddToPlaylist: (String, List<MediaEntry>) -> Unit = { _, _ -> },
    onOpenAppearance: () -> Unit = {},
    onOpenAbout: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onSortFieldSelected: (SortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onFolderClicked: (String) -> Unit,
    onBackFromFolder: () -> Unit,
    onRequestMediaPermissions: () -> Unit,
    onManageSelectedMedia: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onPickSafFolder: () -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    onRefreshRequested: () -> Unit,
    onPlayMedia: (PlaybackMedia) -> Unit,
    buildRenamedPreview: (String, String) -> String?,
    onRenameConfirmed: (MediaEntry, String) -> Unit,
    onDeleteConfirmed: (MediaEntry) -> Unit,
    onHideRequested: (MediaEntry) -> Unit,
    onUndoHide: (android.net.Uri) -> Unit,
    onUnhideSelected: (Set<String>) -> Unit,
    onUnhideAll: () -> Unit,
    onLaunchIntentSender: (android.content.IntentSender) -> Unit,
    onPrivateUiVisibilityChanged: (Boolean) -> Unit = {},
    miniPlayerMedia: PlaybackMedia? = null,
    miniPlayerEngineState: PlaybackEngineState = PlaybackEngineState(),
    onExpandMiniPlayer: () -> Unit = {},
    onToggleMiniPlayerPlayPause: () -> Unit = {},
    onNextMiniPlayer: () -> Unit = {},
    onCloseMiniPlayer: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var showSearchField by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showVaultOverflowMenu by remember { mutableStateOf(false) }
    var showHiddenSheet by remember { mutableStateOf(false) }
    var showAppSettingsSheet by remember { mutableStateOf(false) }
    var showPrivateVaultAuthGate by remember { mutableStateOf(false) }
    var showVaultChangePin by remember { mutableStateOf(false) }
    var showVaultAutoLockDialog by remember { mutableStateOf(false) }
    var showForgotPinResetScreen by remember { mutableStateOf(false) }
    var showRecoverOrphanedVaultDialog by remember { mutableStateOf(false) }
    var pendingRecoveryAction by remember { mutableStateOf<PendingPinSetupAction?>(null) }
    var recoveryAuthError by remember { mutableStateOf<String?>(null) }
    var showVaultLocationDialog by remember { mutableStateOf(false) }
    var pendingPinSetupAction by remember { mutableStateOf<PendingPinSetupAction?>(null) }
    var pendingVaultWarningAction by remember { mutableStateOf<PendingVaultMoveAction?>(null) }
    var showAllFilesPromptDialog by remember { mutableStateOf(false) }
    var pendingAllFilesDeferredAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingFolderPickerMode by remember { mutableStateOf<String?>(null) }
    var pendingFileOpEntries by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var showAddToPlaylistSheet by remember { mutableStateOf(false) }
    var pendingPlaylistEntries by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var pendingBatchDeleteEntries by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var batchPropertiesEntries by remember { mutableStateOf<List<MediaEntry>?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var renameTarget by remember { mutableStateOf<MediaEntry?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<MediaEntry?>(null) }
    var infoTarget by remember { mutableStateOf<MediaEntry?>(null) }

    LaunchedEffect(
        uiState.isPrivateVaultUnlocked,
        uiState.privateVaultFolder?.folderKey,
        uiState.activeFolder?.folderKey,
        uiState.selectedTab
    ) {
        selectedIds = emptySet()
    }

    val currentSelectableEntries: List<MediaEntry> = remember(uiState) {
        when {
            uiState.isPrivateVaultUnlocked && uiState.privateVaultFolder != null -> {
                uiState.privateVaultFolder.videos.map { MediaEntry.Video(it) } +
                    uiState.privateVaultFolder.audios.map { MediaEntry.Audio(it) }
            }
            uiState.isPrivateVaultUnlocked -> {
                uiState.lockedVideosInVault.map { MediaEntry.Video(it) } +
                    uiState.lockedAudiosInVault.map { MediaEntry.Audio(it) }
            }
            uiState.activeFolder != null -> {
                uiState.activeFolder.videos.map { MediaEntry.Video(it) } +
                    uiState.activeFolder.audios.map { MediaEntry.Audio(it) }
            }
            uiState.selectedTab == HomeTab.VIDEOS -> {
                if (uiState.videoFilter == VideoFilterPreset.SERIES && uiState.activeSeries != null) {
                    uiState.activeSeries.episodes.map { MediaEntry.Video(it.video) }
                } else if (uiState.videoFilter == VideoFilterPreset.SERIES) {
                    emptyList()
                } else {
                    uiState.videos.map { MediaEntry.Video(it) }
                }
            }
            uiState.selectedTab == HomeTab.AUDIO -> {
                val activeAudioList = when {
                    uiState.activeAudioFolder != null -> uiState.activeAudioFolder.audios
                    uiState.activeAudioPlaylist != null -> uiState.activePlaylistAudios
                    uiState.audioSubTab == AudioSubTab.FAVORITES -> uiState.favoriteAudios
                    uiState.audioSubTab == AudioSubTab.RECENT -> uiState.recentAudios
                    else -> uiState.audios
                }
                activeAudioList.map { MediaEntry.Audio(it) }
            }
            else -> emptyList()
        }
    }
    val currentSelectableFolders: List<FolderGroup> = remember(uiState) {
        when {
            uiState.isPrivateVaultUnlocked && uiState.privateVaultFolder == null -> uiState.lockedFoldersInVault
            !uiState.isPrivateVaultUnlocked && uiState.activeFolder == null && uiState.selectedTab == HomeTab.FOLDERS -> uiState.folders
            else -> emptyList()
        }
    }
    val totalSelectableCount = currentSelectableFolders.size + currentSelectableEntries.size
    val allSelectableIds: Set<String> = remember(currentSelectableFolders, currentSelectableEntries) {
        buildSet {
            currentSelectableFolders.forEach { add("folder_${it.folderKey}") }
            currentSelectableEntries.forEach { add(it.id) }
        }
    }
    val activeSelectedIds = remember(selectedIds, allSelectableIds) {
        selectedIds.intersect(allSelectableIds)
    }
    val isSelectionMode = activeSelectedIds.isNotEmpty()
    val selectedFolders = remember(currentSelectableFolders, activeSelectedIds) {
        currentSelectableFolders.filter { "folder_${it.folderKey}" in activeSelectedIds }
    }
    val selectedEntries = remember(currentSelectableEntries, selectedFolders, activeSelectedIds) {
        val direct = currentSelectableEntries.filter { it.id in activeSelectedIds }
        val fromFolders = selectedFolders.flatMap { f ->
            f.videos.map { MediaEntry.Video(it) } + f.audios.map { MediaEntry.Audio(it) }
        }
        (direct + fromFolders).distinctBy { it.id }
    }

    val toggleSelection: (String) -> Unit = { id ->
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }
    val ensureSelected: (String) -> Unit = { id ->
        if (id in allSelectableIds && id !in selectedIds) {
            selectedIds = selectedIds + id
        }
    }

    val runOrPromptAllFilesAccess: (() -> Unit) -> Unit = { action ->
        if (!MediaPermissionHelper.hasAllFilesAccess(context) &&
            !uiState.userSettings.hasShownAllFilesPrompt
        ) {
            pendingAllFilesDeferredAction = action
            showAllFilesPromptDialog = true
        } else {
            action()
        }
    }

    // Track any visible Vault/PIN/Setup screen so MainActivity keeps FLAG_SECURE active for Recents privacy.
    val isPrivateUiVisible = uiState.isPrivateVaultUnlocked ||
        showPrivateVaultAuthGate ||
        showVaultChangePin ||
        showForgotPinResetScreen ||
        showRecoverOrphanedVaultDialog ||
        pendingRecoveryAction != null ||
        pendingPinSetupAction != null ||
        pendingVaultWarningAction != null
    LaunchedEffect(isPrivateUiVisible) {
        onPrivateUiVisibilityChanged(isPrivateUiVisible)
    }
    DisposableEffect(Unit) {
        onDispose { onPrivateUiVisibilityChanged(false) }
    }

    // Stealth auto-exit when app goes to background (ON_STOP)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (showPrivateVaultAuthGate || pendingPinSetupAction != null || showVaultChangePin || showForgotPinResetScreen || showRecoverOrphanedVaultDialog || pendingRecoveryAction != null) {
                    onExitPrivateVault()
                }
                showPrivateVaultAuthGate = false
                pendingPinSetupAction = null
                showVaultChangePin = false
                showForgotPinResetScreen = false
                showRecoverOrphanedVaultDialog = false
                pendingRecoveryAction = null
                recoveryAuthError = null
                pendingVaultWarningAction = null
                showVaultOverflowMenu = false
                showOverflowMenu = false
                showSortMenu = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openPrivateFolderGate = {
        if (uiState.userSettings.encryptedPinPayload.isNullOrBlank()) {
            if (uiState.hasRecoverableOrphanedVault) {
                recoveryAuthError = null
                pendingRecoveryAction = PendingPinSetupAction.EnterPrivateVault
                showRecoverOrphanedVaultDialog = true
            } else {
                pendingPinSetupAction = PendingPinSetupAction.EnterPrivateVault
            }
        } else {
            showPrivateVaultAuthGate = true
        }
    }

    val requestLockFolder: (String, String) -> Unit = { folderKey, folderName ->
        runOrPromptAllFilesAccess {
            if (uiState.userSettings.encryptedPinPayload.isNullOrBlank()) {
                val action = PendingPinSetupAction.LockFolder(folderKey, folderName)
                if (uiState.hasRecoverableOrphanedVault) {
                    recoveryAuthError = null
                    pendingRecoveryAction = action
                    showRecoverOrphanedVaultDialog = true
                } else {
                    pendingPinSetupAction = action
                }
            } else if (!uiState.userSettings.hasAcknowledgedVaultWarning) {
                pendingVaultWarningAction = PendingVaultMoveAction.LockFolder(folderKey, folderName)
            } else {
                onLockFolderToPrivate(folderKey, folderName)
            }
        }
    }

    val requestLockMedia: (MediaEntry) -> Unit = { entry ->
        runOrPromptAllFilesAccess {
            if (uiState.userSettings.encryptedPinPayload.isNullOrBlank()) {
                val action = PendingPinSetupAction.LockMedia(entry)
                if (uiState.hasRecoverableOrphanedVault) {
                    recoveryAuthError = null
                    pendingRecoveryAction = action
                    showRecoverOrphanedVaultDialog = true
                } else {
                    pendingPinSetupAction = action
                }
            } else if (!uiState.userSettings.hasAcknowledgedVaultWarning) {
                pendingVaultWarningAction = PendingVaultMoveAction.LockMedia(entry)
            } else {
                onLockMediaToPrivate(entry)
            }
        }
    }

    val hasActiveModalOrDialog = infoTarget != null ||
        renameTarget != null ||
        deleteConfirmTarget != null ||
        batchPropertiesEntries != null ||
        showBatchDeleteDialog ||
        showAddToPlaylistSheet ||
        pendingFolderPickerMode != null ||
        showAllFilesPromptDialog ||
        showVaultLocationDialog ||
        showRecoverOrphanedVaultDialog ||
        showForgotPinResetScreen ||
        pendingVaultWarningAction != null ||
        showPrivateVaultAuthGate ||
        pendingPinSetupAction != null ||
        showVaultChangePin ||
        showVaultAutoLockDialog ||
        showHiddenSheet ||
        showAppSettingsSheet ||
        showSortMenu ||
        showOverflowMenu ||
        showVaultOverflowMenu

    val hasActiveAudioDetail = uiState.activeAudioFolder != null ||
        uiState.activeAudioAlbum != null ||
        uiState.activeAudioArtist != null ||
        uiState.activeAudioPlaylist != null

    val backAction = resolveHomeBackAction(
        hasActiveModalOrDialog = hasActiveModalOrDialog,
        isSelectionMode = isSelectionMode,
        isSearchOpen = uiState.searchQuery.isNotEmpty() || showSearchField,
        isPrivateVaultUnlocked = uiState.isPrivateVaultUnlocked,
        hasPrivateVaultFolder = uiState.privateVaultFolder != null,
        hasActiveSeries = uiState.videoFilter == VideoFilterPreset.SERIES && uiState.activeSeries != null,
        hasActiveFolder = uiState.activeFolder != null,
        hasActiveAudioDetail = hasActiveAudioDetail,
        selectedTab = uiState.selectedTab
    )

    BackHandler(enabled = backAction != HomeBackAction.ALLOW_SYSTEM_EXIT) {
        when (backAction) {
            HomeBackAction.DISMISS_MODAL_OR_DIALOG -> when {
                infoTarget != null -> infoTarget = null
                renameTarget != null -> renameTarget = null
                deleteConfirmTarget != null -> deleteConfirmTarget = null
                batchPropertiesEntries != null -> batchPropertiesEntries = null
                showBatchDeleteDialog -> {
                    showBatchDeleteDialog = false
                    pendingBatchDeleteEntries = emptyList()
                }
                showAddToPlaylistSheet -> {
                    showAddToPlaylistSheet = false
                    pendingPlaylistEntries = emptyList()
                }
                pendingFolderPickerMode != null -> {
                    pendingFolderPickerMode = null
                    pendingFileOpEntries = emptyList()
                }
                showAllFilesPromptDialog -> {
                    showAllFilesPromptDialog = false
                    pendingAllFilesDeferredAction = null
                }
                showVaultLocationDialog -> showVaultLocationDialog = false
                showRecoverOrphanedVaultDialog -> {
                    showRecoverOrphanedVaultDialog = false
                    pendingRecoveryAction = null
                    recoveryAuthError = null
                }
                showForgotPinResetScreen -> {
                    showForgotPinResetScreen = false
                    onExitPrivateVault()
                }
                pendingVaultWarningAction != null -> pendingVaultWarningAction = null
                showPrivateVaultAuthGate -> {
                    showPrivateVaultAuthGate = false
                    onExitPrivateVault()
                }
                pendingPinSetupAction != null -> pendingPinSetupAction = null
                showVaultChangePin -> showVaultChangePin = false
                showVaultAutoLockDialog -> showVaultAutoLockDialog = false
                showHiddenSheet -> showHiddenSheet = false
                showAppSettingsSheet -> showAppSettingsSheet = false
                showSortMenu -> showSortMenu = false
                showOverflowMenu -> showOverflowMenu = false
                showVaultOverflowMenu -> showVaultOverflowMenu = false
            }
            HomeBackAction.EXIT_MULTI_SELECT -> selectedIds = emptySet()
            HomeBackAction.CLOSE_SEARCH -> {
                if (uiState.searchQuery.isNotEmpty()) onSearchQueryChanged("")
                showSearchField = false
            }
            HomeBackAction.EXIT_PRIVATE_VAULT_FOLDER -> onBackFromPrivateFolder()
            HomeBackAction.EXIT_PRIVATE_VAULT -> onExitPrivateVault()
            HomeBackAction.POP_SERIES_DETAIL -> onBackFromSeries()
            HomeBackAction.POP_FOLDER_DETAIL -> onBackFromFolder()
            HomeBackAction.POP_AUDIO_SUB_DETAIL -> when {
                uiState.activeAudioFolder != null -> onBackFromAudioFolder()
                uiState.activeAudioAlbum != null -> onBackFromAudioAlbum()
                uiState.activeAudioArtist != null -> onBackFromAudioArtist()
                uiState.activeAudioPlaylist != null -> onBackFromPlaylist()
            }
            HomeBackAction.RETURN_TO_VIDEOS_TAB -> onTabSelected(HomeTab.VIDEOS)
            HomeBackAction.ALLOW_SYSTEM_EXIT -> Unit
        }
    }

    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is HomeEvent.LaunchIntentSender -> onLaunchIntentSender(event.intentSender)
                is HomeEvent.ShowMessage -> {
                    val hasUndo = event.undoHideUri != null ||
                        event.undoHideUris.isNotEmpty()
                    val customDuration = event.durationMs
                    coroutineScope {
                        val dismissJob = if (customDuration > 4_000L || hasUndo) {
                            launch {
                                delay(customDuration.coerceAtLeast(4_000L))
                                snackbarHostState.currentSnackbarData?.dismiss()
                            }
                        } else null
                        val res = snackbarHostState.showSnackbar(
                            message = event.message,
                            actionLabel = if (hasUndo) "Undo" else null,
                            duration = if (customDuration > 4_000L) SnackbarDuration.Indefinite else SnackbarDuration.Short
                        )
                        dismissJob?.cancel()
                        if (res == SnackbarResult.ActionPerformed) {
                            event.undoHideUri?.let(onUndoHide)
                            if (event.undoHideUris.isNotEmpty()) onUndoHideUris(event.undoHideUris)
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (isSelectionMode) {
                val singleMedia = if (activeSelectedIds.size == 1 && selectedFolders.isEmpty()) {
                    selectedEntries.singleOrNull()
                } else null
                SelectionBottomActionBar(
                    allSelected = totalSelectableCount > 0 && activeSelectedIds.size >= totalSelectableCount,
                    canRename = singleMedia != null,
                    canPlaylistAndFileOps = selectedEntries.isNotEmpty(),
                    onSelectAllToggle = {
                        selectedIds = if (activeSelectedIds.size >= totalSelectableCount) {
                            emptySet()
                        } else {
                            allSelectableIds
                        }
                    },
                    onMove = {
                        val targets = selectedEntries
                        if (targets.isEmpty()) return@SelectionBottomActionBar
                        runOrPromptAllFilesAccess {
                            pendingFileOpEntries = targets
                            pendingFolderPickerMode = "MOVE"
                        }
                    },
                    onCopy = {
                        val targets = selectedEntries
                        if (targets.isEmpty()) return@SelectionBottomActionBar
                        pendingFileOpEntries = targets
                        pendingFolderPickerMode = "COPY"
                    },
                    onAddToPlaylist = {
                        val targets = selectedEntries
                        if (targets.isEmpty()) return@SelectionBottomActionBar
                        pendingPlaylistEntries = targets
                        showAddToPlaylistSheet = true
                    },
                    onProperties = {
                        if (singleMedia != null) {
                            infoTarget = singleMedia
                        } else if (selectedEntries.isNotEmpty()) {
                            batchPropertiesEntries = selectedEntries
                        }
                    },
                    onRename = {
                        singleMedia?.let { target ->
                            runOrPromptAllFilesAccess {
                                renameTarget = target
                            }
                        }
                    },
                    onDelete = {
                        val targets = selectedEntries
                        if (targets.isEmpty()) return@SelectionBottomActionBar
                        runOrPromptAllFilesAccess {
                            pendingBatchDeleteEntries = targets
                            showBatchDeleteDialog = true
                        }
                    }
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (miniPlayerMedia != null && !uiState.isPrivateVaultUnlocked && !miniPlayerMedia.isPrivate) {
                        OVSPlayForcedDarkTheme(
                            accentOption = uiState.userSettings.appearance.accentOption,
                            accentHex = uiState.userSettings.appearance.accentHex,
                            useDynamicColor = uiState.userSettings.appearance.useDynamicColor
                        ) {
                            FloatingMiniPlayerDock(
                                media = miniPlayerMedia,
                                engineState = miniPlayerEngineState,
                                onExpand = onExpandMiniPlayer,
                                onTogglePlayPause = onToggleMiniPlayerPlayPause,
                                onNext = onNextMiniPlayer,
                                onClose = onCloseMiniPlayer
                            )
                        }
                    }
                    val designStyle = LocalDesignStyle.current
                    val isTopNav = designStyle.navStyle == NavVisualStyle.TOP_TABS ||
                        designStyle.navStyle == NavVisualStyle.TOP_FILLED_PILL
                    if (!isTopNav &&
                        (!uiState.isPrivateVaultUnlocked || uiState.privateVaultFolder == null)
                    ) {
                        HomeBottomNavigationBar(
                            selectedTab = if (uiState.isPrivateVaultUnlocked) HomeTab.VAULT else uiState.selectedTab,
                            isVaultUnlocked = uiState.isPrivateVaultUnlocked,
                            showVaultTab = uiState.showVaultInBottomBar,
                            onSelectTab = { tab ->
                                if (tab == HomeTab.VAULT) {
                                    if (!uiState.isPrivateVaultUnlocked) {
                                        openPrivateFolderGate()
                                    }
                                } else {
                                    if (uiState.isPrivateVaultUnlocked) {
                                        onExitPrivateVault()
                                    }
                                    onTabSelected(tab)
                                }
                            }
                        )
                    }
                }
            }
        },
        topBar = {
            val designStyle = LocalDesignStyle.current
            val headerModifier = if (designStyle.hasHeaderGlow) {
                Modifier.background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
            } else {
                Modifier.background(MaterialTheme.colorScheme.background)
            }
            Box(modifier = Modifier.fillMaxWidth().then(headerModifier)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        isSelectionMode -> {
                            val singleMedia = if (activeSelectedIds.size == 1 && selectedFolders.isEmpty()) {
                                selectedEntries.singleOrNull()
                            } else null
                            SelectionTopBar(
                                selectedCount = activeSelectedIds.size,
                                totalCount = totalSelectableCount.coerceAtLeast(activeSelectedIds.size),
                                isInsideVault = uiState.isPrivateVaultUnlocked,
                                hasFoldersSelected = selectedFolders.isNotEmpty() && selectedEntries.isEmpty(),
                                singleSelectedEntry = singleMedia,
                                onClearSelection = { selectedIds = emptySet() },
                                onLockOrUnlock = {
                                    if (uiState.isPrivateVaultUnlocked) {
                                        val foldersToUnlock = selectedFolders
                                        val videosToUnlock = selectedEntries
                                            .filterIsInstance<MediaEntry.Video>()
                                            .map { it.item }
                                            .filter { v -> foldersToUnlock.none { f -> v in f.videos } }
                                        val audiosToUnlock = selectedEntries
                                            .filterIsInstance<MediaEntry.Audio>()
                                            .map { it.item }
                                            .filter { a -> foldersToUnlock.none { f -> a in f.audios } }
                                        selectedIds = emptySet()
                                        if (foldersToUnlock.isNotEmpty()) onUnlockFoldersFromPrivate(foldersToUnlock)
                                        if (videosToUnlock.isNotEmpty()) onUnlockVideosFromPrivate(videosToUnlock)
                                        if (audiosToUnlock.isNotEmpty()) onUnlockAudiosFromPrivate(audiosToUnlock)
                                    } else {
                                        val foldersToLock = selectedFolders
                                        val videosToLock = selectedEntries
                                            .filterIsInstance<MediaEntry.Video>()
                                            .map { it.item }
                                            .filter { v -> foldersToLock.none { f -> v in f.videos } }
                                        val audiosToLock = selectedEntries
                                            .filterIsInstance<MediaEntry.Audio>()
                                            .map { it.item }
                                            .filter { a -> foldersToLock.none { f -> a in f.audios } }
                                        runOrPromptAllFilesAccess {
                                            selectedIds = emptySet()
                                            if (foldersToLock.isNotEmpty()) onLockFoldersToPrivate(foldersToLock)
                                            if (videosToLock.isNotEmpty()) onLockVideosToPrivate(videosToLock)
                                            if (audiosToLock.isNotEmpty()) onLockAudiosToPrivate(audiosToLock)
                                        }
                                    }
                                },
                                onShare = {
                                    val targets = selectedEntries
                                    if (targets.isEmpty() || !shareMediaEntries(context, targets)) {
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar("Unable to share selected item(s).")
                                        }
                                    }
                                    selectedIds = emptySet()
                                },
                                onHide = {
                                    val targets = selectedEntries
                                    selectedIds = emptySet()
                                    if (targets.isNotEmpty()) {
                                        onBatchHideEntries(targets)
                                    }
                                }
                            )
                        }

                        uiState.isPrivateVaultUnlocked -> {
                            val vaultFolder = uiState.privateVaultFolder
                            IconButton(
                                onClick = {
                                    if (vaultFolder != null) {
                                        onBackFromPrivateFolder()
                                    } else {
                                        onExitPrivateVault()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = OvsIcons.back(),
                                    contentDescription = stringResource(R.string.cd_back),
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = vaultFolder?.name ?: "Private Folder",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (vaultFolder != null) {
                                    Text(
                                        text = "${vaultFolder.videos.size} videos",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Box {
                                IconButton(onClick = { showVaultOverflowMenu = true }) {
                                    Icon(
                                        imageVector = OvsIcons.moreVert(),
                                        contentDescription = "Private Folder options",
                                        tint = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                                DropdownMenu(
                                    expanded = showVaultOverflowMenu,
                                    onDismissRequest = { showVaultOverflowMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Change PIN") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Lock, contentDescription = null)
                                        },
                                        onClick = {
                                            showVaultOverflowMenu = false
                                            showVaultChangePin = true
                                        }
                                    )
                                    val biometricAvailable = AppLockManager.canAuthenticateBiometric(context)
                                    val bioOn = uiState.userSettings.appLockBiometricEnabled && biometricAvailable
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (bioOn) "Fingerprint Unlock: ON" else "Fingerprint Unlock: OFF"
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Fingerprint,
                                                contentDescription = null,
                                                tint = if (bioOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        onClick = {
                                            showVaultOverflowMenu = false
                                            if (biometricAvailable) {
                                                onBiometricLockToggled(!uiState.userSettings.appLockBiometricEnabled)
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            val curDelay = com.ovsplay.app.core.preferences.VaultAutoLockDelay
                                                .fromDelayMs(uiState.userSettings.vaultAutoLockDelayMs)
                                            Text("Auto-lock: ${curDelay.label}")
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Timer, contentDescription = null)
                                        },
                                        onClick = {
                                            showVaultOverflowMenu = false
                                            showVaultAutoLockDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Lock & Exit") },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        },
                                        onClick = {
                                            showVaultOverflowMenu = false
                                            onExitPrivateVault()
                                        }
                                    )
                                }
                            }
                        }

                        uiState.activeFolder != null -> {
                            IconButton(onClick = onBackFromFolder) {
                                Icon(
                                    imageVector = OvsIcons.back(),
                                    contentDescription = "Back to Folders",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = uiState.activeFolder.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${uiState.activeFolder.videos.size} videos · ${uiState.activeFolder.audios.size} audio",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            IconButton(onClick = {
                                if (showSearchField && uiState.searchQuery.isNotEmpty()) {
                                    onSearchQueryChanged("")
                                } else {
                                    showSearchField = !showSearchField
                                }
                            }) {
                                Icon(
                                    imageVector = if (showSearchField || uiState.searchQuery.isNotEmpty()) {
                                        OvsIcons.close()
                                    } else {
                                        OvsIcons.search()
                                    },
                                    contentDescription = "Search library"
                                )
                            }
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Box {
                                        Icon(
                                            imageVector = OvsIcons.moreVert(),
                                            contentDescription = "Library Options"
                                        )
                                        if (uiState.isUpdateAvailable) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.background)
                                                    .padding(1.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                    }
                                }
                                HomeOverflowMenus(
                                    showOverflowMenu = showOverflowMenu,
                                    showSortMenu = showSortMenu,
                                    uiState = uiState,
                                    onDismissOverflow = { showOverflowMenu = false },
                                    onDismissSort = { showSortMenu = false },
                                    onOpenSort = {
                                        showOverflowMenu = false
                                        showSortMenu = true
                                    },
                                    onSortFieldSelected = { field ->
                                        onSortFieldSelected(field)
                                        showSortMenu = false
                                    },
                                    onToggleSortDirection = {
                                        onToggleSortDirection()
                                        showSortMenu = false
                                    },
                                    onAddFolder = {
                                        showOverflowMenu = false
                                        onPickSafFolder()
                                    },
                                    onRefreshLibrary = {
                                        showOverflowMenu = false
                                        onRefreshRequested()
                                    },
                                    onOpenHiddenMedia = {
                                        showOverflowMenu = false
                                        showHiddenSheet = true
                                    },
                                    onOpenPrivateFolder = {
                                        showOverflowMenu = false
                                        openPrivateFolderGate()
                                    },
                                    onOpenAppSettings = {
                                        showOverflowMenu = false
                                        showAppSettingsSheet = true
                                    },
                                    onOpenAbout = {
                                        showOverflowMenu = false
                                        onOpenAbout()
                                    },
                                    onOpenUpdateRelease = {
                                        showOverflowMenu = false
                                        onOpenUpdateReleaseInBrowser()
                                    }
                                )
                            }
                        }

                        else -> {
                            val showTopBarLogo = uiState.userSettings.appearance.showTopBarLogo
                            val showTopBarBrandName = uiState.userSettings.appearance.showTopBarBrandName
                            if (showTopBarLogo) {
                                BrandLogo(
                                    size = 28.dp,
                                    cornerRadius = 8.dp,
                                    modifier = Modifier.padding(start = 10.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            if (showTopBarBrandName) {
                                BrandWordmark(
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    ovsColor = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = if (showTopBarLogo) 0.dp else 10.dp)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }

                            // Balanced action icons on the right: Search, Layout Toggle
                            IconButton(onClick = {
                                if (showSearchField && uiState.searchQuery.isNotEmpty()) {
                                    onSearchQueryChanged("")
                                } else {
                                    showSearchField = !showSearchField
                                }
                            }) {
                                Icon(
                                    imageVector = if (showSearchField || uiState.searchQuery.isNotEmpty()) {
                                        OvsIcons.close()
                                    } else {
                                        OvsIcons.search()
                                    },
                                    contentDescription = "Search library"
                                )
                            }

                            IconButton(
                                onClick = {
                                    onToggleViewMode()
                                    if (uiState.selectedTab == HomeTab.MORE) {
                                        onTabSelected(HomeTab.VIDEOS)
                                    }
                                }
                            ) {
                                val currentTabLayout = when (uiState.selectedTab) {
                                    HomeTab.FOLDERS -> uiState.userSettings.appearance.foldersLayout
                                    HomeTab.AUDIO -> uiState.userSettings.appearance.audioLayout
                                    else -> uiState.userSettings.appearance.videosLayout
                                }
                                Icon(
                                    imageVector = if (currentTabLayout != LayoutPreset.GRID) {
                                        OvsIcons.grid()
                                    } else {
                                        OvsIcons.list()
                                    },
                                    contentDescription = "Toggle List or Grid view"
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            val designStyle = LocalDesignStyle.current
            val isTopNav = designStyle.navStyle == NavVisualStyle.TOP_TABS ||
                designStyle.navStyle == NavVisualStyle.TOP_FILLED_PILL
            if (isTopNav &&
                !isSelectionMode &&
                (!uiState.isPrivateVaultUnlocked || uiState.privateVaultFolder == null)
            ) {
                HomeTopTabBar(
                    selectedTab = if (uiState.isPrivateVaultUnlocked) HomeTab.VAULT else uiState.selectedTab,
                    isVaultUnlocked = uiState.isPrivateVaultUnlocked,
                    showVaultTab = uiState.showVaultInBottomBar,
                    isFilledPill = designStyle.navStyle == NavVisualStyle.TOP_FILLED_PILL,
                    onSelectTab = { tab ->
                        if (tab == HomeTab.VAULT) {
                            if (!uiState.isPrivateVaultUnlocked) {
                                openPrivateFolderGate()
                            }
                        } else {
                            if (uiState.isPrivateVaultUnlocked) {
                                onExitPrivateVault()
                            }
                            onTabSelected(tab)
                        }
                    }
                )
            }
            if (uiState.isScanning) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer
                )
            }

            if (uiState.isPrivateVaultUnlocked) {
                PrivateVaultContent(
                    uiState = uiState,
                    isSelectionMode = isSelectionMode,
                    selectedIds = activeSelectedIds,
                    onToggleSelection = toggleSelection,
                    onEnsureSelected = ensureSelected,
                    onPrivateFolderClicked = onPrivateFolderClicked,
                    onUnlockFolderFromPrivate = onUnlockFolderFromPrivate,
                    onUnlockVideoFromPrivate = onUnlockVideoFromPrivate,
                    onUnlockAudioFromPrivate = onUnlockAudioFromPrivate,
                    onPlayMedia = onPlayMedia,
                    onRename = { entry -> runOrPromptAllFilesAccess { renameTarget = entry } },
                    onDelete = { entry ->
                        runOrPromptAllFilesAccess {
                            pendingBatchDeleteEntries = listOf(entry)
                            showBatchDeleteDialog = true
                        }
                    },
                    onHide = onHideRequested,
                    onShowInfo = { infoTarget = it }
                )
            } else {
                // Android 14+ Partial / Selected Media non-blocking pill
                if (uiState.permissionStatus.isPartialVisualAccess) {
                    PartialAccessPill(
                        onManageSelectedClick = onManageSelectedMedia,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                val hasAnyMediaOrSaf = uiState.videos.isNotEmpty() ||
                    uiState.audios.isNotEmpty() ||
                    uiState.folders.isNotEmpty() ||
                    uiState.safFolders.isNotEmpty()

                if (uiState.permissionStatus.state == MediaPermissionState.DENIED && !hasAnyMediaOrSaf) {
                    PermissionDeniedView(
                        onRequestPermission = onRequestMediaPermissions,
                        onPickSafFolder = onPickSafFolder,
                        onOpenSettings = onOpenAppSettings,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSearchField || uiState.searchQuery.isNotEmpty()
                    ) {
                        SearchBarField(
                            query = uiState.searchQuery,
                            onQueryChange = onSearchQueryChanged,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    when {
                        uiState.activeFolder != null -> {
                            val folderAppearance = uiState.userSettings.appearance
                            FolderDetailList(
                                folder = uiState.activeFolder,
                                thumbnailWidth = folderAppearance.thumbnailSize.listWidthDp.dp,
                                thumbnailSize = folderAppearance.thumbnailSize,
                                badges = folderAppearance.badges,
                                isSelectionMode = isSelectionMode,
                                selectedIds = activeSelectedIds,
                                onToggleSelection = toggleSelection,
                                onEnsureSelected = ensureSelected,
                                onMediaClick = { entry ->
                                    PlaybackMedia.fromFolder(uiState.activeFolder, entry.id)
                                        ?.let(onPlayMedia)
                                },
                                onRename = { entry -> runOrPromptAllFilesAccess { renameTarget = entry } },
                                onDelete = { entry ->
                                    runOrPromptAllFilesAccess {
                                        if (MediaPermissionHelper.hasAllFilesAccess(context)) {
                                            pendingBatchDeleteEntries = listOf(entry)
                                            showBatchDeleteDialog = true
                                        } else {
                                            handleDeleteTrigger(
                                                entry = entry,
                                                onRequireInAppConfirm = { deleteConfirmTarget = it },
                                                onDirectDelete = onDeleteConfirmed
                                            )
                                        }
                                    }
                                },
                                onHide = onHideRequested,
                                onShowInfo = { infoTarget = it },
                                onMoveVideoToPrivate = { entry -> requestLockMedia(entry) }
                            )
                        }

                    uiState.selectedTab == HomeTab.VIDEOS -> {
                        val isSeriesRoot = uiState.videoFilter == VideoFilterPreset.SERIES
                        val activeSeries = uiState.activeSeries
                        if (isSeriesRoot && activeSeries != null) {
                            val seriesAppearance = uiState.userSettings.appearance
                            SeriesDetailView(
                                series = activeSeries,
                                watchedVideoUris = uiState.watchedVideoUris,
                                videoProgressByUri = uiState.videoProgressByUri,
                                thumbnailWidth = seriesAppearance.thumbnailSize.listWidthDp.dp,
                                badges = seriesAppearance.badges,
                                isSelectionMode = isSelectionMode,
                                selectedIds = activeSelectedIds,
                                onBack = onBackFromSeries,
                                onToggleSelection = toggleSelection,
                                onEnsureSelected = ensureSelected,
                                onPlayEpisode = { epVideo ->
                                    PlaybackMedia.fromVideos(activeSeries.episodes.map { it.video }, epVideo.id)
                                        ?.let(onPlayMedia)
                                },
                                onResumeNextEpisode = { nextVideo ->
                                    PlaybackMedia.fromVideos(activeSeries.episodes.map { it.video }, nextVideo.id)
                                        ?.let(onPlayMedia)
                                },
                                onRename = { entry -> runOrPromptAllFilesAccess { renameTarget = entry } },
                                onDelete = { entry ->
                                    runOrPromptAllFilesAccess {
                                        if (MediaPermissionHelper.hasAllFilesAccess(context)) {
                                            pendingBatchDeleteEntries = listOf(entry)
                                            showBatchDeleteDialog = true
                                        } else {
                                            handleDeleteTrigger(
                                                entry = entry,
                                                onRequireInAppConfirm = { deleteConfirmTarget = it },
                                                onDirectDelete = onDeleteConfirmed
                                            )
                                        }
                                    }
                                },
                                onHide = onHideRequested,
                                onShowInfo = { infoTarget = it },
                                onMoveToPrivate = { entry -> requestLockMedia(entry) },
                                onToggleWatched = onToggleWatchedVideo
                            )
                        } else if (uiState.videos.isEmpty() && uiState.videoFilter == VideoFilterPreset.ALL) {
                            EmptyLibraryView(
                                icon = OvsIcons.videos(),
                                title = if (uiState.searchQuery.isNotBlank()) "No matching videos" else "No videos found",
                                subtitle = if (!uiState.permissionStatus.canReadVideos) {
                                    "Grant video access or add a SAF folder to browse videos."
                                } else {
                                    "Add a custom folder via SAF or place videos on your device."
                                },
                                actionLabel = if (!uiState.permissionStatus.canReadVideos) {
                                    "Grant Video Access"
                                } else {
                                    "Add SAF Folder"
                                },
                                onAction = if (!uiState.permissionStatus.canReadVideos) {
                                    onRequestMediaPermissions
                                } else {
                                    onPickSafFolder
                                }
                            )
                        } else {
                            val videosListState = rememberLazyListState()
                            val haptic = LocalHapticFeedback.current
                            val designStyle = LocalDesignStyle.current
                            val appearance = uiState.userSettings.appearance
                            val videosLayout = appearance.videosLayout
                            val thumbWidth = appearance.thumbnailSize.listWidthDp.dp
                            val badges = appearance.badges
                            val screenWidthDp = LocalConfiguration.current.screenWidthDp
                            val gridColumns = if (screenWidthDp >= 600) 3 else 2
                            val validVideoIds = remember(uiState.videos) { uiState.videos.mapTo(HashSet()) { it.id } }
                            val itemSpacing = if (videosLayout == LayoutPreset.COMPACT_LIST) {
                                (designStyle.itemSpacing * 0.5f).coerceAtLeast(4.dp)
                            } else {
                                designStyle.itemSpacing
                            }
                            LazyColumn(
                                state = videosListState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .dragToSelectRows(
                                        listState = videosListState,
                                        haptic = haptic,
                                        keyToSelectionId = { key ->
                                            val k = key as? String
                                            k?.takeIf { it in validVideoIds }
                                        },
                                        onEnsureSelected = ensureSelected
                                    ),
                                contentPadding = PaddingValues(horizontal = designStyle.screenPadding, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(itemSpacing)
                            ) {
                                item(key = "video_filter_chips") {
                                    val chipShape = RoundedCornerShape(designStyle.chipCornerRadius)
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(VideoFilterPreset.entries.size, key = { VideoFilterPreset.entries[it].name }) { idx ->
                                            val preset = VideoFilterPreset.entries[idx]
                                            val selected = uiState.videoFilter == preset
                                            val unselectedFill = when {
                                                designStyle.chipStyle == ChipVisualStyle.FLAT_TEXT -> Color.Transparent
                                                designStyle.cardStyle == CardVisualStyle.OUTLINED -> Color.Transparent
                                                else -> MaterialTheme.colorScheme.surfaceContainer
                                            }
                                            val chipFill = when {
                                                selected && designStyle.chipStyle == ChipVisualStyle.FLAT_TEXT -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                selected -> MaterialTheme.colorScheme.primary
                                                else -> unselectedFill
                                            }
                                            val chipTextColor = when {
                                                selected && designStyle.chipStyle == ChipVisualStyle.FLAT_TEXT -> MaterialTheme.colorScheme.primary
                                                selected -> MaterialTheme.colorScheme.onPrimary
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                            val chipBorder = when {
                                                selected -> null
                                                designStyle.chipStyle == ChipVisualStyle.FLAT_TEXT -> null
                                                designStyle.cardStyle == CardVisualStyle.OUTLINED || designStyle.chipStyle == ChipVisualStyle.COMPACT_RECT -> {
                                                    androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                                }
                                                else -> null
                                            }
                                            Surface(
                                                shape = chipShape,
                                                color = chipFill,
                                                border = chipBorder,
                                                modifier = Modifier
                                                    .clip(chipShape)
                                                    .clickable { onVideoFilterSelected(preset) }
                                            ) {
                                                Text(
                                                    text = preset.label,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = chipTextColor,
                                                    modifier = Modifier.padding(
                                                        horizontal = if (designStyle.chipStyle == ChipVisualStyle.COMPACT_RECT) 10.dp else 14.dp,
                                                        vertical = if (designStyle.chipStyle == ChipVisualStyle.COMPACT_RECT) 5.dp else 7.dp
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                                if (isSeriesRoot) {
                                    if (uiState.videoSeries.isEmpty()) {
                                        item(key = "empty_series_list") {
                                            EmptyLibraryView(
                                                icon = OvsIcons.videos(),
                                                title = "No series detected",
                                                subtitle = "Place 2 or more episodes (e.g. S01E01, Ep 01, [01]) in your library to group them automatically.",
                                                actionLabel = "Show All",
                                                onAction = { onVideoFilterSelected(VideoFilterPreset.ALL) }
                                            )
                                        }
                                    } else {
                                        items(uiState.videoSeries, key = { "series_${it.seriesKey}" }) { series ->
                                            SeriesGroupCard(
                                                series = series,
                                                thumbnailWidth = thumbWidth,
                                                badges = badges,
                                                onClick = { onSeriesClicked(series.seriesKey) }
                                            )
                                        }
                                    }
                                } else if (uiState.videos.isEmpty()) {
                                    item(key = "empty_filtered_videos") {
                                        EmptyLibraryView(
                                            icon = OvsIcons.videos(),
                                            title = when (uiState.videoFilter) {
                                                VideoFilterPreset.CONTINUE -> "No videos in progress"
                                                else -> "No ${uiState.videoFilter.label} videos"
                                            },
                                            subtitle = if (uiState.videoFilter == VideoFilterPreset.CONTINUE) {
                                                "Videos between 1% and 89% progress appear here."
                                            } else {
                                                "Try another filter chip or All videos."
                                            },
                                            actionLabel = "Show All",
                                            onAction = { onVideoFilterSelected(VideoFilterPreset.ALL) }
                                        )
                                    }
                                } else {
                                    if (videosLayout == LayoutPreset.DASHBOARD &&
                                        uiState.videoFilter == VideoFilterPreset.ALL &&
                                        uiState.showContinueWatching &&
                                        uiState.continueWatching.isNotEmpty()
                                    ) {
                                        item(key = "dashboard_continue_watching") {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(
                                                    text = "Continue Watching",
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                LazyRow(
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    items(uiState.continueWatching.take(10), key = { "cw_${it.video.id}" }) { cw ->
                                                        VideoDashboardCard(
                                                            video = cw.video,
                                                            progressFraction = cw.progressFraction,
                                                            remainingLabel = "${formatRemainingTime(cw.remainingMs)} left",
                                                            badges = badges,
                                                            onClick = {
                                                                PlaybackMedia.fromVideos(uiState.videos, cw.video.id)
                                                                    ?.let(onPlayMedia)
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (videosLayout == LayoutPreset.DASHBOARD && uiState.videoFilter == VideoFilterPreset.ALL) {
                                        val nowSec = System.currentTimeMillis() / 1000L
                                        val recentVideos = uiState.videos.filter {
                                            HomeViewModel.isVideoRecentWithin7Days(it.dateModifiedSec, nowSec)
                                        }.take(10)
                                        if (recentVideos.isNotEmpty()) {
                                            item(key = "dashboard_recent_videos") {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(
                                                        text = "Recently Added",
                                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    LazyRow(
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        items(recentVideos, key = { "rec_${it.id}" }) { video ->
                                                            VideoDashboardCard(
                                                                video = video,
                                                                progressFraction = 0f,
                                                                remainingLabel = null,
                                                                badges = badges,
                                                                onClick = {
                                                                    PlaybackMedia.fromVideos(uiState.videos, video.id)
                                                                        ?.let(onPlayMedia)
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        item(key = "dashboard_all_header") {
                                            Text(
                                                text = "All Videos",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    val renderAsGrid = videosLayout == LayoutPreset.GRID ||
                                        (videosLayout != LayoutPreset.LIST &&
                                            videosLayout != LayoutPreset.COMPACT_LIST &&
                                            videosLayout != LayoutPreset.LARGE_CARDS &&
                                            videosLayout != LayoutPreset.DASHBOARD &&
                                            uiState.viewMode == HomeViewMode.GRID)
                                    if (renderAsGrid) {
                                        val chunked = uiState.videos.chunked(gridColumns)
                                        items(chunked.size, key = { rowIdx -> "grid_${chunked[rowIdx].first().id}" }) { rowIdx ->
                                            val rowItems = chunked[rowIdx]
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(itemSpacing)
                                            ) {
                                                rowItems.forEach { video ->
                                                    val entry = MediaEntry.Video(video)
                                                    val itemSelected = entry.id in activeSelectedIds
                                                    val uri = video.contentUri.toString()
                                                    val isWatched = uri in uiState.watchedVideoUris
                                                    val resumeEntry = uiState.videoProgressByUri[uri]
                                                    val effectiveDur = video.durationMs.takeIf { it > 0L } ?: (resumeEntry?.durationMs ?: 0L)
                                                    val inProgress = !isWatched &&
                                                        resumeEntry != null &&
                                                        resumeEntry.positionMs > 0L &&
                                                        effectiveDur > 0L &&
                                                        !UserPreferencesRepository.isResumeFinished(resumeEntry.positionMs, effectiveDur)
                                                    val progressFraction = if (inProgress) {
                                                        (resumeEntry!!.positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)
                                                    } else 0f
                                                    val remainingLabel = if (inProgress) {
                                                        "${formatRemainingTime((effectiveDur - resumeEntry!!.positionMs).coerceAtLeast(0L))} left"
                                                    } else null
                                                    VideoGridItemCard(
                                                        video = video,
                                                        isWatched = isWatched,
                                                        progressFraction = progressFraction,
                                                        remainingLabel = remainingLabel,
                                                        badges = badges,
                                                        isSelectionMode = isSelectionMode,
                                                        isSelected = itemSelected,
                                                        onLongPress = { toggleSelection(entry.id) },
                                                        onClick = {
                                                            if (isSelectionMode) {
                                                                toggleSelection(entry.id)
                                                            } else {
                                                                PlaybackMedia.fromVideos(uiState.videos, video.id)
                                                                    ?.let(onPlayMedia)
                                                            }
                                                        },
                                                        onRename = { runOrPromptAllFilesAccess { renameTarget = entry } },
                                                        onDelete = {
                                                            runOrPromptAllFilesAccess {
                                                                if (MediaPermissionHelper.hasAllFilesAccess(context)) {
                                                                    pendingBatchDeleteEntries = listOf(entry)
                                                                    showBatchDeleteDialog = true
                                                                } else {
                                                                    handleDeleteTrigger(
                                                                        entry = entry,
                                                                        onRequireInAppConfirm = { deleteConfirmTarget = it },
                                                                        onDirectDelete = onDeleteConfirmed
                                                                    )
                                                                }
                                                            }
                                                        },
                                                        onHide = { onHideRequested(entry) },
                                                        onShowInfo = { infoTarget = entry },
                                                        onMoveToPrivate = { requestLockMedia(entry) },
                                                        onToggleWatched = { watched -> onToggleWatchedVideo(video, watched) },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                                repeat(gridColumns - rowItems.size) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    } else {
                                        items(uiState.videos, key = { it.id }) { video ->
                                            val entry = MediaEntry.Video(video)
                                            val itemSelected = entry.id in activeSelectedIds
                                            val uri = video.contentUri.toString()
                                            val isWatched = uri in uiState.watchedVideoUris
                                            val resumeEntry = uiState.videoProgressByUri[uri]
                                            val effectiveDur = video.durationMs.takeIf { it > 0L } ?: (resumeEntry?.durationMs ?: 0L)
                                            val inProgress = !isWatched &&
                                                resumeEntry != null &&
                                                resumeEntry.positionMs > 0L &&
                                                effectiveDur > 0L &&
                                                !UserPreferencesRepository.isResumeFinished(resumeEntry.positionMs, effectiveDur)
                                            val progressFraction = if (inProgress) {
                                                (resumeEntry!!.positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)
                                            } else 0f
                                            val remainingLabel = if (inProgress) {
                                                "${formatRemainingTime((effectiveDur - resumeEntry!!.positionMs).coerceAtLeast(0L))} left"
                                            } else null
                                            val onVideoClick: () -> Unit = {
                                                if (isSelectionMode) {
                                                    toggleSelection(entry.id)
                                                } else {
                                                    PlaybackMedia.fromVideos(uiState.videos, video.id)
                                                        ?.let(onPlayMedia)
                                                }
                                            }
                                            val onVideoDelete: () -> Unit = {
                                                runOrPromptAllFilesAccess {
                                                    if (MediaPermissionHelper.hasAllFilesAccess(context)) {
                                                        pendingBatchDeleteEntries = listOf(entry)
                                                        showBatchDeleteDialog = true
                                                    } else {
                                                        handleDeleteTrigger(
                                                            entry = entry,
                                                            onRequireInAppConfirm = { deleteConfirmTarget = it },
                                                            onDirectDelete = onDeleteConfirmed
                                                        )
                                                    }
                                                }
                                            }
                                            when (videosLayout) {
                                                LayoutPreset.LARGE_CARDS -> VideoLargeCard(
                                                    video = video,
                                                    isWatched = isWatched,
                                                    progressFraction = progressFraction,
                                                    remainingLabel = remainingLabel,
                                                    badges = badges,
                                                    isSelectionMode = isSelectionMode,
                                                    isSelected = itemSelected,
                                                    onLongPress = { toggleSelection(entry.id) },
                                                    onClick = onVideoClick,
                                                    onRename = { runOrPromptAllFilesAccess { renameTarget = entry } },
                                                    onDelete = onVideoDelete,
                                                    onHide = { onHideRequested(entry) },
                                                    onShowInfo = { infoTarget = entry },
                                                    onMoveToPrivate = { requestLockMedia(entry) },
                                                    onToggleWatched = { watched -> onToggleWatchedVideo(video, watched) }
                                                )
                                                LayoutPreset.COMPACT_LIST -> VideoItemCard(
                                                    video = video,
                                                    isWatched = isWatched,
                                                    progressFraction = progressFraction,
                                                    remainingLabel = remainingLabel,
                                                    thumbnailWidth = (thumbWidth * 0.72f).coerceAtLeast(76.dp),
                                                    isCompact = true,
                                                    badges = badges,
                                                    isSelectionMode = isSelectionMode,
                                                    isSelected = itemSelected,
                                                    onLongPress = { toggleSelection(entry.id) },
                                                    onClick = onVideoClick,
                                                    onRename = { runOrPromptAllFilesAccess { renameTarget = entry } },
                                                    onDelete = onVideoDelete,
                                                    onHide = { onHideRequested(entry) },
                                                    onShowInfo = { infoTarget = entry },
                                                    onMoveToPrivate = { requestLockMedia(entry) },
                                                    onToggleWatched = { watched -> onToggleWatchedVideo(video, watched) }
                                                )
                                                else -> VideoItemCard(
                                                    video = video,
                                                    isWatched = isWatched,
                                                    progressFraction = progressFraction,
                                                    remainingLabel = remainingLabel,
                                                    thumbnailWidth = thumbWidth,
                                                    badges = badges,
                                                    isSelectionMode = isSelectionMode,
                                                    isSelected = itemSelected,
                                                    onLongPress = { toggleSelection(entry.id) },
                                                    onClick = onVideoClick,
                                                    onRename = { runOrPromptAllFilesAccess { renameTarget = entry } },
                                                    onDelete = onVideoDelete,
                                                    onHide = { onHideRequested(entry) },
                                                    onShowInfo = { infoTarget = entry },
                                                    onMoveToPrivate = { requestLockMedia(entry) },
                                                    onToggleWatched = { watched -> onToggleWatchedVideo(video, watched) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    uiState.selectedTab == HomeTab.FOLDERS -> {
                        var folderMediaFilter by rememberSaveable { mutableStateOf(FolderMediaFilter.ALL) }
                        val filteredFolders = remember(uiState.folders, folderMediaFilter) {
                            filterFoldersByMediaType(uiState.folders, folderMediaFilter)
                        }
                        val disambiguatedPaths = remember(uiState.folders) {
                            disambiguateFolderSubtitles(uiState.folders)
                        }
                        val designStyle = LocalDesignStyle.current
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (uiState.folders.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = designStyle.screenPadding, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FolderMediaFilter.entries.forEach { filter ->
                                        FilterChip(
                                            selected = folderMediaFilter == filter,
                                            onClick = { folderMediaFilter = filter },
                                            label = { Text(filter.label) }
                                        )
                                    }
                                }
                            }
                            if (filteredFolders.isEmpty()) {
                                EmptyLibraryView(
                                    icon = OvsIcons.folders(),
                                    title = when {
                                        uiState.searchQuery.isNotBlank() -> "No matching folders"
                                        folderMediaFilter == FolderMediaFilter.VIDEOS -> "No video folders"
                                        folderMediaFilter == FolderMediaFilter.AUDIO -> "No audio folders"
                                        else -> "No media folders yet"
                                    },
                                    subtitle = if (uiState.folders.isEmpty()) {
                                        "Link any device or SD card folder with Storage Access Framework."
                                    } else {
                                        "Try switching the folder filter to All."
                                    },
                                    actionLabel = if (uiState.folders.isEmpty()) "Add SAF Folder" else null,
                                    onAction = onPickSafFolder
                                )
                            } else {
                                val foldersListState = rememberLazyListState()
                                val haptic = LocalHapticFeedback.current
                                val foldersLayout = uiState.userSettings.appearance.foldersLayout
                                val screenWidthDp = LocalConfiguration.current.screenWidthDp
                                val gridColumns = if (screenWidthDp >= 600) 3 else 2
                                val folderSpacing = if (foldersLayout == LayoutPreset.COMPACT_LIST) {
                                    (designStyle.itemSpacing * 0.5f).coerceAtLeast(4.dp)
                                } else {
                                    designStyle.itemSpacing
                                }
                                LazyColumn(
                                    state = foldersListState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .dragToSelectRows(
                                            listState = foldersListState,
                                            haptic = haptic,
                                            keyToSelectionId = { key -> (key as? String)?.let { "folder_$it" } },
                                            onEnsureSelected = ensureSelected
                                        ),
                                    contentPadding = PaddingValues(designStyle.screenPadding),
                                    verticalArrangement = Arrangement.spacedBy(folderSpacing)
                                ) {
                                    if (foldersLayout == LayoutPreset.GRID) {
                                        val chunked = filteredFolders.chunked(gridColumns)
                                        items(chunked.size, key = { rowIdx -> "fgrid_${chunked[rowIdx].first().folderKey}" }) { rowIdx ->
                                            val rowItems = chunked[rowIdx]
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(folderSpacing)
                                            ) {
                                                rowItems.forEach { folder ->
                                                    val selKey = "folder_${folder.folderKey}"
                                                    val itemSelected = selKey in activeSelectedIds
                                                    FolderGridCard(
                                                        folder = folder,
                                                        disambiguatedPath = disambiguatedPaths[folder.folderKey],
                                                        isSelectionMode = isSelectionMode,
                                                        isSelected = itemSelected,
                                                        onLongPress = { toggleSelection(selKey) },
                                                        onClick = {
                                                            if (isSelectionMode) {
                                                                toggleSelection(selKey)
                                                            } else if (!folder.isSafUnavailable) {
                                                                onFolderClicked(folder.folderKey)
                                                            }
                                                        },
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                                repeat(gridColumns - rowItems.size) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    } else {
                                        items(filteredFolders, key = { it.folderKey }) { folder ->
                                            val selKey = "folder_${folder.folderKey}"
                                            val itemSelected = selKey in activeSelectedIds
                                            FolderGroupCard(
                                                folder = folder,
                                                disambiguatedPath = disambiguatedPaths[folder.folderKey],
                                                isLocked = false,
                                                isCompact = foldersLayout == LayoutPreset.COMPACT_LIST,
                                                isLargeCard = foldersLayout == LayoutPreset.LARGE_CARDS,
                                                isSelectionMode = isSelectionMode,
                                                isSelected = itemSelected,
                                                onLongPress = { toggleSelection(selKey) },
                                                onClick = {
                                                    if (isSelectionMode) {
                                                        toggleSelection(selKey)
                                                    } else if (!folder.isSafUnavailable) {
                                                        onFolderClicked(folder.folderKey)
                                                    }
                                                },
                                                onRemoveSaf = folder.safTreeUri?.let { uri ->
                                                    { onRemoveSafFolder(uri) }
                                                },
                                                onLockToPrivate = {
                                                    requestLockFolder(folder.folderKey, folder.name)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    uiState.selectedTab == HomeTab.MORE -> {
                        HomeMoreTabContent(
                            uiState = uiState,
                            onOpenAppearance = onOpenAppearance,
                            onOpenPrivateVault = openPrivateFolderGate,
                            onOpenAppSettings = { showAppSettingsSheet = true },
                            onOpenHiddenMedia = { showHiddenSheet = true },
                            onOpenAbout = onOpenAbout,
                            onPickSafFolder = onPickSafFolder,
                            onRefreshLibrary = onRefreshRequested
                        )
                    }

                    uiState.selectedTab == HomeTab.AUDIO -> {
                        AudioLibraryTabContent(
                            uiState = uiState,
                            isSelectionMode = isSelectionMode,
                            selectedIds = activeSelectedIds,
                            onToggleSelection = toggleSelection,
                            onEnsureSelected = ensureSelected,
                            onAudioSubTabSelected = onAudioSubTabSelected,
                            onAudioFolderClicked = onAudioFolderClicked,
                            onBackFromAudioFolder = onBackFromAudioFolder,
                            onAudioAlbumClicked = onAudioAlbumClicked,
                            onBackFromAudioAlbum = onBackFromAudioAlbum,
                            onAudioArtistClicked = onAudioArtistClicked,
                            onBackFromAudioArtist = onBackFromAudioArtist,
                            onPlaylistClicked = onPlaylistClicked,
                            onBackFromPlaylist = onBackFromPlaylist,
                            onPlayMedia = onPlayMedia,
                            onPlayNext = onPlayAudioNext,
                            onAddToQueue = onAddAudioToQueue,
                            onAddToPlaylist = { entry ->
                                pendingPlaylistEntries = listOf(entry)
                                showAddToPlaylistSheet = true
                            },
                            onToggleFavorite = onToggleFavoriteAudio,
                            onRename = { entry -> runOrPromptAllFilesAccess { renameTarget = entry } },
                            onDelete = { entry ->
                                runOrPromptAllFilesAccess {
                                    if (MediaPermissionHelper.hasAllFilesAccess(context)) {
                                        pendingBatchDeleteEntries = listOf(entry)
                                        showBatchDeleteDialog = true
                                    } else {
                                        handleDeleteTrigger(
                                            entry = entry,
                                            onRequireInAppConfirm = { deleteConfirmTarget = it },
                                            onDirectDelete = onDeleteConfirmed
                                        )
                                    }
                                }
                            },
                            onHide = onHideRequested,
                            onShowInfo = { infoTarget = it },
                            onLockToPrivate = { entry -> requestLockMedia(entry) },
                            onCreatePlaylist = onCreateEmptyPlaylist,
                            onRenamePlaylist = onRenamePlaylist,
                            onDeletePlaylist = onDeletePlaylist,
                            onRemoveFromPlaylist = onRemoveTrackFromPlaylist,
                            onMovePlaylistTrack = onMovePlaylistTrack,
                            onRequestMediaPermissions = onRequestMediaPermissions,
                            onPickSafFolder = onPickSafFolder,
                            onToggleHideShortAudioClips = onToggleHideShortAudioClips,
                            onToggleExcludedAudioFolder = onToggleExcludedAudioFolder,
                            onExportPlaylists = onExportPlaylists,
                            onImportPlaylists = onImportPlaylists
                        )
                    }
                }
            }
            }
        }
    }

    renameTarget?.let { target ->
        RenameMediaDialog(
            entry = target,
            buildRenamedPreview = buildRenamedPreview,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                onRenameConfirmed(target, newName)
            }
        )
    }

    deleteConfirmTarget?.let { target ->
        val sizeText = Formatter.formatFileSize(context, target.sizeBytes.coerceAtLeast(0L))
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Delete File Permanently?") },
            text = {
                Text(
                    "\"${target.displayName}\" ($sizeText) will be permanently deleted from storage and cannot be undone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteConfirmTarget = null
                        onDeleteConfirmed(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete ($sizeText)")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    infoTarget?.let { target ->
        FileInfoBottomSheet(
            entry = target,
            onDismiss = { infoTarget = null }
        )
    }

    if (showHiddenSheet) {
        HiddenMediaBottomSheet(
            hiddenEntries = uiState.hiddenEntries,
            onDismiss = { showHiddenSheet = false },
            onUnhideSelected = { selectedUris ->
                onUnhideSelected(selectedUris)
                if (selectedUris.size >= uiState.hiddenEntries.size) {
                    showHiddenSheet = false
                }
            },
            onUnhideAll = {
                showHiddenSheet = false
                onUnhideAll()
            }
        )
    }

    if (showAllFilesPromptDialog) {
        AllFilesAccessPromptDialog(
            onGrantAllFilesAccess = {
                onMarkAllFilesPromptShown()
                showAllFilesPromptDialog = false
                pendingAllFilesDeferredAction = null
                runCatching {
                    context.startActivity(MediaPermissionHelper.createAllFilesAccessIntent(context))
                }
            },
            onContinueWithout = {
                onMarkAllFilesPromptShown()
                val deferred = pendingAllFilesDeferredAction
                showAllFilesPromptDialog = false
                pendingAllFilesDeferredAction = null
                deferred?.invoke()
            },
            onDismiss = {
                showAllFilesPromptDialog = false
                pendingAllFilesDeferredAction = null
            }
        )
    }

    pendingFolderPickerMode?.let { mode ->
        val isCopy = mode == "COPY"
        FolderPickerBottomSheet(
            title = if (isCopy) "Copy ${pendingFileOpEntries.size} Item(s) To..." else "Move ${pendingFileOpEntries.size} Item(s) To...",
            deviceFolders = uiState.folders,
            onDismiss = {
                pendingFolderPickerMode = null
                pendingFileOpEntries = emptyList()
            },
            onFolderChosen = { destDir ->
                val targets = pendingFileOpEntries
                pendingFolderPickerMode = null
                pendingFileOpEntries = emptyList()
                selectedIds = emptySet()
                if (isCopy) {
                    onBatchCopyEntries(targets, destDir)
                } else {
                    onBatchMoveEntries(targets, destDir)
                }
            }
        )
    }

    if (showAddToPlaylistSheet) {
        AddToPlaylistBottomSheet(
            playlists = uiState.userSettings.playlists,
            selectedCount = pendingPlaylistEntries.size,
            onDismiss = {
                showAddToPlaylistSheet = false
                pendingPlaylistEntries = emptyList()
            },
            onCreatePlaylist = { name ->
                val targets = pendingPlaylistEntries
                showAddToPlaylistSheet = false
                pendingPlaylistEntries = emptyList()
                selectedIds = emptySet()
                onCreatePlaylistAndAdd(name, targets)
            },
            onPickPlaylist = { playlist ->
                val targets = pendingPlaylistEntries
                showAddToPlaylistSheet = false
                pendingPlaylistEntries = emptyList()
                selectedIds = emptySet()
                onAddToPlaylist(playlist.id, targets)
            }
        )
    }

    if (showBatchDeleteDialog) {
        val totalSize = pendingBatchDeleteEntries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        BatchDeleteConfirmDialog(
            itemCount = pendingBatchDeleteEntries.size,
            totalSizeBytes = totalSize,
            onDismiss = {
                showBatchDeleteDialog = false
                pendingBatchDeleteEntries = emptyList()
            },
            onDeletePermanently = {
                val targets = pendingBatchDeleteEntries
                showBatchDeleteDialog = false
                pendingBatchDeleteEntries = emptyList()
                selectedIds = emptySet()
                onDeleteEntriesPermanently(targets)
            }
        )
    }

    batchPropertiesEntries?.let { entries ->
        BatchPropertiesBottomSheet(
            entries = entries,
            onDismiss = { batchPropertiesEntries = null }
        )
    }

    if (showAppSettingsSheet) {
        AppSettingsBottomSheet(
            uiState = uiState,
            onDismiss = { showAppSettingsSheet = false },
            onAutoPipOnExitToggled = onAutoPipOnExitToggled,
            onAutoResumeToggled = onAutoResumeToggled,
            onVideosLayoutSelected = onVideosLayoutSelected,
            onFoldersLayoutSelected = onFoldersLayoutSelected,
            onAudioLayoutSelected = onAudioLayoutSelected,
            onThumbnailSizeSelected = onThumbnailSizeSelected,
            onBadgePreferencesChanged = onBadgePreferencesChanged,
            onShowTopBarLogoChanged = onShowTopBarLogoChanged,
            onShowTopBarBrandNameChanged = onShowTopBarBrandNameChanged,
            onShowContinueWatchingToggled = onShowContinueWatchingToggled,
            onShowVaultInBottomBarToggled = onShowVaultInBottomBarToggled,
            onWhereAreVaultFiles = {
                onLoadVaultStorageSummary()
                showAppSettingsSheet = false
                showVaultLocationDialog = true
            },
            onRebuildVaultIndex = {
                onRebuildVaultIndex()
            },
            onOpenAbout = {
                showAppSettingsSheet = false
                onOpenAbout()
            },
            onManagePermissions = onRequestMediaPermissions,
            onOpenSystemSettings = onOpenAppSettings
        )
    }

    if (showVaultLocationDialog) {
        val summary = uiState.vaultStorageSummary
        val fileCount = summary?.fileCount
            ?: (uiState.lockedVideosInVault.size + uiState.lockedFoldersInVault.sumOf { it.videos.size })
        val totalSizeText = Formatter.formatFileSize(context, summary?.totalBytes ?: 0L)
        AlertDialog(
            onDismissRequest = { showVaultLocationDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Where Are My Vault Files?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = summary?.vaultPath ?: "/storage/emulated/0/.OVSPlayVault",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Files indexed: $fileCount • Total size: $totalSizeText",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (summary?.isSharedRootVault == true) {
                            "Shared-root persistent vault (All Files Access ON): files use random UUID names and .nomedia and survive even a full uninstall."
                        } else {
                            "Fallback persistent vault: files use random UUID names and .nomedia. Grant All Files Access to relocate them to /storage/emulated/0/.OVSPlayVault/ for zero-wipe full uninstall survival."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showVaultLocationDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showRecoverOrphanedVaultDialog) {
        val activity = context as? FragmentActivity
        val recoveredCount = uiState.lockedVideosInVault.size + uiState.lockedFoldersInVault.sumOf { it.videos.size }
        AlertDialog(
            onDismissRequest = {
                showRecoverOrphanedVaultDialog = false
                pendingRecoveryAction = null
                recoveryAuthError = null
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Recover Private Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Found $recoveredCount existing file(s) in OVSPlay's .vault folder from a previous installation or cleared data.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Verify your device lock screen (fingerprint, PIN, or pattern) before setting a new Vault PIN.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!recoveryAuthError.isNullOrBlank()) {
                        Text(
                            text = recoveryAuthError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (activity == null) {
                            recoveryAuthError = "Device authentication is unavailable."
                            return@TextButton
                        }
                        recoveryAuthError = null
                        AppLockManager.showDeviceCredentialPrompt(
                            activity = activity,
                            title = "Recover Private Vault",
                            subtitle = "Confirm your device screen lock to set a new Vault PIN",
                            onSuccess = {
                                val nextAction = pendingRecoveryAction ?: PendingPinSetupAction.EnterPrivateVault
                                showRecoverOrphanedVaultDialog = false
                                pendingRecoveryAction = null
                                recoveryAuthError = null
                                pendingPinSetupAction = nextAction
                            },
                            onFailureOrUnavailable = { err ->
                                recoveryAuthError = err ?: "Device verification cancelled."
                            }
                        )
                    }
                ) {
                    Text("Verify Device Lock")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRecoverOrphanedVaultDialog = false
                        pendingRecoveryAction = null
                        recoveryAuthError = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingVaultWarningAction?.let { moveAction ->
        AlertDialog(
            onDismissRequest = { pendingVaultWarningAction = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Move to Private Vault?") },
            text = {
                Text(
                    "Files in Private Vault are stored in /storage/emulated/0/.OVSPlayVault/ (or Android/media/com.ovsplay.app/.vault/) with random UUID names and .nomedia so Gallery and other apps cannot see them.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAcknowledgeVaultWarning()
                        pendingVaultWarningAction = null
                        when (moveAction) {
                            is PendingVaultMoveAction.LockFolder -> onLockFolderToPrivate(
                                moveAction.folderKey,
                                moveAction.folderName
                            )
                            is PendingVaultMoveAction.LockMedia -> onLockMediaToPrivate(moveAction.entry)
                        }
                    }
                ) {
                    Text("Move to Vault")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingVaultWarningAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    uiState.vaultTransferProgress?.let { transfer ->
        VaultTransferProgressDialog(progress = transfer)
    }

    val activeAccent = uiState.userSettings.appearance.accentOption
    val activeAccentHex = uiState.userSettings.appearance.accentHex
    val activeDynamic = uiState.userSettings.appearance.useDynamicColor
    if (showPrivateVaultAuthGate) {
        OVSPlayForcedDarkTheme(accentOption = activeAccent, accentHex = activeAccentHex, useDynamicColor = activeDynamic, updateSystemBars = true) {
            PrivateFolderPinScreen(
                title = "Private Folder",
                biometricEnabled = uiState.userSettings.appLockBiometricEnabled,
                lockoutUntilEpochMs = uiState.userSettings.vaultLockoutUntilEpochMs,
                onVerifyPin = { pin ->
                    if (onVerifyPin(pin)) {
                        showPrivateVaultAuthGate = false
                        onEnterPrivateVault()
                        true
                    } else {
                        false
                    }
                },
                onBiometricSuccess = {
                    showPrivateVaultAuthGate = false
                    onEnterPrivateVault()
                },
                onForgotPinAuthenticated = {
                    showPrivateVaultAuthGate = false
                    showForgotPinResetScreen = true
                },
                onDismiss = { showPrivateVaultAuthGate = false }
            )
        }
    }

    if (showForgotPinResetScreen) {
        OVSPlayForcedDarkTheme(accentOption = activeAccent, accentHex = activeAccentHex, useDynamicColor = activeDynamic, updateSystemBars = true) {
            PrivatePinSetupScreen(
                isChangePin = true,
                initialBiometricEnabled = uiState.userSettings.appLockBiometricEnabled,
                showBiometricToggle = true,
                titleOverride = "Set New Vault PIN",
                onDismiss = {
                    showForgotPinResetScreen = false
                    onExitPrivateVault()
                },
                onPinConfirmed = { newPin, enableBio ->
                    onResetPinAfterDeviceAuth(newPin, enableBio)
                    showForgotPinResetScreen = false
                    onEnterPrivateVault()
                }
            )
        }
    }

    if (showVaultChangePin) {
        OVSPlayForcedDarkTheme(accentOption = activeAccent, accentHex = activeAccentHex, useDynamicColor = activeDynamic, updateSystemBars = true) {
            PrivatePinSetupScreen(
                isChangePin = true,
                showBiometricToggle = false,
                onDismiss = { showVaultChangePin = false },
                onPinConfirmed = { newPin, _ ->
                    onSavePrivatePin(newPin, "Private Folder PIN updated.")
                    showVaultChangePin = false
                }
            )
        }
    }

    if (showVaultAutoLockDialog) {
        val currentDelay = com.ovsplay.app.core.preferences.VaultAutoLockDelay
            .fromDelayMs(uiState.userSettings.vaultAutoLockDelayMs)
        AlertDialog(
            onDismissRequest = { showVaultAutoLockDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Vault Auto-Lock Delay", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Choose how long Private Vault stays unlocked when leaving OVSPlay.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    com.ovsplay.app.core.preferences.VaultAutoLockDelay.entries.forEach { option ->
                        val selected = option == currentDelay
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    onVaultAutoLockDelayChanged(option.delayMs)
                                    showVaultAutoLockDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = option.label,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVaultAutoLockDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    pendingPinSetupAction?.let { action ->
        OVSPlayForcedDarkTheme(accentOption = activeAccent, accentHex = activeAccentHex, useDynamicColor = activeDynamic, updateSystemBars = true) {
            PrivatePinSetupScreen(
                isChangePin = false,
                initialBiometricEnabled = true,
                showBiometricToggle = true,
                onDismiss = { pendingPinSetupAction = null },
                onPinConfirmed = { pin, enableBiometric ->
                    onSavePrivatePin(pin, "Private Folder PIN saved.")
                    if (enableBiometric != null) {
                        onBiometricLockToggled(enableBiometric)
                    }
                    pendingPinSetupAction = null
                    when (action) {
                        PendingPinSetupAction.EnterPrivateVault -> onEnterPrivateVault()
                        is PendingPinSetupAction.LockFolder -> {
                            if (!uiState.userSettings.hasAcknowledgedVaultWarning) {
                                pendingVaultWarningAction = PendingVaultMoveAction.LockFolder(
                                    action.folderKey,
                                    action.folderName
                                )
                            } else {
                                onLockFolderToPrivate(action.folderKey, action.folderName)
                            }
                        }
                        is PendingPinSetupAction.LockMedia -> {
                            if (!uiState.userSettings.hasAcknowledgedVaultWarning) {
                                pendingVaultWarningAction = PendingVaultMoveAction.LockMedia(action.entry)
                            } else {
                                onLockMediaToPrivate(action.entry)
                            }
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun VaultTransferProgressDialog(progress: VaultTransferProgress) {
    val context = LocalContext.current
    val pct = (progress.progressFraction * 100f).roundToInt().coerceIn(0, 100)
    val processedText = Formatter.formatFileSize(context, progress.bytesProcessed)
    val totalText = Formatter.formatFileSize(context, progress.totalBytes)

    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = progress.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (progress.totalCount > 1) {
                    Text(
                        text = "File ${progress.currentIndex} of ${progress.totalCount}: ${progress.fileName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = progress.fileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LinearProgressIndicator(
                    progress = { progress.progressFraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$processedText / $totalText",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
private fun HomeOverflowMenus(
    showOverflowMenu: Boolean,
    showSortMenu: Boolean,
    uiState: HomeUiState,
    onDismissOverflow: () -> Unit,
    onDismissSort: () -> Unit,
    onOpenSort: () -> Unit,
    onSortFieldSelected: (SortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onAddFolder: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onOpenHiddenMedia: () -> Unit,
    onOpenPrivateFolder: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenUpdateRelease: () -> Unit
) {
    val latestRelease = uiState.updateState.latestRelease
    DropdownMenu(
        expanded = showOverflowMenu,
        onDismissRequest = onDismissOverflow,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        if (uiState.isUpdateAvailable && latestRelease != null) {
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Update Available (v${latestRelease.versionName})",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = "NEW",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = onOpenUpdateRelease
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        DropdownMenuItem(
            text = { Text("Add Folder") },
            leadingIcon = {
                Icon(OvsIcons.add(), contentDescription = null)
            },
            onClick = onAddFolder
        )
        DropdownMenuItem(
            text = { Text("Sort (${uiState.sortConfig.field.label})") },
            leadingIcon = {
                Icon(OvsIcons.sort(), contentDescription = null)
            },
            onClick = onOpenSort
        )
        DropdownMenuItem(
            text = { Text("Refresh Library") },
            leadingIcon = {
                Icon(OvsIcons.refresh(), contentDescription = null)
            },
            onClick = onRefreshLibrary
        )
        DropdownMenuItem(
            text = { Text("Hidden Media (${uiState.hiddenCount})") },
            leadingIcon = {
                Icon(OvsIcons.visibility(), contentDescription = null)
            },
            onClick = onOpenHiddenMedia
        )
        DropdownMenuItem(
            text = { Text("Private Folder") },
            leadingIcon = {
                Icon(
                    imageVector = OvsIcons.vault(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            onClick = onOpenPrivateFolder
        )
        DropdownMenuItem(
            text = { Text("App Settings") },
            leadingIcon = {
                Icon(OvsIcons.settings(), contentDescription = null)
            },
            onClick = onOpenAppSettings
        )
        DropdownMenuItem(
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("About OVSPlay")
                    if (uiState.isUpdateAvailable) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = "Update",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            },
            leadingIcon = {
                BrandLogo(
                    size = 22.dp,
                    cornerRadius = 6.dp
                )
            },
            onClick = onOpenAbout
        )
    }

    SortDropdownMenu(
        expanded = showSortMenu,
        sortConfig = uiState.sortConfig,
        onDismiss = onDismissSort,
        onFieldSelected = onSortFieldSelected,
        onToggleDirection = onToggleSortDirection
    )
}

private fun handleDeleteTrigger(
    entry: MediaEntry,
    onRequireInAppConfirm: (MediaEntry) -> Unit,
    onDirectDelete: (MediaEntry) -> Unit
) {
    // On Android 11+ MediaStore, MediaStore.createDeleteRequest shows the official OS confirmation.
    // For SAF documents or Android <11, show an in-app confirmation dialog first.
    if (entry.sourceInfo.origin == MediaOrigin.MEDIA_STORE &&
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
    ) {
        onDirectDelete(entry)
    } else {
        onRequireInAppConfirm(entry)
    }
}

@Composable
private fun PartialAccessPill(
    onManageSelectedClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Showing selected media only",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                modifier = Modifier.clickable(onClick = onManageSelectedClick)
            ) {
                Text(
                    text = "Manage Selected Media",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeBottomNavigationBar(
    selectedTab: HomeTab,
    isVaultUnlocked: Boolean,
    showVaultTab: Boolean,
    onSelectTab: (HomeTab) -> Unit
) {
    val visibleTabs = remember(showVaultTab) {
        if (showVaultTab) {
            listOf(HomeTab.VIDEOS, HomeTab.FOLDERS, HomeTab.AUDIO, HomeTab.VAULT, HomeTab.MORE)
        } else {
            listOf(HomeTab.VIDEOS, HomeTab.FOLDERS, HomeTab.AUDIO, HomeTab.MORE)
        }
    }
    val designStyle = LocalDesignStyle.current
    val isFloatingPill = designStyle.navStyle == NavVisualStyle.BOTTOM_PILL

    @Composable
    fun NavItemsRow(modifier: Modifier = Modifier) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = if (isFloatingPill) 6.dp else 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            visibleTabs.forEach { tab ->
                val selected = selectedTab == tab || (tab == HomeTab.VAULT && isVaultUnlocked)
                val icon = when (tab) {
                    HomeTab.VIDEOS -> OvsIcons.videos()
                    HomeTab.FOLDERS -> OvsIcons.folders()
                    HomeTab.AUDIO -> OvsIcons.audio()
                    HomeTab.MORE -> OvsIcons.more()
                    HomeTab.VAULT -> OvsIcons.vault()
                }
                val label = when (tab) {
                    HomeTab.VIDEOS -> stringResource(R.string.nav_videos)
                    HomeTab.FOLDERS -> stringResource(R.string.nav_folders)
                    HomeTab.AUDIO -> stringResource(R.string.nav_audio)
                    HomeTab.MORE -> stringResource(R.string.nav_more)
                    HomeTab.VAULT -> stringResource(R.string.nav_vault)
                }
                val itemRadius = if (isFloatingPill) 999.dp else 12.dp
                Surface(
                    shape = RoundedCornerShape(itemRadius),
                    color = if (selected && isFloatingPill) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    } else {
                        Color.Transparent
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 3.dp)
                        .clip(RoundedCornerShape(itemRadius))
                        .clickable { onSelectTab(tab) }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }

    if (isFloatingPill) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (designStyle.cardStyle == CardVisualStyle.NEON) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                NavItemsRow()
            }
        }
    } else {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.navigationBarsPadding()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavItemsRow()
            }
        }
    }
}

@Composable
private fun HomeTopTabBar(
    selectedTab: HomeTab,
    isVaultUnlocked: Boolean,
    showVaultTab: Boolean,
    isFilledPill: Boolean = false,
    onSelectTab: (HomeTab) -> Unit
) {
    val visibleTabs = remember(showVaultTab) {
        if (showVaultTab) {
            listOf(HomeTab.VIDEOS, HomeTab.FOLDERS, HomeTab.AUDIO, HomeTab.VAULT, HomeTab.MORE)
        } else {
            listOf(HomeTab.VIDEOS, HomeTab.FOLDERS, HomeTab.AUDIO, HomeTab.MORE)
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isFilledPill) 10.dp else 8.dp,
                        vertical = if (isFilledPill) 6.dp else 0.dp
                    ),
                horizontalArrangement = if (isFilledPill) Arrangement.spacedBy(6.dp) else Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                visibleTabs.forEach { tab ->
                    val selected = selectedTab == tab || (tab == HomeTab.VAULT && isVaultUnlocked)
                    val icon = when (tab) {
                        HomeTab.VIDEOS -> OvsIcons.videos()
                        HomeTab.FOLDERS -> OvsIcons.folders()
                        HomeTab.AUDIO -> OvsIcons.audio()
                        HomeTab.MORE -> OvsIcons.more()
                        HomeTab.VAULT -> OvsIcons.vault()
                    }
                    val label = when (tab) {
                        HomeTab.VIDEOS -> stringResource(R.string.nav_videos)
                        HomeTab.FOLDERS -> stringResource(R.string.nav_folders)
                        HomeTab.AUDIO -> stringResource(R.string.nav_audio)
                        HomeTab.MORE -> stringResource(R.string.nav_more)
                        HomeTab.VAULT -> stringResource(R.string.nav_vault)
                    }
                    if (isFilledPill) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
                            },
                            border = if (selected) {
                                null
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onSelectTab(tab) }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSelectTab(tab) }
                                .padding(top = 6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height(2.5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun HomeMoreTabContent(
    uiState: HomeUiState,
    onOpenAppearance: () -> Unit,
    onOpenPrivateVault: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenHiddenMedia: () -> Unit,
    onOpenAbout: () -> Unit,
    onPickSafFolder: () -> Unit,
    onRefreshLibrary: () -> Unit
) {
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    val cardColor = cardSurfaceColorFor(designStyle)
    val cardBorder = cardBorderFor(designStyle)

    val itemsList = listOf(
        Triple(
            OvsIcons.palette(),
            stringResource(R.string.appearance_entry_title),
            stringResource(R.string.appearance_entry_subtitle)
        ) to onOpenAppearance,
        Triple(
            OvsIcons.vault(),
            "Private Vault",
            if (uiState.userSettings.encryptedPinPayload.isNullOrBlank()) {
                "Set up a PIN to hide private videos & folders"
            } else {
                "PIN-protected media vault"
            }
        ) to onOpenPrivateVault,
        Triple(
            OvsIcons.settings(),
            stringResource(R.string.settings_title),
            "Playback, PiP, resume, permissions & vault options"
        ) to onOpenAppSettings,
        Triple(
            OvsIcons.visibilityOff(),
            "Hidden Media (${uiState.hiddenCount})",
            "Manage files hidden from the library"
        ) to onOpenHiddenMedia,
        Triple(
            OvsIcons.addFolder(),
            "Add SAF Folder",
            "Link an external SD card or custom folder"
        ) to onPickSafFolder,
        Triple(
            OvsIcons.refresh(),
            "Refresh Library",
            "Rescan device media and SAF folders"
        ) to onRefreshLibrary,
        Triple(
            OvsIcons.info(),
            stringResource(R.string.about_title),
            if (uiState.isUpdateAvailable) "Update available • Tap for details" else "Version, privacy & updates"
        ) to onOpenAbout
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(designStyle.screenPadding),
        verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
    ) {
        item(key = "more_header") {
            Text(
                text = stringResource(R.string.nav_more),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        items(itemsList.size, key = { "more_row_$it" }) { idx ->
            val (meta, action) = itemsList[idx]
            val (icon, title, subtitle) = meta
            Column {
                Surface(
                    shape = cardShape,
                    color = cardColor,
                    border = cardBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable(onClick = action)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = (designStyle.cardPadding * 1.15f).coerceAtLeast(10.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = OvsIcons.chevronRight(),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (designStyle.cardStyle == CardVisualStyle.FLAT) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreSettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SearchBarField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val designStyle = LocalDesignStyle.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(designStyle.cardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(designStyle.cardCornerRadius),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
            ),
            placeholder = {
                Text(
                    text = "Search library...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = OvsIcons.search(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = OvsIcons.close(),
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun SortDropdownMenu(
    expanded: Boolean,
    sortConfig: SortConfig,
    onDismiss: () -> Unit,
    onFieldSelected: (SortField) -> Unit,
    onToggleDirection: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        SortField.entries.forEach { field ->
            val isSelected = sortConfig.field == field
            DropdownMenuItem(
                text = {
                    Text(
                        text = field.label,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                },
                trailingIcon = {
                    if (isSelected) {
                        Icon(
                            imageVector = if (sortConfig.direction == SortDirection.DESCENDING) {
                                Icons.Rounded.ArrowDownward
                            } else {
                                Icons.Rounded.ArrowUpward
                            },
                            contentDescription = sortConfig.direction.label,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                },
                onClick = { onFieldSelected(field) }
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        DropdownMenuItem(
            text = {
                Text("Order: ${sortConfig.direction.label}")
            },
            onClick = onToggleDirection
        )
    }
}

private fun formatRemainingTime(remainingMs: Long): String {
    val totalMin = (remainingMs / 60_000L).coerceAtLeast(1L)
    val hours = totalMin / 60L
    val mins = totalMin % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

@Composable
private fun FloatingMiniPlayerDock(
    media: PlaybackMedia,
    engineState: PlaybackEngineState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val designStyle = LocalDesignStyle.current
    val totalDuration = engineState.durationMs.takeIf { it > 0L } ?: media.durationMs
    val progress = if (totalDuration > 0L) {
        (engineState.positionMs.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val isPlaying = engineState.status == PlaybackStatus.PLAYING

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                .clickable(onClick = onExpand),
            shape = RoundedCornerShape(designStyle.cardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (media.isAudioOnly) {
                            AudioArtworkBox(
                                uri = media.uri,
                                directFilePath = media.directFilePath,
                                contentDescription = media.title,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = designStyle.thumbnailCornerRadius,
                                fallbackIconSize = 24.dp
                            )
                        } else {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(media.uri)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = media.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = media.title,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val artistPrefix = media.artist?.takeIf { it.isNotBlank() }?.let { "$it • " } ?: ""
                        Text(
                            text = "$artistPrefix${formatDuration(engineState.positionMs)} / ${formatDuration(totalDuration)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) OvsIcons.pause() else OvsIcons.play(),
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (media.queueList.size > 1) {
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = OvsIcons.skipNext(),
                                contentDescription = "Next track",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = OvsIcons.close(),
                            contentDescription = "Close mini-player",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }
    }
}

@Composable
private fun PrivateVaultContent(
    uiState: HomeUiState,
    isSelectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    onToggleSelection: (String) -> Unit = {},
    onEnsureSelected: (String) -> Unit = {},
    onPrivateFolderClicked: (String) -> Unit,
    onUnlockFolderFromPrivate: (String, String) -> Unit,
    onUnlockVideoFromPrivate: (VideoItem) -> Unit,
    onUnlockAudioFromPrivate: (AudioItem) -> Unit = {},
    onPlayMedia: (PlaybackMedia) -> Unit,
    onRename: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit,
    onHide: (MediaEntry) -> Unit,
    onShowInfo: (MediaEntry) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val designStyle = LocalDesignStyle.current
    val vaultAppearance = uiState.userSettings.appearance
    val vaultThumbWidth = vaultAppearance.thumbnailSize.listWidthDp.dp
    val vaultBadges = vaultAppearance.badges
    val activeVaultFolder = uiState.privateVaultFolder
    if (activeVaultFolder != null) {
        if (activeVaultFolder.videos.isEmpty() && activeVaultFolder.audios.isEmpty()) {
            EmptyLibraryView(
                icon = OvsIcons.folders(),
                title = "Folder is empty",
                subtitle = "No private media files in ${activeVaultFolder.name}.",
                actionLabel = "Unlock",
                onAction = {
                    onUnlockFolderFromPrivate(activeVaultFolder.folderKey, activeVaultFolder.name)
                }
            )
            return
        }
        val listState = rememberLazyListState()
        val validIds = remember(activeVaultFolder) {
            (activeVaultFolder.videos.map { it.id } + activeVaultFolder.audios.map { it.id }).toSet()
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .dragToSelectRows(
                    listState = listState,
                    haptic = haptic,
                    keyToSelectionId = { key -> (key as? String)?.takeIf { it in validIds } },
                    onEnsureSelected = onEnsureSelected
                ),
            contentPadding = PaddingValues(designStyle.screenPadding),
            verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
        ) {
            items(activeVaultFolder.videos, key = { it.id }) { video ->
                val entry = MediaEntry.Video(video)
                VideoItemCard(
                    video = video,
                    thumbnailWidth = vaultThumbWidth,
                    badges = vaultBadges,
                    isSelectionMode = isSelectionMode,
                    isSelected = entry.id in selectedIds,
                    onLongPress = { onToggleSelection(entry.id) },
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelection(entry.id)
                        } else {
                            PlaybackMedia.fromFolder(activeVaultFolder, entry.id, isPrivate = true)
                                ?.let(onPlayMedia)
                        }
                    },
                    onRename = { onRename(entry) },
                    onDelete = { onDelete(entry) },
                    onHide = { onHide(entry) },
                    onShowInfo = { onShowInfo(entry) },
                    onUnlockFromPrivate = { onUnlockVideoFromPrivate(video) }
                )
            }
            items(activeVaultFolder.audios, key = { it.id }) { audio ->
                val entry = MediaEntry.Audio(audio)
                AudioItemCard(
                    audio = audio,
                    thumbnailSize = vaultAppearance.thumbnailSize,
                    badges = vaultBadges,
                    isSelectionMode = isSelectionMode,
                    isSelected = entry.id in selectedIds,
                    onLongPress = { onToggleSelection(entry.id) },
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelection(entry.id)
                        } else {
                            PlaybackMedia.fromFolder(activeVaultFolder, entry.id, isPrivate = true)
                                ?.let(onPlayMedia)
                        }
                    },
                    onRename = { onRename(entry) },
                    onDelete = { onDelete(entry) },
                    onHide = { onHide(entry) },
                    onShowInfo = { onShowInfo(entry) }
                )
            }
        }
        return
    }

    if (uiState.lockedFoldersInVault.isEmpty() &&
        uiState.lockedVideosInVault.isEmpty() &&
        uiState.lockedAudiosInVault.isEmpty()
    ) {
        EmptyLibraryView(
            icon = OvsIcons.vault(),
            title = "Private Folder is empty",
            subtitle = "Use \"Move to Private\" on any folder or media file to hide it here.",
            actionLabel = null,
            onAction = {}
        )
        return
    }

    val rootListState = rememberLazyListState()
    LazyColumn(
        state = rootListState,
        modifier = Modifier
            .fillMaxSize()
            .dragToSelectRows(
                listState = rootListState,
                haptic = haptic,
                keyToSelectionId = { key ->
                    val k = key as? String ?: return@dragToSelectRows null
                    when {
                        k.startsWith("vault_folder_") -> "folder_${k.removePrefix("vault_folder_")}"
                        k.startsWith("vault_video_") -> k.removePrefix("vault_video_")
                        k.startsWith("vault_audio_") -> k.removePrefix("vault_audio_")
                        else -> null
                    }
                },
                onEnsureSelected = onEnsureSelected
            ),
        contentPadding = PaddingValues(designStyle.screenPadding),
        verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
    ) {
        if (uiState.lockedFoldersInVault.isNotEmpty()) {
            item(key = "vault_folders_header") {
                Text(
                    text = "Locked Folders (${uiState.lockedFoldersInVault.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(uiState.lockedFoldersInVault, key = { "vault_folder_${it.folderKey}" }) { folder ->
                val selKey = "folder_${folder.folderKey}"
                FolderGroupCard(
                    folder = folder,
                    isLocked = false,
                    isSelectionMode = isSelectionMode,
                    isSelected = selKey in selectedIds,
                    onLongPress = { onToggleSelection(selKey) },
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelection(selKey)
                        } else {
                            onPrivateFolderClicked(folder.folderKey)
                        }
                    },
                    onRemoveSaf = null,
                    onUnlockFromPrivate = {
                        onUnlockFolderFromPrivate(folder.folderKey, folder.name)
                    }
                )
            }
        }

        if (uiState.lockedVideosInVault.isNotEmpty()) {
            item(key = "vault_videos_header") {
                Text(
                    text = "Locked Videos (${uiState.lockedVideosInVault.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        top = if (uiState.lockedFoldersInVault.isNotEmpty()) 8.dp else 0.dp
                    )
                )
            }
            items(uiState.lockedVideosInVault, key = { "vault_video_${it.id}" }) { video ->
                val entry = MediaEntry.Video(video)
                VideoItemCard(
                    video = video,
                    thumbnailWidth = vaultThumbWidth,
                    badges = vaultBadges,
                    isSelectionMode = isSelectionMode,
                    isSelected = entry.id in selectedIds,
                    onLongPress = { onToggleSelection(entry.id) },
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelection(entry.id)
                        } else {
                            PlaybackMedia.fromVideos(uiState.lockedVideosInVault, video.id, isPrivate = true)
                                ?.let(onPlayMedia)
                        }
                    },
                    onRename = { onRename(entry) },
                    onDelete = { onDelete(entry) },
                    onHide = { onHide(entry) },
                    onShowInfo = { onShowInfo(entry) },
                    onUnlockFromPrivate = { onUnlockVideoFromPrivate(video) }
                )
            }
        }

        if (uiState.lockedAudiosInVault.isNotEmpty()) {
            item(key = "vault_audios_header") {
                Text(
                    text = "Locked Audio (${uiState.lockedAudiosInVault.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        top = if (uiState.lockedFoldersInVault.isNotEmpty() || uiState.lockedVideosInVault.isNotEmpty()) 8.dp else 0.dp
                    )
                )
            }
            items(uiState.lockedAudiosInVault, key = { "vault_audio_${it.id}" }) { audio ->
                val entry = MediaEntry.Audio(audio)
                AudioLibraryCard(
                    audio = audio,
                    thumbnailSize = vaultAppearance.thumbnailSize,
                    badges = vaultBadges,
                    isSelectionMode = isSelectionMode,
                    isSelected = entry.id in selectedIds,
                    onLongPress = { onToggleSelection(entry.id) },
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelection(entry.id)
                        } else {
                            PlaybackMedia.fromAudios(uiState.lockedAudiosInVault, audio.id, isPrivate = true)
                                ?.let(onPlayMedia)
                        }
                    },
                    onRename = { onRename(entry) },
                    onDelete = { onDelete(entry) },
                    onHide = { onHide(entry) },
                    onShowInfo = { onShowInfo(entry) },
                    onUnlockFromPrivate = { onUnlockAudioFromPrivate(audio) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoItemCard(
    video: VideoItem,
    displayTitleOverride: String? = null,
    subtitleOverride: String? = null,
    isWatched: Boolean = false,
    progressFraction: Float = 0f,
    remainingLabel: String? = null,
    thumbnailWidth: Dp = 124.dp,
    isCompact: Boolean = false,
    badges: BadgePreferences = BadgePreferences(),
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowInfo: () -> Unit,
    onMoveToPrivate: (() -> Unit)? = null,
    onUnlockFromPrivate: (() -> Unit)? = null,
    onToggleWatched: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    val cardContainer = cardSurfaceColorFor(designStyle, isSelected = isSelected)
    val cardBorder = cardBorderFor(designStyle, isSelected = isSelected)
    val isNewVideo = remember(video.dateModifiedSec, isWatched, badges.showNew) {
        badges.showNew && !isWatched && HomeViewModel.isVideoRecentWithin7Days(video.dateModifiedSec, System.currentTimeMillis() / 1000L)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (onLongPress != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    }
                }
            ),
        color = cardContainer,
        border = cardBorder,
        shape = cardShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (isCompact) 6.dp else designStyle.cardPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(thumbnailWidth)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(video.contentUri)
                        .crossfade(true)
                        .build(),
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                val badgeTag = if (badges.showResHdr) formatVideoBadgePill(video) else null
                if (badgeTag != null && !isSelectionMode && !isCompact) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeTag,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (isNewVideo && !isSelectionMode && !isCompact) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.appearance_preview_badge_new),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                if (isSelectionMode) {
                    SelectionCheckBadge(
                        isSelected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp)
                    )
                } else if (isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                            .padding(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Watched",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                if (badges.showDuration) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(start = 5.dp, end = 5.dp, bottom = if (progressFraction > 0f && !isWatched) 7.dp else 5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = formatDuration(video.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (progressFraction > 0f && !isWatched) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                    )
                }
            }

            Spacer(modifier = Modifier.width(if (isCompact) 10.dp else 12.dp))

            val cleanTitle = displayTitleOverride ?: VideoSeriesParser.formatCleanVideoTitle(video.title)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = cleanTitle,
                    style = if (isCompact) MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium) else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (isCompact) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(if (isCompact) 2.dp else 5.dp))

                val dateLabel = formatShortDate(video.dateModifiedSec)
                val resTag = if (badges.showResHdr) formatResolutionTag(video.width, video.height) else null
                val sizeLabel = if (badges.showSize) Formatter.formatShortFileSize(context, video.sizeBytes) else null
                val metaText = subtitleOverride ?: listOfNotNull(remainingLabel, dateLabel, resTag, sizeLabel).joinToString(" • ")

                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (remainingLabel != null && subtitleOverride == null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )

                if (!isCompact && video.duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LikelyDuplicateBadge()
                }
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = OvsIcons.moreVert(),
                            contentDescription = "Actions for ${video.displayName}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ItemActionsMenu(
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onRename = onRename,
                        onDelete = onDelete,
                        onHide = onHide,
                        onShowInfo = onShowInfo,
                        onMoveToPrivate = onMoveToPrivate,
                        onUnlockFromPrivate = onUnlockFromPrivate,
                        isWatched = isWatched,
                        onToggleWatched = onToggleWatched
                    )
                }
            }
        }
    }
    if (designStyle.cardStyle == CardVisualStyle.FLAT) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    }
}

private fun formatVideoBadgePill(video: VideoItem): String? {
    val res = formatResolutionTag(video.width, video.height) ?: return null
    val nameLower = video.displayName.lowercase(Locale.US)
    val isHdr = nameLower.contains("hdr") || nameLower.contains("10bit") || nameLower.contains("10-bit") || nameLower.contains("dovi")
    return if (isHdr) "$res HDR" else res
}

internal fun formatResolutionTag(width: Int, height: Int): String? {
    if (width <= 0 && height <= 0) return null
    val longSide = maxOf(width, height)
    val shortSide = minOf(width, height).takeIf { it > 0 } ?: longSide
    return when {
        longSide >= 3800 || shortSide >= 2000 -> "4K"
        longSide >= 2500 || shortSide >= 1400 -> "1440p"
        longSide >= 1900 || shortSide >= 1000 -> "1080p"
        longSide >= 1200 || shortSide >= 700 -> "720p"
        longSide >= 800 || shortSide >= 450 -> "480p"
        longSide >= 600 || shortSide >= 350 -> "360p"
        else -> "${shortSide}p"
    }
}

private fun formatShortDate(epochSec: Long): String? {
    if (epochSec <= 0L) return null
    return runCatching { DateFormat.format("MMM d", Date(epochSec * 1000L)).toString() }.getOrNull()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoGridItemCard(
    video: VideoItem,
    isWatched: Boolean = false,
    progressFraction: Float = 0f,
    remainingLabel: String? = null,
    badges: BadgePreferences = BadgePreferences(),
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowInfo: () -> Unit,
    onMoveToPrivate: (() -> Unit)? = null,
    onToggleWatched: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    val cardContainer = cardSurfaceColorFor(designStyle, isSelected = isSelected)
    val cardBorder = cardBorderFor(designStyle, isSelected = isSelected)
    val isNewVideo = remember(video.dateModifiedSec, isWatched, badges.showNew) {
        badges.showNew && !isWatched && HomeViewModel.isVideoRecentWithin7Days(video.dateModifiedSec, System.currentTimeMillis() / 1000L)
    }

    Surface(
        modifier = modifier
            .clip(cardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (onLongPress != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    }
                }
            ),
        shape = cardShape,
        color = cardContainer,
        border = cardBorder
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, top = 6.dp, end = 6.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(video.contentUri)
                        .crossfade(true)
                        .build(),
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                val badgeTag = if (badges.showResHdr) formatVideoBadgePill(video) else null
                if (badgeTag != null && !isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeTag,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (isNewVideo && !isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.appearance_preview_badge_new),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                if (isSelectionMode) {
                    SelectionCheckBadge(
                        isSelected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                } else if (isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                            .padding(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Watched",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (badges.showDuration) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(start = 6.dp, end = 6.dp, bottom = if (progressFraction > 0f && !isWatched) 8.dp else 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = formatDuration(video.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (progressFraction > 0f && !isWatched) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = VideoSeriesParser.formatCleanVideoTitle(video.title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    val resTag = if (badges.showResHdr) formatResolutionTag(video.width, video.height) else null
                    val sizeLabel = if (badges.showSize) Formatter.formatShortFileSize(context, video.sizeBytes) else null
                    Text(
                        text = listOfNotNull(remainingLabel, resTag, sizeLabel).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (remainingLabel != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isSelectionMode) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = OvsIcons.moreVert(),
                                contentDescription = "Actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        ItemActionsMenu(
                            expanded = menuExpanded,
                            onDismiss = { menuExpanded = false },
                            onRename = onRename,
                            onDelete = onDelete,
                            onHide = onHide,
                            onShowInfo = onShowInfo,
                            onMoveToPrivate = onMoveToPrivate,
                            isWatched = isWatched,
                            onToggleWatched = onToggleWatched
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoDashboardCard(
    video: VideoItem,
    progressFraction: Float,
    remainingLabel: String?,
    badges: BadgePreferences,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    val cardColor = cardSurfaceColorFor(designStyle)
    val cardBorder = cardBorderFor(designStyle)

    Surface(
        shape = cardShape,
        color = cardColor,
        border = cardBorder,
        modifier = Modifier
            .width(188.dp)
            .clip(cardShape)
            .clickable(onClick = onClick)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, top = 6.dp, end = 6.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(video.contentUri)
                        .crossfade(true)
                        .build(),
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (badges.showDuration) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(start = 6.dp, end = 6.dp, bottom = if (progressFraction > 0f) 8.dp else 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = formatDuration(video.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (progressFraction > 0f) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                    )
                }
            }
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = VideoSeriesParser.formatCleanVideoTitle(video.title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (remainingLabel != null) {
                    Text(
                        text = remainingLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoLargeCard(
    video: VideoItem,
    isWatched: Boolean = false,
    progressFraction: Float = 0f,
    remainingLabel: String? = null,
    badges: BadgePreferences = BadgePreferences(),
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowInfo: () -> Unit,
    onMoveToPrivate: (() -> Unit)? = null,
    onToggleWatched: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    val isNewVideo = remember(video.dateModifiedSec, isWatched, badges.showNew) {
        badges.showNew && !isWatched && HomeViewModel.isVideoRecentWithin7Days(video.dateModifiedSec, System.currentTimeMillis() / 1000L)
    }
    val cardBorder = cardBorderFor(designStyle, isSelected = isSelected)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (onLongPress != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    }
                }
            ),
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = cardBorder
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(video.contentUri)
                    .crossfade(true)
                    .build(),
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.25f),
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.88f)
                            )
                        )
                    )
            )
            val badgeTag = if (badges.showResHdr) formatVideoBadgePill(video) else null
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isSelectionMode) {
                    SelectionCheckBadge(isSelected = isSelected)
                }
                if (badgeTag != null && !isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = badgeTag,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (isNewVideo && !isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.appearance_preview_badge_new),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
            if (!isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = OvsIcons.moreVert(),
                            contentDescription = "Actions",
                            tint = Color.White
                        )
                    }
                    ItemActionsMenu(
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onRename = onRename,
                        onDelete = onDelete,
                        onHide = onHide,
                        onShowInfo = onShowInfo,
                        onMoveToPrivate = onMoveToPrivate,
                        isWatched = isWatched,
                        onToggleWatched = onToggleWatched
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = if (progressFraction > 0f && !isWatched) 12.dp else 10.dp)
            ) {
                Text(
                    text = VideoSeriesParser.formatCleanVideoTitle(video.title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val durText = if (badges.showDuration) formatDuration(video.durationMs) else null
                val resTag = if (badges.showResHdr) formatResolutionTag(video.width, video.height) else null
                val sizeLabel = if (badges.showSize) Formatter.formatShortFileSize(context, video.sizeBytes) else null
                val meta = listOfNotNull(remainingLabel, durText, resTag, sizeLabel).joinToString(" • ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (remainingLabel != null) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (progressFraction > 0f && !isWatched) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .align(Alignment.BottomCenter),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AppSettingsBottomSheet(
    uiState: HomeUiState,
    onDismiss: () -> Unit,
    onAutoPipOnExitToggled: (Boolean) -> Unit,
    onAutoResumeToggled: (Boolean) -> Unit,
    onVideosLayoutSelected: (LayoutPreset) -> Unit,
    onFoldersLayoutSelected: (LayoutPreset) -> Unit,
    onAudioLayoutSelected: (LayoutPreset) -> Unit,
    onThumbnailSizeSelected: (ThumbnailSize) -> Unit,
    onBadgePreferencesChanged: (BadgePreferences) -> Unit,
    onShowTopBarLogoChanged: (Boolean) -> Unit,
    onShowTopBarBrandNameChanged: (Boolean) -> Unit,
    onShowContinueWatchingToggled: (Boolean) -> Unit,
    onShowVaultInBottomBarToggled: (Boolean) -> Unit,
    onWhereAreVaultFiles: () -> Unit,
    onRebuildVaultIndex: () -> Unit,
    onOpenAbout: () -> Unit,
    onManagePermissions: () -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    val designStyle = LocalDesignStyle.current
    val appearance = uiState.userSettings.appearance
    var layoutTabIdx by remember { mutableStateOf(0) }
    val activeLayoutPreset = when (layoutTabIdx) {
        1 -> appearance.foldersLayout
        2 -> appearance.audioLayout
        else -> appearance.videosLayout
    }
    val availableLayouts = if (layoutTabIdx == 1) {
        listOf(LayoutPreset.LIST, LayoutPreset.COMPACT_LIST, LayoutPreset.GRID, LayoutPreset.LARGE_CARDS)
    } else {
        LayoutPreset.entries
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto floating window on exit", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Switch(checked = uiState.autoPipOnExit, onCheckedChange = onAutoPipOnExitToggled)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Resume playback automatically", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Switch(checked = uiState.resumePlaybackAutomatically, onCheckedChange = onAutoResumeToggled)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "LIBRARY & TOP BAR",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )

            // 1. Layout & View Mode
            Text(
                text = stringResource(R.string.appearance_section_layout),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Videos", "Folders", "Audio").forEachIndexed { idx, tabLabel ->
                    val selected = layoutTabIdx == idx
                    Surface(
                        shape = RoundedCornerShape(designStyle.chipCornerRadius),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(designStyle.chipCornerRadius))
                            .clickable { layoutTabIdx = idx }
                    ) {
                        Text(
                            text = tabLabel,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableLayouts.forEach { layout ->
                    val selected = activeLayoutPreset == layout
                    Surface(
                        shape = RoundedCornerShape(designStyle.chipCornerRadius),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .clip(RoundedCornerShape(designStyle.chipCornerRadius))
                            .clickable {
                                when (layoutTabIdx) {
                                    1 -> onFoldersLayoutSelected(layout)
                                    2 -> onAudioLayoutSelected(layout)
                                    else -> onVideosLayoutSelected(layout)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (layout == LayoutPreset.GRID) OvsIcons.grid() else OvsIcons.list(),
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(layout.labelRes),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 2. Thumbnail Size
            Text(
                text = stringResource(R.string.appearance_thumb_size_label),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThumbnailSize.entries.forEach { size ->
                    val selected = appearance.thumbnailSize == size
                    Surface(
                        shape = RoundedCornerShape(designStyle.chipCornerRadius),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(designStyle.chipCornerRadius))
                            .clickable { onThumbnailSizeSelected(size) }
                    ) {
                        Text(
                            text = stringResource(size.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 3. Card Info & Badges
            Text(
                text = stringResource(R.string.appearance_badges_label),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            MoreSettingsSwitchRow(
                label = stringResource(R.string.appearance_badge_res_hdr),
                checked = appearance.badges.showResHdr,
                onCheckedChange = { checked ->
                    onBadgePreferencesChanged(appearance.badges.copy(showResHdr = checked))
                }
            )
            MoreSettingsSwitchRow(
                label = stringResource(R.string.appearance_badge_new),
                checked = appearance.badges.showNew,
                onCheckedChange = { checked ->
                    onBadgePreferencesChanged(appearance.badges.copy(showNew = checked))
                }
            )
            MoreSettingsSwitchRow(
                label = stringResource(R.string.appearance_badge_duration),
                checked = appearance.badges.showDuration,
                onCheckedChange = { checked ->
                    onBadgePreferencesChanged(appearance.badges.copy(showDuration = checked))
                }
            )
            MoreSettingsSwitchRow(
                label = stringResource(R.string.appearance_badge_size),
                checked = appearance.badges.showSize,
                onCheckedChange = { checked ->
                    onBadgePreferencesChanged(appearance.badges.copy(showSize = checked))
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 4. Top Bar Branding
            Text(
                text = "Top Bar Branding",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .clickable { onShowTopBarLogoChanged(!appearance.showTopBarLogo) },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BrandLogo(size = 20.dp, cornerRadius = 5.dp)
                    Text(
                        text = "Show Logo in Top Bar",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Switch(
                    checked = appearance.showTopBarLogo,
                    onCheckedChange = onShowTopBarLogoChanged
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .clickable { onShowTopBarBrandNameChanged(!appearance.showTopBarBrandName) },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Show Brand Name (",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    BrandWordmark(
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        ovsColor = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = ")",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Switch(
                    checked = appearance.showTopBarBrandName,
                    onCheckedChange = onShowTopBarBrandNameChanged
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "VAULT",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show Vault tab in bottom bar", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Switch(checked = uiState.showVaultInBottomBar, onCheckedChange = onShowVaultInBottomBarToggled)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onWhereAreVaultFiles,
                    modifier = Modifier.weight(1f)
                ) { Text("Where are my files") }
                OutlinedButton(
                    onClick = onRebuildVaultIndex,
                    modifier = Modifier.weight(1f)
                ) { Text("Rebuild index") }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            OutlinedButton(
                onClick = onOpenAbout,
                modifier = Modifier.fillMaxWidth()
            ) { Text("About & Updates") }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onManagePermissions()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Media Access") }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenSystemSettings()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("System Info") }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AudioItemCard(
    audio: AudioItem,
    thumbnailSize: ThumbnailSize = ThumbnailSize.MEDIUM,
    badges: BadgePreferences = BadgePreferences(),
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowInfo: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    val artworkSize = when (thumbnailSize) {
        ThumbnailSize.SMALL -> 42.dp
        ThumbnailSize.MEDIUM -> 52.dp
        ThumbnailSize.LARGE -> 64.dp
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (onLongPress != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    }
                }
            ),
        color = cardSurfaceColorFor(designStyle, isSelected = isSelected),
        border = cardBorderFor(designStyle, isSelected = isSelected),
        shape = cardShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(designStyle.cardPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(artworkSize)
                    .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = OvsIcons.audioFile(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                if (isSelectionMode) {
                    SelectionCheckBadge(
                        isSelected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = audio.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val durPart = if (badges.showDuration) formatDuration(audio.durationMs) else null
                val sizePart = if (badges.showSize) Formatter.formatShortFileSize(context, audio.sizeBytes) else null
                val metaText = listOfNotNull(audio.artist?.takeIf { it.isNotBlank() }, durPart, sizePart).joinToString(" • ")
                if (metaText.isNotEmpty()) {
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (audio.duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LikelyDuplicateBadge()
                }
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = OvsIcons.moreVert(),
                            contentDescription = "Actions for ${audio.displayName}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ItemActionsMenu(
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onRename = onRename,
                        onDelete = onDelete,
                        onHide = onHide,
                        onShowInfo = onShowInfo
                    )
                }
            }
        }
    }
    if (designStyle.cardStyle == CardVisualStyle.FLAT) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderGridCard(
    folder: FolderGroup,
    disambiguatedPath: String? = null,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onLongPress: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    Surface(
        modifier = modifier
            .clip(cardShape)
            .combinedClickable(
                enabled = !folder.isSafUnavailable || isSelectionMode,
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            ),
        color = cardSurfaceColorFor(designStyle, isSelected = isSelected),
        shape = cardShape,
        border = cardBorderFor(designStyle, isSelected = isSelected, isError = folder.isSafUnavailable)
    ) {
        Column(
            modifier = Modifier.padding(designStyle.cardPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                    .background(
                        if (folder.isSafUnavailable) MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (folder.isSafUnavailable) OvsIcons.folderOff() else OvsIcons.folders(),
                    contentDescription = null,
                    tint = if (folder.isSafUnavailable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!disambiguatedPath.isNullOrBlank()) {
                Text(
                    text = disambiguatedPath,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "${folder.videos.size} videos · ${folder.audios.size} audio",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderGroupCard(
    folder: FolderGroup,
    disambiguatedPath: String? = null,
    isLocked: Boolean = false,
    isCompact: Boolean = false,
    isLargeCard: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit,
    onRemoveSaf: (() -> Unit)?,
    onLockToPrivate: (() -> Unit)? = null,
    onUnlockFromPrivate: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(
                enabled = !folder.isSafUnavailable || isSelectionMode,
                onClick = onClick,
                onLongClick = {
                    if (onLongPress != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    }
                }
            ),
        color = cardSurfaceColorFor(designStyle, isSelected = isSelected),
        shape = cardShape,
        border = cardBorderFor(designStyle, isSelected = isSelected, isError = folder.isSafUnavailable)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = when {
                    isCompact -> 46.dp
                    isLargeCard -> 76.dp
                    else -> 58.dp
                })
                .padding(
                    horizontal = if (isCompact) 10.dp else designStyle.cardPadding,
                    vertical = if (isCompact) 6.dp else if (isLargeCard) 14.dp else (designStyle.cardPadding * 0.85f).coerceAtLeast(6.dp)
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (isCompact) 32.dp else if (isLargeCard) 50.dp else 40.dp)
                    .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                    .background(
                        if (folder.isSafUnavailable) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        folder.isSafUnavailable -> OvsIcons.folderOff()
                        isLocked -> OvsIcons.vault()
                        else -> OvsIcons.folders()
                    },
                    contentDescription = null,
                    modifier = Modifier.size(if (isCompact) 18.dp else if (isLargeCard) 26.dp else 22.dp),
                    tint = if (folder.isSafUnavailable) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
                if (isSelectionMode) {
                    SelectionCheckBadge(
                        isSelected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(1.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (folder.origin == MediaOrigin.SAF_TREE) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "SAF",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (folder.isSafUnavailable) {
                    Text(
                        text = folder.safErrorReason ?: "Folder unavailable or permission revoked",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (!disambiguatedPath.isNullOrBlank()) {
                    Text(
                        text = disambiguatedPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (!folder.isSafUnavailable) {
                val countLabel = if (isLocked) {
                    "Locked"
                } else if (folder.videoCount > 0) {
                    "${folder.videoCount} videos"
                } else {
                    "${folder.totalItemCount} items"
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isLocked) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (!isSelectionMode && (onLockToPrivate != null || onUnlockFromPrivate != null || onRemoveSaf != null)) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = OvsIcons.moreVert(),
                            contentDescription = "Folder actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        onLockToPrivate?.let { lockAction ->
                            DropdownMenuItem(
                                text = { Text("Move to Private") },
                                leadingIcon = {
                                    Icon(
                                        OvsIcons.vault(),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    lockAction()
                                }
                            )
                        }
                        onUnlockFromPrivate?.let { unlockAction ->
                            DropdownMenuItem(
                                text = { Text("Unlock") },
                                leadingIcon = {
                                    Icon(
                                        OvsIcons.vault(),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    unlockAction()
                                }
                            )
                        }
                        onRemoveSaf?.let { removeSafAction ->
                            DropdownMenuItem(
                                text = { Text("Unlink SAF folder") },
                                leadingIcon = {
                                    Icon(
                                        OvsIcons.close(),
                                        contentDescription = null,
                                        tint = if (folder.isSafUnavailable) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    removeSafAction()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderDetailList(
    folder: FolderGroup,
    thumbnailWidth: Dp = 124.dp,
    thumbnailSize: ThumbnailSize = ThumbnailSize.MEDIUM,
    badges: BadgePreferences = BadgePreferences(),
    isSelectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    onToggleSelection: (String) -> Unit = {},
    onEnsureSelected: (String) -> Unit = {},
    onMediaClick: (MediaEntry) -> Unit,
    onRename: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit,
    onHide: (MediaEntry) -> Unit,
    onShowInfo: (MediaEntry) -> Unit,
    onMoveVideoToPrivate: ((MediaEntry) -> Unit)? = null
) {
    val designStyle = LocalDesignStyle.current
    if (folder.videos.isEmpty() && folder.audios.isEmpty()) {
        EmptyLibraryView(
            icon = OvsIcons.folders(),
            title = "Folder is empty",
            subtitle = "No matching media files in ${folder.name}.",
            actionLabel = null,
            onAction = {}
        )
        return
    }

    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val validIds = remember(folder) {
        (folder.videos.map { it.id } + folder.audios.map { it.id }).toSet()
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .dragToSelectRows(
                listState = listState,
                haptic = haptic,
                keyToSelectionId = { key -> (key as? String)?.takeIf { it in validIds } },
                onEnsureSelected = onEnsureSelected
            ),
        contentPadding = PaddingValues(designStyle.screenPadding),
        verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
    ) {
        items(folder.videos, key = { it.id }) { video ->
            val entry = MediaEntry.Video(video)
            VideoItemCard(
                video = video,
                thumbnailWidth = thumbnailWidth,
                badges = badges,
                isSelectionMode = isSelectionMode,
                isSelected = entry.id in selectedIds,
                onLongPress = { onToggleSelection(entry.id) },
                onClick = {
                    if (isSelectionMode) onToggleSelection(entry.id) else onMediaClick(entry)
                },
                onRename = { onRename(entry) },
                onDelete = { onDelete(entry) },
                onHide = { onHide(entry) },
                onShowInfo = { onShowInfo(entry) },
                onMoveToPrivate = onMoveVideoToPrivate?.let { move -> { move(entry) } }
            )
        }
        items(folder.audios, key = { it.id }) { audio ->
            val entry = MediaEntry.Audio(audio)
            AudioItemCard(
                audio = audio,
                thumbnailSize = thumbnailSize,
                badges = badges,
                isSelectionMode = isSelectionMode,
                isSelected = entry.id in selectedIds,
                onLongPress = { onToggleSelection(entry.id) },
                onClick = {
                    if (isSelectionMode) onToggleSelection(entry.id) else onMediaClick(entry)
                },
                onRename = { onRename(entry) },
                onDelete = { onDelete(entry) },
                onHide = { onHide(entry) },
                onShowInfo = { onShowInfo(entry) }
            )
        }
    }
}

@Composable
private fun LikelyDuplicateBadge() {
    val badgeColor = LocalSemanticColors.current.warning
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = badgeColor.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Likely Duplicate",
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor
            )
        }
    }
}

@Composable
private fun ItemActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowInfo: () -> Unit,
    onMoveToPrivate: (() -> Unit)? = null,
    onUnlockFromPrivate: (() -> Unit)? = null,
    isWatched: Boolean = false,
    onToggleWatched: ((Boolean) -> Unit)? = null
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        onToggleWatched?.let { toggle ->
            DropdownMenuItem(
                text = { Text(if (isWatched) "Mark as unwatched" else "Mark as watched") },
                leadingIcon = {
                    Icon(
                        OvsIcons.checkCircle(),
                        contentDescription = null,
                        tint = if (isWatched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                    )
                },
                onClick = {
                    onDismiss()
                    toggle(!isWatched)
                }
            )
        }
        onMoveToPrivate?.let { moveAction ->
            DropdownMenuItem(
                text = { Text("Move to Private") },
                leadingIcon = {
                    Icon(
                        OvsIcons.vault(),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = {
                    onDismiss()
                    moveAction()
                }
            )
        }
        onUnlockFromPrivate?.let { unlockAction ->
            DropdownMenuItem(
                text = { Text("Unlock") },
                leadingIcon = {
                    Icon(
                        OvsIcons.vault(),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = {
                    onDismiss()
                    unlockAction()
                }
            )
        }
        DropdownMenuItem(
            text = { Text("Rename") },
            leadingIcon = {
                Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null)
            },
            onClick = {
                onDismiss()
                onRename()
            }
        )
        DropdownMenuItem(
            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(
                    OvsIcons.delete(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            onClick = {
                onDismiss()
                onDelete()
            }
        )
        if (onUnlockFromPrivate == null) {
            DropdownMenuItem(
                text = { Text("Hide from app") },
                leadingIcon = {
                    Icon(OvsIcons.visibilityOff(), contentDescription = null)
                },
                onClick = {
                    onDismiss()
                    onHide()
                }
            )
        }
        DropdownMenuItem(
            text = { Text("File Info") },
            leadingIcon = {
                Icon(OvsIcons.info(), contentDescription = null)
            },
            onClick = {
                onDismiss()
                onShowInfo()
            }
        )
    }
}

@Composable
private fun RenameMediaDialog(
    entry: MediaEntry,
    buildRenamedPreview: (String, String) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val currentBase = remember(entry.displayName) {
        val dot = entry.displayName.lastIndexOf('.')
        if (dot > 0) entry.displayName.substring(0, dot) else entry.displayName
    }
    var text by remember(entry.id) { mutableStateOf(currentBase) }
    val preview = buildRenamedPreview(entry.displayName, text)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Rename File") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("New name") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (preview != null) "Result: $preview" else "Enter a valid filename",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (preview != null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = preview != null && preview != entry.displayName,
                onClick = { onConfirm(text) }
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HiddenMediaBottomSheet(
    hiddenEntries: List<MediaEntry>,
    onDismiss: () -> Unit,
    onUnhideSelected: (Set<String>) -> Unit,
    onUnhideAll: () -> Unit
) {
    val context = LocalContext.current
    val designStyle = LocalDesignStyle.current
    var selectedUris by remember(hiddenEntries) {
        val validUris = hiddenEntries.mapTo(HashSet()) { it.contentUri.toString() }
        mutableStateOf(emptySet<String>().intersect(validUris))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = designStyle.sheetCornerRadius, topEnd = designStyle.sheetCornerRadius),
        containerColor = sheetSurfaceColorFor(designStyle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Hidden Media (${hiddenEntries.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Select items to restore to your library, or unhide everything.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            if (hiddenEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No hidden media items.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(hiddenEntries, key = { it.id }) { entry ->
                        val uriString = entry.contentUri.toString()
                        val isChecked = uriString in selectedUris
                        val isVideo = entry is MediaEntry.Video
                        val sizeLabel = Formatter.formatShortFileSize(context, entry.sizeBytes)

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                                .clickable {
                                    selectedUris = if (isChecked) {
                                        selectedUris - uriString
                                    } else {
                                        selectedUris + uriString
                                    }
                                },
                            color = cardSurfaceColorFor(designStyle, isSelected = isChecked),
                            shape = RoundedCornerShape(designStyle.cardCornerRadius),
                            border = cardBorderFor(designStyle, isSelected = isChecked)
                                ?: androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedUris = if (checked) {
                                            selectedUris + uriString
                                        } else {
                                            selectedUris - uriString
                                        }
                                    }
                                )
                                Icon(
                                    imageVector = if (isVideo) {
                                        OvsIcons.videos()
                                    } else {
                                        OvsIcons.audioFile()
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${entry.sourceInfo.displayLocation} • $sizeLabel",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onUnhideAll,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Unhide All")
                    }
                    Button(
                        onClick = { onUnhideSelected(selectedUris) },
                        enabled = selectedUris.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            if (selectedUris.isEmpty()) "Unhide Selected"
                            else "Unhide Selected (${selectedUris.size})"
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileInfoBottomSheet(
    entry: MediaEntry,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val exactSize = "${Formatter.formatFileSize(context, entry.sizeBytes)} (${entry.sizeBytes} bytes)"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        contentWindowInsets = { WindowInsets.safeDrawing },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "File Info",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = entry.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(12.dp))

            InfoRow("Title", entry.title)
            InfoRow("Duration", formatDuration(entry.durationMs))
            InfoRow("Size", exactSize)
            entry.mimeType?.let { InfoRow("MIME Type", it) }

            when (entry) {
                is MediaEntry.Video -> {
                    if (entry.item.width > 0 && entry.item.height > 0) {
                        InfoRow("Resolution", "${entry.item.width} × ${entry.item.height}")
                    }
                    entry.item.bitrate?.let { bps ->
                        InfoRow("Bitrate", "${bps / 1000} kbps")
                    }
                }

                is MediaEntry.Audio -> {
                    entry.item.artist?.let { InfoRow("Artist", it) }
                    entry.item.album?.let { InfoRow("Album", it) }
                }
            }

            if (entry.dateModifiedSec > 0L) {
                InfoRow("Modified", formatTimestamp(entry.dateModifiedSec * 1000L))
            }
            if (entry.dateAddedSec > 0L) {
                InfoRow("Added", formatTimestamp(entry.dateAddedSec * 1000L))
            }

            val dupLabel = when (entry.duplicateConfidence) {
                DuplicateConfidence.LIKELY_DUPLICATE ->
                    "Likely Duplicate (matched size, duration ±500ms, and partial SHA-256)"
                DuplicateConfidence.EXACT_CANDIDATE ->
                    "Candidate (matched size & duration ±500ms; hash unverified)"
                null -> "None detected"
            }
            InfoRow("Duplicate Check", dupLabel)
            entry.partialSha256?.let { hash ->
                InfoRow("Partial SHA-256", hash.take(16) + "…")
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Factual Source Provenance",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))

            val src = entry.sourceInfo
            InfoRow(
                "Source",
                if (src.origin == MediaOrigin.MEDIA_STORE) "Android MediaStore" else "SAF Custom Folder"
            )
            src.volumeName?.let { InfoRow("Volume", it) }
            src.relativePath?.let { InfoRow("Relative Path", it) }
            src.bucketDisplayName?.let { InfoRow("Bucket / Folder", it) }
            src.authority?.let { InfoRow("Provider Authority", it) }
            src.safTreeUri?.let { InfoRow("SAF Tree URI", it) }
            InfoRow("Content URI", src.uriString)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun PermissionDeniedView(
    onRequestPermission: () -> Unit,
    onPickSafFolder: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val designStyle = LocalDesignStyle.current
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(designStyle.cardCornerRadius),
            color = cardSurfaceColorFor(designStyle),
            border = cardBorderFor(designStyle) ?: androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = OvsIcons.vault(),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Local Media Access Needed",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "OVSPlay scans only the videos, audio, or folders you allow on your device. It has zero internet permission.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Grant Media Access")
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onPickSafFolder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Add Folder via SAF")
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(onClick = onOpenSettings) {
                    Text("Open App Settings")
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryView(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

private fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

private fun formatTimestamp(millis: Long): String {
    val date = Date(millis)
    return DateFormat.format("yyyy-MM-dd HH:mm", date).toString()
}
