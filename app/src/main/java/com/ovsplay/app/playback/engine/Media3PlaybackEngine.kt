package com.ovsplay.app.playback.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecInfo
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer
import com.ovsplay.app.core.preferences.AudioChannelMode
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.playback.debug.PlaybackDiagnosticLog
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.playback.model.AudioTrackInfo
import com.ovsplay.app.playback.model.SubtitleTrackInfo
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.anilbeesetti.nextlib.media3ext.renderer.NextTextRenderer
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Media3 (ExoPlayer) + NextLib FFmpeg playback engine backed by direct SurfaceView rendering.
 *
 * Designed to eliminate 4K HEVC 10-bit MKV seek freezes and lifecycle surface loss while keeping
 * OVSPlay's SeekController, Private Vault security, track switching, external subtitles,
 * audio delay, subtitle delay, equalizer, 200% loudness boost, and diagnostics intact.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class Media3PlaybackEngine(context: Context) : PlaybackEngine {

    private data class ExternalSubtitleEntry(
        val uri: Uri,
        val mimeType: String,
        val label: String
    )

    private data class TrackRef(
        val trackGroup: androidx.media3.common.TrackGroup,
        val trackIndex: Int,
        val groupType: Int
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mediaOpMutex = Mutex()
    private val isReleased = AtomicBoolean(false)

    private val _state = MutableStateFlow(PlaybackEngineState())
    override val state: StateFlow<PlaybackEngineState> = _state.asStateFlow()

    private val _frozenFrameOverlay = MutableStateFlow<Bitmap?>(null)
    override val frozenFrameOverlay: StateFlow<Bitmap?> = _frozenFrameOverlay.asStateFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 16)
    override val notices: SharedFlow<String> = _notices.asSharedFlow()

    private val _perFileDecoderOverrideEvents = MutableSharedFlow<Pair<String, DecoderMode?>>(extraBufferCapacity = 8)
    override val perFileDecoderOverrideEvents: SharedFlow<Pair<String, DecoderMode?>> =
        _perFileDecoderOverrideEvents.asSharedFlow()

    private val _activePlayer = MutableStateFlow<Player?>(null)
    override val activePlayer: StateFlow<Player?> = _activePlayer.asStateFlow()

    private val channelModeProcessor = ChannelModeAudioProcessor()
    private val audioDelayProcessor = AudioDelayAudioProcessor()

    private var exoPlayer: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var builtForDecoderMode: DecoderMode? = null
    private var builtWithForceFfmpegAudio: Boolean = false
    private var nextTextRendererRef: WeakReference<NextTextRenderer>? = null

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var audioEqualizer: Equalizer? = null
    private var activeAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    private var currentUri: Uri? = null
    private var currentMimeType: String? = null
    private var currentDirectFilePath: String? = null
    private var currentMediaTitle: String? = null
    private var currentMediaArtist: String? = null
    private var isCurrentMediaPrivate: Boolean = false
    private var pendingFallbackDurationMs: Long = 0L
    private var externalSubtitles = mutableListOf<ExternalSubtitleEntry>()
    private var selectNewestExternalSubtitleOnTracksChanged: Boolean = false
    private var pendingInitialAudioTrackId: Int? = null
    private var pendingInitialSubtitleTrackId: Int? = null
    private var pendingSubtitlesEnabled: Boolean = true

    private var audioTrackRefs: Map<Int, TrackRef> = emptyMap()
    private var subtitleTrackRefs: Map<Int, TrackRef> = emptyMap()

    @Volatile
    private var userWantsPlaying: Boolean = false

    @Volatile
    private var resumeAfterReturnEnabled: Boolean = false

    @Volatile
    private var isForegroundActive: Boolean = true

    @Volatile
    private var isKeyguardBlocked: Boolean = false

    @Volatile
    private var isInPipTransition: Boolean = false

    @Volatile
    private var currentAudioFadeFraction: Float = 1.0f

    @Volatile
    private var forcedSwUris: Set<String> = emptySet()

    @Volatile
    private var forcedHwCompatUris: Set<String> = emptySet()

    @Volatile
    private var forceFfmpegAudioForUri: String? = null

    private var surfaceViewRef: WeakReference<SurfaceView>? = null
    private var surfaceValid: Boolean = false
    private var surfaceWidth: Int = 0
    private var surfaceHeight: Int = 0
    private var attachedPlayerRef: WeakReference<ExoPlayer>? = null
    private var attachedSurfaceViewRef: WeakReference<SurfaceView>? = null
    private var attachedSurfaceObj: Surface? = null
    @Volatile
    private var renderedFrameOnCurrentSurface: Boolean = false
    @Volatile
    private var surfaceGeneration: Long = 0L
    @Volatile
    private var pendingInitialSpeed: Float? = null
    private var resumeDecoderBounceAttempts: Int = 0
    private var resumeFrameWatchdogJob: Job? = null

    @Volatile
    private var lastValidPlaybackPosMs: Long = 0L

    @Volatile
    private var lastKnownPositionMs: Long = 0L

    @Volatile
    private var lastCapturedFrameBitmap: Bitmap? = null

    @Volatile
    private var lastCapturedFrameUri: Uri? = null

    @Volatile
    private var lastCapturedFramePosMs: Long = -1L

    private var lastSeekStartElapsedMs: Long = 0L
    private var lastSeekTargetMs: Long = -1L
    private var isSeekInFlight: Boolean = false
    private var autoSwFallbackAttemptedForCurrentMedia: Boolean = false
    private var audioTrackDisabledByStallGuard: Boolean = false
    private var stallRecoveryStage: Int = 0
    private var mediaOpenSeq: Long = 0L
    private var openStartElapsedMs: Long = 0L
    private var playerRebuildDurationMs: Long = 0L
    private var tracksReadyElapsedMs: Long = -1L
    private var videoDecoderInitElapsedMs: Long = -1L
    private var videoDecoderInitNativeMs: Long = -1L
    private var firstReadyElapsedMs: Long = -1L
    private var firstFrameElapsedMs: Long = -1L
    private var firstReadyLogged: Boolean = false
    private var firstFrameLogged: Boolean = false
    @Volatile
    private var hasTracksForCurrentMedia: Boolean = false
    @Volatile
    private var hasVideoDecoderForCurrentMedia: Boolean = false
    @Volatile
    private var firstFrameRenderedForCurrentMedia: Boolean = false
    @Volatile
    private var audioSinkInitialized: Boolean = false
    @Volatile
    private var audioUnderrunCount: Int = 0
    private var activeVideoDecoderName: String? = null
    private var activeAudioDecoderName: String? = null

    private var positionPollJob: Job? = null
    private var watchdogJob: Job? = null
    private var bufferingDiagJob: Job? = null
    private var frameRefreshSafetyJob: Job? = null

    private val seekController = SeekController(
        scope = engineScope,
        readStatus = { _state.value.status },
        readIsSeekable = { _state.value.isSeekable },
        readDurationMs = { _state.value.durationMs },
        readCurrentPositionMs = {
            val playerPos = exoPlayer?.currentPosition?.takeIf { it != C.TIME_UNSET && it >= 0L }
            playerPos ?: lastKnownPositionMs.coerceAtLeast(_state.value.positionMs)
        },
        readUserWantsPlaying = { userWantsPlaying },
        onPreviewPosition = { previewMs ->
            lastKnownPositionMs = previewMs
            _state.update { it.copy(positionMs = previewMs) }
        },
        onSeekingChanged = { seeking ->
            _state.update { it.copy(isSeeking = seeking) }
        },
        onReopenAtTarget = { targetMs, caller ->
            val activeUri = currentUri ?: return@SeekController
            engineScope.launch {
                reopenSilentlyAtPosition(
                    activeUri = activeUri,
                    startPosMs = targetMs,
                    autoPlay = userWantsPlaying,
                    decoderModeOverride = _state.value.decoderMode,
                    caller = caller
                )
            }
        },
        onExecuteSeek = { targetMs, fastSeek ->
            executeSeekOnPlayer(targetMs = targetMs, fastSeek = fastSeek)
        }
    )

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = exoPlayer ?: return
            updateDurationFromPlayer(player)
            val prevStatus = _state.value.status
            val newStatus = mapPlaybackStatus(player, playbackState)

            if (playbackState == Player.STATE_READY) {
                if (!firstReadyLogged && openStartElapsedMs > 0L) {
                    firstReadyLogged = true
                    firstReadyElapsedMs = (SystemClock.elapsedRealtime() - openStartElapsedMs).coerceAtLeast(0L)
                    val msg = "[${_state.value.decoderMode.label}] rebuild=${playerRebuildDurationMs}ms " +
                        "open->Tracks=${tracksReadyElapsedMs}ms open->VDec=${videoDecoderInitElapsedMs}ms(init=${videoDecoderInitNativeMs}ms) " +
                        "open->READY=${firstReadyElapsedMs}ms dur=${player.duration}ms seekable=${player.isCurrentMediaItemSeekable} buf=${player.bufferedPercentage}%"
                    PlaybackDiagnosticLog.record("PERF", msg)
                    Log.i(DIAG_TAG, "PERF $msg")
                }
                if (isSeekInFlight) {
                    val latencyMs = (SystemClock.elapsedRealtime() - lastSeekStartElapsedMs).coerceAtLeast(0L)
                    PlaybackDiagnosticLog.record(
                        "SEEK",
                        "Media3 settled READY in ${latencyMs}ms target=${lastSeekTargetMs}ms pos=${player.currentPosition}ms"
                    )
                    isSeekInFlight = false
                    seekController.markSeekSettled()
                }
                if (seekController.hasQueuedSeek && player.isCurrentMediaItemSeekable) {
                    seekController.flushQueuedSeekIfReady()
                }
                if (userWantsPlaying && isForegroundActive && !isKeyguardBlocked && !player.playWhenReady) {
                    player.playWhenReady = true
                }
                if (_state.value.isAudioOnlyMode || currentMimeType?.startsWith("audio/") == true) {
                    val deferred = pendingInitialSpeed
                    if (deferred != null) {
                        pendingInitialSpeed = null
                        player.playbackParameters = PlaybackParameters(deferred)
                    }
                } else if ((player.isPlaying || (userWantsPlaying && player.playWhenReady)) &&
                    !renderedFrameOnCurrentSurface &&
                    isForegroundActive &&
                    !isKeyguardBlocked &&
                    surfaceValid
                ) {
                    scheduleResumeVideoFrameWatchdog(player, surfaceGeneration)
                }
            }

            if (playbackState == Player.STATE_BUFFERING && firstReadyLogged) {
                val vc = player.videoDecoderCounters?.apply { ensureUpdated() }
                val ac = player.audioDecoderCounters?.apply { ensureUpdated() }
                val msg = "Rebuffering pos=${player.currentPosition}ms dur=${player.duration}ms bufPct=${player.bufferedPercentage}% totalBuf=${player.totalBufferedDuration}ms " +
                    "vQ=${vc?.queuedInputBufferCount ?: -1} vOut=${vc?.renderedOutputBufferCount ?: -1} vDrop=${vc?.droppedBufferCount ?: -1} " +
                    "aQ=${ac?.queuedInputBufferCount ?: -1} aOut=${ac?.renderedOutputBufferCount ?: -1}"
                PlaybackDiagnosticLog.record("BUFFER", msg)
                Log.w(DIAG_TAG, "BUFFER $msg")
            }

            if (playbackState == Player.STATE_ENDED) {
                val now = SystemClock.elapsedRealtime()
                val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _state.value.durationMs
                val nearRecentSeekFailure = lastSeekTargetMs >= 0L &&
                    (now - lastSeekStartElapsedMs) <= 2_500L &&
                    dur > 3_000L &&
                    lastSeekTargetMs < dur - 2_500L

                if (nearRecentSeekFailure) {
                    PlaybackDiagnosticLog.record(
                        "SEEK",
                        "STATE_ENDED within 2.5s of seek target=${lastSeekTargetMs}ms dur=${dur}ms (truncated/damaged tail)"
                    )
                    isSeekInFlight = false
                    seekController.markSeekSettled()
                    userWantsPlaying = false
                    player.playWhenReady = false
                    _state.update {
                        it.copy(
                            status = PlaybackStatus.PAUSED,
                            userWantsPlaying = false,
                            isSeeking = false
                        )
                    }
                    _notices.tryEmit("Unable to seek further (file may be truncated)")
                    return
                }

                userWantsPlaying = false
                isSeekInFlight = false
                seekController.markSeekSettled()
            }

            _state.update {
                it.copy(
                    status = newStatus,
                    isSeekable = player.isCurrentMediaItemSeekable,
                    userWantsPlaying = userWantsPlaying
                )
            }

            if (prevStatus != newStatus) {
                PlaybackDiagnosticLog.record(
                    "STATE",
                    "$prevStatus -> $newStatus pos=${player.currentPosition}ms dur=${player.duration}ms wantPlay=$userWantsPlaying"
                )
            }

            syncLoopsForState(newStatus)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val player = exoPlayer ?: return
            val newStatus = mapPlaybackStatus(player, player.playbackState)
            _state.update {
                it.copy(
                    status = newStatus,
                    userWantsPlaying = userWantsPlaying
                )
            }
            if (isPlaying &&
                !_state.value.isAudioOnlyMode &&
                !renderedFrameOnCurrentSurface &&
                isForegroundActive &&
                !isKeyguardBlocked &&
                surfaceValid
            ) {
                scheduleResumeVideoFrameWatchdog(player, surfaceGeneration)
            }
            syncLoopsForState(newStatus)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val player = exoPlayer ?: return
            val newStatus = mapPlaybackStatus(player, player.playbackState)
            _state.update { it.copy(status = newStatus) }
            syncLoopsForState(newStatus)
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            val player = exoPlayer ?: return
            updateDurationFromPlayer(player)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                val now = SystemClock.elapsedRealtime()
                val latency = (now - lastSeekStartElapsedMs).coerceAtLeast(0L)
                PlaybackDiagnosticLog.record(
                    "SEEK",
                    "Discontinuity reason=$reason old=${oldPosition.positionMs}ms new=${newPosition.positionMs}ms latency=${latency}ms"
                )
                lastKnownPositionMs = newPosition.positionMs.coerceAtLeast(0L)
                lastValidPlaybackPosMs = lastKnownPositionMs
                if (exoPlayer?.playbackState == Player.STATE_READY) {
                    isSeekInFlight = false
                    seekController.markSeekSettled()
                }
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val w = videoSize.width
            val h = videoSize.height
            val par = if (videoSize.pixelWidthHeightRatio > 0f) videoSize.pixelWidthHeightRatio else 1f
            _state.update {
                it.copy(
                    videoWidth = if (w > 0) w else it.videoWidth,
                    videoHeight = if (h > 0) h else it.videoHeight,
                    videoPixelAspectRatio = par,
                    hasVideoOut = w > 0 && h > 0
                )
            }
            if (w > 0 && h > 0) {
                PlaybackDiagnosticLog.record("SURFACE", "onVideoSizeChanged ${w}x${h} sar=$par")
                syncSurfaceSizeAndAspect("onVideoSizeChanged")
            }
        }

        override fun onRenderedFirstFrame() {
            frameRefreshSafetyJob?.cancel()
            frameRefreshSafetyJob = null
            if (!isCurrentMediaPrivate && _frozenFrameOverlay.value != null) {
                _frozenFrameOverlay.value = null
            }
            val audioOnly = _state.value.isAudioOnlyMode
            if (!hasTracksForCurrentMedia || (!hasVideoDecoderForCurrentMedia && !audioOnly)) {
                PlaybackDiagnosticLog.record(
                    "SURFACE",
                    "Ignoring pre-decoder/stale onRenderedFirstFrame (tracks=$hasTracksForCurrentMedia vDec=$hasVideoDecoderForCurrentMedia)"
                )
                return
            }
            firstFrameRenderedForCurrentMedia = true
            renderedFrameOnCurrentSurface = true
            resumeDecoderBounceAttempts = 0
            resumeFrameWatchdogJob?.cancel()
            resumeFrameWatchdogJob = null
            val deferredSpeed = pendingInitialSpeed
            if (deferredSpeed != null) {
                pendingInitialSpeed = null
                exoPlayer?.playbackParameters = PlaybackParameters(deferredSpeed)
                PlaybackDiagnosticLog.record("SPEED", "Applied deferred speed=${deferredSpeed}x after first frame")
            }
            val elapsed = if (openStartElapsedMs > 0L) (SystemClock.elapsedRealtime() - openStartElapsedMs).coerceAtLeast(0L) else -1L
            if (!firstFrameLogged) {
                firstFrameLogged = true
                firstFrameElapsedMs = elapsed
                val perfMsg = "[${_state.value.decoderMode.label}] rebuild=${playerRebuildDurationMs}ms " +
                    "open->Tracks=${tracksReadyElapsedMs}ms open->VDec=${videoDecoderInitElapsedMs}ms(init=${videoDecoderInitNativeMs}ms) " +
                    "open->READY=${firstReadyElapsedMs}ms open->firstFrame=${firstFrameElapsedMs}ms dec=${activeVideoDecoderName ?: "?"}"
                PlaybackDiagnosticLog.record("PERF", perfMsg)
                Log.i(DIAG_TAG, "PERF $perfMsg")
            }
            PlaybackDiagnosticLog.record(
                "SURFACE",
                "onRenderedFirstFrame decoder=${activeVideoDecoderName ?: "?"} openToFrame=${elapsed}ms"
            )
            _state.update { it.copy(hasVideoOut = true) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTracksFromMedia3(tracks)
        }

        override fun onCues(cueGroup: CueGroup) {
            val st = _state.value
            val lines = if (pendingSubtitlesEnabled && st.selectedSubtitleTrackId != null) {
                cueGroup.cues.mapNotNull { cue ->
                    cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                }
            } else {
                emptyList()
            }
            _state.update { it.copy(subtitleCues = lines) }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId > 0) {
                attachAudioEffects(audioSessionId)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val activeUri = currentUri
            val causeChain = buildCauseChain(error)
            val errMsg = "Media3 error code=${error.errorCodeName} (${error.errorCode}) msg=${error.message} dec=${_state.value.decoderMode.label} cause=$causeChain"
            PlaybackDiagnosticLog.record("ERROR", errMsg)
            Log.e(DIAG_TAG, "ERROR $errMsg", error)
            val isDecoderError = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES

            if (isDecoderError &&
                _state.value.decoderMode != DecoderMode.SW &&
                !autoSwFallbackAttemptedForCurrentMedia &&
                activeUri != null
            ) {
                autoSwFallbackAttemptedForCurrentMedia = true
                PlaybackDiagnosticLog.record("WATCHDOG", "Auto decoder fallback HW -> SW after Media3 decoder error")
                _notices.tryEmit("Hardware decoder failed, switching to FFmpeg SW decoder...")
                engineScope.launch {
                    val uriStr = activeUri.toString()
                    _perFileDecoderOverrideEvents.emit(uriStr to DecoderMode.SW)
                    switchDecoderModeAndReopen(DecoderMode.SW, "AutoDecoderErrorFallback")
                }
                return
            }

            isSeekInFlight = false
            seekController.markSeekSettled()
            userWantsPlaying = false
            val mappedError = mapMedia3Error(error)
            _state.update {
                it.copy(
                    status = PlaybackStatus.ERROR,
                    userWantsPlaying = false,
                    isSeeking = false,
                    error = mappedError
                )
            }
            syncLoopsForState(PlaybackStatus.ERROR)
        }
    }

    private val analyticsListener = object : AnalyticsListener {
        override fun onTracksChanged(
            eventTime: AnalyticsListener.EventTime,
            tracks: Tracks
        ) {
            if (!hasTracksForCurrentMedia && tracks.groups.isNotEmpty()) {
                hasTracksForCurrentMedia = true
                if (openStartElapsedMs > 0L) {
                    tracksReadyElapsedMs = (SystemClock.elapsedRealtime() - openStartElapsedMs).coerceAtLeast(0L)
                }
            }
            logDetailedTracksDiagnostic(tracks)
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            activeVideoDecoderName = decoderName
            hasVideoDecoderForCurrentMedia = true
            videoDecoderInitNativeMs = initializationDurationMs
            if (openStartElapsedMs > 0L && videoDecoderInitElapsedMs < 0L) {
                videoDecoderInitElapsedMs = (SystemClock.elapsedRealtime() - openStartElapsedMs).coerceAtLeast(0L)
            }
            val isSw = decoderName.contains("ffmpeg", ignoreCase = true) ||
                decoderName.contains("c2.android", ignoreCase = true) ||
                decoderName.contains("omx.google", ignoreCase = true)
            val label = when {
                decoderName.contains("ffmpeg", ignoreCase = true) -> "SW (FFmpeg)"
                isSw -> "SW ($decoderName)"
                else -> "HW ($decoderName)"
            }
            val msg = "Video decoder initialized: $decoderName init=${initializationDurationMs}ms sw=$isSw"
            PlaybackDiagnosticLog.record("DECODER", msg)
            Log.i(DIAG_TAG, "DECODER $msg")
            _state.update {
                it.copy(
                    isSoftwareDecoder = isSw || it.decoderMode == DecoderMode.SW,
                    decoderModeLabel = label
                )
            }
        }

        override fun onVideoDisabled(
            eventTime: AnalyticsListener.EventTime,
            decoderCounters: DecoderCounters
        ) {
            hasVideoDecoderForCurrentMedia = false
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            activeAudioDecoderName = decoderName
            val msg = "Audio decoder initialized: $decoderName init=${initializationDurationMs}ms"
            PlaybackDiagnosticLog.record("DECODER", msg)
            Log.i(DIAG_TAG, "DECODER $msg")
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig
        ) {
            audioSinkInitialized = true
            val msg = "AudioTrack initialized enc=${audioTrackConfig.encoding} chCfg=${audioTrackConfig.channelConfig} rate=${audioTrackConfig.sampleRate}Hz"
            PlaybackDiagnosticLog.record("AUDIO", msg)
            Log.i(DIAG_TAG, "AUDIO $msg")
        }

        override fun onAudioTrackReleased(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig
        ) {
            audioSinkInitialized = false
        }

        override fun onAudioUnderrun(
            eventTime: AnalyticsListener.EventTime,
            bufferSize: Int,
            bufferSizeMs: Long,
            elapsedSinceLastFeedMs: Long
        ) {
            audioUnderrunCount++
            val msg = "Audio underrun buf=${bufferSize}B (${bufferSizeMs}ms) idle=${elapsedSinceLastFeedMs}ms"
            PlaybackDiagnosticLog.record("AUDIO", msg)
            Log.w(DIAG_TAG, "AUDIO $msg")
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
        ) {
            val msg = "Video input format: mime=${format.sampleMimeType} codecs=${format.codecs} " +
                "${format.width}x${format.height}@${format.frameRate}fps container=${format.containerMimeType} initData=${format.initializationData.size}"
            PlaybackDiagnosticLog.record("FORMAT", msg)
            Log.i(DIAG_TAG, "FORMAT $msg")
            extractVideoMetadata(format)
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
        ) {
            val codecName = format.codecs ?: format.sampleMimeType
            val msg = "Audio input format: mime=${format.sampleMimeType} codecs=${format.codecs} " +
                "${format.channelCount}ch ${format.sampleRate}Hz pcm=${format.pcmEncoding} initData=${format.initializationData.size}"
            PlaybackDiagnosticLog.record("FORMAT", msg)
            Log.i(DIAG_TAG, "FORMAT $msg")
            _state.update {
                it.copy(audioCodec = codecName ?: it.audioCodec)
            }
        }

        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long
        ) {
            PlaybackDiagnosticLog.record("RENDER", "Dropped $droppedFrames frames over ${elapsedMs}ms")
        }

        override fun onAudioSinkError(
            eventTime: AnalyticsListener.EventTime,
            audioSinkError: Exception
        ) {
            val msg = "AudioSinkError: ${audioSinkError::class.java.simpleName}: ${audioSinkError.message}"
            PlaybackDiagnosticLog.record("ERROR", msg)
            Log.e(DIAG_TAG, "ERROR $msg", audioSinkError)
        }

        override fun onVideoCodecError(
            eventTime: AnalyticsListener.EventTime,
            videoCodecError: Exception
        ) {
            val msg = "VideoCodecError: ${videoCodecError::class.java.simpleName}: ${videoCodecError.message}"
            PlaybackDiagnosticLog.record("ERROR", msg)
            Log.e(DIAG_TAG, "ERROR $msg", videoCodecError)
        }

        override fun onAudioCodecError(
            eventTime: AnalyticsListener.EventTime,
            audioCodecError: Exception
        ) {
            val msg = "AudioCodecError: ${audioCodecError::class.java.simpleName}: ${audioCodecError.message}"
            PlaybackDiagnosticLog.record("ERROR", msg)
            Log.e(DIAG_TAG, "ERROR $msg", audioCodecError)
        }

        override fun onLoadError(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
            error: IOException,
            wasCanceled: Boolean
        ) {
            val msg = "LoadError canceled=$wasCanceled type=${mediaLoadData.dataType} uri=${loadEventInfo.uri} err=${error::class.java.simpleName}: ${error.message}"
            PlaybackDiagnosticLog.record("LOAD", msg)
            Log.e(DIAG_TAG, "LOAD $msg", error)
        }
    }

    override suspend fun open(
        uri: Uri,
        mimeType: String?,
        knownDurationMs: Long,
        directFilePath: String?,
        startPositionMs: Long,
        initialSpeed: Float,
        initialAspectRatio: AspectRatioMode,
        initialSoundSettings: SoundSettings,
        subtitlesEnabled: Boolean,
        initialAudioDelayMs: Long,
        initialSubtitleDelayMs: Long,
        initialSoftwareVolumePercent: Int,
        initialAudioTrackId: Int?,
        initialSubtitleTrackId: Int?,
        forceSoftwareDecoder: Boolean,
        initialDecoderMode: DecoderMode,
        isPrivate: Boolean,
        mediaTitle: String?,
        mediaArtist: String?,
        autoPlay: Boolean,
        caller: String
    ) {
        mediaOpMutex.withLock {
            withContext(Dispatchers.Main.immediate) {
                openInternalLocked(
                    uri = uri,
                    mimeType = mimeType,
                    knownDurationMs = knownDurationMs,
                    directFilePath = directFilePath,
                    startPositionMs = startPositionMs,
                    initialSpeed = initialSpeed,
                    initialAspectRatio = initialAspectRatio,
                    initialSoundSettings = initialSoundSettings,
                    subtitlesEnabled = subtitlesEnabled,
                    initialAudioDelayMs = initialAudioDelayMs,
                    initialSubtitleDelayMs = initialSubtitleDelayMs,
                    initialSoftwareVolumePercent = initialSoftwareVolumePercent,
                    initialMuted = _state.value.isMuted,
                    initialAudioTrackId = initialAudioTrackId,
                    initialSubtitleTrackId = initialSubtitleTrackId,
                    decoderMode = initialDecoderMode,
                    isPrivate = isPrivate,
                    mediaTitle = mediaTitle,
                    mediaArtist = mediaArtist,
                    autoPlay = autoPlay,
                    isNewMedia = true,
                    forceRebuildPlayer = false,
                    caller = caller
                )
            }
        }
    }

    private fun openInternalLocked(
        uri: Uri,
        mimeType: String?,
        knownDurationMs: Long,
        directFilePath: String?,
        startPositionMs: Long,
        initialSpeed: Float,
        initialAspectRatio: AspectRatioMode,
        initialSoundSettings: SoundSettings,
        subtitlesEnabled: Boolean,
        initialAudioDelayMs: Long,
        initialSubtitleDelayMs: Long,
        initialSoftwareVolumePercent: Int,
        initialMuted: Boolean,
        initialAudioTrackId: Int?,
        initialSubtitleTrackId: Int?,
        decoderMode: DecoderMode,
        isPrivate: Boolean,
        mediaTitle: String? = currentMediaTitle,
        mediaArtist: String? = currentMediaArtist,
        autoPlay: Boolean,
        isNewMedia: Boolean,
        forceRebuildPlayer: Boolean = false,
        caller: String
    ) {
        if (isReleased.get()) return
        mediaOpenSeq++
        openStartElapsedMs = SystemClock.elapsedRealtime()
        playerRebuildDurationMs = 0L
        tracksReadyElapsedMs = -1L
        videoDecoderInitElapsedMs = -1L
        videoDecoderInitNativeMs = -1L
        firstReadyElapsedMs = -1L
        firstFrameElapsedMs = -1L
        firstReadyLogged = false
        firstFrameLogged = false
        hasTracksForCurrentMedia = false
        hasVideoDecoderForCurrentMedia = false
        firstFrameRenderedForCurrentMedia = false
        audioSinkInitialized = false
        audioUnderrunCount = 0
        val uriStr = uri.toString()
        val containerGuess = guessContainerLabel(uri, directFilePath, mimeType) ?: "?"
        val openLog = "Media3 open seq=$mediaOpenSeq caller=$caller uri=$uri container=$containerGuess mime=$mimeType pos=${startPositionMs}ms dec=${decoderMode.label} autoPlay=$autoPlay private=$isPrivate new=$isNewMedia"
        PlaybackDiagnosticLog.record("OPEN", openLog)
        Log.i(DIAG_TAG, "OPEN $openLog")

        val resolvedMode = when {
            !isNewMedia -> decoderMode
            uriStr in forcedSwUris -> DecoderMode.SW
            uriStr in forcedHwCompatUris -> DecoderMode.HW_COMPAT
            else -> decoderMode
        }

        if (isNewMedia) {
            externalSubtitles.clear()
            autoSwFallbackAttemptedForCurrentMedia = false
            audioTrackDisabledByStallGuard = false
            stallRecoveryStage = 0
            if (forceFfmpegAudioForUri != uriStr) {
                forceFfmpegAudioForUri = null
            }
            activeVideoDecoderName = null
            activeAudioDecoderName = null
        }

        currentUri = uri
        currentMimeType = mimeType
        currentDirectFilePath = directFilePath
        currentMediaTitle = mediaTitle
        currentMediaArtist = mediaArtist
        isCurrentMediaPrivate = isPrivate
        pendingFallbackDurationMs = knownDurationMs.coerceAtLeast(0L)
        pendingSubtitlesEnabled = subtitlesEnabled
        pendingInitialAudioTrackId = initialAudioTrackId
        pendingInitialSubtitleTrackId = initialSubtitleTrackId

        if (isPrivate) {
            clearPrivateSnapshots("OpenPrivate:$caller")
        }

        val effectiveStartMs = startPositionMs.coerceAtLeast(0L)
        lastKnownPositionMs = effectiveStartMs
        lastValidPlaybackPosMs = effectiveStartMs
        isSeekInFlight = false
        seekController.reset(initialPositionMs = effectiveStartMs)
        // Reset durationMs = 0L until Media3 inspects the active container so seeks never clamp against stale duration.
        val initAudioOnly = mimeType?.startsWith("audio/") == true

        userWantsPlaying = autoPlay
        channelModeProcessor.channelMode = initialSoundSettings.channelMode
        audioDelayProcessor.setDelayMs(initialAudioDelayMs.coerceIn(-10_000L, 10_000L))
        nextTextRendererRef?.get()?.syncOffsetMilliseconds = initialSubtitleDelayMs.coerceIn(-10_000L, 10_000L)

        _state.update {
            it.copy(
                status = PlaybackStatus.OPENING,
                positionMs = effectiveStartMs,
                durationMs = 0L,
                bufferingPercent = 0f,
                isSeekable = false,
                speed = initialSpeed.coerceIn(0.25f, 3.0f),
                softwareVolumePercent = initialSoftwareVolumePercent.coerceIn(0, 200),
                isMuted = initialMuted,
                aspectRatioMode = initialAspectRatio,
                soundSettings = initialSoundSettings,
                audioTracks = emptyList(),
                selectedAudioTrackId = null,
                subtitleTracks = emptyList(),
                selectedSubtitleTrackId = null,
                subtitleCues = emptyList(),
                audioDelayMs = initialAudioDelayMs.coerceIn(-10_000L, 10_000L),
                subtitleDelayMs = initialSubtitleDelayMs.coerceIn(-10_000L, 10_000L),
                hasVideoOut = false,
                isAudioOnlyMode = initAudioOnly,
                videoWidth = 0,
                videoHeight = 0,
                videoPixelAspectRatio = 1.0f,
                containerFormat = guessContainerLabel(uri, directFilePath, mimeType),
                videoCodec = if (isNewMedia) null else it.videoCodec,
                videoProfile = if (isNewMedia) null else it.videoProfile,
                videoBitDepth = if (isNewMedia) null else it.videoBitDepth,
                audioCodec = if (isNewMedia) null else it.audioCodec,
                frameRateFps = if (isNewMedia) null else it.frameRateFps,
                streamBitrateBps = if (isNewMedia) null else it.streamBitrateBps,
                decoderMode = resolvedMode,
                isSoftwareDecoder = resolvedMode == DecoderMode.SW,
                decoderModeLabel = resolvedMode.label,
                perFileDecoderOverride = uriStr in forcedSwUris || uriStr in forcedHwCompatUris,
                isCurrentMediaPrivate = isPrivate,
                isSeeking = false,
                userWantsPlaying = autoPlay,
                error = null
            )
        }

        try {
            val forceFfmpegAudio = (uriStr == forceFfmpegAudioForUri)
            val player = ensurePlayerForDecoderMode(resolvedMode, forceFfmpegAudio, forceRebuildPlayer)
            trackSelector?.let { selector ->
                selector.setParameters(
                    selector.buildUponParameters()
                        .clearOverrides()
                        .setConstrainAudioChannelCountToDeviceCapabilities(false)
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, audioTrackDisabledByStallGuard)
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, initAudioOnly)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
                        .build()
                )
            }

            if (isNewMedia) {
                resumeDecoderBounceAttempts = 0
            }
            renderedFrameOnCurrentSurface = false
            resumeFrameWatchdogJob?.cancel()
            resumeFrameWatchdogJob = null

            val targetSpeed = initialSpeed.coerceIn(0.25f, 3.0f)
            applyVolumeAndBoost(player, initialSoftwareVolumePercent, initialMuted)
            if (initAudioOnly) {
                pendingInitialSpeed = null
                player.playbackParameters = PlaybackParameters(targetSpeed)
            } else {
                // Keep 1.0x until first video frame renders so cold mid-stream opens don't desync MediaCodec.
                pendingInitialSpeed = if (abs(targetSpeed - 1.0f) > 0.01f) targetSpeed else null
                player.playbackParameters = PlaybackParameters(1.0f)
            }
            applyAudioEqualizer(initialSoundSettings)
            attachSurfaceIfAllowed(player, forceReattach = true)

            val mediaItem = buildMediaItem(uri, mimeType)
            if (effectiveStartMs > 0L) {
                player.setMediaItem(mediaItem, effectiveStartMs)
            } else {
                player.setMediaItem(mediaItem)
            }
            player.playWhenReady = autoPlay && isForegroundActive && !isKeyguardBlocked
            player.prepare()
        } catch (t: Throwable) {
            PlaybackDiagnosticLog.record(
                "ERROR",
                "Media3 startup failure caller=$caller: ${t::class.java.simpleName}: ${t.message}"
            )
            userWantsPlaying = false
            isSeekInFlight = false
            _state.update {
                it.copy(
                    status = PlaybackStatus.ERROR,
                    userWantsPlaying = false,
                    isSeeking = false,
                    error = PlaybackError.DecoderFailure(
                        "Unable to start playback (${t.localizedMessage ?: t::class.java.simpleName})."
                    )
                )
            }
        }
    }

    private fun ensurePlayerForDecoderMode(
        mode: DecoderMode,
        forceFfmpegAudio: Boolean = false,
        forceRebuild: Boolean = false
    ): ExoPlayer {
        val existing = exoPlayer
        if (existing != null &&
            !forceRebuild &&
            builtForDecoderMode == mode &&
            builtWithForceFfmpegAudio == forceFfmpegAudio
        ) {
            return existing
        }

        val rebuildStartMs = SystemClock.elapsedRealtime()
        if (existing != null) {
            PlaybackDiagnosticLog.record(
                "DECODER",
                "Rebuilding ExoPlayer for mode=${mode.label} forceFfmpegAudio=$forceFfmpegAudio (prev=${builtForDecoderMode?.label} prevFf=$builtWithForceFfmpegAudio)"
            )
            releaseAudioEffects()
            runCatching {
                existing.removeListener(playerListener)
                existing.removeAnalyticsListener(analyticsListener)
                existing.clearVideoSurface()
                existing.release()
            }
            exoPlayer = null
            attachedPlayerRef = null
            attachedSurfaceViewRef = null
            attachedSurfaceObj = null
        }

        val selector = DefaultTrackSelector(appContext).apply {
            setParameters(
                buildUponParameters()
                    .setConstrainAudioChannelCountToDeviceCapabilities(false)
                    .setAllowAudioMixedDecoderSupportAdaptiveness(true)
                    .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                    .build()
            )
        }
        trackSelector = selector

        val renderersFactory: DefaultRenderersFactory = runCatching<DefaultRenderersFactory> {
            OvsNextRenderersFactory(
                context = appContext,
                decoderMode = mode,
                forceFfmpegAudio = forceFfmpegAudio,
                channelModeProcessor = channelModeProcessor,
                audioDelayProcessor = audioDelayProcessor,
                onTextRendererCreated = { renderer ->
                    renderer.syncOffsetMilliseconds = _state.value.subtitleDelayMs
                    nextTextRendererRef = WeakReference(renderer)
                }
            )
        }.getOrElse { err ->
            PlaybackDiagnosticLog.record(
                "DECODER",
                "NextRenderersFactory init failed (${err::class.java.simpleName}: ${err.message}), falling back to DefaultRenderersFactory"
            )
            DefaultRenderersFactory(appContext)
                .setEnableDecoderFallback(true)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        }

        // DefaultExtractorsFactory uses MatroskaExtractor without FLAG_DISABLE_SEEK_FOR_CUES,
        // enabling instant Cues keyframe seeking on 7+ GB 4K MKV files.
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        // DefaultLoadControl requires minBufferMs >= max(bufferForPlaybackMs, bufferForPlaybackAfterRebufferMs)
        // and maxBufferMs >= minBufferMs.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(2_500, 15_000, 500, 1_500)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = try {
            ExoPlayer.Builder(appContext, renderersFactory)
                .setMediaSourceFactory(DefaultMediaSourceFactory(appContext, extractorsFactory))
                .setTrackSelector(selector)
                .setLoadControl(loadControl)
                .setAudioAttributes(audioAttrs, true)
                .setHandleAudioBecomingNoisy(true)
                .setSeekBackIncrementMs(10_000L)
                .setSeekForwardIncrementMs(10_000L)
                .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                .build()
        } catch (err: Throwable) {
            if (renderersFactory is NextRenderersFactory) {
                PlaybackDiagnosticLog.record(
                    "DECODER",
                    "ExoPlayer build with NextRenderersFactory failed (${err::class.java.simpleName}: ${err.message}), retrying standard DefaultRenderersFactory"
                )
                ExoPlayer.Builder(
                    appContext,
                    DefaultRenderersFactory(appContext).setEnableDecoderFallback(true)
                )
                    .setMediaSourceFactory(DefaultMediaSourceFactory(appContext, extractorsFactory))
                    .setTrackSelector(selector)
                    .setLoadControl(loadControl)
                    .setAudioAttributes(audioAttrs, true)
                    .setHandleAudioBecomingNoisy(true)
                    .setSeekBackIncrementMs(10_000L)
                    .setSeekForwardIncrementMs(10_000L)
                    .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                    .build()
            } else {
                throw err
            }
        }

        player.addListener(playerListener)
        player.addAnalyticsListener(analyticsListener)
        builtForDecoderMode = mode
        builtWithForceFfmpegAudio = forceFfmpegAudio
        exoPlayer = player
        _activePlayer.value = player
        playerRebuildDurationMs = (SystemClock.elapsedRealtime() - rebuildStartMs).coerceAtLeast(0L)
        return player
    }

    private fun buildMediaItem(uri: Uri, mimeType: String?): MediaItem {
        val builder = MediaItem.Builder().setUri(uri)
        if (!mimeType.isNullOrBlank()) {
            builder.setMimeType(mimeType)
        }
        val metadata = if (isCurrentMediaPrivate) {
            MediaMetadata.Builder()
                .setTitle("Private Media")
                .setDisplayTitle("Private Media")
                .setArtist(null)
                .setAlbumTitle(null)
                .setArtworkUri(null)
                .setArtworkData(null, MediaMetadata.PICTURE_TYPE_OTHER)
                .build()
        } else {
            MediaMetadata.Builder()
                .setTitle(currentMediaTitle)
                .setDisplayTitle(currentMediaTitle)
                .setArtist(currentMediaArtist)
                .build()
        }
        builder.setMediaMetadata(metadata)
        if (externalSubtitles.isNotEmpty()) {
            val configs = externalSubtitles.map { ext ->
                MediaItem.SubtitleConfiguration.Builder(ext.uri)
                    .setMimeType(ext.mimeType)
                    .setLabel(ext.label)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
            }
            builder.setSubtitleConfigurations(configs)
        }
        return builder.build()
    }

    private fun attachSurfaceIfAllowed(player: ExoPlayer?, forceReattach: Boolean = false) {
        val p = player ?: exoPlayer ?: return
        val sv = surfaceViewRef?.get()
        val audioOnly = _state.value.isAudioOnlyMode
        if (audioOnly) {
            if (attachedPlayerRef?.get() === p || attachedSurfaceViewRef != null) {
                p.clearVideoSurface()
                attachedPlayerRef = null
                attachedSurfaceViewRef = null
                attachedSurfaceObj = null
            }
            return
        }
        if (!isForegroundActive || isKeyguardBlocked) {
            PlaybackDiagnosticLog.record(
                "SURFACE",
                "Skipping attach (fg=$isForegroundActive keyguard=$isKeyguardBlocked)"
            )
            return
        }
        if (sv != null && surfaceValid && sv.holder.surface.isValid) {
            val surface = sv.holder.surface
            val isSameBinding = attachedPlayerRef?.get() === p &&
                attachedSurfaceViewRef?.get() === sv &&
                attachedSurfaceObj === surface
            if (isSameBinding && !forceReattach) {
                return
            }
            if (attachedSurfaceObj !== surface || forceReattach) {
                renderedFrameOnCurrentSurface = false
                surfaceGeneration++
            }
            p.setVideoSurfaceView(sv)
            attachedPlayerRef = WeakReference(p)
            attachedSurfaceViewRef = WeakReference(sv)
            attachedSurfaceObj = surface
            PlaybackDiagnosticLog.record(
                "SURFACE",
                "Attached ExoPlayer -> SurfaceView (${surfaceWidth}x${surfaceHeight}, force=$forceReattach, gen=$surfaceGeneration)"
            )
        }
    }

    override fun registerSurfaceView(surfaceView: SurfaceView) {
        mainHandler.post {
            surfaceViewRef = WeakReference(surfaceView)
            surfaceValid = surfaceView.holder.surface?.isValid == true
            if (surfaceValid) {
                surfaceWidth = surfaceView.width
                surfaceHeight = surfaceView.height
                attachSurfaceIfAllowed(exoPlayer, forceReattach = true)
            }
        }
    }

    override fun unregisterSurfaceView(surfaceView: SurfaceView) {
        mainHandler.post {
            if (surfaceViewRef?.get() === surfaceView) {
                resumeFrameWatchdogJob?.cancel()
                resumeFrameWatchdogJob = null
                renderedFrameOnCurrentSurface = false
                exoPlayer?.clearVideoSurfaceView(surfaceView)
                surfaceViewRef = null
                surfaceValid = false
                attachedPlayerRef = null
                attachedSurfaceViewRef = null
                attachedSurfaceObj = null
            }
        }
    }

    override fun onSurfaceViewCreated(surfaceView: SurfaceView, width: Int, height: Int) {
        mainHandler.post {
            surfaceViewRef = WeakReference(surfaceView)
            surfaceValid = surfaceView.holder.surface?.isValid == true
            surfaceWidth = width
            surfaceHeight = height
            renderedFrameOnCurrentSurface = false
            surfaceGeneration++
            val gen = surfaceGeneration
            PlaybackDiagnosticLog.record("SURFACE", "surfaceCreated ${width}x${height} gen=$gen")
            val player = exoPlayer
            attachSurfaceIfAllowed(player, forceReattach = true)
            if (player != null &&
                !_state.value.isAudioOnlyMode &&
                isForegroundActive &&
                !isKeyguardBlocked &&
                player.playbackState != Player.STATE_IDLE
            ) {
                val curPos = player.currentPosition.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                if (curPos > 0L) {
                    player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                    player.seekTo(curPos)
                    PlaybackDiagnosticLog.record(
                        "SURFACE",
                        "surfaceCreated mid-stream decoder keyframe resync seekTo=${curPos}ms"
                    )
                }
                if (userWantsPlaying || player.isPlaying) {
                    scheduleResumeVideoFrameWatchdog(player, gen)
                }
            }
        }
    }

    override fun onSurfaceViewChanged(surfaceView: SurfaceView, width: Int, height: Int, source: String) {
        mainHandler.post {
            surfaceViewRef = WeakReference(surfaceView)
            surfaceValid = surfaceView.holder.surface?.isValid == true
            surfaceWidth = width
            surfaceHeight = height
            if (source == "surfaceHolder" && surfaceValid) {
                val surfaceChangedObj = surfaceView.holder.surface !== attachedSurfaceObj
                if (surfaceChangedObj || !renderedFrameOnCurrentSurface) {
                    attachSurfaceIfAllowed(exoPlayer, forceReattach = true)
                    val p = exoPlayer
                    if (p != null && (userWantsPlaying || p.isPlaying) && !_state.value.isAudioOnlyMode) {
                        scheduleResumeVideoFrameWatchdog(p, surfaceGeneration)
                    }
                }
            }
        }
    }

    override fun onSurfaceViewDestroyed(surfaceView: SurfaceView) {
        mainHandler.post {
            if (surfaceViewRef?.get() === surfaceView) {
                surfaceValid = false
                renderedFrameOnCurrentSurface = false
                resumeFrameWatchdogJob?.cancel()
                resumeFrameWatchdogJob = null
                exoPlayer?.clearVideoSurfaceView(surfaceView)
                attachedPlayerRef = null
                attachedSurfaceViewRef = null
                attachedSurfaceObj = null
                PlaybackDiagnosticLog.record("SURFACE", "surfaceDestroyed -> clearVideoSurfaceView")
            }
        }
    }

    override fun onTextureFrameRendered() = Unit

    override fun syncSurfaceSizeAndAspect(reason: String) {
        _state.update { it.copy(surfaceLayoutNonce = it.surfaceLayoutNonce) }
        PlaybackDiagnosticLog.record("SIZE", "sync [$reason] aspect=${_state.value.aspectRatioMode.label}")
    }

    override fun play(caller: String) {
        mainHandler.post {
            if (isReleased.get()) return@post
            val player = exoPlayer ?: return@post
            PlaybackDiagnosticLog.record("CMD", "play caller=$caller state=${player.playbackState}")
            userWantsPlaying = true
            _state.update { it.copy(userWantsPlaying = true) }
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            if (player.playbackState == Player.STATE_IDLE && currentUri != null) {
                player.prepare()
            }
            attachSurfaceIfAllowed(player, forceReattach = true)
            player.playWhenReady = true
            player.play()
            if (!_state.value.isAudioOnlyMode && !renderedFrameOnCurrentSurface && surfaceValid) {
                scheduleResumeVideoFrameWatchdog(player, surfaceGeneration)
            }
        }
    }

    override fun pause(caller: String) {
        mainHandler.post {
            if (isReleased.get()) return@post
            PlaybackDiagnosticLog.record("CMD", "pause caller=$caller")
            pauseInternal(caller = caller, updateUserIntent = true)
        }
    }

    private fun pauseInternal(caller: String, updateUserIntent: Boolean) {
        val player = exoPlayer ?: return
        if (updateUserIntent) {
            userWantsPlaying = false
        }
        player.playWhenReady = false
        player.pause()
        val mapped = mapPlaybackStatus(player, player.playbackState)
        _state.update {
            it.copy(
                status = mapped,
                userWantsPlaying = userWantsPlaying
            )
        }
        syncLoopsForState(mapped)
        PlaybackDiagnosticLog.record("CMD", "pauseInternal caller=$caller userWants=$userWantsPlaying")
    }

    override fun togglePlayPause(caller: String) {
        mainHandler.post {
            val st = _state.value.status
            if (userWantsPlaying && (st == PlaybackStatus.PLAYING || st == PlaybackStatus.BUFFERING)) {
                pauseInternal(caller = caller, updateUserIntent = true)
            } else {
                play(caller = caller)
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
        val player = exoPlayer ?: return
        val params = if (fastSeek) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT
        lastSeekStartElapsedMs = SystemClock.elapsedRealtime()
        lastSeekTargetMs = targetMs
        isSeekInFlight = true
        player.setSeekParameters(params)
        player.seekTo(targetMs)
    }

    override suspend fun retryWithSoftwareDecoder() {
        switchDecoderModeAndReopen(DecoderMode.SW, "RetrySoftware")
    }

    override suspend fun switchDecoderModeAndReopen(mode: DecoderMode, caller: String) {
        val activeUri = currentUri ?: return
        val pos = lastKnownPositionMs.coerceAtLeast(_state.value.positionMs)
        PlaybackDiagnosticLog.record("DECODER", "Switching mode -> ${mode.label} caller=$caller at ${pos}ms")
        mediaOpMutex.withLock {
            withContext(Dispatchers.Main.immediate) {
                reopenLocked(
                    activeUri = activeUri,
                    startPosMs = pos,
                    autoPlay = userWantsPlaying,
                    decoderModeOverride = mode,
                    caller = caller
                )
            }
        }
    }

    override suspend fun switchDecoderAndReopen(forceSoftwareDecoder: Boolean, caller: String) {
        val targetMode = if (forceSoftwareDecoder) DecoderMode.SW else DecoderMode.HW
        switchDecoderModeAndReopen(targetMode, caller)
    }

    private suspend fun reopenSilentlyAtPosition(
        activeUri: Uri,
        startPosMs: Long,
        autoPlay: Boolean,
        decoderModeOverride: DecoderMode,
        forceRebuildPlayer: Boolean = false,
        caller: String
    ) {
        mediaOpMutex.withLock {
            withContext(Dispatchers.Main.immediate) {
                reopenLocked(
                    activeUri = activeUri,
                    startPosMs = startPosMs,
                    autoPlay = autoPlay,
                    decoderModeOverride = decoderModeOverride,
                    forceRebuildPlayer = forceRebuildPlayer,
                    caller = caller
                )
            }
        }
    }

    private fun reopenLocked(
        activeUri: Uri,
        startPosMs: Long,
        autoPlay: Boolean,
        decoderModeOverride: DecoderMode,
        forceRebuildPlayer: Boolean = false,
        caller: String
    ) {
        val snap = _state.value
        openInternalLocked(
            uri = activeUri,
            mimeType = currentMimeType,
            knownDurationMs = snap.durationMs.takeIf { it > 0L } ?: pendingFallbackDurationMs,
            directFilePath = currentDirectFilePath,
            startPositionMs = startPosMs,
            initialSpeed = snap.speed,
            initialAspectRatio = snap.aspectRatioMode,
            initialSoundSettings = snap.soundSettings,
            subtitlesEnabled = pendingSubtitlesEnabled,
            initialAudioDelayMs = snap.audioDelayMs,
            initialSubtitleDelayMs = snap.subtitleDelayMs,
            initialSoftwareVolumePercent = snap.softwareVolumePercent,
            initialMuted = snap.isMuted,
            initialAudioTrackId = snap.selectedAudioTrackId,
            initialSubtitleTrackId = snap.selectedSubtitleTrackId,
            decoderMode = decoderModeOverride,
            isPrivate = isCurrentMediaPrivate,
            autoPlay = autoPlay,
            isNewMedia = false,
            forceRebuildPlayer = forceRebuildPlayer,
            caller = caller
        )
    }

    override fun setPerFileDecoderOverrides(swUris: Set<String>, hwCompatUris: Set<String>) {
        forcedSwUris = swUris
        forcedHwCompatUris = hwCompatUris
    }

    override fun setForcedSoftwareDecoderUris(uris: Set<String>) {
        forcedSwUris = uris
    }

    override fun setUseTextureView(useTextureView: Boolean) {
        // Media3 uses SurfaceView exclusively for zero-copy 4K HDR/HEVC playback.
    }

    override fun setResumeAfterReturnEnabled(enabled: Boolean) {
        resumeAfterReturnEnabled = enabled
    }

    override fun captureFrameSnapshot(reason: String, allowThumbnailFallback: Boolean) {
        if (isCurrentMediaPrivate) {
            clearPrivateSnapshots("BlockedCapture:$reason")
            return
        }
        val activeUri = currentUri ?: return
        if (_state.value.isAudioOnlyMode || currentMimeType?.startsWith("audio/") == true) return

        val sv = surfaceViewRef?.get()
        val posNow = lastKnownPositionMs.coerceAtLeast(_state.value.positionMs)
        if (sv != null && sv.width > 0 && sv.height > 0 && sv.holder.surface.isValid) {
            val (capW, capH) = computeScaledCaptureSize(sv.width, sv.height)
            val bmp = runCatching { Bitmap.createBitmap(capW, capH, Bitmap.Config.ARGB_8888) }.getOrNull()
            if (bmp != null) {
                val requested = runCatching {
                    PixelCopy.request(
                        sv,
                        bmp,
                        { result ->
                            if (isCurrentMediaPrivate) {
                                bmp.recycle()
                                return@request
                            }
                            if (result == PixelCopy.SUCCESS) {
                                recordCapturedBitmap(
                                    uri = activeUri,
                                    posMs = posNow,
                                    bitmap = bmp,
                                    reason = "$reason:PixelCopy",
                                    applyOverlay = !isForegroundActive || !userWantsPlaying
                                )
                            } else {
                                bmp.recycle()
                                if (allowThumbnailFallback) {
                                    loadThumbnailFallbackAsync(activeUri, currentDirectFilePath, posNow, "$reason:Fallback")
                                }
                            }
                        },
                        mainHandler
                    )
                    true
                }.getOrDefault(false)
                if (requested) return
                bmp.recycle()
            }
        }

        val cached = lastCapturedFrameBitmap
        if (cached != null && lastCapturedFrameUri == activeUri && abs(lastCapturedFramePosMs - posNow) <= 2_500L) {
            _frozenFrameOverlay.value = cached
        } else if (allowThumbnailFallback) {
            loadThumbnailFallbackAsync(activeUri, currentDirectFilePath, posNow, reason)
        }
    }

    override fun clearFrozenFrameOverlay(reason: String) {
        clearPrivateSnapshots(reason)
    }

    private fun clearPrivateSnapshots(reason: String) {
        lastCapturedFrameUri = null
        lastCapturedFramePosMs = -1L
        lastCapturedFrameBitmap = null
        if (_frozenFrameOverlay.value != null) {
            _frozenFrameOverlay.value = null
            PlaybackDiagnosticLog.record("PRIVACY", "Cleared frozen frame [$reason]")
        }
    }

    private fun recordCapturedBitmap(
        uri: Uri,
        posMs: Long,
        bitmap: Bitmap,
        reason: String,
        applyOverlay: Boolean
    ) {
        if (isCurrentMediaPrivate) {
            bitmap.recycle()
            return
        }
        lastCapturedFrameUri = uri
        lastCapturedFramePosMs = posMs
        lastCapturedFrameBitmap = bitmap
        if (applyOverlay) {
            _frozenFrameOverlay.value = bitmap
        }
        PlaybackDiagnosticLog.record("SURFACE", "Captured frame [$reason] ${bitmap.width}x${bitmap.height} at ${posMs}ms")
    }

    private fun loadThumbnailFallbackAsync(uri: Uri, directPath: String?, posMs: Long, reason: String) {
        if (isCurrentMediaPrivate) return
        engineScope.launch(Dispatchers.IO) {
            if (isCurrentMediaPrivate) return@launch
            val bmp = runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    if (!directPath.isNullOrBlank() && File(directPath).exists()) {
                        retriever.setDataSource(directPath)
                    } else {
                        retriever.setDataSource(appContext, uri)
                    }
                    retriever.getFrameAtTime(posMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull() ?: return@launch

            withContext(Dispatchers.Main.immediate) {
                if (!isCurrentMediaPrivate && currentUri == uri && (!isForegroundActive || !userWantsPlaying)) {
                    recordCapturedBitmap(uri, posMs, bmp, "$reason:MMR", applyOverlay = true)
                } else {
                    bmp.recycle()
                }
            }
        }
    }

    override fun onPipTransition(enteringPip: Boolean) {
        isInPipTransition = enteringPip
        if (enteringPip && isCurrentMediaPrivate) {
            clearPrivateSnapshots("PrivatePipTransition")
            pauseInternal("PrivatePip", updateUserIntent = true)
        }
        if (!enteringPip) {
            mainHandler.post { attachSurfaceIfAllowed(exoPlayer) }
        }
    }

    override fun onBackgrounded(keepAudioInBackground: Boolean) {
        isForegroundActive = false
        val player = exoPlayer
        lastKnownPositionMs = player?.currentPosition?.takeIf { it != C.TIME_UNSET && it >= 0L }
            ?: lastKnownPositionMs.coerceAtLeast(_state.value.positionMs)

        PlaybackDiagnosticLog.record(
            "LIFECYCLE",
            "ON_STOP pos=${lastKnownPositionMs}ms userWantsPlaying=$userWantsPlaying keepAudio=$keepAudioInBackground private=$isCurrentMediaPrivate"
        )

        stopLoops()
        frameRefreshSafetyJob?.cancel()
        frameRefreshSafetyJob = null
        resumeFrameWatchdogJob?.cancel()
        resumeFrameWatchdogJob = null
        renderedFrameOnCurrentSurface = false

        if (isCurrentMediaPrivate) {
            clearPrivateSnapshots("BackgroundedPrivate")
        }

        if (!keepAudioInBackground) {
            if (!isCurrentMediaPrivate) {
                captureFrameSnapshot("ON_STOP", allowThumbnailFallback = true)
            }
            mainHandler.post {
                pauseInternal("LifecycleOnStop", updateUserIntent = false)
                surfaceViewRef?.get()?.let { sv -> exoPlayer?.clearVideoSurfaceView(sv) }
            }
        }
    }

    override suspend fun onForegroundResume(isKeyguardLocked: Boolean): Boolean {
        isForegroundActive = true
        isKeyguardBlocked = isKeyguardLocked

        if (isCurrentMediaPrivate) {
            clearPrivateSnapshots("ForegroundPrivate")
        } else if (_frozenFrameOverlay.value == null && lastCapturedFrameUri == currentUri && lastCapturedFrameBitmap != null) {
            _frozenFrameOverlay.value = lastCapturedFrameBitmap
        }

        val activeUri = currentUri ?: return false
        return withContext(Dispatchers.Main.immediate) {
            val player = exoPlayer ?: return@withContext false
            PlaybackDiagnosticLog.record(
                "LIFECYCLE",
                "ON_START uri=$activeUri keyguard=$isKeyguardLocked userWantsPlaying=$userWantsPlaying resumeAfterReturn=$resumeAfterReturnEnabled"
            )
            if (!isKeyguardLocked) {
                renderedFrameOnCurrentSurface = false
                attachSurfaceIfAllowed(player, forceReattach = true)
                val shouldPlay = userWantsPlaying || (resumeAfterReturnEnabled && _state.value.status != PlaybackStatus.ENDED)
                if (shouldPlay) {
                    userWantsPlaying = true
                    player.playWhenReady = true
                    player.play()
                    val posNow = player.currentPosition.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    if (posNow > 0L && surfaceValid && !_state.value.isAudioOnlyMode) {
                        player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                        player.seekTo(posNow)
                    }
                    if (!_state.value.isAudioOnlyMode) {
                        scheduleResumeVideoFrameWatchdog(player, surfaceGeneration)
                    }
                } else {
                    player.playWhenReady = false
                    schedulePausedFrameRefreshSafety(player)
                }
            }
            true
        }
    }

    override fun onKeyguardUnlocked() {
        mainHandler.post {
            if (!isKeyguardBlocked) return@post
            isKeyguardBlocked = false
            val player = exoPlayer ?: return@post
            if (!isForegroundActive) return@post
            renderedFrameOnCurrentSurface = false
            attachSurfaceIfAllowed(player, forceReattach = true)
            if (userWantsPlaying || (resumeAfterReturnEnabled && _state.value.status != PlaybackStatus.ENDED)) {
                userWantsPlaying = true
                player.playWhenReady = true
                player.play()
                val posNow = player.currentPosition.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                if (posNow > 0L && surfaceValid && !_state.value.isAudioOnlyMode) {
                    player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                    player.seekTo(posNow)
                }
                if (!_state.value.isAudioOnlyMode) {
                    scheduleResumeVideoFrameWatchdog(player, surfaceGeneration)
                }
            } else {
                player.playWhenReady = false
                schedulePausedFrameRefreshSafety(player)
            }
        }
    }

    private fun scheduleResumeVideoFrameWatchdog(player: ExoPlayer, expectedSurfaceGen: Long) {
        resumeFrameWatchdogJob?.cancel()
        resumeFrameWatchdogJob = engineScope.launch {
            delay(1_500L)
            if (isReleased.get() || exoPlayer !== player) return@launch
            if (!isForegroundActive || isKeyguardBlocked || !surfaceValid) return@launch
            if (_state.value.isAudioOnlyMode) return@launch
            if (surfaceGeneration != expectedSurfaceGen || renderedFrameOnCurrentSurface) return@launch
            val activelyPlaying = player.isPlaying ||
                (player.playbackState == Player.STATE_READY && player.playWhenReady)
            if (!activelyPlaying) return@launch

            val activeUri = currentUri ?: return@launch
            val curPos = player.currentPosition.takeIf { it != C.TIME_UNSET && it >= 0L }
                ?: lastKnownPositionMs.coerceAtLeast(_state.value.positionMs)
            val currentMode = _state.value.decoderMode

            if (resumeDecoderBounceAttempts == 0) {
                resumeDecoderBounceAttempts++
                PlaybackDiagnosticLog.record(
                    "WATCHDOG",
                    "No video frame rendered after 1500ms on surface -> recreating ${currentMode.label} decoder at pos=${curPos}ms"
                )
                reopenSilentlyAtPosition(
                    activeUri = activeUri,
                    startPosMs = curPos,
                    autoPlay = true,
                    decoderModeOverride = currentMode,
                    forceRebuildPlayer = true,
                    caller = "PostResumeFrameWatchdogBounce"
                )
            } else if (currentMode == DecoderMode.HW) {
                resumeDecoderBounceAttempts++
                PlaybackDiagnosticLog.record(
                    "WATCHDOG",
                    "Still black after decoder bounce -> escalating HW_COMPAT at pos=${curPos}ms"
                )
                _perFileDecoderOverrideEvents.tryEmit(activeUri.toString() to DecoderMode.HW_COMPAT)
                _notices.tryEmit("Switched to HW (compat) to recover video frames")
                reopenSilentlyAtPosition(
                    activeUri = activeUri,
                    startPosMs = curPos,
                    autoPlay = true,
                    decoderModeOverride = DecoderMode.HW_COMPAT,
                    forceRebuildPlayer = true,
                    caller = "PostResumeFrameWatchdogHwCompat"
                )
            } else if (currentMode == DecoderMode.HW_COMPAT) {
                resumeDecoderBounceAttempts++
                PlaybackDiagnosticLog.record(
                    "WATCHDOG",
                    "Still black on HW_COMPAT -> escalating SW at pos=${curPos}ms"
                )
                _perFileDecoderOverrideEvents.tryEmit(activeUri.toString() to DecoderMode.SW)
                _notices.tryEmit("Switched to SW decoder to recover video frames")
                reopenSilentlyAtPosition(
                    activeUri = activeUri,
                    startPosMs = curPos,
                    autoPlay = true,
                    decoderModeOverride = DecoderMode.SW,
                    forceRebuildPlayer = true,
                    caller = "PostResumeFrameWatchdogSw"
                )
            }
        }
    }

    private fun schedulePausedFrameRefreshSafety(player: ExoPlayer) {
        frameRefreshSafetyJob?.cancel()
        frameRefreshSafetyJob = engineScope.launch {
            delay(450L)
            if (!isForegroundActive || isKeyguardBlocked || userWantsPlaying) return@launch
            if (_frozenFrameOverlay.value != null && surfaceValid) {
                val p = exoPlayer
                if (p === player && p.playbackState == Player.STATE_READY) {
                    p.setSeekParameters(SeekParameters.EXACT)
                    p.seekTo(p.currentPosition.coerceAtLeast(0L))
                    PlaybackDiagnosticLog.record("SURFACE", "Paused return frame-sync nudge after 450ms")
                }
            }
        }
    }

    override fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        _state.update { it.copy(speed = clamped) }
        mainHandler.post {
            exoPlayer?.playbackParameters = PlaybackParameters(clamped)
        }
    }

    override fun setSoftwareVolumeBoost(percent: Int) {
        val clamped = percent.coerceIn(0, 200)
        _state.update { it.copy(softwareVolumePercent = clamped, isMuted = clamped == 0) }
        mainHandler.post {
            exoPlayer?.let { applyVolumeAndBoost(it, clamped, clamped == 0) }
        }
    }

    override fun setMuted(muted: Boolean) {
        _state.update { it.copy(isMuted = muted) }
        mainHandler.post {
            exoPlayer?.let { applyVolumeAndBoost(it, _state.value.softwareVolumePercent, muted) }
        }
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    override fun setAudioFadeFraction(fraction: Float) {
        currentAudioFadeFraction = fraction.coerceIn(0f, 1f)
        mainHandler.post {
            exoPlayer?.let { applyVolumeAndBoost(it, _state.value.softwareVolumePercent, _state.value.isMuted) }
        }
    }

    private fun applyVolumeAndBoost(player: ExoPlayer, volumePercent: Int, isMuted: Boolean) {
        if (isMuted || volumePercent <= 0) {
            player.volume = 0f
            runCatching { loudnessEnhancer?.enabled = false }
            return
        }
        val baseFraction = (volumePercent.coerceAtMost(100) / 100f) * currentAudioFadeFraction
        player.volume = baseFraction.coerceIn(0f, 1f)

        val boostPercent = (volumePercent - 100).coerceIn(0, 100)
        val enhancer = loudnessEnhancer
        if (enhancer != null) {
            runCatching {
                if (boostPercent > 0) {
                    enhancer.setTargetGain(boostPercent * 15) // up to +1500 mB (~200% perceived loudness)
                    enhancer.enabled = true
                } else {
                    enhancer.setTargetGain(0)
                    enhancer.enabled = false
                }
            }
        }
    }

    override fun setAspectRatio(mode: AspectRatioMode) {
        _state.update { it.copy(aspectRatioMode = mode) }
        syncSurfaceSizeAndAspect("setAspectRatio(${mode.label})")
    }

    override fun setSoundSettings(settings: SoundSettings) {
        channelModeProcessor.channelMode = settings.channelMode
        _state.update { it.copy(soundSettings = settings) }
        mainHandler.post {
            applyAudioEqualizer(settings)
        }
    }

    private fun attachAudioEffects(sessionId: Int) {
        if (sessionId <= 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
        if (sessionId == activeAudioSessionId) return
        releaseAudioEffects()
        activeAudioSessionId = sessionId
        loudnessEnhancer = runCatching { LoudnessEnhancer(sessionId) }
            .onFailure { PlaybackDiagnosticLog.record("AUDIO", "LoudnessEnhancer init skipped: ${it.message}") }
            .getOrNull()
        audioEqualizer = runCatching { Equalizer(0, sessionId) }
            .onFailure { PlaybackDiagnosticLog.record("AUDIO", "Equalizer init skipped: ${it.message}") }
            .getOrNull()
        exoPlayer?.let { applyVolumeAndBoost(it, _state.value.softwareVolumePercent, _state.value.isMuted) }
        applyAudioEqualizer(_state.value.soundSettings)
    }

    private fun releaseAudioEffects() {
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        runCatching { audioEqualizer?.release() }
        audioEqualizer = null
        activeAudioSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    private fun applyAudioEqualizer(settings: SoundSettings) {
        val eq = audioEqualizer ?: return
        runCatching {
            if (settings.isEqDefault) {
                eq.enabled = false
                return
            }
            val numBands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            if (numBands <= 0 || range.size < 2) return
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val uiFreqs = SoundSettings.BAND_FREQUENCIES_HZ
            val uiGains = settings.bandsDb

            for (band in 0 until numBands) {
                val centerHz = (eq.getCenterFreq(band.toShort()) / 1000f).coerceAtLeast(20f)
                val bandGainDb = if (uiGains.size == uiFreqs.size) {
                    interpolateLogBandGain(centerHz, uiFreqs, uiGains)
                } else {
                    0f
                }
                val totalMb = ((bandGainDb + settings.preampDb) * 100f)
                    .roundToInt()
                    .coerceIn(minMb, maxMb)
                    .toShort()
                eq.setBandLevel(band.toShort(), totalMb)
            }
            eq.enabled = true
        }
    }

    private fun interpolateLogBandGain(freqHz: Float, anchors: List<Float>, gains: List<Float>): Float {
        if (freqHz <= anchors.first()) return gains.first()
        if (freqHz >= anchors.last()) return gains.last()
        for (i in 0 until anchors.lastIndex) {
            val f0 = anchors[i]
            val f1 = anchors[i + 1]
            if (freqHz in f0..f1) {
                val t = (ln(freqHz) - ln(f0)) / (ln(f1) - ln(f0))
                return gains[i] + (gains[i + 1] - gains[i]) * t
            }
        }
        return 0f
    }

    override fun selectAudioTrack(trackId: Int) {
        mainHandler.post {
            val ref = audioTrackRefs[trackId] ?: return@post
            val selector = trackSelector ?: return@post
            selector.setParameters(
                selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setOverrideForType(TrackSelectionOverride(ref.trackGroup, ref.trackIndex))
                    .build()
            )
            PlaybackDiagnosticLog.record("TRACK", "Selected audio track id=$trackId (${ref.trackGroup.getFormat(ref.trackIndex).language})")
        }
    }

    override fun selectSubtitleTrack(trackId: Int) {
        mainHandler.post {
            val ref = subtitleTrackRefs[trackId] ?: return@post
            val selector = trackSelector ?: return@post
            pendingSubtitlesEnabled = true
            selector.setParameters(
                selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(ref.trackGroup, ref.trackIndex))
                    .build()
            )
            PlaybackDiagnosticLog.record("TRACK", "Selected subtitle track id=$trackId")
        }
    }

    override fun disableSubtitles() {
        mainHandler.post {
            val selector = trackSelector ?: return@post
            pendingSubtitlesEnabled = false
            selector.setParameters(
                selector.buildUponParameters()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            )
            _state.update { it.copy(selectedSubtitleTrackId = null, subtitleCues = emptyList()) }
        }
    }

    override suspend fun addExternalSubtitle(uri: Uri): Boolean {
        val activeUri = currentUri ?: return false
        val mime = guessSubtitleMimeType(uri)
        val label = uri.lastPathSegment?.substringAfterLast('/') ?: "External subtitle"
        return withContext(Dispatchers.Main.immediate) {
            if (externalSubtitles.none { it.uri == uri }) {
                externalSubtitles += ExternalSubtitleEntry(uri = uri, mimeType = mime, label = label)
            }
            pendingSubtitlesEnabled = true
            selectNewestExternalSubtitleOnTracksChanged = true
            val snap = _state.value
            reopenSilentlyAtPosition(
                activeUri = activeUri,
                startPosMs = lastKnownPositionMs.coerceAtLeast(snap.positionMs),
                autoPlay = userWantsPlaying,
                decoderModeOverride = snap.decoderMode,
                caller = "ExternalSubtitle"
            )
            true
        }
    }

    override fun setAudioDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-10_000L, 10_000L)
        audioDelayProcessor.setDelayMs(clamped)
        _state.update { it.copy(audioDelayMs = clamped) }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-10_000L, 10_000L)
        nextTextRendererRef?.get()?.syncOffsetMilliseconds = clamped
        _state.update { it.copy(subtitleDelayMs = clamped) }
    }

    override fun setAudioOnlyMode(enabled: Boolean) {
        _state.update { it.copy(isAudioOnlyMode = enabled) }
        mainHandler.post {
            val selector = trackSelector ?: return@post
            selector.setParameters(
                selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, enabled)
                    .build()
            )
            val player = exoPlayer
            if (enabled) {
                player?.clearVideoSurface()
                attachedPlayerRef = null
                attachedSurfaceViewRef = null
                attachedSurfaceObj = null
            } else {
                attachSurfaceIfAllowed(player)
            }
        }
    }

    override suspend fun captureScreenshot(): Result<String> {
        if (isCurrentMediaPrivate) {
            return Result.failure(IllegalStateException("Screenshots are disabled inside Private Vault."))
        }
        val sv = surfaceViewRef?.get()
            ?: return Result.failure(IllegalStateException("Video surface is not attached."))
        val finalBitmap = withContext(Dispatchers.Main.immediate) {
            if (sv.width > 0 && sv.height > 0 && sv.holder.surface.isValid) {
                captureSurfaceViewBitmap(sv)
            } else {
                null
            }
        } ?: return Result.failure(IllegalStateException("No video frame available to capture."))

        return withContext(Dispatchers.IO) {
            try {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "OVSPlay_$timestamp.png"
                val resolver = appContext.contentResolver

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/OVSPlay")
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
            val bitmap = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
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
            } catch (_: Throwable) {
                bitmap.recycle()
                if (cont.isActive) cont.resume(null)
            }
            cont.invokeOnCancellation { runCatching { bitmap.recycle() } }
        }

    override suspend fun stop(caller: String) {
        withContext(Dispatchers.Main.immediate) {
            PlaybackDiagnosticLog.record("CMD", "stop caller=$caller")
            stopLoops()
            frameRefreshSafetyJob?.cancel()
            frameRefreshSafetyJob = null
            seekController.reset(0L)
            isSeekInFlight = false
            userWantsPlaying = false
            currentUri = null
            currentMimeType = null
            currentDirectFilePath = null
            externalSubtitles.clear()
            isCurrentMediaPrivate = false
            forceFfmpegAudioForUri = null
            audioTrackDisabledByStallGuard = false
            stallRecoveryStage = 0
            firstFrameRenderedForCurrentMedia = false
            hasTracksForCurrentMedia = false
            hasVideoDecoderForCurrentMedia = false
            clearPrivateSnapshots("Stop:$caller")
            exoPlayer?.apply {
                stop()
                clearMediaItems()
                clearVideoSurface()
            }
            attachedPlayerRef = null
            attachedSurfaceViewRef = null
            attachedSurfaceObj = null
            _state.update {
                PlaybackEngineState(
                    speed = it.speed,
                    aspectRatioMode = it.aspectRatioMode,
                    soundSettings = it.soundSettings,
                    softwareVolumePercent = it.softwareVolumePercent,
                    isMuted = it.isMuted
                )
            }
        }
    }

    override suspend fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        withContext(Dispatchers.Main.immediate) {
            stopLoops()
            frameRefreshSafetyJob?.cancel()
            releaseAudioEffects()
            exoPlayer?.apply {
                removeListener(playerListener)
                removeAnalyticsListener(analyticsListener)
                clearVideoSurface()
                release()
            }
            exoPlayer = null
            _activePlayer.value = null
            trackSelector = null
            attachedPlayerRef = null
            attachedSurfaceViewRef = null
            attachedSurfaceObj = null
        }
        engineScope.cancel()
    }

    private fun refreshTracksFromMedia3(tracks: Tracks) {
        val newAudioList = mutableListOf<AudioTrackInfo>()
        val newAudioMap = mutableMapOf<Int, TrackRef>()
        var selectedAudioId: Int? = null
        var audioIdCounter = 0

        val newSubList = mutableListOf<SubtitleTrackInfo>()
        val newSubMap = mutableMapOf<Int, TrackRef>()
        var selectedSubId: Int? = null
        var subIdCounter = 0

        for (group in tracks.groups) {
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val id = audioIdCounter++
                        val selected = group.isTrackSelected(i)
                        if (selected) selectedAudioId = id
                        newAudioMap[id] = TrackRef(group.mediaTrackGroup, i, C.TRACK_TYPE_AUDIO)
                        newAudioList += AudioTrackInfo(
                            id = id,
                            displayLabel = buildTrackLabel(fmt, "Audio #${id + 1}"),
                            language = fmt.language,
                            isSelected = selected
                        )
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val id = subIdCounter++
                        val selected = group.isTrackSelected(i)
                        if (selected) selectedSubId = id
                        newSubMap[id] = TrackRef(group.mediaTrackGroup, i, C.TRACK_TYPE_TEXT)
                        val isExt = externalSubtitles.any { ext ->
                            !fmt.label.isNullOrBlank() && fmt.label == ext.label
                        }
                        newSubList += SubtitleTrackInfo(
                            id = id,
                            displayLabel = buildTrackLabel(fmt, "Subtitle #${id + 1}"),
                            language = fmt.language,
                            isSelected = selected,
                            isExternal = isExt
                        )
                    }
                }
            }
        }

        audioTrackRefs = newAudioMap
        subtitleTrackRefs = newSubMap

        pendingInitialAudioTrackId?.let { targetId ->
            pendingInitialAudioTrackId = null
            if (targetId != selectedAudioId && newAudioMap.containsKey(targetId)) {
                selectAudioTrack(targetId)
            }
        }

        if (selectNewestExternalSubtitleOnTracksChanged && newSubList.isNotEmpty()) {
            selectNewestExternalSubtitleOnTracksChanged = false
            val newestExt = newSubList.lastOrNull { it.isExternal } ?: newSubList.last()
            selectSubtitleTrack(newestExt.id)
        } else {
            pendingInitialSubtitleTrackId?.let { targetId ->
                pendingInitialSubtitleTrackId = null
                if (pendingSubtitlesEnabled && targetId != selectedSubId && newSubMap.containsKey(targetId)) {
                    selectSubtitleTrack(targetId)
                }
            }
        }

        _state.update {
            it.copy(
                audioTracks = newAudioList,
                selectedAudioTrackId = selectedAudioId,
                subtitleTracks = newSubList,
                selectedSubtitleTrackId = if (pendingSubtitlesEnabled) selectedSubId else null,
                subtitleCues = if (!pendingSubtitlesEnabled || selectedSubId == null) emptyList() else it.subtitleCues
            )
        }
    }

    private fun extractVideoMetadata(format: Format) {
        val rawCodec = format.codecs ?: format.sampleMimeType
        val (profile, bitDepth) = resolveProfileAndBitDepth(format)
        val fps = format.frameRate.takeIf { it > 0f && it != Format.NO_VALUE.toFloat() }
        val bitrate = format.bitrate.takeIf { it > 0 && it != Format.NO_VALUE }?.toLong()
        _state.update {
            it.copy(
                containerFormat = format.containerMimeType ?: it.containerFormat,
                videoCodec = rawCodec ?: it.videoCodec,
                videoProfile = profile ?: it.videoProfile,
                videoBitDepth = bitDepth ?: it.videoBitDepth,
                frameRateFps = fps ?: it.frameRateFps,
                streamBitrateBps = bitrate ?: it.streamBitrateBps
            )
        }
    }

    private fun resolveProfileAndBitDepth(format: Format): Pair<String?, String?> {
        val mime = format.sampleMimeType.orEmpty().lowercase(Locale.US)
        val codecs = format.codecs.orEmpty().lowercase(Locale.US)
        val colorInfo = format.colorInfo
        val isHdrTransfer = colorInfo != null && (
            colorInfo.colorTransfer == C.COLOR_TRANSFER_ST2084 ||
                colorInfo.colorTransfer == C.COLOR_TRANSFER_HLG
            )
        val lumaBits = colorInfo?.lumaBitdepth ?: Format.NO_VALUE
        val bitDepth = when {
            lumaBits > 8 -> if (isHdrTransfer) "$lumaBits-bit HDR" else "$lumaBits-bit"
            isHdrTransfer -> "10-bit HDR"
            codecs.contains(".10") || codecs.startsWith("hev1.2") || codecs.startsWith("hvc1.2") -> "10-bit"
            mime.contains("hevc") || mime.contains("h264") -> "8-bit"
            else -> null
        }
        val profile = when {
            codecs.startsWith("hev1.2") || codecs.startsWith("hvc1.2") -> "Main 10"
            codecs.startsWith("hev1.1") || codecs.startsWith("hvc1.1") -> "Main"
            codecs.startsWith("avc1.64") -> "High"
            codecs.startsWith("avc1.4d") -> "Main"
            codecs.startsWith("avc1.42") -> "Baseline"
            else -> null
        }
        return profile to bitDepth
    }

    private fun updateDurationFromPlayer(player: ExoPlayer) {
        val rawDur = player.duration
        val resolved = if (rawDur != C.TIME_UNSET && rawDur > 0L) {
            rawDur
        } else {
            pendingFallbackDurationMs
        }
        if (resolved > 0L && _state.value.durationMs != resolved) {
            _state.update { it.copy(durationMs = resolved) }
        }
    }

    private fun mapPlaybackStatus(player: ExoPlayer, playbackState: Int): PlaybackStatus {
        return when (playbackState) {
            Player.STATE_IDLE -> if (_state.value.error != null) PlaybackStatus.ERROR else PlaybackStatus.IDLE
            Player.STATE_BUFFERING -> if (currentUri != null) PlaybackStatus.BUFFERING else PlaybackStatus.IDLE
            Player.STATE_READY -> if (player.isPlaying || player.playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED
            Player.STATE_ENDED -> PlaybackStatus.ENDED
            else -> _state.value.status
        }
    }

    private fun syncLoopsForState(status: PlaybackStatus) {
        if (status == PlaybackStatus.PLAYING || status == PlaybackStatus.BUFFERING || _state.value.isSeeking) {
            startPositionPolling()
        } else {
            positionPollJob?.cancel()
            positionPollJob = null
        }

        if (status == PlaybackStatus.BUFFERING && currentUri != null) {
            startBufferingDiagJob()
        } else {
            bufferingDiagJob?.cancel()
            bufferingDiagJob = null
        }

        if (status == PlaybackStatus.PLAYING && userWantsPlaying && !_state.value.isAudioOnlyMode && isForegroundActive) {
            startWatchdog()
        } else {
            watchdogJob?.cancel()
            watchdogJob = null
        }
    }

    private fun stopLoops() {
        positionPollJob?.cancel()
        positionPollJob = null
        bufferingDiagJob?.cancel()
        bufferingDiagJob = null
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun startPositionPolling() {
        if (positionPollJob?.isActive == true) return
        positionPollJob = engineScope.launch {
            while (true) {
                val player = exoPlayer
                if (player != null) {
                    val rawPos = player.currentPosition.takeIf { it != C.TIME_UNSET && it >= 0L } ?: lastKnownPositionMs
                    val pos = seekController.currentTrackingPositionMs(rawPos)
                    lastKnownPositionMs = pos
                    if (!seekController.hasQueuedSeek && !seekController.isInPostSeekIgnoreWindow()) {
                        lastValidPlaybackPosMs = pos
                    }
                    val bufferedPct = player.bufferedPercentage.toFloat().coerceIn(0f, 100f)
                    if (_state.value.positionMs != pos || _state.value.bufferingPercent != bufferedPct) {
                        _state.update { it.copy(positionMs = pos, bufferingPercent = bufferedPct) }
                    }
                }
                delay(100L)
            }
        }
    }

    private data class BufferingSnapshot(
        val playbackState: Int,
        val playWhenReady: Boolean,
        val isLoading: Boolean,
        val currentPositionMs: Long,
        val bufferedPositionMs: Long,
        val vQueued: Int,
        val vRendered: Int,
        val vDropped: Int,
        val aQueued: Int,
        val aRendered: Int,
        val aDropped: Int,
        val videoReady: Boolean,
        val audioReady: Boolean,
        val hasEnabledVideo: Boolean,
        val hasEnabledAudio: Boolean,
        val blockingAudioRenderer: String?,
        val unreadySummary: String,
        val renderersSummary: String
    )

    private suspend fun captureBufferingSnapshot(): BufferingSnapshot? =
        withContext(Dispatchers.Main.immediate) {
            val player = exoPlayer ?: return@withContext null
            val vc = player.videoDecoderCounters?.apply { ensureUpdated() }
            val ac = player.audioDecoderCounters?.apply { ensureUpdated() }
            var videoReady = false
            var audioReady = true
            var hasEnabledVideo = false
            var hasEnabledAudio = false
            var blockingAudioRenderer: String? = null
            val allList = mutableListOf<String>()
            val unreadyList = mutableListOf<String>()

            for (i in 0 until player.rendererCount) {
                val r = player.getRenderer(i)
                val rState = r.state
                val rReady = r.isReady
                val rEnded = r.isEnded
                val tLabel = when (r.trackType) {
                    C.TRACK_TYPE_VIDEO -> "V"
                    C.TRACK_TYPE_AUDIO -> "A"
                    C.TRACK_TYPE_TEXT -> "T"
                    else -> "T${r.trackType}"
                }
                allList += "${r.name}($tLabel:st=$rState,rdy=$rReady,end=$rEnded)"
                if (rState != Renderer.STATE_DISABLED && !rEnded) {
                    when (r.trackType) {
                        C.TRACK_TYPE_VIDEO -> {
                            hasEnabledVideo = true
                            if (rReady) videoReady = true
                        }
                        C.TRACK_TYPE_AUDIO -> {
                            hasEnabledAudio = true
                            if (!rReady) {
                                audioReady = false
                                blockingAudioRenderer = r.name
                            }
                        }
                    }
                    if (!rReady) {
                        unreadyList += "${r.name}($tLabel:st=$rState)"
                    }
                }
            }

            BufferingSnapshot(
                playbackState = player.playbackState,
                playWhenReady = player.playWhenReady,
                isLoading = player.isLoading,
                currentPositionMs = player.currentPosition,
                bufferedPositionMs = player.bufferedPosition,
                vQueued = vc?.queuedInputBufferCount ?: -1,
                vRendered = vc?.renderedOutputBufferCount ?: -1,
                vDropped = vc?.droppedBufferCount ?: -1,
                aQueued = ac?.queuedInputBufferCount ?: -1,
                aRendered = ac?.renderedOutputBufferCount ?: -1,
                aDropped = ac?.droppedBufferCount ?: -1,
                videoReady = videoReady,
                audioReady = audioReady,
                hasEnabledVideo = hasEnabledVideo,
                hasEnabledAudio = hasEnabledAudio,
                blockingAudioRenderer = blockingAudioRenderer,
                unreadySummary = unreadyList.joinToString(","),
                renderersSummary = allList.joinToString("; ")
            )
        }

    private fun startBufferingDiagJob() {
        if (bufferingDiagJob?.isActive == true) return
        val expectedSeq = mediaOpenSeq
        bufferingDiagJob = engineScope.launch {
            var videoReadySinceMs = 0L
            var lastDiagLogMs = 0L
            var lastStallSig = ""
            var stallSinceMs = 0L

            while (true) {
                delay(250L)
                if (mediaOpenSeq != expectedSeq) break
                val snap = captureBufferingSnapshot() ?: break
                if (snap.playbackState != Player.STATE_BUFFERING) break

                val stateSnapshot = _state.value
                val videoReadyOrFirstFrame = firstFrameRenderedForCurrentMedia ||
                    (snap.hasEnabledVideo && snap.videoReady) ||
                    (stateSnapshot.isAudioOnlyMode && hasTracksForCurrentMedia)

                if (!videoReadyOrFirstFrame) {
                    // Opening or probing a slow container (e.g. 7GB 4K MKV) before first frame/video ready:
                    // wait patiently without triggering buffering diagnostics or stall recovery.
                    continue
                }

                val now = SystemClock.elapsedRealtime()
                if (videoReadySinceMs == 0L) {
                    videoReadySinceMs = now
                }

                if (now - videoReadySinceMs >= 1_000L && (lastDiagLogMs == 0L || now - lastDiagLogMs >= 500L)) {
                    lastDiagLogMs = now
                    val msg = "state=${snap.playbackState} pwr=${snap.playWhenReady} loading=${snap.isLoading} " +
                        "bufPos=${snap.bufferedPositionMs}ms pos=${snap.currentPositionMs}ms " +
                        "vQ=${snap.vQueued}/vOut=${snap.vRendered}/vDrop=${snap.vDropped} " +
                        "aQ=${snap.aQueued}/aOut=${snap.aRendered}/aDrop=${snap.aDropped} " +
                        "audioSinkInit=$audioSinkInitialized underrun=$audioUnderrunCount " +
                        "blocking=[${snap.unreadySummary.ifEmpty { "none" }}] renderers=[${snap.renderersSummary}]"
                    PlaybackDiagnosticLog.record("BUFFER_DIAG", msg)
                    Log.w(DIAG_TAG, "BUFFER_DIAG $msg")
                }

                if (!userWantsPlaying || !isForegroundActive || isKeyguardBlocked || stateSnapshot.isSeeking) {
                    stallSinceMs = 0L
                    lastStallSig = ""
                    continue
                }

                val unreadyAudio = snap.hasEnabledAudio && !snap.audioReady
                val unreadyVideo = snap.hasEnabledVideo && !snap.videoReady
                if (!unreadyAudio && !unreadyVideo) {
                    stallSinceMs = 0L
                    lastStallSig = ""
                    continue
                }

                val sig = if (unreadyAudio && !unreadyVideo) {
                    "A:${snap.aQueued}:${snap.aRendered}:${snap.aDropped}:${snap.currentPositionMs}"
                } else {
                    "V:${snap.vQueued}:${snap.vRendered}:${snap.aQueued}:${snap.aRendered}:${snap.currentPositionMs}"
                }

                if (sig != lastStallSig) {
                    lastStallSig = sig
                    stallSinceMs = now
                    continue
                }

                if (now - stallSinceMs >= 2_000L) {
                    stallSinceMs = now
                    val activeUri = currentUri ?: break
                    val activeUriStr = activeUri.toString()
                    val resumePos = lastKnownPositionMs.coerceAtLeast(snap.currentPositionMs).coerceAtLeast(0L)

                    when {
                        unreadyAudio && !unreadyVideo &&
                            stateSnapshot.decoderMode != DecoderMode.SW &&
                            stallRecoveryStage < 1 &&
                            forceFfmpegAudioForUri != activeUriStr -> {
                            stallRecoveryStage = 1
                            forceFfmpegAudioForUri = activeUriStr
                            PlaybackDiagnosticLog.record(
                                "WATCHDOG",
                                "Dynamic stall guard Stage 1 (>=2s BUFFERING, blocking=${snap.blockingAudioRenderer}): forcing FFmpeg audio decoder"
                            )
                            reopenSilentlyAtPosition(
                                activeUri = activeUri,
                                startPosMs = resumePos,
                                autoPlay = true,
                                decoderModeOverride = stateSnapshot.decoderMode,
                                caller = "StallGuardForceFfmpegAudio"
                            )
                            break
                        }

                        stateSnapshot.decoderMode != DecoderMode.SW &&
                            !autoSwFallbackAttemptedForCurrentMedia &&
                            stallRecoveryStage < 2 -> {
                            stallRecoveryStage = 2
                            autoSwFallbackAttemptedForCurrentMedia = true
                            PlaybackDiagnosticLog.record(
                                "WATCHDOG",
                                "Dynamic stall guard Stage 2 (>=2s BUFFERING, unready=[${snap.unreadySummary}]): escalating to SW"
                            )
                            _perFileDecoderOverrideEvents.emit(activeUriStr to DecoderMode.SW)
                            _notices.tryEmit("Decoder stalled, switching to SW fallback...")
                            switchDecoderModeAndReopen(DecoderMode.SW, "StallGuardSwFallback")
                            break
                        }

                        unreadyAudio && snap.hasEnabledVideo &&
                            !audioTrackDisabledByStallGuard &&
                            stallRecoveryStage < 3 -> {
                            stallRecoveryStage = 3
                            audioTrackDisabledByStallGuard = true
                            PlaybackDiagnosticLog.record(
                                "WATCHDOG",
                                "Dynamic stall guard Stage 3: disabling undecodable audio track (${snap.blockingAudioRenderer})"
                            )
                            withContext(Dispatchers.Main.immediate) {
                                trackSelector?.let { selector ->
                                    selector.setParameters(
                                        selector.buildUponParameters()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                                            .build()
                                    )
                                }
                                exoPlayer?.playWhenReady = userWantsPlaying
                            }
                            _notices.tryEmit("Audio of this file could not be decoded")
                            break
                        }

                        else -> {
                            PlaybackDiagnosticLog.record(
                                "WATCHDOG",
                                "Dynamic stall guard: recovery stages exhausted (stage=$stallRecoveryStage blocking=[${snap.unreadySummary}])"
                            )
                            break
                        }
                    }
                }
            }
        }
    }

    private fun startWatchdog() {
        if (watchdogJob?.isActive == true) return
        watchdogJob = engineScope.launch {
            var lastPos = -1L
            var lastRendered = -1
            var stalledSinceMs = 0L
            while (true) {
                delay(500L)
                val player = exoPlayer ?: break
                val st = _state.value
                if (!userWantsPlaying || !isForegroundActive || isKeyguardBlocked ||
                    st.isAudioOnlyMode || st.isSeeking || st.status != PlaybackStatus.PLAYING
                ) {
                    stalledSinceMs = 0L
                    continue
                }
                val counters = player.videoDecoderCounters
                counters?.ensureUpdated()
                val rendered = counters?.renderedOutputBufferCount ?: 0
                val pos = player.currentPosition

                if (pos == lastPos && rendered == lastRendered) {
                    val now = SystemClock.elapsedRealtime()
                    if (stalledSinceMs == 0L) {
                        stalledSinceMs = now
                    } else if (now - stalledSinceMs >= 3_500L) {
                        PlaybackDiagnosticLog.record(
                            "WATCHDOG",
                            "Video render stalled >=3500ms (pos=${pos}ms rendered=$rendered dec=${activeVideoDecoderName ?: "?"})"
                        )
                        stalledSinceMs = 0L
                        if (st.decoderMode == DecoderMode.HW && !autoSwFallbackAttemptedForCurrentMedia) {
                            autoSwFallbackAttemptedForCurrentMedia = true
                            _notices.tryEmit("Video stalled in HW decoder, falling back to SW...")
                            switchDecoderModeAndReopen(DecoderMode.SW, "WatchdogStallFallback")
                            break
                        } else {
                            attachSurfaceIfAllowed(player)
                            player.setSeekParameters(SeekParameters.EXACT)
                            player.seekTo(pos.coerceAtLeast(0L))
                        }
                    }
                } else {
                    lastPos = pos
                    lastRendered = rendered
                    stalledSinceMs = 0L
                }
            }
        }
    }

    private fun buildTrackLabel(format: Format, fallback: String): String {
        val labelPart = format.label?.takeIf { it.isNotBlank() }
        val langPart = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }?.let { code ->
            Locale.forLanguageTag(code).displayLanguage.takeIf { it.isNotBlank() } ?: code.uppercase(Locale.US)
        }
        val codecPart = format.sampleMimeType?.substringAfter('/')?.uppercase(Locale.US)
        return when {
            labelPart != null && langPart != null && !labelPart.contains(langPart, ignoreCase = true) ->
                "$labelPart ($langPart)"
            labelPart != null -> labelPart
            langPart != null && codecPart != null -> "$langPart • $codecPart"
            langPart != null -> langPart
            codecPart != null -> "$fallback ($codecPart)"
            else -> fallback
        }
    }

    private fun guessSubtitleMimeType(uri: Uri): String {
        val path = uri.toString().lowercase(Locale.US)
        return when {
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".ttml") || path.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun guessContainerLabel(uri: Uri, directPath: String?, mimeType: String?): String? {
        val candidate = (directPath ?: uri.lastPathSegment).orEmpty().lowercase(Locale.US)
        return when {
            candidate.endsWith(".mkv") -> "Matroska (MKV)"
            candidate.endsWith(".mp4") -> "MP4"
            candidate.endsWith(".webm") -> "WebM"
            candidate.endsWith(".avi") -> "AVI"
            candidate.endsWith(".mov") -> "QuickTime (MOV)"
            candidate.endsWith(".ts") || candidate.endsWith(".m2ts") -> "MPEG-TS"
            !mimeType.isNullOrBlank() -> mimeType
            else -> null
        }
    }

    private fun mapMedia3Error(error: PlaybackException): PlaybackError {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                PlaybackError.MediaRemovedMidPlayback("This media file can no longer be found.")
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                PlaybackError.InvalidOrRevokedUri("Permission to open this file is missing or expired.")
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                PlaybackError.CorruptMedia("This media file appears damaged or truncated.")
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                PlaybackError.UnsupportedFormatOrCodec(
                    "Unable to decode this media file (${error.errorCodeName}). Try switching decoder mode."
                )
            else ->
                PlaybackError.DecoderFailure(
                    "Playback error (${error.errorCodeName}): ${error.localizedMessage ?: "unknown"}."
                )
        }
    }

    private fun computeScaledCaptureSize(srcW: Int, srcH: Int): Pair<Int, Int> {
        val maxEdge = 960
        if (srcW <= maxEdge && srcH <= maxEdge) return srcW to srcH
        val scale = maxEdge.toFloat() / maxOf(srcW, srcH).toFloat()
        return (srcW * scale).roundToInt().coerceAtLeast(1) to
            (srcH * scale).roundToInt().coerceAtLeast(1)
    }

    private fun logDetailedTracksDiagnostic(tracks: Tracks) {
        val ffmpegAvail = runCatching { FfmpegLibrary.isAvailable() }.getOrDefault(false)
        val header = "Tracks count=${tracks.groups.size} ffmpegAvail=$ffmpegAvail container=${_state.value.containerFormat ?: "?"}"
        PlaybackDiagnosticLog.record("FORMAT", header)
        Log.i(DIAG_TAG, "FORMAT $header")

        tracks.groups.forEachIndexed { groupIdx, group ->
            val typeStr = when (group.type) {
                C.TRACK_TYPE_VIDEO -> "VIDEO"
                C.TRACK_TYPE_AUDIO -> "AUDIO"
                C.TRACK_TYPE_TEXT -> "TEXT"
                C.TRACK_TYPE_IMAGE -> "IMAGE"
                C.TRACK_TYPE_METADATA -> "METADATA"
                else -> "TYPE_${group.type}"
            }
            for (i in 0 until group.length) {
                val fmt = group.getTrackFormat(i)
                val mime = fmt.sampleMimeType
                val supportCode = group.getTrackSupport(i)
                val supportStr = when (supportCode) {
                    C.FORMAT_HANDLED -> "HANDLED"
                    C.FORMAT_EXCEEDS_CAPABILITIES -> "EXCEEDS_CAPABILITIES"
                    C.FORMAT_UNSUPPORTED_SUBTYPE -> "UNSUPPORTED_SUBTYPE"
                    C.FORMAT_UNSUPPORTED_TYPE -> "UNSUPPORTED_TYPE"
                    C.FORMAT_UNSUPPORTED_DRM -> "UNSUPPORTED_DRM"
                    else -> "SUPPORT_$supportCode"
                }
                val codecInfos = if (!mime.isNullOrBlank() && (group.type == C.TRACK_TYPE_VIDEO || group.type == C.TRACK_TYPE_AUDIO)) {
                    runCatching {
                        MediaCodecUtil.getDecoderInfos(mime, false, false)
                            .take(4)
                            .joinToString(",") { "${it.name}(sw=${it.softwareOnly})" }
                    }.getOrElse { "queryErr:${it.message}" }
                } else {
                    ""
                }
                val ffSupported = if (!mime.isNullOrBlank()) {
                    runCatching { FfmpegLibrary.supportsFormat(mime) }.getOrDefault(false)
                } else {
                    false
                }
                val dims = if (group.type == C.TRACK_TYPE_VIDEO) {
                    "${fmt.width}x${fmt.height}@${fmt.frameRate}fps"
                } else {
                    "${fmt.channelCount}ch@${fmt.sampleRate}Hz"
                }
                val line = "Track[$groupIdx.$i] $typeStr mime=$mime codecs=${fmt.codecs} cMime=${fmt.containerMimeType} " +
                    "$dims initData=${fmt.initializationData.size} selected=${group.isTrackSelected(i)} " +
                    "supported=${group.isTrackSupported(i)} flag=$supportStr adaptive=${group.isAdaptiveSupported} " +
                    "ffmpeg=$ffSupported mc=[$codecInfos]"
                PlaybackDiagnosticLog.record("FORMAT", line)
                Log.i(DIAG_TAG, "FORMAT $line")
            }
        }
    }

    private fun buildCauseChain(throwable: Throwable?): String {
        if (throwable == null) return "none"
        val sb = StringBuilder()
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 5) {
            if (depth > 0) sb.append(" -> ")
            sb.append(cur::class.java.simpleName).append('(').append(cur.message ?: "").append(')')
            cur = cur.cause
            depth++
        }
        return sb.toString()
    }

    companion object {
        private const val DIAG_TAG = "OVSPlayMedia3"
    }
}

