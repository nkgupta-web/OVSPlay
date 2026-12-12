package com.ovsplay.app.playback.engine

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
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
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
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
import androidx.media3.common.util.Util
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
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
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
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
import java.util.TreeMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Media3 (ExoPlayer) + NextLib FFmpeg playback engine backed by direct TextureView rendering.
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

    private val _externalAudioFailureEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val externalAudioFailureEvents: SharedFlow<String> =
        _externalAudioFailureEvents.asSharedFlow()

    private val _activePlayer = MutableStateFlow<Player?>(null)
    override val activePlayer: StateFlow<Player?> = _activePlayer.asStateFlow()

    private val channelModeProcessor = ChannelModeAudioProcessor()
    private val audioDelayProcessor = AudioDelayAudioProcessor()

    private var exoPlayer: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var builtForDecoderMode: DecoderMode? = null
    private var builtWithForceFfmpegAudio: Boolean = false
    private var nextTextRendererRef: WeakReference<NextTextRenderer>? = null
    private var audioSinkRef: WeakReference<AudioSink>? = null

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
    private var externalAudio: ExternalAudioTrackEntry? = null
    private var selectExternalAudioOnTracksChanged: Boolean = false
    private var activeMediaSourceFactory: DefaultMediaSourceFactory? = null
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

    private var textureViewRef: WeakReference<TextureView>? = null
    private var surfaceValid: Boolean = false
    private var surfaceWidth: Int = 0
    private var surfaceHeight: Int = 0
    private var attachedPlayerRef: WeakReference<ExoPlayer>? = null
    private var attachedTextureViewRef: WeakReference<TextureView>? = null
    private var attachedSurfaceObj: SurfaceTexture? = null
    @Volatile
    private var renderedFrameOnCurrentSurface: Boolean = false
    @Volatile
    private var surfaceGeneration: Long = 0L
    @Volatile
    private var pendingInitialSpeed: Float? = null
    private var resumeDecoderBounceAttempts: Int = 0
    private var resumeFrameWatchdogJob: Job? = null
    private var lastPipTransitionWallMs: Long = 0L
    private var lastSurfaceResyncWallMs: Long = 0L
    private var lastSurfaceResyncPosMs: Long = -1L
    @Volatile
    private var pendingDeferredInitialSeekMs: Long = -1L
    private var lastWatchdogSeekPosMs: Long = -1L

    @Volatile
    private var lastValidPlaybackPosMs: Long = 0L

    @Volatile
    private var lastKnownPositionMs: Long = 0L

    @Volatile
    private var lastKnownGoodPositionMs: Long = 0L

    @Volatile
    private var lastCapturedFrameBitmap: Bitmap? = null

    @Volatile
    private var lastCapturedFrameUri: Uri? = null

    @Volatile
    private var lastCapturedFramePosMs: Long = -1L

    private var lastSeekStartElapsedMs: Long = 0L
    private var lastSeekTargetMs: Long = -1L
    private var isSeekInFlight: Boolean = false
    @Volatile
    private var awaitingPostSeekVideoFrame: Boolean = false
    @Volatile
    private var holdingPlayWhenReadyForSeek: Boolean = false
    private var preSeekRenderedFrameCount: Int = -1
    private var autoSwFallbackAttemptedForCurrentMedia: Boolean = false
    private var outOfRangeRetryAttemptedForCurrentMedia: Boolean = false
    private var audioTrackDisabledByStallGuard: Boolean = false
    private var stallRecoveryStage: Int = 0
    private var videoCodecResetAttemptedForStall: Boolean = false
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
    private var corruptionProbeJob: Job? = null
    private var microGapPillClearJob: Job? = null

    private val corruptionProber by lazy {
        CorruptedMediaRecoveryProber(LargeFileContentDataSourceFactory(appContext))
    }
    private var activeRecoveryBudget: RecoveryBudget? = null
    private var lastRecoveryLandingPosMs: Long = -1L
    private var lastHandledBrokenPosMs: Long = -1L
    private var lastHandledBrokenUri: Uri? = null
    @Volatile
    private var hasNextMediaAvailable: Boolean = false

    private val seekController = SeekController(
        scope = engineScope,
        readStatus = { _state.value.status },
        readIsSeekable = { _state.value.isSeekable },
        readDurationMs = { _state.value.durationMs },
        readCurrentPositionMs = {
            if (isSeekInFlight && lastSeekTargetMs >= 0L) {
                lastSeekTargetMs
            } else {
                val playerPos = exoPlayer?.currentPosition?.takeIf { it != C.TIME_UNSET && it >= 0L }
                playerPos ?: lastKnownPositionMs.coerceAtLeast(_state.value.positionMs)
            }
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
        onExecuteSeek = { targetMs, fastSeek, preferPreviousSync ->
            executeSeekOnPlayer(
                targetMs = targetMs,
                fastSeek = fastSeek,
                preferPreviousSync = preferPreviousSync
            )
        },
        readIsSeekInFlight = { isSeekInFlight }
    )

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = exoPlayer ?: return
            updateDurationFromPlayer(player)
            maybeExecuteDeferredInitialSeek(player)
            val prevStatus = _state.value.status
            val newStatus = mapPlaybackStatus(player, playbackState)

            if (playbackState == Player.STATE_IDLE) {
                isSeekInFlight = false
                awaitingPostSeekVideoFrame = false
                seekController.markSeekSettled()
            }

            if (playbackState == Player.STATE_READY) {
                if (externalAudio != null && selectExternalAudioOnTracksChanged) {
                    val extTrack = _state.value.audioTracks.lastOrNull { it.isExternal }
                    if (extTrack != null) {
                        selectExternalAudioOnTracksChanged = false
                        pendingInitialAudioTrackId = null
                        selectAudioTrack(extTrack.id)
                    }
                }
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
                    if (!awaitingPostSeekVideoFrame || _state.value.isAudioOnlyMode) {
                        val latencyMs = (SystemClock.elapsedRealtime() - lastSeekStartElapsedMs).coerceAtLeast(0L)
                        PlaybackDiagnosticLog.record(
                            "SEEK",
                            "Media3 settled READY in ${latencyMs}ms target=${lastSeekTargetMs}ms pos=${player.currentPosition}ms"
                        )
                        isSeekInFlight = false
                        seekController.markSeekSettled()
                    }
                }
                if (!isSeekInFlight && seekController.hasQueuedSeek && (player.isCurrentMediaItemSeekable || _state.value.durationMs > 0L)) {
                    seekController.flushQueuedSeekIfReady()
                }
                if (userWantsPlaying && isForegroundActive && !isKeyguardBlocked && !player.playWhenReady &&
                    !isSeekInFlight && !awaitingPostSeekVideoFrame
                ) {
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
            maybeExecuteDeferredInitialSeek(player)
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
                val actualPosMs = newPosition.positionMs.coerceAtLeast(0L)
                PlaybackDiagnosticLog.record(
                    "SEEK",
                    "Discontinuity reason=$reason old=${oldPosition.positionMs}ms new=${actualPosMs}ms latency=${latency}ms"
                )
                val player = exoPlayer
                if (awaitingPostSeekVideoFrame && !_state.value.isAudioOnlyMode) {
                    val targetOrActual = lastSeekTargetMs.takeIf { it >= 0L } ?: actualPosMs
                    lastKnownPositionMs = targetOrActual
                    if (targetOrActual > 0L) lastKnownGoodPositionMs = targetOrActual
                } else {
                    if (actualPosMs > 0L || lastSeekTargetMs <= 0L) {
                        lastKnownPositionMs = actualPosMs
                        lastValidPlaybackPosMs = actualPosMs
                    }
                    if (actualPosMs > 0L) lastKnownGoodPositionMs = actualPosMs
                    if (player?.playbackState == Player.STATE_READY) {
                        isSeekInFlight = false
                        seekController.markSeekSettled()
                        if (seekController.hasQueuedSeek &&
                            (player.isCurrentMediaItemSeekable || _state.value.durationMs > 0L)
                        ) {
                            seekController.flushQueuedSeekIfReady()
                        }
                    }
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
            videoCodecResetAttemptedForStall = false
            resumeFrameWatchdogJob?.cancel()
            resumeFrameWatchdogJob = null
            val wasAwaitingPostSeekFrame = awaitingPostSeekVideoFrame
            val p = exoPlayer
            awaitingPostSeekVideoFrame = false
            val shouldResumeAfterSeekHold = holdingPlayWhenReadyForSeek
            holdingPlayWhenReadyForSeek = false
            if (shouldResumeAfterSeekHold && p != null && userWantsPlaying && isForegroundActive && !isKeyguardBlocked) {
                if (!p.playWhenReady) {
                    p.playWhenReady = true
                }
                p.play()
            }
            if (isSeekInFlight && wasAwaitingPostSeekFrame) {
                val latencyMs = (SystemClock.elapsedRealtime() - lastSeekStartElapsedMs).coerceAtLeast(0L)
                PlaybackDiagnosticLog.record(
                    "SEEK",
                    "Post-seek first video frame rendered in ${latencyMs}ms target=${lastSeekTargetMs}ms pos=${p?.currentPosition ?: -1L}ms"
                )
                isSeekInFlight = false
                seekController.markSeekSettled()
                if (p != null && seekController.hasQueuedSeek &&
                    (p.isCurrentMediaItemSeekable || _state.value.durationMs > 0L)
                ) {
                    seekController.flushQueuedSeekIfReady()
                }
            }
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
            exoPlayer?.let { p ->
                val mapped = mapPlaybackStatus(p, p.playbackState)
                if (_state.value.status != mapped) {
                    _state.update { it.copy(status = mapped) }
                    syncLoopsForState(mapped)
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTracksFromMedia3(tracks)
            exoPlayer?.let { maybeExecuteDeferredInitialSeek(it) }
        }

        override fun onCues(cueGroup: CueGroup) {
            val st = _state.value
            val activeCues = if (pendingSubtitlesEnabled && st.selectedSubtitleTrackId != null) {
                cueGroup.cues
            } else {
                emptyList()
            }
            val lines = activeCues.mapNotNull { cue ->
                cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            }
            _state.update { it.copy(subtitleCues = lines, subtitleCueObjects = activeCues) }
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

            val preservedPos = lastKnownGoodPositionMs
                .coerceAtLeast(lastKnownPositionMs)
                .coerceAtLeast(lastValidPlaybackPosMs)
                .coerceAtLeast(_state.value.positionMs)
                .coerceAtLeast(0L)
            lastKnownGoodPositionMs = preservedPos
            lastKnownPositionMs = preservedPos
            lastValidPlaybackPosMs = preservedPos
            lastSeekTargetMs = -1L

            val isDecoderError = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES

            val failedExternalAudio = externalAudio
            if (failedExternalAudio != null && activeUri != null) {
                externalAudio = null
                selectExternalAudioOnTracksChanged = false
                pendingInitialAudioTrackId = null
                isSeekInFlight = false
                awaitingPostSeekVideoFrame = false
                PlaybackDiagnosticLog.record(
                    "AUDIO",
                    "External audio playback failed (${error.errorCodeName}); detaching uri=${failedExternalAudio.uri} and restoring embedded audio"
                )
                _notices.tryEmit("Unable to play external audio. Restored embedded audio.")
                _externalAudioFailureEvents.tryEmit(failedExternalAudio.uri.toString())
                engineScope.launch {
                    reopenSilentlyAtPosition(
                        activeUri = activeUri,
                        startPosMs = preservedPos,
                        autoPlay = userWantsPlaying,
                        decoderModeOverride = _state.value.decoderMode,
                        forceRebuildPlayer = false,
                        caller = "ExternalAudioFallback"
                    )
                }
                return
            }

            if (error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE &&
                !outOfRangeRetryAttemptedForCurrentMedia &&
                activeUri != null
            ) {
                outOfRangeRetryAttemptedForCurrentMedia = true
                isSeekInFlight = false
                awaitingPostSeekVideoFrame = false
                seekController.reset(0L)
                lastKnownGoodPositionMs = 0L
                lastKnownPositionMs = 0L
                lastValidPlaybackPosMs = 0L
                PlaybackDiagnosticLog.record("ERROR", "2008 IO_READ_POSITION_OUT_OF_RANGE -> retrying once from 0ms")
                engineScope.launch {
                    mediaOpMutex.withLock {
                        val st = _state.value
                        openInternalLocked(
                            uri = activeUri,
                            mimeType = currentMimeType,
                            knownDurationMs = pendingFallbackDurationMs,
                            directFilePath = currentDirectFilePath,
                            startPositionMs = 0L,
                            initialSpeed = st.speed,
                            initialAspectRatio = st.aspectRatioMode,
                            initialSoundSettings = st.soundSettings,
                            subtitlesEnabled = pendingSubtitlesEnabled,
                            initialAudioDelayMs = st.audioDelayMs,
                            initialSubtitleDelayMs = st.subtitleDelayMs,
                            initialSoftwareVolumePercent = st.softwareVolumePercent,
                            initialMuted = st.isMuted,
                            initialAudioTrackId = st.selectedAudioTrackId,
                            initialSubtitleTrackId = st.selectedSubtitleTrackId,
                            decoderMode = st.decoderMode,
                            isPrivate = isCurrentMediaPrivate,
                            mediaTitle = currentMediaTitle,
                            mediaArtist = currentMediaArtist,
                            autoPlay = userWantsPlaying,
                            isNewMedia = false,
                            forceRebuildPlayer = false,
                            caller = "RetryOutOfRangeFromZero"
                        )
                    }
                }
                return
            }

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

            val isCorruptionCandidate = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                causeChain.contains("ParserException", ignoreCase = true) ||
                causeChain.contains("No valid varint length mask found", ignoreCase = true) ||
                causeChain.contains("IllegalStateException", ignoreCase = true)

            if (isCorruptionCandidate && activeUri != null) {
                if (handleCorruptedMediaError(activeUri, preservedPos, error)) {
                    return
                }
            }

            isSeekInFlight = false
            awaitingPostSeekVideoFrame = false
            seekController.markSeekSettled()
            userWantsPlaying = false
            val mappedError = mapMedia3Error(error)
            _state.update {
                it.copy(
                    status = PlaybackStatus.ERROR,
                    positionMs = preservedPos,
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
            _state.update {
                it.copy(isFfmpegAudioDecoder = decoderName.contains("ffmpeg", ignoreCase = true))
            }
            val msg = "Audio decoder initialized: $decoderName init=${initializationDurationMs}ms"
            PlaybackDiagnosticLog.record("DECODER", msg)
            Log.i(DIAG_TAG, "DECODER $msg")
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig
        ) {
            audioSinkInitialized = true
            val isPassthroughOrOffload = !Util.isEncodingLinearPcm(audioTrackConfig.encoding) || audioTrackConfig.offload
            _state.update { it.copy(isAudioPassthrough = isPassthroughOrOffload) }
            val msg = "AudioTrack initialized enc=${audioTrackConfig.encoding} offload=${audioTrackConfig.offload} chCfg=${audioTrackConfig.channelConfig} rate=${audioTrackConfig.sampleRate}Hz"
            PlaybackDiagnosticLog.record("AUDIO", msg)
            Log.i(DIAG_TAG, "AUDIO $msg")
        }

        override fun onAudioTrackReleased(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig
        ) {
            audioSinkInitialized = false
            _state.update { it.copy(isAudioPassthrough = false) }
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
                it.copy(
                    audioCodec = codecName ?: it.audioCodec,
                    audioChannelCount = format.channelCount.coerceAtLeast(0),
                    audioSampleRateHz = format.sampleRate.coerceAtLeast(0)
                )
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
        initialExternalAudioUri: Uri?,
        initialExternalAudioLabel: String?,
        initialExternalAudioMimeType: String?,
        initialExternalSubtitleUri: Uri?,
        initialExternalSubtitleLabel: String?,
        initialExternalSubtitleMimeType: String?,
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
                    initialExternalAudioUri = initialExternalAudioUri,
                    initialExternalAudioLabel = initialExternalAudioLabel,
                    initialExternalAudioMimeType = initialExternalAudioMimeType,
                    initialExternalSubtitleUri = initialExternalSubtitleUri,
                    initialExternalSubtitleLabel = initialExternalSubtitleLabel,
                    initialExternalSubtitleMimeType = initialExternalSubtitleMimeType,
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
        initialExternalAudioUri: Uri? = null,
        initialExternalAudioLabel: String? = null,
        initialExternalAudioMimeType: String? = null,
        initialExternalSubtitleUri: Uri? = null,
        initialExternalSubtitleLabel: String? = null,
        initialExternalSubtitleMimeType: String? = null,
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
            cancelCorruptionProbe("NewMedia")
            activeRecoveryBudget = null
            lastRecoveryLandingPosMs = -1L
            lastHandledBrokenPosMs = -1L
            lastHandledBrokenUri = null
            externalSubtitles.clear()
            if (initialExternalSubtitleUri != null) {
                val resolvedSubLabel = initialExternalSubtitleLabel
                    ?: ExternalSubtitleSupport.resolveDisplayName(appContext, initialExternalSubtitleUri)
                    ?: "External Subtitle"
                val resolvedSubMime = initialExternalSubtitleMimeType
                    ?: ExternalSubtitleSupport.guessMimeTypeFromExtension(
                        ExternalSubtitleSupport.extractExtension(resolvedSubLabel)
                    )
                    ?: MimeTypes.APPLICATION_SUBRIP
                externalSubtitles += ExternalSubtitleEntry(
                    uri = initialExternalSubtitleUri,
                    mimeType = resolvedSubMime,
                    label = resolvedSubLabel
                )
                selectNewestExternalSubtitleOnTracksChanged = true
            } else {
                selectNewestExternalSubtitleOnTracksChanged = false
            }
            if (initialExternalAudioUri != null) {
                val resolvedLabel = initialExternalAudioLabel
                    ?: ExternalAudioSupport.resolveDisplayName(appContext, initialExternalAudioUri)
                    ?: "External Audio"
                val resolvedMime = initialExternalAudioMimeType
                    ?: ExternalAudioSupport.guessMimeTypeFromExtension(
                        ExternalAudioSupport.extractExtension(resolvedLabel)
                    )
                val resolvedDurationMs = ExternalAudioSupport.resolveAudioDurationMs(appContext, initialExternalAudioUri)
                externalAudio = ExternalAudioTrackEntry(
                    uri = initialExternalAudioUri,
                    label = resolvedLabel,
                    mimeType = resolvedMime,
                    durationMs = resolvedDurationMs
                )
                selectExternalAudioOnTracksChanged = true
            } else {
                externalAudio = null
                selectExternalAudioOnTracksChanged = false
            }
            autoSwFallbackAttemptedForCurrentMedia = false
            outOfRangeRetryAttemptedForCurrentMedia = false
            audioTrackDisabledByStallGuard = false
            stallRecoveryStage = 0
            videoCodecResetAttemptedForStall = false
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

        if (isNewMedia || caller == "OpenMedia" || caller.startsWith("User")) {
            isForegroundActive = true
            isKeyguardBlocked = false
        }

        if (isPrivate) {
            clearPrivateSnapshots("OpenPrivate:$caller")
        }

        val rawStartMs = if (!isNewMedia && startPositionMs <= 0L && lastKnownGoodPositionMs > 0L) {
            lastKnownGoodPositionMs
        } else {
            startPositionMs.coerceAtLeast(0L)
        }
        val effectiveStartMs = if (knownDurationMs > 0L && rawStartMs > knownDurationMs) {
            (knownDurationMs - 2_000L).coerceAtLeast(0L)
        } else {
            rawStartMs
        }
        lastKnownPositionMs = effectiveStartMs
        lastValidPlaybackPosMs = effectiveStartMs
        if (isNewMedia || effectiveStartMs > 0L) {
            lastKnownGoodPositionMs = effectiveStartMs
        }
        isSeekInFlight = false
        awaitingPostSeekVideoFrame = false
        holdingPlayWhenReadyForSeek = false
        preSeekRenderedFrameCount = -1
        pendingDeferredInitialSeekMs = if (!isNewMedia && effectiveStartMs > 0L) effectiveStartMs else -1L
        if (isNewMedia) {
            lastSurfaceResyncWallMs = 0L
            lastSurfaceResyncPosMs = -1L
            lastWatchdogSeekPosMs = -1L
        }
        seekController.reset(initialPositionMs = effectiveStartMs)
        // Reset durationMs = 0L until Media3 inspects the active container so seeks never clamp against stale duration.
        val initAudioOnly = mimeType?.startsWith("audio/") == true

        userWantsPlaying = autoPlay
        channelModeProcessor.channelMode = initialSoundSettings.channelMode
        audioDelayProcessor.setDelayMs(
            initialAudioDelayMs.coerceIn(AudioDelayAudioProcessor.MIN_DELAY_MS, AudioDelayAudioProcessor.MAX_DELAY_MS)
        )
        nextTextRendererRef?.get()?.syncOffsetMilliseconds = initialSubtitleDelayMs.coerceIn(-10_000L, 10_000L)

        _state.update {
            it.copy(
                status = PlaybackStatus.OPENING,
                positionMs = effectiveStartMs,
                durationMs = 0L,
                bufferingPercent = 0f,
                isSeekable = false,
                speed = initialSpeed.coerceIn(0.25f, 4.0f),
                softwareVolumePercent = initialSoftwareVolumePercent.coerceIn(0, 200),
                isMuted = initialMuted,
                aspectRatioMode = initialAspectRatio,
                soundSettings = initialSoundSettings,
                audioTracks = emptyList(),
                selectedAudioTrackId = null,
                externalAudioUri = externalAudio?.uri?.toString(),
                externalAudioLabel = externalAudio?.label,
                externalAudioDurationMs = externalAudio?.durationMs ?: 0L,
                subtitleTracks = emptyList(),
                selectedSubtitleTrackId = null,
                externalSubtitleUri = externalSubtitles.lastOrNull()?.uri?.toString(),
                externalSubtitleLabel = externalSubtitles.lastOrNull()?.label,
                subtitleCues = emptyList(),
                subtitleCueObjects = emptyList(),
                audioDelayMs = initialAudioDelayMs.coerceIn(
                    AudioDelayAudioProcessor.MIN_DELAY_MS,
                    AudioDelayAudioProcessor.MAX_DELAY_MS
                ),
                isAudioPassthrough = false,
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
                audioChannelCount = if (isNewMedia) 0 else it.audioChannelCount,
                audioSampleRateHz = if (isNewMedia) 0 else it.audioSampleRateHz,
                isFfmpegAudioDecoder = if (isNewMedia) false else it.isFfmpegAudioDecoder,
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
            val player = ensurePlayerForDecoderMode(
                mode = resolvedMode,
                forceFfmpegAudio = forceFfmpegAudio,
                forceRebuild = forceRebuildPlayer
            )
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

            val targetSpeed = initialSpeed.coerceIn(0.25f, 4.0f)
            applyVolumeAndBoost(player, initialSoftwareVolumePercent, initialMuted)
            if (initAudioOnly) {
                pendingInitialSpeed = null
                val pitch = if (_state.value.pitchCorrectionEnabled) 1.0f else targetSpeed
                player.playbackParameters = PlaybackParameters(targetSpeed, pitch)
            } else {
                // Keep 1.0x until first video frame renders so cold mid-stream opens don't desync MediaCodec.
                pendingInitialSpeed = if (abs(targetSpeed - 1.0f) > 0.01f) targetSpeed else null
                player.playbackParameters = PlaybackParameters(1.0f)
            }
            applyAudioEqualizer(initialSoundSettings)
            attachSurfaceIfAllowed(player, forceReattach = true)

            val mediaItem = buildMediaItem(uri, mimeType)
            if (!isNewMedia && effectiveStartMs > 0L) {
                player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
            }
            val extAudio = externalAudio
            if (extAudio != null) {
                val mediaSource = buildMergedMediaSource(mediaItem, extAudio)
                if (effectiveStartMs > 0L) {
                    player.setMediaSource(mediaSource, effectiveStartMs)
                } else {
                    player.setMediaSource(mediaSource)
                }
            } else {
                if (effectiveStartMs > 0L) {
                    player.setMediaItem(mediaItem, effectiveStartMs)
                } else {
                    player.setMediaItem(mediaItem)
                }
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
                existing.playWhenReady = false
                existing.pause()
                existing.stop()
                existing.removeListener(playerListener)
                existing.removeAnalyticsListener(analyticsListener)
                (attachedTextureViewRef?.get() ?: textureViewRef?.get())?.let {
                    existing.clearVideoTextureView(it)
                } ?: existing.clearVideoSurface()
                existing.release()
            }
            exoPlayer = null
            attachedPlayerRef = null
            attachedTextureViewRef = null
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
                },
                onAudioSinkCreated = { sink ->
                    audioSinkRef = WeakReference(sink)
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

        val dataSourceFactory = LargeFileContentDataSourceFactory(appContext)
        val baseExtractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setMatroskaExtractorFlags(0)
        val extractorsFactory = object : ExtractorsFactory {
            override fun createExtractors(): Array<Extractor> {
                return wrapMkvExtractors(Uri.EMPTY, baseExtractorsFactory.createExtractors())
            }

            override fun createExtractors(
                uri: Uri,
                responseHeaders: Map<String, List<String>>
            ): Array<Extractor> {
                return wrapMkvExtractors(
                    uri,
                    baseExtractorsFactory.createExtractors(uri, responseHeaders)
                )
            }

            private fun wrapMkvExtractors(uri: Uri, extractors: Array<Extractor>): Array<Extractor> {
                return extractors.map { extractor ->
                    if (extractor is MatroskaExtractor) {
                        SeekableMkvExtractor(uri, dataSourceFactory, extractor)
                    } else {
                        extractor
                    }
                }.toTypedArray()
            }
        }

        // DefaultLoadControl requires minBufferMs >= max(bufferForPlaybackMs, bufferForPlaybackAfterRebufferMs)
        // and maxBufferMs >= minBufferMs.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                10_000, // minBufferMs: 10s cushion for 50-100 Mbps 4K HEVC bitrate spikes
                45_000, // maxBufferMs: 45s max readahead
                1_500,  // bufferForPlaybackMs: >=1.5s before READY after seek to avoid rebuffer loops
                2_500   // bufferForPlaybackAfterRebufferMs: 2.5s recovery cushion
            )
            .setTargetBufferBytes(64 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(5_000, true)
            .build()

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
        activeMediaSourceFactory = mediaSourceFactory

        val player = try {
            ExoPlayer.Builder(appContext, renderersFactory)
                .setMediaSourceFactory(mediaSourceFactory)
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
                    .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory))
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

        player.pauseAtEndOfMediaItems = false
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

    private fun buildMergedMediaSource(
        primaryItem: MediaItem,
        extAudio: ExternalAudioTrackEntry
    ): MediaSource {
        val factory = activeMediaSourceFactory
            ?: DefaultMediaSourceFactory(LargeFileContentDataSourceFactory(appContext)).also {
                activeMediaSourceFactory = it
            }
        val primarySource = factory.createMediaSource(primaryItem)
        val audioItem = MediaItem.Builder()
            .setUri(extAudio.uri)
            .setMediaId(ExternalAudioSupport.EXTERNAL_AUDIO_MEDIA_ID)
            .apply {
                if (!extAudio.mimeType.isNullOrBlank()) {
                    setMimeType(extAudio.mimeType)
                }
            }
            .build()
        val extAudioSource = factory.createMediaSource(audioItem)
        // adjustPeriodTimeOffsets = false, clipDurations = false so video duration is never altered
        // or terminated early if the external audio is shorter than the video.
        return MergingMediaSource(false, false, primarySource, extAudioSource)
    }

    private fun attachSurfaceIfAllowed(player: ExoPlayer?, forceReattach: Boolean = false) {
        val p = player ?: exoPlayer ?: return
        val sv = textureViewRef?.get()
        val audioOnly = _state.value.isAudioOnlyMode
        if (audioOnly) {
            if (attachedPlayerRef?.get() === p || attachedTextureViewRef != null) {
                (attachedTextureViewRef?.get() ?: sv)?.let { p.clearVideoTextureView(it) }
                    ?: p.clearVideoSurface()
                attachedPlayerRef = null
                attachedTextureViewRef = null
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
        if (sv != null && surfaceValid && sv.isAvailable) {
            val surface = sv.surfaceTexture ?: return
            val isSameBinding = attachedPlayerRef?.get() === p &&
                attachedTextureViewRef?.get() === sv &&
                attachedSurfaceObj === surface
            if (isSameBinding) {
                return
            }
            if (attachedSurfaceObj !== surface || forceReattach) {
                renderedFrameOnCurrentSurface = false
                surfaceGeneration++
            }
            p.setVideoTextureView(sv)
            attachedPlayerRef = WeakReference(p)
            attachedTextureViewRef = WeakReference(sv)
            attachedSurfaceObj = surface
            PlaybackDiagnosticLog.record(
                "SURFACE",
                "Attached ExoPlayer -> TextureView (${surfaceWidth}x${surfaceHeight}, force=$forceReattach, gen=$surfaceGeneration)"
            )
        }
    }

    override fun registerSurfaceView(textureView: TextureView) {
        mainHandler.post {
            textureViewRef = WeakReference(textureView)
            surfaceValid = textureView.isAvailable
            if (textureView.isAttachedToWindow && textureView.windowVisibility == android.view.View.VISIBLE) {
                isForegroundActive = true
            }
            if (surfaceValid) {
                surfaceWidth = textureView.width
                surfaceHeight = textureView.height
                attachSurfaceIfAllowed(exoPlayer, forceReattach = true)
            }
        }
    }

    override fun unregisterSurfaceView(textureView: TextureView) {
        mainHandler.post {
            if (textureViewRef?.get() === textureView) {
                resumeFrameWatchdogJob?.cancel()
                resumeFrameWatchdogJob = null
                renderedFrameOnCurrentSurface = false
                exoPlayer?.clearVideoTextureView(textureView)
                textureViewRef = null
                surfaceValid = false
                attachedPlayerRef = null
                attachedTextureViewRef = null
                attachedSurfaceObj = null
            }
        }
    }

    override fun onSurfaceViewCreated(textureView: TextureView, width: Int, height: Int) {
        mainHandler.post {
            textureViewRef = WeakReference(textureView)
            surfaceValid = textureView.isAvailable
            if (textureView.windowVisibility == android.view.View.VISIBLE) {
                isForegroundActive = true
            }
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
                val nowWall = SystemClock.elapsedRealtime()
                val inOrRecentPip = isInPipTransition || (nowWall - lastPipTransitionWallMs) < 4_000L
                if (!inOrRecentPip &&
                    !player.isPlaying &&
                    !isSeekInFlight &&
                    !_state.value.isSeeking &&
                    !seekController.hasQueuedSeek
                ) {
                    val curPos = player.currentPosition.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    val cooldownOk = (nowWall - lastSurfaceResyncWallMs) >= 6_000L
                    val posMovedEnough = lastSurfaceResyncPosMs < 0L || abs(curPos - lastSurfaceResyncPosMs) >= 5_000L
                    if (curPos > 0L && cooldownOk && posMovedEnough) {
                        lastSurfaceResyncWallMs = nowWall
                        lastSurfaceResyncPosMs = curPos
                        player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                        player.seekTo(curPos)
                        PlaybackDiagnosticLog.record(
                            "SURFACE",
                            "surfaceCreated mid-stream decoder keyframe resync seekTo=${curPos}ms"
                        )
                    }
                }
                if (userWantsPlaying || player.isPlaying) {
                    scheduleResumeVideoFrameWatchdog(player, gen)
                }
            }
        }
    }

    override fun onSurfaceViewChanged(textureView: TextureView, width: Int, height: Int, source: String) {
        mainHandler.post {
            textureViewRef = WeakReference(textureView)
            surfaceValid = textureView.isAvailable
            surfaceWidth = width
            surfaceHeight = height
            if (surfaceValid && (source == "surfaceTexture" || textureView.surfaceTexture !== attachedSurfaceObj)) {
                val surfaceChangedObj = textureView.surfaceTexture !== attachedSurfaceObj
                if (surfaceChangedObj || !renderedFrameOnCurrentSurface) {
                    attachSurfaceIfAllowed(exoPlayer, forceReattach = surfaceChangedObj)
                    val p = exoPlayer
                    if (p != null && (userWantsPlaying || p.isPlaying) && !_state.value.isAudioOnlyMode && !renderedFrameOnCurrentSurface) {
                        scheduleResumeVideoFrameWatchdog(p, surfaceGeneration)
                    }
                }
            }
        }
    }

    override fun onSurfaceViewDestroyed(textureView: TextureView) {
        mainHandler.post {
            if (textureViewRef?.get() === textureView) {
                surfaceValid = false
                renderedFrameOnCurrentSurface = false
                resumeFrameWatchdogJob?.cancel()
                resumeFrameWatchdogJob = null
                exoPlayer?.clearVideoTextureView(textureView)
                attachedPlayerRef = null
                attachedTextureViewRef = null
                attachedSurfaceObj = null
                PlaybackDiagnosticLog.record("SURFACE", "surfaceDestroyed -> clearVideoTextureView")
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
        holdingPlayWhenReadyForSeek = false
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

    private fun cancelPendingSeekAndWatchdogTimers() {
        resumeFrameWatchdogJob?.cancel()
        resumeFrameWatchdogJob = null
        frameRefreshSafetyJob?.cancel()
        frameRefreshSafetyJob = null
    }

    override fun seekTo(positionMs: Long, exact: Boolean) {
        cancelCorruptionProbe("UserSeek")
        isSeekInFlight = false
        awaitingPostSeekVideoFrame = false
        cancelPendingSeekAndWatchdogTimers()
        seekController.submitSeek(positionMs, exact = exact)
    }

    override fun seekRecovery(positionMs: Long) {
        cancelCorruptionProbe("SeekRecovery")
        isSeekInFlight = false
        awaitingPostSeekVideoFrame = false
        cancelPendingSeekAndWatchdogTimers()
        executeRecoverySkip(positionMs, autoPlay = true)
    }

    override fun dismissCorruptionRecoveryDialog() {
        cancelCorruptionProbe("DialogDismiss")
        isSeekInFlight = false
        awaitingPostSeekVideoFrame = false
        userWantsPlaying = false
        exoPlayer?.playWhenReady = false
        _state.update {
            it.copy(
                status = if (it.status == PlaybackStatus.ERROR) PlaybackStatus.PAUSED else it.status,
                userWantsPlaying = false,
                isSeeking = false,
                corruptionRecovery = CorruptionRecoveryState.Idle
            )
        }
    }

    override fun clearMicroGapHudPill() {
        microGapPillClearJob?.cancel()
        microGapPillClearJob = null
        if (_state.value.corruptionRecovery is CorruptionRecoveryState.MicroGapSkipped) {
            _state.update { it.copy(corruptionRecovery = CorruptionRecoveryState.Idle) }
        }
    }

    override fun setHasNextMedia(hasNext: Boolean) {
        hasNextMediaAvailable = hasNext
    }

    override fun scrubTo(positionMs: Long) {
        cancelCorruptionProbe("UserScrub")
        isSeekInFlight = false
        awaitingPostSeekVideoFrame = false
        cancelPendingSeekAndWatchdogTimers()
        seekController.submitLiveScrub(positionMs)
    }

    override fun accumulateDoubleTapSeek(stepDeltaMs: Long): Pair<Long, Long> {
        cancelCorruptionProbe("UserDoubleTap")
        isSeekInFlight = false
        awaitingPostSeekVideoFrame = false
        cancelPendingSeekAndWatchdogTimers()
        return seekController.submitAccumulatedDoubleTap(stepDeltaMs)
    }

    private fun cancelCorruptionProbe(reason: String) {
        if (corruptionProbeJob?.isActive == true) {
            PlaybackDiagnosticLog.record("RECOVERY", "Cancelled corruption probe ($reason)")
        }
        corruptionProbeJob?.cancel()
        corruptionProbeJob = null
        microGapPillClearJob?.cancel()
        microGapPillClearJob = null
        if (_state.value.corruptionRecovery !is CorruptionRecoveryState.Idle) {
            _state.update { it.copy(corruptionRecovery = CorruptionRecoveryState.Idle) }
        }
    }

    private fun handleCorruptedMediaError(
        activeUri: Uri,
        brokenPosMs: Long,
        error: PlaybackException
    ): Boolean {
        val currentRecovery = _state.value.corruptionRecovery
        val sameWindow = lastHandledBrokenUri == activeUri &&
            lastHandledBrokenPosMs >= 0L &&
            abs(brokenPosMs - lastHandledBrokenPosMs) <= 2_000L
        if (sameWindow && (
                corruptionProbeJob?.isActive == true ||
                    currentRecovery is CorruptionRecoveryState.PromptSkip ||
                    currentRecovery is CorruptionRecoveryState.CorruptedToEof
                )
        ) {
            PlaybackDiagnosticLog.record("RECOVERY", "Deduplicated corruption event at ${brokenPosMs}ms")
            return true
        }

        lastHandledBrokenUri = activeUri
        lastHandledBrokenPosMs = brokenPosMs

        val isMultiHop = lastRecoveryLandingPosMs >= 0L &&
            abs(brokenPosMs - lastRecoveryLandingPosMs) <= 2_000L &&
            activeRecoveryBudget != null
        val budget = if (isMultiHop) activeRecoveryBudget!! else RecoveryBudget().also {
            activeRecoveryBudget = it
        }

        isSeekInFlight = false
        awaitingPostSeekVideoFrame = false
        seekController.markSeekSettled()
        userWantsPlaying = false
        exoPlayer?.playWhenReady = false

        if (!budget.consumeHop()) {
            PlaybackDiagnosticLog.record(
                "RECOVERY",
                "Shared recovery budget exhausted (hops=${budget.totalHopsUsed()}, elapsed=${budget.elapsedMs()}ms, bytes=${budget.totalBytesScanned()}) at ${brokenPosMs}ms"
            )
            activeRecoveryBudget = null
            lastRecoveryLandingPosMs = -1L
            val isPipOrBg = isInPipTransition || !isForegroundActive
            _state.update {
                it.copy(
                    status = PlaybackStatus.PAUSED,
                    positionMs = brokenPosMs,
                    userWantsPlaying = false,
                    isSeeking = false,
                    error = null,
                    corruptionRecovery = if (isPipOrBg) {
                        CorruptionRecoveryState.Idle
                    } else {
                        CorruptionRecoveryState.CorruptedToEof(
                            brokenPosMs = brokenPosMs,
                            hasNextVideo = hasNextMediaAvailable
                        )
                    }
                )
            }
            syncLoopsForState(PlaybackStatus.PAUSED)
            return true
        }

        _state.update {
            it.copy(
                status = PlaybackStatus.PAUSED,
                positionMs = brokenPosMs,
                userWantsPlaying = false,
                isSeeking = false,
                error = null,
                corruptionRecovery = CorruptionRecoveryState.Probing(brokenPosMs)
            )
        }
        syncLoopsForState(PlaybackStatus.PAUSED)

        val durMs = _state.value.durationMs.takeIf { it > 0L } ?: pendingFallbackDurationMs
        val mime = currentMimeType
        PlaybackDiagnosticLog.record(
            "RECOVERY",
            "Starting isolated probe hop=${budget.totalHopsUsed()}/${budget.maxHops} brokenPos=${brokenPosMs}ms dur=${durMs}ms err=${error.errorCodeName}"
        )

        corruptionProbeJob?.cancel()
        corruptionProbeJob = engineScope.launch {
            val nextValidPosMs = corruptionProber.probeNextValidPosition(
                uri = activeUri,
                mimeType = mime,
                brokenPosMs = brokenPosMs,
                durationMs = durMs,
                budget = budget
            )
            if (isReleased.get() || currentUri != activeUri) return@launch

            val isPipOrBg = isInPipTransition || !isForegroundActive
            if (nextValidPosMs == null) {
                activeRecoveryBudget = null
                lastRecoveryLandingPosMs = -1L
                _state.update {
                    it.copy(
                        status = PlaybackStatus.PAUSED,
                        positionMs = brokenPosMs,
                        userWantsPlaying = false,
                        isSeeking = false,
                        corruptionRecovery = if (isPipOrBg) {
                            CorruptionRecoveryState.Idle
                        } else {
                            CorruptionRecoveryState.CorruptedToEof(
                                brokenPosMs = brokenPosMs,
                                hasNextVideo = hasNextMediaAvailable
                            )
                        }
                    )
                }
                return@launch
            }

            val gapMs = (nextValidPosMs - brokenPosMs).coerceAtLeast(0L)
            lastRecoveryLandingPosMs = nextValidPosMs
            if (isPipOrBg || gapMs < 3_000L) {
                if (!isPipOrBg && gapMs < 3_000L) {
                    val approxSec = String.format(Locale.US, "%.1fs", (gapMs / 1000.0).coerceAtLeast(0.1))
                    _state.update {
                        it.copy(
                            corruptionRecovery = CorruptionRecoveryState.MicroGapSkipped(
                                brokenPosMs = brokenPosMs,
                                nextValidPosMs = nextValidPosMs,
                                gapMs = gapMs,
                                message = "Skipped ~$approxSec damaged section"
                            )
                        )
                    }
                    microGapPillClearJob?.cancel()
                    microGapPillClearJob = engineScope.launch {
                        delay(3_000L)
                        clearMicroGapHudPill()
                    }
                } else {
                    _state.update { it.copy(corruptionRecovery = CorruptionRecoveryState.Idle) }
                }
                executeRecoverySkip(nextValidPosMs, autoPlay = true)
            } else {
                _state.update {
                    it.copy(
                        status = PlaybackStatus.PAUSED,
                        positionMs = brokenPosMs,
                        userWantsPlaying = false,
                        isSeeking = false,
                        corruptionRecovery = CorruptionRecoveryState.PromptSkip(
                            brokenPosMs = brokenPosMs,
                            nextValidPosMs = nextValidPosMs,
                            gapMs = gapMs,
                            hasNextVideo = hasNextMediaAvailable
                        )
                    )
                }
            }
        }
        return true
    }

    private fun executeRecoverySkip(targetMs: Long, autoPlay: Boolean) {
        val player = exoPlayer ?: return
        lastRecoveryLandingPosMs = targetMs
        lastKnownGoodPositionMs = targetMs.coerceAtLeast(0L)
        lastKnownPositionMs = targetMs.coerceAtLeast(0L)
        lastValidPlaybackPosMs = targetMs.coerceAtLeast(0L)
        userWantsPlaying = autoPlay
        if (_state.value.corruptionRecovery is CorruptionRecoveryState.PromptSkip ||
            _state.value.corruptionRecovery is CorruptionRecoveryState.CorruptedToEof ||
            _state.value.corruptionRecovery is CorruptionRecoveryState.Probing
        ) {
            _state.update { it.copy(corruptionRecovery = CorruptionRecoveryState.Idle) }
        }
        if (player.playerError == null &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackState != Player.STATE_ENDED
        ) {
            seekController.submitRecoverySeek(targetMs)
            if (autoPlay) {
                player.playWhenReady = true
            }
        } else {
            val applyRecovery = {
                if (!isReleased.get() && exoPlayer === player && currentUri != null) {
                    isSeekInFlight = true
                    lastSeekStartElapsedMs = SystemClock.elapsedRealtime()
                    lastSeekTargetMs = targetMs
                    player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                    player.seekTo(targetMs)
                    player.prepare()
                    player.playWhenReady = autoPlay
                    PlaybackDiagnosticLog.record(
                        "SEEK",
                        "Exec [SEEK_RECOVERY] target=${targetMs}ms (re-prepared after error)"
                    )
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                applyRecovery()
            } else {
                mainHandler.post(applyRecovery)
            }
        }
    }

    private fun executeSeekOnPlayer(
        targetMs: Long,
        fastSeek: Boolean,
        preferPreviousSync: Boolean = false
    ) {
        cancelPendingSeekAndWatchdogTimers()
        val player = exoPlayer ?: return
        val params = when {
            !fastSeek -> SeekParameters.EXACT
            preferPreviousSync -> SeekParameters.PREVIOUS_SYNC
            else -> SeekParameters.CLOSEST_SYNC
        }
        lastSeekStartElapsedMs = SystemClock.elapsedRealtime()
        lastSeekTargetMs = targetMs
        lastKnownGoodPositionMs = targetMs.coerceAtLeast(0L)
        isSeekInFlight = true
        val waitVideoFrame = !_state.value.isAudioOnlyMode
        awaitingPostSeekVideoFrame = waitVideoFrame
        preSeekRenderedFrameCount = player.videoDecoderCounters?.apply { ensureUpdated() }?.renderedOutputBufferCount ?: -1
        if (waitVideoFrame && _state.value.status != PlaybackStatus.BUFFERING) {
            _state.update { it.copy(status = PlaybackStatus.BUFFERING) }
            syncLoopsForState(PlaybackStatus.BUFFERING)
        }
        val applySeek = {
            if (!isReleased.get() && exoPlayer === player) {
                if (waitVideoFrame && userWantsPlaying) {
                    holdingPlayWhenReadyForSeek = true
                    if (player.playWhenReady) {
                        player.playWhenReady = false
                    }
                } else if (!waitVideoFrame) {
                    holdingPlayWhenReadyForSeek = false
                }
                player.setSeekParameters(params)
                player.seekTo(targetMs)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applySeek()
        } else {
            mainHandler.post(applySeek)
        }
    }

    override suspend fun retryWithSoftwareDecoder() {
        val activeUri = currentUri ?: return
        val brokenPos = lastKnownGoodPositionMs
            .coerceAtLeast(lastKnownPositionMs)
            .coerceAtLeast(_state.value.positionMs)

        // Preserve lastKnownGoodPositionMs (step back 5s if > 5s) instead of resetting to 0:00
        if (brokenPos > 0L && _state.value.decoderMode != DecoderMode.SW) {
            val safeResumePos = (brokenPos - 5_000L).coerceAtLeast(0L)
            lastKnownGoodPositionMs = safeResumePos
            lastKnownPositionMs = safeResumePos
            seekController.reset(safeResumePos)
            PlaybackDiagnosticLog.record("ERROR", "Retrying with SW decoder at safeResumePos=${safeResumePos}ms (broken=${brokenPos}ms) for $activeUri")
            switchDecoderModeAndReopen(DecoderMode.SW, "RetrySoftwareAtGoodPos")
            return
        }

        switchDecoderModeAndReopen(DecoderMode.SW, "RetrySoftware")
    }

    override suspend fun switchDecoderModeAndReopen(mode: DecoderMode, caller: String) {
        val activeUri = currentUri ?: return
        mediaOpMutex.withLock {
            withContext(Dispatchers.Main.immediate) {
                val livePos = exoPlayer?.currentPosition?.takeIf { it != C.TIME_UNSET && it >= 0L }
                val pos = (livePos ?: lastKnownGoodPositionMs)
                    .coerceAtLeast(lastKnownPositionMs)
                    .coerceAtLeast(_state.value.positionMs)
                val wasPlaying = userWantsPlaying || (exoPlayer?.isPlaying == true)
                cancelCorruptionProbe("DecoderModeSwitch:$caller")
                isSeekInFlight = false
                awaitingPostSeekVideoFrame = false
                seekController.reset(pos)
                exoPlayer?.let { p ->
                    runCatching {
                        p.playWhenReady = false
                        p.pause()
                    }
                }
                PlaybackDiagnosticLog.record(
                    "DECODER",
                    "Switching mode -> ${mode.label} caller=$caller at ${pos}ms wasPlaying=$wasPlaying"
                )
                reopenLocked(
                    activeUri = activeUri,
                    startPosMs = pos,
                    autoPlay = wasPlaying,
                    decoderModeOverride = mode,
                    forceRebuildPlayer = true,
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
        // Media3 uses TextureView exclusively for zero-copy 4K HDR/HEVC playback.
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
        val st = _state.value
        val isActivelyPlayingOrSeeking = userWantsPlaying ||
            exoPlayer?.isPlaying == true ||
            st.isSeeking ||
            isSeekInFlight ||
            seekController.hasQueuedSeek ||
            st.status == PlaybackStatus.PLAYING ||
            st.status == PlaybackStatus.BUFFERING ||
            st.status == PlaybackStatus.OPENING
        if (isActivelyPlayingOrSeeking) {
            return
        }
        val isIdleOrStopped = st.status == PlaybackStatus.IDLE || st.status == PlaybackStatus.ENDED
        if (!isIdleOrStopped) {
            return
        }

        val sv = textureViewRef?.get()
        val posNow = lastKnownPositionMs.coerceAtLeast(st.positionMs)
        if (!isForegroundActive && sv != null && sv.width > 0 && sv.height > 0 && sv.isAvailable) {
            val (capW, capH) = computeScaledCaptureSize(sv.width, sv.height)
            val bmp = runCatching { sv.getBitmap(capW, capH) }.getOrNull()
            if (bmp != null) {
                if (isCurrentMediaPrivate) {
                    bmp.recycle()
                    return
                }
                recordCapturedBitmap(
                    uri = activeUri,
                    posMs = posNow,
                    bitmap = bmp,
                    reason = "$reason:TextureBitmap",
                    applyOverlay = !isForegroundActive || !userWantsPlaying
                )
                return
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
        lastPipTransitionWallMs = SystemClock.elapsedRealtime()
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
                (attachedTextureViewRef?.get() ?: textureViewRef?.get())?.let { sv ->
                    exoPlayer?.clearVideoTextureView(sv)
                }
                attachedPlayerRef = null
                attachedTextureViewRef = null
                attachedSurfaceObj = null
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
                    if (!isSeekInFlight && !_state.value.isSeeking && !seekController.hasQueuedSeek) {
                        val posNow = player.currentPosition.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                        if (posNow > 0L && surfaceValid && !_state.value.isAudioOnlyMode) {
                            player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                            player.seekTo(posNow)
                        }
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
                if (!isSeekInFlight && !_state.value.isSeeking && !seekController.hasQueuedSeek) {
                    val posNow = player.currentPosition.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    if (posNow > 0L && surfaceValid && !_state.value.isAudioOnlyMode) {
                        player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                        player.seekTo(posNow)
                    }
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
        val clamped = LrcLyricsSupport.clampSpeed(speed)
        _state.update { it.copy(speed = clamped) }
        mainHandler.post {
            val pitch = if (_state.value.pitchCorrectionEnabled) 1.0f else clamped
            exoPlayer?.playbackParameters = PlaybackParameters(clamped, pitch)
        }
    }

    override fun setPitchCorrectionEnabled(enabled: Boolean) {
        _state.update { it.copy(pitchCorrectionEnabled = enabled) }
        mainHandler.post {
            val speed = _state.value.speed
            val pitch = if (enabled) 1.0f else speed
            exoPlayer?.playbackParameters = PlaybackParameters(speed, pitch)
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
        val apply = Runnable {
            val ref = audioTrackRefs[trackId] ?: return@Runnable
            val selector = trackSelector ?: return@Runnable
            selector.setParameters(
                selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setOverrideForType(TrackSelectionOverride(ref.trackGroup, ref.trackIndex))
                    .build()
            )
            PlaybackDiagnosticLog.record("TRACK", "Selected audio track id=$trackId (${ref.trackGroup.getFormat(ref.trackIndex).language})")
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run()
        } else {
            mainHandler.post(apply)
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
            _state.update {
                it.copy(
                    selectedSubtitleTrackId = null,
                    subtitleCues = emptyList(),
                    subtitleCueObjects = emptyList()
                )
            }
        }
    }

    override suspend fun addExternalSubtitle(uri: Uri, label: String?, mimeType: String?): Boolean {
        val activeUri = currentUri ?: return false
        val resolvedMime = mimeType ?: guessSubtitleMimeType(uri)
        val resolvedLabel = label?.takeIf { it.isNotBlank() }
            ?: ExternalSubtitleSupport.resolveDisplayName(appContext, uri)
            ?: "External subtitle"
        return withContext(Dispatchers.Main.immediate) {
            externalSubtitles.clear()
            externalSubtitles += ExternalSubtitleEntry(uri = uri, mimeType = resolvedMime, label = resolvedLabel)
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

    override suspend fun removeExternalSubtitle(): Boolean {
        val activeUri = currentUri ?: return false
        return withContext(Dispatchers.Main.immediate) {
            if (externalSubtitles.isEmpty()) return@withContext false
            externalSubtitles.clear()
            selectNewestExternalSubtitleOnTracksChanged = false
            pendingInitialSubtitleTrackId = null
            val snap = _state.value
            reopenSilentlyAtPosition(
                activeUri = activeUri,
                startPosMs = lastKnownPositionMs.coerceAtLeast(snap.positionMs),
                autoPlay = userWantsPlaying,
                decoderModeOverride = snap.decoderMode,
                caller = "RemoveExternalSubtitle"
            )
            true
        }
    }

    override suspend fun setExternalAudio(uri: Uri, label: String?, mimeType: String?): Boolean {
        val activeUri = currentUri ?: return false
        val resolvedLabel = label?.takeIf { it.isNotBlank() }
            ?: ExternalAudioSupport.resolveDisplayName(appContext, uri)
            ?: "External Audio"
        val resolvedMime = mimeType
            ?: ExternalAudioSupport.guessMimeTypeFromExtension(
                ExternalAudioSupport.extractExtension(resolvedLabel)
            )
        val resolvedDurationMs = withContext(Dispatchers.IO) {
            ExternalAudioSupport.resolveAudioDurationMs(appContext, uri)
        }
        return withContext(Dispatchers.Main.immediate) {
            // Single-slot replacement so duplicate external audio tracks never accumulate.
            externalAudio = ExternalAudioTrackEntry(
                uri = uri,
                label = resolvedLabel,
                mimeType = resolvedMime,
                durationMs = resolvedDurationMs
            )
            selectExternalAudioOnTracksChanged = true
            pendingInitialAudioTrackId = null
            val snap = _state.value
            reopenSilentlyAtPosition(
                activeUri = activeUri,
                startPosMs = lastKnownPositionMs.coerceAtLeast(snap.positionMs),
                autoPlay = userWantsPlaying,
                decoderModeOverride = snap.decoderMode,
                caller = "ExternalAudio"
            )
            true
        }
    }

    override suspend fun removeExternalAudio(): Boolean {
        val activeUri = currentUri ?: return false
        return withContext(Dispatchers.Main.immediate) {
            if (externalAudio == null) return@withContext false
            externalAudio = null
            selectExternalAudioOnTracksChanged = false
            pendingInitialAudioTrackId = null
            val snap = _state.value
            reopenSilentlyAtPosition(
                activeUri = activeUri,
                startPosMs = lastKnownPositionMs.coerceAtLeast(snap.positionMs),
                autoPlay = userWantsPlaying,
                decoderModeOverride = snap.decoderMode,
                caller = "RemoveExternalAudio"
            )
            true
        }
    }

    override fun setAudioDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(
            AudioDelayAudioProcessor.MIN_DELAY_MS,
            AudioDelayAudioProcessor.MAX_DELAY_MS
        )
        val previousDelayMs = audioDelayProcessor.getDelayMs()
        val changed = previousDelayMs != clamped
        audioDelayProcessor.setDelayMs(clamped)
        _state.update { it.copy(audioDelayMs = clamped) }
        if (changed) {
            mainHandler.post {
                val player = exoPlayer ?: return@post
                val playbackState = player.playbackState
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING) {
                    audioSinkRef?.get()?.let { sink ->
                        runCatching {
                            player.createMessage { _, _ ->
                                runCatching { sink.flush() }
                            }.send()
                        }
                    }
                    if (abs(clamped - previousDelayMs) >= 250L) {
                        player.seekTo(player.currentPosition)
                    }
                }
            }
        }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        val clamped = SubtitleCueSyncEngine.clampDelayMs(delayMs)
        val prev = _state.value.subtitleDelayMs
        nextTextRendererRef?.get()?.syncOffsetMilliseconds = clamped
        _state.update { it.copy(subtitleDelayMs = clamped) }
        if (clamped != prev) {
            mainHandler.post {
                val selector = trackSelector ?: return@post
                val selectedSubId = _state.value.selectedSubtitleTrackId
                if (!pendingSubtitlesEnabled || selectedSubId == null) return@post
                val ref = subtitleTrackRefs[selectedSubId] ?: return@post
                selector.setParameters(
                    selector.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                )
                mainHandler.post {
                    if (pendingSubtitlesEnabled && _state.value.selectedSubtitleTrackId == selectedSubId) {
                        selector.setParameters(
                            selector.buildUponParameters()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(ref.trackGroup, ref.trackIndex))
                                .build()
                        )
                    }
                }
            }
        }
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
                (attachedTextureViewRef?.get() ?: textureViewRef?.get())?.let {
                    player?.clearVideoTextureView(it)
                } ?: player?.clearVideoSurface()
                attachedPlayerRef = null
                attachedTextureViewRef = null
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
        val sv = textureViewRef?.get()
            ?: return Result.failure(IllegalStateException("Video surface is not attached."))
        val finalBitmap = withContext(Dispatchers.Main.immediate) {
            if (sv.width > 0 && sv.height > 0 && sv.isAvailable) {
                captureTextureViewBitmap(sv)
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

    private fun captureTextureViewBitmap(textureView: TextureView): Bitmap? =
        runCatching {
            val w = textureView.width
            val h = textureView.height
            if (w > 0 && h > 0 && textureView.isAvailable) {
                textureView.getBitmap(w, h)
            } else {
                null
            }
        }.getOrNull()

    override suspend fun stop(caller: String) {
        withContext(Dispatchers.Main.immediate) {
            PlaybackDiagnosticLog.record("CMD", "stop caller=$caller")
            stopLoops()
            cancelCorruptionProbe("Stop:$caller")
            activeRecoveryBudget = null
            lastRecoveryLandingPosMs = -1L
            lastHandledBrokenPosMs = -1L
            lastHandledBrokenUri = null
            frameRefreshSafetyJob?.cancel()
            frameRefreshSafetyJob = null
            seekController.reset(0L)
            isSeekInFlight = false
            awaitingPostSeekVideoFrame = false
            holdingPlayWhenReadyForSeek = false
            preSeekRenderedFrameCount = -1
            userWantsPlaying = false
            currentUri = null
            currentMimeType = null
            currentDirectFilePath = null
            externalSubtitles.clear()
            externalAudio = null
            selectExternalAudioOnTracksChanged = false
            isCurrentMediaPrivate = false
            forceFfmpegAudioForUri = null
            audioTrackDisabledByStallGuard = false
            stallRecoveryStage = 0
            videoCodecResetAttemptedForStall = false
            firstFrameRenderedForCurrentMedia = false
            hasTracksForCurrentMedia = false
            hasVideoDecoderForCurrentMedia = false
            clearPrivateSnapshots("Stop:$caller")
            exoPlayer?.apply {
                stop()
                clearMediaItems()
                (attachedTextureViewRef?.get() ?: textureViewRef?.get())?.let {
                    clearVideoTextureView(it)
                } ?: clearVideoSurface()
            }
            attachedPlayerRef = null
            attachedTextureViewRef = null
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
            cancelCorruptionProbe("Release")
            activeRecoveryBudget = null
            lastRecoveryLandingPosMs = -1L
            lastHandledBrokenPosMs = -1L
            lastHandledBrokenUri = null
            frameRefreshSafetyJob?.cancel()
            releaseAudioEffects()
            exoPlayer?.apply {
                removeListener(playerListener)
                removeAnalyticsListener(analyticsListener)
                (attachedTextureViewRef?.get() ?: textureViewRef?.get())?.let {
                    clearVideoTextureView(it)
                } ?: clearVideoSurface()
                release()
            }
            exoPlayer = null
            _activePlayer.value = null
            activeMediaSourceFactory = null
            trackSelector = null
            attachedPlayerRef = null
            attachedTextureViewRef = null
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

        val activeExtAudio = externalAudio
        val lastAudioGroupIndex = if (activeExtAudio != null) {
            tracks.groups.indexOfLast { it.type == C.TRACK_TYPE_AUDIO }
        } else {
            -1
        }

        for ((groupIndex, group) in tracks.groups.withIndex()) {
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    val isExtAudioGroup = activeExtAudio != null && groupIndex == lastAudioGroupIndex
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val id = audioIdCounter++
                        val selected = group.isTrackSelected(i)
                        if (selected) selectedAudioId = id
                        newAudioMap[id] = TrackRef(group.mediaTrackGroup, i, C.TRACK_TYPE_AUDIO)
                        val label = if (isExtAudioGroup) {
                            "External • ${activeExtAudio!!.label}"
                        } else {
                            buildTrackLabel(fmt, "Audio #${id + 1}")
                        }
                        newAudioList += AudioTrackInfo(
                            id = id,
                            displayLabel = label,
                            language = fmt.language,
                            isSelected = selected,
                            isExternal = isExtAudioGroup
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

        if (selectExternalAudioOnTracksChanged && newAudioList.isNotEmpty()) {
            val targetExt = newAudioList.lastOrNull { it.isExternal }
            if (targetExt != null) {
                selectExternalAudioOnTracksChanged = false
                pendingInitialAudioTrackId = null
                if (targetExt.id != selectedAudioId) {
                    selectAudioTrack(targetExt.id)
                }
            }
        } else {
            pendingInitialAudioTrackId?.let { targetId ->
                pendingInitialAudioTrackId = null
                if (targetId != selectedAudioId && newAudioMap.containsKey(targetId)) {
                    selectAudioTrack(targetId)
                }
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
                externalAudioUri = activeExtAudio?.uri?.toString(),
                externalAudioLabel = activeExtAudio?.label,
                externalAudioDurationMs = activeExtAudio?.durationMs ?: 0L,
                subtitleTracks = newSubList,
                selectedSubtitleTrackId = if (pendingSubtitlesEnabled) selectedSubId else null,
                externalSubtitleUri = externalSubtitles.lastOrNull()?.uri?.toString(),
                externalSubtitleLabel = externalSubtitles.lastOrNull()?.label,
                subtitleCues = if (!pendingSubtitlesEnabled || selectedSubId == null) emptyList() else it.subtitleCues,
                subtitleCueObjects = if (!pendingSubtitlesEnabled || selectedSubId == null) emptyList() else it.subtitleCueObjects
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

    private fun maybeExecuteDeferredInitialSeek(player: ExoPlayer) {
        val targetMs = pendingDeferredInitialSeekMs
        if (targetMs > 0L && player.isCurrentMediaItemSeekable) {
            pendingDeferredInitialSeekMs = -1L
            val curPos = player.currentPosition.takeIf { it != C.TIME_UNSET && it >= 0L } ?: 0L
            if (abs(curPos - targetMs) > 3_000L) {
                PlaybackDiagnosticLog.record(
                    "SEEK",
                    "Deferred initial seek target=${targetMs}ms cur=${curPos}ms"
                )
                player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                player.seekTo(targetMs)
            }
        }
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
            Player.STATE_READY -> when {
                awaitingPostSeekVideoFrame && !_state.value.isAudioOnlyMode -> PlaybackStatus.BUFFERING
                player.isPlaying || player.playWhenReady -> PlaybackStatus.PLAYING
                else -> PlaybackStatus.PAUSED
            }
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
                    if (awaitingPostSeekVideoFrame &&
                        !_state.value.isAudioOnlyMode &&
                        player.playbackState == Player.STATE_READY
                    ) {
                        val curRendered = player.videoDecoderCounters
                            ?.apply { ensureUpdated() }
                            ?.renderedOutputBufferCount ?: -1
                        val frameRendered = preSeekRenderedFrameCount >= 0 && curRendered > preSeekRenderedFrameCount
                        if (frameRendered) {
                            awaitingPostSeekVideoFrame = false
                            val shouldResumeAfterSeekHold = holdingPlayWhenReadyForSeek
                            holdingPlayWhenReadyForSeek = false
                            if (shouldResumeAfterSeekHold && userWantsPlaying && isForegroundActive && !isKeyguardBlocked) {
                                if (!player.playWhenReady) {
                                    player.playWhenReady = true
                                }
                                player.play()
                            }
                            if (isSeekInFlight) {
                                isSeekInFlight = false
                                seekController.markSeekSettled()
                                if (seekController.hasQueuedSeek &&
                                    (player.isCurrentMediaItemSeekable || _state.value.durationMs > 0L)
                                ) {
                                    seekController.flushQueuedSeekIfReady()
                                }
                            }
                            val mapped = mapPlaybackStatus(player, player.playbackState)
                            if (_state.value.status != mapped) {
                                _state.update { it.copy(status = mapped) }
                                syncLoopsForState(mapped)
                            }
                        }
                    }

                    val freezeClock = (awaitingPostSeekVideoFrame && !_state.value.isAudioOnlyMode) ||
                        _state.value.status == PlaybackStatus.BUFFERING
                    val rawPos = player.currentPosition.takeIf { it != C.TIME_UNSET && it >= 0L } ?: lastKnownPositionMs
                    val pos = if (freezeClock) {
                        lastSeekTargetMs.takeIf { isSeekInFlight && it >= 0L }
                            ?: _state.value.positionMs
                    } else {
                        seekController.currentTrackingPositionMs(rawPos)
                    }
                    lastKnownPositionMs = pos
                    if (pos > 0L) {
                        lastKnownGoodPositionMs = pos
                    }
                    if (!freezeClock && !seekController.hasQueuedSeek && !seekController.isInPostSeekIgnoreWindow()) {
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
            var videoKeyframeFlushAttempted = false

            while (true) {
                delay(250L)
                if (mediaOpenSeq != expectedSeq) break
                val snap = captureBufferingSnapshot() ?: break
                val stateSnapshot = _state.value
                val holdingPostSeekFrame = awaitingPostSeekVideoFrame && userWantsPlaying && !stateSnapshot.isAudioOnlyMode
                if (snap.playbackState != Player.STATE_BUFFERING && !holdingPostSeekFrame) break

                if (holdingPostSeekFrame &&
                    snap.playbackState == Player.STATE_READY &&
                    snap.videoReady &&
                    lastSeekStartElapsedMs > 0L &&
                    SystemClock.elapsedRealtime() - lastSeekStartElapsedMs >= 1_200L
                ) {
                    withContext(Dispatchers.Main.immediate) {
                        awaitingPostSeekVideoFrame = false
                        val shouldResume = holdingPlayWhenReadyForSeek
                        holdingPlayWhenReadyForSeek = false
                        if (shouldResume && userWantsPlaying && isForegroundActive && !isKeyguardBlocked) {
                            exoPlayer?.let { p ->
                                if (!p.playWhenReady) p.playWhenReady = true
                                p.play()
                            }
                        }
                        if (isSeekInFlight) {
                            isSeekInFlight = false
                            seekController.markSeekSettled()
                        }
                    }
                    break
                }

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

                val seekingRecently = stateSnapshot.isSeeking &&
                    seekController.millisSinceLastSeekExecute() < 2_500L
                if (!userWantsPlaying || !isForegroundActive || isKeyguardBlocked || seekingRecently) {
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
                    val resumePos = lastKnownGoodPositionMs
                        .coerceAtLeast(lastKnownPositionMs)
                        .coerceAtLeast(snap.currentPositionMs)
                        .coerceAtLeast(0L)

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

                        unreadyVideo && !videoKeyframeFlushAttempted &&
                            !videoCodecResetAttemptedForStall &&
                            stateSnapshot.decoderMode != DecoderMode.SW -> {
                            videoKeyframeFlushAttempted = true
                            stallSinceMs = now
                            val retryPosMs = (resumePos - 10_000L).coerceAtLeast(0L)
                            PlaybackDiagnosticLog.record(
                                "WATCHDOG",
                                "Dynamic stall guard: unready video in BUFFERING (vQ=${snap.vQueued}, vOut=${snap.vRendered}) -> stepping back to ${retryPosMs}ms via PREVIOUS_SYNC"
                            )
                            withContext(Dispatchers.Main.immediate) {
                                exoPlayer?.let { p ->
                                    isSeekInFlight = false
                                    seekController.markSeekSettled()
                                    lastKnownPositionMs = retryPosMs
                                    attachSurfaceIfAllowed(p)
                                    p.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                                    p.seekTo(retryPosMs)
                                }
                            }
                        }

                        unreadyVideo && videoKeyframeFlushAttempted &&
                            !videoCodecResetAttemptedForStall &&
                            stateSnapshot.decoderMode != DecoderMode.SW -> {
                            videoCodecResetAttemptedForStall = true
                            stallSinceMs = now
                            val retryPosMs = (resumePos - 10_000L).coerceAtLeast(0L)
                            PlaybackDiagnosticLog.record(
                                "WATCHDOG",
                                "Dynamic stall guard: video still unready after retry (vQ=${snap.vQueued}, vOut=${snap.vRendered}) -> resetting video codec and seeking to ${retryPosMs}ms"
                            )
                            withContext(Dispatchers.Main.immediate) {
                                exoPlayer?.let { p ->
                                    isSeekInFlight = false
                                    seekController.markSeekSettled()
                                    lastKnownPositionMs = retryPosMs
                                    p.stop()
                                    attachSurfaceIfAllowed(p, forceReattach = true)
                                    p.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                                    p.seekTo(retryPosMs)
                                    p.prepare()
                                    p.playWhenReady = userWantsPlaying
                                }
                            }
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
            var keyframeFlushAttemptedForStall = false
            while (true) {
                delay(500L)
                val player = exoPlayer ?: break
                val st = _state.value
                if (!userWantsPlaying || !isForegroundActive || isKeyguardBlocked ||
                    st.isAudioOnlyMode || st.isSeeking || isSeekInFlight || st.status != PlaybackStatus.PLAYING
                ) {
                    stalledSinceMs = 0L
                    keyframeFlushAttemptedForStall = false
                    continue
                }
                val counters = player.videoDecoderCounters
                counters?.ensureUpdated()
                val rendered = counters?.renderedOutputBufferCount ?: 0
                val pos = player.currentPosition

                // Detect frozen video even if audio keeps playing (pos advances while rendered stays stuck).
                if (rendered == lastRendered && (pos == lastPos || lastRendered >= 0)) {
                    val now = SystemClock.elapsedRealtime()
                    val postSeekGraceElapsed = lastSeekStartElapsedMs == 0L || (now - lastSeekStartElapsedMs) >= 4_500L
                    val movedFromLastWatchdogSeek = lastWatchdogSeekPosMs < 0L || abs(pos - lastWatchdogSeekPosMs) >= 5_000L
                    if (stalledSinceMs == 0L) {
                        stalledSinceMs = now
                    } else if (rendered <= lastRendered &&
                        postSeekGraceElapsed &&
                        movedFromLastWatchdogSeek &&
                        !keyframeFlushAttemptedForStall &&
                        now - stalledSinceMs >= 4_500L
                    ) {
                        keyframeFlushAttemptedForStall = true
                        stalledSinceMs = now
                        lastWatchdogSeekPosMs = pos.coerceAtLeast(0L)
                        PlaybackDiagnosticLog.record(
                            "WATCHDOG",
                            "Video render frozen >=4500ms (pos=${pos}ms rendered=$rendered dec=${activeVideoDecoderName ?: "?"}) -> flushing codec via PREVIOUS_SYNC"
                        )
                        attachSurfaceIfAllowed(player)
                        player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                        player.seekTo(pos.coerceAtLeast(0L))
                    } else if (keyframeFlushAttemptedForStall && now - stalledSinceMs >= 2_500L) {
                        PlaybackDiagnosticLog.record(
                            "WATCHDOG",
                            "Video render still stalled after keyframe flush (pos=${pos}ms rendered=$rendered dec=${activeVideoDecoderName ?: "?"})"
                        )
                        stalledSinceMs = 0L
                        keyframeFlushAttemptedForStall = false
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
                    keyframeFlushAttemptedForStall = false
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
            langPart != null && codecPart != null -> "$langPart â€¢ $codecPart"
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
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                PlaybackError.InvalidOrRevokedUri("Permission to open this file is missing or expired.")
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                PlaybackError.CorruptMedia("This file appears empty, truncated, or unreadable from the saved position.")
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
    private val onTextRendererCreated: (NextTextRenderer) -> Unit,
    private val onAudioSinkCreated: (AudioSink) -> Unit
) : NextRenderersFactory(context) {

    init {
        setEnableDecoderFallback(true)
        when (decoderMode) {
            DecoderMode.HW -> {
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
                setMediaCodecSelector(MediaCodecSelector.DEFAULT)
            }
            DecoderMode.HW_COMPAT -> {
                // HW+ mode: MediaCodec HW Video + FFmpeg Audio (FfmpegAudioRenderer)
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
                setMediaCodecSelector(MediaCodecSelector.DEFAULT)
            }
            DecoderMode.SW -> {
                // SW mode: FFmpeg Video + FFmpeg Audio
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
                    forceFfmpegAudio = forceFfmpegAudio || decoderMode == DecoderMode.HW_COMPAT,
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
                .also(onAudioSinkCreated)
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
private val FFMPEG_FALLBACK_AUDIO_MIMES: Set<String> = setOf(
    MimeTypes.AUDIO_AC3,
    MimeTypes.AUDIO_E_AC3,
    MimeTypes.AUDIO_E_AC3_JOC,
    MimeTypes.AUDIO_DTS,
    MimeTypes.AUDIO_DTS_HD,
    MimeTypes.AUDIO_DTS_EXPRESS,
    MimeTypes.AUDIO_FLAC
)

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
        val superSupport = super.supportsFormat(mediaCodecSelector, format)
        if (ffmpegHandles &&
            mime in FFMPEG_FALLBACK_AUDIO_MIMES &&
            RendererCapabilities.getFormatSupport(superSupport) != C.FORMAT_HANDLED
        ) {
            PlaybackDiagnosticLog.record(
                "AUDIO",
                "Routing hardware-unsupported mime=$mime to FfmpegAudioRenderer"
            )
            return RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
        }
        return superSupport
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
 * 64-bit seekable DataSource for `content://` URIs backed by [ParcelFileDescriptor],
 * `Os.fstat`, and `Os.pread` so >4GB MKV files can seek to trailing `SeekHead` / `Cues`
 * without 32-bit offset overflow or `FileInputStream.skip` failures.
 * Falls back cleanly to [DefaultDataSource] for non-seekable or non-content URIs.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class LargeFileContentDataSourceFactory(
    context: Context
) : DataSource.Factory {
    private val appContext = context.applicationContext
    private val defaultFactory = DefaultDataSource.Factory(appContext)

    override fun createDataSource(): DataSource {
        return LargeFileContentDataSource(appContext, defaultFactory.createDataSource())
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private class LargeFileContentDataSource(
    private val context: Context,
    private val fallbackDataSource: DataSource
) : BaseDataSource(/* isNetwork = */ false) {

    private var pfd: ParcelFileDescriptor? = null
    private var currentUri: Uri? = null
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = 0L
    private var openedDirectFd: Boolean = false
    private var usingFallback: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        currentUri = uri

        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            val openedPfd = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")
            }.getOrNull()

            if (openedPfd != null) {
                val stat = runCatching { Os.fstat(openedPfd.fileDescriptor) }.getOrNull()
                val seekCheck = runCatching {
                    Os.lseek(openedPfd.fileDescriptor, 0L, OsConstants.SEEK_CUR)
                }.isSuccess

                if (stat != null && OsConstants.S_ISREG(stat.st_mode) && seekCheck && stat.st_size >= 0L) {
                    val fileSize = stat.st_size
                    if (dataSpec.position > fileSize) {
                        runCatching { openedPfd.close() }
                        throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
                    }
                    transferInitializing(dataSpec)
                    pfd = openedPfd
                    openedDirectFd = true
                    usingFallback = false
                    currentPosition = dataSpec.position
                    val available = fileSize - dataSpec.position
                    bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                        minOf(dataSpec.length, available)
                    } else {
                        available
                    }
                    transferStarted(dataSpec)
                    return bytesRemaining
                } else {
                    runCatching { openedPfd.close() }
                }
            }
        }

        usingFallback = true
        openedDirectFd = false
        return fallbackDataSource.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (usingFallback) {
            return fallbackDataSource.read(buffer, offset, length)
        }
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val fd = pfd?.fileDescriptor ?: return C.RESULT_END_OF_INPUT
        val toRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), bytesRemaining).toInt()
        }

        var bytesRead = 0
        while (true) {
            try {
                bytesRead = Os.pread(fd, buffer, offset, toRead, currentPosition)
                break
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.EINTR && !Thread.currentThread().isInterrupted) {
                    continue
                }
                throw IOException("Os.pread failed at offset=$currentPosition", e)
            }
        }

        if (bytesRead <= 0) {
            return C.RESULT_END_OF_INPUT
        }
        currentPosition += bytesRead
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= bytesRead
        }
        bytesTransferred(bytesRead)
        return bytesRead
    }

    override fun getUri(): Uri? {
        return if (usingFallback) fallbackDataSource.uri else currentUri
    }

    override fun getResponseHeaders(): Map<String, List<String>> {
        return if (usingFallback) fallbackDataSource.responseHeaders else emptyMap()
    }

    override fun close() {
        currentUri = null
        if (usingFallback) {
            usingFallback = false
            fallbackDataSource.close()
            return
        }
        try {
            pfd?.close()
        } catch (e: IOException) {
            throw IOException("Failed to close ParcelFileDescriptor", e)
        } finally {
            pfd = null
            if (openedDirectFd) {
                openedDirectFd = false
                transferEnded()
            }
        }
    }
}

/**
 * Wraps [MatroskaExtractor] to provide MX-Player-grade seeking on unindexed / corrupt-SeekHead MKVs:
 * - Zero interference when [MatroskaExtractor] already emits a seekable [SeekMap].
 * - Otherwise wraps unseekable finite-duration [SeekMap]s in [ClusterBinarySearchSeekMap] using
 *   EBML Cluster (`0x1F43B675`) + Timecode (`0xE7`) binary search over [LargeFileContentDataSource].
 * - Recovers cleanly from post-seek mid-cluster [ParserException] / [IllegalStateException] by
 *   scanning forward to the next valid Cluster header and returning [Extractor.RESULT_SEEK].
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class SeekableMkvExtractor(
    private val uri: Uri,
    private val dataSourceFactory: DataSource.Factory,
    private val delegate: MatroskaExtractor
) : Extractor {

    private var observedInputLength: Long = C.LENGTH_UNSET.toLong()
    private var activeBinarySeekMap: ClusterBinarySearchSeekMap? = null
    private var postSeekRecoveryBudget: Int = 0
    private var lastRecoveryOffset: Long = -1L

    override fun sniff(input: ExtractorInput): Boolean {
        if (input.length > 0L) {
            observedInputLength = input.length
        }
        return delegate.sniff(input)
    }

    override fun init(output: ExtractorOutput) {
        val wrappedOutput = object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output.track(id, type)

            override fun endTracks() = output.endTracks()

            override fun seekMap(seekMap: SeekMap) {
                if (seekMap.isSeekable) {
                    activeBinarySeekMap = null
                    output.seekMap(seekMap)
                    return
                }

                val durationUs = seekMap.durationUs
                if (durationUs <= 0L || durationUs == C.TIME_UNSET || uri == Uri.EMPTY) {
                    output.seekMap(seekMap)
                    return
                }

                val resolvedLength = observedInputLength.takeIf { it > 0L }
                    ?: ClusterBinarySearchSeekMap.queryLength(dataSourceFactory, uri)

                if (resolvedLength <= 0L) {
                    output.seekMap(seekMap)
                    return
                }

                val clusterSeekMap = ClusterBinarySearchSeekMap(
                    uri = uri,
                    dataSourceFactory = dataSourceFactory,
                    durationUs = durationUs,
                    fileLength = resolvedLength
                )
                activeBinarySeekMap = clusterSeekMap
                PlaybackDiagnosticLog.record(
                    "MKV",
                    "Wrapped unseekable MKV (dur=${durationUs / 1000L}ms, size=$resolvedLength) with ClusterBinarySearchSeekMap"
                )
                output.seekMap(clusterSeekMap)
            }
        }
        delegate.init(wrappedOutput)
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (observedInputLength <= 0L && input.length > 0L) {
            observedInputLength = input.length
        }
        return try {
            val result = delegate.read(input, seekPosition)
            if (result == Extractor.RESULT_CONTINUE && postSeekRecoveryBudget > 0) {
                // Successful frame/block read after seek; keep budget until next seek or clear after steady progress
                postSeekRecoveryBudget = (postSeekRecoveryBudget - 1).coerceAtLeast(0)
            }
            result
        } catch (err: Exception) {
            if (err !is ParserException && err !is IllegalStateException) {
                throw err
            }
            if (postSeekRecoveryBudget <= 0 || uri == Uri.EMPTY) {
                throw err
            }
            postSeekRecoveryBudget--
            val scanStart = maxOf(input.position + 1L, lastRecoveryOffset + 1L)
            val seekMap = activeBinarySeekMap ?: ClusterBinarySearchSeekMap(
                uri = uri,
                dataSourceFactory = dataSourceFactory,
                durationUs = C.TIME_UNSET,
                fileLength = observedInputLength.takeIf { it > 0L }
                    ?: ClusterBinarySearchSeekMap.queryLength(dataSourceFactory, uri)
            )
            val nextCluster = seekMap.findNextValidCluster(scanStart, MAX_RECOVERY_SCAN_BYTES)
            if (nextCluster != null && nextCluster.offset > lastRecoveryOffset) {
                lastRecoveryOffset = nextCluster.offset
                PlaybackDiagnosticLog.record(
                    "MKV",
                    "Post-seek read recovery (${err::class.java.simpleName}) at pos=${input.position} -> resyncing to Cluster offset=${nextCluster.offset} t=${nextCluster.timeUs / 1000L}ms"
                )
                delegate.seek(nextCluster.offset, nextCluster.timeUs)
                seekPosition.position = nextCluster.offset
                Extractor.RESULT_SEEK
            } else {
                PlaybackDiagnosticLog.record(
                    "MKV",
                    "Post-seek read recovery exhausted near pos=${input.position}; surfacing ${err::class.java.simpleName} for smart skip"
                )
                throw err
            }
        }
    }

    override fun seek(position: Long, timeUs: Long) {
        postSeekRecoveryBudget = MAX_POST_SEEK_RECOVERIES
        lastRecoveryOffset = -1L
        delegate.seek(position, timeUs)
    }

    override fun release() {
        activeBinarySeekMap = null
        delegate.release()
    }

    private companion object {
        const val MAX_POST_SEEK_RECOVERIES = 5
        const val MAX_RECOVERY_SCAN_BYTES = 16L * 1024L * 1024L
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private class ClusterBinarySearchSeekMap(
    private val uri: Uri,
    private val dataSourceFactory: DataSource.Factory,
    private val durationUs: Long,
    private val fileLength: Long
) : SeekMap {

    data class ClusterAnchor(val timeUs: Long, val offset: Long)

    private val lock = Any()
    private val clusterCache = TreeMap<Long, Long>()
    @Volatile
    private var headerParsed = false
    private var timecodeScaleNs: Long = DEFAULT_TIMECODE_SCALE_NS
    private var dataStart: Long = 0L

    override fun isSeekable(): Boolean = fileLength > 0L && durationUs > 0L

    override fun getDurationUs(): Long = durationUs

    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        if (durationUs <= 0L || fileLength <= 0L) {
            return SeekMap.SeekPoints(SeekPoint.START)
        }
        ensureHeaderParsed()
        val targetUs = timeUs.coerceIn(0L, durationUs)

        synchronized(lock) {
            val cachedFloor = clusterCache.floorEntry(targetUs)
            if (cachedFloor != null && targetUs - cachedFloor.key <= EXACT_CACHE_HIT_US) {
                return SeekMap.SeekPoints(SeekPoint(cachedFloor.key, cachedFloor.value))
            }
        }

        var lowByte: Long
        var highByte: Long
        var bestTimeUs = 0L
        var bestOffset = dataStart

        synchronized(lock) {
            val floor = clusterCache.floorEntry(targetUs)
            val ceiling = clusterCache.ceilingEntry(targetUs)
            lowByte = floor?.value ?: dataStart
            highByte = ceiling?.value ?: fileLength
            if (floor != null) {
                bestTimeUs = floor.key
                bestOffset = floor.value
            }
        }

        // Fast 6-step binary search over [lowByte, highByte]
        for (step in 0 until BINARY_SEARCH_STEPS) {
            if (highByte - lowByte <= MIN_BISECT_SPAN_BYTES) break
            val midByte = lowByte + (highByte - lowByte) / 2L
            val scanLimit = minOf(MAX_CLUSTER_SCAN_BYTES, (highByte - midByte).coerceAtLeast(0L))
            val anchor = findNextValidCluster(midByte, scanLimit)
            if (anchor == null || anchor.offset >= highByte) {
                highByte = midByte
                continue
            }

            synchronized(lock) {
                clusterCache[anchor.timeUs] = anchor.offset
            }

            if (anchor.timeUs <= targetUs) {
                bestTimeUs = anchor.timeUs
                bestOffset = anchor.offset
                if (targetUs - anchor.timeUs <= EXACT_CACHE_HIT_US) {
                    break
                }
                lowByte = anchor.offset + 1L
            } else {
                highByte = anchor.offset
            }
        }

        val finalAnchor = synchronized(lock) {
            clusterCache.floorEntry(targetUs)?.let { SeekPoint(it.key, it.value) }
        } ?: SeekPoint(bestTimeUs, bestOffset)

        return SeekMap.SeekPoints(finalAnchor)
    }

    private fun ensureHeaderParsed() {
        if (headerParsed) return
        synchronized(lock) {
            if (headerParsed) return
            parseSegmentHeader()
            headerParsed = true
        }
    }

    private fun parseSegmentHeader() {
        val headerBuf = readAt(0L, HEADER_READ_BYTES) ?: return
        if (headerBuf.size < 12) return

        var pos = 0
        var segmentEnd = fileLength
        var segmentContentStart = 0L

        // Walk top-level EBML elements to enter Segment (0x18538067)
        while (pos < headerBuf.size) {
            val idLen = vintLength(headerBuf[pos])
            if (idLen !in 1..4 || pos + idLen > headerBuf.size) break
            val id = readRawBytesAsLong(headerBuf, pos, idLen)
            pos += idLen

            val sizeLen = vintLength(headerBuf[pos])
            if (sizeLen !in 1..8 || pos + sizeLen > headerBuf.size) break
            val size = readVintSize(headerBuf, pos, sizeLen)
            pos += sizeLen

            if (id == ID_SEGMENT) {
                segmentContentStart = pos.toLong()
                if (size >= 0L) {
                    segmentEnd = minOf(fileLength, segmentContentStart + size)
                }
                break
            } else if (size >= 0L) {
                val next = pos.toLong() + size
                if (next >= headerBuf.size) break
                pos = next.toInt()
            } else {
                break
            }
        }

        dataStart = segmentContentStart
        if (segmentContentStart <= 0L) return

        // Walk Segment children (possibly jumping beyond initial buffer if SeekHead/Attachments are large)
        var filePos = segmentContentStart
        var iterations = 0
        var foundInfo = false
        var foundFirstCluster = false

        while (filePos < segmentEnd && iterations < 24 && !(foundInfo && foundFirstCluster)) {
            iterations++
            val chunk = if (filePos < headerBuf.size) {
                headerBuf
            } else {
                readAt(filePos, 64 * 1024) ?: break
            }
            val baseOffset = if (chunk === headerBuf) 0L else filePos
            var localPos = (filePos - baseOffset).toInt()
            var progressed = false

            while (localPos < chunk.size - 2) {
                val idLen = vintLength(chunk[localPos])
                if (idLen !in 1..4 || localPos + idLen >= chunk.size) break
                val elemId = readRawBytesAsLong(chunk, localPos, idLen)

                val sizePos = localPos + idLen
                val sizeLen = vintLength(chunk[sizePos])
                if (sizeLen !in 1..8 || sizePos + sizeLen > chunk.size) break
                val elemSize = readVintSize(chunk, sizePos, sizeLen)
                val elemFileOffset = baseOffset + localPos
                val contentLocalPos = sizePos + sizeLen
                val contentFileOffset = baseOffset + contentLocalPos

                if (elemId == ID_INFO && elemSize in 1L..65536L) {
                    val infoBytes = if (contentLocalPos + elemSize <= chunk.size) {
                        chunk.copyOfRange(contentLocalPos, contentLocalPos + elemSize.toInt())
                    } else {
                        readAt(contentFileOffset, elemSize.toInt())
                    }
                    if (infoBytes != null) {
                        parseTimecodeScaleFromInfo(infoBytes)?.let { scale ->
                            if (scale > 0L) timecodeScaleNs = scale
                        }
                    }
                    foundInfo = true
                } else if (elemId == ID_CLUSTER) {
                    dataStart = elemFileOffset
                    foundFirstCluster = true
                    val probe = if (localPos + CLUSTER_PROBE_BYTES <= chunk.size) {
                        validateClusterAt(chunk, localPos, elemFileOffset)
                    } else {
                        readAt(elemFileOffset, CLUSTER_PROBE_BYTES)?.let {
                            validateClusterAt(it, 0, elemFileOffset)
                        }
                    }
                    if (probe != null) {
                        clusterCache[probe.timeUs] = probe.offset
                    }
                    break
                }

                if (elemSize < 0L) {
                    // Unknown size on non-Cluster child; cannot skip
                    return
                }
                val nextFilePos = contentFileOffset + elemSize
                filePos = nextFilePos
                progressed = true

                if (nextFilePos - baseOffset < chunk.size) {
                    localPos = (nextFilePos - baseOffset).toInt()
                } else {
                    break
                }
            }

            if (!progressed && !foundFirstCluster) break
        }
    }

    private fun parseTimecodeScaleFromInfo(infoBytes: ByteArray): Long? {
        var pos = 0
        while (pos < infoBytes.size - 1) {
            val idLen = vintLength(infoBytes[pos])
            if (idLen !in 1..4 || pos + idLen >= infoBytes.size) break
            val id = readRawBytesAsLong(infoBytes, pos, idLen)
            pos += idLen

            val sizeLen = vintLength(infoBytes[pos])
            if (sizeLen !in 1..8 || pos + sizeLen > infoBytes.size) break
            val size = readVintSize(infoBytes, pos, sizeLen)
            pos += sizeLen

            if (size < 0L || pos + size > infoBytes.size) break
            if (id == ID_TIMECODE_SCALE && size in 1L..8L) {
                return readUnsignedInt(infoBytes, pos, size.toInt())
            }
            pos += size.toInt()
        }
        return null
    }

    fun findNextValidCluster(startOffset: Long, maxScanBytes: Long): ClusterAnchor? {
        if (startOffset < 0L || maxScanBytes <= 0L) return null
        if (fileLength > 0L && startOffset >= fileLength) return null
        val maxEnd = if (startOffset > Long.MAX_VALUE - maxScanBytes) Long.MAX_VALUE else startOffset + maxScanBytes
        val scanEnd = if (fileLength > 0L) minOf(fileLength, maxEnd) else maxEnd
        var cursor = startOffset.coerceAtLeast(0L)

        while (cursor < scanEnd) {
            val toRead = minOf(SCAN_CHUNK_BYTES.toLong(), scanEnd - cursor).toInt()
            if (toRead < 8) break
            val buf = readAt(cursor, toRead) ?: break
            if (buf.size < 8) break

            val limit = buf.size - 4
            var i = 0
            while (i <= limit) {
                if (buf[i] == CLUSTER_B0 &&
                    buf[i + 1] == CLUSTER_B1 &&
                    buf[i + 2] == CLUSTER_B2 &&
                    buf[i + 3] == CLUSTER_B3
                ) {
                    val candidateOffset = cursor + i
                    val anchor = if (i + CLUSTER_PROBE_BYTES <= buf.size) {
                        validateClusterAt(buf, i, candidateOffset)
                    } else {
                        readAt(candidateOffset, CLUSTER_PROBE_BYTES)?.let { probeBuf ->
                            validateClusterAt(probeBuf, 0, candidateOffset)
                        }
                    }
                    if (anchor != null) {
                        return anchor
                    }
                }
                i++
            }

            if (buf.size < toRead) break
            cursor += (buf.size - 3).coerceAtLeast(1)
        }
        return null
    }

    private fun validateClusterAt(buf: ByteArray, offset: Int, fileOffset: Long): ClusterAnchor? {
        if (offset + 8 > buf.size) return null
        if (buf[offset] != CLUSTER_B0 ||
            buf[offset + 1] != CLUSTER_B1 ||
            buf[offset + 2] != CLUSTER_B2 ||
            buf[offset + 3] != CLUSTER_B3
        ) {
            return null
        }

        val sizePos = offset + 4
        val sizeLen = vintLength(buf[sizePos])
        if (sizeLen !in 1..8 || sizePos + sizeLen >= buf.size) return null
        val clusterSize = readVintSize(buf, sizePos, sizeLen)
        if (clusterSize != UNKNOWN_VINT_SIZE) {
            if (clusterSize < 16L) return null
            if (fileLength > 0L && fileOffset + 4L + sizeLen + clusterSize > fileLength + 4096L) {
                return null
            }
        }

        var childPos = sizePos + sizeLen
        for (childIdx in 0 until 4) {
            if (childPos >= buf.size - 1) return null
            val childIdLen = vintLength(buf[childPos])
            if (childIdLen !in 1..4 || childPos + childIdLen >= buf.size) return null
            val childId = readRawBytesAsLong(buf, childPos, childIdLen)
            childPos += childIdLen

            val childSizeLen = vintLength(buf[childPos])
            if (childSizeLen !in 1..8 || childPos + childSizeLen > buf.size) return null
            val childSize = readVintSize(buf, childPos, childSizeLen)
            if (childSize < 0L) return null
            childPos += childSizeLen

            if (childId == ID_CLUSTER_TIMECODE) {
                if (childSize !in 1L..8L) return null
                if (childPos + childSize.toInt() > buf.size) return null
                val rawTimecode = readUnsignedInt(buf, childPos, childSize.toInt())
                val timeUs = rawTimecodeToUs(rawTimecode)
                if (timeUs < 0L) return null
                if (durationUs > 0L && durationUs != C.TIME_UNSET && timeUs > durationUs + 120_000_000L) {
                    return null
                }
                return ClusterAnchor(timeUs = timeUs, offset = fileOffset)
            } else if (childId == ID_CLUSTER_POSITION ||
                childId == ID_CLUSTER_PREV_SIZE ||
                childId == ID_VOID ||
                childId == ID_SILENT_TRACKS
            ) {
                if (childSize > 1024L) return null
                childPos += childSize.toInt()
            } else {
                return null
            }
        }
        return null
    }

    private fun rawTimecodeToUs(rawTimecode: Long): Long {
        if (rawTimecode < 0L) return -1L
        val scale = timecodeScaleNs
        if (scale <= 0L) return rawTimecode * 1000L
        val wholeMsFactor = scale / 1000L
        val remNs = scale % 1000L
        if (rawTimecode > Long.MAX_VALUE / maxOf(wholeMsFactor, 1L)) return -1L
        return rawTimecode * wholeMsFactor + (rawTimecode * remNs) / 1000L
    }

    private fun readAt(offset: Long, length: Int): ByteArray? {
        if (uri == Uri.EMPTY || offset < 0L || length <= 0) return null
        val ds = dataSourceFactory.createDataSource()
        return try {
            val spec = DataSpec.Builder()
                .setUri(uri)
                .setPosition(offset)
                .setLength(length.toLong())
                .build()
            val available = ds.open(spec)
            if (available == 0L) return ByteArray(0)
            val targetLen = if (available > 0L) minOf(length.toLong(), available).toInt() else length
            val buf = ByteArray(targetLen)
            var totalRead = 0
            while (totalRead < targetLen) {
                val read = ds.read(buf, totalRead, targetLen - totalRead)
                if (read == C.RESULT_END_OF_INPUT || read <= 0) break
                totalRead += read
            }
            if (totalRead == buf.size) buf else buf.copyOf(totalRead)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { ds.close() }
        }
    }

    private fun vintLength(firstByte: Byte): Int {
        val b = firstByte.toInt() and 0xFF
        if (b == 0) return -1
        return Integer.numberOfLeadingZeros(b) - 24 + 1
    }

    private fun readRawBytesAsLong(buf: ByteArray, offset: Int, len: Int): Long {
        var value = 0L
        for (i in 0 until len) {
            value = (value shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        return value
    }

    private fun readVintSize(buf: ByteArray, offset: Int, len: Int): Long {
        val firstMask = (1 shl (8 - len)) - 1
        var value = (buf[offset].toInt() and firstMask).toLong()
        for (i in 1 until len) {
            value = (value shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        val allOnes = (1L shl (7 * len)) - 1L
        return if (value == allOnes) UNKNOWN_VINT_SIZE else value
    }

    private fun readUnsignedInt(buf: ByteArray, offset: Int, len: Int): Long {
        var value = 0L
        for (i in 0 until len) {
            value = (value shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        return value
    }

    companion object {
        private const val BINARY_SEARCH_STEPS = 6
        private const val EXACT_CACHE_HIT_US = 3_000_000L
        private const val MIN_BISECT_SPAN_BYTES = 64L * 1024L
        private const val MAX_CLUSTER_SCAN_BYTES = 8L * 1024L * 1024L
        private const val SCAN_CHUNK_BYTES = 256 * 1024
        private const val HEADER_READ_BYTES = 512 * 1024
        private const val CLUSTER_PROBE_BYTES = 64

        private const val DEFAULT_TIMECODE_SCALE_NS = 1_000_000L
        private const val UNKNOWN_VINT_SIZE = -1L

        private const val ID_SEGMENT = 0x18538067L
        private const val ID_INFO = 0x1549A966L
        private const val ID_TIMECODE_SCALE = 0x2AD7B1L
        private const val ID_CLUSTER = 0x1F43B675L
        private const val ID_CLUSTER_TIMECODE = 0xE7L
        private const val ID_CLUSTER_POSITION = 0xA7L
        private const val ID_CLUSTER_PREV_SIZE = 0xABL
        private const val ID_SILENT_TRACKS = 0x5854L
        private const val ID_VOID = 0xECL

        private const val CLUSTER_B0: Byte = 0x1F
        private const val CLUSTER_B1: Byte = 0x43
        private const val CLUSTER_B2: Byte = 0xB6.toByte()
        private const val CLUSTER_B3: Byte = 0x75

        fun queryLength(dataSourceFactory: DataSource.Factory, uri: Uri): Long {
            if (uri == Uri.EMPTY) return C.LENGTH_UNSET.toLong()
            val ds = dataSourceFactory.createDataSource()
            return try {
                ds.open(DataSpec(uri))
            } catch (_: Throwable) {
                C.LENGTH_UNSET.toLong()
            } finally {
                runCatching { ds.close() }
            }
        }
    }
}
