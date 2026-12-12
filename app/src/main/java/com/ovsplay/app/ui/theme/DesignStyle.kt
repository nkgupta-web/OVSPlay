package com.ovsplay.app.ui.theme

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ovsplay.app.R

enum class DesignPreset(
    @param:StringRes val labelRes: Int,
    @param:StringRes val descriptionRes: Int
) {
    CLASSIC(R.string.design_classic_title, R.string.design_classic_desc),
    MODERN(R.string.design_modern_title, R.string.design_modern_desc),
    MINIMAL(R.string.design_minimal_title, R.string.design_minimal_desc),
    CINEMA(R.string.design_cinema_title, R.string.design_cinema_desc),
    FROSTED_GLASS(R.string.design_frosted_glass_title, R.string.design_frosted_glass_desc),
    COMPACT(R.string.design_compact_title, R.string.design_compact_desc),
    NEON_CYBER(R.string.design_neon_cyber_title, R.string.design_neon_cyber_desc),
    EDITORIAL(R.string.design_editorial_title, R.string.design_editorial_desc)
}

enum class LayoutPreset(@param:StringRes val labelRes: Int) {
    DASHBOARD(R.string.layout_dashboard),
    LIST(R.string.layout_list),
    COMPACT_LIST(R.string.layout_compact_list),
    GRID(R.string.layout_grid),
    LARGE_CARDS(R.string.layout_large_cards)
}

enum class ThumbnailSize(@param:StringRes val labelRes: Int, val listWidthDp: Int) {
    SMALL(R.string.thumb_small, 96),
    MEDIUM(R.string.thumb_medium, 124),
    LARGE(R.string.thumb_large, 152)
}

enum class UiDensity(val label: String, val paddingScale: Float, val spacingScale: Float) {
    COMPACT("Compact", 0.72f, 0.68f),
    COMFORTABLE("Comfortable", 1.0f, 1.0f),
    SPACIOUS("Spacious", 1.24f, 1.28f)
}

enum class IconStyle(val label: String) {
    ROUNDED("Rounded"),
    OUTLINED("Outlined"),
    FILLED("Filled")
}

enum class NavStylePreference(val label: String) {
    BOTTOM_BAR("Bottom Bar"),
    BOTTOM_FLOATING_PILL("Bottom Floating Pill"),
    TOP_TABS("Top Tabs"),
    TOP_FILLED_PILL("Top Filled Pill")
}

enum class ThumbnailShape(val label: String, val cornerDp: Int) {
    SQUARE_0("Square (0dp)", 0),
    SUBTLE_6("Subtle (6dp)", 6),
    ROUNDED_14("Rounded (14dp)", 14),
    SOFT_22("Soft (22dp)", 22);

    companion object {
        fun fromPreferenceName(raw: String?): ThumbnailShape? = when (raw) {
            "SQUARE_0" -> SQUARE_0
            "SHARP_2", "SLIGHTLY_ROUNDED_6", "SOFT_8", "SUBTLE_6" -> SUBTLE_6
            "ROUNDED_12", "ROUNDED_14" -> ROUNDED_14
            "SOFT_22" -> SOFT_22
            else -> null
        }
    }
}

enum class AnimationLevel(val label: String, val durationMs: Int) {
    OFF("Off", 0),
    SUBTLE("Subtle", 140),
    SMOOTH("Smooth", 280)
}

enum class AppFontScale(val label: String, val scale: Float) {
    COMPACT("Compact (0.88x)", 0.88f),
    DEFAULT("Default (1.0x)", 1.0f),
    LARGE("Large (1.12x)", 1.12f),
    EXTRA_LARGE("Extra Large (1.24x)", 1.24f);

    companion object {
        fun fromPreferenceName(raw: String?): AppFontScale? = when (raw) {
            "SMALL", "COMPACT" -> COMPACT
            "DEFAULT" -> DEFAULT
            "LARGE" -> LARGE
            "EXTRA_LARGE" -> EXTRA_LARGE
            else -> null
        }
    }
}

enum class AppIconVariant(val label: String) {
    DEFAULT("Default"),
    BLUE("Blue"),
    WHITE("White"),
    MONOCHROME("Monochrome")
}

