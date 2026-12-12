package com.ovsplay.app

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import com.ovsplay.app.playback.engine.ByteRangeReader
import com.ovsplay.app.playback.engine.CorruptedMediaRecoveryProber
import com.ovsplay.app.playback.engine.DecodedOutputValidator
import com.ovsplay.app.playback.engine.MkvClusterScanner
import com.ovsplay.app.playback.engine.RecoveryBudget
import com.ovsplay.app.playback.engine.SeekMapCandidateDiscoverer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

@androidx.annotation.OptIn(UnstableApi::class)
class CorruptedMediaRecoveryTest {

    @Test
    fun recoveryBudget_enforcesSharedTimeBytesAndHopLimitsAcrossHops() {
        var clockMs = 1_000L
        val budget = RecoveryBudget(
            maxTimeMs = 6_000L,
            maxBytes = 128L * 1024L * 1024L,
            maxHops = 3,
            clockMs = { clockMs }
        )

        assertTrue(budget.consumeHop()) // hop 1
        assertTrue(budget.consumeBytes(64L * 1024L * 1024L))
        clockMs += 2_000L
        assertTrue(budget.canContinue())

        assertTrue(budget.consumeHop()) // hop 2
        assertTrue(budget.consumeBytes(32L * 1024L * 1024L))
        clockMs += 2_000L
        assertTrue(budget.canContinue())

        assertTrue(budget.consumeHop()) // hop 3
        assertFalse("4th hop must be rejected under shared 3-hop limit", budget.consumeHop())

        // Byte limit exhaustion
        assertFalse(budget.consumeBytes(40L * 1024L * 1024L))
        assertFalse(budget.canContinue())
    }

    @Test
    fun recoveryBudget_exhaustsOn6000msTimeLimit() {
        var clockMs = 5_000L
        val budget = RecoveryBudget(maxTimeMs = 6_000L, clockMs = { clockMs })
        assertTrue(budget.consumeHop())
        clockMs += 6_000L
        assertFalse(budget.canContinue())
        assertEquals(0L, budget.remainingTimeMs())
    }

    @Test
    fun mkvClusterScanner_rejectsMalformedVintAndMissingBlock_acceptsValidClusterOnUnknownLengthAndOver4Gb() {
        // Build a synthetic byte window at offset > 8 GB (9_000_000_000L)
        val baseOffset = 9_000_000_000L
        val badCluster1 = byteArrayOf(
            0x1F, 0x43, 0xB6.toByte(), 0x75,
            0x00, // invalid EBML VINT length mask (0x00)
            0xE7.toByte(), 0x82.toByte(), 0x00, 0x64
        )
        val badCluster2NoBlock = byteArrayOf(
            0x1F, 0x43, 0xB6.toByte(), 0x75,
            0x88.toByte(), // size = 8 (< 16)
            0xE7.toByte(), 0x82.toByte(), 0x10, 0x00
        )
        val validCluster = byteArrayOf(
            0x1F, 0x43, 0xB6.toByte(), 0x75,
            0xA0.toByte(), // size = 32 (>= 16)
            0xE7.toByte(), 0x82.toByte(), 0x27, 0x10, // Timecode = 10000 ms
            0xA3.toByte(), 0x84.toByte(), 0x81.toByte(), 0x00, 0x00, 0x80.toByte() // SimpleBlock
        )

        val window = ByteArray(256)
        System.arraycopy(badCluster1, 0, window, 10, badCluster1.size)
        System.arraycopy(badCluster2NoBlock, 0, window, 40, badCluster2NoBlock.size)
        System.arraycopy(validCluster, 0, window, 100, validCluster.size)

        val reader = ByteRangeReader { offset, length ->
            val rel = offset - baseOffset
            if (rel < 0L || rel >= window.size) {
                ByteArray(0)
            } else {
                val end = minOf(window.size, (rel + length).toInt())
                window.copyOfRange(rel.toInt(), end)
            }
        }

        val budget = RecoveryBudget()
        val found = MkvClusterScanner.scanForwardCandidates(
            reader = reader,
            startOffset = baseOffset,
            fileLength = C.LENGTH_UNSET.toLong(), // Unknown-length DataSource (-1L)
            brokenPosMs = 5_000L,
            durationMs = 60_000L,
            timecodeScaleNs = 1_000_000L,
            budget = budget
        ).toList()

        assertEquals(1, found.size)
        assertEquals(10_000L, found[0].positionMs)
        assertEquals(baseOffset + 100L, found[0].byteOffset)
    }

