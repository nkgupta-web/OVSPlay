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
import kotlin.math.max
import kotlin.math.min

val OvsBlack = Color(0xFF000000)
val OvsSurfaceCard = Color(0xFF0B0D12)
val OvsSurfaceElevated = Color(0xFF141821)
val OvsElectricBlue = Color(0xFF2F80FF)
val OvsHairline = Color(0xFF232A36)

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

object OvsColorSchemeFactory {
    fun buildColorScheme(
        backgroundTheme: BackgroundTheme,
        accent: AccentOption,
        systemInDarkTheme: Boolean,
        context: Context? = null
    ): Pair<ColorScheme, Boolean> {
        val rawAccent = Color(accent.colorHex)

        if (backgroundTheme == BackgroundTheme.MATERIAL_YOU &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context != null
        ) {
            val isDark = systemInDarkTheme
            val dyn = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            return enforceSchemeContrast(dyn, accent = accent, isDark = isDark) to isDark
        }

        val isDark = when (backgroundTheme) {
            BackgroundTheme.AMOLED_BLACK,
            BackgroundTheme.DARK_GREY,
            BackgroundTheme.MIDNIGHT_BLUE,
            BackgroundTheme.ACCENT_TINTED_DARK -> true
            BackgroundTheme.LIGHT -> false
            BackgroundTheme.SYSTEM,
            BackgroundTheme.MATERIAL_YOU -> systemInDarkTheme
        }

        val baseScheme = when {
            !isDark -> lightColorSchemeFor(rawAccent, accent)
            backgroundTheme == BackgroundTheme.DARK_GREY -> darkGreySchemeFor(rawAccent, accent)
            backgroundTheme == BackgroundTheme.MIDNIGHT_BLUE -> midnightBlueSchemeFor(rawAccent, accent)
            backgroundTheme == BackgroundTheme.ACCENT_TINTED_DARK -> accentTintedDarkSchemeFor(rawAccent, accent)
            else -> amoledBlackSchemeFor(rawAccent, accent)
        }
        return enforceSchemeContrast(baseScheme, accent = accent, isDark = isDark) to isDark
    }