enum class PlayerSeekbarStyle(val label: String) {
    MODERN_PILL("Modern Pill"),
    CLASSIC_LINE("Classic Line"),
    MINIMAL("Minimal"),
    SEGMENTED("Segmented"),
    CAPSULE_GLOW("Capsule Glow")
}

enum class PlayerSeekbarThumbStyle(val label: String) {
    GLOWING_DOT("Glowing Dot"),
    RING_KNOB("Ring Knob"),
    VERTICAL_BAR("Vertical Bar"),
    DIAMOND("Diamond"),
    NONE("None")
}

enum class PlayerControlButtonStyle(val label: String) {
    FILLED_ACCENT("Filled Accent"),
    TRANSLUCENT_GLASS("Translucent Glass"),
    MINIMAL_ICON("Minimal Icon"),
    OUTLINED_RING("Outlined Ring")
}

enum class PlayerMoreButtonStyle(val label: String) {
    CLASSIC_DOTS("Vertical ⋮"),
    HORIZONTAL_PILL("Horizontal •••")
}

enum class AccentCategory(val label: String) {
    BLUE("Blue"),
    RED_PINK("Red & Pink"),
    PURPLE("Purple"),
    GREEN("Green"),
    CYAN_TEAL("Cyan & Teal"),
    WARM_GOLD("Warm & Gold"),
    NEUTRAL("Neutral")
}

@Immutable
data class AccentSwatch(
    val id: String,
    val name: String,
    val category: AccentCategory,
    val colorHex: Long
)

object AccentCatalog {
    const val DEFAULT_ACCENT_HEX: Long = 0xFF3986F6L

