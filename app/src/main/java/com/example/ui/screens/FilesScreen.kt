package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SavedFolderEntity
import com.example.data.storage.StoragePrivacyPolicy
import com.example.data.storage.StorageVisibilitySettings
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.PendingFileAction
import com.example.model.SortOption
import com.example.model.StoragePermissionsState
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileThumbnail
import com.example.ui.components.FormatTagChip
import com.example.ui.components.GlassCard
import com.example.ui.components.PermissionBannerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SelectionActionBar
import com.example.ui.components.SelectionOverlayBadge
import com.example.ui.components.SlydeVerticalScrollbar
import com.example.ui.components.SortDropdownMenu
import com.example.ui.components.slydeListItemMotion
import com.example.ui.viewmodel.BrowserState
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    browser: BrowserState,
    roots: List<Pair<String, File>>,
    savedFolders: List<SavedFolderEntity>,
    permissions: StoragePermissionsState,
    contentPadding: PaddingValues,
    onOpenLocalRoot: (String, String) -> Unit,
    onOpenSafFolder: (Uri, String) -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    onBreadcrumbClick: (Int) -> Unit,
    onNavigateUp: () -> Boolean,
    onSortChange: (SortOption) -> Unit,
    onPickSafFolder: () -> Unit,
    onOpenDocumentPicker: () -> Unit,
    onOpenAllFilesAccess: () -> Unit,
    onCreateFolder: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onOpenExternally: (FileItem) -> Unit,
    onShowInfo: (FileItem) -> Unit,
    onRenameItem: (FileItem) -> Unit,
    onCopyOrMove: (PendingFileAction, List<FileItem>) -> Unit,
    onShareItems: (List<FileItem>) -> Unit,
    onDeleteItems: (List<FileItem>) -> Unit,
    showHiddenFiles: Boolean = false,
    showFileExtensions: Boolean = true,
    storageVisibility: StorageVisibilitySettings = StorageVisibilitySettings(hideHiddenFiles = !showHiddenFiles),
    onLockItems: ((List<FileItem>) -> Unit)? = null
) {
    BackHandler(enabled = browser.stack.isNotEmpty()) {
        onNavigateUp()
    }

    var showSortMenu by remember { mutableStateOf(false) }
    var selectedIds by remember(browser.currentLocation) { mutableStateOf<Set<String>>(emptySet()) }
    val browserListState = rememberLazyListState()
    val effectiveVisibility = remember(storageVisibility, showHiddenFiles) {
        storageVisibility.copy(hideHiddenFiles = !showHiddenFiles && storageVisibility.hideHiddenFiles)
    }
    val visibleItems = remember(browser.items, effectiveVisibility) {
        browser.items.filter { item ->
            StoragePrivacyPolicy.shouldExposeInBrowsing(item, effectiveVisibility)
        }
    }
    val hiddenFilteredCount = remember(browser.items, visibleItems) {
        (browser.items.size - visibleItems.size).coerceAtLeast(0)
    }
    val selectionMode = selectedIds.isNotEmpty()
    val selectedItems = remember(visibleItems, selectedIds) {
        visibleItems.filter { it.stableKey in selectedIds }
    }
    val selectedBytes = remember(selectedItems) { selectedItems.sumOf { it.sizeBytes } }

    Box(modifier = Modifier.fillMaxSize().testTag("files_screen")) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (browser.stack.isNotEmpty()) 8.dp else 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (browser.stack.isNotEmpty()) {
                    IconButton(onClick = { onNavigateUp() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Go up")
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = browser.currentLocation?.title ?: "File Explorer",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (browser.currentLocation != null) {
                            "${visibleItems.size} items"
                        } else {
                            "Phone storage & saved folders"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search files")
                    }
                    if (browser.currentLocation != null) {
                        IconButton(onClick = onCreateFolder, modifier = Modifier.testTag("files_new_folder_button")) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Create folder")
                        }
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort files")
                            SortDropdownMenu(
                                expanded = showSortMenu,
                                currentSort = browser.sortOption,
                                onDismiss = { showSortMenu = false },
                                onSelect = onSortChange
                            )
                        }
                    } else {
                        IconButton(onClick = onPickSafFolder, modifier = Modifier.testTag("files_add_saf_button")) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Pick a folder")
                        }
                    }
                }
            }

            // Breadcrumbs when inside a directory
            if (browser.stack.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Storage",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { onBreadcrumbClick(-1) }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                    )
                    browser.stack.forEachIndexed { idx, loc ->
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        val isLast = idx == browser.stack.lastIndex
                        Text(
                            text = loc.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isLast) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier
                                .clickable(enabled = !isLast) { onBreadcrumbClick(idx) }
                                .padding(vertical = 4.dp, horizontal = 4.dp)
                        )
                    }
                }
            }

            if (browser.currentLocation == null) {
                // Storage Roots Hub
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 10.dp,
                        bottom = contentPadding.calculateBottomPadding() + 92.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (permissions.isAndroid11OrNewer && !permissions.hasAllFilesAccess) {
                        item {
                            PermissionBannerCard(
                                title = "Allow access to your files",
                                description = "Android hides some folders by default. Allow full access to browse everything, or pick just the folders you want.",
                                primaryLabel = "Allow access",
                                onPrimaryClick = onOpenAllFilesAccess,
                                secondaryLabel = "Pick a folder",
                                onSecondaryClick = onPickSafFolder
                            )
                        }
                    }

                    // SAF Document & Folder shortcuts
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassCard(
                                modifier = Modifier.weight(1f),
                                cornerRadius = 18.dp,
                                onClick = onPickSafFolder,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column {
                                        Text("Add Folder", style = MaterialTheme.typography.titleSmall)
                                        Text("Pick a folder", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            GlassCard(
                                modifier = Modifier.weight(1f),
                                cornerRadius = 18.dp,
                                onClick = onOpenDocumentPicker,
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Outlined.FileOpen, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    Column {
                                        Text("Open File", style = MaterialTheme.typography.titleSmall)
                                        Text("Any type", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    if (savedFolders.isNotEmpty()) {
                        item {
                            SectionHeader(title = "Saved Folders")
                        }
                        items(savedFolders, key = { it.uriString }) { folder ->
                            GlassCard(
                                cornerRadius = 16.dp,
                                onClick = { onOpenSafFolder(Uri.parse(folder.uriString), folder.displayName) },
                                contentPadding = PaddingValues(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CategoryIconBadge(category = FileCategory.FOLDER, size = 42.dp, iconSize = 22.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(folder.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Saved folder", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { onRemoveSafFolder(folder.uriString) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove folder shortcut", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        SectionHeader(title = "Device Directories")
                    }

                    items(roots, key = { it.second.absolutePath }) { (label, dir) ->
                        val readable = dir.exists() && dir.canRead()
                        GlassCard(
                            cornerRadius = 16.dp,
                            onClick = { onOpenLocalRoot(dir.absolutePath, label) },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (label == "Internal Storage") {
                                    Icon(
                                        imageVector = Icons.Outlined.PhoneAndroid,
                                        contentDescription = label,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                } else {
                                    CategoryIconBadge(category = FileCategory.FOLDER, size = 42.dp, iconSize = 22.dp)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (readable) dir.absolutePath else "Tap to check access or enable All Files Access",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                // Directory Contents View
                when {
                    browser.isLoading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    browser.error != null -> EmptyStateView(
                        icon = Icons.Outlined.Folder,
                        title = "Can't open this folder",
                        description = browser.error,
                        actionLabel = if (permissions.isAndroid11OrNewer && !permissions.hasAllFilesAccess) "Allow access" else "Pick a folder",
                        onActionClick = {
                            if (permissions.isAndroid11OrNewer && !permissions.hasAllFilesAccess) onOpenAllFilesAccess()
                            else onPickSafFolder()
                        }
                    )
                    visibleItems.isEmpty() -> EmptyStateView(
                        icon = Icons.Outlined.FolderOpen,
                        title = if (hiddenFilteredCount > 0) "Only hidden items here" else "Empty folder",
                        description = if (hiddenFilteredCount > 0) {
                            "$hiddenFilteredCount item(s) are hidden by your privacy settings."
                        } else {
                            "There aren't any files in this folder right now."
                        }
                    )
                    else -> {
                        val bottomInset = contentPadding.calculateBottomPadding() + if (selectionMode) 150.dp else 92.dp
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(
                                state = browserListState,
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 6.dp,
                                    bottom = bottomInset
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(visibleItems, key = { it.stableKey }) { item ->
                                    val isSelected = item.stableKey in selectedIds
                                    var menuExpanded by remember { mutableStateOf(false) }
                                    val displayName = remember(item.name, item.isDirectory, showFileExtensions) {
                                        if (!showFileExtensions && !item.isDirectory && item.name.contains('.') && !item.name.startsWith('.')) {
                                            item.name.substringBeforeLast('.')
                                        } else {
                                            item.name
                                        }
                                    }
                                    val isProtected = remember(item.path, item.uri, item.name) {
                                        StoragePrivacyPolicy.isProtectedLocation(item)
                                    }
                                    GlassCard(
                                        cornerRadius = 16.dp,
                                        contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                        modifier = Modifier
                                            .slydeListItemMotion(browserListState, item.stableKey)
                                            .border(
                                        width = if (isSelected) 1.5.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                selectedIds = if (isSelected) selectedIds - item.stableKey else selectedIds + item.stableKey
                                            } else {
                                                onOpenItem(item)
                                            }
                                        },
                                        onLongClick = {
                                            selectedIds = if (isSelected) selectedIds - item.stableKey else selectedIds + item.stableKey
                                        }
                                    )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box {
                                        if (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO) {
                                            FileThumbnail(item = item, modifier = Modifier.size(46.dp), sizePx = 150, cornerRadius = 12.dp)
                                        } else {
                                            CategoryIconBadge(category = item.category, size = 46.dp, iconSize = 22.dp)
                                        }
                                        if (selectionMode) {
                                            SelectionOverlayBadge(
                                                selected = isSelected,
                                                modifier = Modifier.align(Alignment.TopEnd)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (showFileExtensions && !item.isDirectory && item.extension.isNotEmpty()) {
                                                FormatTagChip(label = item.extension)
                                            }
                                            if (isProtected) {
                                                FormatTagChip(label = "PROTECTED")
                                            }
                                            Text(
                                                text = if (item.isDirectory) {
                                                    "Folder • ${FileFormatUtils.formatDate(item.lastModifiedMillis)}"
                                                } else {
                                                    "${FileFormatUtils.formatBytes(item.sizeBytes)} • ${FileFormatUtils.formatDate(item.lastModifiedMillis)}"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                            if (!item.isDirectory) {
                                                DropdownMenuItem(text = { Text("Open with...") }, onClick = { menuExpanded = false; onOpenExternally(item) })
                                                DropdownMenuItem(text = { Text("Share") }, onClick = { menuExpanded = false; onShareItems(listOf(item)) })
                                            }
                                            DropdownMenuItem(text = { Text("Info") }, onClick = { menuExpanded = false; onShowInfo(item) })
                                            if (!isProtected) {
                                                DropdownMenuItem(text = { Text("Rename") }, onClick = { menuExpanded = false; onRenameItem(item) })
                                                DropdownMenuItem(text = { Text("Copy to...") }, onClick = { menuExpanded = false; onCopyOrMove(PendingFileAction.COPY, listOf(item)) })
                                                DropdownMenuItem(text = { Text("Move to...") }, onClick = { menuExpanded = false; onCopyOrMove(PendingFileAction.MOVE, listOf(item)) })
                                                DropdownMenuItem(
                                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                    onClick = { menuExpanded = false; onDeleteItems(listOf(item)) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            }
                            }
                            SlydeVerticalScrollbar(
                                state = browserListState,
                                modifier = Modifier.align(Alignment.CenterEnd),
                                contentPadding = PaddingValues(top = 6.dp, bottom = bottomInset),
                                testTag = "files_list_scrollbar"
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectionMode,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding() + 8.dp)
        ) {
            SelectionActionBar(
                selectedCount = selectedItems.size,
                selectedBytes = selectedBytes,
                onSelectAll = { selectedIds = visibleItems.map { it.stableKey }.toSet() },
                onClear = { selectedIds = emptySet() },
                onShare = { onShareItems(selectedItems.filterNot { it.isDirectory }) },
                onLock = onLockItems?.let { lockFn ->
                    {
                        val filesOnly = selectedItems.filterNot { it.isDirectory }
                        selectedIds = emptySet()
                        if (filesOnly.isNotEmpty()) lockFn(filesOnly)
                    }
                },
                showCopyMove = true,
                onCopy = {
                    val items = selectedItems
                    selectedIds = emptySet()
                    onCopyOrMove(PendingFileAction.COPY, items)
                },
                onMove = {
                    val items = selectedItems
                    selectedIds = emptySet()
                    onCopyOrMove(PendingFileAction.MOVE, items)
                },
                onDelete = {
                    val items = selectedItems
                    selectedIds = emptySet()
                    onDeleteItems(items)
                }
            )
        }
    }
}
