package com.ovsplay.app.playback.engine

import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import android.view.SurfaceView
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.playback.model.AudioTrackInfo
import com.ovsplay.app.playback.model.SubtitleTrackInfo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class PlaybackStatus {
    IDLE,
    OPENING,
    BUFFERING,
    PLAYING,
    PAUSED,
    ENDED,
    ERROR
}

enum class DecoderMode(val label: String) {
    HW("HW"),
    HW_COMPAT("HW (compat)"),
    SW("SW")
}

sealed interface PlaybackError {
    val userMessage: String

    data class InvalidOrRevokedUri(override val userMessage: String) : PlaybackError
    data class UnsupportedFormatOrCodec(override val userMessage: String) : PlaybackError
    data class CorruptMedia(override val userMessage: String) : PlaybackError
    data class AudioOnlyMedia(override val userMessage: String) : PlaybackError
    data class MediaRemovedMidPlayback(override val userMessage: String) : PlaybackError
    data class DecoderFailure(override val userMessage: String) : PlaybackError
    data class Unknown(override val userMessage: String) : PlaybackError
}

sealed interface CorruptionRecoveryState {
    data object Idle : CorruptionRecoveryState
    data class Probing(val brokenPosMs: Long) : CorruptionRecoveryState
    data class PromptSkip(
        val brokenPosMs: Long,
        val nextValidPosMs: Long,
        val gapMs: Long,
        val hasNextVideo: Boolean
    ) : CorruptionRecoveryState
    data class CorruptedToEof(
        val brokenPosMs: Long,
        val hasNextVideo: Boolean
    ) : CorruptionRecoveryState
    data class MicroGapSkipped(
        val brokenPosMs: Long,
        val nextValidPosMs: Long,
        val gapMs: Long,
        val message: String
    ) : CorruptionRecoveryState
}

data class PlaybackEngineState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferingPercent: Float = 0f,
    val isSeekable: Boolean = false,
    val speed: Float = 1.0f,
    val pitchCorrectionEnabled: Boolean = true,
    val softwareVolumePercent: Int = 100,
    val isMuted: Boolean = false,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val soundSettings: SoundSettings = SoundSettings(),
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val selectedAudioTrackId: Int? = null,
    val externalAudioUri: String? = null,
    val externalAudioLabel: String? = null,
    val externalAudioDurationMs: Long = 0L,
    val subtitleTracks: List<SubtitleTrackInfo> = emptyList(),
    val selectedSubtitleTrackId: Int? = null,
    val externalSubtitleUri: String? = null,
    val externalSubtitleLabel: String? = null,
    val audioDelayMs: Long = 0L,
    val isAudioPassthrough: Boolean = false,
    val subtitleDelayMs: Long = 0L,
    val hasVideoOut: Boolean = false,
    val isAudioOnlyMode: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoPixelAspectRatio: Float = 1.0f,
    val subtitleCues: List<String> = emptyList(),
    val subtitleCueObjects: List<Cue> = emptyList(),
    val containerFormat: String? = null,
    val videoCodec: String? = null,
    val videoProfile: String? = null,
    val videoBitDepth: String? = null,
    val audioCodec: String? = null,
    val audioChannelCount: Int = 0,
    val audioSampleRateHz: Int = 0,
    val isFfmpegAudioDecoder: Boolean = false,
    val frameRateFps: Float? = null,
    val streamBitrateBps: Long? = null,
    val decoderMode: DecoderMode = DecoderMode.HW,
    val isSoftwareDecoder: Boolean = false,
    val decoderModeLabel: String = "HW",
    val perFileDecoderOverride: Boolean = false,
    val isCurrentMediaPrivate: Boolean = false,
    val isSeeking: Boolean = false,
    val userWantsPlaying: Boolean = false,
    val surfaceLayoutNonce: Int = 0,
    val error: PlaybackError? = null,
    val corruptionRecovery: CorruptionRecoveryState = CorruptionRecoveryState.Idle
)

interface PlaybackEngine {
    val state: StateFlow<PlaybackEngineState>
    val frozenFrameOverlay: StateFlow<Bitmap?>
    val notices: SharedFlow<String>
    val perFileDecoderOverrideEvents: SharedFlow<Pair<String, DecoderMode?>>
    val externalAudioFailureEvents: SharedFlow<String>
        get() = MutableSharedFlow()
    val activePlayer: StateFlow<Player?>
        get() = MutableStateFlow(null)

