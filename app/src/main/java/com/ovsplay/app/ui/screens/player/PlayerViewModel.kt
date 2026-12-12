package com.ovsplay.app.ui.screens.player

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ovsplay.app.core.preferences.AudioChannelMode
import com.ovsplay.app.core.preferences.PlayerOrientationPreference
import com.ovsplay.app.core.preferences.SoundProfilePreset
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.core.preferences.UserSettings
import com.ovsplay.app.playback.engine.DecoderMode
import com.ovsplay.app.playback.engine.SubtitleAppearanceOverrides
import com.ovsplay.app.playback.engine.SubtitleCueSyncEngine
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.playback.repository.AbRepeatState
import com.ovsplay.app.playback.repository.PlaybackRepository
import com.ovsplay.app.playback.repository.RepeatMode
import com.ovsplay.app.playback.repository.SleepTimerOption
import com.ovsplay.app.playback.repository.SleepTimerState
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

sealed interface PlayerEvent {
    data class ShowMessage(val message: String) : PlayerEvent
}

private data class PlayerViewControls(
    val activePanel: PlayerPanel = PlayerPanel.NONE,
    val controlsVisible: Boolean = true,
    val isFullscreen: Boolean = false,
    val isLocked: Boolean = false,
    val lockOverlayVisible: Boolean = false,
    val isHold2xActive: Boolean = false,
    val isInPictureInPictureMode: Boolean = false,
    val isUserScrubbing: Boolean = false,
    val frozenScrubPositionMs: Long? = null,
    val sessionOrientationOverride: PlayerOrientationPreference? = null
)

private data class PlayerRepoSnapshot(
    val media: com.ovsplay.app.playback.model.PlaybackMedia?,
    val engineState: com.ovsplay.app.playback.engine.PlaybackEngineState,
    val resumePromptMs: Long?,
    val resumedPastOneMinute: Boolean,
    val sleepTimerState: SleepTimerState,
    val abRepeatState: AbRepeatState,
    val shuffleEnabled: Boolean,
    val repeatMode: RepeatMode,
    val isBluetoothConnected: Boolean,
    val bluetoothSyncBannerMs: Long?
)

