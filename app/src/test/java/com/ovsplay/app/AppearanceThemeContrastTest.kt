package com.ovsplay.app

import com.ovsplay.app.core.branding.BrandConfig
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.ui.theme.AccentOption
import com.ovsplay.app.ui.theme.BackgroundTheme
import com.ovsplay.app.ui.theme.ContrastUtils
import com.ovsplay.app.ui.theme.DesignPreset
import com.ovsplay.app.ui.theme.LayoutPreset
import com.ovsplay.app.ui.theme.OvsColorSchemeFactory
import com.ovsplay.app.ui.theme.designStyleFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceThemeContrastTest {

    @Test
    fun allBackgroundsByAllAccents_meetWcagTextAndControlContrastMinimums() {
        // All named themes + SYSTEM in both dark and light modes
        val backgroundsToTest: List<Pair<BackgroundTheme, Boolean>> = listOf(
            BackgroundTheme.PURE_AMOLED    to false,
            BackgroundTheme.GRAPHITE_DARK  to false,
            BackgroundTheme.MIDNIGHT_NAVY  to false,
            BackgroundTheme.FOREST_DARK    to false,
            BackgroundTheme.PLUM_DARK      to false,
            BackgroundTheme.CARBON_DARK    to false,
            BackgroundTheme.OBSIDIAN_SLATE to false,
            BackgroundTheme.DEEP_MOCHA     to false,
            BackgroundTheme.ABYSSAL_TEAL   to false,
            BackgroundTheme.CLEAN_LIGHT    to false,
            BackgroundTheme.WARM_LIGHT     to false,
            BackgroundTheme.SYSTEM         to true,   // System dark
            BackgroundTheme.SYSTEM         to false    // System light
        )

        for ((bg, sysDark) in backgroundsToTest) {
            for (accent in AccentOption.entries) {
                val (scheme, _) = OvsColorSchemeFactory.buildColorScheme(
                    backgroundTheme = bg,
                    accent = accent,
                    systemInDarkTheme = sysDark,
                    context = null
                )
                val tag = "bg=$bg sysDark=$sysDark accent=$accent"

                // Text contrast >= 4.5:1
                assertTrue("$tag onBackground/background", ContrastUtils.contrastRatio(scheme.onBackground, scheme.background) >= 4.5)
                assertTrue("$tag onSurface/surface", ContrastUtils.contrastRatio(scheme.onSurface, scheme.surface) >= 4.5)
                assertTrue("$tag onSurface/surfaceContainer", ContrastUtils.contrastRatio(scheme.onSurface, scheme.surfaceContainer) >= 4.5)
                assertTrue("$tag onSurface/surfaceContainerHigh", ContrastUtils.contrastRatio(scheme.onSurface, scheme.surfaceContainerHigh) >= 4.5)
                assertTrue("$tag onSurfaceVariant/surface", ContrastUtils.contrastRatio(scheme.onSurfaceVariant, scheme.surface) >= 4.5)
                assertTrue("$tag onSurfaceVariant/surfaceContainer", ContrastUtils.contrastRatio(scheme.onSurfaceVariant, scheme.surfaceContainer) >= 4.5)
                assertTrue("$tag onPrimary/primary", ContrastUtils.contrastRatio(scheme.onPrimary, scheme.primary) >= 4.5)
                assertTrue("$tag onPrimaryContainer/primaryContainer", ContrastUtils.contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5)
                assertTrue("$tag onError/error", ContrastUtils.contrastRatio(scheme.onError, scheme.error) >= 4.5)

                // Accent icon/control contrast >= 3.0:1
                assertTrue("$tag primary/background", ContrastUtils.contrastRatio(scheme.primary, scheme.background) >= 3.0)
                assertTrue("$tag primary/surfaceContainer", ContrastUtils.contrastRatio(scheme.primary, scheme.surfaceContainer) >= 3.0)
                assertTrue("$tag primary/surfaceContainerHigh", ContrastUtils.contrastRatio(scheme.primary, scheme.surfaceContainerHigh) >= 3.0)
                assertTrue("$tag error/surfaceContainer", ContrastUtils.contrastRatio(scheme.error, scheme.surfaceContainer) >= 3.0)
            }
        }
    }

    @Test
    fun installMigration_preservesClassicElectricCobaltAmoledForUpgrades_usesCobaltModernForFreshInstalls() {
        val fresh = UserPreferencesRepository.computeInitialAppearanceDefaults(
            isExistingInstall = false,
            legacyThemeModeName = null,
            legacyAccentHex = null
        )
        assertEquals(DesignPreset.MODERN, fresh.designPreset)
        assertEquals(BackgroundTheme.PURE_AMOLED, fresh.backgroundTheme)
        assertEquals(AccentOption.ELECTRIC_COBALT, fresh.accentOption)
        assertEquals(LayoutPreset.DASHBOARD, fresh.videosLayout)

        val upgrade = UserPreferencesRepository.computeInitialAppearanceDefaults(
            isExistingInstall = true,
            legacyThemeModeName = null,
            legacyAccentHex = null
        )
        assertEquals(DesignPreset.CLASSIC, upgrade.designPreset)
        assertEquals(BackgroundTheme.PURE_AMOLED, upgrade.backgroundTheme)
        assertEquals(AccentOption.ELECTRIC_COBALT, upgrade.accentOption)
        assertEquals(LayoutPreset.LIST, upgrade.videosLayout)
    }

    @Test
    fun designPresets_defineExpectedDefaultLayoutsAndLockedBrandConfig() {
        assertEquals(LayoutPreset.LIST, designStyleFor(DesignPreset.CLASSIC).defaultLayout)
        assertEquals(LayoutPreset.DASHBOARD, designStyleFor(DesignPreset.MODERN).defaultLayout)
        assertEquals(LayoutPreset.LIST, designStyleFor(DesignPreset.MINIMAL).defaultLayout)
        assertEquals(LayoutPreset.LARGE_CARDS, designStyleFor(DesignPreset.CINEMA).defaultLayout)
        assertEquals(LayoutPreset.COMPACT_LIST, designStyleFor(DesignPreset.COMPACT).defaultLayout)
        assertEquals(LayoutPreset.DASHBOARD, designStyleFor(DesignPreset.FROSTED_GLASS).defaultLayout)

        assertEquals("OVSPlay", BrandConfig.APP_NAME)
        assertEquals("Your Media. Your Space.", BrandConfig.TAGLINE)
    }
}
