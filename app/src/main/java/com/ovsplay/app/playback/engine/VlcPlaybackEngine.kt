package com.ovsplay.app.playback.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.ViewGroup
import com.ovsplay.app.core.preferences.AudioChannelMode
import com.ovsplay.app.core.preferences.PicturePreset
import com.ovsplay.app.core.preferences.PictureSettings
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.core.preferences.SubtitleColorPreset
import com.ovsplay.app.core.preferences.SubtitleSizePreset
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.playback.model.AudioTrackInfo
import com.ovsplay.app.playback.model.SubtitleTrackInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Single-instance LibVLC playback engine tuned for 4K 10-bit HEVC hardware playback,
 * reliable SurfaceView attachment (false, false), stale FD/codec silent recovery on ON_RESUME,
 * 200% software volume boost, and PixelCopy screenshot capture.
 */
class VlcPlaybackEngine(context: Context) : PlaybackEngine {

    private val appContext = context.applicationContext
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val initMutex = Mutex()
    private val mediaOpMutex = Mutex()
    private val pfdLock = Any()
    private val isReleased = AtomicBoolean(false)

    @Volatile
    private var libVlc: LibVLC? = null

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    private var activePfd: ParcelFileDescriptor? = null
    private var currentUri: Uri? = null
    private var currentMimeType: String? = null
    private var currentDirectFilePath: String? = null
    private var lastOpenKnownDurationMs: Long = 0L
    private var pendingSeekMs: Long? = null
    private var pendingSubtitlesEnabled: Boolean = true
    private var pendingSubtitleSize: SubtitleSizePreset = SubtitleSizePreset.NORMAL
    private var pendingSubtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE
    private var pauseAfterFirstFrame: Boolean = false
    private var hasAppliedInitialSubtitleRule: Boolean = false
    private val externalSubtitleLabels = LinkedHashMap<String, String>()
    private var externalSubtitleOriginUris = mutableListOf<Uri>()

    @Volatile
    private var isBackgrounded: Boolean = false

    @Volatile
    private var needsSilentRecovery: Boolean = false

    @Volatile
    private var lastResumeTimestampMs: Long = 0L

    @Volatile
    private var hasAttemptedPostResumeRecovery: Boolean = false

    @Volatile
    private var lastKnownPositionMs: Long = 0L

    @Volatile
    private var lastVlcPositionMs: Long = 0L

    private var scrubJob: Job? = null
    private var filterReloadJob: Job? = null
    private var playWatchdogJob: Job? = null
    @Volatile
    private var lastSeekTimestampMs: Long = 0L
    @Volatile
    private var watchdogBaselinePosMs: Long = -1L

    @Volatile
    private var audioFadeFraction: Float = 1.0f

    private var attachedLayoutRef: WeakReference<VLCVideoLayout>? = null
    private var pendingLayoutRef: WeakReference<VLCVideoLayout>? = null

    private val _state = MutableStateFlow(PlaybackEngineState())
    override val state: StateFlow<PlaybackEngineState> = _state.asStateFlow()

    private val eventListener = MediaPlayer.EventListener { event ->
        if (isReleased.get()) return@EventListener
        handleVlcEvent(event)
    }

    private sealed interface OpenPfdResult {
        data class Opened(val pfd: ParcelFileDescriptor) : OpenPfdResult
        data class Failed(val error: PlaybackError) : OpenPfdResult
    }

    private suspend fun ensureInitialized(): Boolean = initMutex.withLock {
        if (isReleased.get()) return@withLock false
        if (libVlc != null && mediaPlayer != null) return@withLock true

        val (vlc, player) = withContext(Dispatchers.IO) {
            val options = arrayListOf(
                "--avcodec-hw=any",
                "--file-caching=5000",
                "--network-caching=3000",
                "--audio-time-stretch",
                "--no-stats"
            )
            val createdVlc = LibVLC(appContext, options)
            val createdPlayer = MediaPlayer(createdVlc)
            createdVlc to createdPlayer
        }

        if (isReleased.get()) {
            withContext(Dispatchers.IO) {
                runCatching { player.release() }
                runCatching { vlc.release() }
            }
            return@withLock false
        }

        player.setEventListener(eventListener)
        libVlc = vlc
        mediaPlayer = player

        pendingLayoutRef?.get()?.let { layout ->
            withContext(Dispatchers.Main.immediate) {
                attachLayoutInternal(player, layout, forceReattach = false)
            }
        }
        true
    }

    override suspend fun open(
        uri: Uri,
        mimeType: String?,
        knownDurationMs: Long,
        directFilePath: String?,
        startPositionMs: Long,
        initialSpeed: Float,
        initialAspectRatio: AspectRatioMode,
        initialPictureSettings: PictureSettings,
        initialSoundSettings: SoundSettings,
        subtitlesEnabled: Boolean,
        subtitleSize: SubtitleSizePreset,
        subtitleColor: SubtitleColorPreset,
        autoPlay: Boolean
    ) {
        scrubJob?.cancel()
        scrubJob = null
        filterReloadJob?.cancel()
        filterReloadJob = null
        playWatchdogJob?.cancel()
        playWatchdogJob = null
        watchdogBaselinePosMs = -1L
        mediaOpMutex.withLock {
            val isSameMedia = currentUri == uri
            if (!isSameMedia) {
                externalSubtitleOriginUris.clear()
            }
            openInternalLocked(
                uri = uri,
                mimeType = mimeType,
                knownDurationMs = knownDurationMs,
                directFilePath = directFilePath,
                startPositionMs = startPositionMs,
                initialSpeed = initialSpeed,
                softwareVolume = _state.value.softwareVolumePercent,
                isMuted = _state.value.isMuted,
                initialAspectRatio = initialAspectRatio,
                initialPictureSettings = initialPictureSettings,
                initialSoundSettings = initialSoundSettings,
                subtitlesEnabled = subtitlesEnabled,
                subtitleSize = subtitleSize,
                subtitleColor = subtitleColor,
                autoPlay = autoPlay,
                reattachExternalSubtitles = isSameMedia
            )
        }
    }

