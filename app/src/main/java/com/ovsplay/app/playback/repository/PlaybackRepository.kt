package com.ovsplay.app.playback.repository

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.ovsplay.app.core.preferences.ActivePlaybackSnapshot
import com.ovsplay.app.core.preferences.AudioChannelMode
import com.ovsplay.app.core.preferences.SoundProfilePreset
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.playback.debug.PlaybackDiagnosticLog
import com.ovsplay.app.playback.service.OvsMediaPlaybackService
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.MediaSourceInfo
import com.ovsplay.app.playback.engine.DecoderMode
import com.ovsplay.app.playback.engine.ExternalAudioSupport
import com.ovsplay.app.playback.engine.ExternalAudioValidationResult
import com.ovsplay.app.playback.engine.ExternalSubtitleSupport
import com.ovsplay.app.playback.engine.ExternalSubtitleValidationResult
import com.ovsplay.app.playback.engine.PlaybackEngine
import com.ovsplay.app.playback.engine.SubtitleAppearanceOverrides
import com.ovsplay.app.playback.engine.PlaybackEngineState
import com.ovsplay.app.playback.engine.PlaybackStatus
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.playback.model.PlaybackMedia
import com.ovsplay.app.playback.model.PlaybackQueueItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SleepTimerOption(val label: String, val durationMs: Long?) {
    OFF("Off", null),
    MIN_15("15 minutes", 15 * 60_000L),
    MIN_30("30 minutes", 30 * 60_000L),
    MIN_45("45 minutes", 45 * 60_000L),
    MIN_60("60 minutes", 60 * 60_000L),
    END_OF_MEDIA("End of media", null),
    CUSTOM("Custom", null)
}

data class SleepTimerState(
    val option: SleepTimerOption = SleepTimerOption.OFF,
    val remainingMs: Long? = null,
    val customMinutes: Int = 25
)

data class AbRepeatState(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null
) {
    val isActive: Boolean
        get() = pointAMs != null && pointBMs != null && pointBMs > pointAMs
}

enum class RepeatMode(val label: String) {
    OFF("Off"),
    ALL("Repeat All"),
    ONE("Repeat One")
}

/**
 * Coordinates the single PlaybackEngine instance, active media queue,
 * auto-save / auto-resume persistence, Sleep Timer (with 5s fade-out & custom duration),
 * Bluetooth Audio Sync & Disconnect Auto-Pause, Equalizer/Channel Sound modes, A-B Repeat,
 * Shuffle/Repeat, and lifecycle surface re-attachment.
 */
