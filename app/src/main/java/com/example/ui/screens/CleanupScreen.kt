package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DuplicateGroup
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.SmartScanResult
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileThumbnail
import com.example.ui.components.GlassCard
import com.example.ui.components.SelectionOverlayBadge
import com.example.ui.components.SlydeVerticalScrollbar
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger

private enum class CleanupTab(val label: String) {
    LARGE("Large Files"),
    OLD("Old Files"),
    DUP_IMAGES("Dup Images"),
    DUP_VIDEOS("Dup Videos"),
    EMPTY_FOLDERS("Empty Folders"),
    DOWNLOADS("Downloads")
}

@Composable
fun CleanupScreen(
    scanResult: SmartScanResult,
    onBack: () -> Unit,
    onRescan: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onDeleteSelected: (List<FileItem>) -> Unit
) {
    BackHandler(onBack = onBack)
    var activeTab by remember { mutableStateOf(CleanupTab.LARGE) }
    var selectedKeys by remember(activeTab) { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) {
        if (scanResult.scannedAtMillis == 0L && !scanResult.isScanning) {
            onRescan()
        }
    }

    val flatItemsForTab = remember(scanResult, activeTab) {
        when (activeTab) {
            CleanupTab.LARGE -> scanResult.largeFiles
            CleanupTab.OLD -> scanResult.oldFiles
            CleanupTab.DUP_IMAGES -> scanResult.duplicateImages.flatMap { it.items }
            CleanupTab.DUP_VIDEOS -> scanResult.duplicateVideos.flatMap { it.items }
            CleanupTab.EMPTY_FOLDERS -> scanResult.emptyFolders
            CleanupTab.DOWNLOADS -> scanResult.downloads
        }
    }
    val selectedItems = remember(flatItemsForTab, selectedKeys) {
        flatItemsForTab.filter { it.stableKey in selectedKeys }
    }
    val totalSelectedBytes = remember(selectedItems) { selectedItems.sumOf { it.sizeBytes } }

    AmbientBackdrop {
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("cleanup_screen")) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart Cleanup", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "Review before deleting — nothing is auto-deleted",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onOpenTrash) {
                        Icon(Icons.Outlined.AutoDelete, contentDescription = "Open Trash")
                    }
                    IconButton(onClick = onRescan) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Re-scan device")
                    }
                }

                AnimatedVisibility(visible = scanResult.isScanning) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Looking through your files and finding duplicates...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CleanupTab.entries.forEach { tab ->
                        val count = when (tab) {
                            CleanupTab.LARGE -> scanResult.largeFiles.size
                            CleanupTab.OLD -> scanResult.oldFiles.size
                            CleanupTab.DUP_IMAGES -> scanResult.duplicateImages.size
                            CleanupTab.DUP_VIDEOS -> scanResult.duplicateVideos.size
                            CleanupTab.EMPTY_FOLDERS -> scanResult.emptyFolders.size
                            CleanupTab.DOWNLOADS -> scanResult.downloads.size
                        }
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text("${tab.label} ($count)") }
                        )
                    }
                }

                // Quick Select Helpers
                if (flatItemsForTab.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (activeTab == CleanupTab.DUP_IMAGES || activeTab == CleanupTab.DUP_VIDEOS) {
                                "Tap Select Copies to keep 1 original per group"
                            } else {
                                "${flatItemsForTab.size} candidate(s)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row {
                            if (activeTab == CleanupTab.DUP_IMAGES || activeTab == CleanupTab.DUP_VIDEOS) {
                                TextButton(onClick = {
                                    val groups = if (activeTab == CleanupTab.DUP_IMAGES) scanResult.duplicateImages else scanResult.duplicateVideos
                                    selectedKeys = groups.flatMap { it.items.drop(1) }.map { it.stableKey }.toSet()
                                }) {
                                    Text("Select copies")
                                }
                            } else {
                                TextButton(onClick = {
                                    selectedKeys = if (selectedKeys.size == flatItemsForTab.size) emptySet()
                                    else flatItemsForTab.map { it.stableKey }.toSet()
                                }) {
                                    Text(if (selectedKeys.size == flatItemsForTab.size) "Clear" else "Select all")
                                }
                            }
                        }
                    }
                }

                when {
                    activeTab == CleanupTab.DUP_IMAGES -> DuplicateListContent(
                        groups = scanResult.duplicateImages,
                        selectedKeys = selectedKeys,
                        bottomPadding = if (selectedItems.isNotEmpty()) 96.dp else 20.dp,
                        onToggle = { key -> selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key },
                        onOpen = onOpenFile
                    )
                    activeTab == CleanupTab.DUP_VIDEOS -> DuplicateListContent(
                        groups = scanResult.duplicateVideos,
                        selectedKeys = selectedKeys,
                        bottomPadding = if (selectedItems.isNotEmpty()) 96.dp else 20.dp,
                        onToggle = { key -> selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key },
                        onOpen = onOpenFile
                    )
                    flatItemsForTab.isEmpty() -> EmptyStateView(
                        icon = Icons.Outlined.CleaningServices,
                        title = "Nothing to clean here",
                        description = if (scanResult.isScanning) "Still scanning your device..."
                        else "No matching items found for ${activeTab.label}."
                    )
                    else -> {
                        val cleanupListState = rememberLazyListState()
                        val listBottomPad = if (selectedItems.isNotEmpty()) 104.dp else 24.dp
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(
                                state = cleanupListState,
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 6.dp,
                                    bottom = listBottomPad
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(flatItemsForTab, key = { it.stableKey }) { item ->
                                    CleanupItemRow(
                                        item = item,
                                        selected = item.stableKey in selectedKeys,
                                        onToggle = {
                                            selectedKeys = if (item.stableKey in selectedKeys) selectedKeys - item.stableKey
                                            else selectedKeys + item.stableKey
                                        },
                                        onOpen = { onOpenFile(item) },
                                        modifier = Modifier.slydeListItemMotion(cleanupListState, item.stableKey)
                                    )
                                }
                            }
                            SlydeVerticalScrollbar(
                                state = cleanupListState,
                                modifier = Modifier.align(Alignment.CenterEnd),
                                contentPadding = PaddingValues(top = 6.dp, bottom = listBottomPad),
                                testTag = "cleanup_list_scrollbar"
                            )
                        }
                    }
                }
            }

            // Bottom Delete Action Bar
            if (selectedItems.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("${selectedItems.size} selected", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${FileFormatUtils.formatBytes(totalSelectedBytes)} recoverable",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Button(
                            onClick = {
                                val toDelete = selectedItems
                                selectedKeys = emptySet()
                                onDeleteSelected(toDelete)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentDanger),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("cleanup_delete_selected_button")
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Review & Delete", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateListContent(
    groups: List<DuplicateGroup>,
    selectedKeys: Set<String>,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onToggle: (String) -> Unit,
    onOpen: (FileItem) -> Unit
) {
    if (groups.isEmpty()) {
        EmptyStateView(
            icon = Icons.Outlined.CleaningServices,
            title = "No duplicates found",
            description = "Files are matched by exact size and SHA-256 content fingerprint."
        )
        return
    }
    val duplicateListState = rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = duplicateListState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(groups, key = { it.id }) { group ->
                GlassCard(
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(12.dp),
                    modifier = Modifier.slydeListItemMotion(duplicateListState, group.id)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${group.items.size} identical files",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Save ${FileFormatUtils.formatBytes(group.reclaimableBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        group.items.forEachIndexed { idx, item ->
                            CleanupItemRow(
                                item = item,
                                selected = item.stableKey in selectedKeys,
                                subtitleSuffix = if (idx == 0) " • Oldest copy" else " • Duplicate",
                                onToggle = { onToggle(item.stableKey) },
                                onOpen = { onOpen(item) }
                            )
                        }
                    }
                }
            }
        }
        SlydeVerticalScrollbar(
            state = duplicateListState,
            modifier = Modifier.align(Alignment.CenterEnd),
            contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding),
            testTag = "cleanup_duplicates_scrollbar"
        )
    }
}

@Composable
private fun CleanupItemRow(
    item: FileItem,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    subtitleSuffix: String = "",
    modifier: Modifier = Modifier
) {
    GlassCard(
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(10.dp),
        modifier = modifier
            .border(
                width = if (selected) 1.5.dp else 0.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onToggle)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SelectionOverlayBadge(selected = selected)
            if (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO) {
                FileThumbnail(
                    item = item,
                    modifier = Modifier.size(44.dp).clickable(onClick = onOpen),
                    sizePx = 140,
                    cornerRadius = 10.dp
                )
            } else {
                CategoryIconBadge(category = item.category, size = 44.dp, iconSize = 20.dp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${if (item.isDirectory) "Empty folder" else FileFormatUtils.formatBytes(item.sizeBytes)} • ${FileFormatUtils.formatDate(item.lastModifiedMillis)}$subtitleSuffix",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