    val allSwatches: List<AccentSwatch> = listOf(
        // Blue (8)
        AccentSwatch("ocean", "Ocean", AccentCategory.BLUE, 0xFF3986F6),
        AccentSwatch("royal", "Royal", AccentCategory.BLUE, 0xFF4778E8),
        AccentSwatch("cobalt", "Cobalt", AccentCategory.BLUE, 0xFF3569D4),
        AccentSwatch("sky", "Sky", AccentCategory.BLUE, 0xFF65B7E8),
        AccentSwatch("ice", "Ice", AccentCategory.BLUE, 0xFF8BCDE5),
        AccentSwatch("periwinkle", "Periwinkle", AccentCategory.BLUE, 0xFF788FE0),
        AccentSwatch("denim", "Denim", AccentCategory.BLUE, 0xFF527DAF),
        AccentSwatch("sapphire", "Sapphire", AccentCategory.BLUE, 0xFF3158A5),

        // Red & Pink (8)
        AccentSwatch("youtube_red", "YouTube Red", AccentCategory.RED_PINK, 0xFFF04452),
        AccentSwatch("coral", "Coral", AccentCategory.RED_PINK, 0xFFEF6262),
        AccentSwatch("cherry", "Cherry", AccentCategory.RED_PINK, 0xFFDC4555),
        AccentSwatch("crimson", "Crimson", AccentCategory.RED_PINK, 0xFFC83C50),
        AccentSwatch("rose", "Rose", AccentCategory.RED_PINK, 0xFFE77B9B),
        AccentSwatch("berry", "Berry", AccentCategory.RED_PINK, 0xFFC64D80),
        AccentSwatch("dusty_pink", "Dusty Pink", AccentCategory.RED_PINK, 0xFFD77F9C),
        AccentSwatch("blush", "Blush", AccentCategory.RED_PINK, 0xFFE7A1AC),

        // Purple (8)
        AccentSwatch("violet", "Violet", AccentCategory.PURPLE, 0xFF8957E5),
        AccentSwatch("royal_purple", "Royal Purple", AccentCategory.PURPLE, 0xFF8154C9),
        AccentSwatch("lavender", "Lavender", AccentCategory.PURPLE, 0xFFA18AE8),
        AccentSwatch("orchid", "Orchid", AccentCategory.PURPLE, 0xFFB17BCB),
        AccentSwatch("mauve", "Mauve", AccentCategory.PURPLE, 0xFFBD829E),
        AccentSwatch("indigo", "Indigo", AccentCategory.PURPLE, 0xFF5965B8),
        AccentSwatch("lilac", "Lilac", AccentCategory.PURPLE, 0xFFB7A0E8),
        AccentSwatch("plum", "Plum", AccentCategory.PURPLE, 0xFF80517E),

        // Green (8)
        AccentSwatch("emerald", "Emerald", AccentCategory.GREEN, 0xFF10A982),
        AccentSwatch("mint", "Mint", AccentCategory.GREEN, 0xFF35B995),
        AccentSwatch("jade", "Jade", AccentCategory.GREEN, 0xFF42A88A),
        AccentSwatch("sage", "Sage", AccentCategory.GREEN, 0xFF7EAA8D),
        AccentSwatch("lime", "Lime", AccentCategory.GREEN, 0xFFA3D94B),
        AccentSwatch("olive", "Olive", AccentCategory.GREEN, 0xFF8D9B52),
        AccentSwatch("forest", "Forest", AccentCategory.GREEN, 0xFF32745A),
        AccentSwatch("seafoam", "Seafoam", AccentCategory.GREEN, 0xFF62BBA9),

        // Cyan & Teal (8)
        AccentSwatch("cyan", "Cyan", AccentCategory.CYAN_TEAL, 0xFF38B6C8),
        AccentSwatch("turquoise", "Turquoise", AccentCategory.CYAN_TEAL, 0xFF35B0C0),
        AccentSwatch("teal", "Teal", AccentCategory.CYAN_TEAL, 0xFF1D9A8F),
        AccentSwatch("aqua", "Aqua", AccentCategory.CYAN_TEAL, 0xFF32C5D2),
        AccentSwatch("ocean_teal", "Ocean Teal", AccentCategory.CYAN_TEAL, 0xFF238D9B),
        AccentSwatch("arctic", "Arctic", AccentCategory.CYAN_TEAL, 0xFF80C9D8),
        AccentSwatch("lagoon", "Lagoon", AccentCategory.CYAN_TEAL, 0xFF3CABB1),
        AccentSwatch("glacier", "Glacier", AccentCategory.CYAN_TEAL, 0xFFA0D6DE),

        // Warm & Gold (8)
        AccentSwatch("amber", "Amber", AccentCategory.WARM_GOLD, 0xFFEBAA42),
        AccentSwatch("gold", "Gold", AccentCategory.WARM_GOLD, 0xFFD6B77A),
        AccentSwatch("tangerine", "Tangerine", AccentCategory.WARM_GOLD, 0xFFE68A32),
        AccentSwatch("peach", "Peach", AccentCategory.WARM_GOLD, 0xFFEBA77F),
        AccentSwatch("orange", "Orange", AccentCategory.WARM_GOLD, 0xFFE77B43),
        AccentSwatch("champagne", "Champagne", AccentCategory.WARM_GOLD, 0xFFD9C39A),
        AccentSwatch("sand", "Sand", AccentCategory.WARM_GOLD, 0xFFC8AA83),
        AccentSwatch("copper", "Copper", AccentCategory.WARM_GOLD, 0xFFB87856),

        // Neutral (8)
        AccentSwatch("silver", "Silver", AccentCategory.NEUTRAL, 0xFFD8DDE6),
        AccentSwatch("mist", "Mist", AccentCategory.NEUTRAL, 0xFFCBD2DC),
        AccentSwatch("frost", "Frost", AccentCategory.NEUTRAL, 0xFFE2E6EC),
        AccentSwatch("slate", "Slate", AccentCategory.NEUTRAL, 0xFF8A95A5),
        AccentSwatch("graphite", "Graphite", AccentCategory.NEUTRAL, 0xFF68717D),
        AccentSwatch("steel", "Steel", AccentCategory.NEUTRAL, 0xFF9BA7B5),
        AccentSwatch("warm_grey", "Warm Grey", AccentCategory.NEUTRAL, 0xFFB5ADA4),
        AccentSwatch("platinum", "Platinum", AccentCategory.NEUTRAL, 0xFFBEC5CC)
    )

    fun byCategory(category: AccentCategory): List<AccentSwatch> =
        allSwatches.filter { it.category == category }

    fun findByHex(colorHex: Long): AccentSwatch? {
        val masked = colorHex or 0xFF000000L
        return allSwatches.firstOrNull { (it.colorHex or 0xFF000000L) == masked }
    }

    fun formatHex(colorHex: Long): String =
        String.format("#%06X", (colorHex and 0xFFFFFFL))

