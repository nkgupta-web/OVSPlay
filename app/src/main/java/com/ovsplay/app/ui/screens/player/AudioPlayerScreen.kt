package com.ovsplay.app.ui.screens.player

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ovsplay.app.core.preferences.AudioChannelMode
import com.ovsplay.app.core.preferences.SoundProfilePreset
import com.ovsplay.app.core.preferences.SoundSettings
import com.ovsplay.app.playback.engine.LrcLine
import com.ovsplay.app.playback.engine.LrcLyricsSupport
import com.ovsplay.app.playback.engine.PlaybackStatus
import com.ovsplay.app.playback.repository.RepeatMode
import com.ovsplay.app.playback.repository.SleepTimerOption
import com.ovsplay.app.ui.components.AudioArtworkBox
import com.ovsplay.app.ui.components.shareMediaUris
import com.ovsplay.app.ui.theme.LocalDesignStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val AUDIO_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioPlayerScreen(
    uiState: PlayerUiState,
    onPlayPauseClicked: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onScrubTo: (Long) -> Unit,
    onPreviousClicked: () -> Unit,
    onNextClicked: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onPitchCorrectionToggled: (Boolean) -> Unit = {},
    onToggleMute: () -> Unit,
    onSoftwareVolumeBoostChanged: (Int) -> Unit,
    onSleepTimerSelected: (SleepTimerOption) -> Unit,
    onCustomSleepTimerSelected: (Int) -> Unit,
    onBluetoothAutoSyncToggled: (Boolean) -> Unit,
    onBluetoothDelayChanged: (Long) -> Unit,
    onSoundProfileSelected: (SoundProfilePreset) -> Unit,
    onAudioChannelModeSelected: (AudioChannelMode) -> Unit,
    onSoundEqualizerBandChanged: (Int, Float) -> Unit,
    onSoundPreampChanged: (Float) -> Unit,
    onResetSoundSettings: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onToggleFavorite: () -> Unit = {},
    onRemoveQueueIndex: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onClearUpcomingQueue: () -> Unit = {},
    onSaveQueueAsPlaylist: (String) -> Unit = {},
    onBackgroundPlayToggled: (Boolean) -> Unit = {},
    onMinimize: () -> Unit
) {
    val context = LocalContext.current
    val media = uiState.media
    val engineState = uiState.engineState
    val isPlaying = engineState.status == PlaybackStatus.PLAYING

    var showQueueSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showSpeedStrip by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    var saveQueueName by remember { mutableStateOf("Now Playing Queue") }
    var lrcLines by remember(media?.uri) { mutableStateOf<List<LrcLine>>(emptyList()) }
    var plainEmbeddedLyrics by remember(media?.uri) { mutableStateOf<String?>(null) }
    var lrcOffsetMs by remember(media?.uri) { mutableLongStateOf(0L) }
    val lrcPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
            }.getOrNull().orEmpty()
            val parsed = LrcLyricsSupport.parseLrc(raw)
            if (parsed.isNotEmpty()) {
                lrcLines = parsed
                plainEmbeddedLyrics = null
            } else if (raw.isNotBlank()) {
                lrcLines = emptyList()
                plainEmbeddedLyrics = raw.trim()
            }
        }
    }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var customTimerMinutes by remember(uiState.sleepTimerState.customMinutes) {
        mutableIntStateOf(uiState.sleepTimerState.customMinutes)
    }

    BackHandler {
        when {
            showSaveQueueDialog -> showSaveQueueDialog = false
            showLyricsSheet -> showLyricsSheet = false
            showSpeedStrip -> showSpeedStrip = false
            showQueueSheet -> showQueueSheet = false
            showMoreSheet -> showMoreSheet = false
            else -> onMinimize()
        }
    }

    val durationMs = engineState.durationMs.takeIf { it > 0L } ?: (media?.durationMs ?: 0L)
    val safeDuration = durationMs.coerceAtLeast(1L)
    val sliderFraction = if (isScrubbing) {
        scrubValue
    } else {
        (engineState.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }
    val displayedPositionMs = if (isScrubbing) {
        (scrubValue * safeDuration).toLong()
    } else {
        engineState.positionMs
    }

    val designStyle = LocalDesignStyle.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Clean Top Bar: Minimize (v), "Now Playing", More (:)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onMinimize) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Minimize audio player",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(30.dp)
                )
            }

            Text(
                text = "Now Playing",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground
            )

            IconButton(onClick = { showMoreSheet = true }) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Audio options",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            uiState.sleepTimerState.remainingMs?.let { rem ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "Sleep in ${formatAudioTime(rem)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            uiState.bluetoothSyncBannerMs?.let { btDelay ->
                Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BluetoothAudio,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "BT Sync ${if (btDelay >= 0) "+${btDelay}ms" else "${btDelay}ms"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(0.55f))

        // Large rounded embedded album art or waveform fallback
        Surface(
            modifier = Modifier.size(228.dp),
            shape = RoundedCornerShape(designStyle.cardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = if (isPlaying) 0.45f else 0.18f)
            )
        ) {
            AudioArtworkBox(
                uri = media?.uri,
                directFilePath = media?.directFilePath,
                contentDescription = media?.title,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = designStyle.cardCornerRadius,
                fallbackIconSize = 96.dp
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Crisp title (with marquee), artist/folder subtitle, Favorite + Share actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    media?.uri?.let { uri ->
                        shareMediaUris(
                            context = context,
                            uris = listOf(uri),
                            mimeType = media.mimeType ?: "audio/*",
                            chooserTitle = "Share track"
                        )
                    }
                },
                enabled = media != null && !media.isPrivate
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = "Share track",
                    tint = if (media != null && !media.isPrivate) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    }
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = media?.title ?: "No Audio Selected",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
                Spacer(modifier = Modifier.height(4.dp))
                val sub = listOfNotNull(media?.artist, media?.sourceInfo?.bucketDisplayName).joinToString(" • ")
                Text(
                    text = sub.ifBlank { media?.sourceInfo?.displayLocation ?: "Local Audio" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            IconButton(
                onClick = onToggleFavorite,
                enabled = media != null && !media.isPrivate
            ) {
                Icon(
                    imageVector = if (uiState.isAudioFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (uiState.isAudioFavorite) "Remove from Favorites" else "Add to Favorites",
                    tint = if (uiState.isAudioFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.weight(0.45f))

        // Smooth Seekbar + Elapsed / Remaining (-mm:ss) Timestamps
        Slider(
            value = sliderFraction,
            enabled = durationMs > 0L && engineState.isSeekable,
            onValueChange = { fraction ->
                if (!isScrubbing) isScrubbing = true
                scrubValue = fraction
                if (uiState.liveScrubEnabled) {
                    onScrubTo((fraction * safeDuration).toLong())
                }
            },
            onValueChangeFinished = {
                val target = (scrubValue * safeDuration).toLong()
                isScrubbing = false
                onSeekTo(target)
            },
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outline
            )
        )
        val remainingTrackMs = (durationMs - displayedPositionMs).coerceAtLeast(0L)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatAudioTime(displayedPositionMs),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = if (durationMs > 0L) "-${formatAudioTime(remainingTrackMs)}" else "0:00",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Primary Transport Row: Shuffle, Previous, large Play/Pause, Next, Repeat (Off/All/One)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(onClick = onToggleShuffle) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (uiState.shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(
                onClick = onPreviousClicked,
                enabled = uiState.hasPrevious,
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous track",
                    tint = if (uiState.hasPrevious) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(36.dp)
                )
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPlayPauseClicked)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            IconButton(
                onClick = onNextClicked,
                enabled = uiState.hasNext,
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next track",
                    tint = if (uiState.hasNext) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(36.dp)
                )
            }

            IconButton(onClick = onCycleRepeatMode) {
                Icon(
                    imageVector = if (uiState.repeatMode == RepeatMode.ONE) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    },
                    contentDescription = "Repeat mode",
                    tint = if (uiState.repeatMode != RepeatMode.OFF) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        if (showSpeedStrip) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(designStyle.cardCornerRadius), color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AUDIO_SPEED_OPTIONS.forEach { spd ->
                        val selected = abs(engineState.speed - spd) < 0.01f
                        Surface(
                            shape = RoundedCornerShape(designStyle.chipCornerRadius),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(designStyle.chipCornerRadius))
                                .clickable {
                                    onSpeedSelected(spd)
                                    showSpeedStrip = false
                                }
                        ) {
                            Text(
                                text = formatAudioSpeed(spd),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Bottom Utility Pills: Speed, Mute, EQ, Lyrics, Queue
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AudioUtilityPill(
                icon = Icons.Rounded.Speed,
                label = formatAudioSpeed(engineState.speed),
                active = abs(engineState.speed - 1.0f) > 0.01f,
                onClick = { showSpeedStrip = true },
                modifier = Modifier.weight(1f)
            )
            AudioUtilityPill(
                icon = if (engineState.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                label = if (engineState.isMuted) "Muted" else "Mute",
                active = engineState.isMuted,
                onClick = onToggleMute,
                modifier = Modifier.weight(1f)
            )
            AudioUtilityPill(
                icon = Icons.Rounded.GraphicEq,
                label = "EQ",
                active = !uiState.soundSettings.isEqDefault,
                onClick = { showMoreSheet = true },
                modifier = Modifier.weight(1f)
            )
            AudioUtilityPill(
                icon = Icons.Rounded.Lyrics,
                label = "Lyrics",
                active = lrcLines.isNotEmpty() || !plainEmbeddedLyrics.isNullOrBlank(),
                onClick = { showLyricsSheet = true },
                modifier = Modifier.weight(1f)
            )
            AudioUtilityPill(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = "Queue",
                active = false,
                onClick = { showQueueSheet = true },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
    }

    if (showQueueSheet && media != null) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = designStyle.sheetCornerRadius, topEnd = designStyle.sheetCornerRadius),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Up Next (${media.queueList.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { showSaveQueueDialog = true }) {
                            Text("Save", color = MaterialTheme.colorScheme.primary)
                        }
                        if (media.queueList.size > 1) {
                            TextButton(onClick = onClearUpcomingQueue) {
                                Text("Clear", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = { showQueueSheet = false }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    itemsIndexed(media.queueList, key = { idx, item -> "${idx}_${item.id}" }) { index, qItem ->
                        val isCurrent = index == media.queueIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPlayQueueIndex(index)
                                    showQueueSheet = false
                                }
                                .background(
                                    if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    else Color.Transparent
                                )
                                .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(26.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = qItem.title,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOfNotNull(qItem.artist, formatAudioTime(qItem.durationMs)).joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (index > 0) {
                                IconButton(
                                    onClick = { onMoveQueueItem(index, index - 1) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "Move up",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (index < media.queueList.lastIndex) {
                                IconButton(
                                    onClick = { onMoveQueueItem(index, index + 1) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDownward,
                                        contentDescription = "Move down",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (media.queueList.size > 1) {
                                IconButton(
                                    onClick = { onRemoveQueueIndex(index) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove from queue",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMoreSheet && media != null) {
        ModalBottomSheet(
            onDismissRequest = { showMoreSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = designStyle.sheetCornerRadius, topEnd = designStyle.sheetCornerRadius),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Sleep Timer, 5-Band EQ & Info",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = { showMoreSheet = false }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                val boost = engineState.softwareVolumePercent
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Volume Boost", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (engineState.isMuted) "Muted" else if (boost > 100) "$boost% Boost" else "$boost%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(enabled = boost != 100 || engineState.isMuted, onClick = { onSoftwareVolumeBoostChanged(100) }) {
                            Text("Reset")
                        }
                    }
                }
                Slider(
                    value = boost.coerceIn(0, 200).toFloat(),
                    onValueChange = { onSoftwareVolumeBoostChanged(it.roundToInt()) },
                    valueRange = 0f..200f
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                val sound = uiState.soundSettings
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("5-Band Equalizer", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    OutlinedButton(onClick = onResetSoundSettings) { Text("Reset Sound") }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AudioChannelMode.entries.forEach { ch ->
                        val selected = sound.channelMode == ch
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onAudioChannelModeSelected(ch) }
                        ) {
                            Text(
                                text = ch.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        SoundProfilePreset.ORIGINAL,
                        SoundProfilePreset.BASS_BOOST,
                        SoundProfilePreset.POP,
                        SoundProfilePreset.ROCK,
                        SoundProfilePreset.CLEAR_VOICE,
                        SoundProfilePreset.CLASSICAL,
                        SoundProfilePreset.CUSTOM
                    ).forEach { profile ->
                        FilterChip(
                            selected = sound.profile == profile,
                            onClick = { onSoundProfileSelected(profile) },
                            label = { Text(profile.label) }
                        )
                    }
                }

                EqBandSliderRow("Preamp", sound.preampDb, onSoundPreampChanged)
                SoundSettings.BAND_LABELS.forEachIndexed { idx, bandLabel ->
                    EqBandSliderRow(
                        label = bandLabel,
                        dbValue = sound.bandsDb.getOrElse(idx) { 0f },
                        onValueChange = { onSoundEqualizerBandChanged(idx, it) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Bluetooth Lip-Sync", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = if (uiState.bluetoothAutoSyncEnabled) "Offset: ${uiState.bluetoothAudioDelayMs}ms" else "Disabled",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = uiState.bluetoothAutoSyncEnabled, onCheckedChange = onBluetoothAutoSyncToggled)
                }
                Slider(
                    value = uiState.bluetoothAudioDelayMs.toFloat(),
                    onValueChange = { onBluetoothDelayChanged((it / 10f).roundToInt() * 10L) },
                    valueRange = -500f..500f
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Sleep Timer", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    uiState.sleepTimerState.remainingMs?.let { rem ->
                        Text(
                            text = "Sleep in ${formatAudioTime(rem)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        SleepTimerOption.OFF to "Off",
                        SleepTimerOption.MIN_15 to "15m",
                        SleepTimerOption.MIN_30 to "30m",
                        SleepTimerOption.MIN_45 to "45m",
                        SleepTimerOption.MIN_60 to "60m",
                        SleepTimerOption.END_OF_MEDIA to "End"
                    ).forEach { (opt, label) ->
                        FilterChip(
                            selected = uiState.sleepTimerState.option == opt,
                            onClick = { onSleepTimerSelected(opt) },
                            label = { Text(label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Custom: ${customTimerMinutes}m",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(86.dp)
                    )
                    Slider(
                        value = customTimerMinutes.toFloat(),
                        onValueChange = { customTimerMinutes = it.roundToInt().coerceIn(1, 180) },
                        valueRange = 1f..180f,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { onCustomSleepTimerSelected(customTimerMinutes) }) { Text("Set") }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Background Play", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = if (uiState.backgroundPlayEnabled) "Keep playing off-screen" else "Pause when leaving app",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = uiState.backgroundPlayEnabled, onCheckedChange = onBackgroundPlayToggled)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Text("Track Info", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text("File: ${media.displayName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = "Size: ${Formatter.formatFileSize(context, media.sizeBytes)} • Codec: ${engineState.audioCodec ?: "Audio"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Location: ${media.sourceInfo.displayLocation}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }

    if (showSpeedStrip) {
        ModalBottomSheet(
            onDismissRequest = { showSpeedStrip = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = designStyle.sheetCornerRadius, topEnd = designStyle.sheetCornerRadius),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Playback Speed (${formatAudioSpeed(engineState.speed)})", style = MaterialTheme.typography.titleLarge)
                    TextButton(enabled = abs(engineState.speed - 1.0f) > 0.01f, onClick = { onSpeedSelected(1.0f) }) {
                        Text("Reset (1.0x)")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { onSpeedSelected(LrcLyricsSupport.clampSpeed(engineState.speed - 0.05f)) }) {
                        Text("-0.05x")
                    }
                    Slider(
                        value = engineState.speed.coerceIn(0.25f, 4.0f),
                        onValueChange = { onSpeedSelected(LrcLyricsSupport.clampSpeed((it * 20f).roundToInt() / 20f)) },
                        valueRange = 0.25f..4.0f,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = { onSpeedSelected(LrcLyricsSupport.clampSpeed(engineState.speed + 0.05f)) }) {
                        Text("+0.05x")
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f).forEach { spd ->
                        FilterChip(
                            selected = abs(engineState.speed - spd) < 0.02f,
                            onClick = { onSpeedSelected(spd) },
                            label = { Text(formatAudioSpeed(spd)) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Pitch Correction", style = MaterialTheme.typography.titleSmall)
                        Text("Keep natural vocal pitch at faster/slower speeds", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = engineState.pitchCorrectionEnabled,
                        onCheckedChange = onPitchCorrectionToggled
                    )
                }
            }
        }
    }

    if (showLyricsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLyricsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = designStyle.sheetCornerRadius, topEnd = designStyle.sheetCornerRadius),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            val activeIdx = LrcLyricsSupport.findActiveLineIndex(lrcLines, engineState.positionMs, lrcOffsetMs)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Lyrics", style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(onClick = { runCatching { lrcPickerLauncher.launch(arrayOf("*/*")) } }) {
                        Text("Load .lrc")
                    }
                }
                if (lrcLines.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sync: ${if (lrcOffsetMs >= 0) "+${lrcOffsetMs / 1000.0}s" else "${lrcOffsetMs / 1000.0}s"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { lrcOffsetMs -= 500L }) { Text("-0.5s") }
                            TextButton(enabled = lrcOffsetMs != 0L, onClick = { lrcOffsetMs = 0L }) { Text("0s") }
                            OutlinedButton(onClick = { lrcOffsetMs += 500L }) { Text("+0.5s") }
                        }
                    }
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        itemsIndexed(lrcLines) { idx, line ->
                            val isActive = idx == activeIdx
                            Text(
                                text = line.text,
                                style = if (isActive) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyMedium,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSeekTo((line.timestampMs - lrcOffsetMs).coerceAtLeast(0L)) }
                                    .padding(vertical = 6.dp)
                            )
                        }
                    }
                } else if (!plainEmbeddedLyrics.isNullOrBlank()) {
                    Text(
                        text = plainEmbeddedLyrics.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.verticalScroll(rememberScrollState()).heightIn(max = 320.dp)
                    )
                } else {
                    Text(
                        text = "No embedded lyrics found. Tap \"Load .lrc\" to open a local synced lyrics file.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                }
            }
        }
    }

    if (showSaveQueueDialog) {
        AlertDialog(
            onDismissRequest = { showSaveQueueDialog = false },
            title = { Text("Save Queue as Playlist") },
            text = {
                OutlinedTextField(
                    value = saveQueueName,
                    onValueChange = { saveQueueName = it },
                    label = { Text("Playlist name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveQueueAsPlaylist(saveQueueName)
                        showSaveQueueDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveQueueDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AudioUtilityPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val designStyle = LocalDesignStyle.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(designStyle.chipCornerRadius))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(designStyle.chipCornerRadius),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = if (active) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun EqBandSliderRow(
    label: String,
    dbValue: Float,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp)
        )
        Slider(
            value = dbValue.coerceIn(-12f, 12f),
            onValueChange = onValueChange,
            valueRange = -12f..12f,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = String.format(Locale.US, "%+.0fdB", dbValue),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp)
        )
    }
}

private fun formatAudioSpeed(speed: Float): String {
    return if ((speed * 100f).roundToInt() % 10 == 0) {
        String.format(Locale.US, "%.1fx", speed)
    } else {
        String.format(Locale.US, "%.2fx", speed)
    }
}

private fun formatAudioTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
