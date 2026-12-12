package com.ovsplay.app.ui.screens.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.media.AudioManager
import android.provider.Settings
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.media3.common.text.Cue
import com.ovsplay.app.playback.engine.SubtitleAppearanceOverrides
import com.ovsplay.app.playback.engine.resolveSubtitleAppearance
import android.view.Gravity
import android.view.TextureView
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ovsplay.app.core.preferences.AudioChannelMode
import com.ovsplay.app.core.preferences.PlayerOrientationPreference
import com.ovsplay.app.core.preferences.SoundProfilePreset
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.playback.engine.CorruptionRecoveryState
import com.ovsplay.app.playback.engine.DecoderMode
import com.ovsplay.app.playback.engine.PlaybackEngineState
import com.ovsplay.app.playback.engine.PlaybackError
import com.ovsplay.app.playback.engine.PlaybackStatus
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.playback.model.PlaybackMedia
import com.ovsplay.app.playback.repository.AbRepeatState
import com.ovsplay.app.playback.repository.RepeatMode
import com.ovsplay.app.playback.repository.SleepTimerOption
import com.ovsplay.app.ui.theme.DesignPreset
import com.ovsplay.app.ui.theme.LocalDesignStyle
import com.ovsplay.app.ui.theme.OvsIcons
import com.ovsplay.app.ui.theme.PlayerControlButtonStyle
import com.ovsplay.app.ui.theme.PlayerMoreButtonStyle
import com.ovsplay.app.ui.theme.PlayerSeekbarStyle
import com.ovsplay.app.ui.theme.PlayerSeekbarThumbStyle
import com.ovsplay.app.ui.theme.SheetVisualStyle
import com.ovsplay.app.ui.theme.cardBorderFor
import com.ovsplay.app.ui.theme.cardSurfaceColorFor
import com.ovsplay.app.ui.theme.sheetBorderFor
import com.ovsplay.app.ui.theme.sheetSurfaceColorFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class ActiveDragAxis {
    NONE,
    HORIZONTAL_SEEK,
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME
}

private enum class SettingsDrawerPage(val label: String) {
    PLAYBACK("Playback"),
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
    MORE("More")
}

private data class GestureBadgeState(
    val icon: ImageVector,
    val primaryText: String,
    val secondaryText: String? = null
)

