package com.ovsplay.app

import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ovsplay.app.core.permissions.MediaPermissionHelper
import com.ovsplay.app.core.permissions.MediaPermissionState
import com.ovsplay.app.core.preferences.UserSettings
import com.ovsplay.app.playback.debug.PlaybackDiagnosticLog
import com.ovsplay.app.playback.engine.PlaybackStatus
import com.ovsplay.app.ui.screens.home.HomeScreen
import com.ovsplay.app.ui.screens.home.HomeViewModel
import com.ovsplay.app.ui.screens.player.AudioPlayerScreen
import com.ovsplay.app.ui.screens.player.PlayerScreen
import com.ovsplay.app.ui.screens.player.PlayerViewModel
import com.ovsplay.app.ui.screens.settings.AboutScreen
import com.ovsplay.app.ui.screens.settings.AppUpdateDialog
import com.ovsplay.app.ui.theme.OVSPlayTheme
import kotlinx.coroutines.launch

private object AppRoutes {
    const val HOME = "home"
    const val PLAYER = "player"
    const val AUDIO_PLAYER = "audio_player"
    const val ABOUT = "about"
}

private const val ACTION_PIP_REWIND = "com.ovsplay.app.PIP_REWIND"
private const val ACTION_PIP_PLAY_PAUSE = "com.ovsplay.app.PIP_PLAY_PAUSE"
private const val ACTION_PIP_FORWARD = "com.ovsplay.app.PIP_FORWARD"

class MainActivity : FragmentActivity() {

    private val app: OVSPlayApplication
        get() = application as OVSPlayApplication

    private val homeViewModel: HomeViewModel by viewModels {
        HomeViewModel.provideFactory(
            mediaRepository = app.mediaRepository,
            preferencesRepository = app.preferencesRepository,
            appLockManager = app.appLockManager,
            updateManager = app.updateManager,
            privateVaultStorage = app.privateVaultStorage
        )
    }

    private val playerViewModel: PlayerViewModel by viewModels {
        PlayerViewModel.provideFactory(app.playbackRepository, app.preferencesRepository)
    }

    private var hasAutoPromptedPermissions = false

    @Volatile
    private var isPlayerRouteVisible = false

    @Volatile
    private var hasReportedFullyDrawn = false

