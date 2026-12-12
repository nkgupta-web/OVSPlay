package com.ovsplay.app

import com.ovsplay.app.domain.VideoSeriesParser
import com.ovsplay.app.ui.screens.home.VideoFilterPreset
import com.ovsplay.app.ui.screens.home.formatResolutionTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VideoSeriesParserTest {

    @Test
    fun formatCleanVideoTitle_cleansSceneDotsAndUnderscoresPreservingDecimals() {
        assertEquals(
            "Severance S01E01 Good News About Hell 1080p",
            VideoSeriesParser.formatCleanVideoTitle("Severance.S01E01.Good.News.About.Hell.1080p.mkv")
        )
        assertEquals(
            "Dune Part Two 2024 DD5.1 Atmos",
            VideoSeriesParser.formatCleanVideoTitle("Dune_Part_Two_2024_DD5.1_Atmos.mp4")
        )
        assertEquals(
            "Family Video 2025",
            VideoSeriesParser.formatCleanVideoTitle("Family Video 2025.mov")
        )
    }

    @Test
    fun parseEpisodeFromName_handlesStandardAndAnimePatternsAndGroupsSameSeriesKey() {
        val fromDownload = VideoSeriesParser.parseEpisodeFromName(
            rawName = "Stranger.Things.S01E01.Chapter.One.1080p.mkv",
            fallbackFolderName = "Download"
        )
        val fromTelegram = VideoSeriesParser.parseEpisodeFromName(
            rawName = "Stranger Things S01E02 The Weirdo on Maple Street.mp4",
            fallbackFolderName = "Telegram"
        )
        assertNotNull(fromDownload)
        assertNotNull(fromTelegram)
        assertEquals(fromDownload!!.seriesKey, fromTelegram!!.seriesKey)
        assertEquals(1, fromDownload.seasonNumber)
        assertEquals(1, fromDownload.episodeNumber)
        assertEquals(2, fromTelegram.episodeNumber)

        val seasonWord = VideoSeriesParser.parseEpisodeFromName("Breaking Bad Season 2 Episode 05.mkv")
        assertNotNull(seasonWord)
        assertEquals("breaking bad", seasonWord!!.seriesKey)
        assertEquals(2, seasonWord.seasonNumber)
        assertEquals(5, seasonWord.episodeNumber)

        val epDot = VideoSeriesParser.parseEpisodeFromName("Solo Leveling Ep.4 1080p.mkv")
        assertNotNull(epDot)
        assertEquals(1, epDot!!.seasonNumber)
        assertEquals(4, epDot.episodeNumber)

        val bracketAnime = VideoSeriesParser.parseEpisodeFromName("Jujutsu Kaisen [07] 1080p.mkv")
        assertNotNull(bracketAnime)
        assertEquals(7, bracketAnime!!.episodeNumber)

        val dashEp = VideoSeriesParser.parseEpisodeFromName("Dark - 03 - Past and Present.mkv")
        assertNotNull(dashEp)
        assertEquals("dark", dashEp!!.seriesKey)
        assertEquals(3, dashEp.episodeNumber)

        val partEp = VideoSeriesParser.parseEpisodeFromName("Dune Part 2 2160p.mkv")
        assertNotNull(partEp)
        assertEquals("dune", partEp!!.seriesKey)
        assertEquals(2, partEp.episodeNumber)

        val folderFallback = VideoSeriesParser.parseEpisodeFromName(
            rawName = "S01E03.mkv",
            fallbackFolderName = "Fallout"
        )
        assertNotNull(folderFallback)
        assertEquals("fallout", folderFallback!!.seriesKey)
        assertEquals(3, folderFallback.episodeNumber)
    }

    @Test
    fun parseEpisodeFromName_ignoresMovieYearsAndResolutions() {
        assertNull(VideoSeriesParser.parseEpisodeFromName("Inception.2010.1080p.BluRay.mkv"))
        assertNull(VideoSeriesParser.parseEpisodeFromName("Sample_1920x1080_4K.mp4"))
        assertNull(VideoSeriesParser.parseEpisodeFromName("Interstellar [2014] [2160p].mkv"))
    }

    @Test
    fun videoFilterPresets_followExpectedOrder() {
        assertEquals(
            listOf("All", "Continue", "Recent", "Unwatched", "Series", "4K"),
            VideoFilterPreset.entries.map { it.label }
        )
    }

    @Test
    fun formatResolutionTag_snapsWidescreenEncodesCleanly() {
        assertEquals("4K", formatResolutionTag(3840, 1600))
        assertEquals("1080p", formatResolutionTag(1920, 800))
        assertEquals("720p", formatResolutionTag(1280, 534))
        assertEquals("480p", formatResolutionTag(854, 358))
        assertEquals("360p", formatResolutionTag(640, 360))
    }
}
