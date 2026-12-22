package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileFormatUtils
import com.example.model.MediaSourceFolder
import com.example.model.MediaSourceKind
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentWarning
import java.util.Locale

/**
 * Compact pill button used in Gallery and Video Player headers to open the Media Sources sheet.
 */
@Composable
fun MediaSourcesTriggerChip(
    selectedCount: Int,
    totalCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "media_sources_button"
) {
    val isFiltered = totalCount > 0 && selectedCount < totalCount
    val label = if (isFiltered) "Sources ($selectedCount/$totalCount)" else "Media Sources"
    FilterChip(
        selected = isFiltered,
        onClick = onClick,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.FolderSpecial,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
        },
        modifier = modifier.testTag(testTag)
    )
}

/**
 * Premium rounded bottom sheet giving users independent folder/album source control
 * for Photos (Gallery) and Videos (Player), with real MediaStore buckets and custom SAF folders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaSourcesBottomSheet(
    initialKind: MediaSourceKind,
    photoFolders: List<MediaSourceFolder>,
    videoFolders: List<MediaSourceFolder>,
    isRefreshing: Boolean,
    onDismiss: () -> Unit,
    onToggleFolder: (MediaSourceKind, String) -> Unit,
    onSelectAll: (MediaSourceKind) -> Unit,
    onDeselectAll: (MediaSourceKind) -> Unit,
    onReset: (MediaSourceKind) -> Unit,
    onRefresh: (MediaSourceKind) -> Unit,
    onAddCustomFolder: (MediaSourceKind) -> Unit,
    onRemoveCustomFolder: (MediaSourceKind, String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeKind by remember(initialKind) { mutableStateOf(initialKind) }
    val activeFolders = if (activeKind == MediaSourceKind.PHOTO) photoFolders else videoFolders
    val selectedFolders = activeFolders.filter { it.isSelected && !it.permissionRevoked }
    val activeMediaCount = selectedFolders.sumOf { it.itemCount }
    val activeMediaBytes = selectedFolders.sumOf { it.totalBytes }
    val mediaNoun = if (activeKind == MediaSourceKind.PHOTO) "photos" else "videos"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("media_sources_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Media Sources",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${selectedFolders.size}/${activeFolders.size} folders • $activeMediaCount $mediaNoun • ${FileFormatUtils.formatBytes(activeMediaBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { onRefresh(activeKind) },
                    enabled = !isRefreshing,
                    modifier = Modifier.testTag("media_sources_refresh")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh folders"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Independent Photos | Videos Switcher
            ObsidianSegmentedControl(
                options = listOf(
                    "Photos (${photoFolders.count { it.isSelected && !it.permissionRevoked }})",
                    "Videos (${videoFolders.count { it.isSelected && !it.permissionRevoked }})"
                ),
                selectedIndex = if (activeKind == MediaSourceKind.PHOTO) 0 else 1,
                onSelect = { idx ->
                    activeKind = if (idx == 0) MediaSourceKind.PHOTO else MediaSourceKind.VIDEO
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("media_sources_segment")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Quick selection actions row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { onSelectAll(activeKind) },
                    modifier = Modifier.testTag("media_sources_select_all")
                ) {
                    Text("Select All")
                }
                TextButton(
                    onClick = { onDeselectAll(activeKind) },
                    modifier = Modifier.testTag("media_sources_deselect_all")
                ) {
                    Text("Deselect All")
                }
                TextButton(
                    onClick = { onReset(activeKind) },
                    modifier = Modifier.testTag("media_sources_reset")
                ) {
                    Text("Reset")
                }
            }

            // Dynamic list of real folders
            if (activeFolders.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "No ${activeKind.label.lowercase(Locale.ROOT)} folders found",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Add a custom folder from device storage or refresh after granting media permission.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val folderListState = rememberLazyListState()
                LazyColumn(
                    state = folderListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(activeFolders, key = { it.id }) { folder ->
                        MediaSourceFolderRow(
                            folder = folder,
                            modifier = Modifier.slydeListItemMotion(folderListState, folder.id),
                            onToggle = { onToggleFolder(activeKind, folder.id) },
                            onRemoveCustom = folder.safUriString?.let { uriStr ->
                                { onRemoveCustomFolder(activeKind, uriStr) }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Add Custom Folder via SAF
            OutlinedButton(
                onClick = { onAddCustomFolder(activeKind) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("media_sources_add_custom")
            ) {
                Icon(
                    imageVector = Icons.Outlined.CreateNewFolder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add custom ${if (activeKind == MediaSourceKind.PHOTO) "photo" else "video"} folder")
            }
        }
    }
}

@Composable
private fun MediaSourceFolderRow(
    folder: MediaSourceFolder,
    onToggle: () -> Unit,
    onRemoveCustom: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val isActive = folder.isSelected && !folder.permissionRevoked
    val containerColor by animateColorAsState(
        targetValue = when {
            folder.permissionRevoked -> AccentDanger.copy(alpha = 0.08f)
            isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        animationSpec = tween(180),
        label = "folderCardBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            folder.permissionRevoked -> AccentDanger.copy(alpha = 0.35f)
            isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else -> Color.White.copy(alpha = 0.08f)
        },
        animationSpec = tween(180),
        label = "folderCardBorder"
    )

    val unitLabel = if (folder.kind == MediaSourceKind.PHOTO) {
        if (folder.itemCount == 1) "photo" else "photos"
    } else {
        if (folder.itemCount == 1) "video" else "videos"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !folder.permissionRevoked, onClick = onToggle)
            .testTag("source_folder_${folder.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Folder Icon Badge
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (folder.permissionRevoked) AccentDanger.copy(alpha = 0.16f)
                        else if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = resolveSourceIcon(folder),
                    contentDescription = null,
                    tint = if (folder.permissionRevoked) AccentDanger
                    else if (isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Title & metadata
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = folder.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (folder.isCustomSaf) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "SAF",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (folder.permissionRevoked) {
                        "Permission revoked — re-add or remove"
                    } else {
                        "${folder.itemCount} $unitLabel • ${FileFormatUtils.formatBytes(folder.totalBytes)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (folder.permissionRevoked) AccentWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (folder.isCustomSaf && onRemoveCustom != null) {
                IconButton(
                    onClick = onRemoveCustom,
                    modifier = Modifier.testTag("remove_source_${folder.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Remove custom folder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Smooth Selection Indicator
            if (!folder.permissionRevoked) {
                val badgeBg by animateColorAsState(
                    targetValue = if (isActive) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = tween(160),
                    label = "checkBg"
                )
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(badgeBg)
                        .then(
                            if (!isActive) {
                                Modifier.background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f))
                            } else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isActive) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun resolveSourceIcon(folder: MediaSourceFolder): ImageVector {
    if (folder.permissionRevoked) return Icons.Outlined.WarningAmber
    val lower = folder.displayName.lowercase(Locale.ROOT)
    return if (folder.kind == MediaSourceKind.PHOTO) {
        when {
            lower.contains("camera") -> Icons.Outlined.CameraAlt
            lower.contains("screenshot") -> Icons.Outlined.Screenshot
            lower.contains("download") -> Icons.Outlined.Download
            lower.contains("picture") -> Icons.Outlined.PhotoLibrary
            else -> Icons.Outlined.Folder
        }
    } else {
        when {
            lower.contains("camera") -> Icons.Outlined.Videocam
            lower.contains("movie") -> Icons.Outlined.Movie
            lower.contains("screen") -> Icons.Outlined.VideoLibrary
            lower.contains("download") -> Icons.Outlined.Download
            else -> Icons.Outlined.Folder
        }
    }
}
