package com.ovsplay.app

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.playback.engine.AudioDelayAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioDelaySyncTest {

    private fun pcmBuffer(bytes: Int, fillByte: Byte = 0x2A): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        for (i in 0 until bytes) {
            buf.put(fillByte)
        }
        buf.flip()
        return buf
    }

    @Test
    fun clampBounds_enforcesMinus5000ToPlus5000Ms() {
        val processor = AudioDelayAudioProcessor()
        processor.setDelayMs(-9_000L)
        assertEquals(-5_000L, processor.getDelayMs())

        processor.setDelayMs(9_000L)
        assertEquals(5_000L, processor.getDelayMs())

        processor.setDelayMs(0L)
        assertEquals(0L, processor.getDelayMs())
    }

    @Test
    fun nonCumulativeAbsoluteOffsets_negativeTransitionsDoNotDrift() {
        val processor = AudioDelayAudioProcessor()
        // 48kHz stereo 16-bit PCM -> 4 bytes/frame, 192,000 bytes/sec
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata(C.TIME_UNSET))

        // -500ms => 96,000 bytes
        processor.setDelayMs(-500L)
        processor.queueInput(pcmBuffer(200_000))
        val out1 = processor.getOutput()
        assertEquals(104_000, out1.remaining())
        assertEquals(-96_000L, processor.currentAppliedBytesForTest())

        // Transition -500ms -> -600ms => only 19,200 additional bytes should be dropped
        processor.setDelayMs(-600L)
        processor.queueInput(pcmBuffer(48_000))
        val out2 = processor.getOutput()
        assertEquals(28_800, out2.remaining())
        assertEquals(-115_200L, processor.currentAppliedBytesForTest())

        // Steady state: no further dropping on subsequent buffers
        processor.queueInput(pcmBuffer(48_000))
        val out3 = processor.getOutput()
        assertEquals(48_000, out3.remaining())
        assertEquals(-115_200L, processor.currentAppliedBytesForTest())
    }

    @Test
    fun nonCumulativeAbsoluteOffsets_positiveAndBackToNegativeTransitions() {
        val processor = AudioDelayAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata(C.TIME_UNSET))

        // +200ms => 38,400 bytes buffered
        processor.setDelayMs(200L)
        processor.queueInput(pcmBuffer(48_000))
        val out1 = processor.getOutput()
        assertEquals(9_600, out1.remaining())
        assertEquals(38_400, processor.currentBufferedBytesForTest())
        assertEquals(38_400L, processor.currentAppliedBytesForTest())

        // Transition +200ms -> -100ms (-19,200 bytes)
        processor.setDelayMs(-100L)
        processor.queueInput(pcmBuffer(48_000))
        val out2 = processor.getOutput()
        assertEquals(28_800, out2.remaining())
        assertEquals(0, processor.currentBufferedBytesForTest())
        assertEquals(-19_200L, processor.currentAppliedBytesForTest())
    }

    @Test
    fun flush_resetsRingAndAppliedOffsetCleanly() {
        val processor = AudioDelayAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata(C.TIME_UNSET))

        processor.setDelayMs(300L)
        processor.queueInput(pcmBuffer(60_000))
        assertTrue(processor.currentBufferedBytesForTest() > 0)

        processor.flush(AudioProcessor.StreamMetadata(C.TIME_UNSET))
        assertEquals(0, processor.currentBufferedBytesForTest())
        assertEquals(0L, processor.currentAppliedBytesForTest())
        assertEquals(300L, processor.getDelayMs())
    }

    @Test
    fun boundedMemory_capsMultiChannelPcmBufferWithinCeiling() {
        val processor = AudioDelayAudioProcessor()
        // 7.1 (8ch) @ 192kHz 16-bit PCM => 16 bytes/frame, 5s raw = 15.36MB (> 6MB cap)
        processor.configure(AudioProcessor.AudioFormat(192_000, 8, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata(C.TIME_UNSET))

        processor.setDelayMs(5_000L)
        repeat(8) {
            processor.queueInput(pcmBuffer(1024 * 1024))
            processor.getOutput()
        }
        assertTrue(
            "Expected buffered bytes (${processor.currentBufferedBytesForTest()}) <= ${AudioDelayAudioProcessor.MAX_RING_BYTES}",
            processor.currentBufferedBytesForTest() <= AudioDelayAudioProcessor.MAX_RING_BYTES
        )
    }

    @Test
    fun embeddedVsExternalDelay_isolatedAndResetOnNewExternalAudio() {
        val videoUri = "content://media/external/video/99"
        val ext1 = "content://audio/ext1.eac3"
        val ext2 = "content://audio/ext2.opus"

        val withEmbeddedDelay = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = null,
            uriString = videoUri,
            embeddedAudioDelayMs = -250L,
            updateEmbeddedAudioDelay = true,
            nowMs = 1_000L
        )
        val withExternalDelay = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = withEmbeddedDelay,
            uriString = videoUri,
            externalAudioUri = ext1,
            updateExternalAudioUri = true,
            externalAudioDelayMs = 450L,
            updateExternalAudioDelay = true,
            nowMs = 2_000L
        )
        assertEquals(-250L, withExternalDelay.embeddedAudioDelayMs)
        assertEquals(450L, withExternalDelay.externalAudioDelayMs)

        // Loading a new external audio resets externalAudioDelayMs to 0L without touching embeddedAudioDelayMs
        val withNewExternal = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = withExternalDelay,
            uriString = videoUri,
            externalAudioUri = ext2,
            updateExternalAudioUri = true,
            externalAudioDelayMs = 0L,
            updateExternalAudioDelay = true,
            nowMs = 3_000L
        )
        assertEquals(-250L, withNewExternal.embeddedAudioDelayMs)
        assertEquals(0L, withNewExternal.externalAudioDelayMs)
    }

    @Test
    fun floatPcmEncoding_configuredAndShiftedForFfmpegAudioRenderer() {
        val processor = AudioDelayAudioProcessor()
        // 48kHz stereo 32-bit float PCM -> 8 bytes/frame, 384,000 bytes/sec
        val configured = processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_FLOAT, configured.encoding)
        processor.flush(AudioProcessor.StreamMetadata(C.TIME_UNSET))

        // -100ms => 38,400 bytes dropped
        processor.setDelayMs(-100L)
        processor.queueInput(pcmBuffer(96_000))
        val out = processor.getOutput()
        assertEquals(57_600, out.remaining())
        assertEquals(-38_400L, processor.currentAppliedBytesForTest())
    }
}