    fun parseHexOrNull(raw: String): Long? {
        val cleaned = raw.trim().removePrefix("#")
        if (cleaned.length != 6) return null
        val rgb = cleaned.toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }
}

enum class AccentOption(
    @param:StringRes val labelRes: Int,
    val colorHex: Long
) {
    CYBER_VIOLET(R.string.accent_cyber_violet, 0xFF8957E5),
    ELECTRIC_COBALT(R.string.accent_electric_cobalt, 0xFF3986F6),
    ARCTIC_CYAN(R.string.accent_arctic_cyan, 0xFF38B6C8),
    EMERALD_MINT(R.string.accent_emerald_mint, 0xFF10A982),
    MOLTEN_GOLD(R.string.accent_molten_gold, 0xFFEBAA42),
    SUNSET_CORAL(R.string.accent_sunset_coral, 0xFFE77B43),
    ROSE_CRIMSON(R.string.accent_rose_crimson, 0xFFF04452),
    NEON_LIME(R.string.accent_neon_lime, 0xFFA3D94B),
    ORCHID_MAGENTA(R.string.accent_orchid_magenta, 0xFFB17BCB),
    TITANIUM_SILVER(R.string.accent_titanium_silver, 0xFFD8DDE6)
}

enum class BackgroundTheme(@param:StringRes val labelRes: Int) {
    PURE_AMOLED(R.string.bg_pure_amoled),
    GRAPHITE_DARK(R.string.bg_graphite_dark),
    MIDNIGHT_NAVY(R.string.bg_midnight_navy),
    FOREST_DARK(R.string.bg_forest_dark),
    PLUM_DARK(R.string.bg_plum_dark),
    CARBON_DARK(R.string.bg_carbon_dark),
    OBSIDIAN_SLATE(R.string.bg_obsidian_slate),
    DEEP_MOCHA(R.string.bg_deep_mocha),
    ABYSSAL_TEAL(R.string.bg_abyssal_teal),
    CLEAN_LIGHT(R.string.bg_clean_light),
    WARM_LIGHT(R.string.bg_warm_light),
    SYSTEM(R.string.bg_system)
}

enum class CardVisualStyle {
    FILLED,
    OUTLINED,
    FLAT,
    GLASS,
    NEON
}

enum class ThumbnailVisualStyle {
    STANDARD_16_9,
    WIDE_OVERLAY_TITLE,
    COMPACT_SMALL
}

enum class NavVisualStyle {
    BOTTOM_PILL,
    BOTTOM_PLAIN,
    TOP_TABS,
    TOP_FILLED_PILL
}

enum class HeaderVisualStyle {
    STANDARD,
    GLOW_ACCENT,
    MINIMAL,
    COMPACT
}

enum class ChipVisualStyle {
    FILLED_OUTLINED_PILL,
    COMPACT_RECT,
    FLAT_TEXT
}

enum class SheetVisualStyle {
    STANDARD,
    PILL_TABS
}

enum class ControlButtonVisualStyle {
    STANDARD,
    LARGE_CIRCLE,
    COMPACT_SMALL
}

/**
 * Pure structural, density, icon, animation, and component-style tokens.
 * Contains NO color values — colors are always supplied by MaterialTheme.colorScheme.
 */
@Immutable
data class DesignStyle(
    val preset: DesignPreset,
    val cardCornerRadius: Dp,
    val thumbnailCornerRadius: Dp,
    val chipCornerRadius: Dp,
    val buttonCornerRadius: Dp,
    val sheetCornerRadius: Dp,
    val screenPadding: Dp,
    val itemSpacing: Dp,
    val cardPadding: Dp,
    val cardStyle: CardVisualStyle,
    val thumbnailStyle: ThumbnailVisualStyle,
    val navStyle: NavVisualStyle,
    val headerStyle: HeaderVisualStyle,
    val chipStyle: ChipVisualStyle,
    val sheetStyle: SheetVisualStyle,
    val seekbarThickness: Dp,
    val controlButtonStyle: ControlButtonVisualStyle,
    val hasHeaderGlow: Boolean,
    val defaultLayout: LayoutPreset,
    val iconStyle: IconStyle = IconStyle.ROUNDED,
    val animationLevel: AnimationLevel = AnimationLevel.SMOOTH,
    val fontScale: AppFontScale = AppFontScale.DEFAULT,
    val playerSeekbarStyle: PlayerSeekbarStyle = PlayerSeekbarStyle.MODERN_PILL,
    val playerControlStyle: PlayerControlButtonStyle = PlayerControlButtonStyle.TRANSLUCENT_GLASS,
    val playerSeekbarThumbStyle: PlayerSeekbarThumbStyle = PlayerSeekbarThumbStyle.GLOWING_DOT,
    val playerMoreButtonStyle: PlayerMoreButtonStyle = PlayerMoreButtonStyle.CLASSIC_DOTS
) {
    val animationDurationMs: Int get() = animationLevel.durationMs
}