/**
 * Custom NextRenderersFactory integrating MediaCodec HW + NextLib FFmpeg audio/video fallback,
 * exposing NextTextRenderer subtitle offset control and custom PCM processors for channel routing & delay.
 */
@UnstableApi
private class OvsNextRenderersFactory(
    context: Context,
    private val decoderMode: DecoderMode,
    private val forceFfmpegAudio: Boolean,
    private val channelModeProcessor: ChannelModeAudioProcessor,
    private val audioDelayProcessor: AudioDelayAudioProcessor,
    private val onTextRendererCreated: (NextTextRenderer) -> Unit
) : NextRenderersFactory(context) {

    init {
        setEnableDecoderFallback(true)
        when (decoderMode) {
            DecoderMode.HW -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
                setMediaCodecSelector(MediaCodecSelector.DEFAULT)
            }
            DecoderMode.HW_COMPAT -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
                setMediaCodecSelector(MediaCodecSelector.PREFER_SOFTWARE)
            }
            DecoderMode.SW -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_PREFER)
            }
        }
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out
        )
        val ffmpegAvailable = runCatching { FfmpegLibrary.isAvailable() }.getOrDefault(false)
        val adapterFactory = getCodecAdapterFactory()
        for (i in out.indices) {
            if (out[i].javaClass == MediaCodecAudioRenderer::class.java) {
                out[i] = OvsMediaCodecAudioRenderer(
                    context = context,
                    codecAdapterFactory = adapterFactory,
                    mediaCodecSelector = mediaCodecSelector,
                    enableDecoderFallback = enableDecoderFallback,
                    eventHandler = eventHandler,
                    eventListener = eventListener,
                    audioSink = audioSink,
                    forceFfmpegAudio = forceFfmpegAudio,
                    ffmpegAvailable = ffmpegAvailable
                )
            }
        }
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean
    ): AudioSink {
        return runCatching<AudioSink> {
            DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(channelModeProcessor, audioDelayProcessor))
                .setEnableFloatOutput(false)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .build()
        }.getOrElse { err ->
            PlaybackDiagnosticLog.record("AUDIO", "Custom AudioSink fallback: ${err.message}")
            super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)
                ?: DefaultAudioSink.Builder(context).build()
        }
    }

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: android.os.Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>
    ) {
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        out.filterIsInstance<NextTextRenderer>().lastOrNull()?.let(onTextRendererCreated)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun shouldPreferFfmpegAudioDecoder(
    format: Format,
    ffmpegHandles: Boolean,
    forceFfmpegAudio: Boolean
): Boolean {
    if (!ffmpegHandles) return false
    if (forceFfmpegAudio) return true
    if (format.sampleMimeType == MimeTypes.AUDIO_AAC && format.initializationData.isEmpty()) return true
    if (format.channelCount <= 0) return true
    return false
}

@UnstableApi
private class OvsMediaCodecAudioRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    mediaCodecSelector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler,
    eventListener: AudioRendererEventListener,
    audioSink: AudioSink,
    private val forceFfmpegAudio: Boolean,
    private val ffmpegAvailable: Boolean
) : MediaCodecAudioRenderer(
    context,
    codecAdapterFactory,
    mediaCodecSelector,
    enableDecoderFallback,
    eventHandler,
    eventListener,
    audioSink
) {
    override fun supportsFormat(
        mediaCodecSelector: MediaCodecSelector,
        format: Format
    ): Int {
        val mime = format.sampleMimeType
        val ffmpegHandles = ffmpegAvailable &&
            !mime.isNullOrBlank() &&
            runCatching { FfmpegLibrary.supportsFormat(mime) }.getOrDefault(false)

        if (shouldPreferFfmpegAudioDecoder(format, ffmpegHandles, forceFfmpegAudio)) {
            val reason = when {
                forceFfmpegAudio -> "forced FFmpeg escalation"
                mime == MimeTypes.AUDIO_AAC && format.initializationData.isEmpty() -> "AAC with empty initData"
                else -> "0ch audio metadata"
            }
            PlaybackDiagnosticLog.record(
                "AUDIO",
                "Routing mime=$mime ch=${format.channelCount} initData=${format.initializationData.size} to FFmpeg ($reason)"
            )
            return RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
        }
        return super.supportsFormat(mediaCodecSelector, format)
    }
}