    suspend fun open(
        uri: Uri,
        mimeType: String?,
        knownDurationMs: Long,
        directFilePath: String? = null,
        startPositionMs: Long = 0L,
        initialSpeed: Float = 1.0f,
        initialAspectRatio: AspectRatioMode = AspectRatioMode.FIT,
        initialSoundSettings: SoundSettings = SoundSettings(),
        subtitlesEnabled: Boolean = true,
        initialAudioDelayMs: Long = 0L,
        initialSubtitleDelayMs: Long = 0L,
        initialSoftwareVolumePercent: Int = 100,
        initialAudioTrackId: Int? = null,
        initialSubtitleTrackId: Int? = null,
        initialExternalAudioUri: Uri? = null,
        initialExternalAudioLabel: String? = null,
        initialExternalAudioMimeType: String? = null,
        initialExternalSubtitleUri: Uri? = null,
        initialExternalSubtitleLabel: String? = null,
        initialExternalSubtitleMimeType: String? = null,
        forceSoftwareDecoder: Boolean = false,
        initialDecoderMode: DecoderMode = if (forceSoftwareDecoder) DecoderMode.SW else DecoderMode.HW,
        isPrivate: Boolean = false,
        mediaTitle: String? = null,
        mediaArtist: String? = null,
        autoPlay: Boolean = true,
        caller: String = "OpenMedia"
    )

    fun play(caller: String = "External")
    fun pause(caller: String = "External")
    fun togglePlayPause(caller: String = "UserToggle")
    fun seekTo(positionMs: Long, exact: Boolean = false)
    fun seekRecovery(positionMs: Long) {}
    fun dismissCorruptionRecoveryDialog() {}
    fun clearMicroGapHudPill() {}
    fun setHasNextMedia(hasNext: Boolean) {}
    fun scrubTo(positionMs: Long)
    fun accumulateDoubleTapSeek(stepDeltaMs: Long): Pair<Long, Long>
    suspend fun retryWithSoftwareDecoder()
    suspend fun switchDecoderModeAndReopen(mode: DecoderMode, caller: String = "UserDecoderSwitch")
    suspend fun switchDecoderAndReopen(forceSoftwareDecoder: Boolean, caller: String = "UserDecoderSwitch")
    fun setPerFileDecoderOverrides(swUris: Set<String>, hwCompatUris: Set<String>)
    fun setForcedSoftwareDecoderUris(uris: Set<String>)
    fun setUseTextureView(useTextureView: Boolean)
    fun setResumeAfterReturnEnabled(enabled: Boolean)
    fun captureFrameSnapshot(reason: String, allowThumbnailFallback: Boolean = false)
    fun clearFrozenFrameOverlay(reason: String)
    fun onPipTransition(enteringPip: Boolean)
    fun registerSurfaceView(surfaceView: SurfaceView) {}
    fun unregisterSurfaceView(surfaceView: SurfaceView) {}
    fun onSurfaceViewCreated(surfaceView: SurfaceView, width: Int, height: Int) {}
    fun onSurfaceViewChanged(surfaceView: SurfaceView, width: Int, height: Int, source: String) {}
    fun onSurfaceViewDestroyed(surfaceView: SurfaceView) {}
    fun registerSurfaceView(textureView: TextureView) {}
    fun unregisterSurfaceView(textureView: TextureView) {}
    fun onSurfaceViewCreated(textureView: TextureView, width: Int, height: Int) {}
    fun onSurfaceViewChanged(textureView: TextureView, width: Int, height: Int, source: String) {}
    fun onSurfaceViewDestroyed(textureView: TextureView) {}
    fun onTextureFrameRendered()
    fun syncSurfaceSizeAndAspect(reason: String)
    fun onBackgrounded(keepAudioInBackground: Boolean = false)
    suspend fun onForegroundResume(isKeyguardLocked: Boolean = false): Boolean
    fun onKeyguardUnlocked()

    fun setSpeed(speed: Float)
    fun setPitchCorrectionEnabled(enabled: Boolean) {}
    fun setSoftwareVolumeBoost(percent: Int)
    fun setMuted(muted: Boolean)
    fun toggleMute()
    fun setAudioFadeFraction(fraction: Float)
    fun setAspectRatio(mode: AspectRatioMode)
    fun setSoundSettings(settings: SoundSettings)
    fun selectAudioTrack(trackId: Int)
    fun selectSubtitleTrack(trackId: Int)
    fun disableSubtitles()
    suspend fun addExternalSubtitle(uri: Uri, label: String? = null, mimeType: String? = null): Boolean
    suspend fun removeExternalSubtitle(): Boolean = false
    suspend fun setExternalAudio(uri: Uri, label: String? = null, mimeType: String? = null): Boolean = false
    suspend fun removeExternalAudio(): Boolean = false
    fun setAudioDelayMs(delayMs: Long)
    fun setSubtitleDelayMs(delayMs: Long)
    fun setAudioOnlyMode(enabled: Boolean)
    suspend fun captureScreenshot(): Result<String>

    suspend fun stop(caller: String = "External")
    suspend fun release()

    companion object {
        val SUPPORTED_SPEEDS: List<Float> = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    }
}