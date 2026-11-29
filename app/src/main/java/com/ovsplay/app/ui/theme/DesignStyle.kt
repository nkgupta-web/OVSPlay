package com.ovsplay.app.ui.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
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
    COMPACT(R.string.design_compact_title, R.string.design_compact_desc)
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

enum class AccentOption(
    @param:StringRes val labelRes: Int,
    val colorHex: Long
) {
    VIOLET(R.string.accent_violet, 0xFF8B5CF6),
    BLUE(R.string.accent_blue, 0xFF2F80FF),
    MAGENTA(R.string.accent_magenta, 0xFFD946EF),
    GREEN(R.string.accent_green, 0xFF22C55E),
    ORANGE(R.string.accent_orange, 0xFFFF8A3D),
    RED(R.string.accent_red, 0xFFFF5A5F),
    TEAL(R.string.accent_teal, 0xFF14B8A6),
    YELLOW(R.string.accent_yellow, 0xFFFACC15)
}

enum class BackgroundTheme(@param:StringRes val labelRes: Int) {
    AMOLED_BLACK(R.string.bg_amoled_black),
    DARK_GREY(R.string.bg_dark_grey),
    MIDNIGHT_BLUE(R.string.bg_midnight_blue),
    ACCENT_TINTED_DARK(R.string.bg_accent_tinted_dark),
    LIGHT(R.string.bg_light),
    SYSTEM(R.string.bg_system),
    MATERIAL_YOU(R.string.bg_material_you)
}

enum class CardVisualStyle {
    FILLED,
    OUTLINED,
    FLAT
}

enum class ThumbnailVisualStyle {
    STANDARD_16_9,
    WIDE_OVERLAY_TITLE,
    COMPACT_SMALL
}

enum class NavVisualStyle {
    BOTTOM_PILL,
    BOTTOM_PLAIN,
    TOP_TABS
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
 * Pure structural, density, and component-style tokens.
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
    val defaultLayout: LayoutPreset
)

fun designStyleFor(preset: DesignPreset): DesignStyle = when (preset) {
    DesignPreset.CLASSIC -> DesignStyle(
        preset = preset,
        cardCornerRadius = 16.dp,
        thumbnailCornerRadius = 12.dp,
        chipCornerRadius = 14.dp,
        buttonCornerRadius = 14.dp,
        sheetCornerRadius = 20.dp,
        screenPadding = 16.dp,
        itemSpacing = 10.dp,
        cardPadding = 10.dp,
        cardStyle = CardVisualStyle.FILLED,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PLAIN,
        headerStyle = HeaderVisualStyle.STANDARD,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.STANDARD,
        seekbarThickness = 6.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = false,
        defaultLayout = LayoutPreset.LIST
    )

    DesignPreset.MODERN -> DesignStyle(
        preset = preset,
        cardCornerRadius = 18.dp,
        thumbnailCornerRadius = 14.dp,
        chipCornerRadius = 999.dp,
        buttonCornerRadius = 16.dp,
        sheetCornerRadius = 24.dp,
        screenPadding = 16.dp,
        itemSpacing = 12.dp,
        cardPadding = 12.dp,
        cardStyle = CardVisualStyle.OUTLINED,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PILL,
        headerStyle = HeaderVisualStyle.GLOW_ACCENT,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.PILL_TABS,
        seekbarThickness = 5.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = true,
        defaultLayout = LayoutPreset.DASHBOARD
    )

    DesignPreset.MINIMAL -> DesignStyle(
        preset = preset,
        cardCornerRadius = 6.dp,
        thumbnailCornerRadius = 6.dp,
        chipCornerRadius = 6.dp,
        buttonCornerRadius = 6.dp,
        sheetCornerRadius = 12.dp,
        screenPadding = 20.dp,
        itemSpacing = 14.dp,
        cardPadding = 8.dp,
        cardStyle = CardVisualStyle.FLAT,
        thumbnailStyle = ThumbnailVisualStyle.STANDARD_16_9,
        navStyle = NavVisualStyle.BOTTOM_PLAIN,
        headerStyle = HeaderVisualStyle.MINIMAL,
        chipStyle = ChipVisualStyle.FLAT_TEXT,
        sheetStyle = SheetVisualStyle.STANDARD,
        seekbarThickness = 4.dp,
        controlButtonStyle = ControlButtonVisualStyle.STANDARD,
        hasHeaderGlow = false,
        defaultLayout = LayoutPreset.LIST
    )

    DesignPreset.CINEMA -> DesignStyle(
        preset = preset,
        cardCornerRadius = 12.dp,
        thumbnailCornerRadius = 12.dp,
        chipCornerRadius = 999.dp,
        buttonCornerRadius = 999.dp,
        sheetCornerRadius = 20.dp,
        screenPadding = 16.dp,
        itemSpacing = 12.dp,
        cardPadding = 10.dp,
        cardStyle = CardVisualStyle.FILLED,
        thumbnailStyle = ThumbnailVisualStyle.WIDE_OVERLAY_TITLE,
        navStyle = NavVisualStyle.BOTTOM_PILL,
        headerStyle = HeaderVisualStyle.GLOW_ACCENT,
        chipStyle = ChipVisualStyle.FILLED_OUTLINED_PILL,
        sheetStyle = SheetVisualStyle.PILL_TABS,
        seekbarThickness = 5.dp,
        controlButtonStyle = ControlButtonVisualStyle.LARGE_CIRCLE,
        hasHeaderGlow = true,
        defaultLayout = LayoutPreset.LARGE_CARDS
    )

    DesignPreset.COMPACT -> DesignStyle(
        preset = preset,
        cardCornerRadius = 6.dp,
        thumbnailCornerRadius = 6.dp,
        chipCornerRadius = 6.dp,
        buttonCornerRadius = 6.dp,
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
        seekbarThickness = 3.dp,
        controlButtonStyle = ControlButtonVisualStyle.COMPACT_SMALL,
        hasHeaderGlow = false,
        defaultLayout = LayoutPreset.COMPACT_LIST
    )
}

val LocalDesignStyle = staticCompositionLocalOf { designStyleFor(DesignPreset.CLASSIC) }
