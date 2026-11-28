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
        activeMediaTitle: String?
    ): String {
        val lines = snapshotLines()
        return buildString {
            appendLine("=== OVSPlay Diagnostic Log (last ${lines.size}/$MAX_EVENTS events) ===")
            appendLine("App: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Video Output Mode: $surfaceMode")
            appendLine("Decoder Mode: $decoderMode")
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