    private fun amoledBlackSchemeFor(rawAccent: Color, accent: AccentOption): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            accent = accent,
            background = Color(0xFF000000),
            surface = Color(0xFF000000),
            surfaceContainer = Color(0xFF0B0D12),
            surfaceVariant = Color(0xFF141821),
            surfaceContainerHigh = Color(0xFF141821),
            outline = Color(0xFF232A36)
        )

    private fun darkGreySchemeFor(rawAccent: Color, accent: AccentOption): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            accent = accent,
            background = Color(0xFF121212),
            surface = Color(0xFF121212),
            surfaceContainer = Color(0xFF1E1E1E),
            surfaceVariant = Color(0xFF252529),
            surfaceContainerHigh = Color(0xFF27272C),
            outline = Color(0xFF383840)
        )

    private fun midnightBlueSchemeFor(rawAccent: Color, accent: AccentOption): ColorScheme =
        buildDarkPalette(
            rawAccent = rawAccent,
            accent = accent,
            background = Color(0xFF0A0F1E),
            surface = Color(0xFF0A0F1E),
            surfaceContainer = Color(0xFF121A2E),
            surfaceVariant = Color(0xFF18223A),
            surfaceContainerHigh = Color(0xFF1B2742),
            outline = Color(0xFF2B3B5E)
        )

    private fun accentTintedDarkSchemeFor(rawAccent: Color, accent: AccentOption): ColorScheme {
        val bg = lerp(Color(0xFF06070B), rawAccent, 0.06f)
        val container = lerp(Color(0xFF0D0F16), rawAccent, 0.11f)
        val elevated = lerp(Color(0xFF151822), rawAccent, 0.15f)
        val outline = lerp(Color(0xFF262A38), rawAccent, 0.24f)
        return buildDarkPalette(
            rawAccent = rawAccent,
            accent = accent,
            background = bg,
            surface = bg,
            surfaceContainer = container,
            surfaceVariant = elevated,
            surfaceContainerHigh = elevated,
            outline = outline
        )
    }

    private fun buildDarkPalette(
        rawAccent: Color,
        accent: AccentOption,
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
        // Distinct semantic error even when AccentOption.RED is active
        val error = if (accent == AccentOption.RED) Color(0xFFFF8A50) else Color(0xFFFF6B6B)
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

    private fun lightColorSchemeFor(rawAccent: Color, accent: AccentOption): ColorScheme {
        val background = Color(0xFFFFFFFF)
        val surface = Color(0xFFFFFFFF)
        val surfaceContainer = Color(0xFFF4F6FA)
        val surfaceContainerHigh = Color(0xFFEAEFF7)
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
        val error = if (accent == AccentOption.RED) Color(0xFFB54708) else Color(0xFFD92D20)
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
            surfaceContainerLowest = background,
            surfaceContainerLow = surfaceContainer,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = Color(0xFFE0E6F0),
            outline = Color(0xFFD0D5DD),
            outlineVariant = Color(0xFFE4E7EC),
            scrim = Color(0xFF000000),
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer
        )
    }

    /**
     * Final contrast guard ensuring even dynamic Material You schemes pass contrast minimums.
     */
    private fun enforceSchemeContrast(
        scheme: ColorScheme,
        accent: AccentOption,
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
        val rawError = if (accent == AccentOption.RED) {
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
    designPreset: DesignPreset = DesignPreset.CLASSIC,
    backgroundTheme: BackgroundTheme = BackgroundTheme.AMOLED_BLACK,
    accentOption: AccentOption = AccentOption.BLUE,
    // Legacy compatibility parameters
    themeMode: AppThemeMode? = null,
    accentColorHex: Long? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val resolvedAccent = accentColorHex?.let { hex ->
        AccentOption.entries.firstOrNull { it.colorHex == hex }
    } ?: accentOption
    val resolvedBg = if (themeMode != null && backgroundTheme == BackgroundTheme.AMOLED_BLACK) {
        when (themeMode) {
            AppThemeMode.AMOLED -> BackgroundTheme.AMOLED_BLACK
            AppThemeMode.DARK -> BackgroundTheme.DARK_GREY
            AppThemeMode.LIGHT -> BackgroundTheme.LIGHT
        }
    } else {
        backgroundTheme
    }

    val (colorScheme, isDark) = OvsColorSchemeFactory.buildColorScheme(
        backgroundTheme = resolvedBg,
        accent = resolvedAccent,
        systemInDarkTheme = systemDark,
        context = context
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
        }
    }

    val designStyle = designStyleFor(designPreset)
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(designStyle.chipCornerRadius.coerceAtMost(8.dp)),
        small = RoundedCornerShape(designStyle.thumbnailCornerRadius),
        medium = RoundedCornerShape(designStyle.cardCornerRadius),
        large = RoundedCornerShape(designStyle.sheetCornerRadius),
        extraLarge = RoundedCornerShape(designStyle.sheetCornerRadius)
    )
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
            typography = OVSPlayTypography,
            shapes = shapes,
            content = content
        )
    }
}

/**
 * Forces a dark palette for video canvas, mini-player/PiP, and Vault PIN screens
 * while still honoring the user's active DesignStyle and AccentOption.
 */
@Composable
fun OVSPlayForcedDarkTheme(
    accentOption: AccentOption,
    designPreset: DesignPreset = LocalDesignStyle.current.preset,
    updateSystemBars: Boolean = false,
    content: @Composable () -> Unit
) {
    val (darkScheme, _) = OvsColorSchemeFactory.buildColorScheme(
        backgroundTheme = BackgroundTheme.AMOLED_BLACK,
        accent = accentOption,
        systemInDarkTheme = true,
        context = LocalContext.current
    )
    val designStyle = designStyleFor(designPreset)
    val view = LocalView.current
    if (updateSystemBars && !view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = false
            insetsController.isAppearanceLightNavigationBars = false
        }
    }
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(designStyle.chipCornerRadius.coerceAtMost(8.dp)),
        small = RoundedCornerShape(designStyle.thumbnailCornerRadius),
        medium = RoundedCornerShape(designStyle.cardCornerRadius),
        large = RoundedCornerShape(designStyle.sheetCornerRadius),
        extraLarge = RoundedCornerShape(designStyle.sheetCornerRadius)
    )
    CompositionLocalProvider(LocalDesignStyle provides designStyle) {
        MaterialTheme(
            colorScheme = darkScheme,
            typography = OVSPlayTypography,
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
