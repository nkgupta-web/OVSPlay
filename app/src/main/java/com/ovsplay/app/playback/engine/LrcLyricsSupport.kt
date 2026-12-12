package com.ovsplay.app.playback.engine

data class LrcLine(
    val timestampMs: Long,
    val text: String
)

object LrcLyricsSupport {
    private val TIME_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun clampSpeed(speed: Float): Float = speed.coerceIn(0.25f, 4.0f)

    fun parseLrc(raw: String): List<LrcLine> {
        if (raw.isBlank()) return emptyList()
        val parsed = mutableListOf<LrcLine>()
        for (rawLine in raw.lineSequence()) {
            val matches = TIME_TAG_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val lyricText = TIME_TAG_REGEX.replace(rawLine, "").trim()
            if (lyricText.isEmpty()) continue
            for (m in matches) {
                val mins = m.groupValues[1].toLongOrNull() ?: continue
                val secs = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val fracMs = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val tsMs = (mins * 60_000L) + (secs * 1_000L) + fracMs
                parsed += LrcLine(timestampMs = tsMs, text = lyricText)
            }
        }
        return parsed.sortedBy { it.timestampMs }
    }

    fun findActiveLineIndex(
        lines: List<LrcLine>,
        positionMs: Long,
        offsetMs: Long = 0L
    ): Int {
        if (lines.isEmpty()) return -1
        val effectivePos = (positionMs + offsetMs).coerceAtLeast(0L)
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timestampMs <= effectivePos) {
                active = i
            } else {
                break
            }
        }
        return active
    }
}
