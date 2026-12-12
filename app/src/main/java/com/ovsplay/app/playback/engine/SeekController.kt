package com.ovsplay.app.playback.engine

import android.os.SystemClock
import com.ovsplay.app.playback.debug.PlaybackDiagnosticLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    private val onExecuteSeek: (targetMs: Long, fastSeek: Boolean, preferPreviousSync: Boolean) -> Unit,
    private val readElapsedMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val readIsSeekInFlight: () -> Boolean = { false }
) {

    data class PendingSeek(
        val targetMs: Long,
        val exact: Boolean,
        val clampWhenDurationKnown: Boolean = false,
        val preferPreviousSync: Boolean = true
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

    fun submitSeek(positionMs: Long, exact: Boolean = false) {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null
        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = null
        doubleTapAccumulatedTargetMs = null
        doubleTapAccumulatedDeltaMs = 0L

        val hasDuration = readDurationMs() > 0L
        val currentPos = readCurrentPositionMs()
        val target = if (hasDuration) clampTarget(positionMs) else positionMs.coerceAtLeast(0L)
        onPreviewPosition(target)
        dispatchOrQueue(
            PendingSeek(
                targetMs = target,
                exact = exact,
                clampWhenDurationKnown = !hasDuration,
                preferPreviousSync = target < currentPos
            ),
            source = if (exact) "JUMP_EXACT" else "SEEK_FAST"
        )
    }

    /**
     * Executes a programmatic recovery/skip seek immediately without any debounce delay.
     */
    fun submitRecoverySeek(positionMs: Long, exact: Boolean = false) {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null
        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = null
        queueTimeoutJob?.cancel()
        queueTimeoutJob = null
        queuedSeek = null
        doubleTapAccumulatedTargetMs = null
        doubleTapAccumulatedDeltaMs = 0L

        val hasDuration = readDurationMs() > 0L
        val target = if (hasDuration) clampTarget(positionMs) else positionMs.coerceAtLeast(0L)
        onPreviewPosition(target)
        dispatchOrQueue(
            PendingSeek(
                targetMs = target,
                exact = exact,
                clampWhenDurationKnown = !hasDuration,
                preferPreviousSync = false
            ),
            source = "SEEK_RECOVERY"
        )
    }

    fun submitLiveScrub(positionMs: Long) {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null
        doubleTapCommitJob?.cancel()
        doubleTapCommitJob = null
        doubleTapAccumulatedTargetMs = null
        doubleTapAccumulatedDeltaMs = 0L

        val hasDuration = readDurationMs() > 0L
        val target = if (hasDuration) clampTarget(positionMs) else positionMs.coerceAtLeast(0L)
        onPreviewPosition(target)
    }

    fun submitAccumulatedDoubleTap(stepDeltaMs: Long): Pair<Long, Long> {
        scrubDebounceJob?.cancel()
        scrubDebounceJob = null

        val isContinuingBurst = doubleTapCommitJob?.isActive == true
        val base = doubleTapAccumulatedTargetMs
            ?: queuedSeek?.targetMs
            ?: if (readIsSeekInFlight() || isInPostSeekIgnoreWindow()) lastDispatchedTargetMs else readCurrentPositionMs()
        val hasDuration = readDurationMs() > 0L
        val rawNext = (base + stepDeltaMs).coerceAtLeast(0L)
        val nextTarget = if (hasDuration) clampTarget(rawNext) else rawNext
        doubleTapAccumulatedTargetMs = nextTarget
        doubleTapAccumulatedDeltaMs += stepDeltaMs
        val totalDeltaMs = doubleTapAccumulatedDeltaMs
        val preferPrevSync = totalDeltaMs < 0L
        onPreviewPosition(nextTarget)

        if (!isContinuingBurst) {
            dispatchOrQueue(
                PendingSeek(
                    targetMs = nextTarget,
                    exact = false,
                    clampWhenDurationKnown = !hasDuration,
                    preferPreviousSync = preferPrevSync
                ),
                source = "DOUBLE_TAP_IMMEDIATE"
            )
            doubleTapCommitJob?.cancel()
            doubleTapCommitJob = scope.launch {
                delay(DOUBLE_TAP_COMMIT_DELAY_MS)
                val finalTarget = doubleTapAccumulatedTargetMs
                val finalDelta = doubleTapAccumulatedDeltaMs
                doubleTapAccumulatedTargetMs = null
                doubleTapAccumulatedDeltaMs = 0L
                if (finalTarget != null && finalTarget != lastDispatchedTargetMs) {
                    dispatchOrQueue(
                        PendingSeek(
                            targetMs = finalTarget,
                            exact = false,
                            clampWhenDurationKnown = readDurationMs() <= 0L,
                            preferPreviousSync = finalDelta < 0L
                        ),
                        source = "DOUBLE_TAP"
                    )
                }
            }
        } else {
            doubleTapCommitJob?.cancel()
            doubleTapCommitJob = scope.launch {
                delay(DOUBLE_TAP_COMMIT_DELAY_MS)
                val commitTarget = doubleTapAccumulatedTargetMs ?: nextTarget
                val finalDelta = doubleTapAccumulatedDeltaMs
                doubleTapAccumulatedTargetMs = null
                doubleTapAccumulatedDeltaMs = 0L
                dispatchOrQueue(
                    PendingSeek(
                        targetMs = commitTarget,
                        exact = false,
                        clampWhenDurationKnown = readDurationMs() <= 0L,
                        preferPreviousSync = finalDelta < 0L
                    ),
                    source = "DOUBLE_TAP"
                )
            }
        }
        return totalDeltaMs to nextTarget
    }

    fun flushQueuedSeekIfReady() {
        val pending = queuedSeek ?: return
        if (!canSeekImmediately() || readIsSeekInFlight()) return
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
            ?: if (readIsSeekInFlight() || isInPostSeekIgnoreWindow()) lastDispatchedTargetMs else fallbackMs
    }

    private fun canSeekImmediately(): Boolean {
        val status = readStatus()
        if (!readIsSeekable() && readDurationMs() <= 0L) return false
        return status == PlaybackStatus.PLAYING ||
            status == PlaybackStatus.PAUSED ||
            status == PlaybackStatus.BUFFERING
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

        if (!canSeekImmediately() || readIsSeekInFlight()) {
            queuedSeek = req
            onSeekingChanged(true)
            startQueueTimeout(source)
            PlaybackDiagnosticLog.record(
                "SEEK",
                "Queued [$source] target=${req.targetMs}ms (status=$status, seekable=${readIsSeekable()}, inFlight=${readIsSeekInFlight()})"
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
                if (canSeekImmediately()) {
                    PlaybackDiagnosticLog.record(
                        "SEEK",
                        "Flushing coalesced seek after ${MAX_QUEUE_WAIT_MS}ms in-flight wait [$source] target=${stale.targetMs}ms"
                    )
                    executeNow(stale, source = "${source}_TIMEOUT_FLUSH")
                } else {
                    onSeekingChanged(false)
                    PlaybackDiagnosticLog.record(
                        "SEEK",
                        "Dropped queued seek after ${MAX_QUEUE_WAIT_MS}ms timeout [$source] target=${stale.targetMs}ms (status=${readStatus()}, seekable=${readIsSeekable()})"
                    )
                }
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
            "Exec [$source] target=${finalTarget}ms fast=$fastSeek prevSync=${req.preferPreviousSync} dur=${readDurationMs()}ms"
        )
        onExecuteSeek(finalTarget, fastSeek, req.preferPreviousSync)
    }

    companion object {
        const val POST_SEEK_IGNORE_MS = 750L
        const val MAX_QUEUE_WAIT_MS = 1_500L
        private const val DOUBLE_TAP_COMMIT_DELAY_MS = 130L
        private const val END_SAFETY_MARGIN_MS = 1_000L
    }
}