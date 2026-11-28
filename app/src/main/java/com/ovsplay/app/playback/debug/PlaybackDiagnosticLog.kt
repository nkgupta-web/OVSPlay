package com.ovsplay.app.playback.debug

import android.os.Build
import com.ovsplay.app.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-memory bounded ring buffer capturing the last 300 player lifecycle, seek,
 * decoder (HW/SW), Vout, and stall-watchdog events with timestamps for local diagnostics.
 */
object PlaybackDiagnosticLog {

    private const val MAX_EVENTS = 300
    private val lock = Any()
    private val ring = ArrayDeque<String>(MAX_EVENTS)
    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    fun record(category: String, message: String) {
        val stamp = timeFormat.get()?.format(Date()) ?: "--:--:--.---"
        val line = "[$stamp] [$category] $message"
        synchronized(lock) {
            if (ring.size >= MAX_EVENTS) {
                ring.removeFirst()
            }
            ring.addLast(line)
        }
    }

    fun snapshotLines(): List<String> = synchronized(lock) {
        ring.toList()
    }

    fun dumpFormatted(
        surfaceMode: String,
        decoderMode: String,
        perFileDecoderOverride: Boolean = false,
        containerFormat: String? = null,
        videoCodec: String? = null,
        videoProfile: String? = null,
        videoBitDepth: String? = null,
        videoResolution: String? = null,
        frameRateFps: Float? = null,
        bitrateBps: Long? = null,
        audioCodec: String? = null,
        activeMediaTitle: String? = null
    ): String {
        val lines = snapshotLines()
        return buildString {
            appendLine("=== OVSPlay Diagnostic Log (last ${lines.size}/$MAX_EVENTS events) ===")
            appendLine("App: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Video Output Mode: $surfaceMode")
            appendLine("Decoder Mode: $decoderMode (perFileOverride=$perFileDecoderOverride)")
            if (!containerFormat.isNullOrBlank()) {
                appendLine("Container: $containerFormat")
            }
            if (!videoCodec.isNullOrBlank() || !videoProfile.isNullOrBlank() || !videoBitDepth.isNullOrBlank()) {
                appendLine(
                    buildString {
                        append("Video Stream: codec=${videoCodec ?: "?"}")
                        if (!videoProfile.isNullOrBlank()) append(" profile=$videoProfile")
                        if (!videoBitDepth.isNullOrBlank()) append(" bitDepth=$videoBitDepth")
                    }
                )
            }
            if (!videoResolution.isNullOrBlank() || frameRateFps != null || bitrateBps != null) {
                val fpsStr = frameRateFps?.let { String.format(Locale.US, "%.2f", it) } ?: "?"
                val kbpsStr = bitrateBps?.let { "${it / 1_000L}kbps" } ?: "?"
                appendLine("Resolution/FPS/Bitrate: ${videoResolution ?: "?"} @ ${fpsStr}fps ($kbpsStr)")
            }
            if (!audioCodec.isNullOrBlank()) {
                appendLine("Audio Stream: $audioCodec")
            }
            if (!activeMediaTitle.isNullOrBlank()) {
                appendLine("Active Media: $activeMediaTitle")
            }
            appendLine("--- Events ---")
            if (lines.isEmpty()) {
                appendLine("(No player events recorded yet)")
            } else {
                lines.forEach { appendLine(it) }
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            ring.clear()
        }
    }
}
