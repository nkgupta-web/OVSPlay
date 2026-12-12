package com.ovsplay.app.ui.screens.home

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ovsplay.app.core.preferences.BadgePreferences
import com.ovsplay.app.core.preferences.ResumePositionEntry
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.domain.VideoSeriesGroup
import com.ovsplay.app.domain.model.VideoItem
import com.ovsplay.app.ui.theme.CardVisualStyle
import com.ovsplay.app.ui.theme.LocalDesignStyle
import com.ovsplay.app.ui.theme.OvsIcons
import com.ovsplay.app.ui.theme.cardBorderFor
import com.ovsplay.app.ui.theme.cardSurfaceColorFor

@Composable
internal fun SeriesGroupCard(
    series: VideoSeriesGroup,
    thumbnailWidth: Dp = 124.dp,
    badges: BadgePreferences = BadgePreferences(),
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val designStyle = LocalDesignStyle.current
    val cover = series.coverVideo
    val totalSize = Formatter.formatShortFileSize(context, series.totalSizeBytes)
    val cardColor = cardSurfaceColorFor(designStyle)
    val cardBorder = cardBorderFor(designStyle)

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(designStyle.cardCornerRadius),
            color = cardColor,
            border = cardBorder
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(designStyle.cardPadding),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(thumbnailWidth)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(designStyle.thumbnailCornerRadius))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(cover.contentUri)
                            .crossfade(true)
                            .build(),
                        contentDescription = series.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "SERIES",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${series.episodes.size} Ep",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = series.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = series.badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (badges.showSize) {
                            Text(
                                text = totalSize,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        if (designStyle.cardStyle == CardVisualStyle.FLAT) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
internal fun SeriesDetailView(
    series: VideoSeriesGroup,
    watchedVideoUris: Set<String>,
    videoProgressByUri: Map<String, ResumePositionEntry>,
    thumbnailWidth: Dp = 124.dp,
    badges: BadgePreferences = BadgePreferences(),
    isSelectionMode: Boolean,
    selectedIds: Set<String>,
    onBack: () -> Unit,
    onToggleSelection: (String) -> Unit,
    onEnsureSelected: (String) -> Unit,
    onPlayEpisode: (VideoItem) -> Unit,
    onResumeNextEpisode: (VideoItem) -> Unit,
    onRename: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit,
    onHide: (MediaEntry) -> Unit,
    onShowInfo: (MediaEntry) -> Unit,
    onMoveToPrivate: (MediaEntry) -> Unit,
    onToggleWatched: (VideoItem, Boolean) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val designStyle = LocalDesignStyle.current
    val listState = rememberLazyListState()
    val validIds = rememberValidSeriesIds(series)
    val availableQualities = remember(series.seriesKey, series.episodes) {
        val rank = mapOf("4K" to 0, "1440p" to 1, "1080p" to 2, "720p" to 3, "480p" to 4, "360p" to 5)
        series.episodes
            .mapNotNull { extractEpisodeQualityTag(it.video) }
            .distinct()
            .sortedBy { rank[it] ?: 99 }
    }
    var selectedQuality by remember(series.seriesKey) { mutableStateOf<String?>(null) }
    val filteredEpisodes = remember(series.episodes, selectedQuality) {
        if (selectedQuality == null) {
            series.episodes
        } else {
            series.episodes.filter { extractEpisodeQualityTag(it.video) == selectedQuality }
        }
    }
    val nextEp = series.pickResumeEpisode(watchedVideoUris, videoProgressByUri)
    val nextEntry = videoProgressByUri[nextEp.video.contentUri.toString()]
    val nextEffectiveDur = nextEp.video.durationMs.takeIf { it > 0L } ?: (nextEntry?.durationMs ?: 0L)
    val hasInProgressNext = nextEntry != null &&
        nextEntry.positionMs > 0L &&
        nextEffectiveDur > 0L &&
        !UserPreferencesRepository.isResumeFinished(nextEntry.positionMs, nextEffectiveDur)
    val totalSize = Formatter.formatShortFileSize(context, series.totalSizeBytes)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = OvsIcons.back(),
                    contentDescription = "Back to Series",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${series.badgeText} • $totalSize",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (availableQualities.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = designStyle.screenPadding, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedQuality == null,
                    onClick = { selectedQuality = null },
                    label = { Text("All", style = MaterialTheme.typography.labelMedium) }
                )
                availableQualities.forEach { quality ->
                    FilterChip(
                        selected = selectedQuality == quality,
                        onClick = { selectedQuality = if (selectedQuality == quality) null else quality },
                        label = { Text(quality, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
        }

        if (!isSelectionMode) {
            Button(
                onClick = { onResumeNextEpisode(nextEp.video) },
                shape = RoundedCornerShape(designStyle.buttonCornerRadius),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = designStyle.screenPadding, vertical = 6.dp)
            ) {
                Icon(OvsIcons.play(), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (hasInProgressNext) {
                        "Resume ${nextEp.episodeLabel}"
                    } else {
                        "Resume Next Episode (${nextEp.episodeLabel})"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .dragToSelectRows(
                    listState = listState,
                    haptic = haptic,
                    keyToSelectionId = { key -> (key as? String)?.takeIf { it in validIds } },
                    onEnsureSelected = onEnsureSelected
                ),
            contentPadding = PaddingValues(designStyle.screenPadding),
            verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
        ) {
            items(filteredEpisodes, key = { it.video.id }) { ep ->
                val video = ep.video
                val entry = MediaEntry.Video(video)
                val uri = video.contentUri.toString()
                val isWatched = uri in watchedVideoUris
                val resumeEntry = videoProgressByUri[uri]
                val effectiveDur = video.durationMs.takeIf { it > 0L } ?: (resumeEntry?.durationMs ?: 0L)
                val progressFraction = if (!isWatched && resumeEntry != null && effectiveDur > 0L) {
                    (resumeEntry.positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val remainingMs = if (progressFraction > 0f && !UserPreferencesRepository.isResumeFinished(resumeEntry!!.positionMs, effectiveDur)) {
                    (effectiveDur - resumeEntry.positionMs).coerceAtLeast(0L)
                } else 0L

                val isSelected = entry.id in selectedIds
                VideoItemCard(
                    video = video,
                    displayTitleOverride = "${ep.episodeLabel} • ${ep.cleanEpisodeTitle}",
                    subtitleOverride = listOfNotNull(
                        video.folderName,
                        if (badges.showSize) Formatter.formatShortFileSize(context, video.sizeBytes) else null,
                        remainingMs.takeIf { it > 0L }?.let { "${formatRemainingShort(it)} left" }
                    ).joinToString(" • "),
                    thumbnailWidth = thumbnailWidth,
                    badges = badges,
                    isWatched = isWatched,
                    progressFraction = progressFraction,
                    isSelectionMode = isSelectionMode,
                    isSelected = isSelected,
                    onLongPress = { onToggleSelection(entry.id) },
                    onClick = {
                        if (isSelectionMode) onToggleSelection(entry.id) else onPlayEpisode(video)
                    },
                    onRename = { onRename(entry) },
                    onDelete = { onDelete(entry) },
                    onHide = { onHide(entry) },
                    onShowInfo = { onShowInfo(entry) },
                    onMoveToPrivate = { onMoveToPrivate(entry) },
                    onToggleWatched = { watched -> onToggleWatched(video, watched) }
                )
            }
        }
    }
}

@Composable
private fun rememberValidSeriesIds(series: VideoSeriesGroup): Set<String> =
    androidx.compose.runtime.remember(series) { series.episodes.mapTo(HashSet()) { it.video.id } }

private fun formatRemainingShort(remainingMs: Long): String {
    val totalMin = (remainingMs / 60_000L).coerceAtLeast(1L)
    val hours = totalMin / 60L
    val mins = totalMin % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

private fun extractEpisodeQualityTag(video: VideoItem): String? {
    formatResolutionTag(video.width, video.height)?.let { return it }
    val name = video.displayName.lowercase(java.util.Locale.US)
    return when {
        name.contains("2160p") || name.contains("4k") -> "4K"
        name.contains("1440p") -> "1440p"
        name.contains("1080p") -> "1080p"
        name.contains("720p") -> "720p"
        name.contains("480p") -> "480p"
        name.contains("360p") -> "360p"
        else -> null
    }
}