    private suspend fun openInternalLocked(
        uri: Uri,
        mimeType: String?,
        knownDurationMs: Long,
        directFilePath: String?,
        startPositionMs: Long,
        initialSpeed: Float,
        softwareVolume: Int,
        isMuted: Boolean,
        initialAspectRatio: AspectRatioMode,
        initialPictureSettings: PictureSettings,
        initialSoundSettings: SoundSettings,
        subtitlesEnabled: Boolean,
        subtitleSize: SubtitleSizePreset,
        subtitleColor: SubtitleColorPreset,
        autoPlay: Boolean,
        reattachExternalSubtitles: Boolean
    ) {
        if (!ensureInitialized()) return

        val player = mediaPlayer ?: return
        val vlc = libVlc ?: return

        withContext(Dispatchers.Main.immediate) {
            runCatching { player.stop() }
        }
        closeActivePfd()
        clearTempSubtitles()
        externalSubtitleLabels.clear()

        currentUri = uri
        currentMimeType = mimeType
        currentDirectFilePath = directFilePath
        lastOpenKnownDurationMs = knownDurationMs
        pendingSeekMs = startPositionMs.takeIf { it > 0L }
        lastKnownPositionMs = startPositionMs.coerceAtLeast(0L)
        lastVlcPositionMs = startPositionMs.coerceAtLeast(0L)
        pendingSubtitlesEnabled = subtitlesEnabled
        pendingSubtitleSize = subtitleSize
        pendingSubtitleColor = subtitleColor
        pauseAfterFirstFrame = !autoPlay
        hasAppliedInitialSubtitleRule = false
        needsSilentRecovery = false
        lastSeekTimestampMs = 0L
        audioFadeFraction = 1.0f

        val clampedSpeed = normalizeSpeed(initialSpeed)
        val clampedVolume = softwareVolume.coerceIn(100, 200)
        _state.value = PlaybackEngineState(
            status = PlaybackStatus.OPENING,
            positionMs = startPositionMs.coerceAtLeast(0L),
            durationMs = knownDurationMs.coerceAtLeast(0L),
            speed = clampedSpeed,
            softwareVolumePercent = clampedVolume,
            isMuted = isMuted,
            aspectRatioMode = initialAspectRatio,
            pictureSettings = initialPictureSettings,
            soundSettings = initialSoundSettings,
            subtitleSize = subtitleSize,
            subtitleColor = subtitleColor,
            error = null
        )

        val readableFilePath = withContext(Dispatchers.IO) {
            directFilePath?.takeIf { path ->
                path.isNotBlank() && runCatching {
                    val f = File(path)
                    f.exists() && f.isFile && f.canRead()
                }.getOrDefault(false)
            }
        }

        val media: Media = if (readableFilePath != null) {
            withContext(Dispatchers.IO) {
                Media(vlc, readableFilePath).apply {
                    configureMediaOptions(
                        startPositionMs = startPositionMs,
                        subtitleSize = subtitleSize,
                        subtitleColor = subtitleColor,
                        pictureSettings = initialPictureSettings,
                        soundSettings = initialSoundSettings
                    )
                }
            }
        } else {
            val pfdResult = withContext(Dispatchers.IO) {
                try {
                    val descriptor = appContext.contentResolver.openFileDescriptor(uri, "r")
                    if (descriptor != null) {
                        OpenPfdResult.Opened(descriptor)
                    } else {
                        OpenPfdResult.Failed(
                            PlaybackError.InvalidOrRevokedUri("Unable to open media descriptor.")
                        )
                    }
                } catch (_: FileNotFoundException) {
                    OpenPfdResult.Failed(
                        PlaybackError.InvalidOrRevokedUri("Media file could not be found or was moved.")
                    )
                } catch (_: SecurityException) {
                    OpenPfdResult.Failed(
                        PlaybackError.InvalidOrRevokedUri("Permission to open this media file was revoked.")
                    )
                } catch (e: Exception) {
                    OpenPfdResult.Failed(
                        PlaybackError.Unknown(e.message ?: "Unable to open media file.")
                    )
                }
            }

            if (pfdResult is OpenPfdResult.Failed) {
                _state.update { it.copy(status = PlaybackStatus.ERROR, error = pfdResult.error) }
                return
            }

            val pfd = (pfdResult as OpenPfdResult.Opened).pfd
            synchronized(pfdLock) {
                activePfd = pfd
            }

            withContext(Dispatchers.IO) {
                Media(vlc, pfd.fileDescriptor).apply {
                    configureMediaOptions(
                        startPositionMs = startPositionMs,
                        subtitleSize = subtitleSize,
                        subtitleColor = subtitleColor,
                        pictureSettings = initialPictureSettings,
                        soundSettings = initialSoundSettings
                    )
                }
            }
        }

        withContext(Dispatchers.Main.immediate) {
            runCatching {
                player.setVideoScale(initialAspectRatio.vlcScaleType)
                player.media = media
                media.release()
                player.rate = clampedSpeed
                applyEqualizer(player, initialSoundSettings)
                applyEffectiveVolume(player)
                player.setAudioDelay(0L)
                player.setSpuDelay(0L)
                player.play()
            }.onFailure { throwable ->
                runCatching { media.release() }
                closeActivePfd()
                _state.update {
                    it.copy(
                        status = PlaybackStatus.ERROR,
                        error = PlaybackError.DecoderFailure(
                            throwable.message ?: "Failed to start playback."
                        )
                    )
                }
            }
        }

        if (reattachExternalSubtitles && externalSubtitleOriginUris.isNotEmpty()) {
            val urisToRestore = externalSubtitleOriginUris.toList()
            for (subUri in urisToRestore) {
                addExternalSubtitleInternal(player, subUri)
            }
        }
    }