fun designStyleFor(preset: DesignPreset): DesignStyle = when (preset) {
    DesignPreset.CLASSIC -> DesignStyle(
        preset = preset,
        cardCornerRadius = 12.dp,
        thumbnailCornerRadius = 8.dp,
        chipCornerRadius = 10.dp,
        buttonCornerRadius = 12.dp,
        sheetCornerRadius = 18.dp,
        screenPadding = 16.dp,
        itemSpacing = 10.dp,
        cardPadding = 10.dp,
        cardStyle = CardVisualStyle.OUTLINED,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PLAIN,
        headerStyle = HeaderVisualStyle.STANDARD,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.STANDARD,
        seekbarThickness = 5.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = false,
        defaultLayout = LayoutPreset.LIST,
        playerSeekbarStyle = PlayerSeekbarStyle.CLASSIC_LINE,
        playerControlStyle = PlayerControlButtonStyle.MINIMAL_ICON
    )

    DesignPreset.MODERN -> DesignStyle(
        preset = preset,
        cardCornerRadius = 16.dp,
        thumbnailCornerRadius = 12.dp,
        chipCornerRadius = 999.dp,
        buttonCornerRadius = 16.dp,
        sheetCornerRadius = 24.dp,
        screenPadding = 16.dp,
        itemSpacing = 12.dp,
        cardPadding = 12.dp,
        cardStyle = CardVisualStyle.FILLED,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PILL,
        headerStyle = HeaderVisualStyle.GLOW_ACCENT,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.PILL_TABS,
        seekbarThickness = 6.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = true,
        defaultLayout = LayoutPreset.DASHBOARD,
        playerSeekbarStyle = PlayerSeekbarStyle.MODERN_PILL,
        playerControlStyle = PlayerControlButtonStyle.TRANSLUCENT_GLASS
    )

    DesignPreset.MINIMAL -> DesignStyle(
        preset = preset,
        cardCornerRadius = 8.dp,
        thumbnailCornerRadius = 6.dp,
        chipCornerRadius = 8.dp,
        buttonCornerRadius = 8.dp,
        sheetCornerRadius = 14.dp,
        screenPadding = 20.dp,
        itemSpacing = 14.dp,
        cardPadding = 8.dp,
        cardStyle = CardVisualStyle.FLAT,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PLAIN,
        headerStyle = HeaderVisualStyle.MINIMAL,
        chipStyle = ChipVisualStyle.FLAT_TEXT,
        sheetStyle = SheetVisualStyle.STANDARD,
        seekbarThickness = 3.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = false,
        defaultLayout = LayoutPreset.LIST,
        playerSeekbarStyle = PlayerSeekbarStyle.MINIMAL,
        playerControlStyle = PlayerControlButtonStyle.MINIMAL_ICON
    )

    DesignPreset.CINEMA -> DesignStyle(
        preset = preset,
        cardCornerRadius = 16.dp,
        thumbnailCornerRadius = 12.dp,
        chipCornerRadius = 999.dp,
        buttonCornerRadius = 999.dp,
        sheetCornerRadius = 22.dp,
        screenPadding = 16.dp,
        itemSpacing = 12.dp,
        cardPadding = 10.dp,
        cardStyle = CardVisualStyle.FILLED,
        thumbnailStyle = ThumbnailVisualStyle.WIDE_OVERLAY_TITLE,
        navStyle = NavVisualStyle.BOTTOM_PILL,
        headerStyle = HeaderVisualStyle.GLOW_ACCENT,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.PILL_TABS,
        seekbarThickness = 7.dp,
        controlButtonStyle = ControlButtonVisualStyle.LARGE_CIRCLE,
        hasHeaderGlow = true,
        defaultLayout = LayoutPreset.LARGE_CARDS,
        playerSeekbarStyle = PlayerSeekbarStyle.MODERN_PILL,
        playerControlStyle = PlayerControlButtonStyle.FILLED_ACCENT
    )

    DesignPreset.FROSTED_GLASS -> DesignStyle(
        preset = preset,
        cardCornerRadius = 20.dp,
        thumbnailCornerRadius = 12.dp,
        chipCornerRadius = 999.dp,
        buttonCornerRadius = 16.dp,
        sheetCornerRadius = 24.dp,
        screenPadding = 16.dp,
        itemSpacing = 12.dp,
        cardPadding = 12.dp,
        cardStyle = CardVisualStyle.GLASS,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PILL,
        headerStyle = HeaderVisualStyle.GLOW_ACCENT,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.PILL_TABS,
        seekbarThickness = 6.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = true,
        defaultLayout = LayoutPreset.DASHBOARD,
        playerSeekbarStyle = PlayerSeekbarStyle.MODERN_PILL,
        playerControlStyle = PlayerControlButtonStyle.TRANSLUCENT_GLASS
    )

    DesignPreset.COMPACT -> DesignStyle(
        preset = preset,
        cardCornerRadius = 8.dp,
        thumbnailCornerRadius = 6.dp,
        chipCornerRadius = 6.dp,
        buttonCornerRadius = 8.dp,
        sheetCornerRadius = 14.dp,
        screenPadding = 10.dp,
        itemSpacing = 6.dp,
        cardPadding = 6.dp,
        cardStyle = CardVisualStyle.OUTLINED,
        thumbnailStyle = ThumbnailVisualStyle.COMPACT_SMALL,
        navStyle = NavVisualStyle.TOP_TABS,
        headerStyle = HeaderVisualStyle.COMPACT,
        chipStyle = ChipVisualStyle.COMPACT_RECT,
        sheetStyle = SheetVisualStyle.STANDARD,
        seekbarThickness = 4.dp,
        controlButtonStyle = ControlButtonVisualStyle.COMPACT_SMALL,
        hasHeaderGlow = false,
        defaultLayout = LayoutPreset.COMPACT_LIST,
        playerSeekbarStyle = PlayerSeekbarStyle.SEGMENTED,
        playerControlStyle = PlayerControlButtonStyle.MINIMAL_ICON
    )

    DesignPreset.NEON_CYBER -> DesignStyle(
        preset = preset,
        cardCornerRadius = 10.dp,
        thumbnailCornerRadius = 8.dp,
        chipCornerRadius = 999.dp,
        buttonCornerRadius = 10.dp,
        sheetCornerRadius = 18.dp,
        screenPadding = 16.dp,
        itemSpacing = 10.dp,
        cardPadding = 10.dp,
        cardStyle = CardVisualStyle.NEON,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PILL,
        headerStyle = HeaderVisualStyle.GLOW_ACCENT,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.PILL_TABS,
        seekbarThickness = 6.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = true,
        defaultLayout = LayoutPreset.DASHBOARD,
        playerSeekbarStyle = PlayerSeekbarStyle.CAPSULE_GLOW,
        playerControlStyle = PlayerControlButtonStyle.OUTLINED_RING
    )

    DesignPreset.EDITORIAL -> DesignStyle(
        preset = preset,
        cardCornerRadius = 16.dp,
        thumbnailCornerRadius = 10.dp,
        chipCornerRadius = 8.dp,
        buttonCornerRadius = 12.dp,
        sheetCornerRadius = 22.dp,
        screenPadding = 20.dp,
        itemSpacing = 14.dp,
        cardPadding = 14.dp,
        cardStyle = CardVisualStyle.OUTLINED,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PLAIN,
        headerStyle = HeaderVisualStyle.MINIMAL,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.STANDARD,
        seekbarThickness = 4.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = false,
        defaultLayout = LayoutPreset.LIST,
        playerSeekbarStyle = PlayerSeekbarStyle.CLASSIC_LINE,
        playerControlStyle = PlayerControlButtonStyle.MINIMAL_ICON
    )
}

