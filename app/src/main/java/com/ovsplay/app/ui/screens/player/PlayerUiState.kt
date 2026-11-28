package com.ovsplay.app.ui.screens.player

import com.ovsplay.app.core.preferences.PictureSettings
import com.ovsplay.app.core.preferences.PlayerOrientationPreference
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.core.preferences.SubtitleColorPreset
import com.ovsplay.app.core.preferences.SubtitleSizePreset
import com.ovsplay.app.playback.engine.PlaybackEngineState
import com.ovsplay.app.playback.model.PlaybackMedia
import com.ovsplay.app.playback.repository.AbRepeatState
import com.ovsplay.app.playback.repository.RepeatMode
import com.ovsplay.app.playback.repository.SleepTimerState

enum class PlayerPanel {
    NONE,
    SPEED,
    PLAYLIST_QUEUE,
    VOLUME_BOOST,
    SETTINGS_DRAWER
}

data class PlayerUiState(
    val media: PlaybackMedia? = null,
    val engineState: PlaybackEngineState = PlaybackEngineState(),
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    val pendingResumePromptMs: Long? = null,
    val resumedPastOneMinute: Boolean = false,
    val sleepTimerState: SleepTimerState = SleepTimerState(),
    val abRepeatState: AbRepeatState = AbRepeatState(),
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isBluetoothConnected: Boolean = false,
    val bluetoothSyncBannerMs: Long? = null,
    val bluetoothAutoSyncEnabled: Boolean = true,
    val bluetoothAudioDelayMs: Long = -150L,
    val autoRotateEnabled: Boolean = false,
    val autoPipOnExit: Boolean = true,
    val defaultOrientation: PlayerOrientationPreference = PlayerOrientationPreference.LOCKED_CURRENT,
    val sessionOrientationOverride: PlayerOrientationPreference? = null,
    val pictureSettings: PictureSettings = PictureSettings(),
    val soundSettings: SoundSettings = SoundSettings(),
    val subtitlesEnabled: Boolean = true,
    val subtitleSize: SubtitleSizePreset = SubtitleSizePreset.NORMAL,
    val subtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE,
    val isHold2xActive: Boolean = false,
    val isMinimized: Boolean = false,
    val isCurrentMediaPrivate: Boolean = false,
    val isInPictureInPictureMode: Boolean = false,
    val isFullscreen: Boolean = false,
    val isLocked: Boolean = false,
    val lockOverlayVisible: Boolean = false,
    val doubleTapSeekSeconds: Int = 10,
    val liveScrubEnabled: Boolean = false,
    val resumePlaybackAfterReturn: Boolean = false,
    val useTextureViewDebug: Boolean = false,
    val enableBrightnessGesture: Boolean = true,
    val enableVolumeGesture: Boolean = true,
    val enableHorizontalSeekGesture: Boolean = true,
    val resumePlaybackAutomatically: Boolean = true,
    val activePanel: PlayerPanel = PlayerPanel.NONE,
    val controlsVisible: Boolean = true
) {
    val effectiveOrientation: PlayerOrientationPreference
        get() = sessionOrientationOverride
            ?: if (autoRotateEnabled) PlayerOrientationPreference.AUTO else defaultOrientation

    val isEffectiveAudioOnly: Boolean
        get() = media?.isAudioOnly == true || engineState.isAudioOnlyMode
}