private val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    uiState: PlayerUiState,
    frozenFrameOverlay: Bitmap? = null,
    events: SharedFlow<PlayerEvent>,
    onPlayPauseClicked: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onJumpToTime: (Long) -> Unit = {},
    onScrubTo: (Long) -> Unit,
    onScrubbingChanged: (Boolean) -> Unit = {},
    onDoubleTapSkip: (Boolean) -> Long,
    onStartHold2x: () -> Unit,
    onStopHold2x: () -> Unit,
    onNextClicked: () -> Unit,
    onPreviousClicked: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRetryClicked: () -> Unit,
    onRetryWithSoftwareDecoder: () -> Unit = {},
    onSwitchDecoderMode: (DecoderMode) -> Unit = {},
    onSwitchDecoderForFile: (Boolean) -> Unit = {},
    onSpeedSelected: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onSoftwareVolumeBoostChanged: (Int) -> Unit,
    onBluetoothAutoSyncToggled: (Boolean) -> Unit,
    onBluetoothDelayChanged: (Long) -> Unit,
    onSoundProfileSelected: (SoundProfilePreset) -> Unit,
    onAudioChannelModeSelected: (AudioChannelMode) -> Unit,
    onSoundEqualizerBandChanged: (Int, Float) -> Unit,
    onSoundPreampChanged: (Float) -> Unit,
    onResetSoundSettings: () -> Unit,
    onAspectRatioSelected: (AspectRatioMode) -> Unit,
    onCycleAspectRatio: () -> Unit,
    onBackgroundPlayToggled: (Boolean) -> Unit = {},
    onAudioTrackSelected: (Int) -> Unit,
    onPickExternalAudio: () -> Unit = {},
    onRemoveExternalAudio: () -> Unit = {},
    onSubtitlesMasterToggled: (Boolean) -> Unit,
    onSubtitleTrackSelected: (Int) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onRemoveExternalSubtitle: () -> Unit = {},
    onSubtitleAppearanceChanged: (SubtitleAppearanceOverrides) -> Unit = {},
    onAudioDelayChanged: (Long) -> Unit,
    onAudioDelaySet: (Long) -> Unit = {},
    onAudioDelayReset: () -> Unit,
    onSubtitleDelayChanged: (Long) -> Unit,
    onSubtitleDelaySet: (Long) -> Unit = {},
    onSubtitleDelayReset: () -> Unit,
    onCaptureScreenshot: () -> Unit,
    onSleepTimerSelected: (SleepTimerOption) -> Unit,
    onCustomSleepTimerSelected: (Int) -> Unit,
    onCycleAbRepeat: () -> Unit,
    onClearAbRepeat: () -> Unit,
    onCycleRepeatMode: () -> Unit = {},
    onShareCurrentMedia: () -> Unit = {},
    onDeleteCurrentMedia: () -> Unit = {},
    onToggleAudioOnlyMode: () -> Unit,
    onAutoPipOnExitToggled: (Boolean) -> Unit,
    onAutoRotateToggled: (Boolean) -> Unit,
    onQuickRotate: (Boolean) -> Unit,
    onToggleFullscreen: (Boolean) -> Unit,
    onEnterPipMode: () -> Unit,
    onLockControls: () -> Unit,
    onUnlockControls: () -> Unit,
    onToggleLockOverlay: () -> Unit,
    onHideLockOverlay: () -> Unit,
    onDoubleTapSeekSecondsSelected: (Int) -> Unit,
    onLiveScrubToggled: (Boolean) -> Unit = {},
    onResumeAfterReturnToggled: (Boolean) -> Unit = {},
    onBrightnessGestureToggled: (Boolean) -> Unit,
    onVolumeGestureToggled: (Boolean) -> Unit,
    onHorizontalSeekGestureToggled: (Boolean) -> Unit,
    onAutoResumeToggled: (Boolean) -> Unit,
    onAcceptResumePrompt: () -> Unit,
    onDismissResumePrompt: () -> Unit,
    onResumeFromBeginning: () -> Unit,
    onToggleControls: () -> Unit,
    onHideControls: () -> Unit,
    onOpenPanel: (PlayerPanel) -> Unit,
    onDismissPanel: () -> Unit,
    onRegisterSurfaceView: (TextureView) -> Unit,
    onUnregisterSurfaceView: (TextureView) -> Unit,
    onSurfaceViewCreated: (TextureView, Int, Int) -> Unit,
    onSurfaceViewChanged: (TextureView, Int, Int, String) -> Unit,
    onSurfaceViewDestroyed: (TextureView) -> Unit,
    onSyncSurfaceSizeAndAspect: (String) -> Unit,
    onSkipCorruptedSection: (Long) -> Unit = {},
    onDismissCorruptedSectionDialog: () -> Unit = {},
    onMinimize: () -> Unit,
    onCloseSession: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val coroutineScope = rememberCoroutineScope()
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isInPip = uiState.isInPictureInPictureMode
    val isTheaterFullscreen = isLandscape || uiState.isFullscreen

    var transientMessage by remember { mutableStateOf<String?>(null) }
    var gestureBadge by remember { mutableStateOf<GestureBadgeState?>(null) }
    var doubleTapBadge by remember { mutableStateOf<GestureBadgeState?>(null) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isScrubbingSeekBar by remember { mutableStateOf(false) }
    var settingsInitialPage by remember { mutableStateOf(SettingsDrawerPage.PLAYBACK) }

    fun markInteraction() {
        interactionTick++
    }

    val media = uiState.media
    val engineState = uiState.engineState
    val latestState by rememberUpdatedState(uiState)

    BackHandler(enabled = !isInPip) {
        when {
            uiState.activePanel != PlayerPanel.NONE -> onDismissPanel()
            uiState.isFullscreen || isLandscape -> onToggleFullscreen(isLandscape)
            else -> onMinimize()
        }
    }

    // Restore system brightness & clear orientation override ONLY when actually leaving PlayerScreen
    DisposableEffect(Unit) {
        onDispose {
            onStopHold2x()
            context.findActivity()?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val win = act.window
                val lp = win.attributes
                if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    win.attributes = lp
                }
            }
        }
    }

    DisposableEffect(uiState.effectiveOrientation, isInPip) {
        val activity = context.findActivity()
        if (activity != null && !isInPip) {
            activity.requestedOrientation = when (uiState.effectiveOrientation) {
                PlayerOrientationPreference.LOCKED_CURRENT -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
                PlayerOrientationPreference.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                PlayerOrientationPreference.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                PlayerOrientationPreference.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
        onDispose { }
    }

    // Immersive system bars in Fullscreen/Landscape theater mode; normal bars in Portrait Half-Screen & PiP
    DisposableEffect(isTheaterFullscreen, isInPip) {
        val window = context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (isTheaterFullscreen && !isInPip) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val disposeWindow = context.findActivity()?.window
            if (disposeWindow != null) {
                WindowCompat.getInsetsController(disposeWindow, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(
        uiState.controlsVisible,
        uiState.engineState.status,
        uiState.activePanel,
        uiState.isLocked,
        uiState.isHold2xActive,
        isScrubbingSeekBar,
        interactionTick,
        isInPip
    ) {
        if (!isInPip &&
            uiState.controlsVisible &&
            uiState.engineState.status == PlaybackStatus.PLAYING &&
            uiState.activePanel == PlayerPanel.NONE &&
            !uiState.isLocked &&
            !uiState.isHold2xActive &&
            !isScrubbingSeekBar
        ) {
            delay(3_000L)
            onHideControls()
        }
    }

    LaunchedEffect(uiState.isLocked, uiState.lockOverlayVisible, interactionTick) {
        if (uiState.isLocked && uiState.lockOverlayVisible) {
            delay(3_000L)
            onHideLockOverlay()
        }
    }

    LaunchedEffect(events) {
        events.collect { event ->
            if (event is PlayerEvent.ShowMessage) {
                transientMessage = event.message
            }
        }
    }

    LaunchedEffect(doubleTapBadge) {
        if (doubleTapBadge != null) {
            delay(850L)
            doubleTapBadge = null
        }
    }

    val latestOnSeekTo by rememberUpdatedState(onSeekTo)
    val latestOnScrubbingChanged by rememberUpdatedState(onScrubbingChanged)
    val latestOnDoubleTapSkip by rememberUpdatedState(onDoubleTapSkip)
    val latestOnStartHold2x by rememberUpdatedState(onStartHold2x)
    val latestOnStopHold2x by rememberUpdatedState(onStopHold2x)
    val latestOnToggleControls by rememberUpdatedState(onToggleControls)
    val latestOnToggleLockOverlay by rememberUpdatedState(onToggleLockOverlay)
    val latestOnVolumeBoost by rememberUpdatedState(onSoftwareVolumeBoostChanged)
    val latestOnSyncSurfaceSizeAndAspect by rememberUpdatedState(onSyncSurfaceSizeAndAspect)

    LaunchedEffect(isInPip) {
        latestOnSyncSurfaceSizeAndAspect("pipState(pip=$isInPip)")
    }

    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val density = LocalDensity.current
    val verticalEdgeGuardPx = with(density) { 36.dp.toPx() }
    val horizontalEdgeGuardPx = with(density) { 24.dp.toPx() }
    val bottomControlsGuardPx = with(density) { 96.dp.toPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isTheaterFullscreen || isInPip) Color.Black else MaterialTheme.colorScheme.background)
    ) {
        val portraitVideoHeight = maxWidth * (9f / 16f)

        // Slot 0: Fixed Video Canvas (never unmounted between Portrait Half-Screen and Fullscreen/Landscape!)
        // Always keep pure Black canvas & status-bar backdrop behind video so themes never tint the video.
        val videoCanvasModifier = if (!isTheaterFullscreen && !isInPip) {
            Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black)
                .statusBarsPadding()
                .aspectRatio(16f / 9f)
        } else {
            Modifier
                .fillMaxSize()
                .background(Color.Black)
        }

        Box(
            modifier = videoCanvasModifier
                .clipToBounds()
        ) {
            val shouldKeepScreenOn = engineState.status == PlaybackStatus.PLAYING && !isInPip
            PlayerVideoTextureCanvas(
                surfaceLayoutNonce = engineState.surfaceLayoutNonce,
                shouldKeepScreenOn = shouldKeepScreenOn,
                videoWidth = engineState.videoWidth,
                videoHeight = engineState.videoHeight,
                videoPixelAspectRatio = engineState.videoPixelAspectRatio,
                aspectRatioMode = engineState.aspectRatioMode,
                onRegisterSurfaceView = onRegisterSurfaceView,
                onUnregisterSurfaceView = onUnregisterSurfaceView,
                onSurfaceViewCreated = onSurfaceViewCreated,
                onSurfaceViewChanged = { v, _, w, h -> onSurfaceViewChanged(v, w, h, "layout") },
                onSurfaceViewDestroyed = onSurfaceViewDestroyed,
                modifier = Modifier.fillMaxSize()
            )

            var cachedFreezeBitmap by remember { mutableStateOf<Bitmap?>(null) }
            if (frozenFrameOverlay != null) {
                cachedFreezeBitmap = frozenFrameOverlay
            }
            val freezeAlpha by animateFloatAsState(
                targetValue = if (frozenFrameOverlay != null && !uiState.isEffectiveAudioOnly) 1f else 0f,
                animationSpec = tween(durationMillis = 160),
                finishedListener = { finalAlpha ->
                    if (finalAlpha == 0f && frozenFrameOverlay == null) {
                        cachedFreezeBitmap = null
                    }
                },
                label = "frozenFrameAlpha"
            )
            val freezeToRender = cachedFreezeBitmap
            if (freezeToRender != null && freezeAlpha > 0.01f && !uiState.isEffectiveAudioOnly) {
                Image(
                    bitmap = freezeToRender.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alpha = freezeAlpha,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (uiState.subtitlesEnabled &&
                engineState.selectedSubtitleTrackId != null &&
                (engineState.subtitleCueObjects.isNotEmpty() || engineState.subtitleCues.isNotEmpty()) &&
                !uiState.isEffectiveAudioOnly
            ) {
                val resolvedAppearance = resolveSubtitleAppearance(uiState.subtitleStyle)
                val defaultBottom = when {
                    isInPip -> 6.dp
                    !isTheaterFullscreen -> 12.dp
                    uiState.controlsVisible -> 86.dp
                    else -> 20.dp
                }
                PlayerSubtitleOverlay(
                    cues = engineState.subtitleCueObjects,
                    fallbackLines = engineState.subtitleCues,
                    appearance = resolvedAppearance,
                    isInPip = isInPip,
                    bottomPadding = if (isInPip) defaultBottom else (resolvedAppearance.bottomMarginDp?.dp ?: defaultBottom),
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (media != null && uiState.isEffectiveAudioOnly) {
                AudioOnlyModeOverlay(
                    title = media.title,
                    artist = media.artist,
                    album = media.album,
                    isVideoRestorable = !media.isAudioOnly && engineState.isAudioOnlyMode,
                    onRestoreVideo = onToggleAudioOnlyMode,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (isInPip) {
                return@Box
            }

            // Touch Gesture Layer scoped cleanly inside the active Video Canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                markInteraction()
                                val st = latestState
                                if (st.isLocked) {
                                    latestOnToggleLockOverlay()
                                } else {
                                    latestOnToggleControls()
                                }
                            },
                            onLongPress = { },
                            onDoubleTap = { offset ->
                                val st = latestState
                                if (st.isLocked ||
                                    st.activePanel != PlayerPanel.NONE ||
                                    st.engineState.error != null
                                ) {
                                    return@detectTapGestures
                                }
                                if (offset.x < horizontalEdgeGuardPx ||
                                    offset.x > size.width - horizontalEdgeGuardPx
                                ) {
                                    return@detectTapGestures
                                }
                                markInteraction()
                                val isForward = offset.x >= size.width / 2f
                                val accumulatedDeltaSec = latestOnDoubleTapSkip(isForward)
                                doubleTapBadge = GestureBadgeState(
                                    icon = if (accumulatedDeltaSec >= 0L) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                                    primaryText = if (accumulatedDeltaSec >= 0L) "+${accumulatedDeltaSec}s" else "${accumulatedDeltaSec}s"
                                )
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val st = latestState
                            if (st.isLocked ||
                                st.activePanel != PlayerPanel.NONE ||
                                st.engineState.error != null
                            ) {
                                return@awaitEachGesture
                            }
                            if (down.position.y < verticalEdgeGuardPx ||
                                down.position.y > size.height - verticalEdgeGuardPx ||
                                down.position.x < horizontalEdgeGuardPx ||
                                down.position.x > size.width - horizontalEdgeGuardPx
                            ) {
                                return@awaitEachGesture
                            }
                            // Exclude bottom controls zone (seekbar/controls) when controls are visible
                            if (st.controlsVisible && down.position.y > size.height - bottomControlsGuardPx) {
                                return@awaitEachGesture
                            }

                            var axis = ActiveDragAxis.NONE
                            var totalDx = 0f
                            var totalDy = 0f
                            var holdTriggered = false
                            var holdJob: Job? = coroutineScope.launch {
                                delay(viewConfiguration.longPressTimeoutMillis)
                                val cur = latestState
                                if (axis == ActiveDragAxis.NONE &&
                                    !cur.isLocked &&
                                    cur.activePanel == PlayerPanel.NONE &&
                                    cur.engineState.status == PlaybackStatus.PLAYING
                                ) {
                                    holdTriggered = true
                                    latestOnStartHold2x()
                                }
                            }

                            val startPosMs = st.engineState.positionMs
                            val durationMs = st.engineState.durationMs
                            var seekTargetMs = startPosMs

                            val activity = context.findActivity()
                            var brightnessVal = activity?.window?.attributes?.screenBrightness
                                ?.takeIf { it >= 0f }
                                ?: runCatching {
                                    Settings.System.getInt(
                                        context.contentResolver,
                                        Settings.System.SCREEN_BRIGHTNESS,
                                        128
                                    ) / 255f
                                }.getOrDefault(0.5f)

                            val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                ?.coerceAtLeast(1) ?: 15
                            val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2)
                            var totalVolumePercent = if (curVol >= maxVol && st.engineState.softwareVolumePercent > 100) {
                                st.engineState.softwareVolumePercent.toFloat()
                            } else {
                                (curVol.toFloat() / maxVol.toFloat()) * 100f
                            }

                            val touchSlop = viewConfiguration.touchSlop

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (axis == ActiveDragAxis.HORIZONTAL_SEEK) {
                                            latestOnSeekTo(seekTargetMs)
                                        }
                                        if (holdTriggered) change.consume()
                                        break
                                    }

                                    val delta = change.positionChange()
                                    if (delta.x == 0f && delta.y == 0f) continue
                                    totalDx += delta.x
                                    totalDy += delta.y

                                    if (!holdTriggered && (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop)) {
                                        holdJob?.cancel()
                                        holdJob = null
                                    }

                                    if (holdTriggered) {
                                        change.consume()
                                        continue
                                    }

                                    if (axis == ActiveDragAxis.NONE) {
                                        if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy) * 1.15f) {
                                            if (st.enableHorizontalSeekGesture && durationMs > 0L) {
                                                axis = ActiveDragAxis.HORIZONTAL_SEEK
                                                isScrubbingSeekBar = true
                                                latestOnScrubbingChanged(true)
                                            }
                                        } else if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx) * 1.15f) {
                                            val isLeftHalf = down.position.x < size.width / 2f
                                            axis = when {
                                                isLeftHalf && st.enableBrightnessGesture -> ActiveDragAxis.LEFT_BRIGHTNESS
                                                !isLeftHalf && st.enableVolumeGesture -> ActiveDragAxis.RIGHT_VOLUME
                                                else -> ActiveDragAxis.NONE
                                            }
                                        }
                                    }

                                    when (axis) {
                                        ActiveDragAxis.HORIZONTAL_SEEK -> {
                                            change.consume()
                                            markInteraction()
                                            val seekSpanMs = minOf(durationMs, 180_000L).coerceAtLeast(30_000L)
                                            val widthPx = size.width.coerceAtLeast(1).toLong()
                                            val shiftMs = (totalDx.roundToInt().toLong() * seekSpanMs) / widthPx
                                            val maxTargetMs = if (durationMs > 1_000L) durationMs - 1_000L else durationMs
                                            seekTargetMs = (startPosMs + shiftMs).coerceIn(0L, maxTargetMs)
                                            val actualDeltaMs = seekTargetMs - startPosMs
                                            val sign = if (actualDeltaMs >= 0L) "+" else "-"
                                            gestureBadge = GestureBadgeState(
                                                icon = if (actualDeltaMs >= 0L) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                                                primaryText = formatPlaybackTime(seekTargetMs),
                                                secondaryText = "$sign${formatPlaybackTime(abs(actualDeltaMs))}"
                                            )
                                        }

                                        ActiveDragAxis.LEFT_BRIGHTNESS -> {
                                            change.consume()
                                            markInteraction()
                                            val deltaFrac = -delta.y / (size.height.coerceAtLeast(1) * 0.65f)
                                            brightnessVal = (brightnessVal + deltaFrac).coerceIn(0.01f, 1.0f)
                                            activity?.window?.let { win ->
                                                val lp = win.attributes
                                                lp.screenBrightness = brightnessVal
                                                win.attributes = lp
                                            }
                                            gestureBadge = GestureBadgeState(
                                                icon = Icons.Rounded.BrightnessMedium,
                                                primaryText = "${(brightnessVal * 100f).roundToInt()}%"
                                            )
                                        }

                                        ActiveDragAxis.RIGHT_VOLUME -> {
                                            change.consume()
                                            markInteraction()
                                            val deltaPct = (-delta.y / (size.height.coerceAtLeast(1) * 0.65f)) * 200f
                                            totalVolumePercent = (totalVolumePercent + deltaPct).coerceIn(0f, 200f)
                                            val pctInt = totalVolumePercent.roundToInt()
                                            if (pctInt <= 100) {
                                                val step = ((pctInt / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
                                                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
                                                latestOnVolumeBoost(100)
                                                gestureBadge = GestureBadgeState(
                                                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                                                    primaryText = "$pctInt%"
                                                )
                                            } else {
                                                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
                                                latestOnVolumeBoost(pctInt)
                                                gestureBadge = GestureBadgeState(
                                                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                                                    primaryText = "$pctInt% Boost"
                                                )
                                            }
                                        }

                                        ActiveDragAxis.NONE -> Unit
                                    }
                                }
                            } finally {
                                holdJob?.cancel()
                                if (holdTriggered) latestOnStopHold2x()
                                if (axis == ActiveDragAxis.HORIZONTAL_SEEK) {
                                    isScrubbingSeekBar = false
                                    latestOnScrubbingChanged(false)
                                }
                                gestureBadge = null
                            }
                        }
                    }
            )

            if (engineState.status == PlaybackStatus.OPENING ||
                engineState.status == PlaybackStatus.BUFFERING ||
                engineState.isSeeking
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            AnimatedVisibility(
                visible = uiState.isHold2xActive,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
            ) {
                Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)) {
                    Text(
                        text = "2.0x >>",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }

            val activeBadge = gestureBadge ?: doubleTapBadge
            if (activeBadge != null) {
                Surface(
                    modifier = Modifier.align(Alignment.Center),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = activeBadge.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(activeBadge.primaryText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            activeBadge.secondaryText?.let { sub ->
                                Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = uiState.isLocked && uiState.lockOverlayVisible && engineState.error == null,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(220)),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            markInteraction()
                            onUnlockControls()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = "Unlock", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Locked • Tap to unlock", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            val showHud = !uiState.isLocked &&
                    uiState.controlsVisible &&
                    (uiState.activePanel == PlayerPanel.NONE || uiState.activePanel == PlayerPanel.SPEED) &&
                    engineState.error == null

            if (engineState.decoderMode == DecoderMode.SW &&
                !uiState.isEffectiveAudioOnly &&
                !uiState.isLocked &&
                !showHud &&
                engineState.error == null
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .then(if (isTheaterFullscreen) Modifier.statusBarsPadding().displayCutoutPadding() else Modifier)
                        .padding(top = 10.dp, end = 12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            markInteraction()
                            onSwitchDecoderMode(DecoderMode.HW)
                        }
                ) {
                    Text(
                        text = "SW • Try hardware again",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = showHud,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier.fillMaxSize()
            ) {
                if (!isTheaterFullscreen) {
                    PortraitHalfScreenBoxOverlay(
                        title = media?.title ?: "No Media",
                        isPipAllowed = !uiState.isEffectiveAudioOnly && !uiState.isCurrentMediaPrivate,
                        status = engineState.status,
                        isSoftwareDecoder = engineState.decoderMode == DecoderMode.SW,
                        positionMs = engineState.positionMs,
                        durationMs = engineState.durationMs,
                        isSeekable = engineState.isSeekable,
                        liveScrubEnabled = uiState.liveScrubEnabled,
                        speed = engineState.speed,
                        isMuted = engineState.isMuted,
                        resumedPastOneMinute = uiState.resumedPastOneMinute,
                        onScrubbingChanged = { scrubbing ->
                            isScrubbingSeekBar = scrubbing
                            latestOnScrubbingChanged(scrubbing)
                            markInteraction()
                        },
                        onBackMinimize = onMinimize,
                        onEnterPip = {
                            markInteraction()
                            onEnterPipMode()
                        },
                        onTryHardwareAgain = {
                            markInteraction()
                            onSwitchDecoderMode(DecoderMode.HW)
                        },
                        onLockControls = {
                            markInteraction()
                            onLockControls()
                        },
                        onOpenMore = {
                            markInteraction()
                            settingsInitialPage = SettingsDrawerPage.PLAYBACK
                            onOpenPanel(PlayerPanel.SETTINGS_DRAWER)
                        },
                        onPlayPause = {
                            markInteraction()
                            onPlayPauseClicked()
                        },
                        onCycleSpeed = {
                            markInteraction()
                            val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                            val curIdx = speeds.indexOfFirst { abs(it - engineState.speed) < 0.01f }.coerceAtLeast(2)
                            onSpeedSelected(speeds[(curIdx + 1) % speeds.size])
                        },
                        onToggleMute = {
                            markInteraction()
                            onToggleMute()
                        },
                        onEnterFullscreen = {
                            markInteraction()
                            onToggleFullscreen(false)
                        },
                        onResumeFromBeginning = {
                            markInteraction()
                            onResumeFromBeginning()
                        },
                        onScrubTo = { pos ->
                            onScrubTo(pos)
                        },
                        onSeekTo = { pos ->
                            markInteraction()
                            onSeekTo(pos)
                        }
                    )
                } else {
                    ColorOsTheaterHudOverlay(
                        title = media?.title ?: "No Media",
                        isEffectivelyAudioOnly = uiState.isEffectiveAudioOnly,
                        isPipAllowed = !uiState.isEffectiveAudioOnly && !uiState.isCurrentMediaPrivate,
                        status = engineState.status,
                        isSoftwareDecoder = engineState.decoderMode == DecoderMode.SW,
                        positionMs = engineState.positionMs,
                        durationMs = engineState.durationMs,
                        isSeekable = engineState.isSeekable,
                        liveScrubEnabled = uiState.liveScrubEnabled,
                        aspectRatioMode = engineState.aspectRatioMode,
                        isMuted = engineState.isMuted,
                        softwareVolumePercent = engineState.softwareVolumePercent,
                        hasPrevious = uiState.hasPrevious,
                        hasNext = uiState.hasNext,
                        abRepeatState = uiState.abRepeatState,
                        sleepRemainingMs = uiState.sleepTimerState.remainingMs,
                        bluetoothSyncBannerMs = uiState.bluetoothSyncBannerMs,
                        resumedPastOneMinute = uiState.resumedPastOneMinute,
                        onScrubbingChanged = { scrubbing ->
                            isScrubbingSeekBar = scrubbing
                            latestOnScrubbingChanged(scrubbing)
                            markInteraction()
                        },
                        onBackMinimize = onMinimize,
                        onBackExitFullscreen = {
                            markInteraction()
                            onToggleFullscreen(isLandscape)
                        },
                        onEnterPip = {
                            markInteraction()
                            onEnterPipMode()
                        },
                        onTryHardwareAgain = {
                            markInteraction()
                            onSwitchDecoderMode(DecoderMode.HW)
                        },
                        onOpenQueue = {
                            markInteraction()
                            onOpenPanel(PlayerPanel.PLAYLIST_QUEUE)
                        },
                        onOpenMore = {
                            markInteraction()
                            settingsInitialPage = SettingsDrawerPage.PLAYBACK
                            onOpenPanel(PlayerPanel.SETTINGS_DRAWER)
                        },
                        onLockControls = {
                            markInteraction()
                            onLockControls()
                        },
                        onScrubTo = { pos ->
                            onScrubTo(pos)
                        },
                        onSeekTo = { pos ->
                            markInteraction()
                            onSeekTo(pos)
                        },
                        onClearAbRepeat = {
                            markInteraction()
                            onClearAbRepeat()
                        },
                        onResumeFromBeginning = {
                            markInteraction()
                            onResumeFromBeginning()
                        },
                        onQuickRotate = {
                            markInteraction()
                            onQuickRotate(isLandscape)
                        },
                        onCycleAspectRatio = {
                            markInteraction()
                            onCycleAspectRatio()
                        },
                        onPrevious = {
                            markInteraction()
                            onPreviousClicked()
                        },
                        onPlayPause = {
                            markInteraction()
                            onPlayPauseClicked()
                        },
                        onNext = {
                            markInteraction()
                            onNextClicked()
                        },
                        onToggleMute = {
                            markInteraction()
                            onToggleMute()
                        },
                        onOpenVolumeBoost = {
                            markInteraction()
                            onOpenPanel(PlayerPanel.VOLUME_BOOST)
                        },
                        decoderLabel = when (engineState.decoderMode) {
                            DecoderMode.HW -> "HW"
                            DecoderMode.HW_COMPAT -> "HW+"
                            DecoderMode.SW -> "SW"
                        },
                        onOpenAudio = {
                            markInteraction()
                            settingsInitialPage = SettingsDrawerPage.AUDIO
                            onOpenPanel(PlayerPanel.SETTINGS_DRAWER)
                        },
                        onOpenSubtitles = {
                            markInteraction()
                            settingsInitialPage = SettingsDrawerPage.SUBTITLES
                            onOpenPanel(PlayerPanel.SETTINGS_DRAWER)
                        },
                        onCycleDecoder = {
                            markInteraction()
                            val next = when (engineState.decoderMode) {
                                DecoderMode.HW -> DecoderMode.HW_COMPAT
                                DecoderMode.HW_COMPAT -> DecoderMode.SW
                                DecoderMode.SW -> DecoderMode.HW
                            }
                            onSwitchDecoderMode(next)
                        }
                    )
                }
            }
        }

        if (isInPip) return@BoxWithConstraints

        // Slot 1: Distraction-free YouTube-style Portrait Companion Panel below Top 16:9 Canvas
        if (!isTheaterFullscreen && media != null && engineState.error == null) {
            PortraitCompanionPanel(
                media = media,
                engineState = engineState,
                abRepeatState = uiState.abRepeatState,
                sleepRemainingMs = uiState.sleepTimerState.remainingMs,
                bluetoothSyncBannerMs = uiState.bluetoothSyncBannerMs,
                resumedPastOneMinute = uiState.resumedPastOneMinute,
                onResumeFromBeginning = onResumeFromBeginning,
                onOpenTracksAndSubtitles = {
                    settingsInitialPage = SettingsDrawerPage.SUBTITLES
                    onOpenPanel(PlayerPanel.SETTINGS_DRAWER)
                },
                onOpenSoundAndEq = {
                    settingsInitialPage = SettingsDrawerPage.AUDIO
                    onOpenPanel(PlayerPanel.SETTINGS_DRAWER)
                },
                onCycleAspectRatio = onCycleAspectRatio,
                onCycleAbRepeat = onCycleAbRepeat,
                onOpenSleepTimer = {
                    settingsInitialPage = SettingsDrawerPage.PLAYBACK
                    onOpenPanel(PlayerPanel.SETTINGS_DRAWER)
                },
                onToggleMute = onToggleMute,
                onPlayQueueIndex = onPlayQueueIndex,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = portraitVideoHeight)
                    .navigationBarsPadding()
            )
        }

        if (!uiState.isLocked && uiState.pendingResumePromptMs != null) {
            val savedMs = uiState.pendingResumePromptMs
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (isTheaterFullscreen) 130.dp else 20.dp, start = 20.dp, end = 20.dp),
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Resume ${formatPlaybackTime(savedMs)}?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onAcceptResumePrompt) { Text("Resume") }
                    TextButton(onClick = onDismissResumePrompt) { Text("Dismiss", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }

        transientMessage?.let { msg ->
            LaunchedEffect(msg) {
                delay(2_200L)
                transientMessage = null
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 56.dp, start = 20.dp, end = 20.dp),
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        engineState.error?.let { err ->
            val isHeaderCorruptAtStart = err is PlaybackError.CorruptMedia && engineState.positionMs <= 1_000L
            PlaybackErrorOverlay(
                message = err.userMessage,
                hasNext = uiState.hasNext,
                isAlreadySw = engineState.isSoftwareDecoder,
                isHeaderCorruptAtStart = isHeaderCorruptAtStart,
                onRetry = onRetryClicked,
                onRetryWithSw = onRetryWithSoftwareDecoder,
                onNext = onNextClicked,
                onClose = onCloseSession
            )
        }

        if (!isInPip) {
            when (val recovery = engineState.corruptionRecovery) {
                is CorruptionRecoveryState.MicroGapSkipped -> {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 56.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.78f)
                    ) {
                        Text(
                            text = recovery.message,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
                is CorruptionRecoveryState.PromptSkip -> {
                    val brokenTime = formatPlayerTimestamp(recovery.brokenPosMs)
                    val nextTime = formatPlayerTimestamp(recovery.nextValidPosMs)
                    val approxDur = formatApproxGapDuration(recovery.gapMs)
                    AlertDialog(
                        onDismissRequest = onDismissCorruptedSectionDialog,
                        title = { Text("Corrupted Video Section") },
                        text = {
                            Text(
                                "This file has an unreadable section of ~$approxDur " +
                                    "(from $brokenTime to $nextTime). Skip ahead?"
                            )
                        },
                        confirmButton = {
                            Button(onClick = { onSkipCorruptedSection(recovery.nextValidPosMs) }) {
                                Text("Skip to $nextTime")
                            }
                        },
                        dismissButton = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (recovery.hasNextVideo || uiState.hasNext) {
                                    TextButton(
                                        onClick = {
                                            onDismissCorruptedSectionDialog()
                                            onNextClicked()
                                        }
                                    ) {
                                        Text("Next Video")
                                    }
                                }
                                TextButton(onClick = onDismissCorruptedSectionDialog) {
                                    Text("Close")
                                }
                            }
                        }
                    )
                }
                is CorruptionRecoveryState.CorruptedToEof -> {
                    val brokenTime = formatPlayerTimestamp(recovery.brokenPosMs)
                    AlertDialog(
                        onDismissRequest = onDismissCorruptedSectionDialog,
                        title = { Text("Corrupted Video Section") },
                        text = {
                            Text("This file is unreadable from $brokenTime to the end.")
                        },
                        confirmButton = {
                            if (recovery.hasNextVideo || uiState.hasNext) {
                                Button(
                                    onClick = {
                                        onDismissCorruptedSectionDialog()
                                        onNextClicked()
                                    }
                                ) {
                                    Text("Next Video")
                                }
                            } else {
                                Button(onClick = onDismissCorruptedSectionDialog) {
                                    Text("Close")
                                }
                            }
                        },
                        dismissButton = {
                            if (recovery.hasNextVideo || uiState.hasNext) {
                                TextButton(onClick = onDismissCorruptedSectionDialog) {
                                    Text("Close")
                                }
                            }
                        }
                    )
                }
                CorruptionRecoveryState.Idle,
                is CorruptionRecoveryState.Probing -> Unit
            }
        }

        when (uiState.activePanel) {
            PlayerPanel.NONE,
            PlayerPanel.SPEED -> Unit

            PlayerPanel.PLAYLIST_QUEUE -> {
                if (media != null) {
                    PlaylistQueueDrawerSheet(
                        isLandscape = isLandscape,
                        media = media,
                        onDismiss = onDismissPanel,
                        onSelectIndex = { idx ->
                            onPlayQueueIndex(idx)
                            onDismissPanel()
                        }
                    )
                }
            }

            PlayerPanel.VOLUME_BOOST -> {
                VolumeBoostDrawerSheet(
                    isLandscape = isLandscape,
                    uiState = uiState,
                    onDismiss = onDismissPanel,
                    onToggleMute = onToggleMute,
                    onVolumeBoostChanged = onSoftwareVolumeBoostChanged,
                    onAudioTrackSelected = onAudioTrackSelected,
                    onPickExternalAudio = onPickExternalAudio,
                    onRemoveExternalAudio = onRemoveExternalAudio,
                    onSeekToZero = { onSeekTo(0L) },
                    onSoundProfileSelected = onSoundProfileSelected,
                    onAudioChannelModeSelected = onAudioChannelModeSelected,
                    onResetSoundSettings = onResetSoundSettings
                )
            }

            PlayerPanel.SETTINGS_DRAWER -> {
                PlaybackSettingsDrawerSheet(
                    isLandscape = isLandscape,
                    initialPage = settingsInitialPage,
                    uiState = uiState,
                    onDismiss = onDismissPanel,
                    onToggleAudioOnly = onToggleAudioOnlyMode,
                    onCycleAbRepeat = onCycleAbRepeat,
                    onClearAbRepeat = onClearAbRepeat,
                    onCycleRepeatMode = onCycleRepeatMode,
                    onSleepTimerSelected = onSleepTimerSelected,
                    onCustomSleepTimerSelected = onCustomSleepTimerSelected,
                    onSpeedSelected = onSpeedSelected,
                    onAspectRatioSelected = onAspectRatioSelected,
                    onBackgroundPlayToggled = onBackgroundPlayToggled,
                    onAutoPipOnExitToggled = onAutoPipOnExitToggled,
                    onSubtitlesMasterToggled = onSubtitlesMasterToggled,
                    onSubtitleTrackSelected = onSubtitleTrackSelected,
                    onPickExternalSubtitle = onPickExternalSubtitle,
                    onRemoveExternalSubtitle = onRemoveExternalSubtitle,
                    onSubtitleAppearanceChanged = onSubtitleAppearanceChanged,
                    onSubtitleDelayChanged = onSubtitleDelayChanged,
                    onSubtitleDelaySet = onSubtitleDelaySet,
                    onSubtitleDelayReset = onSubtitleDelayReset,
                    onAudioTrackSelected = onAudioTrackSelected,
                    onPickExternalAudio = onPickExternalAudio,
                    onRemoveExternalAudio = onRemoveExternalAudio,
                    onSeekToZero = { onSeekTo(0L) },
                    onToggleMute = onToggleMute,
                    onSoftwareVolumeBoostChanged = onSoftwareVolumeBoostChanged,
                    onBluetoothAutoSyncToggled = onBluetoothAutoSyncToggled,
                    onBluetoothDelayChanged = onBluetoothDelayChanged,
                    onSoundProfileSelected = onSoundProfileSelected,
                    onAudioChannelModeSelected = onAudioChannelModeSelected,
                    onSoundEqualizerBandChanged = onSoundEqualizerBandChanged,
                    onSoundPreampChanged = onSoundPreampChanged,
                    onResetSoundSettings = onResetSoundSettings,
                    onAudioDelayChanged = onAudioDelayChanged,
                    onAudioDelaySet = onAudioDelaySet,
                    onAudioDelayReset = onAudioDelayReset,
                    onAutoRotateToggled = onAutoRotateToggled,
                    onAutoResumeToggled = onAutoResumeToggled,
                    onDoubleTapSeekSelected = onDoubleTapSeekSecondsSelected,
                    onLiveScrubToggled = onLiveScrubToggled,
                    onResumeAfterReturnToggled = onResumeAfterReturnToggled,
                    onJumpToTime = { posMs ->
                        onJumpToTime(posMs)
                        onDismissPanel()
                    },
                    onBrightnessGestureToggled = onBrightnessGestureToggled,
                    onVolumeGestureToggled = onVolumeGestureToggled,
                    onHorizontalSeekGestureToggled = onHorizontalSeekGestureToggled,
                    onSwitchDecoderMode = onSwitchDecoderMode,
                    onCaptureScreenshot = onCaptureScreenshot,
                    onShareCurrentMedia = onShareCurrentMedia,
                    onDeleteCurrentMedia = onDeleteCurrentMedia
                )
            }
        }
    }
}

/**
 * Unified pointer-input scrubbing for all seekbar styles: a single `awaitEachGesture`
 * handles both tap-to-seek and horizontal drag, tracking [latestDragFraction] and
 * passing it directly into [onFinish] inside `finally` so drag end, cancel, or tap
 * always commits the seek and clears the scrub pill.
 */
private fun Modifier.seekbarGestures(
    enabled: Boolean,
    onFraction: (Float) -> Unit,
    onFinish: (Float) -> Unit
): Modifier {
    if (!enabled) return this
    return this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val safeWidth = size.width.coerceAtLeast(1).toFloat()
            var latestDragFraction = (down.position.x / safeWidth).coerceIn(0f, 1f)
            onFraction(latestDragFraction)

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                    if (change == null) break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    change.consume()
                    val currentWidth = size.width.coerceAtLeast(1).toFloat()
                    val nextFraction = (change.position.x / currentWidth).coerceIn(0f, 1f)
                    if (nextFraction != latestDragFraction) {
                        latestDragFraction = nextFraction
                        onFraction(latestDragFraction)
                    }
                }
            } finally {
                onFinish(latestDragFraction)
            }
        }
    }
}

