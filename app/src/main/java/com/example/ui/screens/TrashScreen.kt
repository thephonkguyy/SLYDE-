package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.RestoreFromTrash
import com.example.ui.components.SlydeAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.TrashItemEntity
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileThumbnail
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger

@Composable
fun TrashScreen(
    appTrashItems: List<TrashItemEntity>,
    mediaTrashItems: List<FileItem>,
    onBack: () -> Unit,
    onRestoreAppItem: (TrashItemEntity) -> Unit,
    onDeleteAppItemPermanently: (TrashItemEntity) -> Unit,
    onEmptyAppTrash: () -> Unit,
    onRestoreMediaItems: (List<FileItem>) -> Unit,
    onDeleteMediaItemsPermanently: (List<FileItem>) -> Unit
) {
    BackHandler(onBack = onBack)
    var showEmptyConfirm by remember { mutableStateOf(false) }

    val totalCount = appTrashItems.size + mediaTrashItems.size
    val totalBytes = remember(appTrashItems, mediaTrashItems) {
        appTrashItems.sumOf { it.sizeBytes } + mediaTrashItems.sumOf { it.sizeBytes }
    }

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("trash_screen")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Trash", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "$totalCount item(s) • ${FileFormatUtils.formatBytes(totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (totalCount > 0) {
                    TextButton(onClick = { showEmptyConfirm = true }) {
                        Text("Empty", color = AccentDanger)
                    }
                }
            }

            if (totalCount == 0) {
                EmptyStateView(
                    icon = Icons.Outlined.AutoDelete,
                    title = "Trash is empty",
                    description = "Items moved to SLYDE Trash or Android MediaStore Trash appear here so you can restore or permanently delete them."
                )
            } else {
                val trashListState = rememberLazyListState()
                LazyColumn(
                    state = trashListState,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (appTrashItems.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "In-App Trash (${appTrashItems.size})",
                                actionLabel = "Empty",
                                onActionClick = { showEmptyConfirm = true }
                            )
                        }
                        items(appTrashItems, key = { it.id }) { entity ->
                            val category = runCatching { FileCategory.valueOf(entity.categoryName) }.getOrDefault(FileCategory.OTHER)
                            GlassCard(
                                modifier = Modifier.slydeListItemMotion(trashListState, entity.id),
                                cornerRadius = 16.dp,
                                contentPadding = PaddingValues(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CategoryIconBadge(category = category, size = 42.dp, iconSize = 20.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entity.originalName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "${FileFormatUtils.formatBytes(entity.sizeBytes)} • Trashed ${FileFormatUtils.formatDate(entity.trashedAtMillis)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onRestoreAppItem(entity) }) {
                                        Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { onDeleteAppItemPermanently(entity) }) {
                                        Icon(Icons.Outlined.DeleteForever, contentDescription = "Delete permanently", tint = AccentDanger)
                                    }
                                }
                            }
                        }
                    }

                    if (mediaTrashItems.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            SectionHeader(
                                title = "Android Media Trash (${mediaTrashItems.size})",
                                actionLabel = "Restore all",
                                onActionClick = { onRestoreMediaItems(mediaTrashItems) }
                            )
                        }
                        items(mediaTrashItems, key = { it.stableKey }) { item ->
                            GlassCard(
                                modifier = Modifier.slydeListItemMotion(trashListState, item.stableKey),
                                cornerRadius = 16.dp,
                                contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO) {
                                        FileThumbnail(item = item, modifier = Modifier.size(44.dp), sizePx = 140, cornerRadius = 10.dp)
                                    } else {
                                        CategoryIconBadge(category = item.category, size = 44.dp, iconSize = 20.dp)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = buildString {
                                                append(FileFormatUtils.formatBytes(item.sizeBytes))
                                                if (item.trashExpiresAtMillis > 0L) append(" • Expires ${FileFormatUtils.formatDate(item.trashExpiresAtMillis)}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onRestoreMediaItems(listOf(item)) }) {
                                        Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore media", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { onDeleteMediaItemsPermanently(listOf(item)) }) {
                                        Icon(Icons.Outlined.DeleteForever, contentDescription = "Delete permanently", tint = AccentDanger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        SlydeAlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Trash?") },
            text = {
                Text("This will permanently remove all items in In-App Trash (and request Android approval to remove Android Media Trash items). This cannot be undone.")
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyConfirm = false
                        if (appTrashItems.isNotEmpty()) onEmptyAppTrash()
                        if (mediaTrashItems.isNotEmpty()) onDeleteMediaItemsPermanently(mediaTrashItems)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentDanger)
                ) {
                    Text("Empty Trash")
                }
            }
        )
    }
}
