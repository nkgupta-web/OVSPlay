package com.ovsplay.app.playback.engine

import android.os.SystemClock
import com.ovsplay.app.playback.debug.PlaybackDiagnosticLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coordinates all seek inputs (scrub drag, horizontal swipe, double-tap accumulation,
 * skip buttons, and exact 'Jump to time') into one latest-only coalescing pipeline.
 *
 * Guarantees:
 * - Clamps targets to `0 .. (duration - 1000ms)` when duration > 1000ms to avoid EOF stalls.
 * - Queues latest seek while LibVLC is OPENING, BUFFERING, or not seekable, applying once ready.
 * - Debounces continuous scrub seeks (~180ms) and double-tap bursts (~450ms).
 * - Uses fast keyframe seek for interactive scrub/swipe/double-tap, and exact seek only when `exact = true`.
 * - Enforces a 300ms post-seek `TimeChanged` suppression window to prevent seekbar snap-back.
 */
class SeekController(
    private val scope: CoroutineScope,
    private val readStatus: () -> PlaybackStatus,
    private val readIsSeekable: () -> Boolean,
    private val readDurationMs: () -> Long,
    private val readCurrentPositionMs: () -> Long,
    private val onPreviewPosition: (Long) -> Unit,
    private val onExecuteSeek: (targetMs: Long, fastSeek: Boolean) -> Unit
) {

    data class PendingSeek(
        val targetMs: Long,
        val exact: Boolean
    )

    @Volatile
    private var lastSeekExecuteElapsedMs: Long = 0L

    @Volatile
    private var lastDispatchedTargetMs: Long = 0L

    @Volatile
    private var queuedSeek: PendingSeek? = null

    @Volatile
    private var doubleTapAccumulatedTargetMs: Long? = null

    @Volatile
    private var doubleTapAccumulatedDeltaMs: Long = 0L

    private var scrubDebounceJob: Job? = null
    private var doubleTapCommitJob: Job? = null

    val hasQueuedSeek: Boolean
        get() = queuedSeek != null

    fun isInPostSeekIgnoreWindow(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean {
        return nowElapsedMs - lastSeekExecuteElapsedMs < POST_SEEK_IGNORE_MS
    }

    fun millisSinceLastSeekExecute(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Long {
        val last = lastSeekExecuteElapsedMs
        return if (last <= 0L) Long.MAX_VALUE else nowElapsedMs - last
    }

    fun reset(initialPositionMs: Long = 0L) {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null
        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = null
        queuedSeek = null
        doubleTapAccumulatedTargetMs = null
        doubleTapAccumulatedDeltaMs = 0L
        lastSeekExecuteElapsedMs = 0L
        lastDispatchedTargetMs = initialPositionMs.coerceAtLeast(0L)
    }

    fun clampTarget(rawPositionMs: Long): Long {
        val duration = readDurationMs()
        return when {
            duration > END_SAFETY_MARGIN_MS -> rawPositionMs.coerceIn(0L, duration - END_SAFETY_MARGIN_MS)
            duration > 0L -> rawPositionMs.coerceIn(0L, duration)
            else -> rawPositionMs.coerceAtLeast(0L)
        }
    }

    /**
     * Submits a seek request. Interactive scrub/swipe/skip use `exact = false` (fast keyframe seek);
     * 'Jump to time' passes `exact = true`.
     */
    fun submitSeek(positionMs: Long, exact: Boolean = false) {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null
        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = null
        doubleTapAccumulatedTargetMs = null
        doubleTapAccumulatedDeltaMs = 0L

        val target = clampTarget(positionMs)
        onPreviewPosition(target)
        dispatchOrQueue(PendingSeek(targetMs = target, exact = exact), source = if (exact) "JUMP_EXACT" else "SEEK_FAST")
    }

    /**
     * Submits a debounced live-scrub fast seek during continuous dragging.
     */
    fun submitLiveScrub(positionMs: Long) {
        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = null
        doubleTapAccumulatedTargetMs = null
        doubleTapAccumulatedDeltaMs = 0L

        val target = clampTarget(positionMs)
        onPreviewPosition(target)
        scrubDebounceJob?.cancel()
        scrubDebounceJob = scope.launch {
            delay(SCRUB_DEBOUNCE_MS)
            dispatchOrQueue(PendingSeek(targetMs = target, exact = false), source = "LIVE_SCRUB")
        }
    }

    /**
     * Accumulates rapid double-taps (+10s -> +20s -> +30s) and fires a single fast seek
     * once taps settle. Returns the total accumulated signed delta in milliseconds.
     */
    fun submitAccumulatedDoubleTap(stepDeltaMs: Long): Pair<Long, Long> {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null

        val base = doubleTapAccumulatedTargetMs
            ?: queuedSeek?.targetMs
            ?: readCurrentPositionMs()
        val nextTarget = clampTarget(base + stepDeltaMs)
        doubleTapAccumulatedTargetMs = nextTarget
        doubleTapAccumulatedDeltaMs += stepDeltaMs
        val totalDeltaMs = doubleTapAccumulatedDeltaMs
        onPreviewPosition(nextTarget)

        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = scope.launch {
            delay(DOUBLE_TAP_COMMIT_DELAY_MS)
            val commitTarget = doubleTapAccumulatedTargetMs ?: nextTarget
            doubleTapAccumulatedTargetMs = null
            doubleTapAccumulatedDeltaMs = 0L
            dispatchOrQueue(PendingSeek(targetMs = commitTarget, exact = false), source = "DOUBLE_TAP")
        }
        return totalDeltaMs to nextTarget
    }

    /**
     * Called when playback reaches PLAYING / Buffering(100%) / SeekableChanged(true).
     */
    fun flushQueuedSeekIfReady() {
        val pending = queuedSeek ?: return
        if (!canSeekImmediately()) return
        queuedSeek = null
        executeNow(pending, source = "QUEUED_FLUSH")
    }

    /**
     * Queues an explicit resume position to apply once OPENING completes and stream is seekable.
     */
    fun queueInitialSeek(positionMs: Long, exact: Boolean = true) {
        if (positionMs <= 0L) return
        val target = clampTarget(positionMs)
        queuedSeek = PendingSeek(targetMs = target, exact = exact)
        PlaybackDiagnosticLog.record("SEEK", "Queued initial seek target=${target}ms exact=$exact")
    }

    fun currentTrackingPositionMs(fallbackMs: Long): Long {
        return doubleTapAccumulatedTargetMs
            ?: queuedSeek?.targetMs
            ?: if (isInPostSeekIgnoreWindow()) lastDispatchedTargetMs else fallbackMs
    }

    private fun canSeekImmediately(): Boolean {
        val status = readStatus()
        if (!readIsSeekable()) return false
        return status == PlaybackStatus.PLAYING ||
            status == PlaybackStatus.PAUSED ||
            status == PlaybackStatus.ENDED
    }

    private fun dispatchOrQueue(req: PendingSeek, source: String) {
        if (!canSeekImmediately()) {
            queuedSeek = req
            PlaybackDiagnosticLog.record(
                "SEEK",
                "Queued [$source] target=${req.targetMs}ms (status=${readStatus()}, seekable=${readIsSeekable()})"
            )
            return
        }
        queuedSeek = null
        executeNow(req, source)
    }

    private fun executeNow(req: PendingSeek, source: String) {
        lastSeekExecuteElapsedMs = SystemClock.elapsedRealtime()
        lastDispatchedTargetMs = req.targetMs
        val fastSeek = !req.exact
        PlaybackDiagnosticLog.record(
            "SEEK",
            "Exec [$source] target=${req.targetMs}ms fast=$fastSeek dur=${readDurationMs()}ms"
        )
        onExecuteSeek(req.targetMs, fastSeek)
    }

    companion object {
        const val POST_SEEK_IGNORE_MS = 300L
        private const val SCRUB_DEBOUNCE_MS = 180L
        private const val DOUBLE_TAP_COMMIT_DELAY_MS = 450L
        private const val END_SAFETY_MARGIN_MS = 1_000L
    }
}