/**
 * Renders the scrubber indicator strictly centered on the horizontal center axis of the
 * fixed-height progress track (`Alignment.CenterStart`, `Y = 0` vertical center, pure Compose shapes).
 */
@Composable
private fun PlayerSeekbarThumbOverlay(
    fraction: Float,
    trackWidthPx: Int,
    isScrubbing: Boolean,
    thumbStyle: PlayerSeekbarThumbStyle,
    modifier: Modifier = Modifier
) {
    if (thumbStyle == PlayerSeekbarThumbStyle.NONE) return

    val accent = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val thumbBoxSize = 24.dp
    val thumbBoxPx = with(density) { thumbBoxSize.roundToPx() }
    val xPx = (fraction.coerceIn(0f, 1f) * trackWidthPx).roundToInt() - thumbBoxPx / 2

    Box(
        modifier = modifier
            .offset { IntOffset(xPx, 0) }
            .size(thumbBoxSize),
        contentAlignment = Alignment.Center
    ) {
        when (thumbStyle) {
            PlayerSeekbarThumbStyle.GLOWING_DOT -> {
                val haloSize = if (isScrubbing) 22.dp else 18.dp
                val dotSize = if (isScrubbing) 13.dp else 11.dp
                Box(
                    modifier = Modifier
                        .size(haloSize)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(dotSize)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }

            PlayerSeekbarThumbStyle.RING_KNOB -> {
                val knobSize = if (isScrubbing) 16.dp else 14.dp
                Box(
                    modifier = Modifier
                        .size(knobSize)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(2.5.dp, accent, CircleShape)
                )
            }

            PlayerSeekbarThumbStyle.VERTICAL_BAR -> {
                Box(
                    modifier = Modifier
                        .width(if (isScrubbing) 4.dp else 3.dp)
                        .height(if (isScrubbing) 18.dp else 15.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White)
                )
            }

            PlayerSeekbarThumbStyle.DIAMOND -> {
                val diamondSize = if (isScrubbing) 13.dp else 10.dp
                Box(
                    modifier = Modifier
                        .size(diamondSize)
                        .rotate(45f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent)
                        .border(1.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(2.dp))
                )
            }

            PlayerSeekbarThumbStyle.NONE -> Unit
        }
    }
}

@Composable
private fun DesignAwarePlayerSeekbar(
    fraction: Float,
    enabled: Boolean,
    isScrubbing: Boolean,
    displayedPositionMs: Long,
    scrubDeltaMs: Long,
    onFractionChange: (Float) -> Unit,
    onChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val designStyle = LocalDesignStyle.current
    val seekbarStyle = designStyle.playerSeekbarStyle
    val thumbStyle = designStyle.playerSeekbarThumbStyle
    val accentColor = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val overlayInk = Color.White

    var trackWidthPx by remember { mutableIntStateOf(1) }
    val latestOnFractionChange by rememberUpdatedState(onFractionChange)
    val latestOnChangeFinished by rememberUpdatedState(onChangeFinished)

    val interactionModifier = Modifier
        .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
        .seekbarGestures(
            enabled = enabled,
            onFraction = { latestOnFractionChange(it) },
            onFinish = { finalFraction -> latestOnChangeFinished(finalFraction) }
        )

    val clampedFraction = fraction.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(28.dp)
            .then(interactionModifier),
        contentAlignment = Alignment.CenterStart
    ) {
        if (isScrubbing) {
            val deltaSec = scrubDeltaMs / 1_000L
            val deltaSign = if (deltaSec >= 0L) "+" else "-"
            val badgeText = "${formatPlaybackTime(displayedPositionMs)} ($deltaSign${formatPlaybackTime(abs(scrubDeltaMs))})"
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accentColor,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-30).dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = onPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }

        when (seekbarStyle) {
            PlayerSeekbarStyle.CLASSIC_LINE -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(overlayInk.copy(alpha = 0.28f))
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clampedFraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accentColor)
                )
            }

            PlayerSeekbarStyle.MODERN_PILL -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentColor.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(clampedFraction)
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(accentColor.copy(alpha = 0.78f), accentColor)
                                )
                            )
                    )
                }
            }

            PlayerSeekbarStyle.MINIMAL -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(overlayInk.copy(alpha = 0.25f))
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clampedFraction)
                        .height(2.dp)
                        .background(accentColor)
                )
            }

            PlayerSeekbarStyle.SEGMENTED -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(overlayInk.copy(alpha = 0.22f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(clampedFraction)
                            .fillMaxHeight()
                            .background(accentColor)
                    )
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(4) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(Color.Black.copy(alpha = 0.75f))
                            )
                        }
                    }
                }
            }

            PlayerSeekbarStyle.CAPSULE_GLOW -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(overlayInk.copy(alpha = 0.14f))
                        .border(
                            width = 1.dp,
                            color = accentColor.copy(alpha = 0.50f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(2.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(clampedFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(accentColor.copy(alpha = 0.78f), accentColor)
                                )
                            )
                    )
                }
            }
        }

        PlayerSeekbarThumbOverlay(
            fraction = clampedFraction,
            trackWidthPx = trackWidthPx,
            isScrubbing = isScrubbing,
            thumbStyle = thumbStyle,
            modifier = Modifier.align(Alignment.CenterStart)
        )
    }
}

