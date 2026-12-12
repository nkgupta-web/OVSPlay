package com.ovsplay.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.ovsplay.app.core.preferences.AppThemeMode
import com.ovsplay.app.core.preferences.AppearanceSettings
import kotlin.math.max
import kotlin.math.min

val OvsBlack = Color(0xFF000000)
val OvsSurfaceCard = Color(0xFF0D0D0F)
val OvsSurfaceElevated = Color(0xFF16161A)
val OvsElectricBlue = Color(0xFF3986F6)
val OvsHairline = Color(0xFF23252C)

@Immutable
data class SemanticColors(
    val warning: Color,
    val onWarning: Color,
    val success: Color,
    val onSuccess: Color
)

val LocalSemanticColors = staticCompositionLocalOf {
    SemanticColors(
        warning = Color(0xFFFFB020),
        onWarning = Color(0xFF101828),
        success = Color(0xFF22C55E),
        onSuccess = Color(0xFF08140C)
    )
}

val OVSPlayTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.4.sp
    )
)

fun scaledTypography(fontScale: AppFontScale): Typography {
    val factor = fontScale.scale
    if (factor == 1.0f) return OVSPlayTypography
    fun TextStyle.scaled(): TextStyle = copy(
        fontSize = if (fontSize.isSp) (fontSize.value * factor).sp else fontSize,
        lineHeight = if (lineHeight.isSp) (lineHeight.value * factor).sp else lineHeight
    )
    return OVSPlayTypography.copy(
        displayLarge = OVSPlayTypography.displayLarge.scaled(),
        displayMedium = OVSPlayTypography.displayMedium.scaled(),
        displaySmall = OVSPlayTypography.displaySmall.scaled(),
        headlineLarge = OVSPlayTypography.headlineLarge.scaled(),
        headlineMedium = OVSPlayTypography.headlineMedium.scaled(),
        headlineSmall = OVSPlayTypography.headlineSmall.scaled(),
        titleLarge = OVSPlayTypography.titleLarge.scaled(),
        titleMedium = OVSPlayTypography.titleMedium.scaled(),
        titleSmall = OVSPlayTypography.titleSmall.scaled(),
        bodyLarge = OVSPlayTypography.bodyLarge.scaled(),
        bodyMedium = OVSPlayTypography.bodyMedium.scaled(),
        bodySmall = OVSPlayTypography.bodySmall.scaled(),
        labelLarge = OVSPlayTypography.labelLarge.scaled(),
        labelMedium = OVSPlayTypography.labelMedium.scaled(),
        labelSmall = OVSPlayTypography.labelSmall.scaled()
    )
}

object ContrastUtils {
    /**
     * Computes WCAG 2.1 relative contrast ratio in [1.0, 21.0].
     */
    fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = foreground.luminance().toDouble()
        val l2 = background.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun pickReadableOnColor(background: Color): Color {
        val darkInk = Color(0xFF090C12)
        val lightInk = Color(0xFFFFFFFF)
        return if (contrastRatio(darkInk, background) >= contrastRatio(lightInk, background)) {
            darkInk
        } else {
            lightInk
        }
    }

    /**
     * Adjusts foreground luminance smoothly toward white (on dark surfaces) or black (on light
     * surfaces) while preserving hue until it satisfies [minRatio] against all provided backdrops.
     */
    fun ensureContrastAgainstAll(
        color: Color,
        backdrops: List<Color>,
        preferLighten: Boolean,
        minRatio: Double = 4.5
    ): Color {
        if (backdrops.all { contrastRatio(color, it) >= minRatio }) return color
        val target = if (preferLighten) Color.White else Color(0xFF0A0D14)
        var low = 0f
        var high = 1f
        var best = target
        repeat(16) {
            val mid = (low + high) / 2f
            val candidate = lerp(color, target, mid)
            if (backdrops.all { contrastRatio(candidate, it) >= minRatio }) {
                best = candidate
                high = mid
            } else {
                low = mid
            }
        }
        return best
    }
}

