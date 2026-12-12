package com.ovsplay.app.ui.screens.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.ovsplay.app.core.preferences.UserPlaylist
import com.ovsplay.app.domain.model.FolderGroup
import com.ovsplay.app.ui.theme.LocalDesignStyle
import java.io.File
import java.util.Date

@Composable
internal fun SelectionTopBar(
    selectedCount: Int,
    totalCount: Int,
    isInsideVault: Boolean,
    hasFoldersSelected: Boolean,
    singleSelectedEntry: MediaEntry?,
    onClearSelection: () -> Unit,
    onLockOrUnlock: () -> Unit,
    onShare: () -> Unit,
    onHide: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClearSelection) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Clear selection",
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
        Text(
            text = "$selectedCount / $totalCount Selected",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        )
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Selection options",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (isInsideVault) "Unlock / Restore" else "Lock in Private Folder"
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isInsideVault) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onLockOrUnlock()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Share") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Share, contentDescription = null)
                    },
                    onClick = {
                        menuExpanded = false
                        onShare()
                    }
                )
                if (!isInsideVault) {
                    DropdownMenuItem(
                        text = { Text("Hide") },
                        leadingIcon = {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onHide()
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SelectionBottomActionBar(
    allSelected: Boolean,
    canRename: Boolean,
    canPlaylistAndFileOps: Boolean,
    onSelectAllToggle: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onProperties: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomToolbarAction(
                icon = Icons.Rounded.DoneAll,
                label = if (allSelected) "Deselect" else "All",
                tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                onClick = onSelectAllToggle,
                modifier = Modifier.weight(1f)
            )
            BottomToolbarAction(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                label = "Move",
                enabled = canPlaylistAndFileOps,
                onClick = onMove,
                modifier = Modifier.weight(1f)
            )
            BottomToolbarAction(
                icon = Icons.Rounded.ContentCopy,
                label = "Copy",
                enabled = canPlaylistAndFileOps,
                onClick = onCopy,
                modifier = Modifier.weight(1f)
            )
            BottomToolbarAction(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                label = "Playlist",
                enabled = canPlaylistAndFileOps,
                onClick = onAddToPlaylist,
                modifier = Modifier.weight(1f)
            )
            BottomToolbarAction(
                icon = Icons.Rounded.Info,
                label = "Info",
                onClick = onProperties,
                modifier = Modifier.weight(1f)
            )
            BottomToolbarAction(
                icon = Icons.Rounded.DriveFileRenameOutline,
                label = "Rename",
                enabled = canRename,
                onClick = onRename,
                modifier = Modifier.weight(1f)
            )
            BottomToolbarAction(
                icon = Icons.Rounded.DeleteOutline,
                label = "Delete",
                tint = MaterialTheme.colorScheme.error,
                onClick = onDelete,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BottomToolbarAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            color = tint,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun SelectionCheckBadge(
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f)
            )
            .border(
                width = 1.5.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.85f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/**
 * Supports MX Player-style long-press + vertical drag-to-select across rows in a [LazyColumn].
 */
internal fun Modifier.dragToSelectRows(
    listState: LazyListState,
    haptic: HapticFeedback,
    keyToSelectionId: (Any) -> String?,
    onEnsureSelected: (String) -> Unit
): Modifier = composed {
    pointerInput(listState) {
        var lastTouchedId: String? = null
        detectDragGesturesAfterLongPress(
            onDragStart = { offset ->
                lastTouchedId = null
                val y = offset.y.toInt()
                val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                    y in item.offset..(item.offset + item.size)
                }
                val id = hit?.key?.let(keyToSelectionId)
                if (id != null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onEnsureSelected(id)
                    lastTouchedId = id
                }
            },
            onDrag = { change, _ ->
                change.consume()
                val y = change.position.y.toInt()
                val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                    y in item.offset..(item.offset + item.size)
                }
                val id = hit?.key?.let(keyToSelectionId)
                if (id != null && id != lastTouchedId) {
                    onEnsureSelected(id)
                    lastTouchedId = id
                }
            },
            onDragEnd = { lastTouchedId = null },
            onDragCancel = { lastTouchedId = null }
        )
    }
}

@Composable
internal fun AllFilesAccessPromptDialog(
    onGrantAllFilesAccess: () -> Unit,
    onContinueWithout: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Enable 1-Second Instant Move?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Grant \"All files access\" so OVSPlay can move, rename, and lock multi-GB 4K videos in under 1 second via atomic filesystem moves instead of slow gigabyte copying.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "It also stores Private Vault files in /storage/emulated/0/.OVSPlayVault/ so your locked videos survive even a full app uninstall.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            Button(onClick = onGrantAllFilesAccess) {
                Text("Allow All Files Access")
            }
        },
        dismissButton = {
            TextButton(onClick = onContinueWithout) {
                Text("Continue Without")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderPickerBottomSheet(
    title: String,
    deviceFolders: List<FolderGroup>,
    onDismiss: () -> Unit,
    onFolderChosen: (File) -> Unit
) {
    var newFolderName by remember { mutableStateOf("") }

    @Suppress("DEPRECATION")
    val extRoot = remember {
        runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text("New folder name (in Movies/)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = newFolderName.trim().isNotEmpty() && extRoot != null,
                    onClick = {
                        val clean = newFolderName.trim().replace(Regex("""[/\\:*?"<>|\u0000]"""), "_")
                        if (clean.isNotEmpty() && extRoot != null) {
                            onFolderChosen(File(File(extRoot, "Movies"), clean))
                        }
                    }
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Use")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(deviceFolders, key = { it.folderKey }) { folder ->
                    val targetDir = remember(folder) {
                        val firstDirect = folder.videos.firstOrNull()?.directFilePath
                            ?: folder.audios.firstOrNull()?.directFilePath
                        firstDirect?.let { File(it).parentFile }
                            ?: folder.relativePath?.let { rel ->
                                extRoot?.let { File(it, rel.trim('/')) }
                            }
                            ?: extRoot?.let { File(File(it, "Movies"), folder.name) }
                    }
                    if (targetDir != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onFolderChosen(targetDir) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = targetDir.absolutePath,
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToPlaylistBottomSheet(
    playlists: List<UserPlaylist>,
    selectedCount: Int,
    onDismiss: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onPickPlaylist: (UserPlaylist) -> Unit
) {
    var playlistName by remember { mutableStateOf("") }

    val designStyle = LocalDesignStyle.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = designStyle.sheetCornerRadius, topEnd = designStyle.sheetCornerRadius),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Add $selectedCount Item(s) to Playlist",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    placeholder = { Text("Create new playlist") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = playlistName.trim().isNotEmpty(),
                    onClick = { onCreatePlaylist(playlistName.trim()) }
                ) {
                    Text("Create")
                }
            }

            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Enter a name above to create one.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(playlists, key = { it.id }) { pl ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPickPlaylist(pl) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    Text(
                                        "${pl.itemUris.size} item(s)",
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
    }
}

@Composable
internal fun BatchDeleteConfirmDialog(
    itemCount: Int,
    totalSizeBytes: Long,
    onDismiss: () -> Unit,
    onDeletePermanently: () -> Unit
) {
    val context = LocalContextCompat()
    val sizeText = Formatter.formatFileSize(context, totalSizeBytes.coerceAtLeast(0L))
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                if (itemCount == 1) "Delete File Permanently?" else "Delete $itemCount Files Permanently?"
            )
        },
        text = {
            Text(
                text = "This will permanently delete $itemCount item(s) ($sizeText) from storage and cannot be undone.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onDeletePermanently,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Delete ($sizeText)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BatchPropertiesBottomSheet(
    entries: List<MediaEntry>,
    onDismiss: () -> Unit
) {
    val context = LocalContextCompat()
    val totalBytes = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    val sizeText = "${Formatter.formatFileSize(context, totalBytes)} ($totalBytes bytes)"
    val paths = entries.map { it.sourceInfo.displayLocation }.distinct()
    val mimes = entries.mapNotNull { it.mimeType }.distinct()
    val resolutions = entries.filterIsInstance<MediaEntry.Video>()
        .mapNotNull { v -> if (v.item.width > 0 && v.item.height > 0) "${v.item.width}x${v.item.height}" else null }
        .distinct()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Selection Properties",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            PropertyRow("Selected Files", "${entries.size}")
            PropertyRow("Total Size", sizeText)
            if (mimes.isNotEmpty()) {
                PropertyRow("Formats / MIME", mimes.joinToString(", "))
            }
            if (resolutions.isNotEmpty()) {
                PropertyRow("Resolutions", resolutions.joinToString(", "))
            }
            if (paths.isNotEmpty()) {
                PropertyRow("Locations", paths.joinToString("\n"))
            }
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun LocalContextCompat(): Context = androidx.compose.ui.platform.LocalContext.current

internal fun resolveShareableUri(context: Context, entry: MediaEntry): Uri? {
    val uri = entry.contentUri
    if (uri.scheme == "content") return uri
    val directPath = when (entry) {
        is MediaEntry.Video -> entry.item.directFilePath
        is MediaEntry.Audio -> entry.item.directFilePath
    } ?: uri.path ?: return null
    val file = File(directPath)
    if (!file.exists()) return null
    return runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()
}

internal fun shareMediaEntries(context: Context, entries: List<MediaEntry>): Boolean {
    if (entries.isEmpty()) return false
    val shareUris = ArrayList<Uri>()
    entries.forEach { entry ->
        resolveShareableUri(context, entry)?.let(shareUris::add)
    }
    if (shareUris.isEmpty()) return false

    val allVideo = entries.all { it is MediaEntry.Video }
    val allAudio = entries.all { it is MediaEntry.Audio }
    val commonMime = when {
        entries.size == 1 -> entries.first().mimeType ?: if (allAudio) "audio/*" else "video/*"
        allVideo -> "video/*"
        allAudio -> "audio/*"
        else -> "*/*"
    }

    val intent = if (shareUris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = commonMime
            putExtra(Intent.EXTRA_STREAM, shareUris.first())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = commonMime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, shareUris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    return runCatching {
        context.startActivity(Intent.createChooser(intent, "Share ${entries.size} file(s)"))
        true
    }.getOrDefault(false)
}