@Composable
private fun PlayerStyledControlButton(
    icon: ImageVector,
    contentDescription: String,
    isPrimary: Boolean,
    buttonSize: Dp,
    iconSize: Dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val controlStyle = LocalDesignStyle.current.playerControlStyle
    val accent = MaterialTheme.colorScheme.primary
    val alphaFactor = if (enabled) 1f else 0.35f

    val containerColor: Color
    val borderStroke: BorderStroke?
    val iconTint: Color

    when (controlStyle) {
        PlayerControlButtonStyle.FILLED_ACCENT -> {
            containerColor = if (isPrimary) accent.copy(alpha = alphaFactor) else accent.copy(alpha = 0.22f * alphaFactor)
            borderStroke = null
            iconTint = if (isPrimary) MaterialTheme.colorScheme.onPrimary.copy(alpha = alphaFactor) else Color.White.copy(alpha = alphaFactor)
        }
        PlayerControlButtonStyle.TRANSLUCENT_GLASS -> {
            containerColor = Color.White.copy(alpha = (if (isPrimary) 0.20f else 0.14f) * alphaFactor)
            borderStroke = BorderStroke(1.dp, Color.White.copy(alpha = (if (isPrimary) 0.34f else 0.24f) * alphaFactor))
            iconTint = Color.White.copy(alpha = alphaFactor)
        }
        PlayerControlButtonStyle.MINIMAL_ICON -> {
            containerColor = Color.Transparent
            borderStroke = null
            iconTint = Color.White.copy(alpha = alphaFactor)
        }
        PlayerControlButtonStyle.OUTLINED_RING -> {
            containerColor = Color.Black.copy(alpha = 0.26f * alphaFactor)
            borderStroke = BorderStroke(
                1.5.dp,
                if (isPrimary) accent.copy(alpha = alphaFactor) else Color.White.copy(alpha = 0.55f * alphaFactor)
            )
            iconTint = Color.White.copy(alpha = alphaFactor)
        }
    }

    Surface(
        shape = CircleShape,
        color = containerColor,
        border = borderStroke,
        modifier = modifier
            .size(buttonSize)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Previous / Play-Pause / Next cluster. Layout and chrome differ per [PlayerControlButtonStyle]:
 *  - FILLED_ACCENT: solid accent play circle (primarySize + 4dp) flanked by tinted circular prev/next, 16dp spacing.
 *  - TRANSLUCENT_GLASS: one frosted pill grouping all three with subtle vertical dividers.
 *  - MINIMAL_ICON: wide-spaced (24dp) borderless icons, no circular backgrounds.
 *  - OUTLINED_RING: 1.5dp accent-ringed play circle (primarySize + 4dp) flanked by white-ringed prev/next, 14dp spacing.
 */
@Composable
private fun PlayerTransportCluster(
    isPlaying: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    primarySize: Dp,
    secondarySize: Dp,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val controlStyle = LocalDesignStyle.current.playerControlStyle
    val playIcon = if (isPlaying) OvsIcons.pause() else OvsIcons.play()
    val secondaryIconSize = secondarySize * 0.6f

    when (controlStyle) {
        PlayerControlButtonStyle.FILLED_ACCENT -> {
            val bigSize = primarySize + 4.dp
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                PlayerStyledControlButton(
                    icon = OvsIcons.skipPrevious(),
                    contentDescription = "Previous",
                    isPrimary = false,
                    buttonSize = secondarySize,
                    iconSize = secondaryIconSize,
                    enabled = hasPrevious,
                    onClick = onPrevious
                )
                PlayerStyledControlButton(
                    icon = playIcon,
                    contentDescription = "Play/Pause",
                    isPrimary = true,
                    buttonSize = bigSize,
                    iconSize = bigSize * 0.62f,
                    onClick = onPlayPause
                )
                PlayerStyledControlButton(
                    icon = OvsIcons.skipNext(),
                    contentDescription = "Next",
                    isPrimary = false,
                    buttonSize = secondarySize,
                    iconSize = secondaryIconSize,
                    enabled = hasNext,
                    onClick = onNext
                )
            }
        }

        PlayerControlButtonStyle.TRANSLUCENT_GLASS -> {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.White.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                modifier = modifier
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassTransportItem(
                        icon = OvsIcons.skipPrevious(),
                        contentDescription = "Previous",
                        size = secondarySize,
                        iconSize = secondaryIconSize,
                        enabled = hasPrevious,
                        onClick = onPrevious
                    )
                    GlassTransportDivider()
                    GlassTransportItem(
                        icon = playIcon,
                        contentDescription = "Play/Pause",
                        size = primarySize,
                        iconSize = primarySize * 0.62f,
                        enabled = true,
                        onClick = onPlayPause
                    )
                    GlassTransportDivider()
                    GlassTransportItem(
                        icon = OvsIcons.skipNext(),
                        contentDescription = "Next",
                        size = secondarySize,
                        iconSize = secondaryIconSize,
                        enabled = hasNext,
                        onClick = onNext
                    )
                }
            }
        }

        PlayerControlButtonStyle.MINIMAL_ICON -> {
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                PlayerStyledControlButton(
                    icon = OvsIcons.skipPrevious(),
                    contentDescription = "Previous",
                    isPrimary = false,
                    buttonSize = secondarySize,
                    iconSize = secondaryIconSize,
                    enabled = hasPrevious,
                    onClick = onPrevious
                )
                PlayerStyledControlButton(
                    icon = playIcon,
                    contentDescription = "Play/Pause",
                    isPrimary = true,
                    buttonSize = primarySize,
                    iconSize = primarySize * 0.62f,
                    onClick = onPlayPause
                )
                PlayerStyledControlButton(
                    icon = OvsIcons.skipNext(),
                    contentDescription = "Next",
                    isPrimary = false,
                    buttonSize = secondarySize,
                    iconSize = secondaryIconSize,
                    enabled = hasNext,
                    onClick = onNext
                )
            }
        }

        PlayerControlButtonStyle.OUTLINED_RING -> {
            val bigSize = primarySize + 4.dp
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PlayerStyledControlButton(
                    icon = OvsIcons.skipPrevious(),
                    contentDescription = "Previous",
                    isPrimary = false,
                    buttonSize = secondarySize,
                    iconSize = secondaryIconSize,
                    enabled = hasPrevious,
                    onClick = onPrevious
                )
                PlayerStyledControlButton(
                    icon = playIcon,
                    contentDescription = "Play/Pause",
                    isPrimary = true,
                    buttonSize = bigSize,
                    iconSize = bigSize * 0.62f,
                    onClick = onPlayPause
                )
                PlayerStyledControlButton(
                    icon = OvsIcons.skipNext(),
                    contentDescription = "Next",
                    isPrimary = false,
                    buttonSize = secondarySize,
                    iconSize = secondaryIconSize,
                    enabled = hasNext,
                    onClick = onNext
                )
            }
        }
    }
}

@Composable
private fun GlassTransportItem(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun GlassTransportDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(22.dp)
            .background(Color.White.copy(alpha = 0.22f))
    )
}

/**
 * Overflow / settings trigger — always renders the standard clean vertical ⋮ IconButton.
 */
