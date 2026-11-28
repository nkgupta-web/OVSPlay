package com.ovsplay.app.playback.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.SurfaceTexture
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
import com.ovsplay.app.playback.debug.PlaybackDiagnosticLog
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.playback.model.AudioTrackInfo
import com.ovsplay.app.playback.model.SubtitleTrackInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.interfaces.IVLCVout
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
 * Single-instance LibVLC playback engine tuned for zero-black-screen lifecycle transitions:
 * - SurfaceView default (`useTextureView = false`) with optional debug TextureView comparison.
 * - Strict surface-driven Vout attach: attaches ONLY when surfaceCreated / onSurfaceTextureAvailable
 *   has fired AND layout size > 0 AND foreground is active & unlocked; detaches on surfaceDestroyed & ON_STOP.
 * - Recomputes `setWindowSize` + `setVideoScale` + `updateVideoSurfaces` from real container dimensions
 *   on attach, rotation, PiP exit, and fullscreen toggle.
 * - Renders current frame after re-attach via fast keyframe sync; defaults to PAUSED on return/unlock
 *   unless `resumePlaybackAfterReturn` is enabled.
 * - Watchdog detects black output by missing rendered frames (`IMedia.Stats.displayedPictures` +
 *   `onTextureFrameRendered`) and escalates: Re-attach -> Recreate VLCVideoLayout -> Seek nudge -> SW decoder.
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

    private var pendingSubtitlesEnabled: Boolean = true
    private var pendingSubtitleSize: SubtitleSizePreset = SubtitleSizePreset.NORMAL
    private var pendingSubtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE
    private var pendingInitialAudioTrackId: Int? = null
    private var pendingInitialSubtitleTrackId: Int? = null
    private var pendingInitialAudioDelayMs: Long = 0L
    private var pendingInitialSubtitleDelayMs: Long = 0L
    private var pauseAfterFirstFrame: Boolean = false
    private var isPausedFramePulseActive: Boolean = false
    private var hasAppliedInitialRules: Boolean = false
    private val externalSubtitleLabels = LinkedHashMap<String, String>()
    private var externalSubtitleOriginUris = mutableListOf<Uri>()
    private val forcedSwUris = HashSet<String>()

    @Volatile
    private var useTextureViewMode: Boolean = false

    @Volatile
    private var resumeAfterReturnEnabled: Boolean = false

    @Volatile
    private var isForegroundActive: Boolean = true

    @Volatile
    private var isKeyguardBlocked: Boolean = false

    @Volatile
    private var isSurfaceCreated: Boolean = false

    @Volatile
    private var layoutWidth: Int = 0

    @Volatile
    private var layoutHeight: Int = 0

    @Volatile
    private var wasPlayingBeforeStop: Boolean = false

    @Volatile
    private var pendingReturnAutoPlay: Boolean = false

    @Volatile
    private var needsPostReturnFrameSync: Boolean = false

    @Volatile
    private var returnedToForegroundElapsedMs: Long = 0L

    @Volatile
    private var needsSilentRecovery: Boolean = false

    @Volatile
    private var lastResumeTimestampMs: Long = 0L

    @Volatile
    private var hasAttemptedPostResumeRecovery: Boolean = false

    @Volatile
    private var lastKnownPositionMs: Long = 0L

    @Volatile
    private var lastTimeAdvanceElapsedMs: Long = 0L

    @Volatile
    private var lastTimeAdvancePosMs: Long = -1L

    @Volatile
    private var lastDisplayedPictures: Int = 0

    @Volatile
    private var textureFrameCounter: Long = 0L

    @Volatile
    private var lastObservedTextureFrameCounter: Long = 0L

    @Volatile
    private var lastFrameRenderedElapsedMs: Long = 0L

    @Volatile
    private var hasRenderedFrameSinceAttach: Boolean = false

    @Volatile
    private var watchdogRecoveryStage: Int = 0

    @Volatile
    private var waitingForRecreatedLayout: Boolean = false

    private var filterReloadJob: Job? = null
    private var continuousWatchdogJob: Job? = null
    private var framePulseTimeoutJob: Job? = null

    @Volatile
    private var audioFadeFraction: Float = 1.0f

    private var attachedLayoutRef: WeakReference<VLCVideoLayout>? = null
    private var registeredLayoutRef: WeakReference<VLCVideoLayout>? = null

    private val _state = MutableStateFlow(PlaybackEngineState())
    override val state: StateFlow<PlaybackEngineState> = _state.asStateFlow()

    private val seekController = SeekController(
        scope = engineScope,
        readStatus = { _state.value.status },
        readIsSeekable = { _state.value.isSeekable },
        readDurationMs = { _state.value.durationMs },
        readCurrentPositionMs = {
            lastKnownPositionMs.coerceAtLeast(_state.value.positionMs)
        },
        onPreviewPosition = { targetMs ->
            lastKnownPositionMs = targetMs
            _state.update { it.copy(positionMs = targetMs) }
        },
        onExecuteSeek = { targetMs, fastSeek ->
            executeSeekOnPlayer(targetMs, fastSeek)
        }
    )

    private val voutCallback = object : IVLCVout.Callback {
        override fun onSurfacesCreated(vlcVout: IVLCVout) {
            PlaybackDiagnosticLog.record(
                "VOUT",
                "IVLCVout.onSurfacesCreated (mode=${surfaceModeLabel()}, layout=${layoutWidth}x${layoutHeight})"
            )
            if (layoutWidth > 0 && layoutHeight > 0) {
                runCatching { vlcVout.setWindowSize(layoutWidth, layoutHeight) }
            }
            mediaPlayer?.let { player ->
                runCatching {
                    player.setVideoScale(_state.value.aspectRatioMode.vlcScaleType)
                    player.updateVideoSurfaces()
                }
            }
        }

        override fun onSurfacesDestroyed(vlcVout: IVLCVout) {
            PlaybackDiagnosticLog.record("VOUT", "IVLCVout.onSurfacesDestroyed")
        }
    }

    private inner class DelegatingSurfaceTextureListener(
        private val layout: VLCVideoLayout,
        private val delegate: TextureView.SurfaceTextureListener?
    ) : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            delegate?.onSurfaceTextureAvailable(surface, width, height)
            onSurfaceAvailable(layout, layout.width.takeIf { it > 0 } ?: width, layout.height.takeIf { it > 0 } ?: height)
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
            delegate?.onSurfaceTextureSizeChanged(surface, width, height)
            onSurfaceSizeChanged(layout, layout.width.takeIf { it > 0 } ?: width, layout.height.takeIf { it > 0 } ?: height, "textureSize")
        }

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            onSurfaceDestroyed(layout)
            return delegate?.onSurfaceTextureDestroyed(surface) ?: true
        }

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
            delegate?.onSurfaceTextureUpdated(surface)
            onTextureFrameRendered()
        }
    }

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
                "--audio-time-stretch"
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
        PlaybackDiagnosticLog.record("ENGINE", "LibVLC initialized (surface=${surfaceModeLabel()})")

        withContext(Dispatchers.Main.immediate) {
            tryAttachOnReadyAndSyncFrame(reason = "initComplete", autoPlay = false)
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
        initialAudioDelayMs: Long,
        initialSubtitleDelayMs: Long,
        initialSoftwareVolumePercent: Int,
        initialAudioTrackId: Int?,
        initialSubtitleTrackId: Int?,
        forceSoftwareDecoder: Boolean,
        autoPlay: Boolean
    ) {
        filterReloadJob?.cancel()
        filterReloadJob = null
        framePulseTimeoutJob?.cancel()
        framePulseTimeoutJob = null
        stopContinuousWatchdog()

        mediaOpMutex.withLock {
            val isSameMedia = currentUri == uri
            if (!isSameMedia) {
                externalSubtitleOriginUris.clear()
                watchdogRecoveryStage = 0
            }
            val useSw = forceSoftwareDecoder || uri.toString() in forcedSwUris
            if (forceSoftwareDecoder) {
                forcedSwUris.add(uri.toString())
            }
            openInternalLocked(
                uri = uri,
                mimeType = mimeType,
                knownDurationMs = knownDurationMs,
                directFilePath = directFilePath,
                startPositionMs = startPositionMs,
                initialSpeed = initialSpeed,
                softwareVolume = initialSoftwareVolumePercent,
                isMuted = _state.value.isMuted,
                initialAspectRatio = initialAspectRatio,
                initialPictureSettings = initialPictureSettings,
                initialSoundSettings = initialSoundSettings,
                subtitlesEnabled = subtitlesEnabled,
                subtitleSize = subtitleSize,
                subtitleColor = subtitleColor,
                initialAudioDelayMs = initialAudioDelayMs,
                initialSubtitleDelayMs = initialSubtitleDelayMs,
                initialAudioTrackId = initialAudioTrackId,
                initialSubtitleTrackId = initialSubtitleTrackId,
                forceSoftwareDecoder = useSw,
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
        initialAudioDelayMs: Long,
        initialSubtitleDelayMs: Long,
        initialAudioTrackId: Int?,
        initialSubtitleTrackId: Int?,
        forceSoftwareDecoder: Boolean,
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
        lastKnownPositionMs = startPositionMs.coerceAtLeast(0L)
        pendingSubtitlesEnabled = subtitlesEnabled
        pendingSubtitleSize = subtitleSize
        pendingSubtitleColor = subtitleColor
        pendingInitialAudioDelayMs = initialAudioDelayMs
        pendingInitialSubtitleDelayMs = initialSubtitleDelayMs
        pendingInitialAudioTrackId = initialAudioTrackId
        pendingInitialSubtitleTrackId = initialSubtitleTrackId
        pauseAfterFirstFrame = !autoPlay
        isPausedFramePulseActive = false
        pendingReturnAutoPlay = autoPlay
        needsPostReturnFrameSync = false
        hasAppliedInitialRules = false
        needsSilentRecovery = false
        lastDisplayedPictures = 0
        hasRenderedFrameSinceAttach = false
        lastFrameRenderedElapsedMs = SystemClock.elapsedRealtime()
        lastTimeAdvanceElapsedMs = SystemClock.elapsedRealtime()
        lastTimeAdvancePosMs = -1L
        audioFadeFraction = 1.0f

        seekController.reset(lastKnownPositionMs)
        if (startPositionMs > 0L) {
            seekController.queueInitialSeek(startPositionMs, exact = true)
        }

        val clampedSpeed = normalizeSpeed(initialSpeed)
        val clampedVolume = softwareVolume.coerceIn(100, 200)
        val decLabel = if (forceSoftwareDecoder) "SW" else "HW"
        PlaybackDiagnosticLog.record(
            "OPEN",
            "Opening ${uri.lastPathSegment ?: uri} start=${startPositionMs}ms dec=$decLabel surface=${surfaceModeLabel()} autoPlay=$autoPlay"
        )

        _state.update { current ->
            PlaybackEngineState(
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
                audioDelayMs = initialAudioDelayMs,
                subtitleDelayMs = initialSubtitleDelayMs,
                isSoftwareDecoder = forceSoftwareDecoder,
                decoderModeLabel = decLabel,
                surfaceLayoutNonce = current.surfaceLayoutNonce,
                error = null
            )
        }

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
                        soundSettings = initialSoundSettings,
                        forceSoftwareDecoder = forceSoftwareDecoder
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
                PlaybackDiagnosticLog.record("ERROR", "Failed to open PFD: ${pfdResult.error.userMessage}")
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
                        soundSettings = initialSoundSettings,
                        forceSoftwareDecoder = forceSoftwareDecoder
                    )
                }
            }
        }

        withContext(Dispatchers.Main.immediate) {
            runCatching {
                registeredLayoutRef?.get()?.let { layout ->
                    if (canAttachToSurface(layout)) {
                        attachLayoutInternal(player, layout, forceReattach = false)
                    }
                }
                player.setVideoScale(initialAspectRatio.vlcScaleType)
                player.media = media
                media.release()
                player.rate = clampedSpeed
                applyEqualizer(player, initialSoundSettings)
                applyEffectiveVolume(player)
                player.setAudioDelay(initialAudioDelayMs * 1_000L)
                player.setSpuDelay(initialSubtitleDelayMs * 1_000L)
                player.play()
                startContinuousWatchdog()
            }.onFailure { throwable ->
                runCatching { media.release() }
                closeActivePfd()
                PlaybackDiagnosticLog.record("ERROR", "Media start exception: ${throwable.message}")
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
        soundSettings: SoundSettings,
        forceSoftwareDecoder: Boolean
    ) {
        if (forceSoftwareDecoder) {
            setHWDecoderEnabled(false, false)
            addOption(":avcodec-hw=none")
        } else {
            setHWDecoderEnabled(true, true)
        }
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
        isPausedFramePulseActive = false
        pendingReturnAutoPlay = false
        val now = SystemClock.elapsedRealtime()
        lastTimeAdvanceElapsedMs = now
        lastFrameRenderedElapsedMs = now
        mediaPlayer?.let { player ->
            applyEffectiveVolume(player)
            registeredLayoutRef?.get()?.let { layout ->
                if (!runCatching { player.vlcVout.areViewsAttached() }.getOrDefault(false) &&
                    canAttachToSurface(layout)
                ) {
                    attachLayoutInternal(player, layout, forceReattach = true)
                }
            }
            runCatching { player.play() }
            startContinuousWatchdog()
        }
    }

    override fun pause() {
        isPausedFramePulseActive = false
        framePulseTimeoutJob?.cancel()
        framePulseTimeoutJob = null
        stopContinuousWatchdog()
        mediaPlayer?.let { player ->
            if (runCatching { player.isPlaying }.getOrDefault(false)) {
                runCatching { player.pause() }
            }
            applyEffectiveVolume(player)
        }
    }

    override fun togglePlayPause() {
        mediaPlayer?.let { player ->
            if (runCatching { player.isPlaying }.getOrDefault(false)) {
                pause()
            } else {
                play()
            }
        }
    }

    override fun seekTo(positionMs: Long, exact: Boolean) {
        seekController.submitSeek(positionMs, exact = exact)
    }

    override fun scrubTo(positionMs: Long) {
        seekController.submitLiveScrub(positionMs)
    }

    override fun accumulateDoubleTapSeek(stepDeltaMs: Long): Pair<Long, Long> {
        return seekController.submitAccumulatedDoubleTap(stepDeltaMs)
    }

    private fun executeSeekOnPlayer(targetMs: Long, fastSeek: Boolean) {
        val player = mediaPlayer ?: return
        val wasPaused = !runCatching { player.isPlaying }.getOrDefault(false) &&
            _state.value.status == PlaybackStatus.PAUSED
        val duration = runCatching { player.length }.getOrDefault(0L)
            .takeIf { it > 0L } ?: _state.value.durationMs

        val now = SystemClock.elapsedRealtime()
        lastTimeAdvanceElapsedMs = now
        lastFrameRenderedElapsedMs = now
        snapshotFrameCounters(player)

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
        }.onFailure { err ->
            PlaybackDiagnosticLog.record("SEEK", "Exception executing seek: ${err.message}")
        }
    }

    private fun snapshotFrameCounters(player: MediaPlayer) {
        val displayed = runCatching { player.media?.stats?.displayedPictures }.getOrNull() ?: 0
        lastDisplayedPictures = displayed
        lastObservedTextureFrameCounter = textureFrameCounter
    }

    private fun hasVideoFrameAdvanced(player: MediaPlayer): Boolean {
        if (useTextureViewMode && textureFrameCounter > lastObservedTextureFrameCounter) {
            lastObservedTextureFrameCounter = textureFrameCounter
            return true
        }
        val displayed = runCatching { player.media?.stats?.displayedPictures }.getOrNull() ?: 0
        if (displayed > lastDisplayedPictures) {
            lastDisplayedPictures = displayed
            return true
        }
        return false
    }

    private fun startContinuousWatchdog() {
        if (continuousWatchdogJob?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        lastTimeAdvanceElapsedMs = now
        lastFrameRenderedElapsedMs = now
        mediaPlayer?.let { snapshotFrameCounters(it) }

        continuousWatchdogJob = engineScope.launch {
            while (isActive && !isReleased.get()) {
                delay(WATCHDOG_POLL_INTERVAL_MS)
                if (!isForegroundActive || isKeyguardBlocked) continue
                if (waitingForRecreatedLayout) continue

                val snap = _state.value
                val player = mediaPlayer ?: continue
                if (snap.isAudioOnlyMode || currentMimeType?.startsWith("audio/") == true) continue

                val tickNow = SystemClock.elapsedRealtime()

                // Requirement F: stuck in OPENING/paused or non-advancing after return (> 2s)
                if (returnedToForegroundElapsedMs > 0L &&
                    tickNow - returnedToForegroundElapsedMs >= RETURN_STUCK_TIMEOUT_MS
                ) {
                    val activeUri = currentUri
                    val openingStuck = snap.status == PlaybackStatus.OPENING
                    val resumeStuck = pendingReturnAutoPlay &&
                        (snap.status == PlaybackStatus.PAUSED || tickNow - lastTimeAdvanceElapsedMs >= RETURN_STUCK_TIMEOUT_MS)
                    if ((openingStuck || resumeStuck) && activeUri != null) {
                        returnedToForegroundElapsedMs = 0L
                        val targetAutoPlay = pendingReturnAutoPlay
                        pendingReturnAutoPlay = false
                        PlaybackDiagnosticLog.record(
                            "WATCHDOG",
                            "Return stuck >2s (status=${snap.status}, autoPlay=$targetAutoPlay) -> restarting at ${lastKnownPositionMs}ms"
                        )
                        reopenSilentlyAtLastKnownPosition(
                            activeUri = activeUri,
                            autoPlay = targetAutoPlay,
                            forceSoftwareDecoder = snap.isSoftwareDecoder || activeUri.toString() in forcedSwUris
                        )
                        continue
                    } else if (snap.status == PlaybackStatus.PLAYING && tickNow - lastTimeAdvanceElapsedMs < RETURN_STUCK_TIMEOUT_MS) {
                        returnedToForegroundElapsedMs = 0L
                    }
                }

                if (snap.status != PlaybackStatus.PLAYING || isPausedFramePulseActive) continue
                if (seekController.hasQueuedSeek) continue

                if (hasVideoFrameAdvanced(player)) {
                    hasRenderedFrameSinceAttach = true
                    lastFrameRenderedElapsedMs = tickNow
                    if (watchdogRecoveryStage > 0) {
                        watchdogRecoveryStage = 0
                    }
                    _state.update { if (!it.hasVideoOut) it.copy(hasVideoOut = true) else it }
                }

                val noFrameRendered = tickNow - lastFrameRenderedElapsedMs >= FRAME_STALL_TIMEOUT_MS
                val timeFrozen = tickNow - lastTimeAdvanceElapsedMs >= TIME_STALL_TIMEOUT_MS
                val voutDetachedUnexpectedly = !runCatching { player.vlcVout.areViewsAttached() }.getOrDefault(false)

                if (!noFrameRendered && !timeFrozen && !voutDetachedUnexpectedly) continue

                val reason = when {
                    voutDetachedUnexpectedly -> "vout detached while PLAYING"
                    noFrameRendered -> "no video frame rendered >= ${FRAME_STALL_TIMEOUT_MS}ms (displayed=$lastDisplayedPictures, texFrames=$textureFrameCounter)"
                    else -> "position stalled >= ${TIME_STALL_TIMEOUT_MS}ms at ${lastKnownPositionMs}ms"
                }
                performEscalatingWatchdogRecovery(player, reason)
                val resetNow = SystemClock.elapsedRealtime()
                lastTimeAdvanceElapsedMs = resetNow
                lastFrameRenderedElapsedMs = resetNow
            }
        }
    }

    private fun stopContinuousWatchdog() {
        continuousWatchdogJob?.cancel()
        continuousWatchdogJob = null
    }

    private suspend fun performEscalatingWatchdogRecovery(player: MediaPlayer, reason: String) {
        val activeUri = currentUri ?: return
        val stage = watchdogRecoveryStage
        val usingSw = _state.value.isSoftwareDecoder
        val layout = registeredLayoutRef?.get() ?: attachedLayoutRef?.get()

        when {
            stage == 0 -> {
                watchdogRecoveryStage = 1
                PlaybackDiagnosticLog.record("WATCHDOG", "Step 1 [Re-attach Vout] reason=$reason")
                withContext(Dispatchers.Main.immediate) {
                    if (layout != null && canAttachToSurface(layout) && mediaPlayer === player) {
                        attachLayoutInternal(player, layout, forceReattach = true)
                        renderPausedOrPlayingFrame(player, shouldPlay = true)
                    }
                }
            }

            stage == 1 -> {
                watchdogRecoveryStage = 2
                PlaybackDiagnosticLog.record("WATCHDOG", "Step 2 [Recreate VLCVideoLayout] reason=$reason")
                waitingForRecreatedLayout = true
                needsPostReturnFrameSync = true
                pendingReturnAutoPlay = true
                withContext(Dispatchers.Main.immediate) {
                    detachVoutInternal("watchdog_recreate_layout")
                    _state.update { it.copy(surfaceLayoutNonce = it.surfaceLayoutNonce + 1, hasVideoOut = false) }
                }
            }

            stage == 2 -> {
                watchdogRecoveryStage = 3
                PlaybackDiagnosticLog.record("WATCHDOG", "Step 3 [Seek nudge] at ${lastKnownPositionMs}ms reason=$reason")
                withContext(Dispatchers.Main.immediate) {
                    if (!isReleased.get() && mediaPlayer === player) {
                        val nudgeMs = seekController.clampTarget(lastKnownPositionMs + 50L)
                        runCatching {
                            player.setTime(nudgeMs, true)
                            player.play()
                        }
                    }
                }
            }

            !usingSw -> {
                watchdogRecoveryStage = 4
                PlaybackDiagnosticLog.record(
                    "WATCHDOG",
                    "Step 4 [Auto HW->SW fallback] at ${lastKnownPositionMs}ms reason=$reason"
                )
                forcedSwUris.add(activeUri.toString())
                reopenSilentlyAtLastKnownPosition(
                    activeUri = activeUri,
                    autoPlay = true,
                    forceSoftwareDecoder = true
                )
            }

            else -> {
                PlaybackDiagnosticLog.record("WATCHDOG", "Step 5 [Terminal failure in SW mode] reason=$reason")
                stopContinuousWatchdog()
                _state.update {
                    it.copy(
                        status = PlaybackStatus.ERROR,
                        error = PlaybackError.DecoderFailure(
                            "Playback stalled even in software decoder mode. Try Retry or skip to the next video."
                        )
                    )
                }
            }
        }
    }

    override suspend fun retryWithSoftwareDecoder() {
        val activeUri = currentUri ?: return
        PlaybackDiagnosticLog.record("DECODER", "Manual SW decoder fallback requested at ${lastKnownPositionMs}ms")
        forcedSwUris.add(activeUri.toString())
        watchdogRecoveryStage = 4
        reopenSilentlyAtLastKnownPosition(
            activeUri = activeUri,
            autoPlay = true,
            forceSoftwareDecoder = true
        )
    }

    override fun setUseTextureView(useTextureView: Boolean) {
        if (useTextureViewMode == useTextureView) return
        useTextureViewMode = useTextureView
        PlaybackDiagnosticLog.record("SURFACE", "Debug surface mode toggled to ${surfaceModeLabel()} -> recreating VLCVideoLayout")
        waitingForRecreatedLayout = currentUri != null && isForegroundActive
        needsPostReturnFrameSync = currentUri != null
        pendingReturnAutoPlay = _state.value.status == PlaybackStatus.PLAYING
        isSurfaceCreated = false
        detachVoutInternal("surface_mode_switch")
        _state.update { it.copy(surfaceLayoutNonce = it.surfaceLayoutNonce + 1, hasVideoOut = false) }
    }

    override fun setResumeAfterReturnEnabled(enabled: Boolean) {
        resumeAfterReturnEnabled = enabled
    }

    override fun registerVideoLayout(videoLayout: VLCVideoLayout) {
        registeredLayoutRef = WeakReference(videoLayout)
        val w = videoLayout.width
        val h = videoLayout.height
        if (w > 0 && h > 0) {
            layoutWidth = w
            layoutHeight = h
        }
        val surfaceReadyNow = checkUnderlyingSurfaceReady(videoLayout)
        if (surfaceReadyNow && w > 0 && h > 0) {
            isSurfaceCreated = true
            tryAttachOnReadyAndSyncFrame("registerLayoutReady", autoPlay = pendingReturnAutoPlay || _state.value.status == PlaybackStatus.PLAYING)
        }
    }

    override fun unregisterVideoLayout(videoLayout: VLCVideoLayout) {
        if (registeredLayoutRef?.get() === videoLayout) {
            registeredLayoutRef = null
            isSurfaceCreated = false
            layoutWidth = 0
            layoutHeight = 0
        }
        if (attachedLayoutRef?.get() === videoLayout) {
            detachVoutInternal("unregisterLayout")
        }
    }

    override fun onSurfaceAvailable(videoLayout: VLCVideoLayout, width: Int, height: Int) {
        registeredLayoutRef = WeakReference(videoLayout)
        if (width > 0 && height > 0) {
            layoutWidth = width
            layoutHeight = height
        }
        isSurfaceCreated = true
        waitingForRecreatedLayout = false
        PlaybackDiagnosticLog.record(
            "SURFACE",
            "surfaceCreated (${surfaceModeLabel()}, surface=${width}x${height}, layout=${videoLayout.width}x${videoLayout.height}, fg=$isForegroundActive, kg=$isKeyguardBlocked)"
        )
        val effectiveW = videoLayout.width.takeIf { it > 0 } ?: width
        val effectiveH = videoLayout.height.takeIf { it > 0 } ?: height
        if (effectiveW > 0 && effectiveH > 0) {
            layoutWidth = effectiveW
            layoutHeight = effectiveH
            val resumePlay = pendingReturnAutoPlay || _state.value.status == PlaybackStatus.PLAYING
            tryAttachOnReadyAndSyncFrame(reason = "surfaceCreated", autoPlay = resumePlay)
        }
    }

    override fun onSurfaceSizeChanged(
        videoLayout: VLCVideoLayout,
        width: Int,
        height: Int,
        source: String
    ) {
        registeredLayoutRef = WeakReference(videoLayout)
        val realW = videoLayout.width.takeIf { it > 0 } ?: width
        val realH = videoLayout.height.takeIf { it > 0 } ?: height
        if (realW <= 0 || realH <= 0) return

        val changed = layoutWidth != realW || layoutHeight != realH
        layoutWidth = realW
        layoutHeight = realH

        if (checkUnderlyingSurfaceReady(videoLayout)) {
            isSurfaceCreated = true
        }

        if (changed) {
            PlaybackDiagnosticLog.record(
                "SURFACE",
                "surfaceChanged [$source] real=${realW}x${realH} arg=${width}x${height} fg=$isForegroundActive"
            )
        }

        val player = mediaPlayer ?: return
        val attached = runCatching { player.vlcVout.areViewsAttached() }.getOrDefault(false)
        if (!attached && canAttachToSurface(videoLayout)) {
            val resumePlay = pendingReturnAutoPlay || _state.value.status == PlaybackStatus.PLAYING
            tryAttachOnReadyAndSyncFrame(reason = "surfaceChanged:$source", autoPlay = resumePlay)
        } else if (attached && changed) {
            syncSurfaceWindowAndAspect("surfaceChanged:$source")
        }
    }

    override fun onSurfaceDestroyed(videoLayout: VLCVideoLayout) {
        PlaybackDiagnosticLog.record(
            "SURFACE",
            "surfaceDestroyed (mode=${surfaceModeLabel()}, prev=${layoutWidth}x${layoutHeight}, fg=$isForegroundActive)"
        )
        isSurfaceCreated = false
        hasRenderedFrameSinceAttach = false
        _state.update { it.copy(hasVideoOut = false) }
        if (attachedLayoutRef?.get() === videoLayout ||
            runCatching { mediaPlayer?.vlcVout?.areViewsAttached() == true }.getOrDefault(false)
        ) {
            detachVoutInternal("surfaceDestroyed")
        }
    }

    override fun onTextureFrameRendered() {
        textureFrameCounter++
        hasRenderedFrameSinceAttach = true
        lastFrameRenderedElapsedMs = SystemClock.elapsedRealtime()
        if (isPausedFramePulseActive) {
            completePausedFramePulse()
        }
    }

    override fun syncSurfaceSizeAndAspect(reason: String) {
        syncSurfaceWindowAndAspect(reason)
    }

    private fun syncSurfaceWindowAndAspect(reason: String) {
        val player = mediaPlayer ?: return
        val layout = attachedLayoutRef?.get() ?: registeredLayoutRef?.get() ?: return
        val w = layout.width.takeIf { it > 0 } ?: layoutWidth
        val h = layout.height.takeIf { it > 0 } ?: layoutHeight
        if (w <= 0 || h <= 0) return
        layoutWidth = w
        layoutHeight = h

        if (!runCatching { player.vlcVout.areViewsAttached() }.getOrDefault(false)) return
        val mode = _state.value.aspectRatioMode
        runCatching {
            player.vlcVout.setWindowSize(w, h)
            player.aspectRatio = null
            player.setVideoScale(mode.vlcScaleType)
            player.updateVideoSurfaces()
        }
        PlaybackDiagnosticLog.record(
            "SIZE",
            "sync [$reason] window=${w}x${h} aspect=${mode.label} (${surfaceModeLabel()})"
        )
    }

    override fun attachVideoLayout(videoLayout: VLCVideoLayout) {
        registerVideoLayout(videoLayout)
    }

    override fun detachVideoLayout(videoLayout: VLCVideoLayout) {
        unregisterVideoLayout(videoLayout)
    }

    override fun onBackgrounded(keepAudioInBackground: Boolean) {
        val snap = _state.value
        val wasPlaying = snap.status == PlaybackStatus.PLAYING ||
            snap.status == PlaybackStatus.BUFFERING ||
            runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false)
        wasPlayingBeforeStop = wasPlaying
        pendingReturnAutoPlay = false
        needsPostReturnFrameSync = true
        isForegroundActive = false
        returnedToForegroundElapsedMs = 0L
        lastKnownPositionMs = snap.positionMs.coerceAtLeast(lastKnownPositionMs)

        PlaybackDiagnosticLog.record(
            "LIFECYCLE",
            "ON_STOP pos=${lastKnownPositionMs}ms wasPlaying=$wasPlaying keepAudio=$keepAudioInBackground"
        )

        stopContinuousWatchdog()
        framePulseTimeoutJob?.cancel()
        framePulseTimeoutJob = null
        isPausedFramePulseActive = false

        if (!keepAudioInBackground) {
            pause()
        }

        detachVoutInternal("ON_STOP")
    }

    override suspend fun onForegroundResume(isKeyguardLocked: Boolean): Boolean {
        isForegroundActive = true
        isKeyguardBlocked = isKeyguardLocked
        lastResumeTimestampMs = SystemClock.elapsedRealtime()
        hasAttemptedPostResumeRecovery = false

        // Default behavior: stay PAUSED after return/unlock unless setting enabled and keyguard is unlocked.
        val allowAutoResume = wasPlayingBeforeStop && resumeAfterReturnEnabled
        if (!isKeyguardLocked) {
            wasPlayingBeforeStop = false
        }
        val shouldResumeNow = allowAutoResume && !isKeyguardLocked
        pendingReturnAutoPlay = shouldResumeNow
        needsPostReturnFrameSync = true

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

        PlaybackDiagnosticLog.record(
            "LIFECYCLE",
            "ON_START keyguard=$isKeyguardLocked surfaceReady=$isSurfaceCreated size=${layoutWidth}x${layoutHeight} reopen=$playerNeedsReopen autoResume=$shouldResumeNow pos=${lastKnownPositionMs}ms"
        )

        if (isKeyguardLocked) {
            return false
        }

        returnedToForegroundElapsedMs = SystemClock.elapsedRealtime()

        if (playerNeedsReopen) {
            hasAttemptedPostResumeRecovery = true
            reopenSilentlyAtLastKnownPosition(
                activeUri = activeUri,
                autoPlay = shouldResumeNow,
                forceSoftwareDecoder = _state.value.isSoftwareDecoder || activeUri.toString() in forcedSwUris
            )
            return true
        }

        withContext(Dispatchers.Main.immediate) {
            tryAttachOnReadyAndSyncFrame(reason = "ON_START", autoPlay = shouldResumeNow)
            startContinuousWatchdog()
        }
        return false
    }

    override fun onKeyguardUnlocked() {
        if (!isKeyguardBlocked) return
        isKeyguardBlocked = false
        val shouldResumeNow = wasPlayingBeforeStop && resumeAfterReturnEnabled
        wasPlayingBeforeStop = false
        pendingReturnAutoPlay = shouldResumeNow
        needsPostReturnFrameSync = true
        returnedToForegroundElapsedMs = SystemClock.elapsedRealtime()

        PlaybackDiagnosticLog.record(
            "LIFECYCLE",
            "Keyguard unlocked (surfaceReady=$isSurfaceCreated, size=${layoutWidth}x${layoutHeight}, autoResume=$shouldResumeNow)"
        )

        val activeUri = currentUri ?: return
        val player = mediaPlayer
        if (player == null || !runCatching { player.hasMedia() }.getOrDefault(false) || needsSilentRecovery) {
            engineScope.launch {
                reopenSilentlyAtLastKnownPosition(
                    activeUri = activeUri,
                    autoPlay = shouldResumeNow,
                    forceSoftwareDecoder = _state.value.isSoftwareDecoder || activeUri.toString() in forcedSwUris
                )
            }
            return
        }

        tryAttachOnReadyAndSyncFrame(reason = "keyguardUnlock", autoPlay = shouldResumeNow)
        startContinuousWatchdog()
    }

    private fun tryAttachOnReadyAndSyncFrame(reason: String, autoPlay: Boolean) {
        val player = mediaPlayer ?: return
        val layout = registeredLayoutRef?.get() ?: return
        if (!canAttachToSurface(layout)) {
            PlaybackDiagnosticLog.record(
                "SURFACE",
                "Deferred attach [$reason] fg=$isForegroundActive kg=$isKeyguardBlocked sReady=$isSurfaceCreated size=${layout.width}x${layout.height} valid=${checkUnderlyingSurfaceReady(layout)}"
            )
            return
        }

        val attachedNow = attachLayoutInternal(player, layout, forceReattach = false)
        if (!attachedNow) return

        layout.post {
            if (!isReleased.get() && isForegroundActive) {
                syncSurfaceWindowAndAspect("$reason:post")
            }
        }

        if (needsPostReturnFrameSync) {
            needsPostReturnFrameSync = false
            renderPausedOrPlayingFrame(player, shouldPlay = autoPlay)
        } else if (autoPlay && !runCatching { player.isPlaying }.getOrDefault(false)) {
            pendingReturnAutoPlay = false
            play()
        }
    }

    private fun renderPausedOrPlayingFrame(player: MediaPlayer, shouldPlay: Boolean) {
        val targetPos = lastKnownPositionMs.coerceAtLeast(0L)
        if (shouldPlay) {
            pendingReturnAutoPlay = false
            applyEffectiveVolume(player)
            if (targetPos > 0L) {
                val cur = runCatching { player.time }.getOrDefault(-1L)
                if (cur < 0L || kotlin.math.abs(cur - targetPos) > 1_000L) {
                    seekController.submitSeek(targetPos, exact = false)
                }
            }
            PlaybackDiagnosticLog.record("LIFECYCLE", "Resuming playback after return at ${targetPos}ms")
            runCatching { player.play() }
            startContinuousWatchdog()
            return
        }

        // Stay PAUSED by default: fast-seek to current position and pulse 1 video frame silently so paused screen isn't black.
        pendingReturnAutoPlay = false
        PlaybackDiagnosticLog.record("SURFACE", "Syncing paused frame at ${targetPos}ms (muted pulse)")
        isPausedFramePulseActive = true
        hasRenderedFrameSinceAttach = false
        snapshotFrameCounters(player)

        runCatching {
            player.volume = 0
            if (targetPos > 0L) {
                player.setTime(targetPos, true)
            }
            player.play()
        }

        framePulseTimeoutJob?.cancel()
        framePulseTimeoutJob = engineScope.launch {
            delay(FRAME_PULSE_MAX_WAIT_MS)
            if (isPausedFramePulseActive) {
                completePausedFramePulse()
            }
        }
    }

    private fun completePausedFramePulse() {
        if (!isPausedFramePulseActive) return
        isPausedFramePulseActive = false
        framePulseTimeoutJob?.cancel()
        framePulseTimeoutJob = null
        mediaPlayer?.let { player ->
            PlaybackDiagnosticLog.record("SURFACE", "Paused frame ready -> pausing cleanly at ${lastKnownPositionMs}ms")
            runCatching {
                if (player.isPlaying) {
                    player.pause()
                }
            }
            applyEffectiveVolume(player)
        }
        _state.update { it.copy(status = PlaybackStatus.PAUSED, hasVideoOut = true) }
    }

    private fun canAttachToSurface(layout: VLCVideoLayout): Boolean {
        if (!isForegroundActive || isKeyguardBlocked || !isSurfaceCreated) return false
        val w = layout.width.takeIf { it > 0 } ?: layoutWidth
        val h = layout.height.takeIf { it > 0 } ?: layoutHeight
        if (w <= 0 || h <= 0) return false
        return checkUnderlyingSurfaceReady(layout)
    }

    private fun checkUnderlyingSurfaceReady(layout: VLCVideoLayout): Boolean {
        return if (useTextureViewMode) {
            val tv = findTextureView(layout)
            tv != null && tv.isAvailable && tv.surfaceTexture != null
        } else {
            val sv = findSurfaceView(layout)
            sv != null && sv.holder.surface.isValid
        }
    }

    private fun attachLayoutInternal(
        player: MediaPlayer,
        layout: VLCVideoLayout,
        forceReattach: Boolean
    ): Boolean {
        val existing = attachedLayoutRef?.get()
        val viewsCurrentlyAttached = runCatching { player.vlcVout.areViewsAttached() }.getOrDefault(false)
        if (!forceReattach && existing === layout && viewsCurrentlyAttached) return true

        runCatching {
            player.vlcVout.removeCallback(voutCallback)
            if (viewsCurrentlyAttached || existing != null) {
                player.detachViews()
            }
        }

        return runCatching {
            player.vlcVout.addCallback(voutCallback)
            // Keep enableSubtitles = false (matching v1.1.0) to prevent extra 1dp overlay SurfaceView glitches.
            player.attachViews(layout, null, false, useTextureViewMode)

            if (useTextureViewMode) {
                findTextureView(layout)?.let { tv ->
                    val currentListener = tv.surfaceTextureListener
                    if (currentListener !is DelegatingSurfaceTextureListener) {
                        tv.surfaceTextureListener = DelegatingSurfaceTextureListener(layout, currentListener)
                    }
                }
            }

            val w = layout.width.takeIf { it > 0 } ?: layoutWidth
            val h = layout.height.takeIf { it > 0 } ?: layoutHeight
            if (w > 0 && h > 0) {
                layoutWidth = w
                layoutHeight = h
                player.vlcVout.setWindowSize(w, h)
            }
            val mode = _state.value.aspectRatioMode
            player.aspectRatio = null
            player.setVideoScale(mode.vlcScaleType)
            player.updateVideoSurfaces()
            attachedLayoutRef = WeakReference(layout)
            hasRenderedFrameSinceAttach = false
            lastFrameRenderedElapsedMs = SystemClock.elapsedRealtime()
            snapshotFrameCounters(player)
            PlaybackDiagnosticLog.record(
                "SURFACE",
                "Attached ${surfaceModeLabel()} window=${w}x${h} scale=${mode.label} force=$forceReattach"
            )
            true
        }.getOrElse { err ->
            PlaybackDiagnosticLog.record("ERROR", "attachViews failed: ${err.message}")
            false
        }
    }

    private fun detachVoutInternal(reason: String) {
        attachedLayoutRef = null
        hasRenderedFrameSinceAttach = false
        mediaPlayer?.let { player ->
            val wasAttached = runCatching { player.vlcVout.areViewsAttached() }.getOrDefault(false)
            runCatching {
                player.vlcVout.removeCallback(voutCallback)
                if (wasAttached) {
                    player.detachViews()
                    PlaybackDiagnosticLog.record("VOUT", "Detached vout [$reason]")
                }
            }
        }
        _state.update { it.copy(hasVideoOut = false) }
    }

    private suspend fun reopenSilentlyAtLastKnownPosition(
        activeUri: Uri,
        autoPlay: Boolean,
        forceSoftwareDecoder: Boolean = false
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
                initialAudioDelayMs = snap.audioDelayMs,
                initialSubtitleDelayMs = snap.subtitleDelayMs,
                initialAudioTrackId = snap.selectedAudioTrackId,
                initialSubtitleTrackId = snap.selectedSubtitleTrackId,
                forceSoftwareDecoder = forceSoftwareDecoder,
                autoPlay = autoPlay,
                reattachExternalSubtitles = true
            )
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
        if (isPausedFramePulseActive) {
            runCatching { player.volume = 0 }
            return
        }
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
        syncSurfaceWindowAndAspect("aspectChanged")
    }

    override fun setPictureSettings(settings: PictureSettings) {
        _state.update { it.copy(pictureSettings = settings) }
        val activeUri = currentUri ?: return
        filterReloadJob?.cancel()
        filterReloadJob = engineScope.launch {
            delay(260L)
            reopenSilentlyAtLastKnownPosition(
                activeUri = activeUri,
                autoPlay = _state.value.status == PlaybackStatus.PLAYING,
                forceSoftwareDecoder = _state.value.isSoftwareDecoder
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
                    autoPlay = _state.value.status == PlaybackStatus.PLAYING,
                    forceSoftwareDecoder = _state.value.isSoftwareDecoder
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
                initialAudioDelayMs = snap.audioDelayMs,
                initialSubtitleDelayMs = snap.subtitleDelayMs,
                initialAudioTrackId = snap.selectedAudioTrackId,
                initialSubtitleTrackId = snap.selectedSubtitleTrackId,
                forceSoftwareDecoder = snap.isSoftwareDecoder,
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
        if (enabled) {
            stopContinuousWatchdog()
        } else if (_state.value.status == PlaybackStatus.PLAYING) {
            startContinuousWatchdog()
        }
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
                    syncSurfaceWindowAndAspect("restoreVideo")
                }
            }
        }
    }

    override suspend fun captureScreenshot(): Result<String> {
        val layout = attachedLayoutRef?.get() ?: registeredLayoutRef?.get()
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

    override suspend fun stop() {
        filterReloadJob?.cancel()
        filterReloadJob = null
        framePulseTimeoutJob?.cancel()
        framePulseTimeoutJob = null
        stopContinuousWatchdog()
        seekController.reset(0L)

        mediaOpMutex.withLock {
            currentUri = null
            currentDirectFilePath = null
            lastKnownPositionMs = 0L
            needsSilentRecovery = false
            wasPlayingBeforeStop = false
            pendingReturnAutoPlay = false
            needsPostReturnFrameSync = false
            returnedToForegroundElapsedMs = 0L
            pauseAfterFirstFrame = false
            isPausedFramePulseActive = false
            hasRenderedFrameSinceAttach = false
            watchdogRecoveryStage = 0
            waitingForRecreatedLayout = false
            externalSubtitleOriginUris.clear()
            withContext(Dispatchers.Main.immediate) {
                mediaPlayer?.let { player ->
                    runCatching { player.stop() }
                }
            }
            closeActivePfd()
            clearTempSubtitles()
            PlaybackDiagnosticLog.record("ENGINE", "Playback stopped & session cleared")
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
                    isSoftwareDecoder = false,
                    decoderModeLabel = "HW",
                    error = null
                )
            }
        }
    }

    override suspend fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        filterReloadJob?.cancel()
        filterReloadJob = null
        framePulseTimeoutJob?.cancel()
        framePulseTimeoutJob = null
        stopContinuousWatchdog()
        seekController.reset(0L)

        mediaOpMutex.withLock {
            val player = mediaPlayer
            val vlc = libVlc
            mediaPlayer = null
            libVlc = null
            attachedLayoutRef = null
            registeredLayoutRef = null

            withContext(Dispatchers.Main.immediate) {
                runCatching { player?.vlcVout?.removeCallback(voutCallback) }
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
            engineScope.cancel()
        }
    }

    private fun handleVlcEvent(event: MediaPlayer.Event) {
        val player = mediaPlayer ?: return
        if (isReleased.get()) return
        when (event.type) {
            MediaPlayer.Event.Opening -> {
                PlaybackDiagnosticLog.record("VLC", "Event.Opening")
                _state.update { it.copy(status = PlaybackStatus.OPENING, error = null) }
            }

            MediaPlayer.Event.Buffering -> {
                val pct = event.buffering
                if (pct >= 100f || pct == 0f) {
                    PlaybackDiagnosticLog.record("VLC", "Event.Buffering ${pct.toInt()}%")
                }
                _state.update { current ->
                    val isPlaying = runCatching { player.isPlaying }.getOrDefault(false)
                    val nextStatus = when {
                        current.status == PlaybackStatus.PAUSED -> PlaybackStatus.PAUSED
                        pct < 100f && current.status == PlaybackStatus.OPENING -> PlaybackStatus.BUFFERING
                        pct >= 100f && current.status == PlaybackStatus.BUFFERING -> {
                            if (isPlaying) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED
                        }
                        else -> current.status
                    }
                    current.copy(bufferingPercent = pct, status = nextStatus)
                }
                if (pct >= 100f) {
                    seekController.flushQueuedSeekIfReady()
                }
            }

            MediaPlayer.Event.Playing -> {
                val len = runCatching { player.length }.getOrDefault(0L)
                    .takeIf { it > 0L } ?: _state.value.durationMs
                val seekable = runCatching { player.isSeekable }.getOrDefault(false)
                val vTrackCount = runCatching { player.videoTracksCount }.getOrDefault(0)
                PlaybackDiagnosticLog.record(
                    "VLC",
                    "Event.Playing len=${len}ms seekable=$seekable vTracks=$vTrackCount dec=${_state.value.decoderModeLabel}"
                )

                if (!hasAppliedInitialRules) {
                    hasAppliedInitialRules = true
                    pendingInitialAudioTrackId?.let { aId ->
                        runCatching { player.audioTrack = aId }
                    }
                    val targetSubId = pendingInitialSubtitleTrackId
                    when {
                        !pendingSubtitlesEnabled -> runCatching { player.spuTrack = -1 }
                        targetSubId != null -> runCatching { player.spuTrack = targetSubId }
                    }
                }
                applyEffectiveVolume(player)
                runCatching { applyEqualizer(player, _state.value.soundSettings) }
                refreshTracks(player)

                val now = SystemClock.elapsedRealtime()
                lastTimeAdvanceElapsedMs = now
                lastFrameRenderedElapsedMs = now
                snapshotFrameCounters(player)

                _state.update {
                    it.copy(
                        status = if (isPausedFramePulseActive) PlaybackStatus.PAUSED else PlaybackStatus.PLAYING,
                        durationMs = len,
                        bufferingPercent = 100f,
                        isSeekable = seekable,
                        error = null
                    )
                }

                seekController.flushQueuedSeekIfReady()
                if (!isPausedFramePulseActive) {
                    startContinuousWatchdog()
                }

                if (pauseAfterFirstFrame && vTrackCount == 0) {
                    // Audio-only: no Vout event expected, pause right away.
                    pauseAfterFirstFrame = false
                    runCatching { player.pause() }
                    stopContinuousWatchdog()
                }
            }

            MediaPlayer.Event.Paused -> {
                PlaybackDiagnosticLog.record("VLC", "Event.Paused pos=${lastKnownPositionMs}ms")
                stopContinuousWatchdog()
                _state.update { it.copy(status = PlaybackStatus.PAUSED, bufferingPercent = 100f) }
            }

            MediaPlayer.Event.Stopped -> {
                PlaybackDiagnosticLog.record("VLC", "Event.Stopped")
                stopContinuousWatchdog()
                _state.update { current ->
                    if (current.status == PlaybackStatus.ERROR) current
                    else current.copy(status = PlaybackStatus.IDLE)
                }
            }

            MediaPlayer.Event.EndReached -> {
                PlaybackDiagnosticLog.record("VLC", "Event.EndReached")
                stopContinuousWatchdog()
                _state.update { current ->
                    current.copy(
                        status = PlaybackStatus.ENDED,
                        positionMs = current.durationMs
                    )
                }
            }

            MediaPlayer.Event.TimeChanged -> {
                val now = SystemClock.elapsedRealtime()
                if (seekController.isInPostSeekIgnoreWindow(now)) {
                    return
                }
                val t = event.timeChanged.coerceAtLeast(0L)
                if (lastTimeAdvancePosMs < 0L || kotlin.math.abs(t - lastTimeAdvancePosMs) >= 150L) {
                    lastTimeAdvanceElapsedMs = now
                    lastTimeAdvancePosMs = t
                    returnedToForegroundElapsedMs = 0L
                }
                if (hasVideoFrameAdvanced(player)) {
                    hasRenderedFrameSinceAttach = true
                    lastFrameRenderedElapsedMs = now
                    if (watchdogRecoveryStage > 0) {
                        watchdogRecoveryStage = 0
                    }
                    if (!_state.value.hasVideoOut) {
                        _state.update { it.copy(hasVideoOut = true) }
                    }
                    if (isPausedFramePulseActive) {
                        completePausedFramePulse()
                        return
                    }
                    if (pauseAfterFirstFrame) {
                        pauseAfterFirstFrame = false
                        runCatching { player.pause() }
                        stopContinuousWatchdog()
                        return
                    }
                }
                if (isPausedFramePulseActive) return

                lastKnownPositionMs = t
                val isPlaying = runCatching { player.isPlaying }.getOrDefault(false)
                _state.update { current ->
                    val resolvedStatus = if (current.status == PlaybackStatus.BUFFERING && isPlaying) {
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
                PlaybackDiagnosticLog.record("VLC", "Event.SeekableChanged seekable=$seekable")
                _state.update { it.copy(isSeekable = seekable) }
                if (seekable) {
                    seekController.flushQueuedSeekIfReady()
                }
            }

            MediaPlayer.Event.Vout -> {
                val hasVout = event.voutCount > 0
                PlaybackDiagnosticLog.record(
                    "VOUT",
                    "Event.Vout count=${event.voutCount} dec=${_state.value.decoderModeLabel} size=${layoutWidth}x${layoutHeight}"
                )
                refreshTracks(player)
                if (hasVout) {
                    lastFrameRenderedElapsedMs = SystemClock.elapsedRealtime()
                    syncSurfaceWindowAndAspect("Event.Vout")
                    _state.update { it.copy(hasVideoOut = true) }
                    if (pauseAfterFirstFrame) {
                        pauseAfterFirstFrame = false
                        // Pause slightly after first Vout so initial frame flushes to surface
                        engineScope.launch {
                            delay(120L)
                            if (!isReleased.get() && mediaPlayer === player) {
                                runCatching { player.pause() }
                                stopContinuousWatchdog()
                            }
                        }
                    } else if (isPausedFramePulseActive) {
                        engineScope.launch {
                            delay(80L)
                            if (isPausedFramePulseActive) {
                                completePausedFramePulse()
                            }
                        }
                    }
                } else {
                    _state.update { it.copy(hasVideoOut = false) }
                }
            }

            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESDeleted,
            MediaPlayer.Event.ESSelected -> {
                refreshTracks(player)
            }

            MediaPlayer.Event.EncounteredError -> {
                PlaybackDiagnosticLog.record(
                    "ERROR",
                    "Event.EncounteredError fg=$isForegroundActive sw=${_state.value.isSoftwareDecoder}"
                )
                stopContinuousWatchdog()
                if (!isForegroundActive) {
                    needsSilentRecovery = true
                    return
                }
                val failingUri = currentUri
                val mime = currentMimeType
                val justResumed = SystemClock.elapsedRealtime() - lastResumeTimestampMs < POST_RESUME_RECOVERY_WINDOW_MS
                if (justResumed && !hasAttemptedPostResumeRecovery && failingUri != null) {
                    hasAttemptedPostResumeRecovery = true
                    engineScope.launch {
                        reopenSilentlyAtLastKnownPosition(
                            activeUri = failingUri,
                            autoPlay = pendingReturnAutoPlay,
                            forceSoftwareDecoder = _state.value.isSoftwareDecoder
                        )
                    }
                    return
                }

                if (!_state.value.isSoftwareDecoder && failingUri != null) {
                    forcedSwUris.add(failingUri.toString())
                    PlaybackDiagnosticLog.record("DECODER", "Auto HW->SW fallback triggered by EncounteredError")
                    engineScope.launch {
                        reopenSilentlyAtLastKnownPosition(
                            activeUri = failingUri,
                            autoPlay = true,
                            forceSoftwareDecoder = true
                        )
                    }
                    return
                }

                engineScope.launch {
                    if (!isForegroundActive) {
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

        runCatching { player.currentVideoTrack }.getOrNull()?.let { currentVt ->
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
                videoWidth = videoTrackMeta?.width?.takeIf { w -> w > 0 } ?: it.videoWidth,
                videoHeight = videoTrackMeta?.height?.takeIf { h -> h > 0 } ?: it.videoHeight,
                videoCodec = vCodec ?: it.videoCodec,
                audioCodec = aCodec ?: it.audioCodec,
                frameRateFps = fps ?: it.frameRateFps,
                streamBitrateBps = trackBitrate ?: it.streamBitrateBps
            )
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

    private fun surfaceModeLabel(): String = if (useTextureViewMode) "TextureView" else "SurfaceView"

    private fun normalizeSpeed(speed: Float): Float {
        return PlaybackEngine.SUPPORTED_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
    }

    private fun Float.roundToInt(): Int = kotlin.math.round(this).toInt()

    companion object {
        private const val POST_RESUME_RECOVERY_WINDOW_MS = 2_000L
        private const val WATCHDOG_POLL_INTERVAL_MS = 350L
        private const val FRAME_STALL_TIMEOUT_MS = 1_500L
        private const val TIME_STALL_TIMEOUT_MS = 1_800L
        private const val RETURN_STUCK_TIMEOUT_MS = 2_000L
        private const val FRAME_PULSE_MAX_WAIT_MS = 350L
    }
}