fun backgroundPreviewSwatchColors(theme: BackgroundTheme): Pair<Color, Color> = when (theme) {
    BackgroundTheme.PURE_AMOLED -> Color(0xFF000000) to Color(0xFF0D0D0F)
    BackgroundTheme.GRAPHITE_DARK -> Color(0xFF121316) to Color(0xFF1C1E22)
    BackgroundTheme.MIDNIGHT_NAVY -> Color(0xFF0B101B) to Color(0xFF141C2E)
    BackgroundTheme.FOREST_DARK -> Color(0xFF0D1411) to Color(0xFF16211C)
    BackgroundTheme.PLUM_DARK -> Color(0xFF140F17) to Color(0xFF201824)
    BackgroundTheme.CARBON_DARK -> Color(0xFF1B1C1E) to Color(0xFF26282B)
    BackgroundTheme.OBSIDIAN_SLATE -> Color(0xFF0D1117) to Color(0xFF171D26)
    BackgroundTheme.DEEP_MOCHA -> Color(0xFF14100E) to Color(0xFF211A16)
    BackgroundTheme.ABYSSAL_TEAL -> Color(0xFF071316) to Color(0xFF0F2227)
    BackgroundTheme.CLEAN_LIGHT -> Color(0xFFF7F8FA) to Color(0xFFFFFFFF)
    BackgroundTheme.WARM_LIGHT -> Color(0xFFF4F1EA) to Color(0xFFFCFBF7)
    BackgroundTheme.SYSTEM -> Color(0xFF121316) to Color(0xFFF7F8FA)
}

object OvsColorSchemeFactory {
    fun buildColorScheme(
        backgroundTheme: BackgroundTheme,
        accent: AccentOption,
        systemInDarkTheme: Boolean,
        context: Context? = null
    ): Pair<ColorScheme, Boolean> = buildColorScheme(
        backgroundTheme = backgroundTheme,
        accentHex = accent.colorHex,
        useDynamicColor = false,
        systemInDarkTheme = systemInDarkTheme,
        context = context
    )

    fun buildColorScheme(
        backgroundTheme: BackgroundTheme,
        accentHex: Long,
        useDynamicColor: Boolean = false,
        systemInDarkTheme: Boolean,
        context: Context? = null
    ): Pair<ColorScheme, Boolean> {
        val rawAccent = Color(accentHex or 0xFF000000L)

        val isDark = when (backgroundTheme) {
            BackgroundTheme.PURE_AMOLED,
            BackgroundTheme.GRAPHITE_DARK,
            BackgroundTheme.MIDNIGHT_NAVY,
            BackgroundTheme.FOREST_DARK,
            BackgroundTheme.PLUM_DARK,
            BackgroundTheme.CARBON_DARK,
            BackgroundTheme.OBSIDIAN_SLATE,
            BackgroundTheme.DEEP_MOCHA,
            BackgroundTheme.ABYSSAL_TEAL -> true
            BackgroundTheme.CLEAN_LIGHT,
            BackgroundTheme.WARM_LIGHT -> false
            BackgroundTheme.SYSTEM -> systemInDarkTheme
        }

        val dynamicScheme = if (useDynamicColor && context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }.getOrNull()
        } else {
            null
        }

        val effectiveAccent = dynamicScheme?.primary ?: rawAccent