/**
 * Real-time 16-bit PCM channel router supporting Stereo / Mono / Left-only / Right-only.
 */
@UnstableApi
private class ChannelModeAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var channelMode: AudioChannelMode = AudioChannelMode.STEREO

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.bytesPerFrame <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val mode = channelMode
        val channels = inputAudioFormat.channelCount
        val out = replaceOutputBuffer(remaining).order(ByteOrder.LITTLE_ENDIAN)

        if (mode == AudioChannelMode.STEREO || channels != 2) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frameCount = remaining / 4
        for (i in 0 until frameCount) {
            val l = inputBuffer.getShort()
            val r = inputBuffer.getShort()
            when (mode) {
                AudioChannelMode.MONO -> {
                    val mono = ((l.toInt() + r.toInt()) / 2).toShort()
                    out.putShort(mono)
                    out.putShort(mono)
                }
                AudioChannelMode.LEFT -> {
                    out.putShort(l)
                    out.putShort(l)
                }
                AudioChannelMode.RIGHT -> {
                    out.putShort(r)
                    out.putShort(r)
                }
                AudioChannelMode.STEREO -> {
                    out.putShort(l)
                    out.putShort(r)
                }
            }
        }
        // Copy any trailing partial bytes if present
        while (inputBuffer.hasRemaining()) {
            out.put(inputBuffer.get())
        }
        out.flip()
    }
}