fun resolveDesignStyle(
    preset: DesignPreset,
    cardCornerRadiusDp: Int? = null,
    uiDensity: UiDensity = UiDensity.COMFORTABLE,
    iconStyle: IconStyle = IconStyle.ROUNDED,
    navStylePreference: NavStylePreference? = null,
    thumbnailShape: ThumbnailShape = ThumbnailShape.ROUNDED_14,
    animationLevel: AnimationLevel = AnimationLevel.SMOOTH,
    fontScale: AppFontScale = AppFontScale.DEFAULT,
    playerSeekbarStyle: PlayerSeekbarStyle? = null,
    playerControlStyle: PlayerControlButtonStyle? = null,
    playerSeekbarThumbStyle: PlayerSeekbarThumbStyle? = null,
    playerMoreButtonStyle: PlayerMoreButtonStyle? = null
): DesignStyle {
    val base = designStyleFor(preset)
    val resolvedCardRadius = cardCornerRadiusDp?.dp ?: base.cardCornerRadius
    val resolvedNav = when (navStylePreference) {
        NavStylePreference.TOP_TABS -> NavVisualStyle.TOP_TABS
        NavStylePreference.TOP_FILLED_PILL -> NavVisualStyle.TOP_FILLED_PILL
        NavStylePreference.BOTTOM_BAR -> NavVisualStyle.BOTTOM_PLAIN
        NavStylePreference.BOTTOM_FLOATING_PILL -> NavVisualStyle.BOTTOM_PILL
        null -> base.navStyle
    }
    return base.copy(
        cardCornerRadius = resolvedCardRadius,
        thumbnailCornerRadius = thumbnailShape.cornerDp.dp,
        screenPadding = (base.screenPadding.value * uiDensity.paddingScale).dp,
        itemSpacing = (base.itemSpacing.value * uiDensity.spacingScale).dp,
        cardPadding = (base.cardPadding.value * uiDensity.paddingScale).dp,
        navStyle = resolvedNav,
        iconStyle = iconStyle,
        animationLevel = animationLevel,
        fontScale = fontScale,
        playerSeekbarStyle = playerSeekbarStyle ?: base.playerSeekbarStyle,
        playerControlStyle = playerControlStyle ?: base.playerControlStyle,
        playerSeekbarThumbStyle = playerSeekbarThumbStyle ?: base.playerSeekbarThumbStyle,
        playerMoreButtonStyle = playerMoreButtonStyle ?: base.playerMoreButtonStyle
    )
}