        val baseScheme = when (backgroundTheme) {
            BackgroundTheme.PURE_AMOLED -> amoledBlackSchemeFor(effectiveAccent)
            BackgroundTheme.GRAPHITE_DARK -> graphiteDarkSchemeFor(effectiveAccent)
            BackgroundTheme.MIDNIGHT_NAVY -> midnightNavySchemeFor(effectiveAccent)
            BackgroundTheme.FOREST_DARK -> forestDarkSchemeFor(effectiveAccent)
            BackgroundTheme.PLUM_DARK -> plumDarkSchemeFor(effectiveAccent)
            BackgroundTheme.CARBON_DARK -> carbonDarkSchemeFor(effectiveAccent)
            BackgroundTheme.OBSIDIAN_SLATE -> obsidianSlateSchemeFor(effectiveAccent)
            BackgroundTheme.DEEP_MOCHA -> deepMochaSchemeFor(effectiveAccent)
            BackgroundTheme.ABYSSAL_TEAL -> abyssalTealSchemeFor(effectiveAccent)
            BackgroundTheme.WARM_LIGHT -> warmLightSchemeFor(effectiveAccent)
            BackgroundTheme.CLEAN_LIGHT -> cleanLightSchemeFor(effectiveAccent)
            BackgroundTheme.SYSTEM -> if (systemInDarkTheme) {
                amoledBlackSchemeFor(effectiveAccent)
            } else {
                cleanLightSchemeFor(effectiveAccent)
            }
        }.let { scheme ->
            if (dynamicScheme != null) {
                scheme.copy(
                    primary = dynamicScheme.primary,
                    onPrimary = dynamicScheme.onPrimary,
                    primaryContainer = dynamicScheme.primaryContainer,
                    onPrimaryContainer = dynamicScheme.onPrimaryContainer,
                    secondary = dynamicScheme.secondary,
                    onSecondary = dynamicScheme.onSecondary,
                    tertiary = dynamicScheme.tertiary,
                    onTertiary = dynamicScheme.onTertiary
                )
            } else {
                scheme
            }
        }

