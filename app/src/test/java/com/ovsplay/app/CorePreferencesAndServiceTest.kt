package com.ovsplay.app

import androidx.media3.common.MediaMetadata
import com.ovsplay.app.core.preferences.PerFilePlaybackPrefs
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.core.preferences.VaultAutoLockDelay
import com.ovsplay.app.playback.service.OvsMediaPlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CorePreferencesAndServiceTest {

    @Test
    fun perFilePlaybackPrefs_mergesIndependentUpdatesPreservingPreviousFields() {
        val step1 = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = null,
            uriString = "content://media/external/video/42",
            speed = 1.5f,
            audioTrackId = 2,
            updateAudioTrack = true,
            subtitleTrackId = -1,
            updateSubtitleTrack = true,
            subtitleDelayMs = 250L,
            updateSubtitleDelay = true,
            decoderModeName = "SW",
            updateDecoderMode = true,
            nowMs = 1_000L
        )
        val step2 = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = step1,
            uriString = "content://media/external/video/42",
            speed = 1.75f,
            nowMs = 2_000L
        )

        assertEquals("content://media/external/video/42", step2.uriString)
        assertEquals(1.75f, step2.speed ?: 0f, 0.001f)
        assertEquals(2, step2.audioTrackId)
        assertEquals(-1, step2.subtitleTrackId)
        assertEquals(250L, step2.subtitleDelayMs)
        assertEquals("SW", step2.decoderModeName)
        assertEquals(2_000L, step2.updatedAtMs)
    }

    @Test
    fun perFilePlaybackPrefs_lruEvictsOldestBeyondCap() {
        var list = emptyList<PerFilePlaybackPrefs>()
        for (i in 1..10) {
            val entry = PerFilePlaybackPrefs(
                uriString = "file:///video_$i.mkv",
                speed = 1.25f,
                updatedAtMs = i * 100L
            )
            list = UserPreferencesRepository.upsertPerFilePlaybackPrefs(
                existing = list,
                updatedEntry = entry,
                maxEntries = 5
            )
        }
        assertEquals(5, list.size)
        assertEquals("file:///video_10.mkv", list.first().uriString)
        assertEquals("file:///video_6.mkv", list.last().uriString)
    }

    @Test
    fun vaultAutoLockDelay_mapsKnownAndUnknownValuesSafely() {
        assertEquals(VaultAutoLockDelay.IMMEDIATE, VaultAutoLockDelay.fromDelayMs(0L))
        assertEquals(VaultAutoLockDelay.SEC_30, VaultAutoLockDelay.fromDelayMs(30_000L))
        assertEquals(VaultAutoLockDelay.MIN_1, VaultAutoLockDelay.fromDelayMs(60_000L))
        assertEquals(VaultAutoLockDelay.MIN_5, VaultAutoLockDelay.fromDelayMs(300_000L))
        assertEquals(VaultAutoLockDelay.NEVER, VaultAutoLockDelay.fromDelayMs(-1L))
        assertEquals(VaultAutoLockDelay.IMMEDIATE, VaultAutoLockDelay.fromDelayMs(12345L))
    }

    @Test
    fun privateMediaMetadata_strictlyMasksTitleArtistAndArtwork() {
        val leakedBase = MediaMetadata.Builder()
            .setTitle("Secret Vacation")
            .setDisplayTitle("Secret Vacation.mp4")
            .setArtist("Real Artist")
            .setAlbumTitle("Secret Album")
            .setArtworkData(byteArrayOf(1, 2, 3), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .build()

        val masked = OvsMediaPlaybackService.buildSanitizedMediaMetadata(
            media = null,
            isPrivate = true,
            base = leakedBase
        )

        assertEquals(OvsMediaPlaybackService.PRIVATE_MEDIA_TITLE, masked.title?.toString())
        assertEquals(OvsMediaPlaybackService.PRIVATE_MEDIA_TITLE, masked.displayTitle?.toString())
        assertNull(masked.artist)
        assertNull(masked.albumTitle)
        assertNull(masked.artworkUri)
        assertNull(masked.artworkData)
    }

    @Test
    fun publicMediaMetadata_preservesBaseTitleArtistAndArtwork() {
        val publicBase = MediaMetadata.Builder()
            .setTitle("Open Movie")
            .setArtist("Director Cut")
            .setArtworkData(byteArrayOf(9, 8, 7), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .build()

        val preserved = OvsMediaPlaybackService.buildSanitizedMediaMetadata(
            media = null,
            isPrivate = false,
            base = publicBase
        )

        assertEquals("Open Movie", preserved.title?.toString())
        assertEquals("Director Cut", preserved.artist?.toString())
        assertEquals(3, preserved.artworkData?.size)
    }
}
