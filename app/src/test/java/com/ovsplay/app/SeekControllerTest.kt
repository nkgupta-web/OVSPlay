package com.ovsplay.app

import com.ovsplay.app.playback.engine.PlaybackStatus
import com.ovsplay.app.playback.engine.SeekController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekControllerTest {

    @Test
    fun mixed200Seeks_onThreeHourFile_clampsAndExecutesCleanly() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val durationMs = 3L * 3_600_000L // 10,800,000 ms (3 hours)
            var currentPosMs = 0L
            var elapsedMs = 1_000L
            val executed = mutableListOf<Pair<Long, Boolean>>()

            val controller = SeekController(
                scope = scope,
                readStatus = { PlaybackStatus.PLAYING },
                readIsSeekable = { true },
                readDurationMs = { durationMs },
                readCurrentPositionMs = { currentPosMs },
                readUserWantsPlaying = { true },
                onPreviewPosition = { currentPosMs = it },
                onSeekingChanged = {},
                onReopenAtTarget = { _, _ -> },
                onExecuteSeek = { target, fast, _ -> executed += target to fast },
                readElapsedMs = { elapsedMs }
            )

            for (i in 1..200) {
                elapsedMs += 400L
                when (i % 4) {
                    0 -> controller.submitSeek((i.toLong() * 60_000L) % (durationMs + 50_000L), exact = false)
                    1 -> controller.submitAccumulatedDoubleTap(10_000L)
                    2 -> controller.submitLiveScrub(i.toLong() * 45_000L)
                    else -> controller.submitSeek((i.toLong() * 30_000L).coerceAtMost(durationMs), exact = true)
                }
            }

            assertTrue("Expected interactive seeks to execute", executed.isNotEmpty())
            assertTrue(
                "All executed seek targets must stay clamped to duration - 1000ms",
                executed.all { (target, _) -> target in 0L..(durationMs - 1_000L) }
            )
            assertTrue(
                "Final tracking position stays clamped",
                currentPosMs in 0L..(durationMs - 1_000L)
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun initialSeek_notClampedUntilNewDurationIsKnown() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var status = PlaybackStatus.OPENING
            var seekable = false
            var durationMs = 0L // Reset to 0 when opening new media
            val executed = mutableListOf<Long>()

            val controller = SeekController(
                scope = scope,
                readStatus = { status },
                readIsSeekable = { seekable },
                readDurationMs = { durationMs },
                readCurrentPositionMs = { 0L },
                readUserWantsPlaying = { true },
                onPreviewPosition = {},
                onSeekingChanged = {},
                onReopenAtTarget = { _, _ -> },
                onExecuteSeek = { target, _, _ -> executed += target },
                readElapsedMs = { 1_000L }
            )

            val savedResumeMs = 12_757_971L
            controller.queueInitialSeek(savedResumeMs, exact = true)

            // Even if Playing fires momentarily with duration=0, do NOT execute unclamped seek prematurely.
            status = PlaybackStatus.PLAYING
            seekable = true
            controller.flushQueuedSeekIfReady()
            assertTrue(executed.isEmpty())

            // Now NEW media's 4h+ duration (15,000,000 ms) arrives via LengthChanged:
            durationMs = 15_000_000L
            controller.flushQueuedSeekIfReady()
            assertEquals(listOf(savedResumeMs), executed)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun seekInIdleOrEnded_triggersReopenAtTargetInsteadOfDeadQueue() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var status = PlaybackStatus.ENDED
            var seeking = false
            val reopens = mutableListOf<Pair<Long, String>>()
            val executed = mutableListOf<Long>()

            val controller = SeekController(
                scope = scope,
                readStatus = { status },
                readIsSeekable = { false },
                readDurationMs = { 3_600_000L },
                readCurrentPositionMs = { 3_600_000L },
                readUserWantsPlaying = { false },
                onPreviewPosition = {},
                onSeekingChanged = { seeking = it },
                onReopenAtTarget = { target, caller -> reopens += target to caller },
                onExecuteSeek = { target, _, _ -> executed += target },
                readElapsedMs = { 1_000L }
            )

            controller.submitSeek(500_000L, exact = false)
            assertTrue(reopens.size == 1 && reopens[0].first == 500_000L)
            assertTrue(executed.isEmpty())
            assertFalse(controller.hasQueuedSeek)
            assertTrue(seeking)

            reopens.clear()
            status = PlaybackStatus.IDLE
            controller.submitSeek(120_000L, exact = true)
            assertTrue(reopens.size == 1 && reopens[0].first == 120_000L)
            assertFalse(controller.hasQueuedSeek)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun recoverySeek_executesImmediatelyWithoutDebounce() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val executed = mutableListOf<Triple<Long, Boolean, Boolean>>()
            val controller = SeekController(
                scope = scope,
                readStatus = { PlaybackStatus.PAUSED },
                readIsSeekable = { true },
                readDurationMs = { 600_000L },
                readCurrentPositionMs = { 100_000L },
                readUserWantsPlaying = { false },
                onPreviewPosition = {},
                onSeekingChanged = {},
                onReopenAtTarget = { _, _ -> },
                onExecuteSeek = { target, fast, prevSync -> executed += Triple(target, fast, prevSync) },
                readElapsedMs = { 1_000L },
                readIsSeekInFlight = { false }
            )

            controller.submitRecoverySeek(250_000L)
            assertEquals(1, executed.size)
            assertEquals(250_000L, executed[0].first)
            assertFalse(executed[0].third)
            assertFalse(controller.hasQueuedSeek)
        } finally {
            scope.cancel()
        }
    }
}