        return enforceSchemeContrast(baseScheme, rawAccent = effectiveAccent, isDark = isDark) to isDark
    }

    private fun isReddishAccent(color: Color): Boolean =
        color.red > 0.72f && color.green < 0.45f && color.blue < 0.48f

    private fun amoledBlackSchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF000000),
            surface = Color(0xFF000000),
            surfaceContainer = Color(0xFF0D0D0F),
            surfaceVariant = Color(0xFF16161A),
            surfaceContainerHigh = Color(0xFF16161A),
            outline = Color(0xFF25272E)
        )

    private fun graphiteDarkSchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF121316),
            surface = Color(0xFF121316),
            surfaceContainer = Color(0xFF1C1E22),
            surfaceVariant = Color(0xFF25282E),
            surfaceContainerHigh = Color(0xFF25282E),
            outline = Color(0xFF343842)
        )

    private fun midnightNavySchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF0B101B),
            surface = Color(0xFF0B101B),
            surfaceContainer = Color(0xFF141C2E),
            surfaceVariant = Color(0xFF1C2740),
            surfaceContainerHigh = Color(0xFF1C2740),
            outline = Color(0xFF2B3B5E)
        )

    private fun forestDarkSchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF0D1411),
            surface = Color(0xFF0D1411),
            surfaceContainer = Color(0xFF16211C),
            surfaceVariant = Color(0xFF1D2D27),
            surfaceContainerHigh = Color(0xFF1D2D27),
            outline = Color(0xFF2B3D35)
        )

    private fun plumDarkSchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF140F17),
            surface = Color(0xFF140F17),
            surfaceContainer = Color(0xFF201824),
            surfaceVariant = Color(0xFF29202E),
            surfaceContainerHigh = Color(0xFF29202E),
            outline = Color(0xFF3D2F45)
        )

    private fun carbonDarkSchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF1B1C1E),
            surface = Color(0xFF1B1C1E),
            surfaceContainer = Color(0xFF26282B),
            surfaceVariant = Color(0xFF313336),
            surfaceContainerHigh = Color(0xFF313336),
            outline = Color(0xFF43464A)
        )

    private fun obsidianSlateSchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF0D1117),
            surface = Color(0xFF0D1117),
            surfaceContainer = Color(0xFF171D26),
            surfaceVariant = Color(0xFF212834),
            surfaceContainerHigh = Color(0xFF212834),
            outline = Color(0xFF323C4D)
        )

    private fun deepMochaSchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF14100E),
            surface = Color(0xFF14100E),
            surfaceContainer = Color(0xFF211A16),
            surfaceVariant = Color(0xFF2D231E),
            surfaceContainerHigh = Color(0xFF2D231E),
            outline = Color(0xFF453730)
        )

    private fun abyssalTealSchemeFor(rawAccent: Color): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            background = Color(0xFF071316),
            surface = Color(0xFF071316),
            surfaceContainer = Color(0xFF0F2227),
            surfaceVariant = Color(0xFF162F36),
            surfaceContainerHigh = Color(0xFF162F36),
            outline = Color(0xFF24454E)
        )

    private fun cleanLightSchemeFor(rawAccent: Color): ColorScheme {
        val background = Color(0xFFF7F8FA)
        val surface = Color(0xFFF7F8FA)
        val surfaceContainer = Color(0xFFFFFFFF)
        val surfaceContainerHigh = Color(0xFFEEF1F6)
        val backdrops = listOf(background, surface, surfaceContainer, surfaceContainerHigh)

        val primary = ContrastUtils.ensureContrastAgainstAll(
            color = rawAccent,
            backdrops = backdrops,
            preferLighten = false,
            minRatio = 4.5
        )
        val onPrimary = ContrastUtils.pickReadableOnColor(primary)
        val primaryContainer = lerp(Color.White, rawAccent, 0.16f)
        val onPrimaryContainer = ContrastUtils.ensureContrastAgainstAll(
            color = lerp(rawAccent, Color(0xFF101828), 0.72f),
            backdrops = listOf(primaryContainer),
            preferLighten = false,
            minRatio = 4.5
        )
        val error = if (isReddishAccent(rawAccent)) Color(0xFFB54708) else Color(0xFFD92D20)
        val onError = ContrastUtils.pickReadableOnColor(error)
        val errorContainer = Color(0xFFFEE4E2)
        val onErrorContainer = Color(0xFF7A271A)

        return lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = lerp(primary, Color(0xFF101828), 0.18f),
            onSecondary = onPrimary,
            secondaryContainer = surfaceContainerHigh,
            onSecondaryContainer = Color(0xFF101828),
            background = background,
            onBackground = Color(0xFF101828),
            surface = surface,
            onSurface = Color(0xFF101828),
            surfaceVariant = surfaceContainerHigh,
            onSurfaceVariant = Color(0xFF475467),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFFFFFF),
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = Color(0xFFE2E6EE),
            outline = Color(0xFFD0D5DD),
            outlineVariant = Color(0xFFE4E7EC),
            scrim = Color(0xFF000000),
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer
        )
    }

    private fun warmLightSchemeFor(rawAccent: Color): ColorScheme {
        val background = Color(0xFFF4F1EA)
        val surface = Color(0xFFF4F1EA)
        val surfaceContainer = Color(0xFFFCFBF7)
        val surfaceContainerHigh = Color(0xFFEAE4D7)
        val backdrops = listOf(background, surface, surfaceContainer, surfaceContainerHigh)

        val primary = ContrastUtils.ensureContrastAgainstAll(
            color = rawAccent,
            backdrops = backdrops,
            preferLighten = false,
            minRatio = 4.5
        )
        val onPrimary = ContrastUtils.pickReadableOnColor(primary)
        val primaryContainer = lerp(Color.White, rawAccent, 0.18f)
        val onPrimaryContainer = ContrastUtils.ensureContrastAgainstAll(
            color = lerp(rawAccent, Color(0xFF101828), 0.72f),
            backdrops = listOf(primaryContainer),
            preferLighten = false,
            minRatio = 4.5
        )
        val error = if (isReddishAccent(rawAccent)) Color(0xFFB54708) else Color(0xFFD92D20)
        val onError = ContrastUtils.pickReadableOnColor(error)
        val errorContainer = Color(0xFFFEE4E2)
        val onErrorContainer = Color(0xFF7A271A)

        return lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = lerp(primary, Color(0xFF101828), 0.18f),
            onSecondary = onPrimary,
            secondaryContainer = surfaceContainerHigh,
            onSecondaryContainer = Color(0xFF101828),
            background = background,
            onBackground = Color(0xFF101828),
            surface = surface,
            onSurface = Color(0xFF101828),
            surfaceVariant = surfaceContainerHigh,
            onSurfaceVariant = Color(0xFF475467),
            surfaceContainerLowest = Color(0xFFFCFBF7),
            surfaceContainerLow = Color(0xFFFCFBF7),
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = Color(0xFFDCD5C5),
            outline = Color(0xFFD0C8B8),
            outlineVariant = Color(0xFFE0D8CC),
            scrim = Color(0xFF000000),
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer
        )
    }

    private fun buildDarkPalette(
        rawAccent: Color,
        background: Color,
        surface: Color,
        surfaceContainer: Color,
        surfaceVariant: Color,
        surfaceContainerHigh: Color,
        outline: Color
    ): ColorScheme {
        val backdrops = listOf(background, surface, surfaceContainer, surfaceContainerHigh)
        val primary = ContrastUtils.ensureContrastAgainstAll(
            color = rawAccent,
            backdrops = backdrops,
            preferLighten = true,
            minRatio = 4.5
        )
        val onPrimary = ContrastUtils.pickReadableOnColor(primary)
        val primaryContainer = lerp(surfaceContainer, rawAccent, 0.28f)
        val onPrimaryContainer = ContrastUtils.ensureContrastAgainstAll(
            color = lerp(rawAccent, Color.White, 0.72f),
            backdrops = listOf(primaryContainer),
            preferLighten = true,
            minRatio = 4.5
        )
        val error = if (isReddishAccent(rawAccent)) Color(0xFFFF8A50) else Color(0xFFFF6B6B)
        val onError = ContrastUtils.pickReadableOnColor(error)
        val errorContainer = Color(0xFF3E1818)
        val onErrorContainer = Color(0xFFFFDAD6)

        return darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = lerp(primary, Color.White, 0.15f),
            onSecondary = onPrimary,
            secondaryContainer = surfaceContainerHigh,
            onSecondaryContainer = Color(0xFFF4F6FA),
            background = background,
            onBackground = Color(0xFFF4F6FA),
            surface = surface,
            onSurface = Color(0xFFF4F6FA),
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = Color(0xFFA7B0C0),
            surfaceContainerLowest = background,
            surfaceContainerLow = surfaceContainer,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = lerp(surfaceContainerHigh, Color.White, 0.05f),
            outline = outline,
            outlineVariant = outline.copy(alpha = 0.65f),
            scrim = Color(0xFF000000),
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer
        )
    }

    /**
     * Final contrast guard ensuring every foreground/accent pair satisfies WCAG contrast minimums.
     */
    private fun enforceSchemeContrast(
        scheme: ColorScheme,
        rawAccent: Color,
        isDark: Boolean
    ): ColorScheme {
        val backdrops = listOf(
            scheme.background,
            scheme.surface,
            scheme.surfaceContainer,
            scheme.surfaceContainerHigh
        )
        val primary = ContrastUtils.ensureContrastAgainstAll(
            color = scheme.primary,
            backdrops = backdrops,
            preferLighten = isDark,
            minRatio = 4.5
        )
        val onPrimary = ContrastUtils.pickReadableOnColor(primary)
        val onPrimaryContainer = ContrastUtils.ensureContrastAgainstAll(
            color = scheme.onPrimaryContainer,
            backdrops = listOf(scheme.primaryContainer),
            preferLighten = scheme.primaryContainer.luminance() < 0.45f,
            minRatio = 4.5
        )
        val onBackground = ContrastUtils.ensureContrastAgainstAll(
            color = scheme.onBackground,
            backdrops = listOf(scheme.background),
            preferLighten = isDark,
            minRatio = 4.5
        )
        val onSurface = ContrastUtils.ensureContrastAgainstAll(
            color = scheme.onSurface,
            backdrops = listOf(scheme.surface, scheme.surfaceContainer, scheme.surfaceContainerHigh),
            preferLighten = isDark,
            minRatio = 4.5
        )
        val onSurfaceVariant = ContrastUtils.ensureContrastAgainstAll(
            color = scheme.onSurfaceVariant,
            backdrops = backdrops,
            preferLighten = isDark,
            minRatio = 4.5
        )
        val rawError = if (isReddishAccent(rawAccent)) {
            if (isDark) Color(0xFFFF8A50) else Color(0xFFB54708)
        } else {
            scheme.error
        }
        val error = ContrastUtils.ensureContrastAgainstAll(
            color = rawError,
            backdrops = backdrops,
            preferLighten = isDark,
            minRatio = 4.5
        )
        val onError = ContrastUtils.pickReadableOnColor(error)
        return scheme.copy(
            primary = primary,
            onPrimary = onPrimary,
            onPrimaryContainer = onPrimaryContainer,
            onBackground = onBackground,
            onSurface = onSurface,
            onSurfaceVariant = onSurfaceVariant,
            error = error,
            onError = onError
        )
    }
}