    private fun Media.configureMediaOptions(
        startPositionMs: Long,
        subtitleSize: SubtitleSizePreset,
        subtitleColor: SubtitleColorPreset,
        pictureSettings: PictureSettings,
        soundSettings: SoundSettings
    ) {
        setHWDecoderEnabled(true, true)
        val resumeSeconds = startPositionMs / 1_000L
        if (resumeSeconds > 0L) {
            addOption(":start-time=$resumeSeconds")
        }
        addOption(":file-caching=5000")
        addOption(":network-caching=3000")
        addOption(":freetype-rel-fontsize=${subtitleSize.vlcRelFontSize}")
        addOption(":freetype-color=${subtitleColor.vlcColorInt}")
        if (soundSettings.channelMode != AudioChannelMode.STEREO) {
            addOption(":stereo-mode=${soundSettings.channelMode.vlcStereoMode}")
        }
        if (!pictureSettings.isDefault) {
            val contrast = pictureSettings.contrast.coerceIn(0.0f, 2.0f)
            val brightness = (1.0f + pictureSettings.brightness).coerceIn(0.0f, 2.0f)
            val saturation = pictureSettings.saturation.coerceIn(0.0f, 3.0f)
            val gamma = pictureSettings.gamma.coerceIn(0.01f, 10.0f)
            addOption(":video-filter=adjust")
            addOption(":contrast=${String.format(Locale.US, "%.2f", contrast)}")
            addOption(":brightness=${String.format(Locale.US, "%.2f", brightness)}")
            addOption(":saturation=${String.format(Locale.US, "%.2f", saturation)}")
            addOption(":gamma=${String.format(Locale.US, "%.2f", gamma)}")
        }
    }

    override fun play() {
        pauseAfterFirstFrame = false
        mediaPlayer?.let { player ->
            runCatching { player.play() }
            schedulePlayWatchdog(player)
        }
    }

    override fun pause() {
        playWatchdogJob?.cancel()
        playWatchdogJob = null
        watchdogBaselinePosMs = -1L
        mediaPlayer?.let { player ->
            if (player.isPlaying) {
                runCatching { player.pause() }
            }
        }
    }

    override fun togglePlayPause() {
        pauseAfterFirstFrame = false
        mediaPlayer?.let { player ->
            if (player.isPlaying) {
                playWatchdogJob?.cancel()
                playWatchdogJob = null
                watchdogBaselinePosMs = -1L
                runCatching { player.pause() }
            } else {
                runCatching { player.play() }
                schedulePlayWatchdog(player)
            }
        }
    }

    private fun schedulePlayWatchdog(player: MediaPlayer) {
        playWatchdogJob?.cancel()
        val baselineTime = runCatching { player.time }.getOrDefault(-1L)
            .takeIf { it >= 0L } ?: lastKnownPositionMs.coerceAtLeast(0L)
        watchdogBaselinePosMs = baselineTime
        playWatchdogJob = engineScope.launch {
            delay(PLAY_WATCHDOG_DELAY_MS)
            if (isReleased.get() || isBackgrounded || mediaPlayer !== player) return@launch
            val currentVlcTime = runCatching { player.time }.getOrDefault(baselineTime)
            val statePos = _state.value.positionMs
            val stuckAtTimestamp = kotlin.math.abs(currentVlcTime - baselineTime) <= 150L &&
                kotlin.math.abs(statePos - baselineTime) <= 150L
            if (stuckAtTimestamp && (player.isPlaying || _state.value.status == PlaybackStatus.PLAYING)) {
                val targetMs = lastKnownPositionMs.takeIf { it > 0L } ?: baselineTime
                lastSeekTimestampMs = SystemClock.elapsedRealtime()
                lastVlcPositionMs = targetMs
                runCatching {
                    player.setTime(targetMs, false)
                    player.play()
                }
            }
            watchdogBaselinePosMs = -1L
        }
    }

    override fun seekTo(positionMs: Long) {
        scrubJob?.cancel()
        scrubJob = null
        val target = clampTarget(positionMs)
        lastKnownPositionMs = target
        _state.update { it.copy(positionMs = target) }
        executeSeekInternal(target)
    }

    override fun scrubTo(positionMs: Long) {
        val target = clampTarget(positionMs)
        lastKnownPositionMs = target
        _state.update { it.copy(positionMs = target) }
        scrubJob?.cancel()
        scrubJob = engineScope.launch {
            delay(SCRUB_DEBOUNCE_MS)
            executeSeekInternal(target)
        }
    }

    private fun clampTarget(positionMs: Long): Long {
        val duration = _state.value.durationMs
        return if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
    }

