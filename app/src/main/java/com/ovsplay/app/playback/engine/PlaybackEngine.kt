package com.ovsplay.app.playback.engine

import android.graphics.Bitmap
import android.net.Uri
import android.view.SurfaceView
import com.ovsplay.app.core.preferences.PictureSettings
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.core.preferences.SubtitleColorPreset
import com.ovsplay.app.core.preferences.SubtitleSizePreset
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.playback.model.AudioTrackInfo
import com.ovsplay.app.playback.model.SubtitleTrackInfo
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.videolan.libvlc.util.VLCVideoLayout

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

data class PlaybackEngineState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferingPercent: Float = 0f,
    val isSeekable: Boolean = false,
    val speed: Float = 1.0f,
    val softwareVolumePercent: Int = 100,
    val isMuted: Boolean = false,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val pictureSettings: PictureSettings = PictureSettings(),
    val soundSettings: SoundSettings = SoundSettings(),
    val subtitleSize: SubtitleSizePreset = SubtitleSizePreset.NORMAL,
    val subtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE,
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val selectedAudioTrackId: Int? = null,
    val subtitleTracks: List<SubtitleTrackInfo> = emptyList(),
    val selectedSubtitleTrackId: Int? = null,
    val audioDelayMs: Long = 0L,
    val subtitleDelayMs: Long = 0L,
    val hasVideoOut: Boolean = false,
    val isAudioOnlyMode: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoPixelAspectRatio: Float = 1.0f,
    val subtitleCues: List<String> = emptyList(),
    val containerFormat: String? = null,
    val videoCodec: String? = null,
    val videoProfile: String? = null,
    val videoBitDepth: String? = null,
    val audioCodec: String? = null,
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
    val error: PlaybackError? = null
)

interface PlaybackEngine {
    val state: StateFlow<PlaybackEngineState>
    val frozenFrameOverlay: StateFlow<Bitmap?>
    val notices: SharedFlow<String>
    val perFileDecoderOverrideEvents: SharedFlow<Pair<String, DecoderMode?>>

    suspend fun open(
        uri: Uri,
        mimeType: String?,
        knownDurationMs: Long,
        directFilePath: String? = null,
        startPositionMs: Long = 0L,
        initialSpeed: Float = 1.0f,
        initialAspectRatio: AspectRatioMode = AspectRatioMode.FIT,
        initialPictureSettings: PictureSettings = PictureSettings(),
        initialSoundSettings: SoundSettings = SoundSettings(),
        subtitlesEnabled: Boolean = true,
        subtitleSize: SubtitleSizePreset = SubtitleSizePreset.NORMAL,
        subtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE,
        initialAudioDelayMs: Long = 0L,
        initialSubtitleDelayMs: Long = 0L,
        initialSoftwareVolumePercent: Int = 100,
        initialAudioTrackId: Int? = null,
        initialSubtitleTrackId: Int? = null,
        forceSoftwareDecoder: Boolean = false,
        initialDecoderMode: DecoderMode = if (forceSoftwareDecoder) DecoderMode.SW else DecoderMode.HW,
        isPrivate: Boolean = false,
        autoPlay: Boolean = true,
        caller: String = "OpenMedia"
    )

    fun play(caller: String = "External")
    fun pause(caller: String = "External")
    fun togglePlayPause(caller: String = "UserToggle")
    fun seekTo(positionMs: Long, exact: Boolean = false)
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
    fun registerVideoLayout(videoLayout: VLCVideoLayout) {}
    fun unregisterVideoLayout(videoLayout: VLCVideoLayout) {}
    fun onSurfaceAvailable(videoLayout: VLCVideoLayout, width: Int, height: Int) {}
    fun onSurfaceSizeChanged(videoLayout: VLCVideoLayout, width: Int, height: Int, source: String) {}
    fun onSurfaceDestroyed(videoLayout: VLCVideoLayout) {}
    fun registerSurfaceView(surfaceView: SurfaceView) {}
    fun unregisterSurfaceView(surfaceView: SurfaceView) {}
    fun onSurfaceViewCreated(surfaceView: SurfaceView, width: Int, height: Int) {}
    fun onSurfaceViewChanged(surfaceView: SurfaceView, width: Int, height: Int, source: String) {}
    fun onSurfaceViewDestroyed(surfaceView: SurfaceView) {}
    fun onTextureFrameRendered()
    fun syncSurfaceSizeAndAspect(reason: String)
    fun attachVideoLayout(videoLayout: VLCVideoLayout) {}
    fun detachVideoLayout(videoLayout: VLCVideoLayout) {}
    fun onBackgrounded(keepAudioInBackground: Boolean = false)
    suspend fun onForegroundResume(isKeyguardLocked: Boolean = false): Boolean
    fun onKeyguardUnlocked()

    fun setSpeed(speed: Float)
    fun setSoftwareVolumeBoost(percent: Int)
    fun setMuted(muted: Boolean)
    fun toggleMute()
    fun setAudioFadeFraction(fraction: Float)
    fun setAspectRatio(mode: AspectRatioMode)
    fun setPictureSettings(settings: PictureSettings)
    fun setSoundSettings(settings: SoundSettings)
    suspend fun updateSubtitleStyle(size: SubtitleSizePreset, color: SubtitleColorPreset)
    fun selectAudioTrack(trackId: Int)
    fun selectSubtitleTrack(trackId: Int)
    fun disableSubtitles()
    suspend fun addExternalSubtitle(uri: Uri): Boolean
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