@Composable
fun OVSPlayTheme(
    appearance: AppearanceSettings,
    content: @Composable () -> Unit
) {
    val designStyle = remember(
        appearance.designPreset,
        appearance.cardCornerRadiusDp,
        appearance.uiDensity,
        appearance.iconStyle,
        appearance.navStylePreference,
        appearance.thumbnailShape,
        appearance.animationLevel,
        appearance.fontScale,
        appearance.playerSeekbarStyle,
        appearance.playerControlStyle,
        appearance.playerSeekbarThumbStyle,
        appearance.playerMoreButtonStyle
    ) {
        resolveDesignStyle(
            preset = appearance.designPreset,
            cardCornerRadiusDp = appearance.cardCornerRadiusDp,
            uiDensity = appearance.uiDensity,
            iconStyle = appearance.iconStyle,
            navStylePreference = appearance.navStylePreference,
            thumbnailShape = appearance.thumbnailShape,
            animationLevel = appearance.animationLevel,
            fontScale = appearance.fontScale,
            playerSeekbarStyle = appearance.playerSeekbarStyle,
            playerControlStyle = appearance.playerControlStyle,
            playerSeekbarThumbStyle = appearance.playerSeekbarThumbStyle,
            playerMoreButtonStyle = appearance.playerMoreButtonStyle
        )
    }

    OVSPlayThemeInternal(
        designStyle = designStyle,
        backgroundTheme = appearance.backgroundTheme,
        accentHex = appearance.accentHex,
        useDynamicColor = appearance.useDynamicColor,
        updateSystemBars = true,
        forceDarkSystemBars = false,
        content = content
    )
}

