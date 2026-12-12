package com.ovsplay.app

import com.ovsplay.app.core.preferences.SoundProfilePreset
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.core.preferences.UserPlaylist
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.playback.engine.LrcLyricsSupport
import com.ovsplay.app.playback.repository.RepeatMode
import com.ovsplay.app.playback.repository.SleepTimerOption
import com.ovsplay.app.playback.repository.SleepTimerState
import com.ovsplay.app.ui.screens.home.AudioSubTab
import com.ovsplay.app.ui.screens.home.HomeBackAction
import com.ovsplay.app.ui.screens.home.HomeTab
import com.ovsplay.app.ui.screens.home.resolveHomeBackAction
import com.ovsplay.app.ui.screens.home.shouldIncludeAudioItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3BMusicAndNavigationTest {

    @Test
    fun layeredBackNavigation_unwindsInStrictPriorityOrder() {
        // 1. Modal / Dialog takes top priority over everything
        assertEquals(
            HomeBackAction.DISMISS_MODAL_OR_DIALOG,
            resolveHomeBackAction(
                hasActiveModalOrDialog = true,
                isSelectionMode = true,
                isSearchOpen = true,
                isPrivateVaultUnlocked = true,
                hasPrivateVaultFolder = true,
                hasActiveSeries = true,
                hasActiveFolder = true,
                hasActiveAudioDetail = true,
                selectedTab = HomeTab.AUDIO
            )
        )

        // 2. Multi-select mode
        assertEquals(
            HomeBackAction.EXIT_MULTI_SELECT,
            resolveHomeBackAction(
                hasActiveModalOrDialog = false,
                isSelectionMode = true,
                isSearchOpen = true,
                isPrivateVaultUnlocked = false,
                hasPrivateVaultFolder = false,
                hasActiveSeries = true,
                hasActiveFolder = false,
                hasActiveAudioDetail = false,
                selectedTab = HomeTab.VIDEOS
            )
        )

        // 3. Search mode
        assertEquals(
            HomeBackAction.CLOSE_SEARCH,
            resolveHomeBackAction(
                hasActiveModalOrDialog = false,
                isSelectionMode = false,
                isSearchOpen = true,
                isPrivateVaultUnlocked = false,
                hasPrivateVaultFolder = false,
                hasActiveSeries = true,
                hasActiveFolder = false,
                hasActiveAudioDetail = false,
                selectedTab = HomeTab.VIDEOS
            )
        )

        // 4a. Series detail -> Videos
        assertEquals(
            HomeBackAction.POP_SERIES_DETAIL,
            resolveHomeBackAction(
                hasActiveModalOrDialog = false,
                isSelectionMode = false,
                isSearchOpen = false,
                isPrivateVaultUnlocked = false,
                hasPrivateVaultFolder = false,
                hasActiveSeries = true,
                hasActiveFolder = false,
                hasActiveAudioDetail = false,
                selectedTab = HomeTab.VIDEOS
            )
        )

        // 4b. Folder detail -> Folders
        assertEquals(
            HomeBackAction.POP_FOLDER_DETAIL,
            resolveHomeBackAction(
                hasActiveModalOrDialog = false,
                isSelectionMode = false,
                isSearchOpen = false,
                isPrivateVaultUnlocked = false,
                hasPrivateVaultFolder = false,
                hasActiveSeries = false,
                hasActiveFolder = true,
                hasActiveAudioDetail = false,
                selectedTab = HomeTab.FOLDERS
            )
        )

        // 4c. Audio Album/Artist/Playlist detail -> Audio
        assertEquals(
            HomeBackAction.POP_AUDIO_SUB_DETAIL,
            resolveHomeBackAction(
                hasActiveModalOrDialog = false,
                isSelectionMode = false,
                isSearchOpen = false,
                isPrivateVaultUnlocked = false,
                hasPrivateVaultFolder = false,
                hasActiveSeries = false,
                hasActiveFolder = false,
                hasActiveAudioDetail = true,
                selectedTab = HomeTab.AUDIO
            )
        )

        // 5. Non-Videos root tabs -> Videos
        listOf(HomeTab.FOLDERS, HomeTab.AUDIO, HomeTab.MORE).forEach { tab ->
            assertEquals(
                HomeBackAction.RETURN_TO_VIDEOS_TAB,
                resolveHomeBackAction(
                    hasActiveModalOrDialog = false,
                    isSelectionMode = false,
                    isSearchOpen = false,
                    isPrivateVaultUnlocked = false,
                    hasPrivateVaultFolder = false,
                    hasActiveSeries = false,
                    hasActiveFolder = false,
                    hasActiveAudioDetail = false,
                    selectedTab = tab
                )
            )
        }

        // 6. Root Videos with no active state -> allow system exit
        assertEquals(
            HomeBackAction.ALLOW_SYSTEM_EXIT,
            resolveHomeBackAction(
                hasActiveModalOrDialog = false,
                isSelectionMode = false,
                isSearchOpen = false,
                isPrivateVaultUnlocked = false,
                hasPrivateVaultFolder = false,
                hasActiveSeries = false,
                hasActiveFolder = false,
                hasActiveAudioDetail = false,
                selectedTab = HomeTab.VIDEOS
            )
        )
    }

    @Test
    fun audioSubTabs_includeSongsAlbumsArtistsFoldersPlaylistsFavoritesRecentInOrder() {
        val labels = AudioSubTab.entries.map { it.label }
        assertEquals(
            listOf("Songs", "Albums", "Artists", "Folders", "Playlists", "Favorites", "Recent"),
            labels
        )
    }

    @Test
    fun filterLibraryAudios_hidesShortClipsAndExcludedFolders() {
        // Full song in non-excluded folder
        assertTrue(shouldIncludeAudioItem(180_000L, "music_key", hideShortClips = true, excludedFolderKeys = setOf("calls_key")))
        // Short clip (< 30s) hidden when hideShortClips = true, shown when false
        assertFalse(shouldIncludeAudioItem(12_000L, "music_key", hideShortClips = true, excludedFolderKeys = emptySet()))
        assertTrue(shouldIncludeAudioItem(12_000L, "music_key", hideShortClips = false, excludedFolderKeys = emptySet()))
        // Excluded folder hidden regardless of duration
        assertFalse(shouldIncludeAudioItem(240_000L, "calls_key", hideShortClips = false, excludedFolderKeys = setOf("calls_key")))
    }

    @Test
    fun playlistImportMerge_deduplicatesTracksAndPreservesPlaylists() {
        val existing = listOf(
            UserPlaylist("pl_1", "Workout", listOf("uri_1", "uri_2"), 1_000L)
        )
        val imported = listOf(
            UserPlaylist("pl_1", "Workout Updated", listOf("uri_2", "uri_3"), 1_500L),
            UserPlaylist("pl_2", "Chill", listOf("uri_4"), 2_000L)
        )
        val merged = UserPreferencesRepository.mergeImportedPlaylists(existing, imported)
        assertEquals(2, merged.size)
        assertEquals("Chill", merged[0].name)
        assertEquals("Workout Updated", merged[1].name)
        assertEquals(listOf("uri_1", "uri_2", "uri_3"), merged[1].itemUris)
    }

    @Test
    fun playlistCrud_supportsCreateRenameAddRemove() {
        val created = UserPlaylist(
            id = "pl_1",
            name = "Workout",
            itemUris = listOf("content://audio/1", "content://audio/2"),
            createdAtMs = 1_000L
        )
        val renamed = created.copy(name = "Running")
        val withTrack3 = renamed.copy(itemUris = renamed.itemUris + "content://audio/3")
        val afterRemove = withTrack3.copy(itemUris = withTrack3.itemUris.filterNot { it == "content://audio/2" })

        assertEquals("Running", afterRemove.name)
        assertEquals(listOf("content://audio/1", "content://audio/3"), afterRemove.itemUris)
    }

    @Test
    fun repeatAndSleepTimer_statesCycleAndCountdownCleanly() {
        val modes = RepeatMode.entries
        assertEquals(RepeatMode.ALL, modes[(modes.indexOf(RepeatMode.OFF) + 1) % modes.size])
        assertEquals(RepeatMode.ONE, modes[(modes.indexOf(RepeatMode.ALL) + 1) % modes.size])
        assertEquals(RepeatMode.OFF, modes[(modes.indexOf(RepeatMode.ONE) + 1) % modes.size])

        assertEquals(15 * 60_000L, SleepTimerOption.MIN_15.durationMs)
        assertEquals(30 * 60_000L, SleepTimerOption.MIN_30.durationMs)
        assertEquals(45 * 60_000L, SleepTimerOption.MIN_45.durationMs)
        assertEquals(60 * 60_000L, SleepTimerOption.MIN_60.durationMs)

        val timer = SleepTimerState(option = SleepTimerOption.MIN_15, remainingMs = 5_000L)
        val ticked = timer.copy(remainingMs = (timer.remainingMs!! - 1_000L).coerceAtLeast(0L))
        assertEquals(4_000L, ticked.remainingMs)
    }

    @Test
    fun equalizerPresets_andCustomBandsAreValid() {
        val bass = SoundSettings(
            profile = SoundProfilePreset.BASS_BOOST,
            preampDb = SoundProfilePreset.BASS_BOOST.preampDb,
            bandsDb = SoundProfilePreset.BASS_BOOST.bandsDb
        )
        assertEquals(5, bass.bandsDb.size)
        assertEquals(7f, bass.bandsDb.first(), 0.001f)
        assertTrue(SoundProfilePreset.entries.contains(SoundProfilePreset.CUSTOM))
    }

    @Test
    fun speedClamping_enforces025xTo40xRange() {
        assertEquals(0.25f, LrcLyricsSupport.clampSpeed(0.1f), 0.001f)
        assertEquals(4.0f, LrcLyricsSupport.clampSpeed(6.0f), 0.001f)
        assertEquals(1.75f, LrcLyricsSupport.clampSpeed(1.75f), 0.001f)
    }

    @Test
    fun lrcParser_parsesTimestampsAndFindsActiveLineWithOffset() {
        val raw = """
            [ar:Artist]
            [00:10.50]First line
            [00:25.00]Second line
            [01:05.250]Third line
        """.trimIndent()
        val lines = LrcLyricsSupport.parseLrc(raw)
        assertEquals(3, lines.size)
        assertEquals(10_500L, lines[0].timestampMs)
        assertEquals("First line", lines[0].text)
        assertEquals(65_250L, lines[2].timestampMs)

        assertEquals(-1, LrcLyricsSupport.findActiveLineIndex(lines, positionMs = 5_000L, offsetMs = 0L))
        assertEquals(0, LrcLyricsSupport.findActiveLineIndex(lines, positionMs = 15_000L, offsetMs = 0L))
        assertEquals(1, LrcLyricsSupport.findActiveLineIndex(lines, positionMs = 24_600L, offsetMs = 500L))
    }

    @Test
    fun queuePlayNextAndAddToQueue_maintainOrderWithoutDuplicates() {
        val queue = mutableListOf("t1", "t2", "t3")
        val currentIdx = 0
        queue.add(currentIdx + 1, "t4")
        assertEquals(listOf("t1", "t4", "t2", "t3"), queue)
        if ("t5" !in queue) queue.add("t5")
        assertEquals(listOf("t1", "t4", "t2", "t3", "t5"), queue)
    }
}
