package com.ovsplay.app.ui.screens.settings

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ovsplay.app.R
import com.ovsplay.app.core.branding.BrandConfig
import com.ovsplay.app.core.preferences.AppearanceSettings
import com.ovsplay.app.core.preferences.BadgePreferences
import com.ovsplay.app.ui.components.BrandLogo
import com.ovsplay.app.ui.screens.home.HomeTab
import com.ovsplay.app.ui.theme.AccentOption
import com.ovsplay.app.ui.theme.BackgroundTheme
import com.ovsplay.app.ui.theme.CardVisualStyle
import com.ovsplay.app.ui.theme.ContrastUtils
import com.ovsplay.app.ui.theme.DesignPreset
import com.ovsplay.app.ui.theme.DesignStyle
import com.ovsplay.app.ui.theme.LayoutPreset
import com.ovsplay.app.ui.theme.LocalDesignStyle
import com.ovsplay.app.ui.theme.NavVisualStyle
import com.ovsplay.app.ui.theme.ThumbnailSize
import com.ovsplay.app.ui.theme.designStyleFor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    appearance: AppearanceSettings,
    onDesignSelected: (DesignPreset) -> Unit,
    onAccentSelected: (AccentOption) -> Unit,
    onBackgroundSelected: (BackgroundTheme) -> Unit,
    onTabLayoutSelected: (HomeTab, LayoutPreset) -> Unit,
    onThumbnailSizeSelected: (ThumbnailSize) -> Unit,
    onBadgesChanged: (BadgePreferences) -> Unit,
    onResetToDefault: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val designStyle = LocalDesignStyle.current
    var activeLayoutTab by remember { mutableStateOf(HomeTab.VIDEOS) }

    val availableBackgrounds = remember {
        BackgroundTheme.entries.filter { bg ->
            bg != BackgroundTheme.MATERIAL_YOU || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        }
    }

    val currentTabLayout = when (activeLayoutTab) {
        HomeTab.FOLDERS -> appearance.foldersLayout
        HomeTab.AUDIO -> appearance.audioLayout
        else -> appearance.videosLayout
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
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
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

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Live Instant Preview Card
            AppearanceLivePreviewCard(
                designStyle = designStyle,
                appearance = appearance,
                activeTabLayout = currentTabLayout
            )

            // 1. DESIGN SECTION
            AppearanceSectionHeader(title = stringResource(R.string.appearance_section_design))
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

            // 2. COLOURS SECTION
            AppearanceSectionHeader(title = stringResource(R.string.appearance_section_colours))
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
                    Text(
                        text = stringResource(R.string.appearance_accent_label),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AccentOption.entries.forEach { accent ->
                            val selected = appearance.accentOption == accent
                            val label = stringResource(accent.labelRes)
                            val cd = if (selected) {
                                stringResource(R.string.cd_accent_swatch_selected, label)
                            } else {
                                stringResource(R.string.cd_accent_swatch, label)
                            }
                            val swatchColor = Color(accent.colorHex)
                            val checkInk = ContrastUtils.pickReadableOnColor(swatchColor)
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .semantics { contentDescription = cd }
                                    .clickable(role = Role.RadioButton) { onAccentSelected(accent) }
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = checkInk,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Text(
                        text = stringResource(R.string.appearance_background_label),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableBackgrounds.forEach { bg ->
                            val selected = appearance.backgroundTheme == bg
                            val label = stringResource(bg.labelRes)
                            val cd = if (selected) {
                                stringResource(R.string.cd_background_option_selected, label)
                            } else {
                                stringResource(R.string.cd_background_option, label)
                            }
                            AppearanceSelectableChip(
                                label = label,
                                selected = selected,
                                contentDescription = cd,
                                onClick = { onBackgroundSelected(bg) }
                            )
                        }
                    }
                }
            }

            // 3. LAYOUT SECTION
            AppearanceSectionHeader(title = stringResource(R.string.appearance_section_layout))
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
                    Text(
                        text = stringResource(R.string.appearance_layout_tab_label),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            HomeTab.VIDEOS to stringResource(R.string.nav_videos),
                            HomeTab.FOLDERS to stringResource(R.string.nav_folders),
                            HomeTab.AUDIO to stringResource(R.string.nav_audio)
                        ).forEach { (tab, label) ->
                            val selected = activeLayoutTab == tab
                            AppearanceSelectableChip(
                                label = label,
                                selected = selected,
                                contentDescription = label,
                                onClick = { activeLayoutTab = tab },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LayoutPreset.entries.forEach { layout ->
                            val selected = currentTabLayout == layout
                            val label = stringResource(layout.labelRes)
                            val cd = if (selected) {
                                stringResource(R.string.cd_layout_option_selected, label)
                            } else {
                                stringResource(R.string.cd_layout_option, label)
                            }
                            AppearanceSelectableChip(
                                label = label,
                                selected = selected,
                                contentDescription = cd,
                                onClick = { onTabLayoutSelected(activeLayoutTab, layout) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Text(
                        text = stringResource(R.string.appearance_thumb_size_label),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ThumbnailSize.entries.forEach { size ->
                            val selected = appearance.thumbnailSize == size
                            val label = stringResource(size.labelRes)
                            val cd = if (selected) {
                                stringResource(R.string.cd_thumb_size_selected, label)
                            } else {
                                stringResource(R.string.cd_thumb_size_option, label)
                            }
                            AppearanceSelectableChip(
                                label = label,
                                selected = selected,
                                contentDescription = cd,
                                onClick = { onThumbnailSizeSelected(size) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Text(
                        text = stringResource(R.string.appearance_badges_label),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val badges = appearance.badges
                    BadgeToggleRow(
                        label = stringResource(R.string.appearance_badge_res_hdr),
                        checked = badges.showResHdr,
                        onCheckedChange = { onBadgesChanged(badges.copy(showResHdr = it)) }
                    )
                    BadgeToggleRow(
                        label = stringResource(R.string.appearance_badge_duration),
                        checked = badges.showDuration,
                        onCheckedChange = { onBadgesChanged(badges.copy(showDuration = it)) }
                    )
                    BadgeToggleRow(
                        label = stringResource(R.string.appearance_badge_new),
                        checked = badges.showNew,
                        onCheckedChange = { onBadgesChanged(badges.copy(showNew = it)) }
                    )
                    BadgeToggleRow(
                        label = stringResource(R.string.appearance_badge_size),
                        checked = badges.showSize,
                        onCheckedChange = { onBadgesChanged(badges.copy(showSize = it)) }
                    )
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
private fun AppearanceSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun AppearanceLivePreviewCard(
    designStyle: DesignStyle,
    appearance: AppearanceSettings,
    activeTabLayout: LayoutPreset
) {
    val badges = appearance.badges
    val thumbWidth = when (appearance.thumbnailSize) {
        ThumbnailSize.SMALL -> 84.dp
        ThumbnailSize.MEDIUM -> 108.dp
        ThumbnailSize.LARGE -> 128.dp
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
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = glowModifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandLogo(size = 24.dp, cornerRadius = 7.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = BrandConfig.APP_NAME,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "${stringResource(R.string.appearance_live_preview)} • ${stringResource(activeTabLayout.labelRes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (designStyle.navStyle == NavVisualStyle.TOP_TABS) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.nav_videos),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.nav_folders),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.nav_audio),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Sample Filter Chips
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(designStyle.chipCornerRadius),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = stringResource(R.string.appearance_preview_chip_all),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(designStyle.chipCornerRadius),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = stringResource(R.string.appearance_preview_chip_continue),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Sample Media Item reflecting CardStyle, Radii, ThumbnailSize & Badges
            val itemSurfaceColor = when (designStyle.cardStyle) {
                CardVisualStyle.FILLED -> MaterialTheme.colorScheme.surfaceContainerHigh
                CardVisualStyle.OUTLINED -> MaterialTheme.colorScheme.surface
                CardVisualStyle.FLAT -> Color.Transparent
            }
            val itemBorder = when (designStyle.cardStyle) {
                CardVisualStyle.OUTLINED -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                else -> null
            }
            Surface(
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = itemSurfaceColor,
                border = itemBorder,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(designStyle.cardPadding),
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
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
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
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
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
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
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
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val meta = if (badges.showSize) {
                            stringResource(R.string.appearance_preview_sample_meta)
                        } else {
                            stringResource(R.string.appearance_preview_badge_hdr)
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (designStyle.navStyle != NavVisualStyle.TOP_TABS) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    val isPill = designStyle.navStyle == NavVisualStyle.BOTTOM_PILL
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isPill) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                    ) {
                        Text(
                            text = stringResource(R.string.nav_videos),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isPill) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.nav_folders),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                    Text(
                        text = stringResource(R.string.nav_audio),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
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
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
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
            // Mini schematic preview of the DesignPreset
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
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(designStyle.chipCornerRadius))
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun BadgeToggleRow(
    label: String,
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
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun androidx.compose.ui.unit.Dp.coerceAtLeast(minValue: androidx.compose.ui.unit.Dp) =
    if (this < minValue) minValue else this