class PlaybackRepository(
    context: Context,
    private val engine: PlaybackEngine,
    private val preferencesRepository: UserPreferencesRepository
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _currentMedia = MutableStateFlow<PlaybackMedia?>(null)
    val currentMedia: StateFlow<PlaybackMedia?> = _currentMedia.asStateFlow()

    private val _isMinimized = MutableStateFlow(false)
    val isMinimized: StateFlow<Boolean> = _isMinimized.asStateFlow()

    private val _pendingResumePromptMs = MutableStateFlow<Long?>(null)
    val pendingResumePromptMs: StateFlow<Long?> = _pendingResumePromptMs.asStateFlow()

    private val _resumedPastOneMinute = MutableStateFlow(false)
    val resumedPastOneMinute: StateFlow<Boolean> = _resumedPastOneMinute.asStateFlow()

    private val _sleepTimerState = MutableStateFlow(SleepTimerState())
    val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()

    private val _abRepeatState = MutableStateFlow(AbRepeatState())
    val abRepeatState: StateFlow<AbRepeatState> = _abRepeatState.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _isBluetoothConnected = MutableStateFlow(false)
    val isBluetoothConnected: StateFlow<Boolean> = _isBluetoothConnected.asStateFlow()

    private val _bluetoothSyncBannerMs = MutableStateFlow<Long?>(null)
    val bluetoothSyncBannerMs: StateFlow<Long?> = _bluetoothSyncBannerMs.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val engineState: StateFlow<PlaybackEngineState> = engine.state
    val activePlayerFlow: StateFlow<Player?> = engine.activePlayer
    val frozenFrameOverlay: StateFlow<Bitmap?> = engine.frozenFrameOverlay

    private var lastHandledEndUri: String? = null
    private var lastHandledErrorUri: String? = null
    private var lastSavedPausedUri: String? = null
    private var lastSavedPausedPosMs: Long = -1L
    private var sleepTimerJob: Job? = null
    private var periodicSaveJob: Job? = null
    private var lastAbJumpTimestampMs: Long = 0L
    private var manualAudioDelayMs: Long = 0L
    private var activeEmbeddedAudioDelayMs: Long = 0L
    private var activeExternalAudioDelayMs: Long = 0L
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null

    @Volatile
    private var hadExternalHeadset: Boolean = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                onExternalAudioDisconnected()
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshBluetoothRouteState(notifyIfConnected = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            val hadBtBefore = _isBluetoothConnected.value
            val hadExtBefore = hadExternalHeadset
            val nowHasExternal = checkExternalHeadsetConnected()
            val nowHasBt = checkBluetoothConnected()
            hadExternalHeadset = nowHasExternal

            if (hadExtBefore && !nowHasExternal) {
                onExternalAudioDisconnected()
            } else if (hadBtBefore && !nowHasBt) {
                onBluetoothDisconnected()
            } else {
                refreshBluetoothRouteState(notifyIfConnected = false)
            }
        }
    }

    init {
        scope.launch(Dispatchers.Default) {
            val btConnected = checkBluetoothConnected()
            val extHeadset = checkExternalHeadsetConnected()
            _isBluetoothConnected.value = btConnected
            hadExternalHeadset = extHeadset
            registerAudioRoutingCallbacks()
        }

        scope.launch {
            preferencesRepository.settingsFlow.collectLatest { settings ->
                engine.setUseTextureView(settings.useTextureViewDebug)
                engine.setResumeAfterReturnEnabled(settings.resumePlaybackAfterReturn)
                engine.setPerFileDecoderOverrides(
                    swUris = settings.forcedSoftwareDecoderUris,
                    hwCompatUris = settings.forcedHwCompatDecoderUris
                )
                applyEffectiveAudioDelayForRoute(
                    btConnected = _isBluetoothConnected.value,
                    btAutoSyncEnabled = settings.bluetoothAutoSyncEnabled,
                    btDelayMs = settings.bluetoothAudioDelayMs,
                    emitBanner = false
                )
            }
        }

        scope.launch {
            engine.notices.collect { notice ->
                _messages.emit(notice)
            }
        }

        scope.launch {
            engine.perFileDecoderOverrideEvents.collect { (uriStr, mode) ->
                preferencesRepository.setPerFileDecoderMode(uriStr, mode?.name)
                preferencesRepository.updatePerFilePlaybackPrefs(
                    uriString = uriStr,
                    decoderModeName = mode?.name,
                    updateDecoderMode = true
                )
            }
        }

        scope.launch {
            engine.externalAudioFailureEvents.collect { failedExtUri ->
                preferencesRepository.removePersistedExternalAudioUri(failedExtUri)
                activeExternalAudioDelayMs = 0L
                manualAudioDelayMs = activeEmbeddedAudioDelayMs
                engine.setAudioDelayMs(activeEmbeddedAudioDelayMs)
                val activeUri = _currentMedia.value?.uri?.toString()
                if (activeUri != null) {
                    preferencesRepository.updatePerFilePlaybackPrefs(
                        uriString = activeUri,
                        externalAudioUri = null,
                        updateExternalAudioUri = true,
                        externalAudioDelayMs = 0L,
                        updateExternalAudioDelay = true
                    )
                }
            }
        }

        scope.launch {
            engine.state.collectLatest { state ->
                val active = _currentMedia.value ?: run {
                    stopPeriodicSnapshotSaver()
                    return@collectLatest
                }
                val uriStr = active.uri.toString()

                if (state.status == PlaybackStatus.PLAYING) {
                    ensurePeriodicSnapshotSaver()
                } else {
                    stopPeriodicSnapshotSaver()
                }

                // Enforce A-B Repeat loop while playing
                val ab = _abRepeatState.value
                if (state.status == PlaybackStatus.PLAYING &&
                    ab.pointAMs != null &&
                    ab.pointBMs != null &&
                    ab.pointBMs > ab.pointAMs &&
                    state.positionMs >= ab.pointBMs
                ) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastAbJumpTimestampMs > 500L) {
                        lastAbJumpTimestampMs = now
                        engine.seekTo(ab.pointAMs, exact = false)
                        return@collectLatest
                    }
                }

                if (state.status == PlaybackStatus.ERROR) {
                    if (lastHandledErrorUri != uriStr) {
                        lastHandledErrorUri = uriStr
                        preferencesRepository.clearResumePosition(uriStr)
                        preferencesRepository.saveActivePlaybackSnapshot(null)
                    }
                } else if (state.status == PlaybackStatus.PAUSED && !state.isSeeking) {
                    if (lastSavedPausedUri != uriStr || lastSavedPausedPosMs != state.positionMs) {
                        lastSavedPausedUri = uriStr
                        lastSavedPausedPosMs = state.positionMs
                        saveCurrentPosition(uriStr, state.positionMs, state.durationMs)
                        persistSnapshotLocked(active, state, wasPlaying = false)
                    }
                } else if (state.status == PlaybackStatus.ENDED && lastHandledEndUri != uriStr) {
                    val isTrueEnd = state.durationMs > 0L &&
                        (state.durationMs <= 2_000L || state.positionMs >= state.durationMs - 2_000L)
                    if (!isTrueEnd) {
                        PlaybackDiagnosticLog.record(
                            "END",
                            "Suppressed premature Auto-Next on STATE_ENDED pos=${state.positionMs}ms dur=${state.durationMs}ms"
                        )
                    } else {
                        lastHandledEndUri = uriStr
                        preferencesRepository.saveResumePosition(
                            uriString = uriStr,
                            positionMs = state.durationMs,
                            durationMs = state.durationMs
                        )
                        preferencesRepository.saveActivePlaybackSnapshot(null)
                        if (_sleepTimerState.value.option == SleepTimerOption.END_OF_MEDIA) {
                            clearSleepTimer()
                            _messages.tryEmit("Sleep timer ended playback.")
                        } else if (_repeatMode.value == RepeatMode.ONE) {
                            lastHandledEndUri = null
                            engine.seekTo(0L, exact = false)
                            engine.play("RepeatOne")
                        } else if (_shuffleEnabled.value && active.queueList.size > 1) {
                            val candidates = active.queueList.indices.filter {
                                it != active.queueIndex && isValidQueueUri(active.queueList[it].contentUri)
                            }
                            if (candidates.isNotEmpty()) {
                                openMedia(active.withSelectedIndex(candidates.random()))
                            }
                        } else if (hasValidNextMedia(active)) {
                            playNext()
                        } else if (_repeatMode.value == RepeatMode.ALL && active.queueList.isNotEmpty()) {
                            val first = active.queueList.firstOrNull()
                            if (first != null && isValidQueueUri(first.contentUri)) {
                                openMedia(active.withSelectedIndex(0))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun ensurePeriodicSnapshotSaver() {
        if (periodicSaveJob?.isActive == true) return
        periodicSaveJob = scope.launch {
            while (true) {
                kotlinx.coroutines.delay(5_000L)
                val active = _currentMedia.value ?: break
                val st = engine.state.value
                if (st.status != PlaybackStatus.PLAYING) break
                saveCurrentPosition(active.uri.toString(), st.positionMs, st.durationMs)
                persistSnapshotLocked(active, st, wasPlaying = true)
            }
        }
    }

    private fun stopPeriodicSnapshotSaver() {
        periodicSaveJob?.cancel()
        periodicSaveJob = null
    }

    private fun registerAudioRoutingCallbacks() {
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        runCatching {
            audioManager?.registerAudioDeviceCallback(
                audioDeviceCallback,
                Handler(Looper.getMainLooper())
            )
        }
    }

    private fun checkBluetoothConnected(): Boolean {
        val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: return false
        return devices.any { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    dev.type == AudioDeviceInfo.TYPE_HEARING_AID ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
    }

    private fun checkExternalHeadsetConnected(): Boolean {
        val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: return false
        return devices.any { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    dev.type == AudioDeviceInfo.TYPE_HEARING_AID ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    }

    private fun refreshBluetoothRouteState(notifyIfConnected: Boolean) {
        val btNow = checkBluetoothConnected()
        val extNow = checkExternalHeadsetConnected()
        val prevBt = _isBluetoothConnected.value
        _isBluetoothConnected.value = btNow
        hadExternalHeadset = extNow
        scope.launch {
            val settings = preferencesRepository.settingsFlow.first()
            applyEffectiveAudioDelayForRoute(
                btConnected = btNow,
                btAutoSyncEnabled = settings.bluetoothAutoSyncEnabled,
                btDelayMs = settings.bluetoothAudioDelayMs,
                emitBanner = notifyIfConnected && !prevBt && btNow
            )
        }
    }

    private fun onExternalAudioDisconnected() {
        val wasPlaying = engine.state.value.status == PlaybackStatus.PLAYING
        if (wasPlaying) {
            pause()
            _messages.tryEmit("Audio device disconnected • Paused")
        }
        onBluetoothDisconnected()
    }

    private fun onBluetoothDisconnected() {
        val btNow = checkBluetoothConnected()
        _isBluetoothConnected.value = btNow
        if (!btNow) {
            _bluetoothSyncBannerMs.value = null
            if (_currentMedia.value != null) {
                engine.setAudioDelayMs(manualAudioDelayMs)
            }
        }
    }

    private fun applyEffectiveAudioDelayForRoute(
        btConnected: Boolean,
        btAutoSyncEnabled: Boolean,
        btDelayMs: Long,
        emitBanner: Boolean
    ) {
        if (_currentMedia.value == null) {
            _bluetoothSyncBannerMs.value = if (btConnected && btAutoSyncEnabled) btDelayMs else null
            return
        }
        if (btConnected && btAutoSyncEnabled) {
            engine.setAudioDelayMs(btDelayMs)
            _bluetoothSyncBannerMs.value = btDelayMs
            if (emitBanner) {
                _messages.tryEmit("Bluetooth Audio Sync: ${formatSignedMs(btDelayMs)}")
            }
        } else {
            _bluetoothSyncBannerMs.value = null
            engine.setAudioDelayMs(manualAudioDelayMs)
        }
    }

    fun hasPrevious(): Boolean {
        val media = _currentMedia.value ?: return false
        return media.queueIndex > 0 ||
                (_repeatMode.value == RepeatMode.ALL && media.queueList.size > 1) ||
                (_shuffleEnabled.value && media.queueList.size > 1)
    }

    fun hasNext(): Boolean {
        val media = _currentMedia.value ?: return false
        return media.queueIndex < media.queueList.lastIndex ||
                (_repeatMode.value == RepeatMode.ALL && media.queueList.size > 1) ||
                (_shuffleEnabled.value && media.queueList.size > 1)
    }

    fun toggleShuffle() {
        val next = !_shuffleEnabled.value
        _shuffleEnabled.value = next
        _messages.tryEmit(if (next) "Shuffle On" else "Shuffle Off")
    }

    fun cycleRepeatMode() {
        val modes = RepeatMode.entries
        val next = modes[(modes.indexOf(_repeatMode.value) + 1) % modes.size]
        _repeatMode.value = next
        _messages.tryEmit("Repeat: ${next.label}")
    }

    suspend fun playQueueIndex(index: Int) {
        val media = _currentMedia.value ?: return
        if (index in media.queueList.indices && index != media.queueIndex) {
            openMedia(media.withSelectedIndex(index))
        }
    }

    fun toggleAudioOnlyMode() {
        val next = !engine.state.value.isAudioOnlyMode
        engine.setAudioOnlyMode(next)
        _messages.tryEmit(if (next) "Audio Only mode enabled" else "Video restored")
    }

    fun cycleAbRepeat(): String {
        val cur = _abRepeatState.value
        return when {
            cur.pointAMs == null -> {
                setAbPointA()
                "Point A set — tap again for B"
            }
            cur.pointBMs == null -> {
                if (setAbPointB()) {
                    "Looping A ⇄ B"
                } else {
                    clearAbRepeat()
                    "A-B Repeat cleared"
                }
            }
            else -> {
                clearAbRepeat()
                "A-B Repeat Off"
            }
        }
    }

    fun setMinimized(minimized: Boolean) {
        _isMinimized.value = minimized
    }

    suspend fun openMedia(media: PlaybackMedia) {
        saveActiveProgress()
        lastHandledEndUri = null
        lastHandledErrorUri = null
        lastSavedPausedUri = null
        lastSavedPausedPosMs = -1L
        manualAudioDelayMs = 0L
        activeEmbeddedAudioDelayMs = 0L
        activeExternalAudioDelayMs = 0L
        clearAbRepeat()
        if (_currentMedia.value != null && _currentMedia.value?.isAudioOnly != media.isAudioOnly) {
            _shuffleEnabled.value = false
            _repeatMode.value = RepeatMode.OFF
        }
        _isMinimized.value = false
        _currentMedia.value = media
        _pendingResumePromptMs.value = null

        val settings = preferencesRepository.settingsFlow.first()
        val uriString = media.uri.toString()
        val perFilePrefs = preferencesRepository.getPerFilePlaybackPrefs(uriString)
        val rawSavedPosition = preferencesRepository.getResumePositionMs(uriString)
        val knownDur = media.durationMs
        val isWatchedPastThreshold = UserPreferencesRepository.isResumeFinished(rawSavedPosition, knownDur)
        val boundedSavedPosition = when {
            isWatchedPastThreshold -> 0L
            knownDur > 2_000L -> rawSavedPosition.coerceIn(0L, knownDur - 2_000L)
            knownDur > 0L -> rawSavedPosition.coerceIn(0L, knownDur)
            else -> rawSavedPosition.coerceAtLeast(0L)
        }
        if (media.isAudioOnly && !media.isPrivate) {
            preferencesRepository.recordRecentAudioUri(uriString)
        }
        val startPos = if (settings.resumePlaybackAutomatically && boundedSavedPosition >= 2_000L) {
            boundedSavedPosition
        } else {
            0L
        }
        _resumedPastOneMinute.value = startPos > 60_000L

        if (!settings.resumePlaybackAutomatically && boundedSavedPosition >= 3_000L) {
            _pendingResumePromptMs.value = boundedSavedPosition
        }
        engine.setHasNextMedia(hasValidNextMedia(media))

        val perFileMode = perFilePrefs?.decoderModeName?.let { name ->
            runCatching { DecoderMode.valueOf(name) }.getOrNull()
        }
        val resolvedMode = perFileMode ?: when {
            uriString in settings.forcedSoftwareDecoderUris -> DecoderMode.SW
            uriString in settings.forcedHwCompatDecoderUris -> DecoderMode.HW_COMPAT
            else -> DecoderMode.HW
        }
        val restoredSubTrack = perFilePrefs?.subtitleTrackId
        val restoredSubsEnabled = if (restoredSubTrack != null) {
            restoredSubTrack >= 0
        } else {
            settings.subtitlesEnabled
        }
        val validatedExternalAudio = resolveValidatedExternalAudio(
            mediaUriString = uriString,
            rawExternalAudioUri = perFilePrefs?.externalAudioUri
        )
        val validatedExternalSubtitle = resolveValidatedExternalSubtitle(
            mediaUriString = uriString,
            rawExternalSubtitleUri = perFilePrefs?.externalSubtitleUri
        )
        activeEmbeddedAudioDelayMs = (perFilePrefs?.embeddedAudioDelayMs ?: 0L).coerceIn(-5_000L, 5_000L)
        activeExternalAudioDelayMs = if (validatedExternalAudio != null) {
            (perFilePrefs?.externalAudioDelayMs ?: 0L).coerceIn(-5_000L, 5_000L)
        } else {
            0L
        }
        val initialTrackAudioDelayMs = if (validatedExternalAudio != null) {
            activeExternalAudioDelayMs
        } else {
            activeEmbeddedAudioDelayMs
        }
        manualAudioDelayMs = initialTrackAudioDelayMs

        engine.open(
            uri = media.uri,
            mimeType = media.mimeType,
            knownDurationMs = media.durationMs,
            directFilePath = media.directFilePath,
            startPositionMs = startPos,
            initialSpeed = perFilePrefs?.speed ?: settings.defaultPlaybackSpeed,
            initialAspectRatio = settings.lastAspectRatio,
            initialSoundSettings = settings.soundSettings,
            subtitlesEnabled = restoredSubsEnabled,
            initialAudioDelayMs = initialTrackAudioDelayMs,
            initialSubtitleDelayMs = perFilePrefs?.subtitleDelayMs ?: 0L,
            initialAudioTrackId = perFilePrefs?.audioTrackId,
            initialSubtitleTrackId = restoredSubTrack?.takeIf { it >= 0 },
            initialExternalAudioUri = validatedExternalAudio?.first,
            initialExternalAudioLabel = validatedExternalAudio?.second,
            initialExternalAudioMimeType = validatedExternalAudio?.third,
            initialExternalSubtitleUri = validatedExternalSubtitle?.first,
            initialExternalSubtitleLabel = validatedExternalSubtitle?.second,
            initialExternalSubtitleMimeType = validatedExternalSubtitle?.third,
            forceSoftwareDecoder = resolvedMode == DecoderMode.SW,
            initialDecoderMode = resolvedMode,
            isPrivate = media.isPrivate,
            mediaTitle = if (media.isPrivate) "Private Media" else media.title,
            mediaArtist = if (media.isPrivate) null else media.artist,
            autoPlay = true,
            caller = "OpenMedia"
        )
        ensureMediaSessionConnected()

        val btConnected = checkBluetoothConnected()
        _isBluetoothConnected.value = btConnected
        if (btConnected && settings.bluetoothAutoSyncEnabled) {
            engine.setAudioDelayMs(settings.bluetoothAudioDelayMs)
            _bluetoothSyncBannerMs.value = settings.bluetoothAudioDelayMs
        } else {
            _bluetoothSyncBannerMs.value = null
        }
    }

    suspend fun retryCurrent() {
        val media = _currentMedia.value ?: return
        val st = engine.state.value
        val currentPos = if (st.status == PlaybackStatus.ERROR || st.error != null) 0L else st.positionMs
        lastHandledEndUri = null
        lastHandledErrorUri = null
        val settings = preferencesRepository.settingsFlow.first()
        engine.open(
            uri = media.uri,
            mimeType = media.mimeType,
            knownDurationMs = media.durationMs,
            directFilePath = media.directFilePath,
            startPositionMs = currentPos,
            initialSpeed = st.speed,
            initialAspectRatio = st.aspectRatioMode,
            initialSoundSettings = st.soundSettings,
            subtitlesEnabled = settings.subtitlesEnabled,
            initialAudioDelayMs = st.audioDelayMs,
            initialSubtitleDelayMs = st.subtitleDelayMs,
            initialSoftwareVolumePercent = st.softwareVolumePercent,
            initialAudioTrackId = st.selectedAudioTrackId,
            initialSubtitleTrackId = st.selectedSubtitleTrackId,
            initialExternalAudioUri = st.externalAudioUri?.let { runCatching { Uri.parse(it) }.getOrNull() },
            initialExternalAudioLabel = st.externalAudioLabel,
            initialExternalSubtitleUri = st.externalSubtitleUri?.let { runCatching { Uri.parse(it) }.getOrNull() },
            initialExternalSubtitleLabel = st.externalSubtitleLabel,
            forceSoftwareDecoder = st.isSoftwareDecoder,
            initialDecoderMode = st.decoderMode,
            isPrivate = media.isPrivate,
            mediaTitle = if (media.isPrivate) "Private Media" else media.title,
            mediaArtist = if (media.isPrivate) null else media.artist,
            autoPlay = true,
            caller = "UserRetry"
        )
        ensureMediaSessionConnected()
    }

    suspend fun retryWithSoftwareDecoder() {
        engine.retryWithSoftwareDecoder()
    }

    suspend fun switchDecoderModeAndReopen(mode: DecoderMode, caller: String = "UserPlaybackProblem") {
        engine.switchDecoderModeAndReopen(mode = mode, caller = caller)
    }

    suspend fun switchDecoderAndReopen(forceSoftwareDecoder: Boolean, caller: String = "UserPlaybackProblem") {
        engine.switchDecoderAndReopen(forceSoftwareDecoder = forceSoftwareDecoder, caller = caller)
    }

    fun seekTo(positionMs: Long, exact: Boolean = false) {
        _pendingResumePromptMs.value = null
        engine.seekTo(positionMs, exact = exact)
    }

    fun seekRecovery(positionMs: Long) {
        _pendingResumePromptMs.value = null
        engine.seekRecovery(positionMs)
    }

    fun dismissCorruptionRecoveryDialog() {
        engine.dismissCorruptionRecoveryDialog()
    }

    fun scrubTo(positionMs: Long) {
        _pendingResumePromptMs.value = null
        engine.scrubTo(positionMs)
    }

    fun accumulateDoubleTapSeek(stepDeltaMs: Long): Pair<Long, Long> {
        _pendingResumePromptMs.value = null
        return engine.accumulateDoubleTapSeek(stepDeltaMs)
    }

    fun captureFrameSnapshot(reason: String, allowThumbnailFallback: Boolean = false) =
        engine.captureFrameSnapshot(reason, allowThumbnailFallback)

    fun clearFrozenFrameOverlay(reason: String) = engine.clearFrozenFrameOverlay(reason)

    fun onPipTransition(enteringPip: Boolean) = engine.onPipTransition(enteringPip)

    fun registerSurfaceView(textureView: TextureView) = engine.registerSurfaceView(textureView)
    fun unregisterSurfaceView(textureView: TextureView) = engine.unregisterSurfaceView(textureView)
    fun onSurfaceViewCreated(textureView: TextureView, width: Int, height: Int) =
        engine.onSurfaceViewCreated(textureView, width, height)
    fun onSurfaceViewChanged(textureView: TextureView, width: Int, height: Int, source: String) =
        engine.onSurfaceViewChanged(textureView, width, height, source)
    fun onSurfaceViewDestroyed(textureView: TextureView) = engine.onSurfaceViewDestroyed(textureView)
    fun onTextureFrameRendered() = engine.onTextureFrameRendered()
    fun syncSurfaceSizeAndAspect(reason: String) = engine.syncSurfaceSizeAndAspect(reason)

    fun onForegroundResume(isKeyguardLocked: Boolean = false) {
        scope.launch {
            engine.onForegroundResume(isKeyguardLocked = isKeyguardLocked)
        }
    }

    fun onKeyguardUnlocked() {
        engine.onKeyguardUnlocked()
    }

    fun acceptResumePrompt() {
        val target = _pendingResumePromptMs.value ?: return
        _pendingResumePromptMs.value = null
        engine.seekTo(target)
    }

    fun dismissResumePrompt() {
        _pendingResumePromptMs.value = null
    }

    fun resumeFromBeginning() {
        _pendingResumePromptMs.value = null
        _resumedPastOneMinute.value = false
        engine.seekTo(0L)
        engine.play("ResumeFromBeginning")
    }

    suspend fun playNext() {
        val media = _currentMedia.value ?: return
        when {
            _shuffleEnabled.value && media.queueList.size > 1 -> {
                val candidates = media.queueList.indices.filter { it != media.queueIndex }
                openMedia(media.withSelectedIndex(candidates.random()))
            }
            media.queueIndex < media.queueList.lastIndex -> {
                openMedia(media.withSelectedIndex(media.queueIndex + 1))
            }
            _repeatMode.value == RepeatMode.ALL && media.queueList.isNotEmpty() -> {
                openMedia(media.withSelectedIndex(0))
            }
        }
    }

    suspend fun playPrevious() {
        val media = _currentMedia.value ?: return
        when {
            media.queueIndex > 0 -> {
                openMedia(media.withSelectedIndex(media.queueIndex - 1))
            }
            _repeatMode.value == RepeatMode.ALL && media.queueList.isNotEmpty() -> {
                openMedia(media.withSelectedIndex(media.queueList.lastIndex))
            }
        }
    }

    fun play() = engine.play("RepositoryPlay")

    fun pause() {
        engine.captureFrameSnapshot("UserPause", allowThumbnailFallback = false)
        engine.pause("RepositoryPause")
        scope.launch { saveActiveProgress() }
    }

    fun togglePlayPause() {
        val wasPlaying = engine.state.value.userWantsPlaying ||
                engine.state.value.status == PlaybackStatus.PLAYING
        if (wasPlaying) {
            engine.captureFrameSnapshot("UserTogglePause", allowThumbnailFallback = false)
        }
        engine.togglePlayPause("UserPlayPauseToggle")
        if (wasPlaying) {
            scope.launch { saveActiveProgress() }
        }
    }

    fun setSpeed(speed: Float) {
        engine.setSpeed(speed)
        val uriString = _currentMedia.value?.uri?.toString() ?: return
        scope.launch {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = uriString,
                speed = speed
            )
        }
    }

    fun setPitchCorrectionEnabled(enabled: Boolean) {
        engine.setPitchCorrectionEnabled(enabled)
    }

    fun saveActiveQueueAsPlaylist(name: String) {
        val queue = _currentMedia.value?.queueList.orEmpty()
        if (queue.isEmpty()) return
        val uris = queue.map { it.contentUri.toString() }
        scope.launch {
            val created = preferencesRepository.createPlaylistAndAdd(name, uris)
            _messages.emit("Saved ${uris.size} tracks to \"${created.name}\"")
        }
    }

    fun seekByDeltaMs(deltaMs: Long) {
        _pendingResumePromptMs.value = null
        engine.accumulateDoubleTapSeek(deltaMs)
    }

    fun playNextAsync() {
        scope.launch { playNext() }
    }

    fun playPreviousAsync() {
        scope.launch { playPrevious() }
    }

    fun enqueueNext(item: com.ovsplay.app.playback.model.PlaybackQueueItem): Boolean {
        val current = _currentMedia.value
        if (current == null) {
            openMediaAsync(
                PlaybackMedia(
                    uri = item.contentUri,
                    title = item.title,
                    displayName = item.displayName,
                    mimeType = item.mimeType,
                    durationMs = item.durationMs,
                    sizeBytes = item.sizeBytes,
                    width = item.width,
                    height = item.height,
                    bitrate = item.bitrate,
                    isAudioOnly = item.isAudioOnly,
                    artist = item.artist,
                    album = item.album,
                    directFilePath = item.directFilePath,
                    sourceInfo = item.sourceInfo,
                    queueIndex = 0,
                    queueList = listOf(item),
                    isPrivate = item.isPrivate
                )
            )
            return true
        }
        val mutable = current.queueList.toMutableList()
        val currentItem = mutable.getOrNull(current.queueIndex)
        if (currentItem?.contentUri == item.contentUri) {
            _messages.tryEmit("Already playing \"${item.title}\"")
            return false
        }
        val existingIdx = mutable.indexOfFirst { it.contentUri == item.contentUri }
        var adjustedCurrentIdx = current.queueIndex
        if (existingIdx >= 0) {
            mutable.removeAt(existingIdx)
            if (existingIdx < adjustedCurrentIdx) {
                adjustedCurrentIdx--
            }
        }
        val insertIdx = (adjustedCurrentIdx + 1).coerceIn(0, mutable.size)
        mutable.add(insertIdx, item)
        _currentMedia.value = current.copy(
            queueIndex = adjustedCurrentIdx,
            queueList = mutable
        )
        _messages.tryEmit("Playing next: ${item.title}")
        return true
    }

    fun addToQueue(item: com.ovsplay.app.playback.model.PlaybackQueueItem): Boolean {
        val current = _currentMedia.value
        if (current == null) {
            return enqueueNext(item)
        }
        val mutable = current.queueList.toMutableList()
        if (mutable.any { it.contentUri == item.contentUri }) {
            _messages.tryEmit("\"${item.title}\" is already in the queue")
            return false
        }
        mutable.add(item)
        _currentMedia.value = current.copy(queueList = mutable)
        _messages.tryEmit("Added to queue: ${item.title}")
        return true
    }

    fun removeQueueIndex(index: Int) {
        val current = _currentMedia.value ?: return
        if (index !in current.queueList.indices) return
        if (current.queueList.size <= 1) {
            _messages.tryEmit("Cannot remove the only item in queue")
            return
        }
        val mutable = current.queueList.toMutableList()
        mutable.removeAt(index)
        when {
            index == current.queueIndex -> {
                val nextIdx = index.coerceAtMost(mutable.lastIndex)
                val updated = current.copy(queueIndex = nextIdx, queueList = mutable)
                openMediaAsync(updated.withSelectedIndex(nextIdx))
            }
            index < current.queueIndex -> {
                _currentMedia.value = current.copy(
                    queueIndex = (current.queueIndex - 1).coerceAtLeast(0),
                    queueList = mutable
                )
            }
            else -> {
                _currentMedia.value = current.copy(queueList = mutable)
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val current = _currentMedia.value ?: return
        if (fromIndex !in current.queueList.indices ||
            toIndex !in current.queueList.indices ||
            fromIndex == toIndex
        ) return
        val mutable = current.queueList.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val newCurrentIdx = when {
            current.queueIndex == fromIndex -> toIndex
            fromIndex < current.queueIndex && toIndex >= current.queueIndex -> current.queueIndex - 1
            fromIndex > current.queueIndex && toIndex <= current.queueIndex -> current.queueIndex + 1
            else -> current.queueIndex
        }
        _currentMedia.value = current.copy(
            queueIndex = newCurrentIdx,
            queueList = mutable
        )
    }

    fun clearUpcomingQueue() {
        val current = _currentMedia.value ?: return
        val activeItem = current.queueList.getOrNull(current.queueIndex) ?: return
        _currentMedia.value = current.copy(
            queueIndex = 0,
            queueList = listOf(activeItem)
        )
        _messages.tryEmit("Cleared upcoming queue")
    }

    fun toggleCurrentAudioFavorite() {
        val uriString = _currentMedia.value?.uri?.toString() ?: return
        scope.launch {
            val nowFav = preferencesRepository.toggleFavoriteAudioUri(uriString)
            _messages.tryEmit(if (nowFav) "Added to Favorites" else "Removed from Favorites")
        }
    }

    fun isCurrentMediaPrivate(): Boolean =
        engine.state.value.isCurrentMediaPrivate || (_currentMedia.value?.isPrivate == true)

    fun setSoftwareVolumeBoost(percent: Int) {
        engine.setSoftwareVolumeBoost(percent)
    }

    fun toggleMute() {
        engine.toggleMute()
    }

    fun setAspectRatio(mode: AspectRatioMode) {
        engine.setAspectRatio(mode)
        scope.launch {
            preferencesRepository.updateAspectRatioMode(mode)
        }
    }

    fun setSoundProfile(preset: SoundProfilePreset) {
        val cur = engine.state.value.soundSettings
        val next = cur.copy(
            profile = preset,
            preampDb = preset.preampDb,
            bandsDb = preset.bandsDb
        )
        engine.setSoundSettings(next)
        scope.launch { preferencesRepository.updateSoundSettings(next) }
    }

    fun setAudioChannelMode(channelMode: AudioChannelMode) {
        val cur = engine.state.value.soundSettings
        val next = cur.copy(channelMode = channelMode)
        engine.setSoundSettings(next)
        scope.launch { preferencesRepository.updateSoundSettings(next) }
    }

    fun setSoundEqualizerBand(bandIndex: Int, gainDb: Float) {
        val cur = engine.state.value.soundSettings
        if (bandIndex !in cur.bandsDb.indices) return
        val updatedBands = cur.bandsDb.toMutableList().apply {
            this[bandIndex] = gainDb.coerceIn(-12f, 12f)
        }
        val next = cur.copy(
            profile = SoundProfilePreset.CUSTOM,
            bandsDb = updatedBands
        )
        engine.setSoundSettings(next)
        scope.launch { preferencesRepository.updateSoundSettings(next) }
    }

    fun setSoundPreamp(preampDb: Float) {
        val cur = engine.state.value.soundSettings
        val next = cur.copy(
            profile = SoundProfilePreset.CUSTOM,
            preampDb = preampDb.coerceIn(-12f, 12f)
        )
        engine.setSoundSettings(next)
        scope.launch { preferencesRepository.updateSoundSettings(next) }
    }

    fun resetSoundSettings() {
        val next = SoundSettings()
        engine.setSoundSettings(next)
        scope.launch { preferencesRepository.updateSoundSettings(next) }
    }

    fun selectAudioTrack(trackId: Int) {
        val targetTrack = engine.state.value.audioTracks.firstOrNull { it.id == trackId }
        val nextDelay = if (targetTrack?.isExternal == true) {
            activeExternalAudioDelayMs
        } else {
            activeEmbeddedAudioDelayMs
        }
        manualAudioDelayMs = nextDelay
        engine.setAudioDelayMs(nextDelay)
        engine.selectAudioTrack(trackId)
        val uriString = _currentMedia.value?.uri?.toString() ?: return
        scope.launch {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = uriString,
                audioTrackId = trackId,
                updateAudioTrack = true
            )
        }
    }

    fun selectSubtitleTrack(trackId: Int) {
        engine.selectSubtitleTrack(trackId)
        val uriString = _currentMedia.value?.uri?.toString()
        scope.launch {
            preferencesRepository.updateSubtitlesEnabled(trackId >= 0)
            if (uriString != null) {
                preferencesRepository.updatePerFilePlaybackPrefs(
                    uriString = uriString,
                    subtitleTrackId = trackId,
                    updateSubtitleTrack = true
                )
            }
        }
    }

    fun disableSubtitles() {
        engine.disableSubtitles()
        val uriString = _currentMedia.value?.uri?.toString()
        scope.launch {
            preferencesRepository.updateSubtitlesEnabled(false)
            if (uriString != null) {
                preferencesRepository.updatePerFilePlaybackPrefs(
                    uriString = uriString,
                    subtitleTrackId = -1,
                    updateSubtitleTrack = true
                )
            }
        }
    }

    fun setSubtitlesMasterEnabled(enabled: Boolean) {
        scope.launch {
            preferencesRepository.updateSubtitlesEnabled(enabled)
        }
        if (!enabled) {
            engine.disableSubtitles()
        } else {
            val st = engine.state.value
            if (st.selectedSubtitleTrackId == null) {
                val firstTrack = st.subtitleTracks.firstOrNull()
                if (firstTrack != null) {
                    engine.selectSubtitleTrack(firstTrack.id)
                }
            }
        }
    }

    suspend fun addExternalSubtitle(uri: Uri): Result<String> {
        val validation = withContext(Dispatchers.IO) {
            ExternalSubtitleSupport.validateExternalSubtitleUri(appContext, uri)
        }
        if (validation is ExternalSubtitleValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.reason))
        }
        val valid = validation as ExternalSubtitleValidationResult.Valid
        ExternalSubtitleSupport.takePersistableReadPermission(appContext, uri)
        val added = engine.addExternalSubtitle(
            uri = uri,
            label = valid.displayName,
            mimeType = valid.mimeType
        )
        if (!added) {
            return Result.failure(IllegalStateException("No active media session."))
        }
        preferencesRepository.updateSubtitlesEnabled(true)
        val activeMedia = _currentMedia.value
        if (activeMedia != null && !activeMedia.isPrivate) {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = activeMedia.uri.toString(),
                externalSubtitleUri = uri.toString(),
                updateExternalSubtitleUri = true
            )
        }
        return Result.success(valid.displayName)
    }

    suspend fun removeExternalSubtitle(): Boolean {
        val removed = engine.removeExternalSubtitle()
        val activeUri = _currentMedia.value?.uri?.toString()
        if (activeUri != null) {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = activeUri,
                externalSubtitleUri = null,
                updateExternalSubtitleUri = true
            )
        }
        return removed
    }

    suspend fun updateSubtitleAppearance(overrides: SubtitleAppearanceOverrides) {
        preferencesRepository.updateSubtitleAppearance(overrides)
    }

    internal suspend fun resolveValidatedExternalSubtitle(
        mediaUriString: String,
        rawExternalSubtitleUri: String?
    ): Triple<Uri, String, String?>? {
        if (rawExternalSubtitleUri.isNullOrBlank()) return null
        val subUri = runCatching { Uri.parse(rawExternalSubtitleUri) }.getOrNull()
        val readable = if (subUri != null) {
            withContext(Dispatchers.IO) {
                ExternalSubtitleSupport.isUriReadable(appContext, subUri)
            }
        } else {
            false
        }
        if (subUri == null || !readable) {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = mediaUriString,
                externalSubtitleUri = null,
                updateExternalSubtitleUri = true
            )
            return null
        }
        val label = withContext(Dispatchers.IO) {
            ExternalSubtitleSupport.resolveDisplayName(appContext, subUri)
        } ?: "External Subtitle"
        val mime = ExternalSubtitleSupport.guessMimeTypeFromExtension(
            ExternalSubtitleSupport.extractExtension(label)
        )
        return Triple(subUri, label, mime)
    }

    suspend fun addExternalAudio(uri: Uri): Result<String> {
        val validation = withContext(Dispatchers.IO) {
            ExternalAudioSupport.validateExternalAudioUri(appContext, uri)
        }
        if (validation is ExternalAudioValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.reason))
        }
        val valid = validation as ExternalAudioValidationResult.Valid
        ExternalAudioSupport.takePersistableReadPermission(appContext, uri)

        val uriStr = uri.toString()
        val settings = preferencesRepository.settingsFlow.first()
        val totalPersisted = runCatching {
            appContext.contentResolver.persistedUriPermissions.size
        }.getOrDefault(0)
        val toRelease = preferencesRepository.recordPersistedExternalAudioUri(
            uriString = uriStr,
            totalPersistedCount = totalPersisted,
            protectedUris = settings.safTreeUris
        )
        if (toRelease.isNotEmpty()) {
            ExternalAudioSupport.releasePersistableReadPermissions(appContext, toRelease)
        }

        val attached = engine.setExternalAudio(
            uri = uri,
            label = valid.displayName,
            mimeType = valid.mimeType
        )
        if (!attached) {
            return Result.failure(IllegalStateException("No active media session."))
        }
        activeExternalAudioDelayMs = 0L
        manualAudioDelayMs = 0L
        engine.setAudioDelayMs(0L)
        val activeMedia = _currentMedia.value
        if (activeMedia != null && !activeMedia.isPrivate) {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = activeMedia.uri.toString(),
                externalAudioUri = uriStr,
                updateExternalAudioUri = true,
                externalAudioDelayMs = 0L,
                updateExternalAudioDelay = true
            )
        }
        return Result.success(valid.displayName)
    }

    suspend fun removeExternalAudio(): Boolean {
        val removed = engine.removeExternalAudio()
        activeExternalAudioDelayMs = 0L
        manualAudioDelayMs = activeEmbeddedAudioDelayMs
        engine.setAudioDelayMs(activeEmbeddedAudioDelayMs)
        val activeUri = _currentMedia.value?.uri?.toString()
        if (activeUri != null) {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = activeUri,
                externalAudioUri = null,
                updateExternalAudioUri = true,
                externalAudioDelayMs = 0L,
                updateExternalAudioDelay = true
            )
        }
        return removed
    }

    internal suspend fun resolveValidatedExternalAudio(
        mediaUriString: String,
        rawExternalAudioUri: String?
    ): Triple<Uri, String, String?>? {
        if (rawExternalAudioUri.isNullOrBlank()) return null
        val extUri = runCatching { Uri.parse(rawExternalAudioUri) }.getOrNull()
        val readable = if (extUri != null) {
            withContext(Dispatchers.IO) {
                ExternalAudioSupport.isUriReadable(appContext, extUri)
            }
        } else {
            false
        }
        if (extUri == null || !readable) {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = mediaUriString,
                externalAudioUri = null,
                updateExternalAudioUri = true
            )
            preferencesRepository.removePersistedExternalAudioUri(rawExternalAudioUri)
            return null
        }
        val label = withContext(Dispatchers.IO) {
            ExternalAudioSupport.resolveDisplayName(appContext, extUri)
        } ?: "External Audio"
        val mime = ExternalAudioSupport.guessMimeTypeFromExtension(
            ExternalAudioSupport.extractExtension(label)
        )
        return Triple(extUri, label, mime)
    }

    fun setAudioDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-5_000L, 5_000L)
        manualAudioDelayMs = clamped
        engine.setAudioDelayMs(clamped)
        val st = engine.state.value
        val isExternalActive = st.audioTracks.firstOrNull { it.id == st.selectedAudioTrackId }?.isExternal == true
        if (isExternalActive) {
            activeExternalAudioDelayMs = clamped
        } else {
            activeEmbeddedAudioDelayMs = clamped
        }
        val activeMedia = _currentMedia.value ?: return
        if (activeMedia.isPrivate) return
        val uriString = activeMedia.uri.toString()
        scope.launch {
            if (isExternalActive) {
                preferencesRepository.updatePerFilePlaybackPrefs(
                    uriString = uriString,
                    externalAudioDelayMs = clamped,
                    updateExternalAudioDelay = true
                )
            } else {
                preferencesRepository.updatePerFilePlaybackPrefs(
                    uriString = uriString,
                    embeddedAudioDelayMs = clamped,
                    updateEmbeddedAudioDelay = true
                )
            }
        }
    }

    fun setSubtitleDelayMs(delayMs: Long) {
        engine.setSubtitleDelayMs(delayMs)
        val uriString = _currentMedia.value?.uri?.toString() ?: return
        scope.launch {
            preferencesRepository.updatePerFilePlaybackPrefs(
                uriString = uriString,
                subtitleDelayMs = delayMs.coerceIn(-10_000L, 10_000L),
                updateSubtitleDelay = true
            )
        }
    }

    suspend fun captureScreenshot(): Result<String> = engine.captureScreenshot()

    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        engine.setAudioFadeFraction(1.0f)

        if (option == SleepTimerOption.OFF) {
            _sleepTimerState.value = SleepTimerState(customMinutes = _sleepTimerState.value.customMinutes)
            return
        }

        if (option == SleepTimerOption.END_OF_MEDIA) {
            _sleepTimerState.value = SleepTimerState(
                option = option,
                remainingMs = null,
                customMinutes = _sleepTimerState.value.customMinutes
            )
            return
        }

        val totalMs = option.durationMs ?: return
        startCountdownSleepTimer(option = option, totalMs = totalMs)
    }

    fun setCustomSleepTimer(minutes: Int) {
        val clampedMin = minutes.coerceIn(1, 180)
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        engine.setAudioFadeFraction(1.0f)
        startCountdownSleepTimer(
            option = SleepTimerOption.CUSTOM,
            totalMs = clampedMin * 60_000L,
            customMinutes = clampedMin
        )
    }

    private fun startCountdownSleepTimer(
        option: SleepTimerOption,
        totalMs: Long,
        customMinutes: Int = _sleepTimerState.value.customMinutes
    ) {
        _sleepTimerState.value = SleepTimerState(
            option = option,
            remainingMs = totalMs,
            customMinutes = customMinutes
        )
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L) {
                delay(1_000L)
                remaining = (remaining - 1_000L).coerceAtLeast(0L)
                if (remaining in 1L..5_000L) {
                    engine.setAudioFadeFraction(remaining / 5_000f)
                }
                _sleepTimerState.update { it.copy(remainingMs = remaining) }
            }
            pause()
            clearSleepTimer()
            _messages.tryEmit("Sleep timer paused playback.")
        }
    }

    private fun clearSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        engine.setAudioFadeFraction(1.0f)
        _sleepTimerState.value = SleepTimerState(customMinutes = _sleepTimerState.value.customMinutes)
    }

    fun setAbPointA(): Boolean {
        val pos = engine.state.value.positionMs.coerceAtLeast(0L)
        val currentB = _abRepeatState.value.pointBMs
        _abRepeatState.value = if (currentB != null && currentB <= pos + 500L) {
            AbRepeatState(pointAMs = pos, pointBMs = null)
        } else {
            AbRepeatState(pointAMs = pos, pointBMs = currentB)
        }
        return true
    }

    fun setAbPointB(): Boolean {
        val pos = engine.state.value.positionMs.coerceAtLeast(0L)
        val pointA = _abRepeatState.value.pointAMs ?: return false
        if (pos <= pointA + 500L) return false
        _abRepeatState.value = AbRepeatState(pointAMs = pointA, pointBMs = pos)
        return true
    }

    fun clearAbRepeat() {
        _abRepeatState.value = AbRepeatState()
    }

    suspend fun onBackgrounded(keepAudioInBackground: Boolean = false) {
        val active = _currentMedia.value
        val st = engine.state.value
        val wasPlaying = st.status == PlaybackStatus.PLAYING || st.status == PlaybackStatus.BUFFERING
        saveActiveProgress()
        if (active != null) {
            persistSnapshotLocked(active, st, wasPlaying = wasPlaying)
        }
        engine.onBackgrounded(keepAudioInBackground = keepAudioInBackground)
    }

    suspend fun stopSession() {
        stopPeriodicSnapshotSaver()
        saveActiveProgress()
        preferencesRepository.saveActivePlaybackSnapshot(null)
        clearSleepTimer()
        clearAbRepeat()
        _isMinimized.value = false
        _pendingResumePromptMs.value = null
        _resumedPastOneMinute.value = false
        _currentMedia.value = null
        lastHandledEndUri = null
        manualAudioDelayMs = 0L
        activeEmbeddedAudioDelayMs = 0L
        activeExternalAudioDelayMs = 0L
        releaseMediaSessionController()
        engine.stop("StopSession")
    }

    fun openMediaAsync(media: PlaybackMedia) {
        scope.launch { openMedia(media) }
    }

    fun stopSessionAsync() {
        scope.launch { stopSession() }
    }

    /**
     * Immediately stops playback and clears the active session synchronously so
     * private/locked media leaves zero Mini-Player or background audio on exit.
     */
    fun stopAndClearSession() {
        stopPeriodicSnapshotSaver()
        clearSleepTimer()
        clearAbRepeat()
        _isMinimized.value = false
        _pendingResumePromptMs.value = null
        _resumedPastOneMinute.value = false
        _currentMedia.value = null
        lastHandledEndUri = null
        manualAudioDelayMs = 0L
        activeEmbeddedAudioDelayMs = 0L
        activeExternalAudioDelayMs = 0L
        releaseMediaSessionController()
        engine.clearFrozenFrameOverlay("PrivateStealthExit")
        engine.pause("PrivateStealthExit")
        scope.launch {
            preferencesRepository.saveActivePlaybackSnapshot(null)
            engine.stop("PrivateStealthExit")
        }
    }

    fun onBackgroundedAsync(keepAudioInBackground: Boolean = false) {
        scope.launch { onBackgrounded(keepAudioInBackground) }
    }

    suspend fun restoreSnapshotAfterProcessDeathIfNeeded(): PlaybackMedia? {
        if (_currentMedia.value != null) return null
        val snapshot = preferencesRepository.loadActivePlaybackSnapshot() ?: return null
        val uri = runCatching { Uri.parse(snapshot.uriString) }.getOrNull() ?: return null
        val sourceInfo = MediaSourceInfo.fromMediaStore(
            uri = uri,
            volumeName = null,
            relativePath = null,
            bucketDisplayName = null
        )
        val queueItem = PlaybackQueueItem(
            id = "restored_${uri.hashCode()}",
            contentUri = uri,
            title = snapshot.title,
            displayName = snapshot.title,
            mimeType = snapshot.mimeType,
            durationMs = snapshot.durationMs,
            sizeBytes = 0L,
            width = 0,
            height = 0,
            isAudioOnly = snapshot.isAudioOnly,
            directFilePath = snapshot.directFilePath,
            sourceInfo = sourceInfo,
            isPrivate = false
        )
        val media = PlaybackMedia(
            uri = uri,
            title = snapshot.title,
            displayName = snapshot.title,
            mimeType = snapshot.mimeType,
            durationMs = snapshot.durationMs,
            sizeBytes = 0L,
            width = 0,
            height = 0,
            isAudioOnly = snapshot.isAudioOnly,
            directFilePath = snapshot.directFilePath,
            sourceInfo = sourceInfo,
            queueIndex = 0,
            queueList = listOf(queueItem),
            isPrivate = false
        )
        _currentMedia.value = media
        _isMinimized.value = snapshot.isMinimized
        val settings = preferencesRepository.settingsFlow.first()
        val aspectRatio = runCatching { AspectRatioMode.valueOf(snapshot.aspectRatioName) }
            .getOrDefault(settings.lastAspectRatio)
        val validatedExternalAudio = resolveValidatedExternalAudio(
            mediaUriString = snapshot.uriString,
            rawExternalAudioUri = snapshot.externalAudioUri
        )
        val validatedExternalSubtitle = resolveValidatedExternalSubtitle(
            mediaUriString = snapshot.uriString,
            rawExternalSubtitleUri = snapshot.externalSubtitleUri
        )
        engine.open(
            uri = media.uri,
            mimeType = media.mimeType,
            knownDurationMs = media.durationMs,
            directFilePath = media.directFilePath,
            startPositionMs = snapshot.positionMs,
            initialSpeed = snapshot.speed,
            initialAspectRatio = aspectRatio,
            initialSoundSettings = settings.soundSettings,
            subtitlesEnabled = settings.subtitlesEnabled,
            initialAudioDelayMs = snapshot.audioDelayMs,
            initialSubtitleDelayMs = snapshot.subtitleDelayMs,
            initialSoftwareVolumePercent = snapshot.softwareVolumePercent,
            initialAudioTrackId = snapshot.audioTrackId,
            initialSubtitleTrackId = snapshot.subtitleTrackId,
            initialExternalAudioUri = validatedExternalAudio?.first,
            initialExternalAudioLabel = validatedExternalAudio?.second,
            initialExternalAudioMimeType = validatedExternalAudio?.third,
            initialExternalSubtitleUri = validatedExternalSubtitle?.first,
            initialExternalSubtitleLabel = validatedExternalSubtitle?.second,
            initialExternalSubtitleMimeType = validatedExternalSubtitle?.third,
            forceSoftwareDecoder = snapshot.useSoftwareDecoder,
            mediaTitle = media.title,
            mediaArtist = media.artist,
            autoPlay = snapshot.wasPlaying
        )
        ensureMediaSessionConnected()
        return media
    }

    @OptIn(UnstableApi::class)
    private fun ensureMediaSessionConnected() {
        if (mediaControllerFuture != null) return
        runCatching {
            val token = SessionToken(
                appContext,
                ComponentName(appContext, OvsMediaPlaybackService::class.java)
            )
            mediaControllerFuture = MediaController.Builder(appContext, token).buildAsync()
        }
    }

    private fun releaseMediaSessionController() {
        val future = mediaControllerFuture ?: return
        mediaControllerFuture = null
        runCatching { MediaController.releaseFuture(future) }
    }

    private suspend fun persistSnapshotLocked(
        media: PlaybackMedia,
        state: PlaybackEngineState,
        wasPlaying: Boolean
    ) {
        if (media.isPrivate) return
        preferencesRepository.saveActivePlaybackSnapshot(
            ActivePlaybackSnapshot(
                uriString = media.uri.toString(),
                title = media.title,
                mimeType = media.mimeType,
                durationMs = state.durationMs.takeIf { it > 0L } ?: media.durationMs,
                directFilePath = media.directFilePath,
                isAudioOnly = media.isAudioOnly,
                positionMs = state.positionMs,
                speed = state.speed,
                aspectRatioName = state.aspectRatioMode.name,
                softwareVolumePercent = state.softwareVolumePercent,
                audioTrackId = state.selectedAudioTrackId,
                subtitleTrackId = state.selectedSubtitleTrackId,
                subtitleDelayMs = state.subtitleDelayMs,
                useSoftwareDecoder = state.isSoftwareDecoder,
                wasPlaying = wasPlaying,
                isMinimized = _isMinimized.value,
                savedAtMs = System.currentTimeMillis(),
                externalAudioUri = state.externalAudioUri,
                externalSubtitleUri = state.externalSubtitleUri,
                audioDelayMs = state.audioDelayMs
            )
        )
    }

    private suspend fun saveActiveProgress() {
        val media = _currentMedia.value ?: return
        val st = engine.state.value
        if (st.status == PlaybackStatus.ERROR || st.error != null) return
        saveCurrentPosition(media.uri.toString(), st.positionMs, st.durationMs)
    }

    private suspend fun saveCurrentPosition(uriString: String, positionMs: Long, durationMs: Long) {
        preferencesRepository.saveResumePosition(
            uriString = uriString,
            positionMs = positionMs,
            durationMs = durationMs
        )
    }

    private fun formatSignedMs(ms: Long): String = if (ms >= 0L) "+${ms}ms" else "${ms}ms"

    private fun isValidQueueUri(uri: Uri?): Boolean {
        return uri != null && uri != Uri.EMPTY && uri.toString().isNotBlank()
    }

    private fun hasValidNextMedia(media: PlaybackMedia): Boolean {
        val nextIdx = media.queueIndex + 1
        val nextItem = media.queueList.getOrNull(nextIdx)
        return nextItem != null && isValidQueueUri(nextItem.contentUri)
    }
}