package com.ovsplay.app.ui.screens.settings

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ovsplay.app.R
import com.ovsplay.app.core.preferences.AppearanceSettings
import com.ovsplay.app.ui.components.BrandLogo
import com.ovsplay.app.ui.components.BrandWordmark
import com.ovsplay.app.ui.theme.AccentCatalog
import com.ovsplay.app.ui.theme.AccentCategory
import com.ovsplay.app.ui.theme.AppFontScale
import com.ovsplay.app.ui.theme.BackgroundTheme
import com.ovsplay.app.ui.theme.CardVisualStyle
import com.ovsplay.app.ui.theme.ContrastUtils
import com.ovsplay.app.ui.theme.DesignPreset
import com.ovsplay.app.ui.theme.DesignStyle
import com.ovsplay.app.ui.theme.IconStyle
import com.ovsplay.app.ui.theme.LocalDesignStyle
import com.ovsplay.app.ui.theme.NavStylePreference
import com.ovsplay.app.ui.theme.NavVisualStyle
import com.ovsplay.app.ui.theme.OvsIcons
import com.ovsplay.app.ui.theme.PlayerControlButtonStyle
import com.ovsplay.app.ui.theme.PlayerMoreButtonStyle
import com.ovsplay.app.ui.theme.PlayerSeekbarStyle
import com.ovsplay.app.ui.theme.PlayerSeekbarThumbStyle
import com.ovsplay.app.ui.theme.ThumbnailShape
import com.ovsplay.app.ui.theme.ThumbnailSize
import com.ovsplay.app.ui.theme.UiDensity
import com.ovsplay.app.ui.theme.backgroundPreviewSwatchColors
import com.ovsplay.app.ui.theme.cardBorderFor
import com.ovsplay.app.ui.theme.cardSurfaceColorFor
import com.ovsplay.app.ui.theme.designStyleFor
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    appearance: AppearanceSettings,
    onDesignSelected: (DesignPreset) -> Unit,
    onAccentHexSelected: (Long) -> Unit,
    onResetAccentColor: () -> Unit,
    onUseDynamicColorChanged: (Boolean) -> Unit,
    onBackgroundSelected: (BackgroundTheme) -> Unit,
    onCardCornerRadiusSelected: (Int?) -> Unit,
    onUiDensitySelected: (UiDensity) -> Unit,
    onIconStyleSelected: (IconStyle) -> Unit,
    onNavStyleSelected: (NavStylePreference?) -> Unit,
    onThumbnailShapeSelected: (ThumbnailShape) -> Unit,
    onFontScaleSelected: (AppFontScale) -> Unit,
    onShowLivePreviewChanged: (Boolean) -> Unit,
    onPlayerSeekbarStyleSelected: (PlayerSeekbarStyle?) -> Unit,
    onPlayerControlStyleSelected: (PlayerControlButtonStyle?) -> Unit,
    onPlayerSeekbarThumbStyleSelected: (PlayerSeekbarThumbStyle?) -> Unit,
    onPlayerMoreButtonStyleSelected: (PlayerMoreButtonStyle?) -> Unit,
    onResetToDefault: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val designStyle = LocalDesignStyle.current
    var selectedCategory by remember { mutableStateOf(AccentCategory.BLUE) }
    var showCustomPicker by remember { mutableStateOf(false) }

    val activeSwatch = remember(appearance.accentHex) {
        AccentCatalog.findByHex(appearance.accentHex)
    }

    LaunchedEffect(activeSwatch) {
        if (activeSwatch != null) {
            selectedCategory = activeSwatch.category
        }
    }

    val resetToastText = stringResource(R.string.appearance_reset_confirm)

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = OvsIcons.back(),
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Text(
                text = stringResource(R.string.appearance_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    onResetToDefault()
                    Toast.makeText(context, resetToastText, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = stringResource(R.string.appearance_reset_default),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Sticky Live Instant Preview Card (pinned outside scrollable Column)
        AnimatedVisibility(visible = appearance.showLivePreview) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
            ) {
                AppearanceLivePreviewCard(
                    designStyle = designStyle,
                    appearance = appearance
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 01 — DESIGN STYLE (All 8 Presets)
            AppearanceSectionHeader(title = "01 — Design Style")
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(end = 8.dp)
            ) {
                items(DesignPreset.entries, key = { it.name }) { preset ->
                    DesignPresetOptionCard(
                        preset = preset,
                        selected = appearance.designPreset == preset,
                        onClick = { onDesignSelected(preset) }
                    )
                }
            }

            // 02 — ACCENT COLOUR (Categorized Swatches + Custom HEX/RGB + Reset Colour + Material You)
            AppearanceSectionHeader(title = "02 — Accent Colour")
            Surface(
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = activeSwatch?.name ?: "Custom Accent",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (appearance.useDynamicColor) {
                                    "Material You Dynamic Palette"
                                } else {
                                    AccentCatalog.formatHex(appearance.accentHex)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isDefaultAccent = !appearance.useDynamicColor &&
                                (appearance.accentHex or 0xFF000000L) == AccentCatalog.DEFAULT_ACCENT_HEX
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    1.dp,
                                    if (isDefaultAccent) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(enabled = !isDefaultAccent) {
                                        onResetAccentColor()
                                        Toast.makeText(context, "Accent reset to Electric Cobalt", Toast.LENGTH_SHORT).show()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RestartAlt,
                                        contentDescription = "Reset Colour",
                                        tint = if (isDefaultAccent) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Reset Colour",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isDefaultAccent) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { showCustomPicker = !showCustomPicker }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Palette,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (showCustomPicker) "Hide" else "Custom",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    // 7 Category Tabs
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(AccentCategory.entries, key = { it.name }) { category ->
                            val isCatSelected = selectedCategory == category
                            AppearanceSelectableChip(
                                label = category.label,
                                selected = isCatSelected,
                                contentDescription = category.label,
                                onClick = { selectedCategory = category }
                            )
                        }
                    }

                    // Swatches for Selected Category
                    val categorySwatches = remember(selectedCategory) {
                        AccentCatalog.byCategory(selectedCategory)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        categorySwatches.forEach { swatch ->
                            val selected = !appearance.useDynamicColor &&
                                    ((appearance.accentHex or 0xFF000000L) == (swatch.colorHex or 0xFF000000L))
                            val swatchColor = Color(swatch.colorHex)
                            val checkInk = ContrastUtils.pickReadableOnColor(swatchColor)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(66.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.RadioButton) {
                                        if (appearance.useDynamicColor) {
                                            onUseDynamicColorChanged(false)
                                        }
                                        onAccentHexSelected(swatch.colorHex)
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape
                                        )
                                        .padding(3.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = swatch.name,
                                            tint = checkInk,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = swatch.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Custom HEX + RGB Picker
                    if (showCustomPicker) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        CustomHexRgbPicker(
                            currentHex = appearance.accentHex,
                            onApplyHex = { newHex ->
                                if (appearance.useDynamicColor) {
                                    onUseDynamicColorChanged(false)
                                }
                                onAccentHexSelected(newHex)
                            }
                        )
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        AppearanceToggleRow(
                            label = "Material You Dynamic Colour",
                            subtitle = "Use Android wallpaper dynamic accent palette",
                            checked = appearance.useDynamicColor,
                            onCheckedChange = onUseDynamicColorChanged
                        )
                    }
                }
            }

            // 03 — BACKGROUND THEME (Larger Two-Tone Surface + Card Preview Swatches)
            AppearanceSectionHeader(title = "03 — Background Theme")
            Surface(
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val rows = remember { BackgroundTheme.entries.chunked(2) }
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { bg ->
                                val selected = appearance.backgroundTheme == bg
                                val label = stringResource(bg.labelRes)
                                val (surfaceColor, cardColor) = remember(bg) { backgroundPreviewSwatchColors(bg) }
                                BackgroundThemeOptionCard(
                                    label = label,
                                    surfaceColor = surfaceColor,
                                    cardColor = cardColor,
                                    selected = selected,
                                    cornerRadius = designStyle.cardCornerRadius.coerceAtMost(14.dp),
                                    onClick = { onBackgroundSelected(bg) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 04 — INTERFACE CUSTOMIZATION
            AppearanceSectionHeader(title = "04 — Interface Customization")
            Surface(
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Card Corner Radius
                    Text(
                        text = "Card Corner Radius",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val activeRadius = appearance.cardCornerRadiusDp ?: designStyle.cardCornerRadius.value.roundToInt()
                        listOf(8, 12, 16, 20, 24).forEach { radius ->
                            AppearanceSelectableChip(
                                label = "${radius}dp",
                                selected = activeRadius == radius,
                                contentDescription = "${radius}dp",
                                onClick = { onCardCornerRadiusSelected(radius) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    // UI Density
                    Text(
                        text = "UI Density",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        UiDensity.entries.forEach { density ->
                            AppearanceSelectableChip(
                                label = density.label,
                                selected = appearance.uiDensity == density,
                                contentDescription = density.label,
                                onClick = { onUiDensitySelected(density) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    // Icon Style
                    Text(
                        text = "Icon Style",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconStyle.entries.forEach { style ->
                            AppearanceSelectableChip(
                                label = style.label,
                                selected = appearance.iconStyle == style,
                                contentDescription = style.label,
                                onClick = { onIconStyleSelected(style) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    // Navigation Style (2x2 Grid: Bottom Bar / Bottom Floating Pill / Top Tabs / Top Filled Pill)
                    Text(
                        text = "Navigation Style",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val activeNav = appearance.navStylePreference ?: when (designStyle.navStyle) {
                        NavVisualStyle.TOP_TABS -> NavStylePreference.TOP_TABS
                        NavVisualStyle.TOP_FILLED_PILL -> NavStylePreference.TOP_FILLED_PILL
                        NavVisualStyle.BOTTOM_PILL -> NavStylePreference.BOTTOM_FLOATING_PILL
                        NavVisualStyle.BOTTOM_PLAIN -> NavStylePreference.BOTTOM_BAR
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NavStylePreference.entries.chunked(2).forEach { rowItems ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                rowItems.forEach { nav ->
                                    AppearanceSelectableChip(
                                        label = nav.label,
                                        selected = activeNav == nav,
                                        contentDescription = nav.label,
                                        onClick = { onNavStyleSelected(nav) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    // Thumbnail Shape (Square 0dp / Subtle 6dp / Rounded 14dp / Soft 22dp)
                    Text(
                        text = "Thumbnail Shape",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThumbnailShape.entries.chunked(2).forEach { rowItems ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                rowItems.forEach { shape ->
                                    AppearanceSelectableChip(
                                        label = shape.label,
                                        selected = appearance.thumbnailShape == shape,
                                        contentDescription = shape.label,
                                        onClick = { onThumbnailShapeSelected(shape) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    // Font Size (Compact 0.88x / Default 1.0x / Large 1.12x / Extra Large 1.24x)
                    Text(
                        text = "Font Size",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppFontScale.entries.forEach { scale ->
                            AppearanceSelectableChip(
                                label = scale.label,
                                selected = appearance.fontScale == scale,
                                contentDescription = scale.label,
                                onClick = { onFontScaleSelected(scale) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    AppearanceToggleRow(
                        label = "Live Preview Card",
                        subtitle = "Show real-time theme & component preview at top",
                        checked = appearance.showLivePreview,
                        onCheckedChange = onShowLivePreviewChanged
                    )
                }
            }

            // 05 — VIDEO PLAYER UI
            AppearanceSectionHeader(title = "05 — Video Player UI")
            Surface(
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val activeSeekbar = appearance.playerSeekbarStyle ?: designStyle.playerSeekbarStyle
                    val activeControl = appearance.playerControlStyle ?: designStyle.playerControlStyle
                    val activeThumb = appearance.playerSeekbarThumbStyle ?: designStyle.playerSeekbarThumbStyle

                    PlayerUiMiniPreview(
                        seekbarStyle = activeSeekbar,
                        controlStyle = activeControl,
                        thumbStyle = activeThumb
                    )

                    Text(
                        text = "Seekbar / Progress Bar Style",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerSeekbarStyle.entries.forEach { style ->
                            AppearanceSelectableChip(
                                label = style.label,
                                selected = activeSeekbar == style,
                                contentDescription = style.label,
                                onClick = { onPlayerSeekbarStyleSelected(style) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Text(
                        text = "Seekbar Thumb / Scrubber Style",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerSeekbarThumbStyle.entries.forEach { style ->
                            AppearanceSelectableChip(
                                label = style.label,
                                selected = activeThumb == style,
                                contentDescription = style.label,
                                onClick = { onPlayerSeekbarThumbStyleSelected(style) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Text(
                        text = "Player Control Button Style",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerControlButtonStyle.entries.forEach { style ->
                            AppearanceSelectableChip(
                                label = style.label,
                                selected = activeControl == style,
                                contentDescription = style.label,
                                onClick = { onPlayerControlStyleSelected(style) }
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onResetToDefault()
                    Toast.makeText(context, resetToastText, Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(designStyle.buttonCornerRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.appearance_reset_default))
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun CustomHexRgbPicker(
    currentHex: Long,
    onApplyHex: (Long) -> Unit
) {
    var isHexFocused by remember { mutableStateOf(false) }
    var isRFocused by remember { mutableStateOf(false) }
    var isGFocused by remember { mutableStateOf(false) }
    var isBFocused by remember { mutableStateOf(false) }
    var isSliderDragging by remember { mutableStateOf(false) }

    val initialNormalized = currentHex or 0xFF000000L
    var lastSentHex by remember { mutableStateOf(initialNormalized) }
    val inFlightSentHexes = remember { ArrayDeque<Long>() }

    var hexText by remember { mutableStateOf(AccentCatalog.formatHex(initialNormalized)) }
    var red by remember { mutableFloatStateOf(((initialNormalized shr 16) and 0xFF).toFloat()) }
    var green by remember { mutableFloatStateOf(((initialNormalized shr 8) and 0xFF).toFloat()) }
    var blue by remember { mutableFloatStateOf((initialNormalized and 0xFF).toFloat()) }
    var rText by remember { mutableStateOf(red.roundToInt().toString()) }
    var gText by remember { mutableStateOf(green.roundToInt().toString()) }
    var bText by remember { mutableStateOf(blue.roundToInt().toString()) }

    LaunchedEffect(currentHex) {
        val normalized = currentHex or 0xFF000000L
        if (isHexFocused || isRFocused || isGFocused || isBFocused || isSliderDragging) {
            return@LaunchedEffect
        }
        if (normalized == lastSentHex) {
            inFlightSentHexes.clear()
            return@LaunchedEffect
        }
        val inFlightIndex = inFlightSentHexes.indexOf(normalized)
        if (inFlightIndex >= 0) {
            repeat(inFlightIndex + 1) { inFlightSentHexes.removeFirst() }
            return@LaunchedEffect
        }
        // External change (e.g. preset swatch tapped): sync local state from currentHex
        lastSentHex = normalized
        inFlightSentHexes.clear()
        val newR = ((normalized shr 16) and 0xFF).toInt()
        val newG = ((normalized shr 8) and 0xFF).toInt()
        val newB = (normalized and 0xFF).toInt()
        red = newR.toFloat()
        green = newG.toFloat()
        blue = newB.toFloat()
        hexText = AccentCatalog.formatHex(normalized)
        rText = newR.toString()
        gText = newG.toString()
        bText = newB.toString()
    }

    fun emitLocalHex(composed: Long) {
        lastSentHex = composed
        if (inFlightSentHexes.lastOrNull() != composed) {
            inFlightSentHexes.addLast(composed)
            if (inFlightSentHexes.size > 64) {
                inFlightSentHexes.removeFirst()
            }
        }
        onApplyHex(composed)
    }

    fun composedLocalHex(r: Float = red, g: Float = green, b: Float = blue): Long {
        return 0xFF000000L or
            ((r.roundToInt().coerceIn(0, 255).toLong()) shl 16) or
            ((g.roundToInt().coerceIn(0, 255).toLong()) shl 8) or
            (b.roundToInt().coerceIn(0, 255).toLong())
    }

    fun syncFromRgb(r: Float, g: Float, b: Float) {
        val composed = composedLocalHex(r, g, b)
        if (!isHexFocused) {
            hexText = AccentCatalog.formatHex(composed)
        }
        emitLocalHex(composed)
    }

    fun handleChannelTextChange(
        raw: String,
        setText: (String) -> Unit,
        setChannel: (Float) -> Unit
    ) {
        val digits = raw.filter { it.isDigit() }.take(3)
        setText(digits)
        val parsed = digits.toIntOrNull() ?: return
        val clamped = parsed.coerceIn(0, 255)
        setChannel(clamped.toFloat())
        val composed = composedLocalHex()
        if (!isHexFocused) {
            hexText = AccentCatalog.formatHex(composed)
        }
        emitLocalHex(composed)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(composedLocalHex()))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
            OutlinedTextField(
                value = hexText,
                onValueChange = { raw ->
                    if (!isHexFocused) return@OutlinedTextField
                    val digits = raw.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
                        .uppercase()
                        .take(6)
                    val sanitized = "#$digits"
                    hexText = sanitized
                    if (digits.length == 6) {
                        AccentCatalog.parseHexOrNull(sanitized)?.let { parsed ->
                            val normalized = parsed or 0xFF000000L
                            val newR = ((normalized shr 16) and 0xFF).toInt()
                            val newG = ((normalized shr 8) and 0xFF).toInt()
                            val newB = (normalized and 0xFF).toInt()
                            red = newR.toFloat()
                            green = newG.toFloat()
                            blue = newB.toFloat()
                            if (!isRFocused) rText = newR.toString()
                            if (!isGFocused) gText = newG.toString()
                            if (!isBFocused) bText = newB.toString()
                            emitLocalHex(normalized)
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                label = { Text("HEX (#RRGGBB)") },
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { focusState ->
                        val wasFocused = isHexFocused
                        isHexFocused = focusState.isFocused
                        if (wasFocused && !focusState.isFocused) {
                            val parsed = AccentCatalog.parseHexOrNull(hexText)
                            if (parsed != null) {
                                val normalized = parsed or 0xFF000000L
                                hexText = AccentCatalog.formatHex(normalized)
                            } else {
                                hexText = AccentCatalog.formatHex(composedLocalHex())
                            }
                        }
                    }
            )
        }

        RgbChannelSlider(
            channel = "R",
            value = red,
            textValue = rText,
            isFocused = isRFocused,
            tint = Color(0xFFEF4444),
            onValueChange = {
                isSliderDragging = true
                red = it
                rText = it.roundToInt().coerceIn(0, 255).toString()
                syncFromRgb(red, green, blue)
            },
            onValueChangeFinished = { isSliderDragging = false },
            onTextChange = { raw ->
                handleChannelTextChange(raw, setText = { rText = it }, setChannel = { red = it })
            },
            onFocusChanged = { focused ->
                val wasFocused = isRFocused
                isRFocused = focused
                if (wasFocused && !focused) {
                    rText = red.roundToInt().coerceIn(0, 255).toString()
                }
            }
        )
        RgbChannelSlider(
            channel = "G",
            value = green,
            textValue = gText,
            isFocused = isGFocused,
            tint = Color(0xFF22C55E),
            onValueChange = {
                isSliderDragging = true
                green = it
                gText = it.roundToInt().coerceIn(0, 255).toString()
                syncFromRgb(red, green, blue)
            },
            onValueChangeFinished = { isSliderDragging = false },
            onTextChange = { raw ->
                handleChannelTextChange(raw, setText = { gText = it }, setChannel = { green = it })
            },
            onFocusChanged = { focused ->
                val wasFocused = isGFocused
                isGFocused = focused
                if (wasFocused && !focused) {
                    gText = green.roundToInt().coerceIn(0, 255).toString()
                }
            }
        )
        RgbChannelSlider(
            channel = "B",
            value = blue,
            textValue = bText,
            isFocused = isBFocused,
            tint = Color(0xFF3B82F6),
            onValueChange = {
                isSliderDragging = true
                blue = it
                bText = it.roundToInt().coerceIn(0, 255).toString()
                syncFromRgb(red, green, blue)
            },
            onValueChangeFinished = { isSliderDragging = false },
            onTextChange = { raw ->
                handleChannelTextChange(raw, setText = { bText = it }, setChannel = { blue = it })
            },
            onFocusChanged = { focused ->
                val wasFocused = isBFocused
                isBFocused = focused
                if (wasFocused && !focused) {
                    bText = blue.roundToInt().coerceIn(0, 255).toString()
                }
            }
        )
    }
}

@Composable
private fun RgbChannelSlider(
    channel: String,
    value: Float,
    textValue: String,
    isFocused: Boolean,
    tint: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    onTextChange: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = channel,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = tint,
            modifier = Modifier.width(16.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f)
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(
                1.dp,
                if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.width(56.dp)
        ) {
            BasicTextField(
                value = textValue,
                onValueChange = onTextChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.labelMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp)
                    .onFocusChanged { onFocusChanged(it.isFocused) }
            )
        }
    }
}

@Composable
private fun AppearanceSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun BackgroundThemeOptionCard(
    label: String,
    surfaceColor: Color,
    cardColor: Color,
    selected: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Larger two-tone surface + card preview swatch
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(surfaceColor)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .fillMaxWidth(0.76f)
                        .fillMaxHeight(0.72f)
                        .clip(RoundedCornerShape(5.dp))
                        .background(cardColor)
                        .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(5.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(3.dp)
                            .size(width = 10.dp, height = 3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun PlayerUiMiniPreview(
    seekbarStyle: PlayerSeekbarStyle,
    controlStyle: PlayerControlButtonStyle,
    thumbStyle: PlayerSeekbarThumbStyle = PlayerSeekbarThumbStyle.GLOWING_DOT
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF0A0B0F),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row with title and styled more button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Player Preview",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${seekbarStyle.label} • ${controlStyle.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // More button preview — always shows the standard vertical ⋮
                    Icon(
                        imageVector = OvsIcons.moreVert(),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Seekbar preview with thumb indicator
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                when (seekbarStyle) {
                    PlayerSeekbarStyle.MODERN_PILL -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accent)
                            )
                        }
                    }
                    PlayerSeekbarStyle.CLASSIC_LINE -> {
                        Box(modifier = Modifier.fillMaxWidth().height(12.dp), contentAlignment = Alignment.CenterStart) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(Color.White.copy(alpha = 0.28f))
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .height(3.dp)
                                    .background(accent)
                            )
                        }
                    }
                    PlayerSeekbarStyle.MINIMAL -> {
                        Box(modifier = Modifier.fillMaxWidth().height(12.dp), contentAlignment = Alignment.CenterStart) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(Color.White.copy(alpha = 0.25f))
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .height(2.dp)
                                    .background(accent)
                            )
                        }
                    }
                    PlayerSeekbarStyle.SEGMENTED -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.White.copy(alpha = 0.22f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .fillMaxHeight()
                                    .background(accent)
                            )
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                repeat(4) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.dp)
                                            .fillMaxHeight()
                                            .background(Color(0xFF0A0B0F))
                                    )
                                }
                            }
                        }
                    }
                    PlayerSeekbarStyle.CAPSULE_GLOW -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                .padding(2.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.8f), accent)))
                            )
                        }
                    }
                }

                // Thumb / scrubber indicator at 58%
                if (thumbStyle != PlayerSeekbarThumbStyle.NONE) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(16.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        when (thumbStyle) {
                            PlayerSeekbarThumbStyle.GLOWING_DOT -> {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                            }
                            PlayerSeekbarThumbStyle.RING_KNOB -> {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                        .border(2.dp, accent, CircleShape)
                                )
                            }
                            PlayerSeekbarThumbStyle.VERTICAL_BAR -> {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(Color.White)
                                )
                            }
                            PlayerSeekbarThumbStyle.DIAMOND -> {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .rotate(45f)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(accent)
                                        .border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(1.5.dp))
                                )
                            }
                            PlayerSeekbarThumbStyle.NONE -> Unit
                        }
                    }
                }
            }

            // Control buttons preview — distinct per style
            when (controlStyle) {
                PlayerControlButtonStyle.FILLED_ACCENT -> {
                    // Large solid circle Play (64dp equiv in preview) flanked by tinted Skip buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(OvsIcons.skipPrevious(), contentDescription = null, tint = accent.copy(alpha = 0.85f), modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(OvsIcons.play(), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(OvsIcons.skipNext(), contentDescription = null, tint = accent.copy(alpha = 0.85f), modifier = Modifier.size(14.dp))
                        }
                    }
                }
                PlayerControlButtonStyle.TRANSLUCENT_GLASS -> {
                    // Unified frosted glass pill grouping all three buttons
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(OvsIcons.skipPrevious(), contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                            Box(
                                modifier = Modifier
                                    .width(0.75.dp)
                                    .height(18.dp)
                                    .padding(horizontal = 8.dp)
                                    .background(Color.White.copy(alpha = 0.25f))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.18f))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.34f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(OvsIcons.play(), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .width(0.75.dp)
                                    .height(18.dp)
                                    .background(Color.White.copy(alpha = 0.25f))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(OvsIcons.skipNext(), contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                        }
                    }
                }
                PlayerControlButtonStyle.MINIMAL_ICON -> {
                    // Wide-spaced borderless icons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(OvsIcons.skipPrevious(), contentDescription = null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(28.dp))
                        Icon(OvsIcons.play(), contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.width(28.dp))
                        Icon(OvsIcons.skipNext(), contentDescription = null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(18.dp))
                    }
                }
                PlayerControlButtonStyle.OUTLINED_RING -> {
                    // Accent-ringed circles, slightly elevated center play
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.26f))
                                .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(OvsIcons.skipPrevious(), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.26f))
                                .border(1.5.dp, accent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(OvsIcons.play(), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.26f))
                                .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(OvsIcons.skipNext(), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceLivePreviewCard(
    designStyle: DesignStyle,
    appearance: AppearanceSettings
) {
    val badges = appearance.badges
    val thumbWidth = when (appearance.thumbnailSize) {
        ThumbnailSize.SMALL -> 80.dp
        ThumbnailSize.MEDIUM -> 98.dp
        ThumbnailSize.LARGE -> 114.dp
    }
    val glowModifier = if (designStyle.hasHeaderGlow) {
        Modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    MaterialTheme.colorScheme.surfaceContainer
                )
            )
        )
    } else {
        Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
    }

    Surface(
        shape = RoundedCornerShape(designStyle.cardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (designStyle.cardStyle == CardVisualStyle.NEON) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = glowModifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (appearance.showTopBarLogo) {
                        BrandLogo(size = 22.dp, cornerRadius = 6.dp)
                        Spacer(modifier = Modifier.width(7.dp))
                    }
                    if (appearance.showTopBarBrandName) {
                        BrandWordmark(
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            ovsColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = OvsIcons.search(),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${stringResource(R.string.appearance_live_preview)} • ${stringResource(appearance.designPreset.labelRes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val isTopNav = designStyle.navStyle == NavVisualStyle.TOP_TABS ||
                    designStyle.navStyle == NavVisualStyle.TOP_FILLED_PILL
            if (isTopNav) {
                Spacer(modifier = Modifier.height(6.dp))
                val isFilledTopPill = designStyle.navStyle == NavVisualStyle.TOP_FILLED_PILL
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isFilledTopPill) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Icon(OvsIcons.videos(), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(13.dp))
                                Text(
                                    text = stringResource(R.string.nav_videos),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Icon(OvsIcons.folders(), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                                Text(
                                    text = stringResource(R.string.nav_folders),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Icon(OvsIcons.audio(), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                                Text(
                                    text = stringResource(R.string.nav_audio),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(OvsIcons.videos(), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                            Text(
                                text = stringResource(R.string.nav_videos),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(OvsIcons.folders(), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                            Text(
                                text = stringResource(R.string.nav_folders),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(OvsIcons.audio(), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                            Text(
                                text = stringResource(R.string.nav_audio),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val itemSurfaceColor = cardSurfaceColorFor(designStyle)
            val itemBorder = cardBorderFor(designStyle)
            Surface(
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = itemSurfaceColor,
                border = itemBorder,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(designStyle.cardPadding.coerceAtMost(12.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(thumbWidth)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        if (badges.showResHdr) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.appearance_preview_badge_hdr),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (badges.showNew) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.appearance_preview_badge_new),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                        if (badges.showDuration) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(start = 4.dp, end = 4.dp, bottom = 5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.appearance_preview_badge_dur),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { 0.42f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .align(Alignment.BottomCenter),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.appearance_preview_sample_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        val meta = if (badges.showSize) {
                            stringResource(R.string.appearance_preview_sample_meta)
                        } else {
                            stringResource(R.string.appearance_preview_badge_hdr)
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!isTopNav) {
                Spacer(modifier = Modifier.height(8.dp))
                val isPill = designStyle.navStyle == NavVisualStyle.BOTTOM_PILL
                Surface(
                    shape = RoundedCornerShape(if (isPill) 999.dp else 8.dp),
                    color = if (isPill) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
                    border = if (isPill) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isPill) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Icon(OvsIcons.videos(), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                Text(
                                    text = stringResource(R.string.nav_videos),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Icon(OvsIcons.folders(), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                            Text(
                                text = stringResource(R.string.nav_folders),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Icon(OvsIcons.audio(), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                            Text(
                                text = stringResource(R.string.nav_audio),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesignPresetOptionCard(
    preset: DesignPreset,
    selected: Boolean,
    onClick: () -> Unit
) {
    val previewTokens = remember(preset) { designStyleFor(preset) }
    val title = stringResource(preset.labelRes)
    val cd = if (selected) {
        stringResource(R.string.cd_design_option_selected, title)
    } else {
        stringResource(R.string.cd_design_option, title)
    }

    Surface(
        shape = RoundedCornerShape(previewTokens.cardCornerRadius.coerceAtLeast(8.dp)),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = when {
                selected -> MaterialTheme.colorScheme.primary
                previewTokens.cardStyle == CardVisualStyle.NEON -> MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
                else -> MaterialTheme.colorScheme.outline
            }
        ),
        modifier = Modifier
            .width(156.dp)
            .heightIn(min = 128.dp)
            .clip(RoundedCornerShape(previewTokens.cardCornerRadius.coerceAtLeast(8.dp)))
            .semantics { contentDescription = cd }
            .clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(previewTokens.thumbnailCornerRadius.coerceAtLeast(4.dp)))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(6.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.65f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(previewTokens.chipCornerRadius))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(width = 24.dp, height = 16.dp)
                                .clip(RoundedCornerShape(previewTokens.thumbnailCornerRadius))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(previewTokens.cardCornerRadius))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                        )
                    }
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(preset.descriptionRes),
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppearanceSelectableChip(
    label: String,
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val designStyle = LocalDesignStyle.current
    Surface(
        shape = RoundedCornerShape(designStyle.chipCornerRadius),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(designStyle.chipCornerRadius))
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppearanceToggleRow(
    label: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun androidx.compose.ui.unit.Dp.coerceAtLeast(minValue: androidx.compose.ui.unit.Dp) =
    if (this < minValue) minValue else this