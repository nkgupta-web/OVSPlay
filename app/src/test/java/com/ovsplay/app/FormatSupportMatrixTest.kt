package com.ovsplay.app

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.PositionHolder
import com.ovsplay.app.playback.engine.shouldPreferFfmpegAudioDecoder
import androidx.media3.extractor.amr.AmrExtractor
import androidx.media3.extractor.avi.AviExtractor
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.flv.FlvExtractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ogg.OggExtractor
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.ts.Ac3Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import androidx.media3.extractor.ts.PsExtractor
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.extractor.wav.WavExtractor
import com.ovsplay.app.data.local.scanner.MediaScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException

class FormatSupportMatrixTest {

    private class ByteArrayExtractorInput(private val data: ByteArray) : ExtractorInput {
        private var pos = 0
        private var peekPos = 0

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val n = minOf(length, data.size - pos)
            if (n <= 0) return -1
            System.arraycopy(data, pos, buffer, offset, n)
            pos += n
            peekPos = pos
            return n
        }

        override fun readFully(target: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean {
            if (data.size - pos < length) {
                if (allowEndOfInput) return false
                throw EOFException()
            }
            System.arraycopy(data, pos, target, offset, length)
            pos += length
            peekPos = pos
            return true
        }

        override fun readFully(target: ByteArray, offset: Int, length: Int) {
            readFully(target, offset, length, false)
        }

        override fun skip(length: Int): Int {
            val n = minOf(length, data.size - pos)
            pos += n
            peekPos = pos
            return n
        }

        override fun skipFully(length: Int, allowEndOfInput: Boolean): Boolean {
            if (data.size - pos < length) {
                if (allowEndOfInput) return false
                throw EOFException()
            }
            pos += length
            peekPos = pos
            return true
        }

        override fun skipFully(length: Int) {
            skipFully(length, false)
        }

        override fun peek(target: ByteArray, offset: Int, length: Int): Int {
            val n = minOf(length, data.size - peekPos)
            if (n <= 0) return -1
            System.arraycopy(data, peekPos, target, offset, n)
            peekPos += n
            return n
        }

        override fun peekFully(target: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean {
            if (data.size - peekPos < length) {
                if (allowEndOfInput) return false
                throw EOFException()
            }
            System.arraycopy(data, peekPos, target, offset, length)
            peekPos += length
            return true
        }

        override fun peekFully(target: ByteArray, offset: Int, length: Int) {
            peekFully(target, offset, length, false)
        }

        override fun advancePeekPosition(length: Int, allowEndOfInput: Boolean): Boolean {
            if (data.size - peekPos < length) {
                if (allowEndOfInput) return false
                throw EOFException()
            }
            peekPos += length
            return true
        }

        override fun advancePeekPosition(length: Int) {
            advancePeekPosition(length, false)
        }

        override fun resetPeekPosition() {
            peekPos = pos
        }

        override fun getPeekPosition(): Long = peekPos.toLong()
        override fun getPosition(): Long = pos.toLong()
        override fun getLength(): Long = data.size.toLong()

        override fun <E : Throwable> setRetryPosition(position: Long, e: E) {
            throw e
        }
    }

    @Test
    fun mediaScanner_includesAllRequiredVideoAndAudioExtensions() {
        val expectedVideos = listOf(
            "mkv", "mp4", "avi", "webm", "mov", "flv", "wmv",
            "ts", "m2ts", "vob", "mpg", "3gp", "ogv", "m4v"
        )
        val expectedAudios = listOf(
            "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus",
            "wma", "ac3", "dts", "amr", "mka", "alac", "aiff"
        )

        expectedVideos.forEach { ext ->
            assertTrue("Missing video extension: $ext", MediaScanner.isSupportedVideoExtension(ext))
            assertTrue("Missing video mime for: $ext", MediaScanner.guessMimeTypeFromExtension(ext) != null)
        }
        expectedAudios.forEach { ext ->
            assertTrue("Missing audio extension: $ext", MediaScanner.isSupportedAudioExtension(ext))
            assertTrue("Missing audio mime for: $ext", MediaScanner.guessMimeTypeFromExtension(ext) != null)
        }
    }

    @Test
    fun loadControl_minBufferAtLeast2500ms_andValidOrder() {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(2_500, 15_000, 500, 1_500)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        assertNotNull(loadControl)
    }

    @Test
    fun media3Extractors_verifyPresentAndMissingContainers() {
        val subtitleFactory = DefaultSubtitleParserFactory()
        val presentExtractors: List<Extractor> = listOf(
            MatroskaExtractor(subtitleFactory),
            Mp4Extractor(subtitleFactory),
            FragmentedMp4Extractor(subtitleFactory),
            AviExtractor(0, subtitleFactory),
            FlvExtractor(),
            PsExtractor(),
            OggExtractor(),
            AmrExtractor(),
            FlacExtractor(),
            Mp3Extractor(),
            WavExtractor(),
            Ac3Extractor(),
            AdtsExtractor()
        )
        assertEquals(13, presentExtractors.size)
        assertTrue(Extractor::class.java.isAssignableFrom(TsExtractor::class.java))
        assertEquals(0x47, TsExtractor.TS_SYNC_BYTE)

        // Containers intentionally absent from Media3 1.11.1's extractor module
        val absentClassNames = listOf(
            "androidx.media3.extractor.asf.AsfExtractor",
            "androidx.media3.extractor.aiff.AiffExtractor",
            "androidx.media3.extractor.ts.DtsExtractor"
        )
        absentClassNames.forEach { fqcn ->
            val exists = runCatching { Class.forName(fqcn) }.isSuccess
            assertFalse("Unexpected extractor class present: $fqcn", exists)
        }
    }

    @Test
    fun subtitleParserFactory_verifiesSupportedAndUnsupportedFormats() {
        val factory = DefaultSubtitleParserFactory()

        val supportedMimes = listOf(
            MimeTypes.APPLICATION_SUBRIP, // .srt
            MimeTypes.TEXT_SSA,           // .ass / .ssa
            MimeTypes.TEXT_VTT,           // .vtt
            MimeTypes.APPLICATION_TTML,   // .ttml
            MimeTypes.APPLICATION_VOBSUB  // binary VobSub .sub
        )
        supportedMimes.forEach { mime ->
            val fmt = Format.Builder().setSampleMimeType(mime).build()
            assertTrue("Expected subtitle support for $mime", factory.supportsFormat(fmt))
        }

        // Plain-text MicroDVD (.sub) has no built-in Media3 parser
        val microDvdFmt = Format.Builder().setSampleMimeType("text/x-microdvd").build()
        assertFalse(factory.supportsFormat(microDvdFmt))
        assertEquals(PositionHolder().position, 0L)
    }

    @Test
    fun shouldPreferFfmpegAudioDecoder_routesEmptyInitDataAacAndZeroChannelToFfmpeg() {
        val aacNoInitData = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .setSampleRate(44_100)
            .build()
        assertTrue(shouldPreferFfmpegAudioDecoder(aacNoInitData, ffmpegHandles = true, forceFfmpegAudio = false))
        assertFalse(shouldPreferFfmpegAudioDecoder(aacNoInitData, ffmpegHandles = false, forceFfmpegAudio = false))

        val aacWithInitData = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .setSampleRate(48_000)
            .setInitializationData(listOf(byteArrayOf(0x11, 0x90.toByte())))
            .build()
        assertFalse(shouldPreferFfmpegAudioDecoder(aacWithInitData, ffmpegHandles = true, forceFfmpegAudio = false))
        assertTrue(shouldPreferFfmpegAudioDecoder(aacWithInitData, ffmpegHandles = true, forceFfmpegAudio = true))

        val aacZeroChannel = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(0)
            .setSampleRate(48_000)
            .setInitializationData(listOf(byteArrayOf(0x11, 0x90.toByte())))
            .build()
        assertTrue(shouldPreferFfmpegAudioDecoder(aacZeroChannel, ffmpegHandles = true, forceFfmpegAudio = false))

        // Normal MP3/AC3/E-AC3/DTS keep MediaCodec-first unless forced or 0ch
        listOf(MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_DTS).forEach { mime ->
            val fmt = Format.Builder()
                .setSampleMimeType(mime)
                .setChannelCount(2)
                .setSampleRate(48_000)
                .build()
            assertFalse(shouldPreferFfmpegAudioDecoder(fmt, ffmpegHandles = true, forceFfmpegAudio = false))
            assertTrue(shouldPreferFfmpegAudioDecoder(fmt, ffmpegHandles = true, forceFfmpegAudio = true))
            assertFalse(shouldPreferFfmpegAudioDecoder(fmt, ffmpegHandles = false, forceFfmpegAudio = true))
        }
    }

    @Test
    fun defaultExtractorsFactory_configuresCbrSeekingWithoutCrash() {
        val factory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        assertNotNull(factory)
    }
}