@Composable
fun OVSPlayTheme(
    designPreset: DesignPreset = DesignPreset.MODERN,
    backgroundTheme: BackgroundTheme = BackgroundTheme.PURE_AMOLED,
    accentOption: AccentOption = AccentOption.ELECTRIC_COBALT,
    themeMode: AppThemeMode? = null,
    accentColorHex: Long? = null,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val resolvedAccentHex = accentColorHex ?: accentOption.colorHex
    val resolvedBg = if (themeMode != null && backgroundTheme == BackgroundTheme.PURE_AMOLED) {
        when (themeMode) {
            AppThemeMode.AMOLED -> BackgroundTheme.PURE_AMOLED
            AppThemeMode.DARK -> BackgroundTheme.GRAPHITE_DARK
            AppThemeMode.LIGHT -> BackgroundTheme.CLEAN_LIGHT
        }
    } else {
        backgroundTheme
    }
    OVSPlayThemeInternal(
        designStyle = designStyleFor(designPreset),
        backgroundTheme = resolvedBg,
        accentHex = resolvedAccentHex,
        useDynamicColor = useDynamicColor,
        updateSystemBars = true,
        forceDarkSystemBars = false,
        content = content
    )
}

@Composable
fun OVSPlayPlayerTheme(
    appearance: AppearanceSettings,
    content: @Composable () -> Unit
) {
    val designStyle = remember(
        appearance.designPreset,
        appearance.cardCornerRadiusDp,
        appearance.uiDensity,
        appearance.iconStyle,
        appearance.navStylePreference,
        appearance.thumbnailShape,
        appearance.animationLevel,
        appearance.fontScale,
        appearance.playerSeekbarStyle,
        appearance.playerControlStyle,
        appearance.playerSeekbarThumbStyle,
        appearance.playerMoreButtonStyle
    ) {
        resolveDesignStyle(
            preset = appearance.designPreset,
            cardCornerRadiusDp = appearance.cardCornerRadiusDp,
            uiDensity = appearance.uiDensity,
            iconStyle = appearance.iconStyle,
            navStylePreference = appearance.navStylePreference,
            thumbnailShape = appearance.thumbnailShape,
            animationLevel = appearance.animationLevel,
            fontScale = appearance.fontScale,
            playerSeekbarStyle = appearance.playerSeekbarStyle,
            playerControlStyle = appearance.playerControlStyle,
            playerSeekbarThumbStyle = appearance.playerSeekbarThumbStyle,
            playerMoreButtonStyle = appearance.playerMoreButtonStyle
        )
    }
    OVSPlayThemeInternal(
        designStyle = designStyle,
        backgroundTheme = appearance.backgroundTheme,
        accentHex = appearance.accentHex,
        useDynamicColor = appearance.useDynamicColor,
        updateSystemBars = true,
        forceDarkSystemBars = true,
        content = content
    )
}