/**
 * Lightweight 16-bit PCM delay / advance processor for A/V sync slider (-10s .. +10s) and BT auto-sync.
 */
@UnstableApi
private class AudioDelayAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var delayMs: Long = 0L

    private var ringBuffer: ByteArray = ByteArray(0)
    private var ringReadPos: Int = 0
    private var ringWritePos: Int = 0
    private var ringBufferedBytes: Int = 0
    private var dropBytesRemaining: Long = 0L

    fun setDelayMs(ms: Long) {
        val clamped = ms.coerceIn(-10_000L, 10_000L)
        if (clamped == delayMs) return
        delayMs = clamped
        if (clamped < 0L) {
            val fmt = inputAudioFormat
            if (fmt.sampleRate > 0 && fmt.bytesPerFrame > 0) {
                dropBytesRemaining = ((abs(clamped) * fmt.sampleRate) / 1000L) * fmt.bytesPerFrame
            }
        } else {
            dropBytesRemaining = 0L
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.bytesPerFrame <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        resetDelayState()
    }

    override fun onReset() {
        resetDelayState()
        ringBuffer = ByteArray(0)
    }

    override fun onQueueEndOfStream() {
        val buffered = ringBufferedBytes
        if (buffered > 0) {
            val out = replaceOutputBuffer(buffered)
            drainRingTo(out, buffered)
            out.flip()
        }
    }

    private fun resetDelayState() {
        ringReadPos = 0
        ringWritePos = 0
        ringBufferedBytes = 0
        val currentDelay = delayMs
        val fmt = inputAudioFormat
        dropBytesRemaining = if (currentDelay < 0L && fmt.sampleRate > 0 && fmt.bytesPerFrame > 0) {
            ((abs(currentDelay) * fmt.sampleRate) / 1000L) * fmt.bytesPerFrame
        } else {
            0L
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val currentDelay = delayMs
        val fmt = inputAudioFormat
        if (currentDelay == 0L || fmt.bytesPerFrame <= 0) {
            // Drain any previously buffered samples first if user reset delay back to 0
            if (ringBufferedBytes > 0) {
                val out = replaceOutputBuffer(ringBufferedBytes + remaining)
                drainRingTo(out, ringBufferedBytes)
                out.put(inputBuffer)
                out.flip()
            } else {
                val out = replaceOutputBuffer(remaining)
                out.put(inputBuffer)
                out.flip()
            }
            return
        }

        if (currentDelay < 0L) {
            if (dropBytesRemaining > 0L) {
                val rawSkip = minOf(remaining.toLong(), dropBytesRemaining).toInt()
                val alignedSkip = (rawSkip / fmt.bytesPerFrame) * fmt.bytesPerFrame
                if (alignedSkip > 0) {
                    inputBuffer.position(inputBuffer.position() + alignedSkip)
                    dropBytesRemaining -= alignedSkip
                }
            }
            val left = inputBuffer.remaining()
            if (left > 0) {
                val out = replaceOutputBuffer(left)
                out.put(inputBuffer)
                out.flip()
            }
            return
        }

        // Positive delay: buffer targetDelayBytes in ring and emit zero-padded audio while filling
        val targetBytes = (((currentDelay * fmt.sampleRate) / 1000L) * fmt.bytesPerFrame)
            .toInt()
            .coerceAtMost(MAX_RING_BYTES)
        ensureRingCapacity(targetBytes + remaining + fmt.bytesPerFrame)

        // Append input to ring
        writeToRing(inputBuffer, remaining)

        if (ringBufferedBytes <= targetBytes) {
            // Still accumulating delay cushion: output silence of matching length to keep AudioTrack flowing smoothly
            val out = replaceOutputBuffer(remaining)
            for (i in 0 until remaining) out.put(0.toByte())
            out.flip()
        } else {
            val emitCount = (ringBufferedBytes - targetBytes).coerceAtLeast(0)
            val alignedEmit = (emitCount / fmt.bytesPerFrame) * fmt.bytesPerFrame
            if (alignedEmit > 0) {
                val out = replaceOutputBuffer(alignedEmit)
                drainRingTo(out, alignedEmit)
                out.flip()
            }
        }
    }

    private fun ensureRingCapacity(needed: Int) {
        if (ringBuffer.size >= needed) return
        val newCap = maxOf(needed, ringBuffer.size * 2).coerceAtMost(MAX_RING_BYTES * 2)
        val grown = ByteArray(newCap)
        if (ringBufferedBytes > 0) {
            val firstChunk = minOf(ringBufferedBytes, ringBuffer.size - ringReadPos)
            System.arraycopy(ringBuffer, ringReadPos, grown, 0, firstChunk)
            val secondChunk = ringBufferedBytes - firstChunk
            if (secondChunk > 0) {
                System.arraycopy(ringBuffer, 0, grown, firstChunk, secondChunk)
            }
        }
        ringBuffer = grown
        ringReadPos = 0
        ringWritePos = ringBufferedBytes
    }

    private fun writeToRing(src: ByteBuffer, count: Int) {
        val cap = ringBuffer.size
        if (cap == 0) return
        val first = minOf(count, cap - ringWritePos)
        src.get(ringBuffer, ringWritePos, first)
        val second = count - first
        if (second > 0) {
            src.get(ringBuffer, 0, second)
        }
        ringWritePos = (ringWritePos + count) % cap
        ringBufferedBytes = (ringBufferedBytes + count).coerceAtMost(cap)
    }

    private fun drainRingTo(dst: ByteBuffer, count: Int) {
        val toRead = minOf(count, ringBufferedBytes)
        val cap = ringBuffer.size
        if (toRead <= 0 || cap == 0) return
        val first = minOf(toRead, cap - ringReadPos)
        dst.put(ringBuffer, ringReadPos, first)
        val second = toRead - first
        if (second > 0) {
            dst.put(ringBuffer, 0, second)
        }
        ringReadPos = (ringReadPos + toRead) % cap
        ringBufferedBytes -= toRead
    }

    companion object {
        private const val MAX_RING_BYTES = 192_000 * 2 * 2 * 10 // ~7.6 MB ceiling for 10s
    }
}
