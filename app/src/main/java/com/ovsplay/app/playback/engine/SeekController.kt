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
 * - Pure Long millisecond math throughout (zero Float drift).
 * - Clamps targets to `0 .. (duration - 1000ms)` only once the ACTIVE file's duration > 0.
 * - If status is IDLE, ENDED, or ERROR, triggers media reopen at target instead of dead queueing.
 * - Never holds a queued seek for longer than 3 seconds (`MAX_QUEUE_WAIT_MS = 3_000L`).
 * - Exposes seeking state for the non-blocking spinner and suppresses `TimeChanged` for 300ms post-seek.
 */
class SeekController(
    private val scope: CoroutineScope,
    private val readStatus: () -> PlaybackStatus,
    private val readIsSeekable: () -> Boolean,
    private val readDurationMs: () -> Long,
    private val readCurrentPositionMs: () -> Long,
    private val readUserWantsPlaying: () -> Boolean,
    private val onPreviewPosition: (Long) -> Unit,
    private val onSeekingChanged: (Boolean) -> Unit,
    private val onReopenAtTarget: (targetMs: Long, caller: String) -> Unit,
    private val onExecuteSeek: (targetMs: Long, fastSeek: Boolean) -> Unit,
    private val readElapsedMs: () -> Long = { SystemClock.elapsedRealtime() }
) {

    data class PendingSeek(
        val targetMs: Long,
        val exact: Boolean,
        val clampWhenDurationKnown: Boolean = false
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
    private var queueTimeoutJob: Job? = null

    val hasQueuedSeek: Boolean
        get() = queuedSeek != null

    fun isInPostSeekIgnoreWindow(nowElapsedMs: Long = readElapsedMs()): Boolean {
        return nowElapsedMs - lastSeekExecuteElapsedMs < POST_SEEK_IGNORE_MS
    }

    fun millisSinceLastSeekExecute(nowElapsedMs: Long = readElapsedMs()): Long {
        val last = lastSeekExecuteElapsedMs
        return if (last <= 0L) Long.MAX_VALUE else nowElapsedMs - last
    }

    fun reset(initialPositionMs: Long = 0L) {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null
        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = null
        queueTimeoutJob?.cancel()
        queueTimeoutJob = null
        queuedSeek = null
        doubleTapAccumulatedTargetMs = null
        doubleTapAccumulatedDeltaMs = 0L
        lastSeekExecuteElapsedMs = 0L
        lastDispatchedTargetMs = initialPositionMs.coerceAtLeast(0L)
        onSeekingChanged(false)
    }

    fun markSeekSettled() {
        if (queuedSeek == null) {
            onSeekingChanged(false)
        }
    }

    fun clampTarget(rawPositionMs: Long): Long {
        val duration = readDurationMs()
        return clampWithDuration(rawPositionMs, duration)
    }

    fun clampWithDuration(rawPositionMs: Long, durationMs: Long): Long {
        return when {
            durationMs > END_SAFETY_MARGIN_MS -> rawPositionMs.coerceIn(0L, durationMs - END_SAFETY_MARGIN_MS)
            durationMs > 0L -> rawPositionMs.coerceIn(0L, durationMs)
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

        val hasDuration = readDurationMs() > 0L
        val target = if (hasDuration) clampTarget(positionMs) else positionMs.coerceAtLeast(0L)
        onPreviewPosition(target)
        dispatchOrQueue(
            PendingSeek(targetMs = target, exact = exact, clampWhenDurationKnown = !hasDuration),
            source = if (exact) "JUMP_EXACT" else "SEEK_FAST"
        )
    }

    /**
     * Submits a debounced live-scrub fast seek during continuous dragging.
     */
    fun submitLiveScrub(positionMs: Long) {
        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = null
        doubleTapAccumulatedTargetMs = null
        doubleTapAccumulatedDeltaMs = 0L

        val hasDuration = readDurationMs() > 0L
        val target = if (hasDuration) clampTarget(positionMs) else positionMs.coerceAtLeast(0L)
        onPreviewPosition(target)
        scrubDebounceJob?.cancel()
        scrubDebounceJob = scope.launch {
            delay(SCRUB_DEBOUNCE_MS)
            dispatchOrQueue(
                PendingSeek(targetMs = target, exact = false, clampWhenDurationKnown = !hasDuration),
                source = "LIVE_SCRUB"
            )
        }
    }

    /**
     * Accumulates rapid double-taps (+10s -> +20s -> +30s) and fires a single fast seek
     * once taps settle. Returns `(totalDeltaMs, targetMs)` using pure Long math.
     */
    fun submitAccumulatedDoubleTap(stepDeltaMs: Long): Pair<Long, Long> {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null

        val base = doubleTapAccumulatedTargetMs
            ?: queuedSeek?.targetMs
            ?: readCurrentPositionMs()
        val hasDuration = readDurationMs() > 0L
        val rawNext = (base + stepDeltaMs).coerceAtLeast(0L)
        val nextTarget = if (hasDuration) clampTarget(rawNext) else rawNext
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
            dispatchOrQueue(
                PendingSeek(
                    targetMs = commitTarget,
                    exact = false,
                    clampWhenDurationKnown = readDurationMs() <= 0L
                ),
                source = "DOUBLE_TAP"
            )
        }
        return totalDeltaMs to nextTarget
    }

    /**
     * Called when playback reaches PLAYING / Buffering(100%) / LengthChanged / SeekableChanged(true).
     */
    fun flushQueuedSeekIfReady() {
        val pending = queuedSeek ?: return
        if (!canSeekImmediately()) return
        val dur = readDurationMs()
        if (pending.clampWhenDurationKnown && dur <= 0L) {
            return
        }
        queuedSeek = null
        queueTimeoutJob?.cancel()
        queueTimeoutJob = null
        val resolved = if (pending.clampWhenDurationKnown && dur > 0L) {
            pending.copy(targetMs = clampWithDuration(pending.targetMs, dur), clampWhenDurationKnown = false)
        } else {
            pending
        }
        executeNow(resolved, source = "QUEUED_FLUSH")
    }

    /**
     * Queues an explicit resume position WITHOUT clamping against stale previous media duration.
     * Clamps only once the NEW media's duration is known (> 0).
     */
    fun queueInitialSeek(positionMs: Long, exact: Boolean = true) {
        if (positionMs <= 0L) return
        val rawTarget = positionMs.coerceAtLeast(0L)
        val dur = readDurationMs()
        val resolved = if (dur > 0L) {
            PendingSeek(targetMs = clampWithDuration(rawTarget, dur), exact = exact, clampWhenDurationKnown = false)
        } else {
            PendingSeek(targetMs = rawTarget, exact = exact, clampWhenDurationKnown = true)
        }
        queuedSeek = resolved
        startQueueTimeout(source = "INITIAL_SEEK")
        PlaybackDiagnosticLog.record(
            "SEEK",
            "Queued initial seek raw=${rawTarget}ms resolved=${resolved.targetMs}ms dur=${dur}ms exact=$exact"
        )
    }

    fun currentTrackingPositionMs(fallbackMs: Long): Long {
        return doubleTapAccumulatedTargetMs
            ?: queuedSeek?.targetMs
            ?: if (isInPostSeekIgnoreWindow()) lastDispatchedTargetMs else fallbackMs
    }

    private fun canSeekImmediately(): Boolean {
        val status = readStatus()
        if (!readIsSeekable()) return false
        return status == PlaybackStatus.PLAYING || status == PlaybackStatus.PAUSED
    }

    private fun dispatchOrQueue(req: PendingSeek, source: String) {
        val status = readStatus()
        if (status == PlaybackStatus.IDLE ||
            status == PlaybackStatus.ENDED ||
            status == PlaybackStatus.ERROR
        ) {
            queuedSeek = null
            queueTimeoutJob?.cancel()
            queueTimeoutJob = null
            onSeekingChanged(true)
            PlaybackDiagnosticLog.record(
                "SEEK",
                "[$source] target=${req.targetMs}ms in status=$status -> reopening (userWantsPlaying=${readUserWantsPlaying()})"
            )
            onReopenAtTarget(req.targetMs, "SeekFrom_$status")
            return
        }

        if (!canSeekImmediately()) {
            queuedSeek = req
            onSeekingChanged(true)
            startQueueTimeout(source)
            PlaybackDiagnosticLog.record(
                "SEEK",
                "Queued [$source] target=${req.targetMs}ms (status=$status, seekable=${readIsSeekable()})"
            )
            return
        }

        queuedSeek = null
        queueTimeoutJob?.cancel()
        queueTimeoutJob = null
        executeNow(req, source)
    }

    private fun startQueueTimeout(source: String) {
        queueTimeoutJob?.cancel()
        queueTimeoutJob = scope.launch {
            delay(MAX_QUEUE_WAIT_MS)
            val stale = queuedSeek
            if (stale != null) {
                queuedSeek = null
                onSeekingChanged(false)
                PlaybackDiagnosticLog.record(
                    "SEEK",
                    "Dropped queued seek after ${MAX_QUEUE_WAIT_MS}ms timeout [$source] target=${stale.targetMs}ms (status=${readStatus()}, seekable=${readIsSeekable()})"
                )
            }
        }
    }

    private fun executeNow(req: PendingSeek, source: String) {
        val finalTarget = if (req.clampWhenDurationKnown && readDurationMs() > 0L) {
            clampTarget(req.targetMs)
        } else {
            req.targetMs
        }
        lastSeekExecuteElapsedMs = readElapsedMs()
        lastDispatchedTargetMs = finalTarget
        val fastSeek = !req.exact
        onSeekingChanged(true)
        PlaybackDiagnosticLog.record(
            "SEEK",
            "Exec [$source] target=${finalTarget}ms fast=$fastSeek dur=${readDurationMs()}ms"
        )
        onExecuteSeek(finalTarget, fastSeek)
    }

    companion object {
        const val POST_SEEK_IGNORE_MS = 300L
        const val MAX_QUEUE_WAIT_MS = 3_000L
        private const val SCRUB_DEBOUNCE_MS = 180L
        private const val DOUBLE_TAP_COMMIT_DELAY_MS = 450L
        private const val END_SAFETY_MARGIN_MS = 1_000L
    }
}