@Composable
fun cardSurfaceColorFor(
    designStyle: DesignStyle,
    isSelected: Boolean = false
): Color = when {
    isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    designStyle.cardStyle == CardVisualStyle.FILLED -> MaterialTheme.colorScheme.surfaceContainer
    designStyle.cardStyle == CardVisualStyle.OUTLINED -> MaterialTheme.colorScheme.surfaceContainerLow
    designStyle.cardStyle == CardVisualStyle.FLAT -> Color.Transparent
    designStyle.cardStyle == CardVisualStyle.GLASS -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.62f)
    designStyle.cardStyle == CardVisualStyle.NEON -> MaterialTheme.colorScheme.surfaceContainerLow
    else -> MaterialTheme.colorScheme.surfaceContainer
}

@Composable
fun cardBorderFor(
    designStyle: DesignStyle,
    isSelected: Boolean = false,
    isError: Boolean = false
): BorderStroke? = when {
    isSelected -> BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.80f))
    isError -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f))
    designStyle.cardStyle == CardVisualStyle.OUTLINED -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    designStyle.cardStyle == CardVisualStyle.GLASS -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    designStyle.cardStyle == CardVisualStyle.NEON -> BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.52f))
    else -> null
}

@Composable
fun sheetSurfaceColorFor(designStyle: DesignStyle): Color = when (designStyle.cardStyle) {
    CardVisualStyle.GLASS -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
    CardVisualStyle.FLAT -> MaterialTheme.colorScheme.surface
    else -> MaterialTheme.colorScheme.surfaceContainerHigh
}

@Composable
fun sheetBorderFor(designStyle: DesignStyle): BorderStroke? = when (designStyle.cardStyle) {
    CardVisualStyle.GLASS -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    CardVisualStyle.OUTLINED -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    CardVisualStyle.NEON -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.52f))
    else -> null
}

val LocalDesignStyle = staticCompositionLocalOf { designStyleFor(DesignPreset.MODERN) }
