package com.ovsplay.app.playback.model

import org.videolan.libvlc.MediaPlayer

enum class AspectRatioMode(
    val label: String,
    val vlcScaleType: MediaPlayer.ScaleType
) {
    FIT("Fit", MediaPlayer.ScaleType.SURFACE_BEST_FIT),
    FILL("Fill", MediaPlayer.ScaleType.SURFACE_FIT_SCREEN),
    CROP("Crop (16:9)", MediaPlayer.ScaleType.SURFACE_16_9),
    STRETCH("Stretch", MediaPlayer.ScaleType.SURFACE_FILL),
    ORIGINAL("Original", MediaPlayer.ScaleType.SURFACE_ORIGINAL)
}
