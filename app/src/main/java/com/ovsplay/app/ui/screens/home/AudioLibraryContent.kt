package com.ovsplay.app.ui.screens.home

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.platform.LocalConfiguration
import com.ovsplay.app.core.preferences.BadgePreferences
import com.ovsplay.app.ui.theme.LayoutPreset
import com.ovsplay.app.ui.theme.ThumbnailSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ovsplay.app.core.preferences.UserPlaylist
import com.ovsplay.app.domain.model.AudioItem
import com.ovsplay.app.domain.model.DuplicateConfidence
import com.ovsplay.app.domain.model.FolderGroup
import com.ovsplay.app.playback.model.PlaybackMedia
import com.ovsplay.app.ui.components.AudioArtworkBox
import com.ovsplay.app.ui.components.formatAudioFormatPill
import com.ovsplay.app.ui.components.setAudioAsRingtone
import com.ovsplay.app.ui.components.shareMediaUris
import com.ovsplay.app.ui.theme.CardVisualStyle
import com.ovsplay.app.ui.theme.LocalDesignStyle
import com.ovsplay.app.ui.theme.LocalSemanticColors
import com.ovsplay.app.ui.theme.OvsIcons
import com.ovsplay.app.ui.theme.cardBorderFor
import com.ovsplay.app.ui.theme.cardSurfaceColorFor
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
private fun AudioCollectionDetailView(
    title: String,
    subtitle: String,
    tracks: List<AudioItem>,
    onBack: () -> Unit,
    favoriteUris: Set<String>,
    isSelectionMode: Boolean,
    selectedIds: Set<String>,
    layoutPreset: LayoutPreset,
    thumbnailSize: ThumbnailSize,
    badges: BadgePreferences,
    onToggleSelection: (String) -> Unit,
    onEnsureSelected: (String) -> Unit,
    onPlayMedia: (PlaybackMedia) -> Unit,
    onToggleFavorite: (AudioItem) -> Unit,
    onPlayNext: (AudioItem) -> Unit,
    onAddToQueue: (AudioItem) -> Unit,
    onAddToPlaylist: (MediaEntry) -> Unit,
    onRename: (MediaEntry) -> Unit,
    onLockToPrivate: (MediaEntry) -> Unit,
    onHide: (MediaEntry) -> Unit,
    onShowInfo: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit
) {
    val context = LocalContext.current
    AudioCollectionHeader(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        canPlay = tracks.isNotEmpty(),
        onPlayAll = {
            PlaybackMedia.fromAudios(tracks, tracks.first().id)?.let(onPlayMedia)
        },
        onShuffleAll = {
            val shuffled = tracks.shuffled()
            PlaybackMedia.fromAudios(shuffled, shuffled.first().id)?.let(onPlayMedia)
        }
    )
    AudioTrackList(
        tracks = tracks,
        favoriteUris = favoriteUris,
        isSelectionMode = isSelectionMode,
        selectedIds = selectedIds,
        showAlphabetIndex = tracks.size >= 12,
        layoutPreset = layoutPreset,
        thumbnailSize = thumbnailSize,
        badges = badges,
        onToggleSelection = onToggleSelection,
        onEnsureSelected = onEnsureSelected,
        onPlayTrack = { track ->
            PlaybackMedia.fromAudios(tracks, track.id)?.let(onPlayMedia)
        },
        onToggleFavorite = onToggleFavorite,
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onAddToPlaylist = onAddToPlaylist,
        onShare = { audio ->
            shareMediaUris(
                context = context,
                uris = listOf(audio.contentUri),
                mimeType = audio.mimeType ?: "audio/*",
                chooserTitle = "Share ${audio.title}"
            )
        },
        onRename = onRename,
        onSetRingtone = { audio -> setAudioAsRingtone(context, audio) },
        onLockToPrivate = onLockToPrivate,
        onHide = onHide,
        onShowInfo = onShowInfo,
        onDelete = onDelete
    )
}

