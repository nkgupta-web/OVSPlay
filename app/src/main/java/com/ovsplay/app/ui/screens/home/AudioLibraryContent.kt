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
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import java.util.Locale
import kotlinx.coroutines.launch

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
    onPickSafFolder: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var renamePlaylistTarget by remember { mutableStateOf<UserPlaylist?>(null) }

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
    val activePlaylist = uiState.activeAudioPlaylist

    Column(modifier = Modifier.fillMaxSize()) {
        when {
            activeFolder != null -> {
                AudioCollectionHeader(
                    title = activeFolder.name,
                    subtitle = "${activeFolder.audios.size} songs",
                    onBack = onBackFromAudioFolder,
                    canPlay = activeFolder.audios.isNotEmpty(),
                    onPlayAll = {
                        PlaybackMedia.fromAudios(activeFolder.audios, activeFolder.audios.first().id)
                            ?.let(onPlayMedia)
                    },
                    onShuffleAll = {
                        val shuffled = activeFolder.audios.shuffled()
                        PlaybackMedia.fromAudios(shuffled, shuffled.first().id)?.let(onPlayMedia)
                    }
                )
                AudioTrackList(
                    tracks = activeFolder.audios,
                    favoriteUris = uiState.favoriteAudioUris,
                    isSelectionMode = isSelectionMode,
                    selectedIds = selectedIds,
                    showAlphabetIndex = activeFolder.audios.size >= 12,
                    onToggleSelection = onToggleSelection,
                    onEnsureSelected = onEnsureSelected,
                    onPlayTrack = { track ->
                        PlaybackMedia.fromAudios(activeFolder.audios, track.id)?.let(onPlayMedia)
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
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                                imageVector = Icons.Rounded.DeleteOutline,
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
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(AudioSubTab.entries.size, key = { AudioSubTab.entries[it].name }) { idx ->
                        val sub = AudioSubTab.entries[idx]
                        val selected = uiState.audioSubTab == sub
                        Surface(
                            shape = RoundedCornerShape(designStyle.chipCornerRadius),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(designStyle.chipCornerRadius))
                                .clickable { onAudioSubTabSelected(sub) }
                        ) {
                            Text(
                                text = sub.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                when (uiState.audioSubTab) {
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
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(uiState.audioFolders, key = { "af_${it.folderKey}" }) { folder ->
                                    val sizeLabel = Formatter.formatShortFileSize(context, folder.totalSizeBytes)
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                                            .clickable { onAudioFolderClicked(folder.folderKey) },
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        shape = RoundedCornerShape(designStyle.cardCornerRadius),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(designStyle.thumbnailCornerRadius),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Folder,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = folder.name,
                                                    style = MaterialTheme.typography.titleMedium,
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
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "create_playlist_row") {
                                OutlinedButton(
                                    onClick = { showCreatePlaylistDialog = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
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
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        shape = RoundedCornerShape(designStyle.cardCornerRadius),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(designStyle.thumbnailCornerRadius),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = pl.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${plTracks.size} tracks",
                                                    style = MaterialTheme.typography.labelSmall,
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
                                                        imageVector = Icons.Rounded.PlayArrow,
                                                        contentDescription = "Play playlist",
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            Box {
                                                IconButton(onClick = { plMenuExpanded = true }) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.MoreVert,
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
                                                                Icons.Rounded.DeleteOutline,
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
}

@Composable
private fun PlayShuffleHeaderBar(
    countLabel: String,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onShuffleAll,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Shuffle All", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
        }
        OutlinedButton(
            onClick = onPlayAll,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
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
                    Icons.AutoMirrored.Rounded.ArrowBack,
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
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle all", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onPlayAll) {
                    Icon(
                        Icons.Rounded.PlayArrow,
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
    val validAudioIds = remember(tracks) { tracks.mapTo(HashSet()) { it.id } }

    val letterPositions = remember(tracks, showAlphabetIndex) {
        if (!showAlphabetIndex) emptyList()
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
                start = 16.dp,
                top = 8.dp,
                bottom = 20.dp,
                end = if (letterPositions.size >= 3) 34.dp else 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(tracks, key = { it.id }) { audio ->
                val entry = MediaEntry.Audio(audio)
                val itemSelected = entry.id in selectedIds
                AudioLibraryCard(
                    audio = audio,
                    isFavorite = audio.contentUri.toString() in favoriteUris,
                    isSelectionMode = isSelectionMode,
                    isSelected = itemSelected,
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
    val cardColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        designStyle.cardStyle == CardVisualStyle.FILLED -> MaterialTheme.colorScheme.surfaceContainer
        designStyle.cardStyle == CardVisualStyle.OUTLINED -> MaterialTheme.colorScheme.surface
        else -> Color.Transparent
    }
    val cardBorder = when {
        isSelected -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        designStyle.cardStyle == CardVisualStyle.FLAT -> null
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    }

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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(50.dp)) {
                AudioArtworkBox(
                    uri = audio.contentUri,
                    directFilePath = audio.directFilePath,
                    contentDescription = audio.title,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = designStyle.thumbnailCornerRadius,
                    fallbackIconSize = 24.dp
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

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = audio.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val artistOrFolder = audio.artist?.takeIf { it.isNotBlank() } ?: audio.folderName
                val durText = formatAudioDurationShort(audio.durationMs)
                Text(
                    text = "$artistOrFolder • $durText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                    Text(
                        text = Formatter.formatShortFileSize(context, audio.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (audio.duplicateConfidence == DuplicateConfidence.LIKELY_DUPLICATE) {
                        Text(
                            text = "Duplicate",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.warning
                        )
                    }
                }
            }

            if (!isSelectionMode && onToggleFavorite != null) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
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
                            imageVector = Icons.Rounded.MoreVert,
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
                                leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    it()
                                }
                            )
                        }
                        onAddToQueue?.let {
                            DropdownMenuItem(
                                text = { Text("Add to Queue") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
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
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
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
                                        Icons.Rounded.Lock,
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
                                        Icons.Rounded.Lock,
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
                            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShowInfo()
                            }
                        )
                        if (onUnlockFromPrivate == null) {
                            DropdownMenuItem(
                                text = { Text("Hide from app") },
                                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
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
                                    Icons.Rounded.DeleteOutline,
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
                imageVector = Icons.Rounded.AudioFile,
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
