package com.ovsplay.app.playback.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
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
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Single-instance LibVLC playback engine (Step 1d):
 * - Enforces zero bitmap capture/overlay when `isCurrentMediaPrivate == true`.
 * - Serializes ALL native LibVLC calls onto single-thread `ovsplay-vlc` executor.
 * - Releases every `player.media` JNI reference after reading fresh `IMedia.Stats`.
 * - Logs 500ms x 10s telemetry after play/resume (`displayedPictures`, `pos`, wall-clock) plus
 *   `open -> Event.Playing -> first displayed frame` and paused-return timings.
 * - Escalates stalls cleanly: Re-attach -> Seek nudge -> HW (compat / no direct rendering) -> SW
 *   at exact `preStallPositionMs`, showing a stutter notice for heavy 4K/HEVC/10-bit SW fallback.
 */
class VlcPlaybackEngine(context: Context) : PlaybackEngine {

    private val appContext = context.applicationContext
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val vlcExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ovsplay-vlc").apply { isDaemon = true }
    }
    private val vlcDispatcher = vlcExecutor.asCoroutineDispatcher()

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
    private var pendingFallbackDurationMs: Long = 0L

    private var pendingSubtitlesEnabled: Boolean = true
    private var pendingSubtitleSize: SubtitleSizePreset = SubtitleSizePreset.NORMAL
    private var pendingSubtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE
    private var pendingInitialAudioTrackId: Int? = null
    private var pendingInitialSubtitleTrackId: Int? = null
    private var pendingInitialAudioDelayMs: Long = 0L
    private var pendingInitialSubtitleDelayMs: Long = 0L
    private var pauseAfterFirstVout: Boolean = false
    private var hasAppliedInitialRules: Boolean = false
    private val externalSubtitleLabels = LinkedHashMap<String, String>()
    private var externalSubtitleOriginUris = mutableListOf<Uri>()
    private val forcedSwUris = HashSet<String>()
    private val forcedHwCompatUris = HashSet<String>()

    @Volatile
    private var isCurrentMediaPrivate: Boolean = false

    @Volatile
    private var userWantsPlaying: Boolean = false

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
    private var lastOnStartElapsedMs: Long = 0L

    @Volatile
    private var foregroundResumeReadyElapsedMs: Long = 0L

    @Volatile
    private var awaitingFirstFrameAfterReturn: Boolean = false

    @Volatile
    private var awaitingPausedReturnAttachLog: Boolean = false

    @Volatile
    private var lastOpenElapsedMs: Long = 0L

    @Volatile
    private var hasLoggedOpenPlaying: Boolean = false

    @Volatile
    private var hasLoggedOpenFirstFrame: Boolean = false

    @Volatile
    private var pipTransitionUntilElapsedMs: Long = 0L

    @Volatile
    private var needsSilentRecovery: Boolean = false

    @Volatile
    private var lastResumeTimestampMs: Long = 0L

    @Volatile
    private var hasAttemptedPostResumeRecovery: Boolean = false

    @Volatile
    private var lastKnownPositionMs: Long = 0L

    @Volatile
    private var lastValidPlaybackPosMs: Long = 0L

    @Volatile
    private var preStallPositionMs: Long = 0L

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

    @Volatile
    private var lastExecutedSeekElapsedMs: Long = 0L

    @Volatile
    private var lastExecutedSeekTargetMs: Long = 0L

    @Volatile
    private var lastExecutedSeekDurationMs: Long = 0L

    @Volatile
    private var preSeekSafePositionMs: Long = 0L

    @Volatile
    private var hasUnsettledSeek: Boolean = false

    @Volatile
    private var lastCapturedFrameUri: Uri? = null

    @Volatile
    private var lastCapturedFramePosMs: Long = -1L

    @Volatile
    private var lastCapturedFrameBitmap: Bitmap? = null

    private var filterReloadJob: Job? = null
    private var continuousWatchdogJob: Job? = null
    private var seekingIndicatorSafetyJob: Job? = null
    private var pausedSeekThumbJob: Job? = null
    private var postPlayTelemetryJob: Job? = null
    private var overlaySafetyClearJob: Job? = null

    @Volatile
    private var audioFadeFraction: Float = 1.0f

    private var attachedLayoutRef: WeakReference<VLCVideoLayout>? = null
    private var registeredLayoutRef: WeakReference<VLCVideoLayout>? = null

    private val _state = MutableStateFlow(PlaybackEngineState())
    override val state: StateFlow<PlaybackEngineState> = _state.asStateFlow()

    private val _frozenFrameOverlay = MutableStateFlow<Bitmap?>(null)
    override val frozenFrameOverlay: StateFlow<Bitmap?> = _frozenFrameOverlay.asStateFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val notices: SharedFlow<String> = _notices.asSharedFlow()

    private val _perFileDecoderOverrideEvents = MutableSharedFlow<Pair<String, DecoderMode?>>(extraBufferCapacity = 8)
    override val perFileDecoderOverrideEvents: SharedFlow<Pair<String, DecoderMode?>> =
        _perFileDecoderOverrideEvents.asSharedFlow()

    private val seekController = SeekController(
        scope = engineScope,
        readStatus = { _state.value.status },
        readIsSeekable = { _state.value.isSeekable },
        readDurationMs = { _state.value.durationMs },
        readCurrentPositionMs = {
            lastKnownPositionMs.coerceAtLeast(_state.value.positionMs)
        },
        readUserWantsPlaying = { userWantsPlaying },
        onPreviewPosition = { targetMs ->
            lastKnownPositionMs = targetMs
            _state.update { it.copy(positionMs = targetMs) }
        },
        onSeekingChanged = { seeking ->
            _state.update { it.copy(isSeeking = seeking) }
            if (seeking) {
                startSeekingIndicatorSafetyTimeout()
            } else {
                seekingIndicatorSafetyJob?.cancel()
                seekingIndicatorSafetyJob = null
            }
        },
        onReopenAtTarget = { targetMs, caller ->
            val activeUri = currentUri ?: return@SeekController
            engineScope.launch {
                reopenSilentlyAtLastKnownPosition(
                    activeUri = activeUri,
                    overrideStartPositionMs = targetMs,
                    autoPlay = userWantsPlaying,
                    decoderModeOverride = resolvePerFileOrActiveDecoderMode(activeUri),
                    caller = caller
                )
            }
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

        val (vlc, player) = withContext(vlcDispatcher) {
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
            withContext(vlcDispatcher) {
                runCatching { player.release() }
                runCatching { vlc.release() }
            }
            return@withLock false
        }

        player.setEventListener(eventListener)
        libVlc = vlc
        mediaPlayer = player
        PlaybackDiagnosticLog.record("ENGINE", "LibVLC lazily initialized (surface=${surfaceModeLabel()})")

        withContext(Dispatchers.Main.immediate) {
            tryAttachOnReadyAndSync(reason = "initComplete")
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
        initialDecoderMode: DecoderMode,
        isPrivate: Boolean,
        autoPlay: Boolean,
        caller: String
    ) {
        filterReloadJob?.cancel()
        filterReloadJob = null
        pausedSeekThumbJob?.cancel()
        pausedSeekThumbJob = null
        postPlayTelemetryJob?.cancel()
        postPlayTelemetryJob = null
        overlaySafetyClearJob?.cancel()
        overlaySafetyClearJob = null
        stopContinuousWatchdog()

        mediaOpMutex.withLock {
            val isSameMedia = currentUri == uri
            if (!isSameMedia) {
                externalSubtitleOriginUris.clear()
                watchdogRecoveryStage = 0
                clearPrivateSnapshots("NewMedia")
            }
            if (isPrivate) {
                clearPrivateSnapshots("OpenPrivateMedia")
            }
            val uriStr = uri.toString()
            val resolvedDecoderMode = when {
                forceSoftwareDecoder || uriStr in forcedSwUris -> DecoderMode.SW
                initialDecoderMode == DecoderMode.HW_COMPAT || uriStr in forcedHwCompatUris -> DecoderMode.HW_COMPAT
                else -> initialDecoderMode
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
                decoderMode = resolvedDecoderMode,
                isPrivate = isPrivate,
                autoPlay = autoPlay,
                reattachExternalSubtitles = isSameMedia,
                isNewMedia = !isSameMedia,
                caller = caller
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
        decoderMode: DecoderMode,
        isPrivate: Boolean,
        autoPlay: Boolean,
        reattachExternalSubtitles: Boolean,
        isNewMedia: Boolean,
        caller: String
    ) {
        if (!ensureInitialized()) return

        val player = mediaPlayer ?: return
        val vlc = libVlc ?: return

        withContext(vlcDispatcher) {
            runCatching { player.stop() }
        }
        withContext(Dispatchers.IO) {
            closeActivePfd()
            clearTempSubtitles()
        }
        externalSubtitleLabels.clear()

        currentUri = uri
        currentMimeType = mimeType
        currentDirectFilePath = directFilePath
        isCurrentMediaPrivate = isPrivate
        pendingFallbackDurationMs = knownDurationMs.coerceAtLeast(0L)
        userWantsPlaying = autoPlay
        pauseAfterFirstVout = !autoPlay
        lastKnownPositionMs = startPositionMs.coerceAtLeast(0L)
        lastValidPlaybackPosMs = lastKnownPositionMs
        pendingSubtitlesEnabled = subtitlesEnabled
        pendingSubtitleSize = subtitleSize
        pendingSubtitleColor = subtitleColor
        pendingInitialAudioDelayMs = initialAudioDelayMs
        pendingInitialSubtitleDelayMs = initialSubtitleDelayMs
        pendingInitialAudioTrackId = initialAudioTrackId
        pendingInitialSubtitleTrackId = initialSubtitleTrackId
        hasAppliedInitialRules = false
        needsSilentRecovery = false
        lastDisplayedPictures = 0
        hasRenderedFrameSinceAttach = false
        hasUnsettledSeek = false
        lastExecutedSeekElapsedMs = 0L
        lastExecutedSeekTargetMs = 0L
        lastExecutedSeekDurationMs = 0L
        preSeekSafePositionMs = lastKnownPositionMs
        lastOpenElapsedMs = SystemClock.elapsedRealtime()
        hasLoggedOpenPlaying = false
        hasLoggedOpenFirstFrame = false
        lastFrameRenderedElapsedMs = lastOpenElapsedMs
        lastTimeAdvanceElapsedMs = lastOpenElapsedMs
        lastTimeAdvancePosMs = -1L
        audioFadeFraction = 1.0f

        if (isPrivate) {
            clearPrivateSnapshots("OpenInternalPrivate")
        }

        val uriStr = uri.toString()
        val containerFmt = deriveContainerFormat(uri, directFilePath, mimeType)
        val perFileOverride = (uriStr in forcedSwUris) || (uriStr in forcedHwCompatUris) || decoderMode != DecoderMode.HW
        val clampedSpeed = normalizeSpeed(initialSpeed)
        val clampedVolume = softwareVolume.coerceIn(100, 200)

        // Reset stored duration to 0 BEFORE queueing initial seek so old media's duration can NEVER clamp this seek.
        _state.update { current ->
            PlaybackEngineState(
                status = PlaybackStatus.OPENING,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = if (isNewMedia) 0L else current.durationMs,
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
                containerFormat = containerFmt,
                videoProfile = if (isNewMedia) null else current.videoProfile,
                videoBitDepth = if (isNewMedia) null else current.videoBitDepth,
                decoderMode = decoderMode,
                isSoftwareDecoder = decoderMode == DecoderMode.SW,
                decoderModeLabel = decoderMode.label,
                perFileDecoderOverride = perFileOverride,
                isCurrentMediaPrivate = isPrivate,
                isSeeking = false,
                userWantsPlaying = userWantsPlaying,
                surfaceLayoutNonce = current.surfaceLayoutNonce,
                error = null
            )
        }

        seekController.reset(lastKnownPositionMs)
        if (startPositionMs > 0L) {
            seekController.queueInitialSeek(startPositionMs, exact = true)
        }

        PlaybackDiagnosticLog.record(
            "OPEN",
            "open(caller=$caller, media=${uri.lastPathSegment ?: uri}, start=${startPositionMs}ms, dec=${decoderMode.label}, perFileOverride=$perFileOverride, container=${containerFmt ?: "?"}, private=$isPrivate, surface=${surfaceModeLabel()}, wantsPlay=$userWantsPlaying)"
        )

        val readableFilePath = withContext(Dispatchers.IO) {
            directFilePath?.takeIf { path ->
                path.isNotBlank() && runCatching {
                    val f = File(path)
                    f.exists() && f.isFile && f.canRead()
                }.getOrDefault(false)
            }
        }

        if (!mimeType.orEmpty().startsWith("audio/") && isNewMedia) {
            engineScope.launch(Dispatchers.IO) {
                val (extProfile, extBitDepth) = extractMediaExtractorVideoMeta(uri, readableFilePath)
                if (currentUri == uri && (extProfile != null || extBitDepth != null)) {
                    _state.update { cur ->
                        cur.copy(
                            videoProfile = extProfile ?: cur.videoProfile,
                            videoBitDepth = extBitDepth ?: cur.videoBitDepth
                        )
                    }
                }
            }
        }

        val media: Media = if (readableFilePath != null) {
            withContext(vlcDispatcher) {
                Media(vlc, readableFilePath).apply {
                    configureMediaOptions(
                        startPositionMs = startPositionMs,
                        subtitleSize = subtitleSize,
                        subtitleColor = subtitleColor,
                        pictureSettings = initialPictureSettings,
                        soundSettings = initialSoundSettings,
                        decoderMode = decoderMode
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
                userWantsPlaying = false
                _state.update {
                    it.copy(status = PlaybackStatus.ERROR, userWantsPlaying = false, error = pfdResult.error)
                }
                return
            }

            val pfd = (pfdResult as OpenPfdResult.Opened).pfd
            synchronized(pfdLock) {
                activePfd = pfd
            }

            withContext(vlcDispatcher) {
                Media(vlc, pfd.fileDescriptor).apply {
                    configureMediaOptions(
                        startPositionMs = startPositionMs,
                        subtitleSize = subtitleSize,
                        subtitleColor = subtitleColor,
                        pictureSettings = initialPictureSettings,
                        soundSettings = initialSoundSettings,
                        decoderMode = decoderMode
                    )
                }
            }
        }

        if (!autoPlay && !isPrivate && _frozenFrameOverlay.value == null) {
            loadThumbnailFallbackAsync(uri, directFilePath, startPositionMs, reason = "PausedOpen:$caller")
        }

        withContext(Dispatchers.Main.immediate) {
            registeredLayoutRef?.get()?.let { layout ->
                if (canAttachToSurface(layout)) {
                    attachLayoutInternal(player, layout, forceReattach = false)
                }
            }
        }

        val initialVol = if (!autoPlay) 0 else computeEffectiveVolumePercent(_state.value)
        val openResult = withContext(vlcDispatcher) {
            runCatching {
                player.setVideoScale(initialAspectRatio.vlcScaleType)
                player.media = media
                media.release()
                player.rate = clampedSpeed
                applyEqualizer(player, initialSoundSettings)
                player.volume = initialVol
                player.setAudioDelay(initialAudioDelayMs * 1_000L)
                player.setSpuDelay(initialSubtitleDelayMs * 1_000L)
                player.play()
            }
        }

        openResult.onSuccess {
            if (autoPlay) {
                startContinuousWatchdog()
                startPostPlayTelemetryJob(caller)
            }
        }.onFailure { throwable ->
            withContext(Dispatchers.IO) {
                runCatching { media.release() }
                closeActivePfd()
            }
            userWantsPlaying = false
            PlaybackDiagnosticLog.record("ERROR", "Media start exception: ${throwable.message}")
            _state.update {
                it.copy(
                    status = PlaybackStatus.ERROR,
                    userWantsPlaying = false,
                    error = PlaybackError.DecoderFailure(
                        throwable.message ?: "Failed to start playback."
                    )
                )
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
        decoderMode: DecoderMode
    ) {
        when (decoderMode) {
            DecoderMode.HW -> {
                setHWDecoderEnabled(true, true)
            }
            DecoderMode.HW_COMPAT -> {
                setHWDecoderEnabled(true, true)
                addOption(":no-mediacodec-dr")
                addOption(":no-omxil-dr")
            }
            DecoderMode.SW -> {
                setHWDecoderEnabled(false, false)
                addOption(":avcodec-hw=none")
            }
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

    override fun play(caller: String) {
        userWantsPlaying = true
        pauseAfterFirstVout = false
        val now = SystemClock.elapsedRealtime()
        lastTimeAdvanceElapsedMs = now
        lastFrameRenderedElapsedMs = now
        _state.update { it.copy(userWantsPlaying = true) }
        PlaybackDiagnosticLog.record("ENGINE", "play(caller=$caller, pos=${lastKnownPositionMs}ms, dec=${_state.value.decoderMode.label})")

        val player = mediaPlayer ?: return
        snapshotFrameCounters(player)
        registeredLayoutRef?.get()?.let { layout ->
            if (!runCatching { player.vlcVout.areViewsAttached() }.getOrDefault(false) &&
                canAttachToSurface(layout)
            ) {
                attachLayoutInternal(player, layout, forceReattach = false)
            }
        }
        val vol = computeEffectiveVolumePercent(_state.value)
        engineScope.launch(vlcDispatcher) {
            if (isReleased.get() || mediaPlayer !== player) return@launch
            runCatching {
                player.volume = vol
                player.play()
            }
        }
        scheduleOverlaySafetyClear("Play:$caller")
        startContinuousWatchdog()
        startPostPlayTelemetryJob(caller)
    }

    override fun pause(caller: String) {
        pauseInternal(caller = caller, updateUserIntent = true)
    }

    private fun pauseInternal(caller: String, updateUserIntent: Boolean) {
        if (updateUserIntent) {
            userWantsPlaying = false
            _state.update { it.copy(userWantsPlaying = false) }
        }
        pauseAfterFirstVout = false
        postPlayTelemetryJob?.cancel()
        postPlayTelemetryJob = null
        overlaySafetyClearJob?.cancel()
        overlaySafetyClearJob = null
        stopContinuousWatchdog()
        PlaybackDiagnosticLog.record(
            "ENGINE",
            "pause(caller=$caller, updateIntent=$updateUserIntent, pos=${lastKnownPositionMs}ms)"
        )
        val player = mediaPlayer ?: return
        val vol = computeEffectiveVolumePercent(_state.value)
        engineScope.launch(vlcDispatcher) {
            if (isReleased.get() || mediaPlayer !== player) return@launch
            runCatching {
                if (player.isPlaying) {
                    player.pause()
                }
                player.volume = vol
            }
        }
    }

    override fun togglePlayPause(caller: String) {
        if (userWantsPlaying || _state.value.status == PlaybackStatus.PLAYING) {
            pause(caller)
        } else {
            play(caller)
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
        val wasPaused = !userWantsPlaying || _state.value.status == PlaybackStatus.PAUSED
        val duration = _state.value.durationMs.takeIf { it > 0L }
            ?: runCatching { player.length }.getOrDefault(0L)

        val now = SystemClock.elapsedRealtime()
        if (!hasUnsettledSeek) {
            preSeekSafePositionMs = lastValidPlaybackPosMs.coerceAtLeast(0L)
        }
        hasUnsettledSeek = true
        lastExecutedSeekElapsedMs = now
        lastExecutedSeekTargetMs = targetMs
        lastExecutedSeekDurationMs = duration
        lastTimeAdvanceElapsedMs = now
        lastFrameRenderedElapsedMs = now
        snapshotFrameCounters(player)

        _state.update { current ->
            current.copy(
                positionMs = targetMs,
                bufferingPercent = 100f,
                status = if (wasPaused) PlaybackStatus.PAUSED else current.status
            )
        }
        if (wasPaused && _frozenFrameOverlay.value != null) {
            if (isCurrentMediaPrivate) {
                clearPrivateSnapshots("PausedSeekPrivate")
            } else {
                // Remove stale pre-seek frozen frame so paused seek doesn't appear stuck on old frame
                _frozenFrameOverlay.value = null
            }
        }

        engineScope.launch(vlcDispatcher) {
            if (isReleased.get() || mediaPlayer !== player) return@launch
            runCatching {
                val result = player.setTime(targetMs, fastSeek)
                if (result < 0L && duration > 0L) {
                    val fraction = (targetMs.toDouble() / duration.toDouble()).coerceIn(0.0, 1.0).toFloat()
                    player.setPosition(fraction, fastSeek)
                }
            }.onFailure { err ->
                PlaybackDiagnosticLog.record("SEEK", "Exception executing seek: ${err.message}")
            }
        }
    }

    private fun startSeekingIndicatorSafetyTimeout() {
        seekingIndicatorSafetyJob?.cancel()
        seekingIndicatorSafetyJob = engineScope.launch {
            delay(SEEKING_SPINNER_SAFETY_MS)
            if (_state.value.isSeeking && !seekController.hasQueuedSeek) {
                hasUnsettledSeek = false
                _state.update { it.copy(isSeeking = false) }
            }
        }
    }

    private fun readDisplayedPicturesFromPlayer(player: MediaPlayer): Int {
        val media = runCatching { player.media }.getOrNull() ?: return 0
        return try {
            runCatching { media.stats?.displayedPictures }.getOrNull() ?: 0
        } finally {
            runCatching { media.release() }
        }
    }

    private fun snapshotFrameCounters(player: MediaPlayer) {
        lastDisplayedPictures = readDisplayedPicturesFromPlayer(player)
        lastObservedTextureFrameCounter = textureFrameCounter
    }

    private fun hasVideoFrameAdvanced(player: MediaPlayer): Boolean {
        if (useTextureViewMode && textureFrameCounter > lastObservedTextureFrameCounter) {
            lastObservedTextureFrameCounter = textureFrameCounter
            return true
        }
        val displayed = readDisplayedPicturesFromPlayer(player)
        if (displayed > lastDisplayedPictures) {
            lastDisplayedPictures = displayed
            return true
        }
        return false
    }

    private fun scheduleOverlaySafetyClear(reason: String) {
        overlaySafetyClearJob?.cancel()
        overlaySafetyClearJob = engineScope.launch {
            delay(OVERLAY_PLAY_SAFETY_CLEAR_MS)
            if (userWantsPlaying && _frozenFrameOverlay.value != null && _state.value.hasVideoOut) {
                _frozenFrameOverlay.value = null
                PlaybackDiagnosticLog.record("SURFACE", "Cleared frozen overlay via safety guard [$reason]")
            }
        }
    }

    private fun onNewVideoFrameConfirmed() {
        hasRenderedFrameSinceAttach = true
        val now = SystemClock.elapsedRealtime()
        lastFrameRenderedElapsedMs = now
        if (watchdogRecoveryStage > 0) {
            watchdogRecoveryStage = 0
        }
        if (!hasLoggedOpenFirstFrame && lastOpenElapsedMs > 0L) {
            hasLoggedOpenFirstFrame = true
            PlaybackDiagnosticLog.record(
                "PERF",
                "open -> first displayed frame in ${(now - lastOpenElapsedMs).coerceAtLeast(0L)}ms (dec=${_state.value.decoderMode.label}, displayed=$lastDisplayedPictures, tex=$textureFrameCounter)"
            )
        }
        if (awaitingFirstFrameAfterReturn && foregroundResumeReadyElapsedMs > 0L) {
            awaitingFirstFrameAfterReturn = false
            val latencyMs = (now - foregroundResumeReadyElapsedMs).coerceAtLeast(0L)
            PlaybackDiagnosticLog.record(
                "PERF",
                "First displayed frame after onStart/unlock in ${latencyMs}ms (displayed=$lastDisplayedPictures, texFrames=$textureFrameCounter)"
            )
        }
        if (_frozenFrameOverlay.value != null) {
            _frozenFrameOverlay.value = null
        }
        if (!_state.value.hasVideoOut) {
            _state.update { it.copy(hasVideoOut = true) }
        }
    }

    private fun startPostPlayTelemetryJob(trigger: String) {
        postPlayTelemetryJob?.cancel()
        val startMs = SystemClock.elapsedRealtime()
        postPlayTelemetryJob = engineScope.launch {
            for (step in 1..20) {
                delay(500L)
                val player = mediaPlayer ?: break
                if (isReleased.get() || !userWantsPlaying || !isForegroundActive) break
                val wallDelta = SystemClock.elapsedRealtime() - startMs
                val displayed = readDisplayedPicturesFromPlayer(player)
                val pos = runCatching { player.time }.getOrDefault(-1L)
                PlaybackDiagnosticLog.record(
                    "TELEM",
                    "[$trigger] +${wallDelta}ms dec=${_state.value.decoderMode.label} status=${_state.value.status} displayed=$displayed tex=$textureFrameCounter pos=${pos}ms"
                )
            }
        }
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
                val tickNow = SystemClock.elapsedRealtime()

                // Ignore watchdog completely during background/surfaceDestroyed/keyguard/PiP/first 1.5s after onStart.
                if (!isForegroundActive || isKeyguardBlocked || !isSurfaceCreated) continue
                if (waitingForRecreatedLayout || !userWantsPlaying) continue
                if (tickNow - lastOnStartElapsedMs < RETURN_GRACE_WINDOW_MS) continue
                if (tickNow < pipTransitionUntilElapsedMs) continue

                val snap = _state.value
                val player = mediaPlayer ?: continue
                if (snap.isAudioOnlyMode || currentMimeType?.startsWith("audio/") == true) continue
                if (snap.status != PlaybackStatus.PLAYING) continue
                if (seekController.hasQueuedSeek || snap.isSeeking) continue

                if (hasVideoFrameAdvanced(player)) {
                    onNewVideoFrameConfirmed()
                }

                val noFrameRendered = tickNow - lastFrameRenderedElapsedMs >= FRAME_STALL_TIMEOUT_MS
                val timeFrozen = tickNow - lastTimeAdvanceElapsedMs >= TIME_STALL_TIMEOUT_MS
                val voutDetachedUnexpectedly = !runCatching { player.vlcVout.areViewsAttached() }.getOrDefault(false)

                if (!noFrameRendered && !timeFrozen && !voutDetachedUnexpectedly) continue

                if (watchdogRecoveryStage == 0) {
                    val liveTime = runCatching { player.time }.getOrDefault(-1L)
                    preStallPositionMs = maxOf(lastValidPlaybackPosMs, lastKnownPositionMs, liveTime).coerceAtLeast(0L)
                }

                val reason = when {
                    voutDetachedUnexpectedly -> "vout detached while PLAYING"
                    noFrameRendered -> "displayedPictures stalled >= ${FRAME_STALL_TIMEOUT_MS}ms (displayed=$lastDisplayedPictures, texFrames=$textureFrameCounter)"
                    else -> "position stalled >= ${TIME_STALL_TIMEOUT_MS}ms at ${preStallPositionMs}ms"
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
        if (!isForegroundActive || isKeyguardBlocked || !isSurfaceCreated || !userWantsPlaying) return
        val stage = watchdogRecoveryStage
        val st = _state.value
        val curDecoder = st.decoderMode
        val layout = registeredLayoutRef?.get() ?: attachedLayoutRef?.get()
        val restorePos = preStallPositionMs.coerceAtLeast(lastValidPlaybackPosMs)
        val codecDetails =
            "codec=${st.videoCodec ?: "?"} profile=${st.videoProfile ?: "n/a"} bits=${st.videoBitDepth ?: "n/a"} res=${st.videoWidth}x${st.videoHeight} fps=${st.frameRateFps ?: 0f} dec=${curDecoder.label} restorePos=${restorePos}ms"

        when {
            stage == 0 -> {
                watchdogRecoveryStage = 1
                PlaybackDiagnosticLog.record("WATCHDOG", "Step 1 [Re-attach Vout] reason=$reason ($codecDetails)")
                withContext(Dispatchers.Main.immediate) {
                    if (layout != null && canAttachToSurface(layout) && mediaPlayer === player) {
                        attachLayoutInternal(player, layout, forceReattach = true)
                    }
                }
            }

            stage == 1 -> {
                watchdogRecoveryStage = 2
                PlaybackDiagnosticLog.record(
                    "WATCHDOG",
                    "Step 2 [Seek nudge] at ${restorePos}ms reason=$reason ($codecDetails)"
                )
                val dur = st.durationMs
                val nudgeMs = if (dur > 0L) {
                    seekController.clampWithDuration(restorePos + 50L, dur)
                } else {
                    restorePos + 50L
                }
                withContext(vlcDispatcher) {
                    if (!isReleased.get() && mediaPlayer === player && userWantsPlaying) {
                        runCatching {
                            player.setTime(nudgeMs, true)
                            player.play()
                        }
                    }
                }
            }

            stage == 2 && curDecoder == DecoderMode.HW -> {
                watchdogRecoveryStage = 3
                val uriStr = activeUri.toString()
                forcedHwCompatUris.add(uriStr)
                forcedSwUris.remove(uriStr)
                _perFileDecoderOverrideEvents.tryEmit(uriStr to DecoderMode.HW_COMPAT)
                PlaybackDiagnosticLog.record(
                    "WATCHDOG",
                    "Step 3 [HW compatibility (direct rendering off)] restorePos=${restorePos}ms reason=$reason ($codecDetails)"
                )
                reopenSilentlyAtLastKnownPosition(
                    activeUri = activeUri,
                    overrideStartPositionMs = restorePos,
                    autoPlay = userWantsPlaying,
                    decoderModeOverride = DecoderMode.HW_COMPAT,
                    caller = "WatchdogHwCompatFallback"
                )
            }

            curDecoder != DecoderMode.SW -> {
                watchdogRecoveryStage = 4
                val uriStr = activeUri.toString()
                forcedSwUris.add(uriStr)
                forcedHwCompatUris.remove(uriStr)
                _perFileDecoderOverrideEvents.tryEmit(uriStr to DecoderMode.SW)
                PlaybackDiagnosticLog.record(
                    "WATCHDOG",
                    "Step 4 [Per-file SW decoder fallback] restorePos=${restorePos}ms reason=$reason ($codecDetails)"
                )
                if (isHeavyFourKOrTenBitVideo(st)) {
                    _notices.tryEmit(HEAVY_SW_STUTTER_NOTICE)
                }
                reopenSilentlyAtLastKnownPosition(
                    activeUri = activeUri,
                    overrideStartPositionMs = restorePos,
                    autoPlay = userWantsPlaying,
                    decoderModeOverride = DecoderMode.SW,
                    caller = "WatchdogSwFallback"
                )
            }

            else -> {
                PlaybackDiagnosticLog.record("WATCHDOG", "Step 5 [Terminal failure in SW mode] reason=$reason ($codecDetails)")
                userWantsPlaying = false
                stopContinuousWatchdog()
                _state.update {
                    it.copy(
                        status = PlaybackStatus.ERROR,
                        userWantsPlaying = false,
                        error = PlaybackError.DecoderFailure(
                            "Playback stalled even in software decoder mode. Try Retry or skip to the next video."
                        )
                    )
                }
            }
        }
    }

    private fun isHeavyFourKOrTenBitVideo(st: PlaybackEngineState): Boolean {
        val is4k = maxOf(st.videoWidth, st.videoHeight) >= 2000
        val codecLower = st.videoCodec.orEmpty().lowercase(Locale.US)
        val isHevc = codecLower.contains("hevc") || codecLower.contains("h265") ||
            codecLower.contains("hvc1") || codecLower.contains("hev1")
        val isTenBit = st.videoBitDepth?.contains("10") == true ||
            st.videoProfile?.contains("10") == true
        return is4k || isHevc || isTenBit
    }

    private fun resolvePerFileOrActiveDecoderMode(uri: Uri): DecoderMode {
        val uriStr = uri.toString()
        return when {
            uriStr in forcedSwUris -> DecoderMode.SW
            uriStr in forcedHwCompatUris -> DecoderMode.HW_COMPAT
            else -> _state.value.decoderMode
        }
    }

    override suspend fun retryWithSoftwareDecoder() {
        switchDecoderModeAndReopen(mode = DecoderMode.SW, caller = "UserRetrySwDecoder")
    }

    override suspend fun switchDecoderAndReopen(forceSoftwareDecoder: Boolean, caller: String) {
        switchDecoderModeAndReopen(
            mode = if (forceSoftwareDecoder) DecoderMode.SW else DecoderMode.HW,
            caller = caller
        )
    }

    override suspend fun switchDecoderModeAndReopen(mode: DecoderMode, caller: String) {
        val activeUri = currentUri ?: return
        val uriStr = activeUri.toString()
        forcedSwUris.remove(uriStr)
        forcedHwCompatUris.remove(uriStr)
        val savedOverride: DecoderMode? = when (mode) {
            DecoderMode.SW -> {
                forcedSwUris.add(uriStr)
                DecoderMode.SW
            }
            DecoderMode.HW_COMPAT -> {
                forcedHwCompatUris.add(uriStr)
                DecoderMode.HW_COMPAT
            }
            DecoderMode.HW -> null
        }
        _perFileDecoderOverrideEvents.tryEmit(uriStr to savedOverride)
        val targetPos = maxOf(lastValidPlaybackPosMs, lastKnownPositionMs, _state.value.positionMs)
        PlaybackDiagnosticLog.record(
            "DECODER",
            "User decoder switch (caller=$caller) -> ${mode.label} for ${activeUri.lastPathSegment ?: activeUri} at ${targetPos}ms"
        )
        watchdogRecoveryStage = 0
        if (mode == DecoderMode.SW && isHeavyFourKOrTenBitVideo(_state.value)) {
            _notices.tryEmit(HEAVY_SW_STUTTER_NOTICE)
        } else {
            _notices.tryEmit(
                when (mode) {
                    DecoderMode.HW -> "Switched to standard Hardware Decoder"
                    DecoderMode.HW_COMPAT -> "Switched to HW (compatibility)"
                    DecoderMode.SW -> "Switched this video to Software Decoder"
                }
            )
        }
        reopenSilentlyAtLastKnownPosition(
            activeUri = activeUri,
            overrideStartPositionMs = targetPos,
            autoPlay = userWantsPlaying,
            decoderModeOverride = mode,
            caller = caller
        )
    }

    override fun setPerFileDecoderOverrides(swUris: Set<String>, hwCompatUris: Set<String>) {
        forcedSwUris.clear()
        forcedSwUris.addAll(swUris)
        forcedHwCompatUris.clear()
        forcedHwCompatUris.addAll(hwCompatUris)
        val cur = currentUri?.toString()
        if (cur != null) {
            _state.update {
                it.copy(perFileDecoderOverride = cur in forcedSwUris || cur in forcedHwCompatUris)
            }
        }
    }

    override fun setForcedSoftwareDecoderUris(uris: Set<String>) {
        forcedSwUris.clear()
        forcedSwUris.addAll(uris)
    }

    override fun setUseTextureView(useTextureView: Boolean) {
        if (useTextureViewMode == useTextureView) return
        useTextureViewMode = useTextureView
        PlaybackDiagnosticLog.record("SURFACE", "Debug surface mode toggled to ${surfaceModeLabel()} -> recreating VLCVideoLayout")
        waitingForRecreatedLayout = currentUri != null && isForegroundActive
        isSurfaceCreated = false
        if (!isCurrentMediaPrivate) {
            captureFrameSnapshot("SurfaceModeSwitch", allowThumbnailFallback = true)
        }
        detachVoutInternal("surface_mode_switch")
        _state.update { it.copy(surfaceLayoutNonce = it.surfaceLayoutNonce + 1, hasVideoOut = false) }
    }

    override fun setResumeAfterReturnEnabled(enabled: Boolean) {
        resumeAfterReturnEnabled = enabled
    }

    override fun onPipTransition(enteringPip: Boolean) {
        pipTransitionUntilElapsedMs = SystemClock.elapsedRealtime() + PIP_TRANSITION_GRACE_MS
        if (enteringPip && !isCurrentMediaPrivate) {
            captureFrameSnapshot("EnterPiP", allowThumbnailFallback = false)
        }
        PlaybackDiagnosticLog.record("PIP", "onPipTransition(entering=$enteringPip, wantsPlay=$userWantsPlaying)")
    }

    override fun clearFrozenFrameOverlay(reason: String) {
        clearPrivateSnapshots(reason)
    }

    private fun clearPrivateSnapshots(reason: String) {
        pausedSeekThumbJob?.cancel()
        pausedSeekThumbJob = null
        lastCapturedFrameUri = null
        lastCapturedFramePosMs = -1L
        lastCapturedFrameBitmap = null
        if (_frozenFrameOverlay.value != null) {
            _frozenFrameOverlay.value = null
            PlaybackDiagnosticLog.record("PRIVACY", "Cleared frozen frame & cached snapshot [$reason]")
        }
    }

    override fun captureFrameSnapshot(reason: String, allowThumbnailFallback: Boolean) {
        if (isCurrentMediaPrivate) {
            clearPrivateSnapshots("BlockedCapture:$reason")
            return
        }
        val activeUri = currentUri ?: return
        if (_state.value.isAudioOnlyMode || currentMimeType?.startsWith("audio/") == true) return
        val layout = attachedLayoutRef?.get() ?: registeredLayoutRef?.get()
        val posNow = lastKnownPositionMs.coerceAtLeast(0L)

        if (layout != null) {
            val textureView = findTextureView(layout)
            val surfaceView = findSurfaceView(layout)

            if (useTextureViewMode && textureView != null && textureView.isAvailable &&
                textureView.width > 0 && textureView.height > 0
            ) {
                val (capW, capH) = computeScaledCaptureSize(textureView.width, textureView.height)
                val bmp = runCatching { textureView.getBitmap(capW, capH) }.getOrNull()
                if (bmp != null) {
                    recordCapturedBitmap(activeUri, posNow, bmp, reason, applyOverlay = true)
                    return
                }
            }

            if (!useTextureViewMode && surfaceView != null &&
                surfaceView.width > 0 && surfaceView.height > 0 &&
                surfaceView.holder.surface.isValid
            ) {
                val (capW, capH) = computeScaledCaptureSize(surfaceView.width, surfaceView.height)
                val bmp = runCatching {
                    Bitmap.createBitmap(capW, capH, Bitmap.Config.ARGB_8888)
                }.getOrNull()
                if (bmp != null) {
                    val requestedOk = runCatching {
                        PixelCopy.request(
                            surfaceView,
                            bmp,
                            { result ->
                                if (isCurrentMediaPrivate) {
                                    bmp.recycle()
                                    return@request
                                }
                                if (result == PixelCopy.SUCCESS) {
                                    recordCapturedBitmap(
                                        activeUri,
                                        posNow,
                                        bmp,
                                        "$reason:PixelCopy",
                                        applyOverlay = !isForegroundActive || !userWantsPlaying
                                    )
                                } else if (allowThumbnailFallback) {
                                    loadThumbnailFallbackAsync(activeUri, currentDirectFilePath, posNow, "$reason:Fallback")
                                }
                            },
                            mainHandler
                        )
                        true
                    }.getOrDefault(false)
                    if (requestedOk) return
                }
            }
        }

        val cached = lastCapturedFrameBitmap
        if (cached != null && lastCapturedFrameUri == activeUri &&
            kotlin.math.abs(lastCapturedFramePosMs - posNow) <= 2_500L
        ) {
            _frozenFrameOverlay.value = cached
            PlaybackDiagnosticLog.record("SURFACE", "Reused cached frozen frame [$reason] at ${posNow}ms")
        } else if (allowThumbnailFallback) {
            loadThumbnailFallbackAsync(activeUri, currentDirectFilePath, posNow, reason)
        }
    }

    private fun recordCapturedBitmap(
        uri: Uri,
        posMs: Long,
        bitmap: Bitmap,
        reason: String,
        applyOverlay: Boolean
    ) {
        if (currentUri != uri || isCurrentMediaPrivate) return
        lastCapturedFrameUri = uri
        lastCapturedFramePosMs = posMs
        lastCapturedFrameBitmap = bitmap
        if (applyOverlay) {
            _frozenFrameOverlay.value = bitmap
        }
        PlaybackDiagnosticLog.record("SURFACE", "Captured frame [$reason] ${bitmap.width}x${bitmap.height} at ${posMs}ms")
    }

    private fun loadThumbnailFallbackAsync(
        uri: Uri,
        directFilePath: String?,
        positionMs: Long,
        reason: String
    ) {
        if (isCurrentMediaPrivate) return
        pausedSeekThumbJob?.cancel()
        pausedSeekThumbJob = engineScope.launch(Dispatchers.IO) {
            val thumb = extractVideoFrameBitmap(uri, directFilePath, positionMs) ?: return@launch
            withContext(Dispatchers.Main.immediate) {
                if (!isReleased.get() && currentUri == uri && !isCurrentMediaPrivate) {
                    val shouldApply = !userWantsPlaying || !hasRenderedFrameSinceAttach || !isForegroundActive
                    recordCapturedBitmap(uri, positionMs, thumb, "$reason:Retriever", applyOverlay = shouldApply)
                }
            }
        }
    }

    private fun extractVideoFrameBitmap(uri: Uri, directFilePath: String?, positionMs: Long): Bitmap? {
        if (isCurrentMediaPrivate) return null
        val retriever = MediaMetadataRetriever()
        return try {
            val path = directFilePath?.takeIf { it.isNotBlank() && File(it).canRead() }
            if (path != null) {
                retriever.setDataSource(path)
            } else {
                retriever.setDataSource(appContext, uri)
            }
            val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
            val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            val (tw, th) = computeScaledCaptureSize(raw.width, raw.height)
            if (tw < raw.width || th < raw.height) {
                Bitmap.createScaledBitmap(raw, tw, th, true)
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun computeScaledCaptureSize(width: Int, height: Int): Pair<Int, Int> {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val maxSide = maxOf(w, h)
        if (maxSide <= MAX_SNAPSHOT_DIMENSION_PX) return w to h
        val num = MAX_SNAPSHOT_DIMENSION_PX.toLong()
        val den = maxSide.toLong()
        return ((w.toLong() * num) / den).toInt().coerceAtLeast(1) to
            ((h.toLong() * num) / den).toInt().coerceAtLeast(1)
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
            tryAttachOnReadyAndSync("registerLayoutReady")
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
            "surfaceCreated (${surfaceModeLabel()}, surface=${width}x${height}, layout=${videoLayout.width}x${videoLayout.height}, fg=$isForegroundActive, kg=$isKeyguardBlocked, wantsPlay=$userWantsPlaying)"
        )
        val effectiveW = videoLayout.width.takeIf { it > 0 } ?: width
        val effectiveH = videoLayout.height.takeIf { it > 0 } ?: height
        if (effectiveW > 0 && effectiveH > 0) {
            layoutWidth = effectiveW
            layoutHeight = effectiveH
            tryAttachOnReadyAndSync(reason = "surfaceCreated")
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
            tryAttachOnReadyAndSync(reason = "surfaceChanged:$source")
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
        stopContinuousWatchdog()
        postPlayTelemetryJob?.cancel()
        postPlayTelemetryJob = null
        _state.update { it.copy(hasVideoOut = false) }
        if (attachedLayoutRef?.get() === videoLayout ||
            runCatching { mediaPlayer?.vlcVout?.areViewsAttached() == true }.getOrDefault(false)
        ) {
            detachVoutInternal("surfaceDestroyed")
        }
    }

    override fun onTextureFrameRendered() {
        textureFrameCounter++
        onNewVideoFrameConfirmed()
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
        isForegroundActive = false
        awaitingFirstFrameAfterReturn = false
        awaitingPausedReturnAttachLog = false
        lastKnownPositionMs = snap.positionMs.coerceAtLeast(lastKnownPositionMs)

        PlaybackDiagnosticLog.record(
            "LIFECYCLE",
            "ON_STOP pos=${lastKnownPositionMs}ms userWantsPlaying=$userWantsPlaying keepAudio=$keepAudioInBackground private=$isCurrentMediaPrivate"
        )

        stopContinuousWatchdog()
        postPlayTelemetryJob?.cancel()
        postPlayTelemetryJob = null
        overlaySafetyClearJob?.cancel()
        overlaySafetyClearJob = null
        pauseAfterFirstVout = false

        if (isCurrentMediaPrivate) {
            clearPrivateSnapshots("BackgroundedPrivate")
        }

        if (!keepAudioInBackground) {
            if (!isCurrentMediaPrivate) {
                captureFrameSnapshot("ON_STOP", allowThumbnailFallback = true)
            }
            pauseInternal(caller = "LifecycleOnStop", updateUserIntent = false)
        }

        detachVoutInternal("ON_STOP")
    }

    override suspend fun onForegroundResume(isKeyguardLocked: Boolean): Boolean {
        val now = SystemClock.elapsedRealtime()
        isForegroundActive = true
        isKeyguardBlocked = isKeyguardLocked
        lastResumeTimestampMs = now
        lastOnStartElapsedMs = now
        hasAttemptedPostResumeRecovery = false

        if (isCurrentMediaPrivate) {
            clearPrivateSnapshots("ForegroundPrivate")
        } else if (_frozenFrameOverlay.value == null && lastCapturedFrameUri == currentUri && lastCapturedFrameBitmap != null) {
            _frozenFrameOverlay.value = lastCapturedFrameBitmap
            PlaybackDiagnosticLog.record("PERF", "Frozen frame overlay shown immediately on ON_START (0ms)")
        }

        val player = mediaPlayer
        val activeUri = currentUri ?: return false

        if (!isKeyguardLocked) {
            foregroundResumeReadyElapsedMs = now
            if (userWantsPlaying && !resumeAfterReturnEnabled) {
                userWantsPlaying = false
                _state.update { it.copy(userWantsPlaying = false) }
            }
            awaitingFirstFrameAfterReturn = userWantsPlaying
            awaitingPausedReturnAttachLog = !userWantsPlaying
        } else {
            awaitingFirstFrameAfterReturn = false
            awaitingPausedReturnAttachLog = false
        }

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
            "ON_START keyguard=$isKeyguardLocked surfaceReady=$isSurfaceCreated size=${layoutWidth}x${layoutHeight} reopen=$playerNeedsReopen userWantsPlaying=$userWantsPlaying settingAutoResume=$resumeAfterReturnEnabled pos=${lastKnownPositionMs}ms"
        )

        if (isKeyguardLocked) {
            return false
        }

        if (playerNeedsReopen) {
            hasAttemptedPostResumeRecovery = true
            reopenSilentlyAtLastKnownPosition(
                activeUri = activeUri,
                autoPlay = userWantsPlaying,
                decoderModeOverride = resolvePerFileOrActiveDecoderMode(activeUri),
                caller = "ForegroundReopen"
            )
            return true
        }

        withContext(Dispatchers.Main.immediate) {
            tryAttachOnReadyAndSync(reason = "ON_START")
        }
        return false
    }

    override fun onKeyguardUnlocked() {
        if (!isKeyguardBlocked) return
        val now = SystemClock.elapsedRealtime()
        isKeyguardBlocked = false
        lastOnStartElapsedMs = now
        foregroundResumeReadyElapsedMs = now

        if (userWantsPlaying && !resumeAfterReturnEnabled) {
            userWantsPlaying = false
            _state.update { it.copy(userWantsPlaying = false) }
        }
        awaitingFirstFrameAfterReturn = userWantsPlaying
        awaitingPausedReturnAttachLog = !userWantsPlaying

        PlaybackDiagnosticLog.record(
            "LIFECYCLE",
            "Keyguard unlocked (surfaceReady=$isSurfaceCreated, size=${layoutWidth}x${layoutHeight}, userWantsPlaying=$userWantsPlaying, settingAutoResume=$resumeAfterReturnEnabled)"
        )

        val activeUri = currentUri ?: return
        val player = mediaPlayer
        if (player == null || !runCatching { player.hasMedia() }.getOrDefault(false) || needsSilentRecovery) {
            engineScope.launch {
                reopenSilentlyAtLastKnownPosition(
                    activeUri = activeUri,
                    autoPlay = userWantsPlaying,
                    decoderModeOverride = resolvePerFileOrActiveDecoderMode(activeUri),
                    caller = "KeyguardUnlockReopen"
                )
            }
            return
        }

        tryAttachOnReadyAndSync(reason = "keyguardUnlock")
    }

    private fun tryAttachOnReadyAndSync(reason: String) {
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

        if (awaitingPausedReturnAttachLog && !userWantsPlaying && foregroundResumeReadyElapsedMs > 0L) {
            awaitingPausedReturnAttachLog = false
            val readyLatency = (SystemClock.elapsedRealtime() - foregroundResumeReadyElapsedMs).coerceAtLeast(0L)
            PlaybackDiagnosticLog.record(
                "PERF",
                "First displayed frame (paused return ready) after onStart/unlock in ${readyLatency}ms (overlay=${_frozenFrameOverlay.value != null})"
            )
        }

        if (userWantsPlaying && !runCatching { player.isPlaying }.getOrDefault(false)) {
            play(caller = "Attach:$reason")
        } else if (userWantsPlaying) {
            scheduleOverlaySafetyClear("AttachAlreadyPlaying:$reason")
            startContinuousWatchdog()
            startPostPlayTelemetryJob("Attach:$reason")
        }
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
        decoderModeOverride: DecoderMode = resolvePerFileOrActiveDecoderMode(activeUri),
        overrideStartPositionMs: Long? = null,
        caller: String
    ) {
        val snap = _state.value
        val restorePos = (overrideStartPositionMs ?: lastValidPlaybackPosMs.takeIf { it > 0L } ?: snap.positionMs)
            .coerceAtLeast(0L)
        mediaOpMutex.withLock {
            openInternalLocked(
                uri = activeUri,
                mimeType = currentMimeType,
                knownDurationMs = snap.durationMs.takeIf { it > 0L } ?: pendingFallbackDurationMs,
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
                decoderMode = decoderModeOverride,
                isPrivate = isCurrentMediaPrivate,
                autoPlay = autoPlay,
                reattachExternalSubtitles = true,
                isNewMedia = false,
                caller = caller
            )
        }
    }

    override fun setSpeed(speed: Float) {
        val normalized = normalizeSpeed(speed)
        _state.update { it.copy(speed = normalized) }
        val player = mediaPlayer ?: return
        engineScope.launch(vlcDispatcher) {
            if (!isReleased.get() && mediaPlayer === player) {
                runCatching { player.rate = normalized }
            }
        }
    }

    override fun setSoftwareVolumeBoost(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        _state.update { it.copy(softwareVolumePercent = clamped, isMuted = false) }
        applyEffectiveVolumeAsync()
    }

    override fun setMuted(muted: Boolean) {
        _state.update { it.copy(isMuted = muted) }
        applyEffectiveVolumeAsync()
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    override fun setAudioFadeFraction(fraction: Float) {
        audioFadeFraction = fraction.coerceIn(0f, 1f)
        applyEffectiveVolumeAsync()
    }

    private fun computeEffectiveVolumePercent(snap: PlaybackEngineState): Int {
        return if (snap.isMuted) {
            0
        } else {
            (snap.softwareVolumePercent * audioFadeFraction).roundToInt().coerceIn(0, 200)
        }
    }

    private fun applyEffectiveVolumeAsync() {
        val player = mediaPlayer ?: return
        val vol = computeEffectiveVolumePercent(_state.value)
        engineScope.launch(vlcDispatcher) {
            if (!isReleased.get() && mediaPlayer === player) {
                runCatching { player.volume = vol }
            }
        }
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
                autoPlay = userWantsPlaying,
                decoderModeOverride = _state.value.decoderMode,
                caller = "PictureFilterReload"
            )
        }
    }

    override fun setSoundSettings(settings: SoundSettings) {
        val prevChannel = _state.value.soundSettings.channelMode
        _state.update { it.copy(soundSettings = settings) }
        mediaPlayer?.let { player ->
            engineScope.launch(vlcDispatcher) {
                if (!isReleased.get() && mediaPlayer === player) {
                    runCatching { applyEqualizer(player, settings) }
                }
            }
        }
        if (prevChannel != settings.channelMode && currentUri != null) {
            val activeUri = currentUri ?: return
            filterReloadJob?.cancel()
            filterReloadJob = engineScope.launch {
                reopenSilentlyAtLastKnownPosition(
                    activeUri = activeUri,
                    autoPlay = userWantsPlaying,
                    decoderModeOverride = _state.value.decoderMode,
                    caller = "AudioChannelReload"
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
        val restorePos = lastValidPlaybackPosMs.takeIf { it > 0L } ?: snap.positionMs

        mediaOpMutex.withLock {
            openInternalLocked(
                uri = activeUri,
                mimeType = currentMimeType,
                knownDurationMs = snap.durationMs.takeIf { it > 0L } ?: pendingFallbackDurationMs,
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
                decoderMode = snap.decoderMode,
                isPrivate = isCurrentMediaPrivate,
                autoPlay = userWantsPlaying,
                reattachExternalSubtitles = true,
                isNewMedia = false,
                caller = "SubtitleStyleReload"
            )
        }
    }

    override fun selectAudioTrack(trackId: Int) {
        val player = mediaPlayer ?: return
        engineScope.launch(vlcDispatcher) {
            if (!isReleased.get() && mediaPlayer === player) {
                runCatching { player.audioTrack = trackId }
                withContext(Dispatchers.Main.immediate) { refreshTracks(player) }
            }
        }
    }

    override fun selectSubtitleTrack(trackId: Int) {
        val player = mediaPlayer ?: return
        engineScope.launch(vlcDispatcher) {
            if (!isReleased.get() && mediaPlayer === player) {
                runCatching { player.spuTrack = trackId }
                withContext(Dispatchers.Main.immediate) { refreshTracks(player) }
            }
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

        val added = withContext(vlcDispatcher) {
            runCatching {
                player.addSlave(IMedia.Slave.Type.Subtitle, stagedUri, true)
            }.getOrDefault(false)
        }
        if (added) {
            withContext(Dispatchers.Main.immediate) { refreshTracks(player) }
        }
        return added
    }

    override fun setAudioDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-10_000L, 10_000L)
        _state.update { it.copy(audioDelayMs = clamped) }
        val player = mediaPlayer ?: return
        engineScope.launch(vlcDispatcher) {
            if (!isReleased.get() && mediaPlayer === player) {
                runCatching { player.setAudioDelay(clamped * 1_000L) }
            }
        }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-10_000L, 10_000L)
        _state.update { it.copy(subtitleDelayMs = clamped) }
        val player = mediaPlayer ?: return
        engineScope.launch(vlcDispatcher) {
            if (!isReleased.get() && mediaPlayer === player) {
                runCatching { player.setSpuDelay(clamped * 1_000L) }
            }
        }
    }

    override fun setAudioOnlyMode(enabled: Boolean) {
        _state.update { it.copy(isAudioOnlyMode = enabled) }
        if (enabled) {
            stopContinuousWatchdog()
        } else if (userWantsPlaying && _state.value.status == PlaybackStatus.PLAYING) {
            startContinuousWatchdog()
        }
        val player = mediaPlayer ?: return
        engineScope.launch(vlcDispatcher) {
            if (!isReleased.get() && mediaPlayer === player) {
                runCatching {
                    player.setVideoTrackEnabled(!enabled)
                    if (!enabled) {
                        if (player.videoTrack < 0) {
                            val firstVideoTrack = player.videoTracks?.firstOrNull { it.id >= 0 }
                            if (firstVideoTrack != null) {
                                player.videoTrack = firstVideoTrack.id
                            }
                        }
                    }
                }
                if (!enabled) {
                    withContext(Dispatchers.Main.immediate) {
                        syncSurfaceWindowAndAspect("restoreVideo")
                    }
                }
            }
        }
    }

    override suspend fun captureScreenshot(): Result<String> {
        if (isCurrentMediaPrivate) {
            return Result.failure(IllegalStateException("Screenshots are disabled inside Private Vault."))
        }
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
                    mainHandler
                )
            } catch (_: Exception) {
                bitmap.recycle()
                if (cont.isActive) cont.resume(null)
            }
        }

    override suspend fun stop(caller: String) {
        filterReloadJob?.cancel()
        filterReloadJob = null
        seekingIndicatorSafetyJob?.cancel()
        seekingIndicatorSafetyJob = null
        pausedSeekThumbJob?.cancel()
        pausedSeekThumbJob = null
        postPlayTelemetryJob?.cancel()
        postPlayTelemetryJob = null
        overlaySafetyClearJob?.cancel()
        overlaySafetyClearJob = null
        stopContinuousWatchdog()
        seekController.reset(0L)

        PlaybackDiagnosticLog.record("ENGINE", "stop(caller=$caller)")

        mediaOpMutex.withLock {
            userWantsPlaying = false
            isCurrentMediaPrivate = false
            currentUri = null
            currentMimeType = null
            currentDirectFilePath = null
            pendingFallbackDurationMs = 0L
            lastKnownPositionMs = 0L
            lastValidPlaybackPosMs = 0L
            preStallPositionMs = 0L
            needsSilentRecovery = false
            awaitingFirstFrameAfterReturn = false
            awaitingPausedReturnAttachLog = false
            pauseAfterFirstVout = false
            hasRenderedFrameSinceAttach = false
            hasUnsettledSeek = false
            lastExecutedSeekElapsedMs = 0L
            watchdogRecoveryStage = 0
            waitingForRecreatedLayout = false
            clearPrivateSnapshots("StopSession")
            externalSubtitleOriginUris.clear()

            withContext(vlcDispatcher) {
                mediaPlayer?.let { player ->
                    runCatching { player.stop() }
                }
            }
            withContext(Dispatchers.IO) {
                closeActivePfd()
                clearTempSubtitles()
            }
            _state.update {
                it.copy(
                    status = PlaybackStatus.IDLE,
                    positionMs = 0L,
                    durationMs = 0L,
                    bufferingPercent = 0f,
                    audioTracks = emptyList(),
                    selectedAudioTrackId = null,
                    subtitleTracks = emptyList(),
                    selectedSubtitleTrackId = null,
                    hasVideoOut = false,
                    videoWidth = 0,
                    videoHeight = 0,
                    containerFormat = null,
                    videoCodec = null,
                    videoProfile = null,
                    videoBitDepth = null,
                    audioCodec = null,
                    frameRateFps = null,
                    streamBitrateBps = null,
                    decoderMode = DecoderMode.HW,
                    isSoftwareDecoder = false,
                    decoderModeLabel = "HW",
                    perFileDecoderOverride = false,
                    isCurrentMediaPrivate = false,
                    isSeeking = false,
                    userWantsPlaying = false,
                    error = null
                )
            }
        }
    }

    override suspend fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        filterReloadJob?.cancel()
        filterReloadJob = null
        seekingIndicatorSafetyJob?.cancel()
        seekingIndicatorSafetyJob = null
        pausedSeekThumbJob?.cancel()
        pausedSeekThumbJob = null
        postPlayTelemetryJob?.cancel()
        postPlayTelemetryJob = null
        overlaySafetyClearJob?.cancel()
        overlaySafetyClearJob = null
        stopContinuousWatchdog()
        seekController.reset(0L)

        mediaOpMutex.withLock {
            val player = mediaPlayer
            val vlc = libVlc
            mediaPlayer = null
            libVlc = null
            attachedLayoutRef = null
            registeredLayoutRef = null
            _frozenFrameOverlay.value = null

            withContext(Dispatchers.Main.immediate) {
                runCatching { player?.vlcVout?.removeCallback(voutCallback) }
                player?.setEventListener(null)
                runCatching { player?.detachViews() }
            }

            withContext(vlcDispatcher) {
                runCatching { player?.stop() }
                runCatching { player?.release() }
                runCatching { vlc?.release() }
            }
            withContext(Dispatchers.IO) {
                closeActivePfd()
                clearTempSubtitles()
            }
            engineScope.cancel()
            runCatching { vlcExecutor.shutdownNow() }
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
                        !userWantsPlaying && current.status == PlaybackStatus.PAUSED -> PlaybackStatus.PAUSED
                        pct < 100f && current.status == PlaybackStatus.OPENING -> PlaybackStatus.BUFFERING
                        pct >= 100f && current.status == PlaybackStatus.BUFFERING -> {
                            if (isPlaying && userWantsPlaying) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED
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
                val now = SystemClock.elapsedRealtime()
                if (!hasLoggedOpenPlaying && lastOpenElapsedMs > 0L) {
                    hasLoggedOpenPlaying = true
                    PlaybackDiagnosticLog.record(
                        "PERF",
                        "open -> Event.Playing in ${(now - lastOpenElapsedMs).coerceAtLeast(0L)}ms (dec=${_state.value.decoderMode.label})"
                    )
                }
                val playerLen = runCatching { player.length }.getOrDefault(0L)
                val resolvedLen = when {
                    playerLen > 0L -> playerLen
                    _state.value.durationMs > 0L -> _state.value.durationMs
                    else -> pendingFallbackDurationMs
                }
                val seekable = runCatching { player.isSeekable }.getOrDefault(false)
                val vTrackCount = runCatching { player.videoTracksCount }.getOrDefault(0)
                PlaybackDiagnosticLog.record(
                    "VLC",
                    "Event.Playing len=${resolvedLen}ms seekable=$seekable vTracks=$vTrackCount dec=${_state.value.decoderMode.label} wantsPlay=$userWantsPlaying"
                )

                if (!hasAppliedInitialRules) {
                    hasAppliedInitialRules = true
                    val aId = pendingInitialAudioTrackId
                    val targetSubId = pendingInitialSubtitleTrackId
                    val subsEnabled = pendingSubtitlesEnabled
                    val eqSettings = _state.value.soundSettings
                    engineScope.launch(vlcDispatcher) {
                        if (!isReleased.get() && mediaPlayer === player) {
                            aId?.let { runCatching { player.audioTrack = it } }
                            when {
                                !subsEnabled -> runCatching { player.spuTrack = -1 }
                                targetSubId != null -> runCatching { player.spuTrack = targetSubId }
                            }
                            runCatching { applyEqualizer(player, eqSettings) }
                        }
                    }
                }
                applyEffectiveVolumeAsync()
                refreshTracks(player)

                lastTimeAdvanceElapsedMs = now
                lastFrameRenderedElapsedMs = now
                snapshotFrameCounters(player)

                _state.update {
                    it.copy(
                        status = if (pauseAfterFirstVout && !userWantsPlaying) PlaybackStatus.PAUSED else PlaybackStatus.PLAYING,
                        durationMs = resolvedLen,
                        bufferingPercent = 100f,
                        isSeekable = seekable,
                        error = null
                    )
                }

                seekController.flushQueuedSeekIfReady()
                if (userWantsPlaying) {
                    scheduleOverlaySafetyClear("Event.Playing")
                    startContinuousWatchdog()
                }

                if (pauseAfterFirstVout && vTrackCount == 0) {
                    pauseAfterFirstVout = false
                    pauseInternal(caller = "AudioInitialPaused", updateUserIntent = false)
                }
            }

            MediaPlayer.Event.Paused -> {
                PlaybackDiagnosticLog.record("VLC", "Event.Paused pos=${lastKnownPositionMs}ms")
                postPlayTelemetryJob?.cancel()
                postPlayTelemetryJob = null
                stopContinuousWatchdog()
                _state.update { it.copy(status = PlaybackStatus.PAUSED, bufferingPercent = 100f) }
            }

            MediaPlayer.Event.Stopped -> {
                PlaybackDiagnosticLog.record("VLC", "Event.Stopped")
                postPlayTelemetryJob?.cancel()
                postPlayTelemetryJob = null
                stopContinuousWatchdog()
                seekController.markSeekSettled()
                _state.update { current ->
                    if (current.status == PlaybackStatus.ERROR) current.copy(isSeeking = false)
                    else current.copy(status = PlaybackStatus.IDLE, isSeeking = false)
                }
            }

            MediaPlayer.Event.EndReached -> {
                val now = SystemClock.elapsedRealtime()
                val sinceSeek = now - lastExecutedSeekElapsedMs
                val refDur = lastExecutedSeekDurationMs.takeIf { it > 0L } ?: _state.value.durationMs
                val distToEnd = refDur - lastExecutedSeekTargetMs
                val isFailedSeek = lastExecutedSeekElapsedMs > 0L &&
                    sinceSeek in 0L..FAILED_SEEK_END_WINDOW_MS &&
                    refDur > 0L &&
                    distToEnd > FAILED_SEEK_END_MARGIN_MS

                postPlayTelemetryJob?.cancel()
                postPlayTelemetryJob = null
                stopContinuousWatchdog()

                if (isFailedSeek && currentUri != null) {
                    val activeUri = currentUri!!
                    val safeRestorePos = preSeekSafePositionMs.coerceAtLeast(0L)
                    lastExecutedSeekElapsedMs = 0L
                    hasUnsettledSeek = false
                    seekController.reset(safeRestorePos)
                    lastKnownPositionMs = safeRestorePos
                    lastValidPlaybackPosMs = safeRestorePos
                    PlaybackDiagnosticLog.record(
                        "SEEK",
                        "FAILED SEEK: EndReached ${sinceSeek}ms after seek to ${lastExecutedSeekTargetMs}ms (dur=${refDur}ms) -> reopening at safePos=${safeRestorePos}ms"
                    )
                    _state.update { current ->
                        current.copy(positionMs = safeRestorePos, isSeeking = false)
                    }
                    _notices.tryEmit("This file looks incomplete or damaged and cannot seek that far")
                    engineScope.launch {
                        reopenSilentlyAtLastKnownPosition(
                            activeUri = activeUri,
                            overrideStartPositionMs = safeRestorePos,
                            autoPlay = userWantsPlaying,
                            decoderModeOverride = resolvePerFileOrActiveDecoderMode(activeUri),
                            caller = "FailedSeekRecover"
                        )
                    }
                    return
                }

                PlaybackDiagnosticLog.record("VLC", "Event.EndReached")
                userWantsPlaying = false
                hasUnsettledSeek = false
                lastExecutedSeekElapsedMs = 0L
                seekController.reset(0L)
                _state.update { current ->
                    current.copy(
                        status = PlaybackStatus.ENDED,
                        positionMs = current.durationMs,
                        userWantsPlaying = false,
                        isSeeking = false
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
                }
                if (hasUnsettledSeek) {
                    hasUnsettledSeek = false
                    seekController.markSeekSettled()
                }
                if (hasVideoFrameAdvanced(player)) {
                    onNewVideoFrameConfirmed()
                    if (pauseAfterFirstVout) {
                        pauseAfterFirstVout = false
                        pauseInternal(caller = "OpenPausedInitial", updateUserIntent = false)
                        applyEffectiveVolumeAsync()
                        return
                    }
                } else if (userWantsPlaying && _frozenFrameOverlay.value != null && _state.value.hasVideoOut) {
                    // Time advancing cleanly with active video output -> never let frozen overlay cover live playback.
                    _frozenFrameOverlay.value = null
                }

                lastKnownPositionMs = t
                lastValidPlaybackPosMs = t
                val isPlaying = runCatching { player.isPlaying }.getOrDefault(false)
                _state.update { current ->
                    val resolvedStatus = when {
                        !userWantsPlaying -> current.status
                        current.status == PlaybackStatus.BUFFERING && isPlaying -> PlaybackStatus.PLAYING
                        else -> current.status
                    }
                    current.copy(positionMs = t, status = resolvedStatus, isSeeking = false)
                }
            }

            MediaPlayer.Event.LengthChanged -> {
                val len = event.lengthChanged.coerceAtLeast(0L)
                if (len > 0L) {
                    _state.update { it.copy(durationMs = len) }
                    seekController.flushQueuedSeekIfReady()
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
                    "Event.Vout count=${event.voutCount} dec=${_state.value.decoderMode.label} size=${layoutWidth}x${layoutHeight}"
                )
                refreshTracks(player)
                if (hasVout) {
                    lastFrameRenderedElapsedMs = SystemClock.elapsedRealtime()
                    syncSurfaceWindowAndAspect("Event.Vout")
                    _state.update { it.copy(hasVideoOut = true) }
                    if (pauseAfterFirstVout && !userWantsPlaying) {
                        pauseAfterFirstVout = false
                        engineScope.launch {
                            delay(80L)
                            if (!isReleased.get() && mediaPlayer === player && !userWantsPlaying) {
                                pauseInternal(caller = "OpenPausedVout", updateUserIntent = false)
                                applyEffectiveVolumeAsync()
                                _frozenFrameOverlay.value = null
                            }
                        }
                    } else if (userWantsPlaying && _frozenFrameOverlay.value != null) {
                        scheduleOverlaySafetyClear("Event.Vout")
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
                    "Event.EncounteredError fg=$isForegroundActive dec=${_state.value.decoderMode.label}"
                )
                postPlayTelemetryJob?.cancel()
                postPlayTelemetryJob = null
                stopContinuousWatchdog()
                hasUnsettledSeek = false
                seekController.markSeekSettled()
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
                            autoPlay = userWantsPlaying,
                            decoderModeOverride = _state.value.decoderMode,
                            caller = "PostResumeErrorRecover"
                        )
                    }
                    return
                }

                if (_state.value.decoderMode == DecoderMode.HW && failingUri != null) {
                    val uriStr = failingUri.toString()
                    forcedHwCompatUris.add(uriStr)
                    _perFileDecoderOverrideEvents.tryEmit(uriStr to DecoderMode.HW_COMPAT)
                    PlaybackDiagnosticLog.record("DECODER", "Auto HW->HW(compat) fallback on EncounteredError")
                    engineScope.launch {
                        reopenSilentlyAtLastKnownPosition(
                            activeUri = failingUri,
                            autoPlay = userWantsPlaying,
                            decoderModeOverride = DecoderMode.HW_COMPAT,
                            caller = "ErrorHwCompatFallback"
                        )
                    }
                    return
                }

                if (_state.value.decoderMode != DecoderMode.SW && failingUri != null) {
                    val uriStr = failingUri.toString()
                    forcedSwUris.add(uriStr)
                    forcedHwCompatUris.remove(uriStr)
                    _perFileDecoderOverrideEvents.tryEmit(uriStr to DecoderMode.SW)
                    PlaybackDiagnosticLog.record("DECODER", "Auto -> SW fallback on EncounteredError")
                    if (isHeavyFourKOrTenBitVideo(_state.value)) {
                        _notices.tryEmit(HEAVY_SW_STUTTER_NOTICE)
                    }
                    engineScope.launch {
                        reopenSilentlyAtLastKnownPosition(
                            activeUri = failingUri,
                            autoPlay = userWantsPlaying,
                            decoderModeOverride = DecoderMode.SW,
                            caller = "ErrorSwFallback"
                        )
                    }
                    return
                }

                userWantsPlaying = false
                engineScope.launch {
                    if (!isForegroundActive) {
                        needsSilentRecovery = true
                        return@launch
                    }
                    val classifiedError = classifyPlaybackFailure(failingUri, mime)
                    _state.update {
                        it.copy(
                            status = PlaybackStatus.ERROR,
                            userWantsPlaying = false,
                            isSeeking = false,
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

        if (media != null) {
            try {
                if (!media.isReleased) {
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
            } finally {
                runCatching { media.release() }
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
        val (profileLabel, bitDepthLabel) = extractProfileAndBitDepth(videoTrackMeta, vCodec)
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
                videoProfile = profileLabel ?: it.videoProfile,
                videoBitDepth = bitDepthLabel ?: it.videoBitDepth,
                audioCodec = aCodec ?: it.audioCodec,
                frameRateFps = fps ?: it.frameRateFps,
                streamBitrateBps = trackBitrate ?: it.streamBitrateBps
            )
        }
    }

    /**
     * Reads profile/bitDepth purely from numeric LibVLC track profile codes. Never falls back to
     * `track.description` (which often holds website/watermark tags like "moviesdrives.com").
     */
    private fun extractProfileAndBitDepth(
        vt: IMedia.VideoTrack?,
        codecRaw: String?
    ): Pair<String?, String?> {
        if (vt == null) return null to null
        val codecLower = codecRaw.orEmpty().lowercase(Locale.US)
        val p = vt.profile
        val l = vt.level
        if (p < 0) return null to null

        val (profileName, bitDepth) = when {
            codecLower.contains("hevc") || codecLower.contains("h265") || codecLower.contains("hvc1") || codecLower.contains("hev1") -> {
                when (p) {
                    1 -> "Main" to "8-bit"
                    2 -> "Main 10" to "10-bit"
                    3 -> "Main Still" to "8-bit"
                    4 -> "RExt" to "10/12-bit"
                    else -> null to null
                }
            }
            codecLower.contains("h264") || codecLower.contains("avc") -> {
                when (p) {
                    66 -> "Baseline" to "8-bit"
                    77 -> "Main" to "8-bit"
                    88 -> "Extended" to "8-bit"
                    100 -> "High" to "8-bit"
                    110 -> "High 10" to "10-bit"
                    122 -> "High 4:2:2" to "10-bit"
                    244 -> "High 4:4:4" to "10/12-bit"
                    else -> null to null
                }
            }
            codecLower.contains("vp9") -> {
                when (p) {
                    0 -> "Profile 0" to "8-bit"
                    1 -> "Profile 1" to "8-bit"
                    2 -> "Profile 2" to "10-bit"
                    3 -> "Profile 3" to "10/12-bit"
                    else -> null to null
                }
            }
            codecLower.contains("av1") || codecLower.contains("av01") -> {
                when (p) {
                    0 -> "Main" to "8-bit"
                    1 -> "High" to "10-bit"
                    2 -> "Professional" to "12-bit"
                    else -> null to null
                }
            }
            else -> null to null
        }

        val fullProfile = if (profileName != null && l > 0 && l <= 255) "$profileName (L$l)" else profileName
        return fullProfile to bitDepth
    }

    /**
     * Reads true Android container `MediaFormat` `KEY_PROFILE` / HDR color depth on `Dispatchers.IO`.
     */
    private fun extractMediaExtractorVideoMeta(uri: Uri, readablePath: String?): Pair<String?, String?> {
        val extractor = MediaExtractor()
        return try {
            if (readablePath != null) {
                extractor.setDataSource(readablePath)
            } else {
                extractor.setDataSource(appContext, uri, null)
            }
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("video/")) continue
                val profile = if (fmt.containsKey(MediaFormat.KEY_PROFILE)) {
                    fmt.getInteger(MediaFormat.KEY_PROFILE)
                } else {
                    -1
                }
                val hasHdrStatic = fmt.containsKey("hdr-static-info")
                val colorTransfer = if (fmt.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                    fmt.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                } else {
                    -1
                }
                return mapMediaExtractorProfile(mime, profile, hasHdrStatic || colorTransfer == MediaFormat.COLOR_TRANSFER_ST2084 || colorTransfer == MediaFormat.COLOR_TRANSFER_HLG)
            }
            null to null
        } catch (_: Exception) {
            null to null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun mapMediaExtractorProfile(
        mime: String,
        profile: Int,
        isHdr: Boolean
    ): Pair<String?, String?> {
        val bitsIfHdr = if (isHdr) "10-bit HDR" else null
        return when (mime.lowercase(Locale.US)) {
            MediaFormat.MIMETYPE_VIDEO_HEVC -> when (profile) {
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain -> "Main" to (bitsIfHdr ?: "8-bit")
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 -> "Main 10" to (if (isHdr) "10-bit HDR" else "10-bit")
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10,
                0x2000 /* HEVCProfileMain10HDR10Plus */ -> "Main 10" to "10-bit HDR"
                else -> null to bitsIfHdr
            }
            MediaFormat.MIMETYPE_VIDEO_AVC -> when (profile) {
                MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline,
                MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedBaseline -> "Baseline" to "8-bit"
                MediaCodecInfo.CodecProfileLevel.AVCProfileMain -> "Main" to "8-bit"
                MediaCodecInfo.CodecProfileLevel.AVCProfileHigh,
                MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedHigh -> "High" to "8-bit"
                MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10 -> "High 10" to "10-bit"
                else -> null to null
            }
            MediaFormat.MIMETYPE_VIDEO_VP9 -> when (profile) {
                MediaCodecInfo.CodecProfileLevel.VP9Profile0 -> "Profile 0" to "8-bit"
                MediaCodecInfo.CodecProfileLevel.VP9Profile2,
                MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR -> "Profile 2" to (if (isHdr) "10-bit HDR" else "10-bit")
                else -> null to bitsIfHdr
            }
            "video/av01" -> when (profile) {
                0x1 /* AV1ProfileMain8 */ -> "Main" to "8-bit"
                0x2 /* AV1ProfileMain10 */,
                0x1000 /* AV1ProfileMain10HDR10 */,
                0x2000 /* AV1ProfileMain10HDR10Plus */ -> "Main 10" to (if (isHdr) "10-bit HDR" else "10-bit")
                else -> null to bitsIfHdr
            }
            else -> null to bitsIfHdr
        }
    }

    private fun deriveContainerFormat(uri: Uri, directFilePath: String?, mimeType: String?): String? {
        val extSource = directFilePath?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment
        val ext = extSource?.substringAfterLast('.', "")?.trim()?.uppercase(Locale.US)
            ?.takeIf { it.length in 2..6 && it.all { ch -> ch.isLetterOrDigit() } }
        if (ext != null) return ext
        return when (mimeType?.lowercase(Locale.US)) {
            "video/x-matroska", "audio/x-matroska" -> "MKV"
            "video/mp4", "audio/mp4" -> "MP4"
            "video/webm", "audio/webm" -> "WEBM"
            "video/x-msvideo", "video/avi" -> "AVI"
            "video/quicktime" -> "MOV"
            "video/mp2t" -> "TS"
            "audio/mpeg" -> "MP3"
            "audio/flac" -> "FLAC"
            else -> mimeType?.substringAfter('/')?.uppercase(Locale.US)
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
        private const val RETURN_GRACE_WINDOW_MS = 1_500L
        private const val PIP_TRANSITION_GRACE_MS = 1_500L
        private const val WATCHDOG_POLL_INTERVAL_MS = 350L
        private const val FRAME_STALL_TIMEOUT_MS = 1_500L
        private const val TIME_STALL_TIMEOUT_MS = 1_800L
        private const val SEEKING_SPINNER_SAFETY_MS = 3_500L
        private const val OVERLAY_PLAY_SAFETY_CLEAR_MS = 350L
        private const val FAILED_SEEK_END_WINDOW_MS = 3_000L
        private const val FAILED_SEEK_END_MARGIN_MS = 5_000L
        private const val MAX_SNAPSHOT_DIMENSION_PX = 1280
        private const val HEAVY_SW_STUTTER_NOTICE =
            "Software decoding may stutter on this video. You can switch back to hardware in Playback settings."
    }
}
