package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.storage.DeletionBatchProgress
import com.example.data.storage.DeletionBatchResult
import com.example.data.storage.DeletionStatus
import com.example.data.storage.FileDeletionManager
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.SwipeDecisionRecord
import com.example.model.SwipeFilterEngine
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileThumbnail
import com.example.ui.components.GlassCard
import com.example.ui.components.ObsidianSegmentedControl
import com.example.ui.components.SelectionOverlayBadge
import com.example.ui.components.SlydeVerticalScrollbar
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning

@Composable
fun BinScreen(
    pendingRecords: List<SwipeDecisionRecord>,
    keepRecords: List<SwipeDecisionRecord>,
    deletedRecords: List<SwipeDecisionRecord>,
    onBack: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onShowInfo: (FileItem) -> Unit,
    onRestorePendingToKeep: (List<SwipeDecisionRecord>) -> Unit,
    onRemoveFromPendingQueue: (List<SwipeDecisionRecord>) -> Unit,
    onMoveKeepToPending: (SwipeDecisionRecord) -> Unit,
    onUnreviewKeepRecord: (SwipeDecisionRecord) -> Unit,
    onEmptyPendingQueue: () -> Unit,
    onPermanentlyDeleteItems: (List<FileItem>) -> Unit,
    onClearDeletedHistory: () -> Unit,
    deletionProgress: DeletionBatchProgress? = null,
    deletionResult: DeletionBatchResult? = null,
    onRetryFailedDeletions: () -> Unit = {},
    onDismissDeletionResult: () -> Unit = {},
    onUninstallAppPackage: (FileItem) -> Unit = {}
) {
    BackHandler(onBack = onBack)
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedPendingUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    DisposableEffect(Unit) {
        onDispose {
            selectedPendingUris = emptySet()
        }
    }
    var pendingDeleteConfirmItems by remember { mutableStateOf<List<FileItem>?>(null) }
    var showEmptyQueueDialog by remember { mutableStateOf(false) }

    val pendingTotalBytes = remember(pendingRecords) { pendingRecords.sumOf { it.item.sizeBytes } }
    val selectedPendingRecords = remember(pendingRecords, selectedPendingUris) {
        pendingRecords.filter { it.item.uri.toString() in selectedPendingUris }
    }

    AmbientBackdrop {
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("bin_screen")) {
            Column(modifier = Modifier.fillMaxSize()) {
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
                            text = "${pendingRecords.size} waiting • ${FileFormatUtils.formatBytes(pendingTotalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (selectedTab == 0 && pendingRecords.isNotEmpty()) {
                        IconButton(onClick = {
                            selectedPendingUris = if (selectedPendingUris.size == pendingRecords.size) emptySet()
                            else pendingRecords.map { it.item.uri.toString() }.toSet()
                        }, modifier = Modifier.testTag("bin_select_all_button")) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all pending")
                        }
                        TextButton(onClick = { showEmptyQueueDialog = true }) {
                            Text("Clear", color = MaterialTheme.colorScheme.primary)
                        }
                    } else if (selectedTab == 2 && deletedRecords.isNotEmpty()) {
                        TextButton(onClick = onClearDeletedHistory) {
                            Text("Clear log")
                        }
                    }
                }

                ObsidianSegmentedControl(
                    options = listOf(
                        "Pending (${pendingRecords.size})",
                        "Keep (${keepRecords.size})",
                        "Deleted (${deletedRecords.size})"
                    ),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).testTag("bin_segmented_tabs")
                )

                deletionProgress?.let { progress ->
                    val fraction = if (progress.totalCount > 0) {
                        progress.processedCount.toFloat() / progress.totalCount.toFloat()
                    } else 0f
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("bin_deletion_progress")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Deleting ${progress.processedCount}/${progress.totalCount}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${progress.deletedCount} ok • ${progress.failedCount} failed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { fraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = progress.currentFileName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        if (pendingRecords.isEmpty()) {
                            EmptyStateView(
                                icon = Icons.Outlined.AutoDelete,
                                title = "Nothing waiting here",
                                description = "Files you swipe left in Swipe Cleaner wait here safely before anything gets deleted."
                            )
                        } else {
                            val pendingListState = rememberLazyListState()
                            val pendingBottomPad = if (selectedPendingRecords.isNotEmpty()) 140.dp else 96.dp
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = pendingListState,
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 12.dp,
                                        bottom = pendingBottomPad
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(pendingRecords, key = { it.item.uri.toString() }) { record ->
                                        val key = record.item.uri.toString()
                                        val isSelected = key in selectedPendingUris
                                        var menuExpanded by remember { mutableStateOf(false) }

                                        GlassCard(
                                            cornerRadius = 16.dp,
                                            contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                            modifier = Modifier
                                                .slydeListItemMotion(pendingListState, key)
                                                .border(
                                                    width = if (isSelected) 1.5.dp else 0.dp,
                                                    color = if (isSelected) AccentDanger else Color.Transparent,
                                                    shape = RoundedCornerShape(16.dp)
                                                )
                                                .clickable {
                                                    selectedPendingUris = if (isSelected) selectedPendingUris - key else selectedPendingUris + key
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                SelectionOverlayBadge(selected = isSelected)
                                                if (record.item.category == FileCategory.IMAGE || record.item.category == FileCategory.VIDEO) {
                                                    FileThumbnail(
                                                        item = record.item,
                                                        modifier = Modifier.size(46.dp).clickable { onOpenFile(record.item) },
                                                        sizePx = 150,
                                                        cornerRadius = 10.dp
                                                    )
                                                } else {
                                                    CategoryIconBadge(category = record.item.category, size = 46.dp, iconSize = 20.dp)
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    val originFolder = remember(record.item) { SwipeFilterEngine.extractParentFolderName(record.item) }
                                                    Text(record.item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        text = "${FileFormatUtils.formatBytes(record.item.sizeBytes)} • $originFolder • Added ${FileFormatUtils.formatDate(record.decidedAtMillis)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (record.isMissingExternally) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = AccentWarning, modifier = Modifier.size(13.dp))
                                                            Text("File was moved or deleted", style = MaterialTheme.typography.labelSmall, color = AccentWarning)
                                                        }
                                                    }
                                                }
                                                IconButton(onClick = { menuExpanded = true }) {
                                                    Icon(Icons.Rounded.MoreVert, contentDescription = "Options")
                                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                                        DropdownMenuItem(text = { Text("Details") }, leadingIcon = { Icon(Icons.Outlined.Info, null) }, onClick = { menuExpanded = false; onShowInfo(record.item) })
                                                        DropdownMenuItem(text = { Text("Move to Keep") }, leadingIcon = { Icon(Icons.Outlined.RestoreFromTrash, null) }, onClick = { menuExpanded = false; onRestorePendingToKeep(listOf(record)) })
                                                        DropdownMenuItem(text = { Text("Remove from list") }, leadingIcon = { Icon(Icons.Outlined.RemoveCircleOutline, null) }, onClick = { menuExpanded = false; onRemoveFromPendingQueue(listOf(record)) })
                                                        DropdownMenuItem(
                                                            text = { Text("Delete permanently", color = AccentDanger) },
                                                            leadingIcon = { Icon(Icons.Outlined.DeleteForever, null, tint = AccentDanger) },
                                                            onClick = { menuExpanded = false; pendingDeleteConfirmItems = listOf(record.item) }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                SlydeVerticalScrollbar(
                                    state = pendingListState,
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    contentPadding = PaddingValues(top = 12.dp, bottom = pendingBottomPad),
                                    testTag = "swipe_pending_scrollbar"
                                )
                            }
                        }
                    }

                    1 -> {
                        if (keepRecords.isEmpty()) {
                            EmptyStateView(
                                icon = Icons.Outlined.CheckCircle,
                                title = "No kept files yet",
                                description = "Files you swipe right in Swipe Cleaner are saved here as reviewed."
                            )
                        } else {
                            val keepListState = rememberLazyListState()
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = keepListState,
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(keepRecords, key = { it.item.uri.toString() }) { record ->
                                        var menuExpanded by remember { mutableStateOf(false) }
                                        GlassCard(
                                            cornerRadius = 16.dp,
                                            onClick = { onOpenFile(record.item) },
                                            contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                            modifier = Modifier.slydeListItemMotion(keepListState, record.item.uri.toString())
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                if (record.item.category == FileCategory.IMAGE || record.item.category == FileCategory.VIDEO) {
                                                    FileThumbnail(item = record.item, modifier = Modifier.size(46.dp), sizePx = 150, cornerRadius = 10.dp)
                                                } else {
                                                    CategoryIconBadge(category = record.item.category, size = 46.dp, iconSize = 20.dp)
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(record.item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        text = "${FileFormatUtils.formatBytes(record.item.sizeBytes)} • Kept ${FileFormatUtils.formatDate(record.decidedAtMillis)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = AccentSuccess
                                                    )
                                                }
                                                IconButton(onClick = { menuExpanded = true }) {
                                                    Icon(Icons.Rounded.MoreVert, contentDescription = "Options")
                                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                                        DropdownMenuItem(text = { Text("Details") }, onClick = { menuExpanded = false; onShowInfo(record.item) })
                                                        DropdownMenuItem(text = { Text("Return to Swipe Cleaner") }, onClick = { menuExpanded = false; onUnreviewKeepRecord(record) })
                                                        DropdownMenuItem(
                                                            text = { Text("Move to Pending Delete", color = AccentDanger) },
                                                            onClick = { menuExpanded = false; onMoveKeepToPending(record) }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                SlydeVerticalScrollbar(
                                    state = keepListState,
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    contentPadding = PaddingValues(vertical = 16.dp),
                                    testTag = "swipe_keep_scrollbar"
                                )
                            }
                        }
                    }

                    2 -> {
                        if (deletedRecords.isEmpty()) {
                            EmptyStateView(
                                icon = Icons.Outlined.History,
                                title = "Nothing deleted yet",
                                description = "Files you permanently delete show up here once they're really gone."
                            )
                        } else {
                            val deletedListState = rememberLazyListState()
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = deletedListState,
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    item(key = "deleted_info_banner") {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 4.dp)
                                                .slydeListItemMotion(deletedListState, "deleted_info_banner")
                                        ) {
                                            Text(
                                                text = "These files were permanently deleted and can't be brought back from here.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                    items(deletedRecords, key = { it.item.uri.toString() }) { record ->
                                        GlassCard(
                                            cornerRadius = 16.dp,
                                            contentPadding = PaddingValues(12.dp),
                                            modifier = Modifier.slydeListItemMotion(deletedListState, record.item.uri.toString())
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                CategoryIconBadge(category = record.item.category, size = 40.dp, iconSize = 18.dp)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(record.item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        text = "${FileFormatUtils.formatBytes(record.item.sizeBytes)} • Deleted ${FileFormatUtils.formatDateTime(if (record.deletedAtMillis > 0L) record.deletedAtMillis else record.decidedAtMillis)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(AccentSuccess.copy(alpha = 0.14f))
                                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                                ) {
                                                    Text("VERIFIED", style = MaterialTheme.typography.labelSmall, color = AccentSuccess)
                                                }
                                            }
                                        }
                                    }
                                }
                                SlydeVerticalScrollbar(
                                    state = deletedListState,
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    contentPadding = PaddingValues(vertical = 16.dp),
                                    testTag = "swipe_deleted_scrollbar"
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Action Bar for Pending Deletion tab
            if (selectedTab == 0 && pendingRecords.isNotEmpty()) {
                val targetRecords = if (selectedPendingRecords.isNotEmpty()) selectedPendingRecords else pendingRecords
                val totalBytes = remember(targetRecords) { targetRecords.sumOf { it.item.sizeBytes } }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = if (selectedPendingRecords.isNotEmpty()) "${selectedPendingRecords.size} selected" else "${pendingRecords.size} waiting",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${FileFormatUtils.formatBytes(totalBytes)} to free up",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (selectedPendingRecords.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        onRestorePendingToKeep(selectedPendingRecords)
                                        selectedPendingUris = emptySet()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Keep")
                                }
                                TextButton(
                                    onClick = {
                                        onRemoveFromPendingQueue(selectedPendingRecords)
                                        selectedPendingUris = emptySet()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Remove")
                                }
                            }
                            Button(
                                onClick = {
                                    pendingDeleteConfirmItems = targetRecords.map { it.item }
                                },
                                enabled = deletionProgress == null,
                                colors = ButtonDefaults.buttonColors(containerColor = AccentDanger),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1.4f).testTag("bin_delete_permanently_button")
                            ) {
                                Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (deletionProgress != null) "Deleting..." else "Delete", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    // Permanent Deletion Confirmation Dialog
    pendingDeleteConfirmItems?.let { itemsToDelete ->
        val recoverBytes = remember(itemsToDelete) { itemsToDelete.sumOf { it.sizeBytes } }
        AlertDialog(
            onDismissRequest = { pendingDeleteConfirmItems = null },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(Icons.Outlined.DeleteForever, contentDescription = null, tint = AccentDanger, modifier = Modifier.size(30.dp))
            },
            title = {
                Text("Permanently delete ${itemsToDelete.size} file(s)?")
            },
            text = {
                val originFolders = remember(itemsToDelete) {
                    itemsToDelete.map { SwipeFilterEngine.extractParentFolderName(it) }.distinct()
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Total storage to recover: ${FileFormatUtils.formatBytes(recoverBytes)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (originFolders.isNotEmpty()) {
                        Text(
                            text = "Original folder(s): ${originFolders.joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsToDelete.take(30).forEach { file ->
                            Text(
                                text = "• ${file.name} (${FileFormatUtils.formatBytes(file.sizeBytes)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (itemsToDelete.size > 30) {
                            Text(
                                text = "...and ${itemsToDelete.size - 30} more item(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = "Android will ask you to confirm before deleting these files permanently.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteConfirmItems = null }) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targets = itemsToDelete
                        pendingDeleteConfirmItems = null
                        selectedPendingUris = emptySet()
                        onPermanentlyDeleteItems(targets)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentDanger),
                    modifier = Modifier.testTag("bin_confirm_permanent_delete")
                ) {
                    Text("Delete forever")
                }
            }
        )
    }

    if (showEmptyQueueDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyQueueDialog = false },
            title = { Text("Clear this list?") },
            text = {
                Text("This moves these files out of Trash and back into Swipe Cleaner. Nothing gets deleted.")
            },
            dismissButton = {
                TextButton(onClick = { showEmptyQueueDialog = false }) { Text("Cancel") }
            },
            confirmButton = {
                Button(onClick = {
                    showEmptyQueueDialog = false
                    selectedPendingUris = emptySet()
                    onEmptyPendingQueue()
                }) {
                    Text("Clear list")
                }
            }
        )
    }

    // Per-file Verified Deletion Result Dialog
    deletionResult?.let { result ->
        val retryableCount = (result.failedOutcomes + result.cancelledOutcomes).count { it.canRetry }
        val nonSuccessItems = result.failedOutcomes + result.cancelledOutcomes
        AlertDialog(
            onDismissRequest = onDismissDeletionResult,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = when {
                        result.failedCount == 0 && result.cancelledCount == 0 -> Icons.Outlined.CheckCircle
                        result.deletedCount > 0 || result.alreadyMissingCount > 0 -> Icons.Outlined.WarningAmber
                        else -> Icons.Outlined.DeleteOutline
                    },
                    contentDescription = null,
                    tint = when {
                        result.failedCount == 0 && result.cancelledCount == 0 -> AccentSuccess
                        result.deletedCount > 0 || result.alreadyMissingCount > 0 -> AccentWarning
                        else -> AccentDanger
                    },
                    modifier = Modifier.size(30.dp)
                )
            },
            title = {
                Text(
                    text = result.summaryTitle,
                    modifier = Modifier.testTag("bin_deletion_result_title")
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Deleted: ${result.deletedCount} • Failed: ${result.failedCount}" +
                                    (if (result.cancelledCount > 0) " • Cancelled: ${result.cancelledCount}" else "") +
                                    (if (result.alreadyMissingCount > 0) " • Already removed: ${result.alreadyMissingCount}" else ""),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (result.verifiedRecoveredBytes > 0L) {
                                Text(
                                    text = "Verified space recovered: ${FileFormatUtils.formatBytes(result.verifiedRecoveredBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentSuccess
                                )
                            }
                        }
                    }

                    if (nonSuccessItems.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            nonSuccessItems.forEach { outcome ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = outcome.item.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = FileDeletionManager.formatProviderBadge(outcome),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        outcome.reason?.let { reason ->
                                            Text(
                                                text = reason,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        outcome.requiredAction?.let { action ->
                                            Text(
                                                text = action,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AccentWarning
                                            )
                                        }
                                        if (outcome.status == DeletionStatus.INSTALLED_APP_REQUIRES_UNINSTALL) {
                                            TextButton(
                                                onClick = { onUninstallAppPackage(outcome.item) },
                                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                            ) {
                                                Text("Uninstall App", color = AccentDanger)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissDeletionResult,
                    modifier = Modifier.testTag("bin_result_dismiss_button")
                ) {
                    Text("Dismiss")
                }
            },
            confirmButton = {
                if (retryableCount > 0) {
                    Button(
                        onClick = onRetryFailedDeletions,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentDanger),
                        modifier = Modifier.testTag("bin_result_retry_button")
                    ) {
                        Text("Retry Failed ($retryableCount)")
                    }
                } else {
                    Button(onClick = onDismissDeletionResult) {
                        Text("OK")
                    }
                }
            }
        )
    }
}
