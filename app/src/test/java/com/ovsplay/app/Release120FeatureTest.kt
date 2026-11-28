package com.ovsplay.app

import com.ovsplay.app.core.preferences.SoundProfilePreset
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.core.updater.GitHubUpdateManager
import com.ovsplay.app.ui.components.formatAudioFormatPill
import com.ovsplay.app.ui.screens.home.HomeViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Release120FeatureTest {

    @Test
    fun video4KFilter_matchesStandardAndCinema4K_excludesQhd1440p() {
        assertTrue(HomeViewModel.isVideo4K(3840, 2160))
        assertTrue(HomeViewModel.isVideo4K(3840, 1600))
        assertTrue(HomeViewModel.isVideo4K(4096, 1716))
        assertTrue(HomeViewModel.isVideo4K(2160, 3840))
        assertFalse(HomeViewModel.isVideo4K(2560, 1440))
        assertFalse(HomeViewModel.isVideo4K(1920, 1080))
        assertFalse(HomeViewModel.isVideo4K(0, 0))
    }

    @Test
    fun videoRecentFilter_strictlyMatchesLast7Days() {
        val now = 1_700_000_000L
        val sixDaysAgo = now - (6L * 86_400L)
        val exactSevenDays = now - (7L * 86_400L)
        val eightDaysAgo = now - (8L * 86_400L)

        assertTrue(HomeViewModel.isVideoRecentWithin7Days(sixDaysAgo, now))
        assertTrue(HomeViewModel.isVideoRecentWithin7Days(exactSevenDays, now))
        assertFalse(HomeViewModel.isVideoRecentWithin7Days(eightDaysAgo, now))
    }

    @Test
    fun watchedThreshold_triggersAt90PercentOrEndOfFile() {
        assertFalse(UserPreferencesRepository.isResumeFinished(89_000L, 100_000L))
        assertTrue(UserPreferencesRepository.isResumeFinished(90_000L, 100_000L))
        assertTrue(UserPreferencesRepository.isResumeFinished(95_000L, 100_000L))
        assertTrue(UserPreferencesRepository.isResumeFinished(8_000L, 10_000L))
        assertFalse(UserPreferencesRepository.isResumeFinished(1_000L, 0L))
    }

    @Test
    fun soundPresets_includeExpectedV12MusicProfiles() {
        val labels = SoundProfilePreset.entries.map { it.label }
        assertTrue("Normal" in labels)
        assertTrue("Bass Boost" in labels)
        assertTrue("Pop" in labels)
        assertTrue("Rock" in labels)
        assertTrue("Vocal" in labels)
        assertTrue("Classical" in labels)
    }

    @Test
    fun updateVersionComparison_handlesSemanticVersionsAccurately() {
        assertTrue(GitHubUpdateManager.compareVersions("1.1.0", "1.2.0") < 0)
        assertEquals(0, GitHubUpdateManager.compareVersions("1.2.0", "v1.2.0"))
        assertTrue(GitHubUpdateManager.compareVersions("1.2.1", "1.2.0") > 0)
    }

    @Test
    fun formatAudioFormatPill_detectsExtensionAndMimeFallbacks() {
        assertEquals("FLAC", formatAudioFormatPill("track.flac", "audio/flac"))
        assertEquals("MP3", formatAudioFormatPill("song.mp3", null))
        assertEquals("M4A", formatAudioFormatPill("podcast.m4a", "audio/mp4"))
        assertEquals("OPUS", formatAudioFormatPill("voice_note", "audio/opus"))
    }
}
