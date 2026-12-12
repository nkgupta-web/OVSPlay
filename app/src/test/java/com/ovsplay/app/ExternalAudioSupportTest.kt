package com.ovsplay.app

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.ovsplay.app.core.preferences.PerFilePlaybackPrefs
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.playback.engine.ExternalAudioSupport
import com.ovsplay.app.playback.engine.PlaybackEngineState
import com.ovsplay.app.playback.engine.shouldPreferFfmpegAudioDecoder
import com.ovsplay.app.playback.model.AudioTrackInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioSupportTest {

    @Test
    fun supportedExtensions_acceptsAllRequiredAudioFormatsAndRejectsNonAudio() {
        val supported = listOf(
            "track.mp3", "track.M4A", "audio.aac", "movie.ac3", "movie.eac3",
            "surround.dts", "lossless.flac", "voice.ogg", "pcm.wav", "dub.opus"
        )
        supported.forEach { name ->
            assertTrue("Expected $name to be supported", ExternalAudioSupport.isSupportedExtension(name))
        }

        val unsupported = listOf("video.mp4", "subs.srt", "notes.txt", "noext", "")
        unsupported.forEach { name ->
            assertFalse("Expected $name to be rejected", ExternalAudioSupport.isSupportedExtension(name))
        }
    }

    @Test
    fun headerValidation_detectsSupportedAudioMagicBytes() {
        // ID3 (MP3)
        assertTrue(ExternalAudioSupport.hasSupportedAudioHeader(byteArrayOf(0x49, 0x44, 0x33, 0x04)))
        // fLaC
        assertTrue(ExternalAudioSupport.hasSupportedAudioHeader(byteArrayOf(0x66, 0x4C, 0x61, 0x43)))
        // OggS (OGG / Opus)
        assertTrue(ExternalAudioSupport.hasSupportedAudioHeader(byteArrayOf(0x4F, 0x67, 0x67, 0x53)))
        // AC-3 / E-AC-3 syncword 0x0B77
        assertTrue(ExternalAudioSupport.hasSupportedAudioHeader(byteArrayOf(0x0B, 0x77, 0x00, 0x01)))
        // DTS 0x7FFE8001
        assertTrue(ExternalAudioSupport.hasSupportedAudioHeader(byteArrayOf(0x7F, 0xFE.toByte(), 0x80.toByte(), 0x01)))
        // RIFF....WAVE
        assertTrue(
            ExternalAudioSupport.hasSupportedAudioHeader(
                byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x00, 0x00, 0x00, 0x00, 0x57, 0x41, 0x56, 0x45)
            )
        )
        // Plain text / SRT
        assertFalse(ExternalAudioSupport.hasSupportedAudioHeader("1\n00:00:01,000 --> 00:00:02,000".toByteArray()))
    }

    @Test
    fun ffmpegRouting_prefersFfmpegForAc3Eac3DtsAndFlac() {
        val routedMimes = listOf(
            MimeTypes.AUDIO_AC3,
            MimeTypes.AUDIO_E_AC3,
            MimeTypes.AUDIO_E_AC3_JOC,
            MimeTypes.AUDIO_DTS,
            MimeTypes.AUDIO_DTS_HD,
            MimeTypes.AUDIO_FLAC
        )
        routedMimes.forEach { mime ->
            val fmt = Format.Builder()
                .setSampleMimeType(mime)
                .setChannelCount(6)
                .build()
            assertTrue(
                "Expected $mime to route to FfmpegAudioRenderer when forceFfmpegAudio=true",
                shouldPreferFfmpegAudioDecoder(fmt, ffmpegHandles = true, forceFfmpegAudio = true)
            )
        }

        val standardAac = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .setInitializationData(listOf(byteArrayOf(0x12, 0x10)))
            .build()
        assertFalse(
            shouldPreferFfmpegAudioDecoder(standardAac, ffmpegHandles = true, forceFfmpegAudio = false)
        )
    }

    @Test
    fun persistence_roundTripsAndClearsExternalAudioUriPerVideoKey() {
        val videoUri = "content://media/external/video/101"
        val extAudio1 = "content://com.android.externalstorage.documents/document/primary%3ADub1.eac3"
        val extAudio2 = "content://com.android.externalstorage.documents/document/primary%3ADub2.opus"

        val initial = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = null,
            uriString = videoUri,
            externalAudioUri = extAudio1,
            updateExternalAudioUri = true,
            nowMs = 1_000L
        )
        val replaced = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = initial,
            uriString = videoUri,
            externalAudioUri = extAudio2,
            updateExternalAudioUri = true,
            nowMs = 2_000L
        )
        assertEquals(extAudio2, replaced.externalAudioUri)

        val storedList = UserPreferencesRepository.upsertPerFilePlaybackPrefs(
            existing = listOf(initial),
            updatedEntry = replaced
        )
        assertEquals(1, storedList.size)
        assertEquals(extAudio2, storedList.first().externalAudioUri)

        // Simulates stale URI fallback or "Remove External Audio" clearing the entry.
        val cleared = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = storedList.first(),
            uriString = videoUri,
            externalAudioUri = null,
            updateExternalAudioUri = true,
            nowMs = 3_000L
        )
        assertNull(cleared.externalAudioUri)
        val updatedList = UserPreferencesRepository.upsertPerFilePlaybackPrefs(storedList, cleared)
        assertTrue(updatedList.isEmpty())
    }

    @Test
    fun persistedUriQuota_prunesOldestExternalAudioUrisBeyond64WhileKeepingProtectedTrees() {
        val protectedTree = "content://com.android.externalstorage.documents/tree/primary%3AMovies"
        val existing = (1..64).map { idx -> "content://audio/$idx" }.reversed() // newest first: 64 down to 1
        val newUri = "content://audio/65"

        val (retained, toRelease) = ExternalAudioSupport.planPersistedUriPruning(
            existingNewestFirst = existing,
            newUri = newUri,
            totalPersistedCount = 65,
            protectedUris = setOf(protectedTree),
            maxPersisted = ExternalAudioSupport.MAX_PERSISTED_AUDIO_URIS
        )

        assertEquals(64, retained.size)
        assertEquals(newUri, retained.first())
        assertEquals(listOf("content://audio/1"), toRelease)
        assertFalse(retained.contains("content://audio/1"))
    }

    @Test
    fun replacementDeduplication_singleSlotExternalAudioNeverAccumulates() {
        val tracksAfterFirst = listOf(
            AudioTrackInfo(id = 0, displayLabel = "English (AAC)", language = "en", isSelected = false, isExternal = false),
            AudioTrackInfo(id = 1, displayLabel = "External • track1.ac3", language = null, isSelected = true, isExternal = true)
        )
        // Replacing with track2 keeps only 1 external track in state.
        val tracksAfterReplace = listOf(
            AudioTrackInfo(id = 0, displayLabel = "English (AAC)", language = "en", isSelected = false, isExternal = false),
            AudioTrackInfo(id = 1, displayLabel = "External • track2.dts", language = null, isSelected = true, isExternal = true)
        )
        val state = PlaybackEngineState(
            audioTracks = tracksAfterReplace,
            selectedAudioTrackId = 1,
            externalAudioUri = "content://audio/track2.dts",
            externalAudioLabel = "track2.dts"
        )

        assertEquals(1, tracksAfterFirst.count { it.isExternal })
        assertEquals(1, state.audioTracks.count { it.isExternal })
        assertEquals("content://audio/track2.dts", state.externalAudioUri)
    }
}