@Composable
private fun AudioCollectionGroupList(
    groups: List<AudioCollectionGroup>,
    onGroupClick: (AudioCollectionGroup) -> Unit
) {
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(designStyle.screenPadding),
        verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
    ) {
        items(groups, key = { it.key }) { group ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .clickable { onGroupClick(group) },
                shape = cardShape,
                color = cardSurfaceColorFor(designStyle, isSelected = false),
                border = cardBorderFor(designStyle, isSelected = false)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = OvsIcons.audioFile(),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = group.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            group.subtitle,
                            "${group.audios.size} song${if (group.audios.size == 1) "" else "s"}"
                        ).joinToString(" • ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AudioLibraryTabContent(
    uiState: HomeUiState,
    isSelectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
    onEnsureSelected: (String) -> Unit,
    onAudioSubTabSelected: (AudioSubTab) -> Unit,
    onAudioFolderClicked: (String) -> Unit,
    onBackFromAudioFolder: () -> Unit,
    onAudioAlbumClicked: (String) -> Unit = {},
    onBackFromAudioAlbum: () -> Unit = {},
    onAudioArtistClicked: (String) -> Unit = {},
    onBackFromAudioArtist: () -> Unit = {},
    onPlaylistClicked: (String) -> Unit,
    onBackFromPlaylist: () -> Unit,
    onPlayMedia: (PlaybackMedia) -> Unit,
    onPlayNext: (AudioItem) -> Unit,
    onAddToQueue: (AudioItem) -> Unit,
    onAddToPlaylist: (MediaEntry) -> Unit,
    onToggleFavorite: (AudioItem) -> Unit,
    onRename: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit,
    onHide: (MediaEntry) -> Unit,
    onShowInfo: (MediaEntry) -> Unit,
    onLockToPrivate: (MediaEntry) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveFromPlaylist: (String, String) -> Unit,
    onMovePlaylistTrack: (String, Int, Int) -> Unit,
    onRequestMediaPermissions: () -> Unit,
    onPickSafFolder: () -> Unit,
    onToggleHideShortAudioClips: (Boolean) -> Unit = {},
    onToggleExcludedAudioFolder: (String) -> Unit = {},
    onExportPlaylists: () -> Unit = {},
    onImportPlaylists: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var renamePlaylistTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    var showAudioFilterMenu by remember { mutableStateOf(false) }
    var showExcludedFoldersDialog by remember { mutableStateOf(false) }

    if (!uiState.permissionStatus.canReadAudio && uiState.audios.isEmpty()) {
        AudioEmptyState(
            title = "Audio access not granted",
            subtitle = "Grant audio permission or add a SAF folder to browse music and local audio.",
            actionLabel = "Grant Audio Access",
            onAction = onRequestMediaPermissions
        )
        return
    }

    val activeFolder = uiState.activeAudioFolder
    val activeAlbum = uiState.activeAudioAlbum
    val activeArtist = uiState.activeAudioArtist
    val activePlaylist = uiState.activeAudioPlaylist
    val appearance = uiState.userSettings.appearance
    val audioLayout = appearance.audioLayout
    val thumbSize = appearance.thumbnailSize
    val badges = appearance.badges

    Column(modifier = Modifier.fillMaxSize()) {
        when {
            activeFolder != null -> {
                AudioCollectionDetailView(
                    title = activeFolder.name,
                    subtitle = "${activeFolder.audios.size} songs",
                    tracks = activeFolder.audios,
                    onBack = onBackFromAudioFolder,
                    favoriteUris = uiState.favoriteAudioUris,
                    isSelectionMode = isSelectionMode,
                    selectedIds = selectedIds,
                    layoutPreset = audioLayout,
                    thumbnailSize = thumbSize,
                    badges = badges,
                    onToggleSelection = onToggleSelection,
                    onEnsureSelected = onEnsureSelected,
                    onPlayMedia = onPlayMedia,
                    onToggleFavorite = onToggleFavorite,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                    onRename = onRename,
                    onLockToPrivate = onLockToPrivate,
                    onHide = onHide,
                    onShowInfo = onShowInfo,
                    onDelete = onDelete
                )
            }

            activeAlbum != null -> {
                AudioCollectionDetailView(
                    title = activeAlbum.title,
                    subtitle = listOfNotNull(activeAlbum.subtitle, "${activeAlbum.audios.size} songs").joinToString(" • "),
                    tracks = activeAlbum.audios,
                    onBack = onBackFromAudioAlbum,
                    favoriteUris = uiState.favoriteAudioUris,
                    isSelectionMode = isSelectionMode,
                    selectedIds = selectedIds,
                    layoutPreset = audioLayout,
                    thumbnailSize = thumbSize,
                    badges = badges,
                    onToggleSelection = onToggleSelection,
                    onEnsureSelected = onEnsureSelected,
                    onPlayMedia = onPlayMedia,
                    onToggleFavorite = onToggleFavorite,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                    onRename = onRename,
                    onLockToPrivate = onLockToPrivate,
                    onHide = onHide,
                    onShowInfo = onShowInfo,
                    onDelete = onDelete
                )
            }

            activeArtist != null -> {
                AudioCollectionDetailView(
                    title = activeArtist.title,
                    subtitle = listOfNotNull(activeArtist.subtitle, "${activeArtist.audios.size} songs").joinToString(" • "),
                    tracks = activeArtist.audios,
                    onBack = onBackFromAudioArtist,
                    favoriteUris = uiState.favoriteAudioUris,
                    isSelectionMode = isSelectionMode,
                    selectedIds = selectedIds,
                    layoutPreset = audioLayout,
                    thumbnailSize = thumbSize,
                    badges = badges,
                    onToggleSelection = onToggleSelection,
                    onEnsureSelected = onEnsureSelected,
                    onPlayMedia = onPlayMedia,
                    onToggleFavorite = onToggleFavorite,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                    onRename = onRename,
                    onLockToPrivate = onLockToPrivate,
                    onHide = onHide,
                    onShowInfo = onShowInfo,
                    onDelete = onDelete
                )
            }

            activePlaylist != null -> {
                val tracks = uiState.activePlaylistAudios
                AudioCollectionHeader(
                    title = activePlaylist.name,
                    subtitle = "${tracks.size} songs",
                    onBack = onBackFromPlaylist,
                    canPlay = tracks.isNotEmpty(),
                    onPlayAll = {
                        PlaybackMedia.fromAudios(tracks, tracks.first().id)?.let(onPlayMedia)
                    },
                    onShuffleAll = {
                        val shuffled = tracks.shuffled()
                        PlaybackMedia.fromAudios(shuffled, shuffled.first().id)?.let(onPlayMedia)
                    }
                )
                if (tracks.isEmpty()) {
                    AudioEmptyState(
                        title = "Playlist is empty",
                        subtitle = "Use multi-select or ⋮ -> Add to Playlist on any song to add tracks here.",
                        actionLabel = null,
                        onAction = {}
                    )
                } else {
                    val listState = rememberLazyListState()
                    val designStyle = LocalDesignStyle.current
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(designStyle.screenPadding),
                        verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
                    ) {
                        itemsIndexed(tracks, key = { idx, item -> "${activePlaylist.id}_${idx}_${item.id}" }) { idx, audio ->
                            val entry = MediaEntry.Audio(audio)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    AudioLibraryCard(
                                        audio = audio,
                                        isFavorite = audio.contentUri.toString() in uiState.favoriteAudioUris,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = entry.id in selectedIds,
                                        thumbnailSize = thumbSize,
                                        badges = badges,
                                        onLongPress = { onToggleSelection(entry.id) },
                                        onClick = {
                                            if (isSelectionMode) {
                                                onToggleSelection(entry.id)
                                            } else {
                                                PlaybackMedia.fromAudios(tracks, audio.id)?.let(onPlayMedia)
                                            }
                                        },
                                        onToggleFavorite = { onToggleFavorite(audio) },
                                        onPlayNext = { onPlayNext(audio) },
                                        onAddToQueue = { onAddToQueue(audio) },
                                        onAddToPlaylist = { onAddToPlaylist(entry) },
                                        onShare = {
                                            shareMediaUris(
                                                context = context,
                                                uris = listOf(audio.contentUri),
                                                mimeType = audio.mimeType ?: "audio/*",
                                                chooserTitle = "Share ${audio.title}"
                                            )
                                        },
                                        onRename = { onRename(entry) },
                                        onSetRingtone = { setAudioAsRingtone(context, audio) },
                                        onMoveToPrivate = { onLockToPrivate(entry) },
                                        onHide = { onHide(entry) },
                                        onShowInfo = { onShowInfo(entry) },
                                        onDelete = { onDelete(entry) }
                                    )
                                }
                                if (!isSelectionMode) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        if (idx > 0) {
                                            IconButton(
                                                onClick = { onMovePlaylistTrack(activePlaylist.id, idx, idx - 1) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowUpward,
                                                    contentDescription = "Move up",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        if (idx < tracks.lastIndex) {
                                            IconButton(
                                                onClick = { onMovePlaylistTrack(activePlaylist.id, idx, idx + 1) },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowDownward,
                                                    contentDescription = "Move down",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                onRemoveFromPlaylist(activePlaylist.id, audio.contentUri.toString())
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                imageVector = OvsIcons.delete(),
                                                contentDescription = "Remove from playlist",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                val designStyle = LocalDesignStyle.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = designStyle.screenPadding, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(AudioSubTab.entries.size, key = { AudioSubTab.entries[it].name }) { idx ->
                            val sub = AudioSubTab.entries[idx]
                            val selected = uiState.audioSubTab == sub
                            Surface(
                                shape = RoundedCornerShape(designStyle.chipCornerRadius),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(designStyle.chipCornerRadius))
                                    .clickable { onAudioSubTabSelected(sub) }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                ) {
                                    Text(
                                        text = sub.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    Box(modifier = Modifier.padding(end = 6.dp)) {
                        IconButton(onClick = { showAudioFilterMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Audio filters & backup",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = showAudioFilterMenu,
                            onDismissRequest = { showAudioFilterMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Hide short clips (< 30s)") },
                                trailingIcon = {
                                    if (uiState.userSettings.hideShortAudioClips) {
                                        Icon(Icons.Rounded.Check, contentDescription = null)
                                    }
                                },
                                onClick = {
                                    onToggleHideShortAudioClips(!uiState.userSettings.hideShortAudioClips)
                                    showAudioFilterMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    val count = uiState.userSettings.excludedAudioFolderKeys.size
                                    Text(if (count > 0) "Excluded audio folders ($count)" else "Excluded audio folders")
                                },
                                onClick = {
                                    showAudioFilterMenu = false
                                    showExcludedFoldersDialog = true
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Export Playlists (JSON)") },
                                onClick = {
                                    showAudioFilterMenu = false
                                    onExportPlaylists()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Import Playlists (JSON)") },
                                onClick = {
                                    showAudioFilterMenu = false
                                    onImportPlaylists()
                                }
                            )
                        }
                    }
                }

                when (uiState.audioSubTab) {
                    AudioSubTab.ALBUMS -> {
                        if (uiState.audioAlbums.isEmpty()) {
                            AudioEmptyState(
                                title = "No albums found",
                                subtitle = "Albums from your local audio library will appear here.",
                                actionLabel = "Add SAF Folder",
                                onAction = onPickSafFolder
                            )
                        } else {
                            AudioCollectionGroupList(
                                groups = uiState.audioAlbums,
                                onGroupClick = { onAudioAlbumClicked(it.key) }
                            )
                        }
                    }

                    AudioSubTab.ARTISTS -> {
                        if (uiState.audioArtists.isEmpty()) {
                            AudioEmptyState(
                                title = "No artists found",
                                subtitle = "Artists from your local audio library will appear here.",
                                actionLabel = "Add SAF Folder",
                                onAction = onPickSafFolder
                            )
                        } else {
                            AudioCollectionGroupList(
                                groups = uiState.audioArtists,
                                onGroupClick = { onAudioArtistClicked(it.key) }
                            )
                        }
                    }

                    AudioSubTab.SONGS -> {
                        if (uiState.audios.isEmpty()) {
                            AudioEmptyState(
                                title = if (uiState.searchQuery.isNotBlank()) "No matching songs" else "No audio files found",
                                subtitle = "Audio files from MediaStore or linked SAF folders will appear here.",
                                actionLabel = "Add SAF Folder",
                                onAction = onPickSafFolder
                            )
                        } else {
                            if (!isSelectionMode) {
                                PlayShuffleHeaderBar(
                                    countLabel = "${uiState.audios.size} songs",
                                    onPlayAll = {
                                        PlaybackMedia.fromAudios(uiState.audios, uiState.audios.first().id)
                                            ?.let(onPlayMedia)
                                    },
                                    onShuffleAll = {
                                        val shuffled = uiState.audios.shuffled()
                                        PlaybackMedia.fromAudios(shuffled, shuffled.first().id)
                                            ?.let(onPlayMedia)
                                    }
                                )
                            }
                            AudioTrackList(
                                tracks = uiState.audios,
                                favoriteUris = uiState.favoriteAudioUris,
                                isSelectionMode = isSelectionMode,
                                selectedIds = selectedIds,
                                showAlphabetIndex = uiState.audios.size >= 8,
                                layoutPreset = audioLayout,
                                thumbnailSize = thumbSize,
                                badges = badges,
                                onToggleSelection = onToggleSelection,
                                onEnsureSelected = onEnsureSelected,
                                onPlayTrack = { audio ->
                                    PlaybackMedia.fromAudios(uiState.audios, audio.id)?.let(onPlayMedia)
                                },
                                onToggleFavorite = onToggleFavorite,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onAddToPlaylist = onAddToPlaylist,
                                onShare = { audio ->
                                    shareMediaUris(
                                        context = context,
                                        uris = listOf(audio.contentUri),
                                        mimeType = audio.mimeType ?: "audio/*",
                                        chooserTitle = "Share ${audio.title}"
                                    )
                                },
                                onRename = onRename,
                                onSetRingtone = { audio -> setAudioAsRingtone(context, audio) },
                                onLockToPrivate = onLockToPrivate,
                                onHide = onHide,
                                onShowInfo = onShowInfo,
                                onDelete = onDelete
                            )
                        }
                    }

                    AudioSubTab.FOLDERS -> {
                        if (uiState.audioFolders.isEmpty()) {
                            AudioEmptyState(
                                title = "No music folders found",
                                subtitle = "Folders containing audio tracks will appear here.",
                                actionLabel = "Add SAF Folder",
                                onAction = onPickSafFolder
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(designStyle.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
                            ) {
                                items(uiState.audioFolders, key = { "af_${it.folderKey}" }) { folder ->
                                    val sizeLabel = Formatter.formatShortFileSize(context, folder.totalSizeBytes)
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                                            .clickable { onAudioFolderClicked(folder.folderKey) },
                                        color = cardSurfaceColorFor(designStyle),
                                        shape = RoundedCornerShape(designStyle.cardCornerRadius),
                                        border = cardBorderFor(designStyle)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = OvsIcons.folders(),
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = folder.name,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "${folder.audioCount} songs • $sizeLabel",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AudioSubTab.FAVORITES -> {
                        if (uiState.favoriteAudios.isEmpty()) {
                            AudioEmptyState(
                                title = "No favorite songs yet",
                                subtitle = "Tap the heart icon on any song card or in the Audio Player to bookmark it here.",
                                actionLabel = null,
                                onAction = {}
                            )
                        } else {
                            if (!isSelectionMode) {
                                PlayShuffleHeaderBar(
                                    countLabel = "${uiState.favoriteAudios.size} favorites",
                                    onPlayAll = {
                                        PlaybackMedia.fromAudios(
                                            uiState.favoriteAudios,
                                            uiState.favoriteAudios.first().id
                                        )?.let(onPlayMedia)
                                    },
                                    onShuffleAll = {
                                        val shuffled = uiState.favoriteAudios.shuffled()
                                        PlaybackMedia.fromAudios(shuffled, shuffled.first().id)
                                            ?.let(onPlayMedia)
                                    }
                                )
                            }
                            AudioTrackList(
                                tracks = uiState.favoriteAudios,
                                favoriteUris = uiState.favoriteAudioUris,
                                isSelectionMode = isSelectionMode,
                                selectedIds = selectedIds,
                                showAlphabetIndex = false,
                                layoutPreset = audioLayout,
                                thumbnailSize = thumbSize,
                                badges = badges,
                                onToggleSelection = onToggleSelection,
                                onEnsureSelected = onEnsureSelected,
                                onPlayTrack = { audio ->
                                    PlaybackMedia.fromAudios(uiState.favoriteAudios, audio.id)?.let(onPlayMedia)
                                },
                                onToggleFavorite = onToggleFavorite,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onAddToPlaylist = onAddToPlaylist,
                                onShare = { audio ->
                                    shareMediaUris(
                                        context = context,
                                        uris = listOf(audio.contentUri),
                                        mimeType = audio.mimeType ?: "audio/*",
                                        chooserTitle = "Share ${audio.title}"
                                    )
                                },
                                onRename = onRename,
                                onSetRingtone = { audio -> setAudioAsRingtone(context, audio) },
                                onLockToPrivate = onLockToPrivate,
                                onHide = onHide,
                                onShowInfo = onShowInfo,
                                onDelete = onDelete
                            )
                        }
                    }

                    AudioSubTab.PLAYLISTS -> {
                        val playlists = uiState.userSettings.playlists
                        val audiosByUri = remember(uiState.audios) {
                            uiState.audios.associateBy { it.contentUri.toString() }
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(designStyle.screenPadding),
                            verticalArrangement = Arrangement.spacedBy(designStyle.itemSpacing)
                        ) {
                            item(key = "create_playlist_row") {
                                OutlinedButton(
                                    onClick = { showCreatePlaylistDialog = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(designStyle.buttonCornerRadius)
                                ) {
                                    Icon(OvsIcons.add(), contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Create New Playlist")
                                }
                            }
                            if (playlists.isEmpty()) {
                                item(key = "empty_playlists") {
                                    Text(
                                        text = "No playlists yet. Create one or long-press songs to add them to a playlist.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 20.dp)
                                    )
                                }
                            } else {
                                items(playlists, key = { it.id }) { pl ->
                                    var plMenuExpanded by remember { mutableStateOf(false) }
                                    val plTracks = pl.itemUris.mapNotNull { audiosByUri[it] }
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                                            .clickable { onPlaylistClicked(pl.id) },
                                        color = cardSurfaceColorFor(designStyle),
                                        shape = RoundedCornerShape(designStyle.cardCornerRadius),
                                        border = cardBorderFor(designStyle)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = OvsIcons.queue(),
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = pl.name,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${plTracks.size} tracks",
                                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (plTracks.isNotEmpty()) {
                                                IconButton(
                                                    onClick = {
                                                        PlaybackMedia.fromAudios(plTracks, plTracks.first().id)
                                                            ?.let(onPlayMedia)
                                                    }
                                                ) {
                                                    Icon(
                                                        imageVector = OvsIcons.play(),
                                                        contentDescription = "Play playlist",
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            Box {
                                                IconButton(onClick = { plMenuExpanded = true }) {
                                                    Icon(
                                                        imageVector = OvsIcons.moreVert(),
                                                        contentDescription = "Playlist actions",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                DropdownMenu(
                                                    expanded = plMenuExpanded,
                                                    onDismissRequest = { plMenuExpanded = false },
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text("Rename") },
                                                        leadingIcon = {
                                                            Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null)
                                                        },
                                                        onClick = {
                                                            plMenuExpanded = false
                                                            renamePlaylistTarget = pl
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                                        leadingIcon = {
                                                            Icon(
                                                                OvsIcons.delete(),
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.error
                                                            )
                                                        },
                                                        onClick = {
                                                            plMenuExpanded = false
                                                            onDeletePlaylist(pl.id)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AudioSubTab.RECENT -> {
                        if (uiState.recentAudios.isEmpty()) {
                            AudioEmptyState(
                                title = "No recent songs",
                                subtitle = "Recently played or newly added audio files will show up here.",
                                actionLabel = null,
                                onAction = {}
                            )
                        } else {
                            if (!isSelectionMode) {
                                PlayShuffleHeaderBar(
                                    countLabel = "${uiState.recentAudios.size} recent",
                                    onPlayAll = {
                                        PlaybackMedia.fromAudios(
                                            uiState.recentAudios,
                                            uiState.recentAudios.first().id
                                        )?.let(onPlayMedia)
                                    },
                                    onShuffleAll = {
                                        val shuffled = uiState.recentAudios.shuffled()
                                        PlaybackMedia.fromAudios(shuffled, shuffled.first().id)
                                            ?.let(onPlayMedia)
                                    }
                                )
                            }
                            AudioTrackList(
                                tracks = uiState.recentAudios,
                                favoriteUris = uiState.favoriteAudioUris,
                                isSelectionMode = isSelectionMode,
                                selectedIds = selectedIds,
                                showAlphabetIndex = false,
                                layoutPreset = audioLayout,
                                thumbnailSize = thumbSize,
                                badges = badges,
                                onToggleSelection = onToggleSelection,
                                onEnsureSelected = onEnsureSelected,
                                onPlayTrack = { audio ->
                                    PlaybackMedia.fromAudios(uiState.recentAudios, audio.id)?.let(onPlayMedia)
                                },
                                onToggleFavorite = onToggleFavorite,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onAddToPlaylist = onAddToPlaylist,
                                onShare = { audio ->
                                    shareMediaUris(
                                        context = context,
                                        uris = listOf(audio.contentUri),
                                        mimeType = audio.mimeType ?: "audio/*",
                                        chooserTitle = "Share ${audio.title}"
                                    )
                                },
                                onRename = onRename,
                                onSetRingtone = { audio -> setAudioAsRingtone(context, audio) },
                                onLockToPrivate = onLockToPrivate,
                                onHide = onHide,
                                onShowInfo = onShowInfo,
                                onDelete = onDelete
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        PlaylistNameDialog(
            title = "New Playlist",
            initialName = "",
            confirmLabel = "Create",
            onDismiss = { showCreatePlaylistDialog = false },
            onConfirm = { name ->
                showCreatePlaylistDialog = false
                onCreatePlaylist(name)
            }
        )
    }

    renamePlaylistTarget?.let { target ->
        PlaylistNameDialog(
            title = "Rename Playlist",
            initialName = target.name,
            confirmLabel = "Save",
            onDismiss = { renamePlaylistTarget = null },
            onConfirm = { newName ->
                renamePlaylistTarget = null
                onRenamePlaylist(target.id, newName)
            }
        )
    }

    if (showExcludedFoldersDialog) {
        AlertDialog(
            onDismissRequest = { showExcludedFoldersDialog = false },
            title = { Text("Excluded Audio Folders") },
            text = {
                if (uiState.allAudioFolders.isEmpty()) {
                    Text("No audio folders discovered yet.")
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(uiState.allAudioFolders, key = { it.folderKey }) { folder ->
                            val excluded = folder.folderKey in uiState.userSettings.excludedAudioFolderKeys
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleExcludedAudioFolder(folder.folderKey) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = excluded,
                                    onCheckedChange = { onToggleExcludedAudioFolder(folder.folderKey) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    folder.relativePath?.takeIf { it.isNotBlank() }?.let { rel ->
                                        Text(rel.trim('/'), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExcludedFoldersDialog = false }) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
private fun PlayShuffleHeaderBar(
    countLabel: String,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit
) {
    val designStyle = LocalDesignStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = designStyle.screenPadding, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onShuffleAll,
            shape = RoundedCornerShape(designStyle.buttonCornerRadius),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(OvsIcons.shuffle(), contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Shuffle All", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
        }
        OutlinedButton(
            onClick = onPlayAll,
            shape = RoundedCornerShape(designStyle.buttonCornerRadius),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(OvsIcons.play(), contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Play All", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AudioCollectionHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    canPlay: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    OvsIcons.back(),
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (canPlay) {
                IconButton(onClick = onShuffleAll) {
                    Icon(OvsIcons.shuffle(), contentDescription = "Shuffle all", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onPlayAll) {
                    Icon(
                        OvsIcons.play(),
                        contentDescription = "Play all",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioTrackList(
    tracks: List<AudioItem>,
    favoriteUris: Set<String>,
    isSelectionMode: Boolean,
    selectedIds: Set<String>,
    showAlphabetIndex: Boolean,
    layoutPreset: LayoutPreset = LayoutPreset.LIST,
    thumbnailSize: ThumbnailSize = ThumbnailSize.MEDIUM,
    badges: BadgePreferences = BadgePreferences(),
    onToggleSelection: (String) -> Unit,
    onEnsureSelected: (String) -> Unit,
    onPlayTrack: (AudioItem) -> Unit,
    onToggleFavorite: (AudioItem) -> Unit,
    onPlayNext: (AudioItem) -> Unit,
    onAddToQueue: (AudioItem) -> Unit,
    onAddToPlaylist: (MediaEntry) -> Unit,
    onShare: (AudioItem) -> Unit,
    onRename: (MediaEntry) -> Unit,
    onSetRingtone: (AudioItem) -> Unit,
    onLockToPrivate: (MediaEntry) -> Unit,
    onHide: (MediaEntry) -> Unit,
    onShowInfo: (MediaEntry) -> Unit,
    onDelete: (MediaEntry) -> Unit
) {
    val listState: LazyListState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val designStyle = LocalDesignStyle.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val gridColumns = if (screenWidthDp >= 600) 3 else 2
    val validAudioIds = remember(tracks) { tracks.mapTo(HashSet()) { it.id } }

    val letterPositions = remember(tracks, showAlphabetIndex, layoutPreset) {
        if (!showAlphabetIndex || layoutPreset == LayoutPreset.GRID) emptyList()
        else {
            val map = linkedMapOf<Char, Int>()
            tracks.forEachIndexed { idx, audio ->
                val ch = audio.title.trim().firstOrNull()?.uppercaseChar()
                val key = if (ch != null && ch in 'A'..'Z') ch else '#'
                if (key !in map) map[key] = idx
            }
            map.entries.sortedBy { if (it.key == '#') ' ' else it.key }.map { it.key to it.value }
        }
    }

    val itemSpacing = if (layoutPreset == LayoutPreset.COMPACT_LIST) {
        (designStyle.itemSpacing * 0.5f).coerceAtLeast(4.dp)
    } else {
        designStyle.itemSpacing
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .dragToSelectRows(
                    listState = listState,
                    haptic = haptic,
                    keyToSelectionId = { key -> (key as? String)?.takeIf { it in validAudioIds } },
                    onEnsureSelected = onEnsureSelected
                ),
            contentPadding = PaddingValues(
                start = designStyle.screenPadding,
                top = 8.dp,
                bottom = 20.dp,
                end = if (letterPositions.size >= 3) 34.dp else designStyle.screenPadding
            ),
            verticalArrangement = Arrangement.spacedBy(itemSpacing)
        ) {
            if (layoutPreset == LayoutPreset.DASHBOARD && tracks.size >= 3) {
                item(key = "audio_dashboard_highlights") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Quick Pick",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(tracks.take(8), key = { "dash_audio_${it.id}" }) { audio ->
                                Surface(
                                    shape = RoundedCornerShape(designStyle.cardCornerRadius),
                                    color = cardSurfaceColorFor(designStyle),
                                    border = cardBorderFor(designStyle),
                                    modifier = Modifier
                                        .width(126.dp)
                                        .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                                        .clickable { onPlayTrack(audio) }
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        AudioArtworkBox(
                                            uri = audio.contentUri,
                                            directFilePath = audio.directFilePath,
                                            contentDescription = audio.title,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f),
                                            cornerRadius = designStyle.thumbnailCornerRadius,
                                            fallbackIconSize = 28.dp
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = audio.title,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (badges.showDuration) {
                                            Text(
                                                text = formatAudioDurationShort(audio.durationMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }

            if (layoutPreset == LayoutPreset.GRID) {
                val chunked = tracks.chunked(gridColumns)
                items(chunked.size, key = { rowIdx -> "audio_grid_${chunked[rowIdx].first().id}" }) { rowIdx ->
                    val rowItems = chunked[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(itemSpacing)
                    ) {
                        rowItems.forEach { audio ->
                            val entry = MediaEntry.Audio(audio)
                            val itemSelected = entry.id in selectedIds
                            AudioGridItemCard(
                                audio = audio,
                                isFavorite = audio.contentUri.toString() in favoriteUris,
                                isSelectionMode = isSelectionMode,
                                isSelected = itemSelected,
                                badges = badges,
                                onLongPress = { onToggleSelection(entry.id) },
                                onClick = {
                                    if (isSelectionMode) onToggleSelection(entry.id) else onPlayTrack(audio)
                                },
                                onToggleFavorite = { onToggleFavorite(audio) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(gridColumns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                items(tracks, key = { it.id }) { audio ->
                    val entry = MediaEntry.Audio(audio)
                    val itemSelected = entry.id in selectedIds
                    AudioLibraryCard(
                        audio = audio,
                        isFavorite = audio.contentUri.toString() in favoriteUris,
                        isSelectionMode = isSelectionMode,
                        isSelected = itemSelected,
                        isCompact = layoutPreset == LayoutPreset.COMPACT_LIST,
                        isLargeCard = layoutPreset == LayoutPreset.LARGE_CARDS,
                        thumbnailSize = thumbnailSize,
                        badges = badges,
                        onLongPress = { onToggleSelection(entry.id) },
                        onClick = {
                            if (isSelectionMode) onToggleSelection(entry.id) else onPlayTrack(audio)
                        },
                        onToggleFavorite = { onToggleFavorite(audio) },
                        onPlayNext = { onPlayNext(audio) },
                        onAddToQueue = { onAddToQueue(audio) },
                        onAddToPlaylist = { onAddToPlaylist(entry) },
                        onShare = { onShare(audio) },
                        onRename = { onRename(entry) },
                        onSetRingtone = { onSetRingtone(audio) },
                        onMoveToPrivate = { onLockToPrivate(entry) },
                        onHide = { onHide(entry) },
                        onShowInfo = { onShowInfo(entry) },
                        onDelete = { onDelete(entry) }
                    )
                }
            }
        }

        if (letterPositions.size >= 3 && !isSelectionMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(end = 4.dp, top = 8.dp, bottom = 8.dp)
                    .width(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f))
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                letterPositions.take(26).forEach { (letter, targetIdx) ->
                    Text(
                        text = letter.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                scope.launch { listState.scrollToItem(targetIdx) }
                            }
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AudioLibraryCard(
    audio: AudioItem,
    isFavorite: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    isCompact: Boolean = false,
    isLargeCard: Boolean = false,
    thumbnailSize: ThumbnailSize = ThumbnailSize.MEDIUM,
    badges: BadgePreferences = BadgePreferences(),
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onRename: () -> Unit,
    onSetRingtone: (() -> Unit)? = null,
    onMoveToPrivate: (() -> Unit)? = null,
    onUnlockFromPrivate: (() -> Unit)? = null,
    onHide: () -> Unit,
    onShowInfo: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    val formatPill = remember(audio.displayName, audio.mimeType) {
        formatAudioFormatPill(audio.displayName, audio.mimeType)
    }
    val estKbps = remember(audio.sizeBytes, audio.durationMs) {
        if (audio.durationMs > 2_000L && audio.sizeBytes > 0L) {
            ((audio.sizeBytes * 8L) / audio.durationMs).toInt().takeIf { it in 16..6000 }
        } else null
    }

    val designStyle = LocalDesignStyle.current
    val semantic = LocalSemanticColors.current
    val cardColor = cardSurfaceColorFor(designStyle, isSelected = isSelected)
    val cardBorder = cardBorderFor(designStyle, isSelected = isSelected)

    val artworkSize = when {
        isLargeCard -> 76.dp
        isCompact -> 38.dp
        thumbnailSize == ThumbnailSize.SMALL -> 42.dp
        thumbnailSize == ThumbnailSize.LARGE -> 64.dp
        else -> 52.dp
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        if (onLongPress != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPress()
                        }
                    }
                ),
            color = cardColor,
            border = cardBorder,
            shape = RoundedCornerShape(designStyle.cardCornerRadius)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isCompact) 8.dp else designStyle.cardPadding,
                        vertical = if (isCompact) 6.dp else designStyle.cardPadding
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(artworkSize)) {
                    AudioArtworkBox(
                        uri = audio.contentUri,
                        directFilePath = audio.directFilePath,
                        contentDescription = audio.title,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = designStyle.thumbnailCornerRadius,
                        fallbackIconSize = if (isCompact) 18.dp else 24.dp
                    )
                    if (isSelectionMode) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(2.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.scrim.copy(alpha = 0.7f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(if (isCompact) 10.dp else 12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = audio.title,
                        style = if (isCompact) MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium) else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(if (isCompact) 2.dp else 3.dp))
                    val artistOrFolder = audio.artist?.takeIf { it.isNotBlank() } ?: audio.folderName
                    val durText = if (badges.showDuration) formatAudioDurationShort(audio.durationMs) else null
                    val subtitleParts = listOfNotNull(artistOrFolder, durText)
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isCompact && (badges.showResHdr || badges.showSize || audio.duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE)) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (badges.showResHdr) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = if (estKbps != null) "$formatPill • ${estKbps}k" else formatPill,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (badges.showSize) {
                                Text(
                                    text = Formatter.formatShortFileSize(context, audio.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (audio.duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE) {
                                Text(
                                    text = "Duplicate",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.warning
                                )
                            }
                        }
                    }
                }

            if (!isSelectionMode && onToggleFavorite != null) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) OvsIcons.favorite() else OvsIcons.favoriteBorder(),
                        contentDescription = if (isFavorite) "Remove favorite" else "Favorite",
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = OvsIcons.moreVert(),
                            contentDescription = "Actions for ${audio.displayName}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        onPlayNext?.let {
                            DropdownMenuItem(
                                text = { Text("Play Next") },
                                leadingIcon = { Icon(OvsIcons.play(), contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    it()
                                }
                            )
                        }
                        onAddToQueue?.let {
                            DropdownMenuItem(
                                text = { Text("Add to Queue") },
                                leadingIcon = { Icon(OvsIcons.queue(), contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    it()
                                }
                            )
                        }
                        onAddToPlaylist?.let {
                            DropdownMenuItem(
                                text = { Text("Add to Playlist") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    it()
                                }
                            )
                        }
                        onShare?.let {
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(OvsIcons.share(), contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    it()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        onSetRingtone?.let {
                            DropdownMenuItem(
                                text = { Text("Set as Ringtone") },
                                leadingIcon = { Icon(Icons.Rounded.NotificationsActive, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    it()
                                }
                            )
                        }
                        onMoveToPrivate?.let {
                            DropdownMenuItem(
                                text = { Text("Lock in Private") },
                                leadingIcon = {
                                    Icon(
                                        OvsIcons.vault(),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    it()
                                }
                            )
                        }
                        onUnlockFromPrivate?.let {
                            DropdownMenuItem(
                                text = { Text("Unlock") },
                                leadingIcon = {
                                    Icon(
                                        OvsIcons.vault(),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    it()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Song Info") },
                            leadingIcon = { Icon(OvsIcons.info(), contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShowInfo()
                            }
                        )
                        if (onUnlockFromPrivate == null) {
                            DropdownMenuItem(
                                text = { Text("Hide from app") },
                                leadingIcon = { Icon(OvsIcons.visibilityOff(), contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onHide()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    OvsIcons.delete(),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AudioGridItemCard(
    audio: AudioItem,
    isFavorite: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    badges: BadgePreferences,
    onLongPress: () -> Unit,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val designStyle = LocalDesignStyle.current
    val cardShape = RoundedCornerShape(designStyle.cardCornerRadius)
    val cardColor = cardSurfaceColorFor(designStyle, isSelected = isSelected)
    val cardBorder = cardBorderFor(designStyle, isSelected = isSelected)
    Surface(
        modifier = modifier
            .clip(cardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            ),
        shape = cardShape,
        color = cardColor,
        border = cardBorder
    ) {
        Column(modifier = Modifier.padding(designStyle.cardPadding.coerceAtLeast(6.dp))) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            ) {
                AudioArtworkBox(
                    uri = audio.contentUri,
                    directFilePath = audio.directFilePath,
                    contentDescription = audio.title,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = designStyle.thumbnailCornerRadius,
                    fallbackIconSize = 32.dp
                )
                if (badges.showDuration) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = formatAudioDurationShort(audio.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (!isSelectionMode) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (isFavorite) OvsIcons.favorite() else OvsIcons.favoriteBorder(),
                            contentDescription = "Favorite",
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = audio.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = audio.artist?.takeIf { it.isNotBlank() } ?: audio.folderName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AudioEmptyState(
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = OvsIcons.audioFile(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Playlist name") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun formatAudioDurationShort(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
