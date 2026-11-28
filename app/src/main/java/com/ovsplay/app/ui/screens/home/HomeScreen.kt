package com.ovsplay.app.ui.screens.home

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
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
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import com.ovsplay.app.core.permissions.MediaPermissionState
import com.ovsplay.app.core.security.AppLockManager
import com.ovsplay.app.data.local.vault.VaultTransferProgress
import com.ovsplay.app.domain.model.AudioItem
import com.ovsplay.app.domain.model.DuplicateConfidence
import com.ovsplay.app.domain.model.FolderGroup
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.SortConfig
import com.ovsplay.app.domain.model.SortDirection
import com.ovsplay.app.domain.model.SortField
import com.ovsplay.app.domain.model.VideoItem
import com.ovsplay.app.playback.engine.PlaybackEngineState
import com.ovsplay.app.playback.engine.PlaybackStatus
import com.ovsplay.app.playback.model.PlaybackMedia
import com.ovsplay.app.ui.screens.lock.PrivateFolderPinScreen
import com.ovsplay.app.ui.screens.lock.PrivatePinSetupScreen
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
    onAutoPipOnExitToggled: (Boolean) -> Unit,
    onShowContinueWatchingToggled: (Boolean) -> Unit,
    onAutoResumeToggled: (Boolean) -> Unit,
    onSavePrivatePin: (String, String) -> Unit,
    onAcknowledgeVaultWarning: () -> Unit = {},
    onResetPinAfterDeviceAuth: (String, Boolean?) -> Unit = { _, _ -> },
    onVerifyPin: (String) -> Boolean,
    onBiometricLockToggled: (Boolean) -> Unit,
    onEnterPrivateVault: () -> Unit,
    onExitPrivateVault: () -> Unit,
    onLoadVaultStorageSummary: () -> Unit = {},
    onRebuildVaultIndex: () -> Unit = {},
    onPrivateFolderClicked: (String) -> Unit,
    onBackFromPrivateFolder: () -> Unit,
    onLockFolderToPrivate: (String, String) -> Unit,
    onUnlockFolderFromPrivate: (String, String) -> Unit,
    onLockMediaToPrivate: (MediaEntry) -> Unit,
    onUnlockVideoFromPrivate: (VideoItem) -> Unit,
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
    onCloseMiniPlayer: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showSearchField by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showVaultOverflowMenu by remember { mutableStateOf(false) }
    var showHiddenSheet by remember { mutableStateOf(false) }
    var showAppSettingsSheet by remember { mutableStateOf(false) }
    var showPrivateVaultAuthGate by remember { mutableStateOf(false) }
    var showVaultChangePin by remember { mutableStateOf(false) }
    var showForgotPinResetScreen by remember { mutableStateOf(false) }
    var showRecoverOrphanedVaultDialog by remember { mutableStateOf(false) }
    var pendingRecoveryAction by remember { mutableStateOf<PendingPinSetupAction?>(null) }
    var recoveryAuthError by remember { mutableStateOf<String?>(null) }
    var showVaultLocationDialog by remember { mutableStateOf(false) }
    var pendingPinSetupAction by remember { mutableStateOf<PendingPinSetupAction?>(null) }
    var pendingVaultWarningAction by remember { mutableStateOf<PendingVaultMoveAction?>(null) }
    var renameTarget by remember { mutableStateOf<MediaEntry?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<MediaEntry?>(null) }
    var infoTarget by remember { mutableStateOf<MediaEntry?>(null) }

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

    val requestLockMedia: (MediaEntry) -> Unit = { entry ->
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

    BackHandler(
        enabled = showPrivateVaultAuthGate ||
            pendingPinSetupAction != null ||
            showVaultChangePin ||
            showForgotPinResetScreen ||
            showRecoverOrphanedVaultDialog ||
            pendingVaultWarningAction != null ||
            uiState.isPrivateVaultUnlocked ||
            uiState.activeFolder != null ||
            uiState.searchQuery.isNotEmpty() ||
            showSearchField
    ) {
        when {
            showRecoverOrphanedVaultDialog -> {
                showRecoverOrphanedVaultDialog = false
                pendingRecoveryAction = null
                recoveryAuthError = null
            }
            showForgotPinResetScreen -> {
                showForgotPinResetScreen = false
                onExitPrivateVault()
            }
            pendingVaultWarningAction != null -> {
                pendingVaultWarningAction = null
            }
            showPrivateVaultAuthGate -> {
                showPrivateVaultAuthGate = false
                onExitPrivateVault()
            }
            pendingPinSetupAction != null -> {
                pendingPinSetupAction = null
            }
            showVaultChangePin -> {
                showVaultChangePin = false
            }
            uiState.isPrivateVaultUnlocked -> {
                if (uiState.privateVaultFolder != null) {
                    onBackFromPrivateFolder()
                } else {
                    onExitPrivateVault()
                }
            }
            uiState.activeFolder != null -> onBackFromFolder()
            uiState.searchQuery.isNotEmpty() -> onSearchQueryChanged("")
            showSearchField -> showSearchField = false
        }
    }

    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is HomeEvent.LaunchIntentSender -> onLaunchIntentSender(event.intentSender)
                is HomeEvent.ShowMessage -> {
                    val undoUri = event.undoHideUri
                    val res = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = if (undoUri != null) "Undo" else null,
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed && undoUri != null) {
                        onUndoHide(undoUri)
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color(0xFF000000),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (miniPlayerMedia != null && !uiState.isPrivateVaultUnlocked && !miniPlayerMedia.isPrivate) {
                FloatingMiniPlayerDock(
                    media = miniPlayerMedia,
                    engineState = miniPlayerEngineState,
                    onExpand = onExpandMiniPlayer,
                    onTogglePlayPause = onToggleMiniPlayerPlayPause,
                    onClose = onCloseMiniPlayer
                )
            }
        },
        topBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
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
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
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
                                    color = Color.White,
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
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Private Folder options",
                                        tint = Color.White
                                    )
                                }
                                DropdownMenu(
                                    expanded = showVaultOverflowMenu,
                                    onDismissRequest = { showVaultOverflowMenu = false },
                                    containerColor = Color(0xFF16161B)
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
                                                tint = if (bioOn) MaterialTheme.colorScheme.primary else Color(0xFFA0A0A0)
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
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back to Folders",
                                    tint = Color.White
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
                                    color = Color.White,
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
                                        Icons.Rounded.Close
                                    } else {
                                        Icons.Rounded.Search
                                    },
                                    contentDescription = "Search library"
                                )
                            }
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Library Options"
                                    )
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
                                    }
                                )
                            }
                        }

                        else -> {
                            Image(
                                painter = painterResource(id = R.drawable.ovsplay_logo),
                                contentDescription = "OVSPlay",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .padding(start = 10.dp)
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Text(
                                text = "OVSPlay",
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 8.dp)
                            )

                            // Strictly 3 balanced action icons on the right: Search, Layout Toggle, More (⋮)
                            IconButton(onClick = {
                                if (showSearchField && uiState.searchQuery.isNotEmpty()) {
                                    onSearchQueryChanged("")
                                } else {
                                    showSearchField = !showSearchField
                                }
                            }) {
                                Icon(
                                    imageVector = if (showSearchField || uiState.searchQuery.isNotEmpty()) {
                                        Icons.Rounded.Close
                                    } else {
                                        Icons.Rounded.Search
                                    },
                                    contentDescription = "Search library"
                                )
                            }

                            IconButton(
                                onClick = {
                                    onToggleViewMode()
                                    if (uiState.selectedTab != HomeTab.VIDEOS) {
                                        onTabSelected(HomeTab.VIDEOS)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (uiState.viewMode == HomeViewMode.LIST) {
                                        Icons.Rounded.GridView
                                    } else {
                                        Icons.AutoMirrored.Rounded.ViewList
                                    },
                                    contentDescription = "Toggle List or Grid view"
                                )
                            }

                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Box {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Library Options"
                                        )
                                        if (uiState.isUpdateAvailable) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black)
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
                                    }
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
                    onPrivateFolderClicked = onPrivateFolderClicked,
                    onUnlockFolderFromPrivate = onUnlockFolderFromPrivate,
                    onUnlockVideoFromPrivate = onUnlockVideoFromPrivate,
                    onPlayMedia = onPlayMedia,
                    onRename = { renameTarget = it },
                    onDelete = { entry -> deleteConfirmTarget = entry },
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
                    if (showSearchField || uiState.searchQuery.isNotEmpty()) {
                        SearchBarField(
                            query = uiState.searchQuery,
                            onQueryChange = onSearchQueryChanged,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    if (uiState.activeFolder == null) {
                        UnderlineLibraryTabBar(
                            selectedTab = uiState.selectedTab,
                            videoCount = uiState.videos.size,
                            folderCount = uiState.folders.size,
                            audioCount = uiState.audios.size,
                            onTabSelected = onTabSelected
                        )
                    }

                    when {
                        uiState.activeFolder != null -> {
                            FolderDetailList(
                                folder = uiState.activeFolder,
                                onMediaClick = { entry ->
                                    PlaybackMedia.fromFolder(uiState.activeFolder, entry.id)
                                        ?.let(onPlayMedia)
                                },
                                onRename = { renameTarget = it },
                                onDelete = { entry ->
                                    handleDeleteTrigger(
                                        entry = entry,
                                        onRequireInAppConfirm = { deleteConfirmTarget = it },
                                        onDirectDelete = onDeleteConfirmed
                                    )
                                },
                                onHide = onHideRequested,
                                onShowInfo = { infoTarget = it },
                                onMoveVideoToPrivate = { entry -> requestLockMedia(entry) }
                            )
                        }

                    uiState.selectedTab == HomeTab.VIDEOS -> {
                        if (uiState.videos.isEmpty()) {
                            EmptyLibraryView(
                                icon = Icons.Rounded.VideoLibrary,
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
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (uiState.continueWatching.isNotEmpty() && uiState.searchQuery.isBlank()) {
                                    item(key = "continue_watching_strip") {
                                        ContinueWatchingStrip(
                                            items = uiState.continueWatching,
                                            onItemClick = { cwItem ->
                                                val media = PlaybackMedia.fromVideos(uiState.videos, cwItem.video.id)
                                                    ?: PlaybackMedia.fromVideos(listOf(cwItem.video), cwItem.video.id)
                                                media?.let(onPlayMedia)
                                            }
                                        )
                                    }
                                }
                                if (uiState.viewMode == HomeViewMode.GRID) {
                                    val chunked = uiState.videos.chunked(2)
                                    items(chunked.size, key = { rowIdx -> "grid_${chunked[rowIdx].first().id}" }) { rowIdx ->
                                        val rowItems = chunked[rowIdx]
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            rowItems.forEach { video ->
                                                val entry = MediaEntry.Video(video)
                                                VideoGridItemCard(
                                                    video = video,
                                                    onClick = {
                                                        PlaybackMedia.fromVideos(uiState.videos, video.id)
                                                            ?.let(onPlayMedia)
                                                    },
                                                    onRename = { renameTarget = entry },
                                                    onDelete = {
                                                        handleDeleteTrigger(
                                                            entry = entry,
                                                            onRequireInAppConfirm = { deleteConfirmTarget = it },
                                                            onDirectDelete = onDeleteConfirmed
                                                        )
                                                    },
                                                    onHide = { onHideRequested(entry) },
                                                    onShowInfo = { infoTarget = entry },
                                                    onMoveToPrivate = { requestLockMedia(entry) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (rowItems.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                } else {
                                    items(uiState.videos, key = { it.id }) { video ->
                                        val entry = MediaEntry.Video(video)
                                        VideoItemCard(
                                            video = video,
                                            onClick = {
                                                PlaybackMedia.fromVideos(uiState.videos, video.id)
                                                    ?.let(onPlayMedia)
                                            },
                                            onRename = { renameTarget = entry },
                                            onDelete = {
                                                handleDeleteTrigger(
                                                    entry = entry,
                                                    onRequireInAppConfirm = { deleteConfirmTarget = it },
                                                    onDirectDelete = onDeleteConfirmed
                                                )
                                            },
                                            onHide = { onHideRequested(entry) },
                                            onShowInfo = { infoTarget = entry },
                                            onMoveToPrivate = { requestLockMedia(entry) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    uiState.selectedTab == HomeTab.FOLDERS -> {
                        if (uiState.folders.isEmpty()) {
                            EmptyLibraryView(
                                icon = Icons.Rounded.Folder,
                                title = if (uiState.searchQuery.isNotBlank()) "No matching folders" else "No media folders yet",
                                subtitle = "Link any device or SD card folder with Storage Access Framework.",
                                actionLabel = "Add SAF Folder",
                                onAction = onPickSafFolder
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(uiState.folders, key = { it.folderKey }) { folder ->
                                    FolderGroupCard(
                                        folder = folder,
                                        isLocked = false,
                                        onClick = {
                                            if (!folder.isSafUnavailable) {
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

                    uiState.selectedTab == HomeTab.AUDIO -> {
                        if (!uiState.permissionStatus.canReadAudio && uiState.audios.isEmpty()) {
                            EmptyLibraryView(
                                icon = Icons.Rounded.AudioFile,
                                title = "Audio access not granted",
                                subtitle = "Grant audio permission or add a SAF folder to list local audio files.",
                                actionLabel = "Grant Audio Access",
                                onAction = onRequestMediaPermissions
                            )
                        } else if (uiState.audios.isEmpty()) {
                            EmptyLibraryView(
                                icon = Icons.Rounded.AudioFile,
                                title = if (uiState.searchQuery.isNotBlank()) "No matching audio" else "No audio files found",
                                subtitle = "Audio files from MediaStore or linked SAF folders will appear here.",
                                actionLabel = "Add SAF Folder",
                                onAction = onPickSafFolder
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(uiState.audios, key = { it.id }) { audio ->
                                    val entry = MediaEntry.Audio(audio)
                                    AudioItemCard(
                                        audio = audio,
                                        onClick = {
                                            PlaybackMedia.fromAudios(uiState.audios, audio.id)
                                                ?.let(onPlayMedia)
                                        },
                                        onRename = { renameTarget = entry },
                                        onDelete = {
                                            handleDeleteTrigger(
                                                entry = entry,
                                                onRequireInAppConfirm = { deleteConfirmTarget = it },
                                                onDirectDelete = onDeleteConfirmed
                                            )
                                        },
                                        onHide = { onHideRequested(entry) },
                                        onShowInfo = { infoTarget = entry }
                                    )
                                }
                            }
                        }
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
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Delete file?") },
            text = {
                Text(
                    "\"${target.displayName}\" will be permanently deleted from storage.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmTarget = null
                        onDeleteConfirmed(target)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Delete")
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

    if (showAppSettingsSheet) {
        AppSettingsBottomSheet(
            uiState = uiState,
            onDismiss = { showAppSettingsSheet = false },
            onAutoPipOnExitToggled = onAutoPipOnExitToggled,
            onAutoResumeToggled = onAutoResumeToggled,
            onShowContinueWatchingToggled = onShowContinueWatchingToggled,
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
                        text = summary?.vaultPath ?: "Android/media/com.ovsplay.app/.vault",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                    Text(
                        text = "Files indexed: $fileCount • Total size: $totalSizeText",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Files are stored with random UUID names and a .nomedia marker so Gallery and other apps cannot index them. Choose \"Keep app data\" if uninstalling so your .vault folder stays intact.",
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
                    "Files in Private Vault are stored inside Android/media/com.ovsplay.app/.vault/ with random UUID names and .nomedia so Gallery cannot see them. Keep app data if uninstalling to retain your vault.",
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

    if (showPrivateVaultAuthGate) {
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

    if (showForgotPinResetScreen) {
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

    if (showVaultChangePin) {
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

    pendingPinSetupAction?.let { action ->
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
    onOpenAbout: () -> Unit
) {
    DropdownMenu(
        expanded = showOverflowMenu,
        onDismissRequest = onDismissOverflow,
        containerColor = Color(0xFF16161B)
    ) {
        DropdownMenuItem(
            text = { Text("Add Folder") },
            leadingIcon = {
                Icon(Icons.Rounded.Add, contentDescription = null)
            },
            onClick = onAddFolder
        )
        DropdownMenuItem(
            text = { Text("Sort (${uiState.sortConfig.field.label})") },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null)
            },
            onClick = onOpenSort
        )
        DropdownMenuItem(
            text = { Text("Refresh Library") },
            leadingIcon = {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
            },
            onClick = onRefreshLibrary
        )
        DropdownMenuItem(
            text = { Text("Hidden Media (${uiState.hiddenCount})") },
            leadingIcon = {
                Icon(Icons.Rounded.Visibility, contentDescription = null)
            },
            onClick = onOpenHiddenMedia
        )
        DropdownMenuItem(
            text = { Text("Private Folder") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            onClick = onOpenPrivateFolder
        )
        DropdownMenuItem(
            text = { Text("App Settings") },
            leadingIcon = {
                Icon(Icons.Rounded.Settings, contentDescription = null)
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
                Image(
                    painter = painterResource(id = R.drawable.ovsplay_logo),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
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
private fun UnderlineLibraryTabBar(
    selectedTab: HomeTab,
    videoCount: Int,
    folderCount: Int,
    audioCount: Int,
    onTabSelected: (HomeTab) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HomeTab.entries.forEach { tab ->
                val isSelected = selectedTab == tab
                val count = when (tab) {
                    HomeTab.VIDEOS -> videoCount
                    HomeTab.FOLDERS -> folderCount
                    HomeTab.AUDIO -> audioCount
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onTabSelected(tab) }
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${tab.label} ($count)",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) Color.White else Color(0xFF888892),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.56f)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                            )
                    )
                }
            }
        }
        HorizontalDivider(color = Color(0xFF1A1A1E))
    }
}

@Composable
private fun SearchBarField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF121212)
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            placeholder = {
                Text(
                    text = "Search library...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF888890)
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = Color(0xFF888890),
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = Color(0xFFA0A0A0),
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

@Composable
private fun ContinueWatchingStrip(
    items: List<ContinueWatchingItem>,
    onItemClick: (ContinueWatchingItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        Text(
            text = "Continue Watching",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { "cw_${it.video.id}" }) { cwItem ->
                ContinueWatchingCard(
                    item = cwItem,
                    onClick = { onItemClick(cwItem) }
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    item: ContinueWatchingItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .width(160.dp)
            .height(96.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF121212)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(item.video.contentUri)
                    .crossfade(true)
                    .build(),
                contentDescription = item.video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${formatRemainingTime(item.remainingMs)} left",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
            Text(
                text = item.video.title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, bottom = 7.dp)
            )
            LinearProgressIndicator(
                progress = { item.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.20f)
            )
        }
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
    onClose: () -> Unit
) {
    val context = LocalContext.current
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
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onExpand),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF121212),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF242424))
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
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1C1C20)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (media.isAudioOnly) {
                            Icon(
                                imageVector = Icons.Rounded.AudioFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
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

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = media.title,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${formatDuration(engineState.positionMs)} / ${formatDuration(totalDuration)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA0A0A0),
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close mini-player",
                            tint = Color(0xFFA0A0A0)
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color(0xFF242424)
                )
            }
        }
    }
}

@Composable
private fun PrivateVaultContent(
    uiState: HomeUiState,
    onPrivateFolderClicked: (String) -> Unit,
    onUnlockFolderFromPrivate: (String, String) -> Unit,
    onUnlockVideoFromPrivate: (VideoItem) -> Unit,
    onPlayMedia: (PlaybackMedia) -> Unit,
    onRename: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit,
    onHide: (MediaEntry) -> Unit,
    onShowInfo: (MediaEntry) -> Unit
) {
    val activeVaultFolder = uiState.privateVaultFolder
    if (activeVaultFolder != null) {
        if (activeVaultFolder.videos.isEmpty() && activeVaultFolder.audios.isEmpty()) {
            EmptyLibraryView(
                icon = Icons.Rounded.Folder,
                title = "Folder is empty",
                subtitle = "No private media files in ${activeVaultFolder.name}.",
                actionLabel = "Unlock",
                onAction = {
                    onUnlockFolderFromPrivate(activeVaultFolder.folderKey, activeVaultFolder.name)
                }
            )
            return
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(activeVaultFolder.videos, key = { it.id }) { video ->
                val entry = MediaEntry.Video(video)
                VideoItemCard(
                    video = video,
                    onClick = {
                        PlaybackMedia.fromFolder(activeVaultFolder, entry.id, isPrivate = true)
                            ?.let(onPlayMedia)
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
                    onClick = {
                        PlaybackMedia.fromFolder(activeVaultFolder, entry.id, isPrivate = true)
                            ?.let(onPlayMedia)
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

    if (uiState.lockedFoldersInVault.isEmpty() && uiState.lockedVideosInVault.isEmpty()) {
        EmptyLibraryView(
            icon = Icons.Rounded.Lock,
            title = "Private Folder is empty",
            subtitle = "Use \"Move to Private\" on any folder or video to hide it here.",
            actionLabel = null,
            onAction = {}
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                FolderGroupCard(
                    folder = folder,
                    isLocked = false,
                    onClick = { onPrivateFolderClicked(folder.folderKey) },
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
                    onClick = {
                        PlaybackMedia.fromVideos(uiState.lockedVideosInVault, video.id, isPrivate = true)
                            ?.let(onPlayMedia)
                    },
                    onRename = { onRename(entry) },
                    onDelete = { onDelete(entry) },
                    onHide = { onHide(entry) },
                    onShowInfo = { onShowInfo(entry) },
                    onUnlockFromPrivate = { onUnlockVideoFromPrivate(video) }
                )
            }
        }
    }
}

@Composable
private fun VideoItemCard(
    video: VideoItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowInfo: () -> Unit,
    onMoveToPrivate: (() -> Unit)? = null,
    onUnlockFromPrivate: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = Color(0xFF121212),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(118.dp)
                    .height(66.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1A1A1E)),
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
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.80f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = formatDuration(video.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))

                val dateLabel = formatShortDate(video.dateModifiedSec)
                val resTag = formatResolutionTag(video.width, video.height)
                val sizeLabel = Formatter.formatShortFileSize(context, video.sizeBytes)
                val metaText = listOfNotNull(dateLabel, resTag, sizeLabel).joinToString(" • ")

                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFA0A0A0),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )

                if (video.duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LikelyDuplicateBadge()
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Actions for ${video.displayName}",
                        tint = Color(0xFFA0A0A0)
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
                    onUnlockFromPrivate = onUnlockFromPrivate
                )
            }
        }
    }
}

private fun formatResolutionTag(width: Int, height: Int): String? {
    val shortSide = minOf(width, height).takeIf { it > 0 } ?: return null
    return when {
        shortSide >= 2160 -> "4K"
        shortSide >= 1440 -> "1440p"
        shortSide >= 1080 -> "1080p"
        shortSide >= 720 -> "720p"
        else -> "${shortSide}p"
    }
}

private fun formatShortDate(epochSec: Long): String? {
    if (epochSec <= 0L) return null
    return runCatching { DateFormat.format("MMM d", Date(epochSec * 1000L)).toString() }.getOrNull()
}

@Composable
private fun VideoGridItemCard(
    video: VideoItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowInfo: () -> Unit,
    onMoveToPrivate: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF121212)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color(0xFF1A1A1E))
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
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.80f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = formatDuration(video.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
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
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    val resTag = formatResolutionTag(video.width, video.height)
                    val sizeLabel = Formatter.formatShortFileSize(context, video.sizeBytes)
                    Text(
                        text = listOfNotNull(resTag, sizeLabel).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFA0A0A0),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Actions",
                            tint = Color(0xFFA0A0A0),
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
                        onMoveToPrivate = onMoveToPrivate
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppSettingsBottomSheet(
    uiState: HomeUiState,
    onDismiss: () -> Unit,
    onAutoPipOnExitToggled: (Boolean) -> Unit,
    onAutoResumeToggled: (Boolean) -> Unit,
    onShowContinueWatchingToggled: (Boolean) -> Unit,
    onWhereAreVaultFiles: () -> Unit,
    onRebuildVaultIndex: () -> Unit,
    onOpenAbout: () -> Unit,
    onManagePermissions: () -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF121212)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "App Settings",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White
            )
            HorizontalDivider(color = Color(0xFF242424))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto floating window on exit", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = uiState.autoPipOnExit, onCheckedChange = onAutoPipOnExitToggled)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Resume playback automatically", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = uiState.resumePlaybackAutomatically, onCheckedChange = onAutoResumeToggled)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show Continue Watching", color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = uiState.showContinueWatching, onCheckedChange = onShowContinueWatchingToggled)
            }

            HorizontalDivider(color = Color(0xFF242424))
            Text(
                text = "VAULT",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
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

            HorizontalDivider(color = Color(0xFF242424))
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

@Composable
private fun AudioItemCard(
    audio: AudioItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowInfo: () -> Unit
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = Color(0xFF121212),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AudioFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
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
                val artistPart = audio.artist?.let { "$it • " } ?: ""
                val sizeLabel = Formatter.formatShortFileSize(context, audio.sizeBytes)
                Text(
                    text = "$artistPart${formatDuration(audio.durationMs)} • $sizeLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )

                if (audio.duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LikelyDuplicateBadge()
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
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

@Composable
private fun FolderGroupCard(
    folder: FolderGroup,
    isLocked: Boolean = false,
    onClick: () -> Unit,
    onRemoveSaf: (() -> Unit)?,
    onLockToPrivate: (() -> Unit)? = null,
    onUnlockFromPrivate: (() -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !folder.isSafUnavailable, onClick = onClick),
        color = Color(0xFF121212),
        shape = RoundedCornerShape(16.dp),
        border = if (folder.isSafUnavailable) {
            androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
            )
        } else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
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
                        folder.isSafUnavailable -> Icons.Rounded.FolderOff
                        isLocked -> Icons.Rounded.Lock
                        else -> Icons.Rounded.Folder
                    },
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = if (folder.isSafUnavailable) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (folder.origin == MediaOrigin.SAF_TREE) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF1E1E24)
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
                    color = if (isLocked) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color(0xFF1D1D22)
                ) {
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLocked) MaterialTheme.colorScheme.primary else Color(0xFFA8A8B2),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (onLockToPrivate != null || onUnlockFromPrivate != null || onRemoveSaf != null) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Folder actions",
                            tint = Color(0xFFA0A0A0),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = Color(0xFF16161B)
                    ) {
                        onLockToPrivate?.let { lockAction ->
                            DropdownMenuItem(
                                text = { Text("Move to Private") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Lock,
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
                                        Icons.Rounded.Lock,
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
                                        Icons.Rounded.Close,
                                        contentDescription = null,
                                        tint = if (folder.isSafUnavailable) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            Color(0xFFA0A0A0)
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
    onMediaClick: (MediaEntry) -> Unit,
    onRename: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit,
    onHide: (MediaEntry) -> Unit,
    onShowInfo: (MediaEntry) -> Unit,
    onMoveVideoToPrivate: ((MediaEntry) -> Unit)? = null
) {
    if (folder.videos.isEmpty() && folder.audios.isEmpty()) {
        EmptyLibraryView(
            icon = Icons.Rounded.Folder,
            title = "Folder is empty",
            subtitle = "No matching media files in ${folder.name}.",
            actionLabel = null,
            onAction = {}
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(folder.videos, key = { it.id }) { video ->
            val entry = MediaEntry.Video(video)
            VideoItemCard(
                video = video,
                onClick = { onMediaClick(entry) },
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
                onClick = { onMediaClick(entry) },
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
    val badgeColor = Color(0xFFFFB300)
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
    onUnlockFromPrivate: (() -> Unit)? = null
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        onMoveToPrivate?.let { moveAction ->
            DropdownMenuItem(
                text = { Text("Move to Private") },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Lock,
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
                        Icons.Rounded.Lock,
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
        if (onUnlockFromPrivate == null) {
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
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                onClick = {
                    onDismiss()
                    onDelete()
                }
            )
            DropdownMenuItem(
                text = { Text("Hide from app") },
                leadingIcon = {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null)
                },
                onClick = {
                    onDismiss()
                    onHide()
                }
            )
            DropdownMenuItem(
                text = { Text("File Info") },
                leadingIcon = {
                    Icon(Icons.Rounded.Info, contentDescription = null)
                },
                onClick = {
                    onDismiss()
                    onShowInfo()
                }
            )
        } else {
            DropdownMenuItem(
                text = { Text("File Info") },
                leadingIcon = {
                    Icon(Icons.Rounded.Info, contentDescription = null)
                },
                onClick = {
                    onDismiss()
                    onShowInfo()
                }
            )
        }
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
    var selectedUris by remember(hiddenEntries) {
        val validUris = hiddenEntries.mapTo(HashSet()) { it.contentUri.toString() }
        mutableStateOf(emptySet<String>().intersect(validUris))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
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
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedUris = if (isChecked) {
                                        selectedUris - uriString
                                    } else {
                                        selectedUris + uriString
                                    }
                                },
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                width = 1.dp,
                                color = if (isChecked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                }
                            )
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
                                        Icons.Rounded.VideoLibrary
                                    } else {
                                        Icons.Rounded.AudioFile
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
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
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
                        imageVector = Icons.Rounded.Lock,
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