    @Volatile
    private var stealthPopToHomeAction: (() -> Unit)? = null

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_REWIND -> playerViewModel.onSkipBySeconds(-10)
                ACTION_PIP_PLAY_PAUSE -> playerViewModel.onPlayPauseClicked()
                ACTION_PIP_FORWARD -> playerViewModel.onSkipBySeconds(10)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycle.addObserver(app.mediaRepository)

        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_REWIND)
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_FORWARD)
        }
        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        // Defer non-critical update check past first-frame rendering.
        lifecycleScope.launch {
            kotlinx.coroutines.delay(1_500L)
            app.updateManager.checkSilentlyOnLaunch()
        }

        if (savedInstanceState != null) {
            lifecycleScope.launch {
                app.playbackRepository.restoreSnapshotAfterProcessDeathIfNeeded()
            }
        }

        setContent {
            val view = LocalView.current
            val settings by app.preferencesRepository.settingsFlow.collectAsState(
                initial = UserSettings()
            )

            val homeUiState by homeViewModel.uiState.collectAsState()
            val playerUiState by playerViewModel.uiState.collectAsState()
            val frozenFrameOverlay by playerViewModel.frozenFrameOverlay.collectAsState()
            val updateState by app.updateManager.state.collectAsState()
            var isHomeVaultUiVisible by remember { mutableStateOf(false) }

            val navController = rememberNavController()
            val backStackEntry by navController.currentBackStackEntryAsState()
            isPlayerRouteVisible = backStackEntry?.destination?.route == AppRoutes.PLAYER

            val isPrivateMediaActive = (isPlayerRouteVisible || playerUiState.isMinimized) &&
                playerUiState.media != null &&
                (playerUiState.isCurrentMediaPrivate ||
                    playerUiState.media?.isPrivate == true ||
                    homeViewModel.isMediaUriInPrivateVault(playerUiState.media?.uri?.toString()))
            val shouldSecureWindow = isHomeVaultUiVisible || isPrivateMediaActive

            LaunchedEffect(shouldSecureWindow) {
                syncWindowSecureFlag(shouldSecureWindow)
            }

            DisposableEffect(Unit) {
                if (!hasReportedFullyDrawn) {
                    view.post {
                        if (!hasReportedFullyDrawn) {
                            hasReportedFullyDrawn = true
                            runCatching { reportFullyDrawn() }
                            val elapsedMs = (SystemClock.elapsedRealtime() - app.appCreateStartElapsedMs)
                                .coerceAtLeast(0L)
                            Log.i("OVSPlayPerf", "Cold start App.onCreate -> first frame: ${elapsedMs}ms")
                            PlaybackDiagnosticLog.record("PERF", "Cold start App.onCreate -> first frame in ${elapsedMs}ms")
                        }
                    }
                }
                onDispose { }
            }

            DisposableEffect(navController) {
                stealthPopToHomeAction = {
                    navController.popBackStack(AppRoutes.HOME, inclusive = false)
                }
                onDispose { stealthPopToHomeAction = null }
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                homeViewModel.onPermissionsResult()
            }

            val intentSenderLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                homeViewModel.onConsentResult(result.resultCode)
            }

            val safTreeLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                homeViewModel.onSafFolderPicked(uri)
            }

            val subtitlePickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                playerViewModel.onExternalSubtitlePicked(uri)
            }

            LaunchedEffect(Unit) {
                if (!hasAutoPromptedPermissions &&
                    MediaPermissionHelper.getPermissionStatus(this@MainActivity).state ==
                    MediaPermissionState.DENIED
                ) {
                    hasAutoPromptedPermissions = true
                    permissionLauncher.launch(MediaPermissionHelper.requiredMediaPermissions())
                }
            }

            LaunchedEffect(
                playerUiState.isInPictureInPictureMode,
                playerUiState.isCurrentMediaPrivate,
                playerUiState.engineState.status,
                playerUiState.engineState.videoWidth,
                playerUiState.engineState.videoHeight,
                playerUiState.media?.uri
            ) {
                val isPrivate = playerUiState.isCurrentMediaPrivate ||
                    playerUiState.media?.isPrivate == true ||
                    homeViewModel.isMediaUriInPrivateVault(playerUiState.media?.uri?.toString())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !isPrivate &&
                    (playerUiState.isInPictureInPictureMode || isPlayerRouteVisible)
                ) {
                    runCatching { setPictureInPictureParams(buildPipParams()) }
                }
            }

            OVSPlayTheme(
                themeMode = settings.themeMode,
                accentColorHex = settings.accentColorHex
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = AppRoutes.HOME
                    ) {
                        composable(AppRoutes.HOME) {
                            HomeScreen(
                                uiState = homeUiState,
                                events = homeViewModel.events,
                                onTabSelected = homeViewModel::onTabSelected,
                                onToggleViewMode = homeViewModel::onToggleViewMode,
                                onAutoPipOnExitToggled = homeViewModel::onAutoPipOnExitToggled,
                                onShowContinueWatchingToggled = homeViewModel::onShowContinueWatchingToggled,
                                onAutoResumeToggled = homeViewModel::onAutoResumeToggled,
                                onSavePrivatePin = homeViewModel::onSavePrivatePin,
                                onAcknowledgeVaultWarning = homeViewModel::onAcknowledgeVaultWarning,
                                onResetPinAfterDeviceAuth = homeViewModel::onResetPinAfterDeviceAuth,
                                onVerifyPin = homeViewModel::verifyPin,
                                onBiometricLockToggled = homeViewModel::onBiometricLockToggled,
                                onEnterPrivateVault = homeViewModel::onEnterPrivateVault,
                                onExitPrivateVault = homeViewModel::onExitPrivateVault,
                                onLoadVaultStorageSummary = homeViewModel::onLoadVaultStorageSummary,
                                onRebuildVaultIndex = homeViewModel::onRebuildVaultIndex,
                                onPrivateFolderClicked = homeViewModel::onPrivateFolderClicked,
                                onBackFromPrivateFolder = homeViewModel::onBackFromPrivateFolder,
                                onLockFolderToPrivate = homeViewModel::onLockFolderToPrivate,
                                onUnlockFolderFromPrivate = homeViewModel::onUnlockFolderFromPrivate,
                                onLockMediaToPrivate = homeViewModel::onLockMediaToPrivate,
                                onUnlockVideoFromPrivate = homeViewModel::onUnlockVideoFromPrivate,
                                onOpenAbout = {
                                    navController.navigate(AppRoutes.ABOUT) {
                                        launchSingleTop = true
                                    }
                                },
                                onSearchQueryChanged = homeViewModel::onSearchQueryChanged,
                                onSortFieldSelected = homeViewModel::onSortFieldSelected,
                                onToggleSortDirection = homeViewModel::onToggleSortDirection,
                                onFolderClicked = homeViewModel::onFolderClicked,
                                onBackFromFolder = homeViewModel::onBackFromFolder,
                                onRequestMediaPermissions = {
                                    permissionLauncher.launch(MediaPermissionHelper.requiredMediaPermissions())
                                },
                                onManageSelectedMedia = {
                                    permissionLauncher.launch(MediaPermissionHelper.manageSelectedMediaPermissions())
                                },
                                onOpenAppSettings = {
                                    runCatching {
                                        startActivity(MediaPermissionHelper.createAppSettingsIntent(this@MainActivity))
                                    }
                                },
                                onPickSafFolder = {
                                    runCatching { safTreeLauncher.launch(null) }
                                },
                                onRemoveSafFolder = homeViewModel::onRemoveSafFolder,
                                onRefreshRequested = homeViewModel::onRefreshRequested,
                                onPlayMedia = { playbackMedia ->
                                    app.playbackRepository.openMediaAsync(playbackMedia)
                                    val route = if (playbackMedia.isAudioOnly) {
                                        AppRoutes.AUDIO_PLAYER
                                    } else {
                                        AppRoutes.PLAYER
                                    }
                                    navController.navigate(route) {
                                        launchSingleTop = true
                                    }
                                },
                                buildRenamedPreview = homeViewModel::buildRenamedPreview,
                                onRenameConfirmed = homeViewModel::onRenameRequested,
                                onDeleteConfirmed = homeViewModel::onDeleteRequested,
                                onHideRequested = homeViewModel::onHideRequested,
                                onUndoHide = homeViewModel::onUndoHide,
                                onUnhideSelected = homeViewModel::onUnhideSelected,
                                onUnhideAll = homeViewModel::onUnhideAll,
                                onLaunchIntentSender = { intentSender ->
                                    runCatching {
                                        intentSenderLauncher.launch(
                                            IntentSenderRequest.Builder(intentSender).build()
                                        )
                                    }
                                },
                                onPrivateUiVisibilityChanged = { visible ->
                                    isHomeVaultUiVisible = visible
                                    syncWindowSecureFlag(visible || isPrivatePlaybackActive())
                                },
                                miniPlayerMedia = playerUiState.media,
                                miniPlayerEngineState = playerUiState.engineState,
                                onExpandMiniPlayer = {
                                    val targetRoute = if (playerUiState.media?.isAudioOnly == true) {
                                        AppRoutes.AUDIO_PLAYER
                                    } else {
                                        AppRoutes.PLAYER
                                    }
                                    playerViewModel.onExpandFromMiniPlayer()
                                    navController.navigate(targetRoute) {
                                        launchSingleTop = true
                                    }
                                },
                                onToggleMiniPlayerPlayPause = playerViewModel::onPlayPauseClicked,
                                onCloseMiniPlayer = playerViewModel::onExitPlayer
                            )
                        }

                        composable(AppRoutes.PLAYER) {
                            PlayerScreen(
                                uiState = playerUiState,
                                frozenFrameOverlay = frozenFrameOverlay,
                                events = playerViewModel.events,
                                onPlayPauseClicked = playerViewModel::onPlayPauseClicked,
                                onSeekTo = playerViewModel::onSeekTo,
                                onJumpToTime = playerViewModel::onJumpToTime,
                                onScrubTo = playerViewModel::onScrubTo,
                                onDoubleTapSkip = playerViewModel::onDoubleTapSkip,
                                onStartHold2x = playerViewModel::onStartHold2x,
                                onStopHold2x = playerViewModel::onStopHold2x,
                                onNextClicked = playerViewModel::onNextClicked,
                                onPreviousClicked = playerViewModel::onPreviousClicked,
                                onPlayQueueIndex = playerViewModel::onPlayQueueIndex,
                                onRetryClicked = playerViewModel::onRetryClicked,
                                onRetryWithSoftwareDecoder = playerViewModel::onRetryWithSoftwareDecoder,
                                onSwitchDecoderMode = playerViewModel::onSwitchDecoderMode,
                                onSwitchDecoderForFile = playerViewModel::onSwitchDecoderForFile,
                                onSpeedSelected = playerViewModel::onSpeedSelected,
                                onToggleMute = playerViewModel::onToggleMute,
                                onSoftwareVolumeBoostChanged = playerViewModel::onSoftwareVolumeBoostChanged,
                                onBluetoothAutoSyncToggled = playerViewModel::onBluetoothAutoSyncToggled,
                                onBluetoothDelayChanged = playerViewModel::onBluetoothDelayChanged,
                                onSoundProfileSelected = playerViewModel::onSoundProfileSelected,
                                onAudioChannelModeSelected = playerViewModel::onAudioChannelModeSelected,
                                onSoundEqualizerBandChanged = playerViewModel::onSoundEqualizerBandChanged,
                                onSoundPreampChanged = playerViewModel::onSoundPreampChanged,
                                onResetSoundSettings = playerViewModel::onResetSoundSettings,
                                onAspectRatioSelected = playerViewModel::onAspectRatioSelected,
                                onCycleAspectRatio = playerViewModel::onCycleAspectRatio,
                                onPicturePresetSelected = playerViewModel::onPicturePresetSelected,
                                onPictureAdjustmentsChanged = playerViewModel::onPictureAdjustmentsChanged,
                                onResetPictureSettings = playerViewModel::onResetPictureSettings,
                                onAudioTrackSelected = playerViewModel::onAudioTrackSelected,
                                onSubtitlesMasterToggled = playerViewModel::onSubtitlesMasterToggled,
                                onSubtitleTrackSelected = playerViewModel::onSubtitleTrackSelected,
                                onPickExternalSubtitle = {
                                    runCatching {
                                        subtitlePickerLauncher.launch(arrayOf("*/*"))
                                    }
                                },
                                onSubtitleSizeSelected = playerViewModel::onSubtitleSizeSelected,
                                onSubtitleColorSelected = playerViewModel::onSubtitleColorSelected,
                                onAudioDelayChanged = playerViewModel::onAudioDelayChanged,
                                onAudioDelayReset = playerViewModel::onAudioDelayReset,
                                onSubtitleDelayChanged = playerViewModel::onSubtitleDelayChanged,
                                onSubtitleDelayReset = playerViewModel::onSubtitleDelayReset,
                                onCaptureScreenshot = playerViewModel::onCaptureScreenshot,
                                onSleepTimerSelected = playerViewModel::onSleepTimerSelected,
                                onCustomSleepTimerSelected = playerViewModel::onCustomSleepTimerSelected,
                                onCycleAbRepeat = playerViewModel::onCycleAbRepeat,
                                onClearAbRepeat = playerViewModel::onClearAbRepeat,
                                onToggleAudioOnlyMode = playerViewModel::onToggleAudioOnlyMode,
                                onAutoPipOnExitToggled = playerViewModel::onAutoPipOnExitToggled,
                                onAutoRotateToggled = playerViewModel::onAutoRotateToggled,
                                onQuickRotate = playerViewModel::onQuickRotate,
                                onToggleFullscreen = playerViewModel::onToggleFullscreen,
                                onEnterPipMode = ::enterPipMode,
                                onLockControls = playerViewModel::onLockControls,
                                onUnlockControls = playerViewModel::onUnlockControls,
                                onToggleLockOverlay = playerViewModel::onToggleLockOverlay,
                                onHideLockOverlay = playerViewModel::onHideLockOverlay,
                                onDoubleTapSeekSecondsSelected = playerViewModel::onDoubleTapSeekSecondsSelected,
                                onLiveScrubToggled = playerViewModel::onLiveScrubToggled,
                                onResumeAfterReturnToggled = playerViewModel::onResumeAfterReturnToggled,
                                onBrightnessGestureToggled = playerViewModel::onBrightnessGestureToggled,
                                onVolumeGestureToggled = playerViewModel::onVolumeGestureToggled,
                                onHorizontalSeekGestureToggled = playerViewModel::onHorizontalSeekGestureToggled,
                                onAutoResumeToggled = playerViewModel::onAutoResumeToggled,
                                onAcceptResumePrompt = playerViewModel::onAcceptResumePrompt,
                                onDismissResumePrompt = playerViewModel::onDismissResumePrompt,
                                onResumeFromBeginning = playerViewModel::onResumeFromBeginning,
                                onToggleControls = playerViewModel::onToggleControls,
                                onHideControls = playerViewModel::onHideControls,
                                onOpenPanel = playerViewModel::onOpenPanel,
                                onDismissPanel = playerViewModel::onDismissPanel,
                                onRegisterSurfaceView = playerViewModel::onRegisterSurfaceView,
                                onUnregisterSurfaceView = playerViewModel::onUnregisterSurfaceView,
                                onSurfaceViewCreated = playerViewModel::onSurfaceViewCreated,
                                onSurfaceViewChanged = playerViewModel::onSurfaceViewChanged,
                                onSurfaceViewDestroyed = playerViewModel::onSurfaceViewDestroyed,
                                onSyncSurfaceSizeAndAspect = playerViewModel::syncSurfaceSizeAndAspect,
                                onMinimize = {
                                    playerViewModel.onMinimizePlayer()
                                    navController.popBackStack()
                                },
                                onCloseSession = {
                                    playerViewModel.onExitPlayer()
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable(AppRoutes.AUDIO_PLAYER) {
                            AudioPlayerScreen(
                                uiState = playerUiState,
                                onPlayPauseClicked = playerViewModel::onPlayPauseClicked,
                                onSeekTo = playerViewModel::onSeekTo,
                                onScrubTo = playerViewModel::onScrubTo,
                                onPreviousClicked = playerViewModel::onPreviousClicked,
                                onNextClicked = playerViewModel::onNextClicked,
                                onToggleShuffle = playerViewModel::onToggleShuffle,
                                onCycleRepeatMode = playerViewModel::onCycleRepeatMode,
                                onSpeedSelected = playerViewModel::onSpeedSelected,
                                onToggleMute = playerViewModel::onToggleMute,
                                onSoftwareVolumeBoostChanged = playerViewModel::onSoftwareVolumeBoostChanged,
                                onSleepTimerSelected = playerViewModel::onSleepTimerSelected,
                                onCustomSleepTimerSelected = playerViewModel::onCustomSleepTimerSelected,
                                onBluetoothAutoSyncToggled = playerViewModel::onBluetoothAutoSyncToggled,
                                onBluetoothDelayChanged = playerViewModel::onBluetoothDelayChanged,
                                onSoundProfileSelected = playerViewModel::onSoundProfileSelected,
                                onAudioChannelModeSelected = playerViewModel::onAudioChannelModeSelected,
                                onSoundEqualizerBandChanged = playerViewModel::onSoundEqualizerBandChanged,
                                onSoundPreampChanged = playerViewModel::onSoundPreampChanged,
                                onResetSoundSettings = playerViewModel::onResetSoundSettings,
                                onPlayQueueIndex = playerViewModel::onPlayQueueIndex,
                                onMinimize = {
                                    playerViewModel.onMinimizePlayer()
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable(AppRoutes.ABOUT) {
                            AboutScreen(
                                updateState = updateState,
                                useTextureViewDebug = settings.useTextureViewDebug,
                                playerDebugOptionsUnlocked = settings.playerDebugOptionsUnlocked,
                                onUnlockDebugOptions = {
                                    lifecycleScope.launch {
                                        app.preferencesRepository.unlockPlayerDebugOptions()
                                    }
                                },
                                onToggleTextureViewDebug = { enabled ->
                                    lifecycleScope.launch {
                                        app.preferencesRepository.updateUseTextureViewDebug(enabled)
                                    }
                                },
                                onCopyDebugLog = {
                                    val eng = playerUiState.engineState
                                    val med = playerUiState.media
                                    val w = eng.videoWidth.takeIf { it > 0 } ?: med?.width ?: 0
                                    val h = eng.videoHeight.takeIf { it > 0 } ?: med?.height ?: 0
                                    PlaybackDiagnosticLog.dumpFormatted(
                                        surfaceMode = if (settings.useTextureViewDebug) "TextureView" else "SurfaceView",
                                        decoderMode = eng.decoderModeLabel,
                                        perFileDecoderOverride = eng.perFileDecoderOverride,
                                        containerFormat = eng.containerFormat,
                                        videoCodec = eng.videoCodec,
                                        videoProfile = eng.videoProfile,
                                        videoBitDepth = eng.videoBitDepth,
                                        videoResolution = if (w > 0 && h > 0) "${w}x${h}" else null,
                                        frameRateFps = eng.frameRateFps,
                                        bitrateBps = eng.streamBitrateBps ?: med?.bitrate,
                                        audioCodec = eng.audioCodec,
                                        activeMediaTitle = med?.title
                                    )
                                },
                                onCheckForUpdates = app.updateManager::checkManually,
                                onDownloadAndInstall = app.updateManager::downloadAndInstallLatestApk,
                                onOpenReleaseUrl = app.updateManager::openReleasePageInBrowser,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    if (backStackEntry?.destination?.route == AppRoutes.HOME &&
                        !homeUiState.isPrivateVaultUnlocked &&
                        updateState.shouldShowLaunchPrompt
                    ) {
                        AppUpdateDialog(
                            updateState = updateState,
                            dismissLabel = "Later",
                            onDownloadAndInstall = app.updateManager::downloadAndInstallLatestApk,
                            onOpenReleaseUrl = app.updateManager::openReleasePageInBrowser,
                            onDismiss = app.updateManager::dismissLaunchPrompt
                        )
                    }
                }
            }
        }
    }

    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val st = playerViewModel.uiState.value
        val media = st.media ?: return
        val isPrivate = st.isCurrentMediaPrivate ||
            media.isPrivate ||
            homeViewModel.isMediaUriInPrivateVault(media.uri.toString())
        if (media.isAudioOnly || isPrivate) return
        playerViewModel.onPictureInPictureChanged(true)
        runCatching {
            enterPictureInPictureMode(buildPipParams())
        }.onFailure {
            playerViewModel.onPictureInPictureChanged(false)
        }
    }

    private fun buildPipParams(): PictureInPictureParams {
        val st = playerViewModel.uiState.value
        val rawW = st.engineState.videoWidth.takeIf { it > 0 } ?: st.media?.width?.takeIf { it > 0 } ?: 16
        val rawH = st.engineState.videoHeight.takeIf { it > 0 } ?: st.media?.height?.takeIf { it > 0 } ?: 9
        val ratio = rawW.toFloat() / rawH.toFloat().coerceAtLeast(1f)
        val aspectRatio = when {
            ratio > 2.39f -> Rational(239, 100)
            ratio < (1f / 2.39f) -> Rational(100, 239)
            else -> Rational(rawW, rawH)
        }

        val isPlaying = st.engineState.status == PlaybackStatus.PLAYING
        val actions = listOf(
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_rew),
                "Rewind 10s",
                "Rewind 10 seconds",
                PendingIntent.getBroadcast(
                    this,
                    101,
                    Intent(ACTION_PIP_REWIND).setPackage(packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            ),
            RemoteAction(
                Icon.createWithResource(
                    this,
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                ),
                if (isPlaying) "Pause" else "Play",
                if (isPlaying) "Pause playback" else "Resume playback",
                PendingIntent.getBroadcast(
                    this,
                    102,
                    Intent(ACTION_PIP_PLAY_PAUSE).setPackage(packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            ),
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_ff),
                "Forward 10s",
                "Forward 10 seconds",
                PendingIntent.getBroadcast(
                    this,
                    103,
                    Intent(ACTION_PIP_FORWARD).setPackage(packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        )

        return PictureInPictureParams.Builder()
            .setAspectRatio(aspectRatio)
            .setActions(actions)
            .build()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val st = playerViewModel.uiState.value
        val isPrivate = st.isCurrentMediaPrivate ||
            st.media?.isPrivate == true ||
            homeViewModel.isMediaUriInPrivateVault(st.media?.uri?.toString())
        val shouldEnterPip = st.autoPipOnExit &&
            !isPrivate &&
            isPlayerRouteVisible &&
            !isInPictureInPictureMode &&
            !st.isMinimized &&
            st.media != null &&
            !st.isEffectiveAudioOnly &&
            st.engineState.status == PlaybackStatus.PLAYING
        if (shouldEnterPip) {
            enterPipMode()
        }
    }

    private fun isKeyguardCurrentlyLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return km?.isKeyguardLocked == true
    }

    private fun applyDesiredOrientationBeforeLayout() {
        val st = playerViewModel.uiState.value
        val activeMedia = app.playbackRepository.currentMedia.value ?: st.media
        if (isPlayerRouteVisible && !isInPictureInPictureMode && activeMedia != null && !activeMedia.isAudioOnly) {
            val targetOrientation = playerViewModel.desiredAndroidScreenOrientation()
            if (requestedOrientation != targetOrientation) {
                requestedOrientation = targetOrientation
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val activeMedia = app.playbackRepository.currentMedia.value
        val isPrivatePlayback = activeMedia?.isPrivate == true ||
            homeViewModel.isMediaUriInPrivateVault(activeMedia?.uri?.toString())
        val locked = isKeyguardCurrentlyLocked()
        if (activeMedia != null && !isPrivatePlayback) {
            applyDesiredOrientationBeforeLayout()
            PlaybackDiagnosticLog.record(
                "LIFECYCLE",
                "Activity.onStart (keyguardLocked=$locked, pip=$isInPictureInPictureMode)"
            )
            app.playbackRepository.onForegroundResume(isKeyguardLocked = locked)
        }
    }

    private fun syncWindowSecureFlag(secure: Boolean) {
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun isPrivatePlaybackActive(): Boolean {
        val st = playerViewModel.uiState.value
        val activeMedia = app.playbackRepository.currentMedia.value ?: st.media
        return activeMedia != null && (
            st.isCurrentMediaPrivate ||
                activeMedia.isPrivate ||
                homeViewModel.isMediaUriInPrivateVault(activeMedia.uri.toString())
            )
    }

    override fun onPause() {
        val activeMedia = app.playbackRepository.currentMedia.value
        val isPrivatePlayback = activeMedia != null && isPrivatePlaybackActive()
        val isVaultOpen = homeViewModel.uiState.value.isPrivateVaultUnlocked
        if (isPrivatePlayback || isVaultOpen) {
            syncWindowSecureFlag(true)
            app.playbackRepository.clearFrozenFrameOverlay("PrivateActivityPause")
        } else if (activeMedia != null && !isInPictureInPictureMode && !isChangingConfigurations) {
            // Capture the last rendered video frame BEFORE SurfaceView/TextureView tears down on onStop.
            app.playbackRepository.captureFrameSnapshot("Activity.onPause", allowThumbnailFallback = false)
        }
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val activeMedia = app.playbackRepository.currentMedia.value ?: return
        val isPrivatePlayback = activeMedia.isPrivate ||
            homeViewModel.isMediaUriInPrivateVault(activeMedia.uri.toString())
        if (!isPrivatePlayback && !isKeyguardCurrentlyLocked()) {
            applyDesiredOrientationBeforeLayout()
            app.playbackRepository.onKeyguardUnlocked()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (app.playbackRepository.currentMedia.value != null) {
            app.playbackRepository.syncSurfaceSizeAndAspect(
                "Activity.onConfigurationChanged(ori=${newConfig.orientation})"
            )
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        if (!isInPictureInPictureMode &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
            isPlayerRouteVisible
        ) {
            // Apply target orientation synchronously before the first post-PiP layout pass to avoid 1s portrait flash.
            val targetOrientation = playerViewModel.desiredAndroidScreenOrientation()
            if (requestedOrientation != targetOrientation) {
                requestedOrientation = targetOrientation
            }
        }
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        playerViewModel.onPictureInPictureChanged(isInPictureInPictureMode)
        PlaybackDiagnosticLog.record("PIP", "onPictureInPictureModeChanged active=$isInPictureInPictureMode state=${lifecycle.currentState}")
        if (!isInPictureInPictureMode && lifecycle.currentState == androidx.lifecycle.Lifecycle.State.CREATED) {
            playerViewModel.onExitPlayer()
            stealthPopToHomeAction?.invoke()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode && !isChangingConfigurations) {
            val st = playerViewModel.uiState.value
            val activeMedia = app.playbackRepository.currentMedia.value ?: st.media
            val isPrivatePlayback = st.isCurrentMediaPrivate ||
                activeMedia?.isPrivate == true ||
                homeViewModel.isMediaUriInPrivateVault(activeMedia?.uri?.toString())
            val wasVaultOpen = homeViewModel.uiState.value.isPrivateVaultUnlocked

            if (isPrivatePlayback) {
                syncWindowSecureFlag(true)
                app.playbackRepository.clearFrozenFrameOverlay("PrivateActivityStop")
                playerViewModel.stopAndClearSession()
                stealthPopToHomeAction?.invoke()
            } else if (activeMedia != null) {
                PlaybackDiagnosticLog.record(
                    "LIFECYCLE",
                    "Activity.onStop (pip=$isInPictureInPictureMode, changingConfig=$isChangingConfigurations)"
                )
                playerViewModel.onStopHold2x()
                val keepAudioBg = st.isEffectiveAudioOnly && app.playbackRepository.isMinimized.value
                app.playbackRepository.onBackgroundedAsync(keepAudioInBackground = keepAudioBg)
            }
            if (wasVaultOpen || isPrivatePlayback) {
                homeViewModel.onExitPrivateVault()
            } else {
                homeViewModel.onStealthBackgroundExit()
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            app.playbackRepository.stopSessionAsync()
        }
        runCatching { unregisterReceiver(pipActionReceiver) }
        lifecycle.removeObserver(app.mediaRepository)
        super.onDestroy()
    }
}