    private fun executeSeekInternal(targetMs: Long) {
        val player = mediaPlayer ?: return
        val wasPaused = !player.isPlaying && _state.value.status == PlaybackStatus.PAUSED
        val duration = runCatching { player.length }.getOrDefault(0L)
            .takeIf { it > 0L } ?: _state.value.durationMs

        val isLongJump = kotlin.math.abs(targetMs - lastVlcPositionMs) > LONG_JUMP_THRESHOLD_MS
        val fastSeek = !isLongJump
        lastVlcPositionMs = targetMs
        lastSeekTimestampMs = SystemClock.elapsedRealtime()
        runCatching {
            val result = player.setTime(targetMs, fastSeek)
            if (result < 0L && duration > 0L) {
                val fraction = (targetMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                player.setPosition(fraction, fastSeek)
            }
            _state.update { current ->
                current.copy(
                    positionMs = targetMs,
                    bufferingPercent = 100f,
                    status = if (wasPaused) PlaybackStatus.PAUSED else current.status
                )
            }
        }
    }

    override fun setSpeed(speed: Float) {
        val normalized = normalizeSpeed(speed)
        _state.update { it.copy(speed = normalized) }
        mediaPlayer?.let { player ->
            runCatching { player.rate = normalized }
        }
    }

    override fun setSoftwareVolumeBoost(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        _state.update { it.copy(softwareVolumePercent = clamped, isMuted = false) }
        mediaPlayer?.let { applyEffectiveVolume(it) }
    }

    override fun setMuted(muted: Boolean) {
        _state.update { it.copy(isMuted = muted) }
        mediaPlayer?.let { applyEffectiveVolume(it) }
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    override fun setAudioFadeFraction(fraction: Float) {
        audioFadeFraction = fraction.coerceIn(0f, 1f)
        mediaPlayer?.let { applyEffectiveVolume(it) }
    }

    private fun applyEffectiveVolume(player: MediaPlayer) {
        val snap = _state.value
        val vol = if (snap.isMuted) {
            0
        } else {
            (snap.softwareVolumePercent * audioFadeFraction).roundToInt().coerceIn(0, 200)
        }
        runCatching { player.volume = vol }
    }

    override fun setAspectRatio(mode: AspectRatioMode) {
        _state.update { it.copy(aspectRatioMode = mode) }
        mediaPlayer?.let { player ->
            runCatching {
                player.aspectRatio = null
                player.setVideoScale(mode.vlcScaleType)
                player.updateVideoSurfaces()
            }
        }
    }

    override fun setPictureSettings(settings: PictureSettings) {
        _state.update { it.copy(pictureSettings = settings) }
        val activeUri = currentUri ?: return
        filterReloadJob?.cancel()
        filterReloadJob = engineScope.launch {
            delay(260L)
            reopenSilentlyAtLastKnownPosition(
                activeUri = activeUri,
                autoPlay = _state.value.status == PlaybackStatus.PLAYING
            )
        }
    }

    override fun setSoundSettings(settings: SoundSettings) {
        val prevChannel = _state.value.soundSettings.channelMode
        _state.update { it.copy(soundSettings = settings) }
        mediaPlayer?.let { player ->
            runCatching { applyEqualizer(player, settings) }
        }
        if (prevChannel != settings.channelMode && currentUri != null) {
            val activeUri = currentUri ?: return
            filterReloadJob?.cancel()
            filterReloadJob = engineScope.launch {
                reopenSilentlyAtLastKnownPosition(
                    activeUri = activeUri,
                    autoPlay = _state.value.status == PlaybackStatus.PLAYING
                )
            }
        }
    }

    private fun applyEqualizer(player: MediaPlayer, settings: SoundSettings) {
        if (settings.isEqDefault) {
            player.setEqualizer(null)
            return
        }
        val eq = MediaPlayer.Equalizer.create() ?: return
        eq.preAmp = settings.preampDb.coerceIn(-20f, 20f)
        val bandCount = MediaPlayer.Equalizer.getBandCount()
        val uiFreqs = SoundSettings.BAND_FREQUENCIES_HZ
        val uiGains = settings.bandsDb
        if (bandCount > 0 && uiGains.size == uiFreqs.size) {
            for (i in 0 until bandCount) {
                val freq = MediaPlayer.Equalizer.getBandFrequency(i).coerceAtLeast(20f)
                val gain = interpolateLogBandGain(freq, uiFreqs, uiGains)
                eq.setAmp(i, gain.coerceIn(-20f, 20f))
            }
        }
        player.setEqualizer(eq)
    }

    private fun interpolateLogBandGain(
        freqHz: Float,
        anchors: List<Float>,
        gains: List<Float>
    ): Float {
        if (freqHz <= anchors.first()) return gains.first()
        if (freqHz >= anchors.last()) return gains.last()
        for (i in 0 until anchors.lastIndex) {
            val f0 = anchors[i]
            val f1 = anchors[i + 1]
            if (freqHz in f0..f1) {
                val t = (kotlin.math.ln(freqHz) - kotlin.math.ln(f0)) /
                    (kotlin.math.ln(f1) - kotlin.math.ln(f0))
                return gains[i] + (gains[i + 1] - gains[i]) * t
            }
        }
        return 0f
    }

    override suspend fun updateSubtitleStyle(size: SubtitleSizePreset, color: SubtitleColorPreset) {
        pendingSubtitleSize = size
        pendingSubtitleColor = color
        _state.update { it.copy(subtitleSize = size, subtitleColor = color) }

        val activeUri = currentUri ?: return
        val snap = _state.value
        val restorePos = lastKnownPositionMs.takeIf { it > 0L } ?: snap.positionMs
        val shouldAutoPlay = snap.status == PlaybackStatus.PLAYING

        mediaOpMutex.withLock {
            openInternalLocked(
                uri = activeUri,
                mimeType = currentMimeType,
                knownDurationMs = snap.durationMs.takeIf { it > 0L } ?: lastOpenKnownDurationMs,
                directFilePath = currentDirectFilePath,
                startPositionMs = restorePos,
                initialSpeed = snap.speed,
                softwareVolume = snap.softwareVolumePercent,
                isMuted = snap.isMuted,
                initialAspectRatio = snap.aspectRatioMode,
                initialPictureSettings = snap.pictureSettings,
                initialSoundSettings = snap.soundSettings,
                subtitlesEnabled = snap.selectedSubtitleTrackId != null || pendingSubtitlesEnabled,
                subtitleSize = size,
                subtitleColor = color,
                autoPlay = shouldAutoPlay,
                reattachExternalSubtitles = true
            )
        }
    }

    override fun selectAudioTrack(trackId: Int) {
        val player = mediaPlayer ?: return
        runCatching {
            player.audioTrack = trackId
            refreshTracks(player)
        }
    }

    override fun selectSubtitleTrack(trackId: Int) {
        val player = mediaPlayer ?: return
        runCatching {
            player.spuTrack = trackId
            refreshTracks(player)
        }
    }

    override fun disableSubtitles() {
        selectSubtitleTrack(-1)
    }

    override suspend fun addExternalSubtitle(uri: Uri): Boolean {
        val player = mediaPlayer ?: return false
        if (uri !in externalSubtitleOriginUris) {
            externalSubtitleOriginUris.add(uri)
        }
        return addExternalSubtitleInternal(player, uri)
    }

    private suspend fun addExternalSubtitleInternal(player: MediaPlayer, uri: Uri): Boolean {
        val stagedUri = withContext(Dispatchers.IO) {
            stageSubtitleUri(uri)
        } ?: return false

        return withContext(Dispatchers.Main.immediate) {
            val added = runCatching {
                player.addSlave(IMedia.Slave.Type.Subtitle, stagedUri, true)
            }.getOrDefault(false)
            if (added) {
                refreshTracks(player)
            }
            added
        }
    }

    override fun setAudioDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-10_000L, 10_000L)
        _state.update { it.copy(audioDelayMs = clamped) }
        mediaPlayer?.let { player ->
            runCatching { player.setAudioDelay(clamped * 1_000L) }
        }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-10_000L, 10_000L)
        _state.update { it.copy(subtitleDelayMs = clamped) }
        mediaPlayer?.let { player ->
            runCatching { player.setSpuDelay(clamped * 1_000L) }
        }
    }

    override fun setAudioOnlyMode(enabled: Boolean) {
        _state.update { it.copy(isAudioOnlyMode = enabled) }
        mediaPlayer?.let { player ->
            runCatching {
                player.setVideoTrackEnabled(!enabled)
                if (!enabled) {
                    if (player.videoTrack < 0) {
                        val firstVideoTrack = player.videoTracks?.firstOrNull { it.id >= 0 }
                        if (firstVideoTrack != null) {
                            player.videoTrack = firstVideoTrack.id
                        }
                    }
                    player.updateVideoSurfaces()
                }
            }
        }
    }

    override suspend fun captureScreenshot(): Result<String> {
        val layout = attachedLayoutRef?.get()
            ?: return Result.failure(IllegalStateException("Video surface is not attached."))

        val rawBitmap = withContext(Dispatchers.Main.immediate) {
            val surfaceView = findSurfaceView(layout)
            val textureView = findTextureView(layout)
            when {
                surfaceView != null && surfaceView.width > 0 && surfaceView.height > 0 &&
                    surfaceView.holder.surface.isValid -> captureSurfaceViewBitmap(surfaceView)
                textureView != null -> textureView.bitmap
                else -> null
            }
        } ?: return Result.failure(IllegalStateException("No video frame available to capture."))

        val pictureSettings = _state.value.pictureSettings
        val finalBitmap = if (pictureSettings.isDefault) {
            rawBitmap
        } else {
            withContext(Dispatchers.Default) {
                runCatching {
                    val out = Bitmap.createBitmap(rawBitmap.width, rawBitmap.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    val paint = Paint().apply { colorFilter = buildPictureColorFilter(pictureSettings) }
                    canvas.drawBitmap(rawBitmap, 0f, 0f, paint)
                    rawBitmap.recycle()
                    out
                }.getOrDefault(rawBitmap)
            }
        }

        return withContext(Dispatchers.IO) {
            try {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "OVSPlay_$timestamp.png"
                val resolver = appContext.contentResolver

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/OVSPlay"
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val imageUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext Result.failure(IllegalStateException("Unable to create screenshot entry."))

                    resolver.openOutputStream(imageUri)?.use { out ->
                        if (!finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                            throw IllegalStateException("Failed to compress screenshot.")
                        }
                    } ?: throw IllegalStateException("Unable to write screenshot stream.")

                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(imageUri, values, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val picsDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "OVSPlay"
                    ).apply { mkdirs() }
                    val outFile = File(picsDir, fileName)
                    FileOutputStream(outFile).use { out ->
                        if (!finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                            throw IllegalStateException("Failed to compress screenshot.")
                        }
                    }
                    MediaScannerConnection.scanFile(
                        appContext,
                        arrayOf(outFile.absolutePath),
                        arrayOf("image/png"),
                        null
                    )
                }
                Result.success(fileName)
            } catch (_: SecurityException) {
                Result.failure(IllegalStateException("Storage permission denied for saving screenshot."))
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { finalBitmap.recycle() }
            }
        }
    }

    private suspend fun captureSurfaceViewBitmap(surfaceView: SurfaceView): Bitmap? =
        suspendCancellableCoroutine { cont ->
            val bitmap = Bitmap.createBitmap(
                surfaceView.width,
                surfaceView.height,
                Bitmap.Config.ARGB_8888
            )
            try {
                PixelCopy.request(
                    surfaceView,
                    bitmap,
                    { copyResult ->
                        if (!cont.isActive) {
                            bitmap.recycle()
                            return@request
                        }
                        if (copyResult == PixelCopy.SUCCESS) {
                            cont.resume(bitmap)
                        } else {
                            bitmap.recycle()
                            cont.resume(null)
                        }
                    },
                    Handler(Looper.getMainLooper())
                )
            } catch (_: Exception) {
                bitmap.recycle()
                if (cont.isActive) cont.resume(null)
            }
        }

    override fun attachVideoLayout(videoLayout: VLCVideoLayout) {
        pendingLayoutRef = WeakReference(videoLayout)
        val player = mediaPlayer ?: return
        attachLayoutInternal(player, videoLayout, forceReattach = false)
    }

    override fun onBackgrounded() {
        isBackgrounded = true
        lastKnownPositionMs = _state.value.positionMs.coerceAtLeast(lastKnownPositionMs)
        pause()
    }

    /**
     * Re-attaches VLCVideoLayout via attachViews(layout, null, false, false) and silently
     * recovers stale ParcelFileDescriptor / codec sessions when returning to foreground.
     */
    override suspend fun onForegroundResume(): Boolean {
        isBackgrounded = false
        lastResumeTimestampMs = SystemClock.elapsedRealtime()
        hasAttemptedPostResumeRecovery = false

        val player = mediaPlayer
        val activeUri = currentUri ?: return false
        val directPath = currentDirectFilePath
        val sourceValid = if (!directPath.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching { File(directPath).canRead() }.getOrDefault(false)
            }
        } else {
            synchronized(pfdLock) { activePfd?.fileDescriptor?.valid() == true }
        }
        val currentStatus = _state.value.status
        val playerNeedsReopen = needsSilentRecovery ||
            !sourceValid ||
            currentStatus == PlaybackStatus.ERROR ||
            currentStatus == PlaybackStatus.IDLE ||
            player == null ||
            !runCatching { player.hasMedia() }.getOrDefault(false)

        if (playerNeedsReopen) {
            hasAttemptedPostResumeRecovery = true
            reopenSilentlyAtLastKnownPosition(activeUri)
            return true
        }

        val layout = attachedLayoutRef?.get() ?: pendingLayoutRef?.get()
        if (layout != null) {
            withContext(Dispatchers.Main.immediate) {
                layout.requestLayout()
                runCatching {
                    player.setVideoScale(_state.value.aspectRatioMode.vlcScaleType)
                    player.updateVideoSurfaces()
                }
            }
        }
        return false
    }

    private suspend fun reopenSilentlyAtLastKnownPosition(
        activeUri: Uri,
        autoPlay: Boolean = false
    ) {
        val snap = _state.value
        val restorePos = lastKnownPositionMs.takeIf { it > 0L } ?: snap.positionMs
        mediaOpMutex.withLock {
            openInternalLocked(
                uri = activeUri,
                mimeType = currentMimeType,
                knownDurationMs = snap.durationMs.takeIf { it > 0L } ?: lastOpenKnownDurationMs,
                directFilePath = currentDirectFilePath,
                startPositionMs = restorePos,
                initialSpeed = snap.speed,
                softwareVolume = snap.softwareVolumePercent,
                isMuted = snap.isMuted,
                initialAspectRatio = snap.aspectRatioMode,
                initialPictureSettings = snap.pictureSettings,
                initialSoundSettings = snap.soundSettings,
                subtitlesEnabled = pendingSubtitlesEnabled,
                subtitleSize = pendingSubtitleSize,
                subtitleColor = pendingSubtitleColor,
                autoPlay = autoPlay,
                reattachExternalSubtitles = true
            )
        }
    }

    private fun attachLayoutInternal(
        player: MediaPlayer,
        layout: VLCVideoLayout,
        forceReattach: Boolean
    ) {
        val existing = attachedLayoutRef?.get()
        if (!forceReattach && existing === layout) return
        if (existing != null) {
            runCatching { player.detachViews() }
        }
        runCatching {
            player.attachViews(layout, null, false, true)
            player.setVideoScale(_state.value.aspectRatioMode.vlcScaleType)
            player.updateVideoSurfaces()
            attachedLayoutRef = WeakReference(layout)
        }
    }

    private fun buildPictureColorFilter(settings: PictureSettings): ColorMatrixColorFilter {
        val matrix = ColorMatrix()
        matrix.setSaturation(settings.saturation.coerceIn(0f, 2f))

        val scale = (settings.contrast * settings.gamma).coerceIn(0.4f, 2.2f)
        val translate = ((-0.5f * scale + 0.5f) + settings.brightness).coerceIn(-0.6f, 0.6f) * 255f
        val blueScale = if (settings.preset == PicturePreset.NIGHT) scale * 0.88f else scale

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, translate,
                0f, scale, 0f, 0f, translate,
                0f, 0f, blueScale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        matrix.postConcat(toneMatrix)
        return ColorMatrixColorFilter(matrix)
    }

    private fun findSurfaceView(group: ViewGroup): SurfaceView? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is SurfaceView) return child
            if (child is ViewGroup) {
                findSurfaceView(child)?.let { return it }
            }
        }
        return null
    }

    private fun findTextureView(group: ViewGroup): TextureView? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is TextureView) return child
            if (child is ViewGroup) {
                findTextureView(child)?.let { return it }
            }
        }
        return null
    }

    override fun detachVideoLayout(videoLayout: VLCVideoLayout) {
        if (pendingLayoutRef?.get() === videoLayout) {
            pendingLayoutRef = null
        }
        if (attachedLayoutRef?.get() === videoLayout) {
            mediaPlayer?.let { player ->
                runCatching { player.detachViews() }
            }
            attachedLayoutRef = null
        }
    }

    override suspend fun stop() {
        scrubJob?.cancel()
        scrubJob = null
        filterReloadJob?.cancel()
        filterReloadJob = null
        playWatchdogJob?.cancel()
        playWatchdogJob = null
        watchdogBaselinePosMs = -1L
        mediaOpMutex.withLock {
            pendingSeekMs = null
            currentUri = null
            currentDirectFilePath = null
            lastKnownPositionMs = 0L
            needsSilentRecovery = false
            pauseAfterFirstFrame = false
            externalSubtitleOriginUris.clear()
            withContext(Dispatchers.Main.immediate) {
                mediaPlayer?.let { player ->
                    runCatching { player.stop() }
                }
            }
            closeActivePfd()
            clearTempSubtitles()
            _state.update {
                it.copy(
                    status = PlaybackStatus.IDLE,
                    positionMs = 0L,
                    bufferingPercent = 0f,
                    audioTracks = emptyList(),
                    selectedAudioTrackId = null,
                    subtitleTracks = emptyList(),
                    selectedSubtitleTrackId = null,
                    hasVideoOut = false,
                    videoWidth = 0,
                    videoHeight = 0,
                    videoCodec = null,
                    audioCodec = null,
                    frameRateFps = null,
                    streamBitrateBps = null,
                    error = null
                )
            }
        }
    }

    override suspend fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        scrubJob?.cancel()
        scrubJob = null
        filterReloadJob?.cancel()
        filterReloadJob = null
        playWatchdogJob?.cancel()
        playWatchdogJob = null
        watchdogBaselinePosMs = -1L
        mediaOpMutex.withLock {
            val player = mediaPlayer
            val vlc = libVlc
            mediaPlayer = null
            libVlc = null
            attachedLayoutRef = null
            pendingLayoutRef = null

            withContext(Dispatchers.Main.immediate) {
                player?.setEventListener(null)
                runCatching { player?.detachViews() }
                runCatching { player?.stop() }
            }

            withContext(Dispatchers.IO) {
                runCatching { player?.release() }
                runCatching { vlc?.release() }
                closeActivePfd()
                clearTempSubtitles()
            }
        }
    }

    private fun handleVlcEvent(event: MediaPlayer.Event) {
        val player = mediaPlayer ?: return
        when (event.type) {
            MediaPlayer.Event.Opening -> {
                _state.update { it.copy(status = PlaybackStatus.OPENING, error = null) }
            }

            MediaPlayer.Event.Buffering -> {
                val pct = event.buffering
                _state.update { current ->
                    val nextStatus = when {
                        current.status == PlaybackStatus.PAUSED -> PlaybackStatus.PAUSED
                        pct < 100f && current.status == PlaybackStatus.OPENING -> PlaybackStatus.BUFFERING
                        pct >= 100f && current.status == PlaybackStatus.BUFFERING -> {
                            if (player.isPlaying) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED
                        }
                        else -> current.status
                    }
                    current.copy(bufferingPercent = pct, status = nextStatus)
                }
            }

            MediaPlayer.Event.Playing -> {
                val len = player.length.takeIf { it > 0L } ?: _state.value.durationMs
                val seekTarget = pendingSeekMs
                if (seekTarget != null && seekTarget > 0L && player.isSeekable) {
                    pendingSeekMs = null
                    val currentVlcTime = runCatching { player.time }.getOrDefault(-1L)
                    if (currentVlcTime < 0L || kotlin.math.abs(currentVlcTime - seekTarget) > 350L) {
                        lastVlcPositionMs = seekTarget
                        lastKnownPositionMs = seekTarget
                        lastSeekTimestampMs = SystemClock.elapsedRealtime()
                        runCatching { player.setTime(seekTarget, false) }
                    }
                }
                if (!hasAppliedInitialSubtitleRule) {
                    hasAppliedInitialSubtitleRule = true
                    if (!pendingSubtitlesEnabled) {
                        runCatching { player.spuTrack = -1 }
                    }
                }
                applyEffectiveVolume(player)
                runCatching { applyEqualizer(player, _state.value.soundSettings) }
                refreshTracks(player)
                _state.update {
                    it.copy(
                        status = PlaybackStatus.PLAYING,
                        durationMs = len,
                        bufferingPercent = 100f,
                        isSeekable = player.isSeekable,
                        hasVideoOut = player.videoTracksCount > 0 || it.hasVideoOut,
                        error = null
                    )
                }
                if (pauseAfterFirstFrame) {
                    pauseAfterFirstFrame = false
                    runCatching { player.pause() }
                }
            }

            MediaPlayer.Event.Paused -> {
                _state.update { it.copy(status = PlaybackStatus.PAUSED, bufferingPercent = 100f) }
            }

            MediaPlayer.Event.Stopped -> {
                _state.update { current ->
                    if (current.status == PlaybackStatus.ERROR) current
                    else current.copy(status = PlaybackStatus.IDLE)
                }
            }

            MediaPlayer.Event.EndReached -> {
                _state.update { current ->
                    current.copy(
                        status = PlaybackStatus.ENDED,
                        positionMs = current.durationMs
                    )
                }
            }

            MediaPlayer.Event.TimeChanged -> {
                if (SystemClock.elapsedRealtime() - lastSeekTimestampMs < POST_SEEK_IGNORE_MS) {
                    return
                }
                val t = event.timeChanged.coerceAtLeast(0L)
                val base = watchdogBaselinePosMs
                if (base >= 0L && t > base + 150L) {
                    playWatchdogJob?.cancel()
                    playWatchdogJob = null
                    watchdogBaselinePosMs = -1L
                }
                lastKnownPositionMs = t
                lastVlcPositionMs = t
                _state.update { current ->
                    val resolvedStatus = if (current.status == PlaybackStatus.BUFFERING && player.isPlaying) {
                        PlaybackStatus.PLAYING
                    } else {
                        current.status
                    }
                    current.copy(positionMs = t, status = resolvedStatus)
                }
            }

            MediaPlayer.Event.LengthChanged -> {
                val len = event.lengthChanged.coerceAtLeast(0L)
                if (len > 0L) {
                    _state.update { it.copy(durationMs = len) }
                }
            }

            MediaPlayer.Event.SeekableChanged -> {
                val seekable = event.seekable
                _state.update { it.copy(isSeekable = seekable) }
            }

            MediaPlayer.Event.Vout -> {
                val hasVout = event.voutCount > 0 || player.videoTracksCount > 0
                refreshTracks(player)
                _state.update { it.copy(hasVideoOut = hasVout) }
            }

            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESDeleted,
            MediaPlayer.Event.ESSelected -> {
                refreshTracks(player)
            }

            MediaPlayer.Event.EncounteredError -> {
                if (isBackgrounded) {
                    needsSilentRecovery = true
                    return
                }
                val failingUri = currentUri
                val mime = currentMimeType
                val justResumed = SystemClock.elapsedRealtime() - lastResumeTimestampMs < POST_RESUME_RECOVERY_WINDOW_MS
                if (justResumed && !hasAttemptedPostResumeRecovery && failingUri != null) {
                    hasAttemptedPostResumeRecovery = true
                    engineScope.launch {
                        reopenSilentlyAtLastKnownPosition(failingUri)
                    }
                    return
                }

                engineScope.launch {
                    if (isBackgrounded) {
                        needsSilentRecovery = true
                        return@launch
                    }
                    val classifiedError = classifyPlaybackFailure(failingUri, mime)
                    _state.update {
                        it.copy(
                            status = PlaybackStatus.ERROR,
                            error = classifiedError
                        )
                    }
                }
            }
        }
    }

    private suspend fun classifyPlaybackFailure(
        uri: Uri?,
        mimeType: String?
    ): PlaybackError = withContext(Dispatchers.IO) {
        if (uri == null) {
            return@withContext PlaybackError.InvalidOrRevokedUri("No media source is loaded.")
        }

        val stillReadable = try {
            val directPath = currentDirectFilePath
            if (!directPath.isNullOrBlank() && File(directPath).canRead()) {
                true
            } else {
                appContext.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: FileNotFoundException) {
            false
        } catch (_: SecurityException) {
            return@withContext PlaybackError.InvalidOrRevokedUri(
                "Media access permission was revoked."
            )
        } catch (_: Exception) {
            false
        }

        if (!stillReadable) {
            return@withContext PlaybackError.MediaRemovedMidPlayback(
                "Media file became unavailable or was removed during playback."
            )
        }

        if (mimeType != null &&
            !mimeType.startsWith("video/") &&
            !mimeType.startsWith("audio/")
        ) {
            return@withContext PlaybackError.UnsupportedFormatOrCodec(
                "Unsupported media format ($mimeType)."
            )
        }

        PlaybackError.CorruptMedia(
            "Unable to decode this media file. The codec may be unsupported or the file may be damaged."
        )
    }

    private fun refreshTracks(player: MediaPlayer) {
        val media = runCatching { player.media }.getOrNull()
        val mediaTrackMap = LinkedHashMap<Int, IMedia.Track>()
        var videoTrackMeta: IMedia.VideoTrack? = null
        var audioTrackMeta: IMedia.AudioTrack? = null

        if (media != null && !media.isReleased) {
            runCatching {
                val count = media.trackCount
                for (i in 0 until count) {
                    val track = media.getTrack(i) ?: continue
                    mediaTrackMap[track.id] = track
                    if (videoTrackMeta == null && track is IMedia.VideoTrack) {
                        videoTrackMeta = track
                    }
                    if (audioTrackMeta == null && track is IMedia.AudioTrack) {
                        audioTrackMeta = track
                    }
                }
            }
        }

        runCatching { player.currentVideoTrack }?.getOrNull()?.let { currentVt ->
            videoTrackMeta = currentVt
        }

        val currentAudioId = runCatching { player.audioTrack }.getOrDefault(-1)
        val rawAudioTracks = runCatching { player.audioTracks }.getOrNull().orEmpty()
        val audioList = rawAudioTracks
            .filter { it.id >= 0 }
            .mapIndexed { idx, desc ->
                val metaTrack = mediaTrackMap[desc.id]
                if (desc.id == currentAudioId && metaTrack is IMedia.AudioTrack) {
                    audioTrackMeta = metaTrack
                }
                val label = desc.name?.trim()?.takeIf { it.isNotEmpty() }
                    ?: metaTrack?.description?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "Track ${idx + 1}"
                val lang = metaTrack?.language?.trim()?.takeIf {
                    it.isNotEmpty() && !it.equals("und", ignoreCase = true)
                }
                AudioTrackInfo(
                    id = desc.id,
                    displayLabel = label,
                    language = lang,
                    isSelected = desc.id == currentAudioId
                )
            }

        val currentSpuId = runCatching { player.spuTrack }.getOrDefault(-1)
        val rawSpuTracks = runCatching { player.spuTracks }.getOrNull().orEmpty()
        val subtitleList = rawSpuTracks
            .filter { it.id >= 0 }
            .mapIndexed { idx, desc ->
                val metaTrack = mediaTrackMap[desc.id]
                val label = desc.name?.trim()?.takeIf { it.isNotEmpty() }
                    ?: metaTrack?.description?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "Track ${idx + 1}"
                val lang = metaTrack?.language?.trim()?.takeIf {
                    it.isNotEmpty() && !it.equals("und", ignoreCase = true)
                }
                SubtitleTrackInfo(
                    id = desc.id,
                    displayLabel = label,
                    language = lang,
                    isSelected = desc.id == currentSpuId,
                    isExternal = externalSubtitleLabels.values.any { ext ->
                        label.contains(ext, ignoreCase = true)
                    }
                )
            }

        val fps = videoTrackMeta?.let { vt ->
            if (vt.frameRateNum > 0 && vt.frameRateDen > 0) {
                vt.frameRateNum.toFloat() / vt.frameRateDen.toFloat()
            } else {
                null
            }
        }
        val vCodec = videoTrackMeta?.let { vt ->
            vt.codec?.takeIf { it.isNotBlank() } ?: vt.originalCodec?.takeIf { it.isNotBlank() }
        }
        val aCodec = audioTrackMeta?.let { at ->
            at.codec?.takeIf { it.isNotBlank() } ?: at.originalCodec?.takeIf { it.isNotBlank() }
        }
        val trackBitrate = listOfNotNull(
            videoTrackMeta?.bitrate?.takeIf { it > 0 }?.toLong(),
            audioTrackMeta?.bitrate?.takeIf { it > 0 }?.toLong()
        ).sum().takeIf { it > 0L }

        _state.update {
            it.copy(
                audioTracks = audioList,
                selectedAudioTrackId = currentAudioId.takeIf { id -> id >= 0 },
                subtitleTracks = subtitleList,
                selectedSubtitleTrackId = currentSpuId.takeIf { id -> id >= 0 },
                hasVideoOut = player.videoTracksCount > 0 || it.hasVideoOut,
                videoWidth = videoTrackMeta?.width?.takeIf { w -> w > 0 } ?: it.videoWidth,
                videoHeight = videoTrackMeta?.height?.takeIf { h -> h > 0 } ?: it.videoHeight,
                videoCodec = vCodec ?: it.videoCodec,
                audioCodec = aCodec ?: it.audioCodec,
                frameRateFps = fps ?: it.frameRateFps,
                streamBitrateBps = trackBitrate ?: it.streamBitrateBps
            )
        }
    }

    private fun stageSubtitleUri(uri: Uri): Uri? {
        if (uri.scheme == "file") return uri
        return try {
            val dir = File(appContext.cacheDir, "subtitles").apply { mkdirs() }
            val originalName = queryDisplayName(uri)
                ?.replace(Regex("""[/\\:*?"<>|\u0000]"""), "_")
                ?.takeIf { it.isNotBlank() }
                ?: "external_sub_${System.currentTimeMillis()}.srt"

            val targetFile = File(dir, originalName)
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            externalSubtitleLabels[targetFile.absolutePath] = originalName.substringBeforeLast('.')
            Uri.fromFile(targetFile)
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun closeActivePfd() {
        val pfd = synchronized(pfdLock) {
            val prev = activePfd
            activePfd = null
            prev
        }
        runCatching { pfd?.close() }
    }

    private fun clearTempSubtitles() {
        runCatching {
            val dir = File(appContext.cacheDir, "subtitles")
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private fun normalizeSpeed(speed: Float): Float {
        return PlaybackEngine.SUPPORTED_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
    }

    private fun Float.roundToInt(): Int = kotlin.math.round(this).toInt()

    companion object {
        private const val SCRUB_DEBOUNCE_MS = 150L
        private const val LONG_JUMP_THRESHOLD_MS = 60_000L
        private const val POST_SEEK_IGNORE_MS = 280L
        private const val POST_RESUME_RECOVERY_WINDOW_MS = 2_000L
        private const val PLAY_WATCHDOG_DELAY_MS = 1_200L
    }
}