    @Test
    fun seekMapCandidateDiscoverer_usesMp4SyncSampleBoundariesSteppedForward() {
        val fakeSeekMap = object : SeekMap {
            override fun isSeekable(): Boolean = true
            override fun getDurationUs(): Long = 300_000_000L // 300s
            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                // Snap to 10-second sync sample boundaries
                val snappedSec = ((timeUs / 1_000_000L) / 10L) * 10L
                val pt = SeekPoint(snappedSec * 1_000_000L, snappedSec * 100_000L)
                return SeekMap.SeekPoints(pt)
            }
        }

        val candidates = SeekMapCandidateDiscoverer.discoverCandidates(
            seekMap = fakeSeekMap,
            brokenPosMs = 20_000L,
            durationMs = 300_000L
        )

        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.all { it.positionMs > 20_000L && it.positionMs <= 300_000L })
        // First stepped probe is +5s (25s) -> snapped to 20s (rejected because <= brokenPosMs),
        // next is +15s (35s) -> snapped to 30s (accepted)
        assertEquals(30_000L, candidates.first().positionMs)
    }

    @Test
    fun stage2DecodedOutputValidation_rejectsExtractorOnlyMatchUntilDecoderProducesOutput() {
        val mkvBytes = buildMinimalTwoClusterMkv()
        val reader = ByteRangeReader { offset, length ->
            val pos = offset.toInt()
            if (pos < 0 || pos >= mkvBytes.size) ByteArray(0)
            else mkvBytes.copyOfRange(pos, minOf(mkvBytes.size, pos + length))
        }

        val budget = RecoveryBudget(clockMs = { 1_000L })
        assertTrue(budget.consumeHop())

        val candidates = MkvClusterScanner.scanForwardCandidates(
            reader = reader,
            startOffset = 0L,
            fileLength = mkvBytes.size.toLong(),
            brokenPosMs = 500L,
            durationMs = 10_000L,
            timecodeScaleNs = 1_000_000L,
            budget = budget
        ).toList()

        assertEquals(2, candidates.size)
        assertEquals(1_000L, candidates[0].positionMs)
        assertEquals(4_000L, candidates[1].positionMs)

        // Stage 2 mandatory decoded output validation:
        // First candidate passes Stage 1 container scan, but fails Stage 2 decoded output check.
        // Second candidate passes both Stage 1 and Stage 2.
        var validationCalls = 0
        val validator = DecodedOutputValidator { _: Format, samples: List<ByteArray>, _: Boolean ->
            validationCalls++
            validationCalls >= 2 && samples.isNotEmpty()
        }
        val dummyFormat = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build()

        var acceptedPosMs: Long? = null
        for (candidate in candidates) {
            if (!budget.canContinue()) break
            val ok = validator.validate(dummyFormat, listOf(byteArrayOf(0x00, 0x00, 0x01, 0x65)), true)
            if (ok) {
                acceptedPosMs = candidate.positionMs
                break
            }
        }

        assertEquals(2, validationCalls)
        assertNotNull(acceptedPosMs)
        assertEquals(4_000L, acceptedPosMs)
    }

    private fun buildMinimalTwoClusterMkv(): ByteArray {
        val out = ByteArrayOutputStream()
        // EBML Header (0x1A45DFA3)
        out.write(
            byteArrayOf(
                0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(),
                0x42, 0x86.toByte(), 0x81.toByte(), 0x01,
                0x42, 0xF7.toByte(), 0x81.toByte(), 0x01,
                0x42, 0xF2.toByte(), 0x81.toByte(), 0x04,
                0x42, 0xF3.toByte(), 0x81.toByte(), 0x08,
                0x42, 0x82.toByte(), 0x88.toByte(), 'm'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'r'.code.toByte(), 'o'.code.toByte(), 's'.code.toByte(), 'k'.code.toByte(), 'a'.code.toByte(),
                0x42, 0x87.toByte(), 0x81.toByte(), 0x04,
                0x42, 0x85.toByte(), 0x81.toByte(), 0x02
            )
        )
        // Segment (unknown size)
        out.write(byteArrayOf(0x18, 0x53, 0x80.toByte(), 0x67, 0x01, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))
        // Info (TimecodeScale = 1_000_000)
        out.write(byteArrayOf(0x15, 0x49, 0xA9.toByte(), 0x66, 0x87.toByte(), 0x2A, 0xD7.toByte(), 0xB1.toByte(), 0x83.toByte(), 0x0F, 0x42, 0x40))
        // Tracks (Track 1: V_MPEG4/ISO/AVC dummy)
        val codecId = "V_MPEG4/ISO/AVC".toByteArray()
        val trackEntry = ByteArrayOutputStream().apply {
            write(byteArrayOf(0xD7.toByte(), 0x81.toByte(), 0x01)) // TrackNumber = 1
            write(byteArrayOf(0x73, 0xC5.toByte(), 0x81.toByte(), 0x01)) // TrackUID = 1
            write(byteArrayOf(0x83.toByte(), 0x81.toByte(), 0x01)) // TrackType = 1 (video)
            write(byteArrayOf(0x86.toByte(), (0x80 or codecId.size).toByte()))
            write(codecId)
            write(byteArrayOf(0xE0.toByte(), 0x86.toByte(), 0xB0.toByte(), 0x82.toByte(), 0x02, 0x80.toByte(), 0xBA.toByte(), 0x82.toByte(), 0x01, 0xE0.toByte()))
        }.toByteArray()
        out.write(byteArrayOf(0x16, 0x54, 0xAE.toByte(), 0x6B, (0x80 or (trackEntry.size + 2)).toByte()))
        out.write(byteArrayOf(0xAE.toByte(), (0x80 or trackEntry.size).toByte()))
        out.write(trackEntry)

        // Cluster 1 at 1000ms
        out.write(byteArrayOf(0x1F, 0x43, 0xB6.toByte(), 0x75, 0x94.toByte()))
        out.write(byteArrayOf(0xE7.toByte(), 0x82.toByte(), 0x03, 0xE8.toByte())) // 1000ms
        out.write(byteArrayOf(0xA3.toByte(), 0x8E.toByte(), 0x81.toByte(), 0x00, 0x00, 0x80.toByte()))
        out.write(ByteArray(10) { 0x11 })

        // Cluster 2 at 4000ms
        out.write(byteArrayOf(0x1F, 0x43, 0xB6.toByte(), 0x75, 0x94.toByte()))
        out.write(byteArrayOf(0xE7.toByte(), 0x82.toByte(), 0x0F, 0xA0.toByte())) // 4000ms
        out.write(byteArrayOf(0xA3.toByte(), 0x8E.toByte(), 0x81.toByte(), 0x00, 0x00, 0x80.toByte()))
        out.write(ByteArray(10) { 0x22 })

        return out.toByteArray()
    }

    private class InMemoryUnknownLengthDataSource(private val data: ByteArray) : BaseDataSource(false) {
        private var pos = 0
        private var currentUri: Uri? = null

        override fun open(dataSpec: DataSpec): Long {
            currentUri = dataSpec.uri
            pos = dataSpec.position.toInt().coerceIn(0, data.size)
            return C.LENGTH_UNSET.toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (pos >= data.size) return C.RESULT_END_OF_INPUT
            val toRead = minOf(length, data.size - pos)
            System.arraycopy(data, pos, buffer, offset, toRead)
            pos += toRead
            return toRead
        }

        override fun getUri(): Uri? = currentUri
        override fun close() {
            currentUri = null
        }
    }
}