/**
 * Forces a dark palette for mini-player/PiP and Vault PIN screens
 * while still honoring the user's active DesignStyle and Accent colour.
 */
@Composable
fun OVSPlayForcedDarkTheme(
    accentOption: AccentOption = AccentOption.ELECTRIC_COBALT,
    accentHex: Long = accentOption.colorHex,
    useDynamicColor: Boolean = false,
    designPreset: DesignPreset = LocalDesignStyle.current.preset,
    designStyle: DesignStyle = LocalDesignStyle.current.let {
        if (it.preset == designPreset) it else designStyleFor(designPreset)
    },
    updateSystemBars: Boolean = false,
    content: @Composable () -> Unit
) {
    OVSPlayThemeInternal(
        designStyle = designStyle,
        backgroundTheme = BackgroundTheme.PURE_AMOLED,
        accentHex = accentHex,
        useDynamicColor = useDynamicColor,
        updateSystemBars = updateSystemBars,
        forceDarkSystemBars = true,
        content = content
    )
}

@Composable
private fun OVSPlayThemeInternal(
    designStyle: DesignStyle,
    backgroundTheme: BackgroundTheme,
    accentHex: Long,
    useDynamicColor: Boolean,
    updateSystemBars: Boolean,
    forceDarkSystemBars: Boolean,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val (colorScheme, isDark) = remember(backgroundTheme, accentHex, useDynamicColor, systemDark, context) {
        OvsColorSchemeFactory.buildColorScheme(
            backgroundTheme = backgroundTheme,
            accentHex = accentHex,
            useDynamicColor = useDynamicColor,
            systemInDarkTheme = systemDark,
            context = context
        )
    }

    val view = LocalView.current
    if (updateSystemBars && !view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            val lightBars = if (forceDarkSystemBars) false else !isDark
            insetsController.isAppearanceLightStatusBars = lightBars
            insetsController.isAppearanceLightNavigationBars = lightBars
        }
    }

    val typography = remember(designStyle.fontScale) { scaledTypography(designStyle.fontScale) }
    val shapes = remember(
        designStyle.chipCornerRadius,
        designStyle.thumbnailCornerRadius,
        designStyle.cardCornerRadius,
        designStyle.sheetCornerRadius
    ) {
        Shapes(
            extraSmall = RoundedCornerShape(designStyle.chipCornerRadius.coerceAtMost(8.dp)),
            small = RoundedCornerShape(designStyle.thumbnailCornerRadius),
            medium = RoundedCornerShape(designStyle.cardCornerRadius),
            large = RoundedCornerShape(designStyle.sheetCornerRadius),
            extraLarge = RoundedCornerShape(designStyle.sheetCornerRadius)
        )
    }
    val semanticColors = SemanticColors(
        warning = if (isDark) Color(0xFFFFB020) else Color(0xFFB54708),
        onWarning = Color(0xFF0A0D14),
        success = if (isDark) Color(0xFF22C55E) else Color(0xFF15803D),
        onSuccess = Color(0xFFFFFFFF)
    )

    CompositionLocalProvider(
        LocalDesignStyle provides designStyle,
        LocalSemanticColors provides semanticColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content
        )
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun androidx.compose.ui.unit.Dp.coerceAtMost(maxValue: androidx.compose.ui.unit.Dp) =
    if (this > maxValue) maxValue else this
