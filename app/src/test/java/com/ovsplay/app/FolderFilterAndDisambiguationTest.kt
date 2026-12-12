package com.ovsplay.app

import com.ovsplay.app.domain.model.FolderGroup
import com.ovsplay.app.domain.model.FolderMediaFilter
import com.ovsplay.app.domain.model.MediaOrigin
import com.ovsplay.app.domain.model.disambiguateFolderSubtitles
import com.ovsplay.app.domain.model.filterFoldersByMediaType
import com.ovsplay.app.domain.model.formatFolderDisambiguationPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderFilterAndDisambiguationTest {

    private fun folder(
        key: String,
        name: String,
        relativePath: String?,
        videoCount: Int = 0,
        audioCount: Int = 0,
        origin: MediaOrigin = MediaOrigin.MEDIA_STORE
    ) = FolderGroup(
        folderKey = key,
        name = name,
        origin = origin,
        relativePath = relativePath,
        safTreeUri = if (origin == MediaOrigin.SAF_TREE) "content://tree/$key" else null,
        videoCount = videoCount,
        audioCount = audioCount,
        totalSizeBytes = 1_024L,
        latestModifiedSec = 100L
    )

    @Test
    fun folderFilter_filtersAllVideosAndAudioCorrectly() {
        val videoOnly = folder("k_vid", "Movies", "Movies/", videoCount = 4, audioCount = 0)
        val audioOnly = folder("k_aud", "Music", "Music/", videoCount = 0, audioCount = 12)
        val mixed = folder("k_mix", "Downloads", "Download/", videoCount = 2, audioCount = 3)
        val all = listOf(videoOnly, audioOnly, mixed)

        assertEquals(listOf(videoOnly, audioOnly, mixed), filterFoldersByMediaType(all, FolderMediaFilter.ALL))
        assertEquals(listOf(videoOnly, mixed), filterFoldersByMediaType(all, FolderMediaFilter.VIDEOS))
        assertEquals(listOf(audioOnly, mixed), filterFoldersByMediaType(all, FolderMediaFilter.AUDIO))
    }

    @Test
    fun folderDisambiguation_addsRelativePathOnlyForDuplicateLeafNames() {
        val tgMovies = folder("k1", "Telegram", "Movies/Telegram/", videoCount = 5)
        val tgMusic = folder("k2", "Telegram", "Music/Telegram/", audioCount = 8)
        val unique = folder("k3", "Camera", "DCIM/Camera/", videoCount = 10)
        val safBlank = folder("k4", "Camera", null, videoCount = 2, origin = MediaOrigin.SAF_TREE)

        val map = disambiguateFolderSubtitles(listOf(tgMovies, tgMusic, unique, safBlank))
        assertEquals("Movies/Telegram", map["k1"])
        assertEquals("Music/Telegram", map["k2"])
        assertEquals("DCIM/Camera", map["k3"])
        assertEquals("SAF Storage", map["k4"])

        val uniqueOnlyMap = disambiguateFolderSubtitles(listOf(tgMovies, unique))
        assertNull(uniqueOnlyMap["k1"])
        assertNull(uniqueOnlyMap["k3"])
        assertEquals("Internal Storage", formatFolderDisambiguationPath(folder("k5", "Root", "")))
    }
}