@Composable
private fun PlayerStyledMoreButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            OvsIcons.moreVert(),
            contentDescription = "Settings",
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun PortraitHalfScreenBoxOverlay(
    title: String,
    isPipAllowed: Boolean,
    status: PlaybackStatus,
    isSoftwareDecoder: Boolean,
    positionMs: Long,
    durationMs: Long,
    isSeekable: Boolean,
    liveScrubEnabled: Boolean,
    speed: Float,
    isMuted: Boolean,
    resumedPastOneMinute: Boolean,
    onScrubbingChanged: (Boolean) -> Unit,
    onBackMinimize: () -> Unit,
    onEnterPip: () -> Unit,
    onTryHardwareAgain: () -> Unit,
    onLockControls: () -> Unit,
    onOpenMore: () -> Unit,
    onPlayPause: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onEnterFullscreen: () -> Unit,
    onResumeFromBeginning: () -> Unit,
    onScrubTo: (Long) -> Unit,
    onSeekTo: (Long) -> Unit
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var scrubTargetMs by remember { mutableStateOf(0L) }
    var scrubStartPositionMs by remember { mutableStateOf(0L) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val sliderFraction = if (isScrubbing) scrubValue else (positionMs.toDouble() / safeDuration.toDouble()).toFloat().coerceIn(0f, 1f)
    val displayedPositionMs = if (isScrubbing) scrubTargetMs else positionMs

    val overlayInk = Color.White
    val overlayScrim = Color.Black
    Box(modifier = Modifier.fillMaxSize()) {
        // Top scrim + Back, PiP, Lock, More
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(overlayScrim.copy(alpha = 0.70f), Color.Transparent)))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackMinimize,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(OvsIcons.back(), contentDescription = "Back", tint = overlayInk)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = overlayInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isSoftwareDecoder) {
                SoftwareDecoderHudPill(onClick = onTryHardwareAgain)
                Spacer(modifier = Modifier.width(4.dp))
            }
            if (isPipAllowed) {
                IconButton(onClick = onEnterPip) {
                    Icon(OvsIcons.pip(), contentDescription = "PiP", tint = overlayInk, modifier = Modifier.size(20.dp))
                }
            }
            IconButton(onClick = onLockControls) {
                Icon(OvsIcons.vault(), contentDescription = "Lock", tint = overlayInk, modifier = Modifier.size(20.dp))
            }
            PlayerStyledMoreButton(onClick = onOpenMore)
        }

        val preset = LocalDesignStyle.current.preset
        // Center Play/Pause styled by playerControlStyle
        PlayerStyledControlButton(
            icon = if (status == PlaybackStatus.PLAYING) OvsIcons.pause() else OvsIcons.play(),
            contentDescription = if (status == PlaybackStatus.PLAYING) "Pause" else "Play",
            isPrimary = true,
            buttonSize = 58.dp,
            iconSize = 36.dp,
            onClick = onPlayPause,
            modifier = Modifier.align(Alignment.Center)
        )

        // Bottom scrim + Seekbar + Time + Speed + Mute + Fullscreen
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, overlayScrim.copy(alpha = 0.72f))))
                .padding(horizontal = if (preset == DesignPreset.COMPACT) 4.dp else 10.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatPlaybackTime(displayedPositionMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = overlayInk
                )
                DesignAwarePlayerSeekbar(
                    fraction = sliderFraction,
                    enabled = durationMs > 0L,
                    isScrubbing = isScrubbing,
                    displayedPositionMs = displayedPositionMs,
                    scrubDeltaMs = if (isScrubbing) scrubTargetMs - scrubStartPositionMs else 0L,
                    onFractionChange = { fraction ->
                        if (!isScrubbing) {
                            scrubStartPositionMs = positionMs
                            isScrubbing = true
                            onScrubbingChanged(true)
                        }
                        scrubValue = fraction
                        val maxTarget = if (durationMs > 1_000L) durationMs - 1_000L else durationMs
                        val nextMs = (fraction.toDouble() * safeDuration.toDouble()).toLong().coerceIn(0L, maxTarget)
                        scrubTargetMs = nextMs
                        if (liveScrubEnabled) {
                            onScrubTo(nextMs)
                        }
                    },
                    onChangeFinished = { finalFraction ->
                        val maxTarget = if (durationMs > 1_000L) durationMs - 1_000L else durationMs
                        val target = (finalFraction.toDouble() * safeDuration.toDouble()).toLong().coerceIn(0L, maxTarget)
                        scrubValue = finalFraction
                        scrubTargetMs = target
                        isScrubbing = false
                        onScrubbingChanged(false)
                        onSeekTo(target)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                )
                Text(
                    text = formatPlaybackTime(durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = overlayInk.copy(alpha = 0.8f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onCycleSpeed)
                ) {
                    Text(
                        text = formatSpeedLabel(speed),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (abs(speed - 1.0f) > 0.01f) MaterialTheme.colorScheme.primary else overlayInk,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                IconButton(onClick = onToggleMute, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = if (isMuted) OvsIcons.volumeOff() else OvsIcons.volumeUp(),
                        contentDescription = "Mute",
                        tint = if (isMuted) MaterialTheme.colorScheme.error else overlayInk,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onEnterFullscreen, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = OvsIcons.fullscreen(),
                        contentDescription = "Fullscreen",
                        tint = overlayInk,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PortraitCompanionPanel(
    media: PlaybackMedia,
    engineState: PlaybackEngineState,
    abRepeatState: AbRepeatState,
    sleepRemainingMs: Long?,
    bluetoothSyncBannerMs: Long?,
    resumedPastOneMinute: Boolean,
    onResumeFromBeginning: () -> Unit,
    onOpenTracksAndSubtitles: () -> Unit,
    onOpenSoundAndEq: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onCycleAbRepeat: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onToggleMute: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 14.dp)
    ) {
        // 1. Video Title + Factual Specs Pill
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = media.title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(8.dp))

            val w = engineState.videoWidth.takeIf { it > 0 } ?: media.width
            val h = engineState.videoHeight.takeIf { it > 0 } ?: media.height
            val resTag = if (w > 0 && h > 0) "${minOf(w, h)}p" else null
            val codecAndDepth = listOfNotNull(
                engineState.videoCodec?.uppercase(Locale.US)?.takeIf { it.isNotBlank() },
                engineState.videoBitDepth?.takeIf { it.isNotBlank() }
            ).joinToString(" ")
            val sizeTag = media.sizeBytes.takeIf { it > 0L }?.let { Formatter.formatShortFileSize(context, it) }
            val specsText = listOfNotNull(resTag, codecAndDepth.takeIf { it.isNotEmpty() }, sizeTag).joinToString(" • ")

            if (specsText.isNotBlank() || bluetoothSyncBannerMs != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (specsText.isNotBlank()) {
                        Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                            Text(
                                text = specsText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                    bluetoothSyncBannerMs?.let { btDelay ->
                        Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                            Text(
                                text = "BT Sync ${if (btDelay >= 0) "+${btDelay}ms" else "${btDelay}ms"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Quick Action Pill Row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (resumedPastOneMinute) {
                item {
                    CompanionActionPill(
                        icon = Icons.Rounded.Replay,
                        label = "Start from 0:00",
                        active = true,
                        onClick = onResumeFromBeginning
                    )
                }
            }
            item {
                CompanionActionPill(
                    icon = Icons.Rounded.Subtitles,
                    label = "Tracks & Subtitles",
                    active = false,
                    onClick = onOpenTracksAndSubtitles
                )
            }
            item {
                CompanionActionPill(
                    icon = Icons.Rounded.GraphicEq,
                    label = "Sound & EQ",
                    active = !engineState.soundSettings.isEqDefault,
                    onClick = onOpenSoundAndEq
                )
            }
            item {
                CompanionActionPill(
                    icon = Icons.Rounded.AspectRatio,
                    label = engineState.aspectRatioMode.label,
                    active = engineState.aspectRatioMode != AspectRatioMode.FIT,
                    onClick = onCycleAspectRatio
                )
            }
            item {
                CompanionActionPill(
                    icon = Icons.Rounded.Repeat,
                    label = when {
                        abRepeatState.isActive -> "A-B Looping"
                        abRepeatState.pointAMs != null -> "Set B"
                        else -> "A-B Loop"
                    },
                    active = abRepeatState.pointAMs != null,
                    onClick = onCycleAbRepeat
                )
            }
            item {
                CompanionActionPill(
                    icon = Icons.Rounded.Timer,
                    label = sleepRemainingMs?.let { formatPlaybackTime(it) } ?: "Sleep Timer",
                    active = sleepRemainingMs != null,
                    onClick = onOpenSleepTimer
                )
            }
            item {
                CompanionActionPill(
                    icon = if (engineState.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    label = if (engineState.isMuted) "Muted" else "Mute",
                    active = engineState.isMuted,
                    onClick = onToggleMute
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 3. Current Folder / Queue List (NO suggested videos)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = media.sourceInfo.bucketDisplayName ?: "Current Queue",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${media.queueIndex + 1} / ${media.queueList.size}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(media.queueList, key = { idx, item -> "companion_${idx}_${item.id}" }) { idx, qItem ->
                val isPlayingItem = idx == media.queueIndex
                val designStyle = LocalDesignStyle.current
                val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable { onPlayQueueIndex(idx) },
                    shape = cardShape,
                    color = cardSurfaceColorFor(designStyle, isSelected = isPlayingItem),
                    border = cardBorderFor(designStyle, isSelected = isPlayingItem)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isPlayingItem) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = qItem.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isPlayingItem) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isPlayingItem) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatPlaybackTime(qItem.durationMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val designStyle = LocalDesignStyle.current
    val chipShape = RoundedCornerShape(designStyle.chipCornerRadius)
    Surface(
        shape = chipShape,
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainer,
        border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else cardBorderFor(designStyle),
        modifier = Modifier
            .clip(chipShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun StartFromZeroPill(
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Replay,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "Start from 0:00",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun ColorOsTheaterHudOverlay(
    title: String,
    isEffectivelyAudioOnly: Boolean,
    isPipAllowed: Boolean,
    status: PlaybackStatus,
    isSoftwareDecoder: Boolean,
    positionMs: Long,
    durationMs: Long,
    isSeekable: Boolean,
    liveScrubEnabled: Boolean,
    aspectRatioMode: AspectRatioMode,
    isMuted: Boolean,
    softwareVolumePercent: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    abRepeatState: AbRepeatState,
    sleepRemainingMs: Long?,
    bluetoothSyncBannerMs: Long?,
    resumedPastOneMinute: Boolean,
    onScrubbingChanged: (Boolean) -> Unit,
    onBackMinimize: () -> Unit,
    onBackExitFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onTryHardwareAgain: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenMore: () -> Unit,
    onLockControls: () -> Unit,
    onScrubTo: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onClearAbRepeat: () -> Unit,
    onResumeFromBeginning: () -> Unit,
    onQuickRotate: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenVolumeBoost: () -> Unit,
    decoderLabel: String = "HW",
    onOpenAudio: () -> Unit = {},
    onOpenSubtitles: () -> Unit = {},
    onCycleDecoder: () -> Unit = {}
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var scrubTargetMs by remember { mutableStateOf(0L) }
    var scrubStartPositionMs by remember { mutableStateOf(0L) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val sliderFraction = if (isScrubbing) scrubValue else (positionMs.toDouble() / safeDuration.toDouble()).toFloat().coerceIn(0f, 1f)
    val displayedPositionMs = if (isScrubbing) scrubTargetMs else positionMs

    val preset = LocalDesignStyle.current.preset
    val overlayInk = Color.White
    val overlayScrim = Color.Black
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(overlayScrim.copy(alpha = 0.70f), Color.Transparent)))
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackMinimize,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(OvsIcons.back(), contentDescription = "Back", tint = overlayInk)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = overlayInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            )
            if (isSoftwareDecoder && !isEffectivelyAudioOnly) {
                SoftwareDecoderHudPill(onClick = onTryHardwareAgain)
                Spacer(modifier = Modifier.width(4.dp))
            }
            if (isPipAllowed) {
                IconButton(onClick = onEnterPip) {
                    Icon(OvsIcons.pip(), contentDescription = "Floating Window", tint = overlayInk)
                }
            }
            IconButton(onClick = onOpenQueue) {
                Icon(OvsIcons.queue(), contentDescription = "Playlist Queue", tint = overlayInk)
            }
            PlayerStyledMoreButton(onClick = onOpenMore)
        }

        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .displayCutoutPadding()
                .padding(start = 16.dp)
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onLockControls)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(OvsIcons.vault(), contentDescription = "Lock screen", tint = overlayInk, modifier = Modifier.size(20.dp))
            }
        }

        if (preset == DesignPreset.CINEMA) {
            PlayerTransportCluster(
                isPlaying = status == PlaybackStatus.PLAYING,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                primarySize = 70.dp,
                secondarySize = 48.dp,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, overlayScrim.copy(alpha = 0.60f))))
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (resumedPastOneMinute) {
                    StartFromZeroPill(onClick = onResumeFromBeginning)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                if (abRepeatState.pointAMs != null) {
                    val abText = if (abRepeatState.pointBMs != null) {
                        "A [${formatPlaybackTime(abRepeatState.pointAMs)}] ⇄ B [${formatPlaybackTime(abRepeatState.pointBMs)}]"
                    } else {
                        "A [${formatPlaybackTime(abRepeatState.pointAMs)}] → Tap A-B for B"
                    }
                    Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = abText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear A-B Repeat",
                                tint = overlayInk,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable(onClick = onClearAbRepeat)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }

                sleepRemainingMs?.let { rem ->
                    Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)) {
                        Text(
                            text = "Sleep in ${formatPlaybackTime(rem)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }

                bluetoothSyncBannerMs?.let { btDelay ->
                    Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.BluetoothAudio, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "BT Sync: ${if (btDelay >= 0) "+${btDelay}ms" else "${btDelay}ms"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = overlayInk
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatPlaybackTime(displayedPositionMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = overlayInk
                )
                DesignAwarePlayerSeekbar(
                    fraction = sliderFraction,
                    enabled = durationMs > 0L,
                    isScrubbing = isScrubbing,
                    displayedPositionMs = displayedPositionMs,
                    scrubDeltaMs = if (isScrubbing) scrubTargetMs - scrubStartPositionMs else 0L,
                    onFractionChange = { fraction ->
                        if (!isScrubbing) {
                            scrubStartPositionMs = positionMs
                            isScrubbing = true
                            onScrubbingChanged(true)
                        }
                        scrubValue = fraction
                        val maxTarget = if (durationMs > 1_000L) durationMs - 1_000L else durationMs
                        val nextMs = (fraction.toDouble() * safeDuration.toDouble()).toLong().coerceIn(0L, maxTarget)
                        scrubTargetMs = nextMs
                        if (liveScrubEnabled) {
                            onScrubTo(nextMs)
                        }
                    },
                    onChangeFinished = { finalFraction ->
                        val maxTarget = if (durationMs > 1_000L) durationMs - 1_000L else durationMs
                        val target = (finalFraction.toDouble() * safeDuration.toDouble()).toLong().coerceIn(0L, maxTarget)
                        scrubValue = finalFraction
                        scrubTargetMs = target
                        isScrubbing = false
                        onScrubbingChanged(false)
                        onSeekTo(target)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = if (preset == DesignPreset.COMPACT) 4.dp else 8.dp)
                )
                Text(
                    text = formatPlaybackTime(durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = overlayInk.copy(alpha = 0.8f)
                )
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(onClick = onQuickRotate, modifier = Modifier.size(36.dp)) {
                    Icon(OvsIcons.rotate(), contentDescription = "Rotate", tint = overlayInk, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onBackExitFullscreen, modifier = Modifier.size(36.dp)) {
                    Icon(OvsIcons.fullscreenExit(), contentDescription = "Exit fullscreen", tint = overlayInk, modifier = Modifier.size(21.dp))
                }
            }

            val bottomControlsContent: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (preset == DesignPreset.MODERN) {
                                Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            } else {
                                Modifier
                            }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (!isEffectivelyAudioOnly) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onCycleAspectRatio)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(OvsIcons.aspectRatio(), contentDescription = "Aspect Ratio", tint = overlayInk, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(aspectRatioMode.label, style = MaterialTheme.typography.labelSmall, color = overlayInk)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(64.dp))
                    }

                    when (preset) {
                        DesignPreset.CINEMA -> {
                            // Play/Pause is centered in Cinema; keep quick Fit + Sound/EQ prominent
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        DesignPreset.COMPACT -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PlayerStyledControlButton(
                                    icon = if (status == PlaybackStatus.PLAYING) OvsIcons.pause() else OvsIcons.play(),
                                    contentDescription = "Play/Pause",
                                    isPrimary = true,
                                    buttonSize = 40.dp,
                                    iconSize = 26.dp,
                                    onClick = onPlayPause
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onOpenAudio)
                                ) {
                                    Text(
                                        text = "Audio",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = overlayInk,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onOpenSubtitles)
                                ) {
                                    Text(
                                        text = "Sub",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = overlayInk,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onCycleDecoder)
                                ) {
                                    Text(
                                        text = decoderLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        else -> {
                            PlayerTransportCluster(
                                isPlaying = status == PlaybackStatus.PLAYING,
                                hasPrevious = hasPrevious,
                                hasNext = hasNext,
                                primarySize = 50.dp,
                                secondarySize = 40.dp,
                                onPrevious = onPrevious,
                                onPlayPause = onPlayPause,
                                onNext = onNext
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onToggleMute, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = if (isMuted) OvsIcons.volumeOff() else OvsIcons.volumeUp(),
                                contentDescription = "Mute",
                                tint = if (isMuted) MaterialTheme.colorScheme.error else overlayInk,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenVolumeBoost)
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = OvsIcons.eq(),
                                contentDescription = "Sound and EQ",
                                tint = if (!isMuted && softwareVolumePercent > 100) MaterialTheme.colorScheme.primary else overlayInk,
                                modifier = Modifier.size(20.dp)
                            )
                            if (!isMuted && softwareVolumePercent > 100) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("${softwareVolumePercent}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            if (preset == DesignPreset.MODERN) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    bottomControlsContent()
                }
            } else {
                bottomControlsContent()
            }
        }
    }
}

@Composable
private fun SoftwareDecoderHudPill(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = "SW • Try HW",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdaptiveRightDrawerOrSheet(
    isLandscape: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val designStyle = LocalDesignStyle.current
    val drawerScrim = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f)
    val drawerSurface = sheetSurfaceColorFor(designStyle)
    val drawerBorder = sheetBorderFor(designStyle)
    if (isLandscape) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(drawerScrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(vertical = 8.dp, horizontal = 10.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Surface(
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(designStyle.sheetCornerRadius),
                color = drawerSurface,
                border = drawerBorder
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 12.dp),
                    content = content
                )
            }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            shape = RoundedCornerShape(
                topStart = designStyle.sheetCornerRadius,
                topEnd = designStyle.sheetCornerRadius
            ),
            containerColor = drawerSurface,
            scrimColor = drawerScrim
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(max = 560.dp),
                content = content
            )
        }
    }
}

@Composable
private fun PlaylistQueueDrawerSheet(
    isLandscape: Boolean,
    media: PlaybackMedia,
    onDismiss: () -> Unit,
    onSelectIndex: (Int) -> Unit
) {
    val designStyle = LocalDesignStyle.current
    AdaptiveRightDrawerOrSheet(isLandscape = isLandscape, onDismiss = onDismiss) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Playlist (${media.queueList.size})", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            IconButton(onClick = onDismiss) { Icon(OvsIcons.close(), contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 460.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(media.queueList, key = { idx, item -> "${idx}_${item.id}" }) { idx, qItem ->
                val isPlaying = idx == media.queueIndex
                val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
                Surface(
                    shape = cardShape,
                    color = cardSurfaceColorFor(designStyle, isSelected = isPlaying),
                    border = cardBorderFor(designStyle, isSelected = isPlaying),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .clickable { onSelectIndex(idx) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${idx + 1}", style = MaterialTheme.typography.labelMedium, color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(26.dp))
                        Text(
                            text = qItem.title,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(formatPlaybackTime(qItem.durationMs), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VolumeBoostDrawerSheet(
    isLandscape: Boolean,
    uiState: PlayerUiState,
    onDismiss: () -> Unit,
    onToggleMute: () -> Unit,
    onVolumeBoostChanged: (Int) -> Unit,
    onAudioTrackSelected: (Int) -> Unit,
    onPickExternalAudio: () -> Unit = {},
    onRemoveExternalAudio: () -> Unit = {},
    onSeekToZero: () -> Unit = {},
    onSoundProfileSelected: (SoundProfilePreset) -> Unit,
    onAudioChannelModeSelected: (AudioChannelMode) -> Unit,
    onResetSoundSettings: () -> Unit
) {
    val designStyle = LocalDesignStyle.current
    val engineState = uiState.engineState
    val sound = uiState.soundSettings
    AdaptiveRightDrawerOrSheet(isLandscape = isLandscape, onDismiss = onDismiss) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Audio, Boost & Profiles", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            IconButton(onClick = onDismiss) { Icon(OvsIcons.close(), contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val boost = engineState.softwareVolumePercent
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Software Boost", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (engineState.isMuted) "Muted" else if (boost > 100) "$boost% Boost" else "$boost%",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (engineState.isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = onToggleMute) { Text(if (engineState.isMuted) "Unmute" else "Mute") }
                    TextButton(enabled = boost != 100, onClick = { onVolumeBoostChanged(100) }) { Text("100%") }
                }
            }
            Slider(value = boost.toFloat(), onValueChange = { onVolumeBoostChanged(it.roundToInt()) }, valueRange = 100f..200f)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Channel & Profile", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                TextButton(onClick = onResetSoundSettings) { Text("Reset Sound") }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AudioChannelMode.entries.forEach { ch ->
                    val selected = sound.channelMode == ch
                    val chipShape = RoundedCornerShape(designStyle.chipCornerRadius)
                    Surface(
                        shape = chipShape,
                        color = cardSurfaceColorFor(designStyle, isSelected = selected),
                        border = cardBorderFor(designStyle, isSelected = selected),
                        modifier = Modifier
                            .weight(1f)
                            .clip(chipShape)
                            .clickable { onAudioChannelModeSelected(ch) }
                    ) {
                        Text(
                            text = ch.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(SoundProfilePreset.ORIGINAL, SoundProfilePreset.CLEAR_VOICE, SoundProfilePreset.BASS_BOOST, SoundProfilePreset.CINEMA).forEach { profile ->
                    FilterChip(selected = sound.profile == profile, onClick = { onSoundProfileSelected(profile) }, label = { Text(profile.label) })
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Audio Tracks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (engineState.audioTracks.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    engineState.audioTracks.forEach { track ->
                        FilterChip(selected = track.isSelected, onClick = { onAudioTrackSelected(track.id) }, label = { Text(track.displayLabel, maxLines = 1) })
                    }
                }
            }
            if (engineState.externalAudioUri != null &&
                engineState.externalAudioDurationMs > 0L &&
                engineState.positionMs >= engineState.externalAudioDurationMs
            ) {
                ExternalAudioShorterTrackBanner(
                    externalAudioDurationMs = engineState.externalAudioDurationMs,
                    hasEmbeddedAudio = engineState.audioTracks.any { !it.isExternal },
                    onSeekToZero = onSeekToZero,
                    onSwitchToEmbedded = {
                        val embedded = engineState.audioTracks.firstOrNull { !it.isExternal }
                        if (embedded != null) onAudioTrackSelected(embedded.id) else onRemoveExternalAudio()
                    }
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPickExternalAudio()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add External Audio", maxLines = 1)
                }
                if (engineState.externalAudioUri != null) {
                    OutlinedButton(onClick = onRemoveExternalAudio) {
                        Text("Remove External Audio", maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSettingsDrawerSheet(
    isLandscape: Boolean,
    initialPage: SettingsDrawerPage,
    uiState: PlayerUiState,
    onDismiss: () -> Unit,
    onToggleAudioOnly: () -> Unit,
    onCycleAbRepeat: () -> Unit,
    onClearAbRepeat: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onSleepTimerSelected: (SleepTimerOption) -> Unit,
    onCustomSleepTimerSelected: (Int) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onAspectRatioSelected: (AspectRatioMode) -> Unit,
    onBackgroundPlayToggled: (Boolean) -> Unit,
    onAutoPipOnExitToggled: (Boolean) -> Unit,
    onSubtitlesMasterToggled: (Boolean) -> Unit,
    onSubtitleTrackSelected: (Int) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onRemoveExternalSubtitle: () -> Unit = {},
    onSubtitleAppearanceChanged: (SubtitleAppearanceOverrides) -> Unit = {},
    onSubtitleDelayChanged: (Long) -> Unit,
    onSubtitleDelaySet: (Long) -> Unit = {},
    onSubtitleDelayReset: () -> Unit,
    onAudioTrackSelected: (Int) -> Unit,
    onPickExternalAudio: () -> Unit = {},
    onRemoveExternalAudio: () -> Unit = {},
    onSeekToZero: () -> Unit = {},
    onToggleMute: () -> Unit,
    onSoftwareVolumeBoostChanged: (Int) -> Unit,
    onBluetoothAutoSyncToggled: (Boolean) -> Unit,
    onBluetoothDelayChanged: (Long) -> Unit,
    onSoundProfileSelected: (SoundProfilePreset) -> Unit,
    onAudioChannelModeSelected: (AudioChannelMode) -> Unit,
    onSoundEqualizerBandChanged: (Int, Float) -> Unit,
    onSoundPreampChanged: (Float) -> Unit,
    onResetSoundSettings: () -> Unit,
    onAudioDelayChanged: (Long) -> Unit,
    onAudioDelaySet: (Long) -> Unit = {},
    onAudioDelayReset: () -> Unit,
    onAutoRotateToggled: (Boolean) -> Unit,
    onAutoResumeToggled: (Boolean) -> Unit,
    onDoubleTapSeekSelected: (Int) -> Unit,
    onLiveScrubToggled: (Boolean) -> Unit,
    onResumeAfterReturnToggled: (Boolean) -> Unit,
    onJumpToTime: (Long) -> Unit,
    onBrightnessGestureToggled: (Boolean) -> Unit,
    onVolumeGestureToggled: (Boolean) -> Unit,
    onHorizontalSeekGestureToggled: (Boolean) -> Unit,
    onSwitchDecoderMode: (DecoderMode) -> Unit,
    onCaptureScreenshot: () -> Unit,
    onShareCurrentMedia: () -> Unit,
    onDeleteCurrentMedia: () -> Unit
) {
    val context = LocalContext.current
    val designStyle = LocalDesignStyle.current
    val media = uiState.media ?: return
    val engineState = uiState.engineState
    var currentPage by remember(initialPage) { mutableStateOf(initialPage) }
    var showSleepTimerRow by remember { mutableStateOf(uiState.sleepTimerState.option != SleepTimerOption.OFF) }
    var showJumpToTimeDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var customTimerMinutes by remember(uiState.sleepTimerState.customMinutes) {
        mutableIntStateOf(uiState.sleepTimerState.customMinutes)
    }

    AdaptiveRightDrawerOrSheet(isLandscape = isLandscape, onDismiss = onDismiss) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = media.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(OvsIcons.close(), contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        val tabContainerShape = RoundedCornerShape(
            if (designStyle.sheetStyle == SheetVisualStyle.PILL_TABS) 999.dp else designStyle.cardCornerRadius
        )
        val tabItemShape = RoundedCornerShape(
            if (designStyle.sheetStyle == SheetVisualStyle.PILL_TABS) 999.dp else designStyle.chipCornerRadius
        )
        Surface(
            shape = tabContainerShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = cardBorderFor(designStyle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SettingsDrawerPage.entries.forEach { tab ->
                    val selected = currentPage == tab
                    Surface(
                        shape = tabItemShape,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .clip(tabItemShape)
                            .clickable { currentPage = tab }
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (currentPage) {
                SettingsDrawerPage.PLAYBACK -> {
                    Text("Speed", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SPEED_OPTIONS.forEach { spd ->
                            val selected = abs(engineState.speed - spd) < 0.01f
                            val optionShape = RoundedCornerShape(designStyle.cardCornerRadius)
                            Surface(
                                shape = optionShape,
                                color = cardSurfaceColorFor(designStyle, isSelected = selected),
                                border = cardBorderFor(designStyle, isSelected = selected),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(optionShape)
                                    .clickable { onSpeedSelected(spd) }
                            ) {
                                Text(
                                    text = formatSpeedLabel(spd),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.padding(vertical = 9.dp)
                                )
                            }
                        }
                    }

                    if (!media.isAudioOnly) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Decoder", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                text = "Saved per file",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(DecoderMode.HW to "HW",
                                DecoderMode.HW_COMPAT to "HW+",
                                DecoderMode.SW to "SW"
                            ).forEach { (mode, label) ->
                                val selected = engineState.decoderMode == mode
                                val optionShape = RoundedCornerShape(designStyle.cardCornerRadius)
                                Surface(
                                    shape = optionShape,
                                    color = cardSurfaceColorFor(designStyle, isSelected = selected),
                                    border = cardBorderFor(designStyle, isSelected = selected),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(optionShape)
                                        .clickable {
                                            onSwitchDecoderMode(mode)
                                            onDismiss()
                                        }
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 9.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickActionTile(
                            icon = OvsIcons.repeat(),
                            label = when {
                                uiState.abRepeatState.isActive -> "A-B On"
                                uiState.abRepeatState.pointAMs != null -> "Set B"
                                else -> "A-B Loop"
                            },
                            active = uiState.abRepeatState.pointAMs != null,
                            onClick = onCycleAbRepeat,
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            icon = OvsIcons.repeat(),
                            label = uiState.repeatMode.label,
                            active = uiState.repeatMode != RepeatMode.OFF,
                            onClick = onCycleRepeatMode,
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            icon = OvsIcons.timer(),
                            label = uiState.sleepTimerState.remainingMs?.let { formatPlaybackTime(it) }
                                ?: if (uiState.sleepTimerState.option == SleepTimerOption.END_OF_MEDIA) "End"
                                else "Sleep",
                            active = uiState.sleepTimerState.option != SleepTimerOption.OFF,
                            onClick = { showSleepTimerRow = !showSleepTimerRow },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (uiState.abRepeatState.pointAMs != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (uiState.abRepeatState.pointBMs != null) {
                                    "Looping ${formatPlaybackTime(uiState.abRepeatState.pointAMs)} ⇄ ${formatPlaybackTime(uiState.abRepeatState.pointBMs)}"
                                } else {
                                    "Point A set at ${formatPlaybackTime(uiState.abRepeatState.pointAMs)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(onClick = onClearAbRepeat) { Text("Clear") }
                        }
                    }

                    if (showSleepTimerRow) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                SleepTimerOption.OFF to "Off",
                                SleepTimerOption.MIN_15 to "15m",
                                SleepTimerOption.MIN_30 to "30m",
                                SleepTimerOption.MIN_60 to "60m",
                                SleepTimerOption.END_OF_MEDIA to "End"
                            ).forEach { (opt, label) ->
                                FilterChip(
                                    selected = uiState.sleepTimerState.option == opt,
                                    onClick = { onSleepTimerSelected(opt) },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Custom: ${customTimerMinutes}m",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(82.dp)
                            )
                            Slider(
                                value = customTimerMinutes.toFloat(),
                                onValueChange = { customTimerMinutes = it.roundToInt().coerceIn(1, 180) },
                                valueRange = 1f..180f,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = { onCustomSleepTimerSelected(customTimerMinutes) }) { Text("Set") }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DrawerSwitchRow("Background play", uiState.backgroundPlayEnabled, onBackgroundPlayToggled)
                }

                SettingsDrawerPage.AUDIO -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Audio Track", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        ActiveAudioFormatBadge(engineState = engineState)
                    }
                    if (engineState.audioTracks.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            engineState.audioTracks.forEach { track ->
                                FilterChip(
                                    selected = track.isSelected,
                                    onClick = { onAudioTrackSelected(track.id) },
                                    label = { Text(track.displayLabel, maxLines = 1) }
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "No embedded audio tracks in this video.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onPickExternalAudio()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add External Audio")
                    }
                    if (engineState.externalAudioUri != null) {
                        OutlinedButton(onClick = onRemoveExternalAudio, modifier = Modifier.fillMaxWidth()) {
                            Text("Remove External Audio")
                        }
                    }
                    if (engineState.externalAudioUri != null &&
                        engineState.externalAudioDurationMs > 0L &&
                        engineState.positionMs >= engineState.externalAudioDurationMs
                    ) {
                        ExternalAudioShorterTrackBanner(
                            externalAudioDurationMs = engineState.externalAudioDurationMs,
                            hasEmbeddedAudio = engineState.audioTracks.any { !it.isExternal },
                            onSeekToZero = onSeekToZero,
                            onSwitchToEmbedded = {
                                val embedded = engineState.audioTracks.firstOrNull { !it.isExternal }
                                if (embedded != null) onAudioTrackSelected(embedded.id) else onRemoveExternalAudio()
                            }
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    val boost = engineState.softwareVolumePercent
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Volume Boost (${if (engineState.isMuted) "Muted" else "$boost%"})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onToggleMute) { Text(if (engineState.isMuted) "Unmute" else "Mute") }
                            TextButton(enabled = boost != 100, onClick = { onSoftwareVolumeBoostChanged(100) }) { Text("100%") }
                        }
                    }
                    Slider(
                        value = boost.toFloat(),
                        onValueChange = { onSoftwareVolumeBoostChanged(it.roundToInt()) },
                        valueRange = 100f..200f
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AudioDelaySyncControl(
                        delayMs = engineState.audioDelayMs,
                        isPassthrough = engineState.isAudioPassthrough,
                        onStep = onAudioDelayChanged,
                        onSet = onAudioDelaySet,
                        onReset = onAudioDelayReset
                    )
                    DrawerSwitchRow(
                        "Bluetooth Sync (${uiState.bluetoothAudioDelayMs}ms)",
                        uiState.bluetoothAutoSyncEnabled,
                        onBluetoothAutoSyncToggled
                    )
                    Slider(
                        value = uiState.bluetoothAudioDelayMs.toFloat(),
                        onValueChange = { onBluetoothDelayChanged((it / 10f).roundToInt() * 10L) },
                        valueRange = -500f..500f
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val sound = uiState.soundSettings
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Channel & EQ", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        TextButton(onClick = onResetSoundSettings) { Text("Reset") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AudioChannelMode.entries.forEach { ch ->
                            val selected = sound.channelMode == ch
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onAudioChannelModeSelected(ch) }
                            ) {
                                Text(
                                    text = ch.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            SoundProfilePreset.ORIGINAL,
                            SoundProfilePreset.CLEAR_VOICE,
                            SoundProfilePreset.BASS_BOOST,
                            SoundProfilePreset.CINEMA
                        ).forEach { profile ->
                            FilterChip(
                                selected = sound.profile == profile,
                                onClick = { onSoundProfileSelected(profile) },
                                label = { Text(profile.label) }
                            )
                        }
                    }
                    CompactEqSlider("Preamp", sound.preampDb, onSoundPreampChanged)
                    SoundSettings.BAND_LABELS.forEachIndexed { idx, bandLabel ->
                        CompactEqSlider(bandLabel, sound.bandsDb.getOrElse(idx) { 0f }) {
                            onSoundEqualizerBandChanged(idx, it)
                        }
                    }
                }

                SettingsDrawerPage.SUBTITLES -> {
                    DrawerSwitchRow(
                        "Subtitles ON / OFF",
                        uiState.subtitlesEnabled && engineState.selectedSubtitleTrackId != null,
                        onSubtitlesMasterToggled
                    )
                    if (engineState.subtitleTracks.isNotEmpty()) {
                        Text("Subtitle Track", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            engineState.subtitleTracks.forEach { track ->
                                val label = track.language?.let { "${track.displayLabel} ($it)" } ?: track.displayLabel
                                FilterChip(
                                    selected = track.isSelected,
                                    onClick = { onSubtitleTrackSelected(track.id) },
                                    label = { Text(label, maxLines = 1) }
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "No embedded subtitle tracks in this video.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onPickExternalSubtitle()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add External Subtitle")
                    }
                    if (engineState.externalSubtitleUri != null) {
                        OutlinedButton(onClick = onRemoveExternalSubtitle, modifier = Modifier.fillMaxWidth()) {
                            Text("Remove External Subtitle")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SubtitleDelaySyncControl(
                        delayMs = engineState.subtitleDelayMs,
                        onStep = onSubtitleDelayChanged,
                        onSet = onSubtitleDelaySet,
                        onReset = onSubtitleDelayReset
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SubtitleAppearanceControls(
                        style = uiState.subtitleStyle,
                        onStyleChanged = onSubtitleAppearanceChanged
                    )
                }

                SettingsDrawerPage.MORE -> {
                    if (!uiState.isEffectiveAudioOnly) {
                        Text("Aspect Ratio", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                AspectRatioMode.FIT,
                                AspectRatioMode.FILL,
                                AspectRatioMode.CROP,
                                AspectRatioMode.ORIGINAL
                            ).forEach { mode ->
                                val selected = engineState.aspectRatioMode == mode
                                val optionShape = RoundedCornerShape(designStyle.cardCornerRadius)
                                Surface(
                                    shape = optionShape,
                                    color = cardSurfaceColorFor(designStyle, isSelected = selected),
                                    border = cardBorderFor(designStyle, isSelected = selected),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(optionShape)
                                        .clickable { onAspectRatioSelected(mode) }
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!uiState.isEffectiveAudioOnly && !uiState.isCurrentMediaPrivate) {
                            QuickActionTile(
                                icon = OvsIcons.cameraAlt(),
                                label = "Screenshot",
                                active = false,
                                onClick = onCaptureScreenshot,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (!uiState.isCurrentMediaPrivate) {
                            QuickActionTile(
                                icon = OvsIcons.share(),
                                label = "Share",
                                active = false,
                                onClick = {
                                    onDismiss()
                                    onShareCurrentMedia()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        QuickActionTile(
                            icon = OvsIcons.headphones(),
                            label = "Audio Only",
                            active = uiState.isEffectiveAudioOnly,
                            enabled = !media.isAudioOnly,
                            onClick = onToggleAudioOnly,
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            icon = OvsIcons.delete(),
                            label = "Delete",
                            active = false,
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (engineState.durationMs > 0L && engineState.isSeekable) {
                        OutlinedButton(
                            onClick = { showJumpToTimeDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Jump to time (exact seek)")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DrawerSwitchRow("Auto floating window on exit", uiState.autoPipOnExit, onAutoPipOnExitToggled)
                    DrawerSwitchRow("Auto-rotate with device", uiState.autoRotateEnabled, onAutoRotateToggled)
                    DrawerSwitchRow("Resume automatically", uiState.resumePlaybackAutomatically, onAutoResumeToggled)
                    DrawerSwitchRow("Resume playback after returning", uiState.resumePlaybackAfterReturn, onResumeAfterReturnToggled)
                    DrawerSwitchRow("Live scrub while dragging", uiState.liveScrubEnabled, onLiveScrubToggled)
                    DrawerSwitchRow("Brightness swipe", uiState.enableBrightnessGesture, onBrightnessGestureToggled)
                    DrawerSwitchRow("Volume swipe", uiState.enableVolumeGesture, onVolumeGestureToggled)
                    DrawerSwitchRow("Seek swipe", uiState.enableHorizontalSeekGesture, onHorizontalSeekGestureToggled)
                    Text("Double-tap skip", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 30).forEach { sec ->
                            FilterChip(
                                selected = uiState.doubleTapSeekSeconds == sec,
                                onClick = { onDoubleTapSeekSelected(sec) },
                                label = { Text("${sec}s") }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Video Stats & File Info", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    val totalDuration = engineState.durationMs.takeIf { it > 0L } ?: media.durationMs
                    val width = engineState.videoWidth.takeIf { it > 0 } ?: media.width
                    val height = engineState.videoHeight.takeIf { it > 0 } ?: media.height
                    val effectiveBitrate = engineState.streamBitrateBps ?: media.bitrate
                    val profileAndBits = listOfNotNull(
                        engineState.videoProfile?.takeIf { it.isNotBlank() },
                        engineState.videoBitDepth?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    Surface(
                        shape = RoundedCornerShape(designStyle.cardCornerRadius),
                        color = cardSurfaceColorFor(designStyle),
                        border = cardBorderFor(designStyle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CompactInfoPair("File", media.displayName)
                            engineState.containerFormat?.takeIf { it.isNotBlank() }?.let {
                                CompactInfoPair("Container", it)
                            }
                            CompactInfoPair("Size", Formatter.formatFileSize(context, media.sizeBytes))
                            CompactInfoPair("Duration", formatPlaybackTime(totalDuration))
                            if (!media.isAudioOnly) {
                                CompactInfoPair("Resolution", if (width > 0 && height > 0) "${width}×${height}" else "Unknown")
                                CompactInfoPair("Video Codec", engineState.videoCodec ?: "Unknown")
                                if (profileAndBits.isNotEmpty()) {
                                    CompactInfoPair("Profile / Depth", profileAndBits)
                                }
                                engineState.frameRateFps?.let { fps ->
                                    CompactInfoPair("Frame Rate", String.format(Locale.US, "%.2f fps", fps))
                                }
                                effectiveBitrate?.takeIf { it > 0L }?.let { br ->
                                    CompactInfoPair("Bitrate", "${br / 1_000L} kbps")
                                }
                                CompactInfoPair(
                                    "Decoder",
                                    buildString {
                                        append(engineState.decoderMode.label)
                                        if (engineState.perFileDecoderOverride) append(" (Per-file)")
                                    }
                                )
                            }
                            CompactInfoPair("Audio Codec", engineState.audioCodec ?: "Unknown")
                            CompactInfoPair("Location", media.sourceInfo.displayLocation)
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        val sizeText = Formatter.formatFileSize(context, media.sizeBytes.coerceAtLeast(0L))
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Delete file permanently?", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "\"${media.displayName}\" ($sizeText) will be permanently removed from storage.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDismiss()
                        onDeleteCurrentMedia()
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showJumpToTimeDialog) {
        JumpToTimeDialog(
            currentPositionMs = engineState.positionMs,
            durationMs = engineState.durationMs.takeIf { it > 0L } ?: media.durationMs,
            onDismiss = { showJumpToTimeDialog = false },
            onConfirmJump = { targetMs ->
                showJumpToTimeDialog = false
                onJumpToTime(targetMs)
            }
        )
    }
}

@Composable
private fun JumpToTimeDialog(
    currentPositionMs: Long,
    durationMs: Long,
    onDismiss: () -> Unit,
    onConfirmJump: (Long) -> Unit
) {
    val maxTarget = if (durationMs > 1_000L) durationMs - 1_000L else durationMs.coerceAtLeast(0L)
    var input by remember { mutableStateOf(formatPlaybackTime(currentPositionMs)) }
    val parsedMs = remember(input, maxTarget) { parseJumpTimeInputMs(input, maxTarget) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Jump to time", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Duration: ${formatPlaybackTime(durationMs)} (mm:ss or hh:mm:ss)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    placeholder = { Text("e.g. 12:30 or 1:05:00") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsedMs != null,
                onClick = { parsedMs?.let(onConfirmJump) }
            ) {
                Text("Jump")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun parseJumpTimeInputMs(raw: String, maxTargetMs: Long): Long? {
    val parts = raw.trim().split(':').map { it.trim() }
    if (parts.isEmpty() || parts.size > 3) return null
    val nums = parts.map { it.toLongOrNull() ?: return null }
    if (nums.any { it < 0L }) return null
    val totalSec = when (nums.size) {
        1 -> nums[0]
        2 -> nums[0] * 60L + nums[1]
        else -> nums[0] * 3600L + nums[1] * 60L + nums[2]
    }
    return (totalSec * 1_000L).coerceIn(0L, maxTargetMs)
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    Surface(
        modifier = modifier
            .clip(cardShape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = cardShape,
        color = cardSurfaceColorFor(designStyle, isSelected = active),
        border = cardBorderFor(designStyle, isSelected = active)
    ) {
        Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    active -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    active -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DrawerSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CompactEqSlider(label: String, dbValue: Float, onValueChange: (Float) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(54.dp))
        Slider(value = dbValue.coerceIn(-12f, 12f), onValueChange = onValueChange, valueRange = -12f..12f, modifier = Modifier.weight(1f))
        Text(String.format(Locale.US, "%+.0fdB", dbValue), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, modifier = Modifier.width(42.dp))
    }
}

@Composable
private fun ExternalAudioShorterTrackBanner(
    externalAudioDurationMs: Long,
    hasEmbeddedAudio: Boolean,
    onSeekToZero: () -> Unit,
    onSwitchToEmbedded: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "External audio is shorter than current video position (0:00 – ${formatPlaybackTime(externalAudioDurationMs)})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onSeekToZero, modifier = Modifier.weight(1f)) {
                    Text("Seek to 0:00 to Preview", maxLines = 1)
                }
                if (hasEmbeddedAudio) {
                    OutlinedButton(onClick = onSwitchToEmbedded, modifier = Modifier.weight(1f)) {
                        Text("Switch to Embedded", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioDelaySyncControl(
    delayMs: Long,
    isPassthrough: Boolean,
    onStep: (Long) -> Unit,
    onSet: (Long) -> Unit,
    onReset: () -> Unit
) {
    var sliderPositionMs by remember(delayMs) { mutableStateOf(delayMs.coerceIn(-5_000L, 5_000L)) }
    val formattedDelay = when {
        sliderPositionMs > 0L -> "+$sliderPositionMs ms"
        sliderPositionMs < 0L -> "$sliderPositionMs ms"
        else -> "0 ms"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Audio Delay", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(formattedDelay, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(enabled = !isPassthrough, onClick = { onStep(-50L) }) { Text("-50ms") }
                if (!isPassthrough && delayMs != 0L) {
                    FilledTonalButton(onClick = onReset) { Text("Reset (0 ms)") }
                } else {
                    TextButton(enabled = false, onClick = onReset) { Text("0 ms") }
                }
                OutlinedButton(enabled = !isPassthrough, onClick = { onStep(50L) }) { Text("+50ms") }
            }
        }
        Slider(
            value = sliderPositionMs.coerceIn(-5_000L, 5_000L).toFloat(),
            onValueChange = { raw ->
                val snapped = ((raw / 50f).roundToInt() * 50L).coerceIn(-5_000L, 5_000L)
                sliderPositionMs = snapped
            },
            onValueChangeFinished = {
                onSet(sliderPositionMs)
            },
            valueRange = -5000f..5000f,
            enabled = !isPassthrough
        )
        if (isPassthrough) {
            Text(
                text = "Audio delay unavailable in bitstream passthrough",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun ActiveAudioFormatBadge(engineState: PlaybackEngineState) {
    val parts = buildList {
        engineState.audioCodec?.takeIf { it.isNotBlank() }?.let { raw ->
            add(raw.substringAfter("audio/").uppercase(Locale.US))
        }
        if (engineState.audioChannelCount > 0) {
            add("${engineState.audioChannelCount}ch")
        }
        if (engineState.audioSampleRateHz > 0) {
            val khz = engineState.audioSampleRateHz / 1000.0
            val rateLabel = if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz)
            add(rateLabel)
        }
        add(if (engineState.isFfmpegAudioDecoder) "FFmpeg" else "HW")
    }
    if (parts.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = parts.joinToString(" • "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun SubtitleDelaySyncControl(
    delayMs: Long,
    onStep: (Long) -> Unit,
    onSet: (Long) -> Unit,
    onReset: () -> Unit
) {
    var sliderPositionMs by remember(delayMs) { mutableStateOf(delayMs.coerceIn(-10_000L, 10_000L)) }
    val formattedDelay = when {
        sliderPositionMs > 0L -> "+$sliderPositionMs ms"
        sliderPositionMs < 0L -> "$sliderPositionMs ms"
        else -> "0 ms"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Subtitle Delay", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(formattedDelay, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { onStep(-100L) }) { Text("-100ms") }
                if (delayMs != 0L) {
                    FilledTonalButton(onClick = onReset) { Text("Reset (0 ms)") }
                } else {
                    TextButton(enabled = false, onClick = onReset) { Text("0 ms") }
                }
                OutlinedButton(onClick = { onStep(100L) }) { Text("+100ms") }
            }
        }
        Slider(
            value = sliderPositionMs.coerceIn(-10_000L, 10_000L).toFloat(),
            onValueChange = { raw ->
                val snapped = ((raw / 100f).roundToInt() * 100L).coerceIn(-10_000L, 10_000L)
                sliderPositionMs = snapped
            },
            onValueChangeFinished = {
                onSet(sliderPositionMs)
            },
            valueRange = -10000f..10000f
        )
    }
}

@Composable
private fun CompactDelayRow(label: String, delayMs: Long, stepMs: Long, onStep: (Long) -> Unit, onReset: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(if (delayMs >= 0L) "+$delayMs ms" else "$delayMs ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onStep(-stepMs) }) { Text("-$stepMs") }
            TextButton(onClick = onReset) { Text("Reset") }
            OutlinedButton(onClick = { onStep(stepMs) }) { Text("+$stepMs") }
        }
    }
}

@Composable
private fun CompactInfoPair(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AudioOnlyModeOverlay(
    title: String,
    artist: String?,
    album: String?,
    isVideoRestorable: Boolean,
    onRestoreVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.AudioFile, contentDescription = "Audio-only mode", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(artist, album).joinToString(" • ")
            if (meta.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isVideoRestorable) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onRestoreVideo) { Text("Switch Back to Video") }
            }
        }
    }
}

@Composable
private fun PlaybackErrorOverlay(
    message: String,
    hasNext: Boolean,
    isAlreadySw: Boolean = false,
    isHeaderCorruptAtStart: Boolean = false,
    onRetry: () -> Unit,
    onRetryWithSw: () -> Unit = {},
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.90f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(44.dp))
                Spacer(modifier = Modifier.height(12.dp))
                Text("Playback Error", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Spacer(modifier = Modifier.height(8.dp))
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onClose) { Text("Close") }
                    if (!isHeaderCorruptAtStart) {
                        Button(onClick = onRetry) { Text("Retry") }
                        if (!isAlreadySw) {
                            OutlinedButton(onClick = onRetryWithSw) { Text("Use SW") }
                        }
                    }
                    if (hasNext) OutlinedButton(onClick = onNext) { Text("Next") }
                }
            }
        }
    }
}

private fun formatSpeedLabel(speed: Float): String {
    return if ((speed * 100f).roundToInt() % 10 == 0) {
        String.format(Locale.US, "%.1fx", speed)
    } else {
        String.format(Locale.US, "%.2fx", speed)
    }
}

private class DelegatingTextureView(context: Context) : TextureView(context) {
    var appSurfaceTextureListener: SurfaceTextureListener? = null
    private var playerSurfaceTextureListener: SurfaceTextureListener? = null

    private val dispatcher = object : SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            appSurfaceTextureListener?.onSurfaceTextureAvailable(surface, width, height)
            playerSurfaceTextureListener?.onSurfaceTextureAvailable(surface, width, height)
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
            appSurfaceTextureListener?.onSurfaceTextureSizeChanged(surface, width, height)
            playerSurfaceTextureListener?.onSurfaceTextureSizeChanged(surface, width, height)
        }

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            appSurfaceTextureListener?.onSurfaceTextureDestroyed(surface)
            return playerSurfaceTextureListener?.onSurfaceTextureDestroyed(surface) ?: true
        }

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
            appSurfaceTextureListener?.onSurfaceTextureUpdated(surface)
            playerSurfaceTextureListener?.onSurfaceTextureUpdated(surface)
        }
    }

    init {
        super.setSurfaceTextureListener(dispatcher)
    }

    override fun getSurfaceTextureListener(): SurfaceTextureListener? = playerSurfaceTextureListener

    override fun setSurfaceTextureListener(listener: SurfaceTextureListener?) {
        playerSurfaceTextureListener = listener
    }
}

private class TextureContainerTag(
    val textureView: DelegatingTextureView,
    val stListener: TextureView.SurfaceTextureListener,
    val updateLayout: (Int, Int, Float, AspectRatioMode) -> Unit,
    var lastReportedSurfaceTexture: SurfaceTexture? = null
)

private fun computeSurfaceLayoutSize(
    containerW: Int,
    containerH: Int,
    videoW: Int,
    videoH: Int,
    pixelAspect: Float,
    aspectRatioMode: AspectRatioMode
): Pair<Int, Int> {
    if (containerW <= 0 || containerH <= 0) return containerW to containerH
    if (videoW <= 0 || videoH <= 0) return containerW to containerH
    val sar = if (pixelAspect > 0.01f) pixelAspect else 1f
    val displayAspect = (videoW.toFloat() * sar) / videoH.toFloat()
    val containerAspect = containerW.toFloat() / containerH.toFloat()
    return when (aspectRatioMode) {
        AspectRatioMode.FIT -> {
            if (displayAspect > containerAspect) {
                containerW to (containerW / displayAspect).roundToInt().coerceAtLeast(1)
            } else {
                (containerH * displayAspect).roundToInt().coerceAtLeast(1) to containerH
            }
        }
        AspectRatioMode.FILL -> {
            if (displayAspect > containerAspect) {
                (containerH * displayAspect).roundToInt().coerceAtLeast(1) to containerH
            } else {
                containerW to (containerW / displayAspect).roundToInt().coerceAtLeast(1)
            }
        }
        AspectRatioMode.CROP -> {
            val targetAspect = 16f / 9f
            if (targetAspect > containerAspect) {
                containerW to (containerW / targetAspect).roundToInt().coerceAtLeast(1)
            } else {
                (containerH * targetAspect).roundToInt().coerceAtLeast(1) to containerH
            }
        }
        AspectRatioMode.STRETCH -> containerW to containerH
        AspectRatioMode.ORIGINAL -> {
            (videoW.toFloat() * sar).roundToInt().coerceAtLeast(1) to videoH
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleAppearanceControls(
    style: SubtitleAppearanceOverrides,
    onStyleChanged: (SubtitleAppearanceOverrides) -> Unit
) {
    val fontScale = style.fontScale ?: 1.0f
    val bgOpacity = style.backgroundOpacity ?: 0f
    val bottomMargin = style.bottomMarginDp ?: 20

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Subtitle Style", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        TextButton(onClick = { onStyleChanged(SubtitleAppearanceOverrides()) }) {
            Text("Reset")
        }
    }
    Text(
        text = "Font Scale (${String.format(Locale.US, "%.2fx", fontScale)})",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Slider(
        value = fontScale.coerceIn(0.75f, 2.0f),
        onValueChange = { raw ->
            val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(0.75f, 2.0f)
            onStyleChanged(style.copy(fontScale = snapped))
        },
        valueRange = 0.75f..2.0f
    )
    Text(
        text = "Text Color",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val colorOptions = listOf(
            null to "Native / Auto",
            0xFFFFFFFFL to "White",
            0xFFFFEB3BL to "Yellow",
            0xFF00E5FFL to "Cyan"
        )
        colorOptions.forEach { (argb, label) ->
            FilterChip(
                selected = style.textColorArgb == argb,
                onClick = { onStyleChanged(style.copy(textColorArgb = argb)) },
                label = { Text(label) }
            )
        }
    }
    Text(
        text = "Background Opacity (${(bgOpacity * 100f).roundToInt()}%)",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Slider(
        value = bgOpacity.coerceIn(0f, 1f),
        onValueChange = { raw ->
            val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(0f, 1f)
            onStyleChanged(style.copy(backgroundOpacity = snapped))
        },
        valueRange = 0f..1f
    )
    Text(
        text = "Bottom Margin (${if (style.bottomMarginDp != null) "${bottomMargin}dp" else "Auto"})",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Slider(
        value = bottomMargin.toFloat().coerceIn(0f, 120f),
        onValueChange = { raw ->
            onStyleChanged(style.copy(bottomMarginDp = raw.roundToInt().coerceIn(0, 120)))
        },
        valueRange = 0f..120f
    )
}

@Composable
private fun PlayerSubtitleOverlay(
    cues: List<Cue>,
    fallbackLines: List<String>,
    appearance: com.ovsplay.app.playback.engine.ResolvedSubtitleAppearance,
    isInPip: Boolean,
    bottomPadding: Dp,
    modifier: Modifier = Modifier
) {
    val baseSp = if (isInPip) 12f else 17f
    val fontSize = (baseSp * appearance.fontScale).sp
    val renderedText = if (cues.isNotEmpty()) {
        buildCueAnnotatedString(
            cues = cues,
            preserveNativeColor = appearance.useNativeTextColor
        )
    } else {
        AnnotatedString(fallbackLines.joinToString("\n"))
    }
    if (renderedText.text.isBlank()) return

    val bgColor = if (appearance.backgroundOpacity > 0f) {
        Color.Black.copy(alpha = appearance.backgroundOpacity)
    } else {
        Color.Transparent
    }

    Box(
        modifier = modifier.padding(
            start = if (isInPip) 8.dp else 24.dp,
            end = if (isInPip) 8.dp else 24.dp,
            bottom = bottomPadding
        ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Text(
            text = renderedText,
            color = Color(appearance.textColorArgb.toInt()),
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge.copy(
                shadow = Shadow(
                    color = Color.Black,
                    offset = Offset(0f, 1.5f),
                    blurRadius = 6f
                )
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(bgColor)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun buildCueAnnotatedString(
    cues: List<Cue>,
    preserveNativeColor: Boolean
): AnnotatedString = buildAnnotatedString {
    var appendedAny = false
    for (cue in cues) {
        val raw = cue.text ?: continue
        val trimmed = raw.toString().trim()
        if (trimmed.isEmpty()) continue
        if (appendedAny) append("\n")
        appendedAny = true
        val startOffset = length
        append(trimmed)
        if (raw is Spanned) {
            val leadTrim = raw.toString().indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val maxLen = trimmed.length
            raw.getSpans(0, raw.length, Any::class.java).forEach { span ->
                val s = (raw.getSpanStart(span) - leadTrim).coerceIn(0, maxLen)
                val e = (raw.getSpanEnd(span) - leadTrim).coerceIn(0, maxLen)
                if (s < e) {
                    when (span) {
                        is ForegroundColorSpan -> if (preserveNativeColor) {
                            addStyle(
                                SpanStyle(color = Color(span.foregroundColor)),
                                start = startOffset + s,
                                end = startOffset + e
                            )
                        }
                        is StyleSpan -> when (span.style) {
                            Typeface.BOLD -> addStyle(
                                SpanStyle(fontWeight = FontWeight.Bold),
                                start = startOffset + s,
                                end = startOffset + e
                            )
                            Typeface.ITALIC -> addStyle(
                                SpanStyle(fontStyle = FontStyle.Italic),
                                start = startOffset + s,
                                end = startOffset + e
                            )
                            Typeface.BOLD_ITALIC -> addStyle(
                                SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                                start = startOffset + s,
                                end = startOffset + e
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatPlaybackTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun PlayerVideoTextureCanvas(
    surfaceLayoutNonce: Int,
    shouldKeepScreenOn: Boolean,
    videoWidth: Int,
    videoHeight: Int,
    videoPixelAspectRatio: Float,
    aspectRatioMode: AspectRatioMode,
    onRegisterSurfaceView: (TextureView) -> Unit,
    onUnregisterSurfaceView: (TextureView) -> Unit,
    onSurfaceViewCreated: (TextureView, Int, Int) -> Unit,
    onSurfaceViewChanged: (TextureView, Int, Int, Int) -> Unit,
    onSurfaceViewDestroyed: (TextureView) -> Unit,
    modifier: Modifier = Modifier
) {
    val reg by rememberUpdatedState(onRegisterSurfaceView)
    val unreg by rememberUpdatedState(onUnregisterSurfaceView)
    val created by rememberUpdatedState(onSurfaceViewCreated)
    val changed by rememberUpdatedState(onSurfaceViewChanged)
    val destroyed by rememberUpdatedState(onSurfaceViewDestroyed)

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val (w, h) = computeSurfaceLayoutSize(
            constraints.maxWidth,
            constraints.maxHeight,
            videoWidth,
            videoHeight,
            videoPixelAspectRatio,
            aspectRatioMode
        )
        val d = LocalDensity.current
        val wDp = with(d) { w.toDp() }
        val hDp = with(d) { h.toDp() }

        key(surfaceLayoutNonce) {
            AndroidView(
                modifier = Modifier.size(wDp, hDp),
                factory = { ctx ->
                    val tv = DelegatingTextureView(ctx).apply {
                        keepScreenOn = shouldKeepScreenOn
                        isOpaque = true
                    }
                    val l = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            s: SurfaceTexture,
                            vw: Int,
                            vh: Int
                        ) {
                            (tv.tag as? TextureContainerTag)?.lastReportedSurfaceTexture = s
                            created(tv, vw, vh)
                            changed(tv, 0, vw, vh)
                        }

                        override fun onSurfaceTextureSizeChanged(
                            s: SurfaceTexture,
                            vw: Int,
                            vh: Int
                        ) {
                            changed(tv, 0, vw, vh)
                        }

                        override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean {
                            (tv.tag as? TextureContainerTag)?.lastReportedSurfaceTexture = null
                            destroyed(tv)
                            return true
                        }

                        override fun onSurfaceTextureUpdated(s: SurfaceTexture) = Unit
                    }
                    tv.tag = TextureContainerTag(tv, l, { _, _, _, _ -> })
                    tv.appSurfaceTextureListener = l
                    reg(tv)
                    if (tv.isAvailable && tv.surfaceTexture != null) {
                        (tv.tag as? TextureContainerTag)?.lastReportedSurfaceTexture = tv.surfaceTexture
                        created(tv, tv.width, tv.height)
                        changed(tv, 0, tv.width, tv.height)
                    }
                    tv
                },
                update = { tv ->
                    if (tv.keepScreenOn != shouldKeepScreenOn) {
                        tv.keepScreenOn = shouldKeepScreenOn
                    }
                },
                onRelease = { tv ->
                    val tag = tv.tag as? TextureContainerTag
                    if (tag?.lastReportedSurfaceTexture != null) {
                        tag.lastReportedSurfaceTexture = null
                        destroyed(tv)
                    }
                    tv.appSurfaceTextureListener = null
                    unreg(tv)
                }
            )
        }
    }
}

private fun formatPlayerTimestamp(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1_000L)
    val hours = totalSec / 3_600L
    val mins = (totalSec % 3_600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

private fun formatApproxGapDuration(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1_000L)
    val hours = totalSec / 3_600L
    val mins = (totalSec % 3_600L) / 60L
    val secs = totalSec % 60L
    return when {
        hours > 0L -> "${hours}h ${mins}m ${secs}s"
        mins > 0L -> "${mins}m ${secs}s"
        else -> "${secs.coerceAtLeast(1L)}s"
    }
}