class PlayerViewModel(
    private val playbackRepository: PlaybackRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val viewControls = MutableStateFlow(PlayerViewControls())
    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    val frozenFrameOverlay: StateFlow<Bitmap?> = playbackRepository.frozenFrameOverlay

    private var preHoldSpeed: Float? = null

    init {
        viewModelScope.launch {
            playbackRepository.messages.collect { msg ->
                _events.emit(PlayerEvent.ShowMessage(msg))
            }
        }
    }

    private val queueAndBtFlow = combine(
        playbackRepository.shuffleEnabled,
        playbackRepository.repeatMode,
        playbackRepository.isBluetoothConnected,
        playbackRepository.bluetoothSyncBannerMs
    ) { shuffle, repeat, btConnected, btBanner ->
        listOf(shuffle, repeat, btConnected, btBanner)
    }

    private val repoSnapshotFlow = combine(
        playbackRepository.currentMedia,
        playbackRepository.engineState,
        combine(
            playbackRepository.pendingResumePromptMs,
            playbackRepository.resumedPastOneMinute
        ) { prompt, over1m -> prompt to over1m },
        playbackRepository.sleepTimerState,
        combine(playbackRepository.abRepeatState, queueAndBtFlow) { ab, extras -> ab to extras }
    ) { media, engineState, (resumePromptMs, over1m), sleepState, (ab, extras) ->
        PlayerRepoSnapshot(
            media = media,
            engineState = engineState,
            resumePromptMs = resumePromptMs,
            resumedPastOneMinute = over1m,
            sleepTimerState = sleepState,
            abRepeatState = ab,
            shuffleEnabled = extras[0] as Boolean,
            repeatMode = extras[1] as RepeatMode,
            isBluetoothConnected = extras[2] as Boolean,
            bluetoothSyncBannerMs = extras[3] as Long?
        )
    }

    val uiState: StateFlow<PlayerUiState> = combine(
        repoSnapshotFlow,
        playbackRepository.isMinimized,
        preferencesRepository.settingsFlow,
        viewControls
    ) { snap, isMinimized, settings: UserSettings, ctrls ->
        val effectiveEngineState = if (ctrls.isUserScrubbing && ctrls.frozenScrubPositionMs != null) {
            snap.engineState.copy(positionMs = ctrls.frozenScrubPositionMs)
        } else {
            snap.engineState
        }
        PlayerUiState(
            media = snap.media,
            engineState = effectiveEngineState,
            hasPrevious = playbackRepository.hasPrevious(),
            hasNext = playbackRepository.hasNext(),
            pendingResumePromptMs = snap.resumePromptMs,
            resumedPastOneMinute = snap.resumedPastOneMinute,
            sleepTimerState = snap.sleepTimerState,
            abRepeatState = snap.abRepeatState,
            shuffleEnabled = snap.shuffleEnabled,
            repeatMode = snap.repeatMode,
            isBluetoothConnected = snap.isBluetoothConnected,
            bluetoothSyncBannerMs = snap.bluetoothSyncBannerMs,
            bluetoothAutoSyncEnabled = settings.bluetoothAutoSyncEnabled,
            bluetoothAudioDelayMs = settings.bluetoothAudioDelayMs,
            autoRotateEnabled = settings.autoRotateEnabled,
            autoPipOnExit = settings.autoPipOnExit,
            backgroundPlayEnabled = settings.backgroundPlayEnabled,
            defaultOrientation = settings.defaultOrientation,
            sessionOrientationOverride = ctrls.sessionOrientationOverride,
            soundSettings = snap.engineState.soundSettings,
            subtitlesEnabled = settings.subtitlesEnabled,
            subtitleStyle = settings.subtitleStyle,
            isHold2xActive = ctrls.isHold2xActive,
            isMinimized = isMinimized,
            isCurrentMediaPrivate = snap.media?.isPrivate == true ||
                    (snap.media != null && snap.media.uri.toString() in settings.lockedMediaUris),
            isInPictureInPictureMode = ctrls.isInPictureInPictureMode,
            isFullscreen = ctrls.isFullscreen,
            isLocked = ctrls.isLocked,
            lockOverlayVisible = ctrls.lockOverlayVisible,
            doubleTapSeekSeconds = settings.doubleTapSeekSeconds,
            liveScrubEnabled = settings.liveScrubEnabled,
            resumePlaybackAfterReturn = settings.resumePlaybackAfterReturn,
            useTextureViewDebug = settings.useTextureViewDebug,
            enableBrightnessGesture = settings.enableBrightnessGesture,
            enableVolumeGesture = settings.enableVolumeGesture,
            enableHorizontalSeekGesture = settings.enableHorizontalSeekGesture,
            isAudioFavorite = snap.media != null && snap.media.uri.toString() in settings.favoriteAudioUris,
            resumePlaybackAutomatically = settings.resumePlaybackAutomatically,
            activePanel = ctrls.activePanel,
            controlsVisible = ctrls.controlsVisible
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(
            media = playbackRepository.currentMedia.value,
            engineState = playbackRepository.engineState.value,
            hasPrevious = playbackRepository.hasPrevious(),
            hasNext = playbackRepository.hasNext(),
            pendingResumePromptMs = playbackRepository.pendingResumePromptMs.value,
            sleepTimerState = playbackRepository.sleepTimerState.value,
            abRepeatState = playbackRepository.abRepeatState.value,
            isMinimized = playbackRepository.isMinimized.value
        )
    )

    fun onPlayPauseClicked() {
        playbackRepository.togglePlayPause()
    }

    fun onScrubbingChanged(scrubbing: Boolean) {
        val currentPos = playbackRepository.engineState.value.positionMs
        viewControls.update {
            it.copy(
                isUserScrubbing = scrubbing,
                frozenScrubPositionMs = if (scrubbing) (it.frozenScrubPositionMs ?: currentPos) else null
            )
        }
    }

    fun onSeekTo(positionMs: Long) {
        viewControls.update { it.copy(isUserScrubbing = false, frozenScrubPositionMs = null) }
        playbackRepository.seekTo(positionMs, exact = false)
    }

    fun onSkipCorruptedSection(nextValidPosMs: Long) {
        viewControls.update { it.copy(isUserScrubbing = false, frozenScrubPositionMs = null) }
        playbackRepository.seekRecovery(nextValidPosMs)
    }

    fun onDismissCorruptedSectionDialog() {
        playbackRepository.dismissCorruptionRecoveryDialog()
    }

    fun onJumpToTime(positionMs: Long) {
        viewControls.update { it.copy(isUserScrubbing = false, frozenScrubPositionMs = null) }
        playbackRepository.seekTo(positionMs, exact = true)
    }

    fun onScrubTo(positionMs: Long) {
        playbackRepository.scrubTo(positionMs)
    }

    fun onSkipBySeconds(deltaSeconds: Int) {
        playbackRepository.accumulateDoubleTapSeek(deltaSeconds * 1_000L)
    }

    fun onDoubleTapSkip(forward: Boolean): Long {
        val stepMs = uiState.value.doubleTapSeekSeconds * 1_000L
        val signedStepMs = if (forward) stepMs else -stepMs
        val (totalDeltaMs, _) = playbackRepository.accumulateDoubleTapSeek(signedStepMs)
        return totalDeltaMs / 1_000L
    }

    fun onRetryWithSoftwareDecoder() {
        viewModelScope.launch {
            playbackRepository.retryWithSoftwareDecoder()
        }
    }

    fun onSwitchDecoderMode(mode: DecoderMode) {
        viewModelScope.launch {
            playbackRepository.switchDecoderModeAndReopen(
                mode = mode,
                caller = "UserDecoderChoice"
            )
        }
    }

    fun onSwitchDecoderForFile(forceSoftwareDecoder: Boolean) {
        onSwitchDecoderMode(if (forceSoftwareDecoder) DecoderMode.SW else DecoderMode.HW)
    }

    fun onLiveScrubToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateLiveScrubEnabled(enabled)
        }
    }

    fun onResumeAfterReturnToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateResumePlaybackAfterReturn(enabled)
        }
    }

    fun onRegisterSurfaceView(textureView: TextureView) {
        playbackRepository.registerSurfaceView(textureView)
    }

    fun onUnregisterSurfaceView(textureView: TextureView) {
        playbackRepository.unregisterSurfaceView(textureView)
    }

    fun onSurfaceViewCreated(textureView: TextureView, width: Int, height: Int) {
        playbackRepository.onSurfaceViewCreated(textureView, width, height)
    }

    fun onSurfaceViewChanged(textureView: TextureView, width: Int, height: Int, source: String) {
        playbackRepository.onSurfaceViewChanged(textureView, width, height, source)
    }

    fun onSurfaceViewDestroyed(textureView: TextureView) {
        playbackRepository.onSurfaceViewDestroyed(textureView)
    }

    fun onTextureFrameRendered() {
        playbackRepository.onTextureFrameRendered()
    }

    fun syncSurfaceSizeAndAspect(reason: String) {
        playbackRepository.syncSurfaceSizeAndAspect(reason)
    }

    fun onNextClicked() {
        viewModelScope.launch {
            playbackRepository.playNext()
        }
    }

    fun onPreviousClicked() {
        viewModelScope.launch {
            playbackRepository.playPrevious()
        }
    }

    fun onRetryClicked() {
        viewModelScope.launch {
            playbackRepository.retryCurrent()
        }
    }

    fun onResumeFromBeginning() {
        playbackRepository.resumeFromBeginning()
        onDismissPanel()
        _events.tryEmit(PlayerEvent.ShowMessage("Restarted from beginning."))
    }

    fun onSpeedSelected(speed: Float) {
        preHoldSpeed = null
        viewControls.update { it.copy(isHold2xActive = false) }
        playbackRepository.setSpeed(speed)
        onDismissPanel()
    }

    fun onPitchCorrectionToggled(enabled: Boolean) {
        playbackRepository.setPitchCorrectionEnabled(enabled)
    }

    fun onSaveQueueAsPlaylist(name: String) {
        playbackRepository.saveActiveQueueAsPlaylist(name)
    }

    fun onStartHold2x() {
        if (viewControls.value.isHold2xActive) return
        preHoldSpeed = playbackRepository.engineState.value.speed
        viewControls.update { it.copy(isHold2xActive = true) }
        playbackRepository.setSpeed(2.0f)
    }

    fun onStopHold2x() {
        if (!viewControls.value.isHold2xActive) return
        val restoreSpeed = preHoldSpeed ?: 1.0f
        preHoldSpeed = null
        viewControls.update { it.copy(isHold2xActive = false) }
        playbackRepository.setSpeed(restoreSpeed)
    }

    fun onCaptureScreenshot() {
        viewModelScope.launch {
            playbackRepository.captureScreenshot()
                .onSuccess { fileName ->
                    _events.emit(PlayerEvent.ShowMessage("Saved screenshot: Pictures/OVSPlay/$fileName"))
                }
                .onFailure { err ->
                    _events.emit(
                        PlayerEvent.ShowMessage(err.message ?: "Unable to capture screenshot.")
                    )
                }
        }
    }

    fun onSoftwareVolumeBoostChanged(percent: Int) {
        playbackRepository.setSoftwareVolumeBoost(percent)
    }

    fun onToggleMute() {
        playbackRepository.toggleMute()
    }

    fun onSoundProfileSelected(preset: SoundProfilePreset) {
        playbackRepository.setSoundProfile(preset)
    }

    fun onAudioChannelModeSelected(channelMode: AudioChannelMode) {
        playbackRepository.setAudioChannelMode(channelMode)
    }

    fun onSoundEqualizerBandChanged(bandIndex: Int, gainDb: Float) {
        playbackRepository.setSoundEqualizerBand(bandIndex, gainDb)
    }

    fun onSoundPreampChanged(preampDb: Float) {
        playbackRepository.setSoundPreamp(preampDb)
    }

    fun onResetSoundSettings() {
        playbackRepository.resetSoundSettings()
    }

    fun onBluetoothAutoSyncToggled(enabled: Boolean) {
        viewModelScope.launch {
            val currentDelay = uiState.value.bluetoothAudioDelayMs
            preferencesRepository.updateBluetoothSync(enabled, currentDelay)
        }
    }

    fun onBluetoothDelayChanged(delayMs: Long) {
        viewModelScope.launch {
            val enabled = uiState.value.bluetoothAutoSyncEnabled
            preferencesRepository.updateBluetoothSync(enabled, delayMs.coerceIn(-500L, 500L))
        }
    }

    fun onAspectRatioSelected(mode: AspectRatioMode) {
        playbackRepository.setAspectRatio(mode)
    }

    fun onCycleAspectRatio() {
        val modes = AspectRatioMode.entries
        val current = playbackRepository.engineState.value.aspectRatioMode
        val next = modes[(modes.indexOf(current) + 1) % modes.size]
        playbackRepository.setAspectRatio(next)
        _events.tryEmit(PlayerEvent.ShowMessage("Aspect: ${next.label}"))
    }

    fun onBackgroundPlayToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateBackgroundPlayEnabled(enabled)
        }
        _events.tryEmit(
            PlayerEvent.ShowMessage(
                if (enabled) "Background play enabled." else "Background play off."
            )
        )
    }

    fun onAudioTrackSelected(trackId: Int) {
        playbackRepository.selectAudioTrack(trackId)
    }

    fun onSubtitleTrackSelected(trackId: Int) {
        playbackRepository.selectSubtitleTrack(trackId)
    }

    fun onSubtitlesMasterToggled(enabled: Boolean) {
        playbackRepository.setSubtitlesMasterEnabled(enabled)
    }

    fun onDisableSubtitles() {
        playbackRepository.disableSubtitles()
    }

    fun onExternalSubtitlePicked(uri: Uri?) {
        if (uri == null) {
            _events.tryEmit(PlayerEvent.ShowMessage("Subtitle selection cancelled."))
            return
        }
        viewModelScope.launch {
            val result = playbackRepository.addExternalSubtitle(uri)
            val msg = result.fold(
                onSuccess = { name -> "External subtitle loaded: $name" },
                onFailure = { err -> err.message ?: "Unable to load external subtitle file." }
            )
            _events.emit(PlayerEvent.ShowMessage(msg))
        }
    }

    fun onRemoveExternalSubtitle() {
        viewModelScope.launch {
            val removed = playbackRepository.removeExternalSubtitle()
            if (removed) {
                _events.emit(PlayerEvent.ShowMessage("External subtitle removed."))
            }
        }
    }

    fun onSubtitleAppearanceChanged(overrides: SubtitleAppearanceOverrides) {
        viewModelScope.launch {
            playbackRepository.updateSubtitleAppearance(overrides)
        }
    }

    fun onExternalAudioPicked(uri: Uri?) {
        if (uri == null) {
            _events.tryEmit(PlayerEvent.ShowMessage("Audio track selection cancelled."))
            return
        }
        viewModelScope.launch {
            val result = playbackRepository.addExternalAudio(uri)
            val msg = result.fold(
                onSuccess = { name -> "External audio loaded: $name" },
                onFailure = { err -> err.message ?: "Unable to load external audio file." }
            )
            _events.emit(PlayerEvent.ShowMessage(msg))
        }
    }

    fun onRemoveExternalAudio() {
        viewModelScope.launch {
            val removed = playbackRepository.removeExternalAudio()
            if (removed) {
                _events.emit(PlayerEvent.ShowMessage("External audio removed. Embedded audio restored."))
            }
        }
    }

    fun onAudioDelayChanged(deltaMs: Long) {
        val next = (playbackRepository.engineState.value.audioDelayMs + deltaMs)
            .coerceIn(-5_000L, 5_000L)
        playbackRepository.setAudioDelayMs(next)
    }

    fun onAudioDelaySet(delayMs: Long) {
        playbackRepository.setAudioDelayMs(delayMs.coerceIn(-5_000L, 5_000L))
    }

    fun onAudioDelayReset() {
        playbackRepository.setAudioDelayMs(0L)
    }

    fun onSubtitleDelayChanged(deltaMs: Long) {
        val next = SubtitleCueSyncEngine.clampDelayMs(
            playbackRepository.engineState.value.subtitleDelayMs + deltaMs
        )
        playbackRepository.setSubtitleDelayMs(next)
    }

    fun onSubtitleDelaySet(delayMs: Long) {
        playbackRepository.setSubtitleDelayMs(SubtitleCueSyncEngine.clampDelayMs(delayMs))
    }

    fun onSubtitleDelayReset() {
        playbackRepository.setSubtitleDelayMs(0L)
    }

    fun onSleepTimerSelected(option: SleepTimerOption) {
        playbackRepository.setSleepTimer(option)
        val msg = when (option) {
            SleepTimerOption.OFF -> "Sleep timer off."
            SleepTimerOption.END_OF_MEDIA -> "Sleep timer set for end of video."
            else -> "Sleep timer set for ${option.label}."
        }
        _events.tryEmit(PlayerEvent.ShowMessage(msg))
    }

    fun onCustomSleepTimerSelected(minutes: Int) {
        val clamped = minutes.coerceIn(1, 180)
        playbackRepository.setCustomSleepTimer(clamped)
        _events.tryEmit(PlayerEvent.ShowMessage("Sleep timer set for ${clamped}m."))
    }

    fun onSetAbPointA() {
        playbackRepository.setAbPointA()
        _events.tryEmit(PlayerEvent.ShowMessage("Start point (A) set."))
    }

    fun onSetAbPointB() {
        if (playbackRepository.setAbPointB()) {
            _events.tryEmit(PlayerEvent.ShowMessage("Loop Scene (A-B) active."))
        } else {
            _events.tryEmit(PlayerEvent.ShowMessage("Set Start (A) first, and ensure End (B) is later."))
        }
    }

    fun onClearAbRepeat() {
        playbackRepository.clearAbRepeat()
        _events.tryEmit(PlayerEvent.ShowMessage("Loop Scene cleared."))
    }

    fun onCycleAbRepeat() {
        val msg = playbackRepository.cycleAbRepeat()
        _events.tryEmit(PlayerEvent.ShowMessage(msg))
    }

    fun onToggleAudioOnlyMode() {
        playbackRepository.toggleAudioOnlyMode()
    }

    fun onPlayQueueIndex(index: Int) {
        viewModelScope.launch {
            playbackRepository.playQueueIndex(index)
        }
    }

    fun onToggleShuffle() {
        playbackRepository.toggleShuffle()
    }

    fun onCycleRepeatMode() {
        playbackRepository.cycleRepeatMode()
    }

    fun onAutoPipOnExitToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAutoPipOnExit(enabled)
        }
    }

    fun onAutoRotateToggled(enabled: Boolean) {
        if (enabled) {
            viewControls.update { it.copy(sessionOrientationOverride = null) }
        }
        viewModelScope.launch {
            preferencesRepository.updateAutoRotateEnabled(enabled)
        }
    }

    fun onQuickRotate(currentlyLandscape: Boolean) {
        val next = if (currentlyLandscape) {
            PlayerOrientationPreference.PORTRAIT
        } else {
            PlayerOrientationPreference.LANDSCAPE
        }
        viewControls.update {
            it.copy(
                sessionOrientationOverride = next,
                isFullscreen = !currentlyLandscape
            )
        }
    }

    fun onToggleFullscreen(currentlyLandscape: Boolean) {
        val currentlyFullscreen = uiState.value.isFullscreen || currentlyLandscape
        if (currentlyFullscreen) {
            viewControls.update {
                it.copy(
                    isFullscreen = false,
                    sessionOrientationOverride = if (currentlyLandscape) PlayerOrientationPreference.PORTRAIT else it.sessionOrientationOverride
                )
            }
        } else {
            val media = uiState.value.media
            val w = uiState.value.engineState.videoWidth.takeIf { it > 0 } ?: media?.width ?: 16
            val h = uiState.value.engineState.videoHeight.takeIf { it > 0 } ?: media?.height ?: 9
            val shouldRotateLandscape = w >= h
            viewControls.update {
                it.copy(
                    isFullscreen = true,
                    sessionOrientationOverride = if (shouldRotateLandscape) {
                        PlayerOrientationPreference.LANDSCAPE
                    } else {
                        it.sessionOrientationOverride
                    }
                )
            }
        }
    }

    fun onLockControls() {
        viewControls.update {
            it.copy(
                isLocked = true,
                lockOverlayVisible = true,
                controlsVisible = false,
                activePanel = PlayerPanel.NONE
            )
        }
    }

    fun onUnlockControls() {
        viewControls.update {
            it.copy(
                isLocked = false,
                lockOverlayVisible = false,
                controlsVisible = true
            )
        }
    }

    fun onToggleLockOverlay() {
        viewControls.update { it.copy(lockOverlayVisible = !it.lockOverlayVisible) }
    }

    fun onHideLockOverlay() {
        viewControls.update { it.copy(lockOverlayVisible = false) }
    }

    fun onDoubleTapSeekSecondsSelected(seconds: Int) {
        viewModelScope.launch {
            preferencesRepository.updateDoubleTapSeekSeconds(seconds)
        }
    }

    fun onBrightnessGestureToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateBrightnessGesture(enabled)
        }
    }

    fun onVolumeGestureToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateVolumeGesture(enabled)
        }
    }

    fun onHorizontalSeekGestureToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateHorizontalSeekGesture(enabled)
        }
    }

    fun onAutoResumeToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateResumeAutomatically(enabled)
        }
    }

    fun onAcceptResumePrompt() {
        playbackRepository.acceptResumePrompt()
    }

    fun onDismissResumePrompt() {
        playbackRepository.dismissResumePrompt()
    }

    fun onToggleControls() {
        viewControls.update { it.copy(controlsVisible = !it.controlsVisible) }
    }

    fun onHideControls() {
        viewControls.update { it.copy(controlsVisible = false) }
    }

    fun onOpenPanel(panel: PlayerPanel) {
        viewControls.update { it.copy(activePanel = panel) }
    }

    fun onDismissPanel() {
        viewControls.update { it.copy(activePanel = PlayerPanel.NONE) }
    }

    fun desiredAndroidScreenOrientation(): Int {
        return when (uiState.value.effectiveOrientation) {
            PlayerOrientationPreference.LOCKED_CURRENT -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
            PlayerOrientationPreference.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            PlayerOrientationPreference.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            PlayerOrientationPreference.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    fun onPictureInPictureChanged(inPip: Boolean) {
        if (inPip) {
            preHoldSpeed = null
        }
        playbackRepository.onPipTransition(inPip)
        viewControls.update {
            it.copy(
                isInPictureInPictureMode = inPip,
                activePanel = if (inPip) PlayerPanel.NONE else it.activePanel,
                isHold2xActive = if (inPip) false else it.isHold2xActive
            )
        }
        playbackRepository.syncSurfaceSizeAndAspect(if (inPip) "PiP_enter" else "PiP_exit")
    }

    fun onMinimizePlayer() {
        viewControls.update {
            it.copy(
                activePanel = PlayerPanel.NONE,
                isHold2xActive = false,
                isFullscreen = false,
                isLocked = false,
                lockOverlayVisible = false,
                sessionOrientationOverride = null
            )
        }
        playbackRepository.setMinimized(true)
    }

    fun onExpandFromMiniPlayer() {
        playbackRepository.setMinimized(false)
    }

    fun onExitPlayer() {
        preHoldSpeed = null
        viewControls.update { PlayerViewControls() }
        playbackRepository.stopSessionAsync()
    }

    fun stopAndClearSession() {
        preHoldSpeed = null
        viewControls.update { PlayerViewControls() }
        playbackRepository.stopAndClearSession()
    }

    fun onToggleFavoriteCurrentAudio() {
        playbackRepository.toggleCurrentAudioFavorite()
    }

    fun onRemoveQueueIndex(index: Int) {
        playbackRepository.removeQueueIndex(index)
    }

    fun onMoveQueueItem(fromIndex: Int, toIndex: Int) {
        playbackRepository.moveQueueItem(fromIndex, toIndex)
    }

    fun onClearUpcomingQueue() {
        playbackRepository.clearUpcomingQueue()
    }

    companion object {
        fun provideFactory(
            playbackRepository: PlaybackRepository,
            preferencesRepository: UserPreferencesRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return PlayerViewModel(playbackRepository, preferencesRepository) as T
            }
        }
    }
}