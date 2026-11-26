package com.ovsplay.app.playback.model

/**
 * Factual subtitle track metadata obtained directly from LibVLC TrackDescription / IMedia.Track.
 */
data class SubtitleTrackInfo(
    val id: Int,
    val displayLabel: String,
    val language: String?,
    val isSelected: Boolean,
    val isExternal: Boolean = false
)
