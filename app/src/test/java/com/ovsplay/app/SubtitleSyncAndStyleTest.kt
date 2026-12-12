package com.ovsplay.app

import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.playback.engine.ExternalSubtitleSupport
import com.ovsplay.app.playback.engine.SubtitleAppearanceOverrides
import com.ovsplay.app.playback.engine.SubtitleCueSyncEngine
import com.ovsplay.app.playback.engine.TimedSubtitleCue
import com.ovsplay.app.playback.engine.resolveSubtitleAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleSyncAndStyleTest {

    private fun makeCue(text: String): Cue = Cue.Builder().setText(text).build()

    @Test
    fun cueTimestampShifting_positiveDelayShiftsStartAndEnd() {
        val window = SubtitleCueSyncEngine.shiftCueWindow(
            startTimeUs = 5_000_000L, // 5s
            endTimeUs = 8_000_000L,   // 8s
            delayMs = 1_500L          // +1.5s
        )
        assertEquals(6_500_000L, window?.startTimeUs)
        assertEquals(9_500_000L, window?.endTimeUs)
    }

    @Test
    fun cueTimestampShifting_negativeDelayClampsStartToZeroWhilePreservingSpanningAndDiscardingExpired() {
        // Spanning cue: 1s..4s with -2s delay => clamped start 0us, end 2s
        val spanning = SubtitleCueSyncEngine.shiftCueWindow(
            startTimeUs = 1_000_000L,
            endTimeUs = 4_000_000L,
            delayMs = -2_000L
        )
        assertEquals(0L, spanning?.startTimeUs)
        assertEquals(2_000_000L, spanning?.endTimeUs)

        // Entirely before 0us: 0.5s..1.5s with -2s delay => null
        val expired = SubtitleCueSyncEngine.shiftCueWindow(
            startTimeUs = 500_000L,
            endTimeUs = 1_500_000L,
            delayMs = -2_000L
        )
        assertNull(expired)
    }

    @Test
    fun cueTimestampShifting_handlesOverlappingCuesAndRecalculatesAfterSeekOrDelayChange() {
        val cues = listOf(
            TimedSubtitleCue(2_000_000L, 6_000_000L, makeCue("Line A")),
            TimedSubtitleCue(4_000_000L, 8_000_000L, makeCue("Line B")),
            TimedSubtitleCue(10_000_000L, 12_000_000L, makeCue("Line C"))
        )

        // At 5s with 0ms delay: both overlapping cues Line A & Line B are active
        val activeAt5s = SubtitleCueSyncEngine.activeCuesAt(cues, positionUs = 5_000_000L, delayMs = 0L)
        assertEquals(listOf("Line A", "Line B"), activeAt5s.map { it.text.toString() })

        // Seek to 10.5s with 0ms delay => Line C
        val afterSeek = SubtitleCueSyncEngine.activeCuesAt(cues, positionUs = 10_500_000L, delayMs = 0L)
        assertEquals(listOf("Line C"), afterSeek.map { it.text.toString() })

        // Change delay at 10.5s to +1000ms => Line C shifts to 11s..13s, so 10.5s has no active cues
        val afterDelayChange = SubtitleCueSyncEngine.activeCuesAt(cues, positionUs = 10_500_000L, delayMs = 1_000L)
        assertTrue(afterDelayChange.isEmpty())
    }

    @Test
    fun subtitleValidation_acceptsSrtAssSsaVttByExtensionAndHeaderAndRejectsInvalid() {
        assertEquals(MimeTypes.APPLICATION_SUBRIP, ExternalSubtitleSupport.guessMimeTypeFromExtension("srt"))
        assertEquals(MimeTypes.TEXT_SSA, ExternalSubtitleSupport.guessMimeTypeFromExtension("ass"))
        assertEquals(MimeTypes.TEXT_SSA, ExternalSubtitleSupport.guessMimeTypeFromExtension("ssa"))
        assertEquals(MimeTypes.TEXT_VTT, ExternalSubtitleSupport.guessMimeTypeFromExtension("vtt"))
        assertNull(ExternalSubtitleSupport.guessMimeTypeFromExtension("mp3"))

        assertEquals(
            MimeTypes.TEXT_VTT,
            ExternalSubtitleSupport.detectSubtitleMimeFromHeader("\uFEFFWEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHi")
        )
        assertEquals(
            MimeTypes.TEXT_SSA,
            ExternalSubtitleSupport.detectSubtitleMimeFromHeader("[Script Info]\nTitle: Test\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,Hi")
        )
        assertEquals(
            MimeTypes.APPLICATION_SUBRIP,
            ExternalSubtitleSupport.detectSubtitleMimeFromHeader("1\n00:00:01,000 --> 00:00:02,000\nHello")
        )
        assertNull(ExternalSubtitleSupport.detectSubtitleMimeFromHeader("not a subtitle file"))
        assertFalse(ExternalSubtitleSupport.isSupportedExtension("movie.mp4"))
    }

    @Test
    fun subtitlePersistence_storesAndClearsExternalSubtitleUriPerFile() {
        val videoUri = "content://media/external/video/77"
        val subUri = "content://com.android.externalstorage.documents/document/primary%3Asubs.ass"

        val saved = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = null,
            uriString = videoUri,
            externalSubtitleUri = subUri,
            updateExternalSubtitleUri = true,
            nowMs = 1_000L
        )
        assertEquals(subUri, saved.externalSubtitleUri)

        val cleared = UserPreferencesRepository.mergePerFilePlaybackPrefs(
            prev = saved,
            uriString = videoUri,
            externalSubtitleUri = null,
            updateExternalSubtitleUri = true,
            nowMs = 2_000L
        )
        assertNull(cleared.externalSubtitleUri)
    }

    @Test
    fun subtitleAppearance_appliesOverridesOnlyForCustomizedProperties() {
        // Default (no overrides) preserves native text color and leaves bottomMarginDp null
        val defaultResolved = resolveSubtitleAppearance(SubtitleAppearanceOverrides())
        assertEquals(1.0f, defaultResolved.fontScale, 0.001f)
        assertTrue(defaultResolved.useNativeTextColor)
        assertEquals(0f, defaultResolved.backgroundOpacity, 0.001f)
        assertNull(defaultResolved.bottomMarginDp)

        // Custom text color + font scale + background opacity + bottom margin
        val customResolved = resolveSubtitleAppearance(
            SubtitleAppearanceOverrides(
                fontScale = 1.5f,
                textColorArgb = 0xFFFFEB3BL,
                backgroundOpacity = 0.6f,
                bottomMarginDp = 48
            )
        )
        assertEquals(1.5f, customResolved.fontScale, 0.001f)
        assertFalse(customResolved.useNativeTextColor)
        assertEquals(0xFFFFEB3BL, customResolved.textColorArgb)
        assertEquals(0.6f, customResolved.backgroundOpacity, 0.001f)
        assertEquals(48, customResolved.bottomMarginDp)
    }
}
