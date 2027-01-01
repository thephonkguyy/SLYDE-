package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.SortOption
import com.example.model.StoragePermissionsState
import com.example.model.ViewLayout
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileThumbnail
import com.example.ui.components.FormatTagChip
import com.example.ui.components.GlassCard
import com.example.ui.components.MediaSourcesTriggerChip
import com.example.ui.components.PermissionBannerCard
import com.example.ui.components.SelectionActionBar
import com.example.ui.components.SelectionOverlayBadge
import com.example.ui.components.SlydeGridScrollbar
import com.example.ui.components.SlydeVerticalScrollbar
import com.example.ui.components.SortDropdownMenu
import com.example.ui.components.LocalSlydeMotion
import com.example.ui.components.SlydeEasing
import com.example.ui.components.slydeGridItemMotion
import com.example.ui.components.slydeListItemMotion

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImagesScreen(
    images: List<FileItem>,
    permissions: StoragePermissionsState,
    defaultLayout: ViewLayout,
    defaultSort: SortOption,
    contentPadding: PaddingValues,
    onRequestPermissions: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenImage: (FileItem, List<FileItem>) -> Unit,
    onDeleteItems: (List<FileItem>) -> Unit,
    onShareItems: (List<FileItem>) -> Unit,
    onShowInfo: (FileItem) -> Unit,
    onRenameItem: (FileItem) -> Unit,
    onLockItems: ((List<FileItem>) -> Unit)? = null,
    focusedImageKey: String? = null,
    hiddenThumbnailKey: String? = null,
    onThumbnailTargetPositioned: ((String, ThumbnailTargetBounds) -> Unit)? = null,
    onThumbnailDisposed: ((String) -> Unit)? = null,
    onRegisterEnsureThumbnailVisible: (((suspend (String) -> Boolean)?) -> Unit)? = null,
    selectedSourceCount: Int = 0,
    totalSourceCount: Int = 0,
    onOpenMediaSources: (() -> Unit)? = null
) {
    var layout by remember(defaultLayout) { mutableStateOf(defaultLayout) }
    var sortOption by remember(defaultSort) { mutableStateOf(defaultSort) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    DisposableEffect(Unit) {
        onDispose {
            selectedIds = emptySet()
        }
    }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val gridCornerPx = remember(density) { with(density) { 14.dp.toPx() } }
    val listCornerPx = remember(density) { with(density) { 12.dp.toPx() } }

    val sortedImages = remember(images, sortOption) {
        FileFormatUtils.sortItems(images, sortOption)
    }

    DisposableEffect(layout, sortedImages, onRegisterEnsureThumbnailVisible) {
        val resolver: suspend (String) -> Boolean = { key ->
            val idx = sortedImages.indexOfFirst { it.stableKey == key }
            if (idx < 0) {
                false
            } else if (layout == ViewLayout.GRID) {
                val info = gridState.layoutInfo
                val vpStart = info.viewportStartOffset
                val vpEnd = info.viewportEndOffset
                val vpHeight = (vpEnd - vpStart).coerceAtLeast(1)
                val visibleItem = info.visibleItemsInfo.firstOrNull { it.index == idx }
                val fullyVisible = visibleItem != null &&
                    visibleItem.offset.y >= vpStart &&
                    (visibleItem.offset.y + visibleItem.size.height) <= vpEnd
                if (!fullyVisible) {
                    gridState.scrollToItem(index = idx, scrollOffset = -(vpHeight / 3))
                    withFrameNanos { }
                    withFrameNanos { }
                }
                true
            } else {
                val info = listState.layoutInfo
                val vpStart = info.viewportStartOffset
                val vpEnd = info.viewportEndOffset
                val vpHeight = (vpEnd - vpStart).coerceAtLeast(1)
                val visibleItem = info.visibleItemsInfo.firstOrNull { it.index == idx }
                val fullyVisible = visibleItem != null &&
                    visibleItem.offset >= vpStart &&
                    (visibleItem.offset + visibleItem.size) <= vpEnd
                if (!fullyVisible) {
                    listState.scrollToItem(index = idx, scrollOffset = -(vpHeight / 3))
                    withFrameNanos { }
                    withFrameNanos { }
                }
                true
            }
        }
        onRegisterEnsureThumbnailVisible?.invoke(resolver)
        onDispose { onRegisterEnsureThumbnailVisible?.invoke(null) }
    }

    LaunchedEffect(focusedImageKey, layout) {
        if (focusedImageKey != null) {
            val idx = sortedImages.indexOfFirst { it.stableKey == focusedImageKey }
            if (idx >= 0) {
                if (layout == ViewLayout.GRID) {
                    val isVisible = gridState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                    if (!isVisible) gridState.scrollToItem(idx)
                } else {
                    val isVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                    if (!isVisible) listState.scrollToItem(idx)
                }
            }
        }
    }
    val sortedTotalBytes = remember(sortedImages) { sortedImages.sumOf { it.sizeBytes } }
    val selectionMode = selectedIds.isNotEmpty()
    val selectedItems = remember(sortedImages, selectedIds) {
        sortedImages.filter { it.stableKey in selectedIds }
    }
    val selectedBytes = remember(selectedItems) { selectedItems.sumOf { it.sizeBytes } }

    Box(modifier = Modifier.fillMaxSize().testTag("images_screen")) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Media Gallery",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${sortedImages.size} images • ${FileFormatUtils.formatBytes(sortedTotalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search Media Gallery")
                    }
                    IconButton(onClick = {
                        layout = if (layout == ViewLayout.GRID) ViewLayout.LIST else ViewLayout.GRID
                    }, modifier = Modifier.testTag("images_layout_toggle")) {
                        Icon(
                            imageVector = if (layout == ViewLayout.GRID) Icons.AutoMirrored.Rounded.ViewList else Icons.Outlined.GridView,
                            contentDescription = "Toggle grid or list layout"
                        )
                    }
                    IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("images_sort_button")) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort images")
                        SortDropdownMenu(
                            expanded = showSortMenu,
                            currentSort = sortOption,
                            onDismiss = { showSortMenu = false },
                            onSelect = { sortOption = it }
                        )
                    }
                }
            }

            if (onOpenMediaSources != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MediaSourcesTriggerChip(
                        selectedCount = selectedSourceCount,
                        totalCount = totalSourceCount,
                        onClick = onOpenMediaSources,
                        testTag = "images_media_sources_button"
                    )
                }
            }

            if (!permissions.hasMediaImages && !permissions.hasPartialVisual && !permissions.hasAllFilesAccess) {
                Box(modifier = Modifier.padding(16.dp)) {
                    PermissionBannerCard(
                        title = "Image Access Required",
                        description = "Allow media access to browse, zoom, rotate, share, and safely delete photos on this device.",
                        primaryLabel = "Allow Photos",
                        onPrimaryClick = onRequestPermissions
                    )
                }
            } else if (sortedImages.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.Image,
                    title = "Media Gallery is empty",
                    description = "Photos, screenshots, and supported formats (JPG, PNG, WEBP, GIF, HEIC, BMP, SVG) stored on this device will appear here."
                )
            } else if (layout == ViewLayout.GRID) {
                val bottomInset = contentPadding.calculateBottomPadding() + if (selectionMode) 150.dp else 92.dp
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 110.dp),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 6.dp,
                            bottom = bottomInset
                        ),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(sortedImages, key = { it.stableKey }) { image ->
                            val isSelected = image.stableKey in selectedIds
                            if (onThumbnailDisposed != null) {
                                DisposableEffect(image.stableKey) {
                                    onDispose { onThumbnailDisposed(image.stableKey) }
                                }
                            }
                            val isHiddenForReturn = image.stableKey == hiddenThumbnailKey
                            val gridBorderColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                animationSpec = LocalSlydeMotion.current.buttonSpring(),
                                label = "imagesGridBorder"
                            )
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .slydeGridItemMotion(gridState, image.stableKey)
                                    .then(
                                        if (onThumbnailTargetPositioned != null) {
                                            Modifier.onGloballyPositioned { coords ->
                                                if (!coords.isAttached) return@onGloballyPositioned
                                                onThumbnailTargetPositioned(
                                                    image.stableKey,
                                                    ThumbnailTargetBounds(rectInRoot = coords.boundsInRoot(), cornerRadiusPx = gridCornerPx)
                                                )
                                            }
                                        } else Modifier
                                    )
                                    .graphicsLayer { alpha = if (isHiddenForReturn) 0f else 1f }
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 0.dp,
                                        color = gridBorderColor,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                .combinedClickable(
                                    onClick = {
                                        if (selectionMode) {
                                            selectedIds = if (isSelected) selectedIds - image.stableKey else selectedIds + image.stableKey
                                        } else {
                                            onOpenImage(image, sortedImages)
                                        }
                                    },
                                    onLongClick = {
                                        selectedIds = if (isSelected) selectedIds - image.stableKey else selectedIds + image.stableKey
                                    }
                                )
                        ) {
                            FileThumbnail(
                                item = image,
                                modifier = Modifier.fillMaxSize(),
                                sizePx = 360,
                                cornerRadius = 14.dp
                            )
                            if (image.extension.equals("heic", true) || image.extension.equals("gif", true) || image.extension.equals("svg", true) || image.extension.equals("raw", true)) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = image.extension.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                            if (selectionMode) {
                                SelectionOverlayBadge(
                                    selected = isSelected,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                )
                            }
                        }
                    }
                    }
                    SlydeGridScrollbar(
                        state = gridState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        contentPadding = PaddingValues(top = 6.dp, bottom = bottomInset),
                        testTag = "images_grid_scrollbar"
                    )
                }
            } else {
                val bottomInset = contentPadding.calculateBottomPadding() + if (selectionMode) 150.dp else 92.dp
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = bottomInset
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(sortedImages, key = { it.stableKey }) { image ->
                            val isSelected = image.stableKey in selectedIds
                            var menuExpanded by remember { mutableStateOf(false) }
                            val listBorderColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                animationSpec = LocalSlydeMotion.current.buttonSpring(),
                                label = "imagesListBorder"
                            )
                            GlassCard(
                                cornerRadius = 16.dp,
                                contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                modifier = Modifier
                                    .slydeListItemMotion(listState, image.stableKey)
                                    .border(
                                        width = if (isSelected) 1.5.dp else 0.dp,
                                        color = listBorderColor,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                .combinedClickable(
                                    onClick = {
                                        if (selectionMode) {
                                            selectedIds = if (isSelected) selectedIds - image.stableKey else selectedIds + image.stableKey
                                        } else {
                                            onOpenImage(image, sortedImages)
                                        }
                                    },
                                    onLongClick = {
                                        selectedIds = if (isSelected) selectedIds - image.stableKey else selectedIds + image.stableKey
                                    }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box {
                                    if (onThumbnailDisposed != null) {
                                        DisposableEffect(image.stableKey) {
                                            onDispose { onThumbnailDisposed(image.stableKey) }
                                        }
                                    }
                                    val isHiddenForReturn = image.stableKey == hiddenThumbnailKey
                                    FileThumbnail(
                                        item = image,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .then(
                                                if (onThumbnailTargetPositioned != null) {
                                                    Modifier.onGloballyPositioned { coords ->
                                                        if (!coords.isAttached) return@onGloballyPositioned
                                                        onThumbnailTargetPositioned(
                                                            image.stableKey,
                                                            ThumbnailTargetBounds(rectInRoot = coords.boundsInRoot(), cornerRadiusPx = listCornerPx)
                                                        )
                                                    }
                                                } else Modifier
                                            )
                                            .graphicsLayer { alpha = if (isHiddenForReturn) 0f else 1f },
                                        sizePx = 180,
                                        cornerRadius = 12.dp
                                    )
                                    if (selectionMode) {
                                        SelectionOverlayBadge(
                                            selected = isSelected,
                                            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = image.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (image.extension.isNotEmpty()) FormatTagChip(label = image.extension)
                                        Text(
                                            text = buildString {
                                                append(FileFormatUtils.formatBytes(image.sizeBytes))
                                                if (image.resolutionLabel.isNotEmpty()) append(" • ${image.resolutionLabel}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    Text(
                                        text = FileFormatUtils.formatDate(image.lastModifiedMillis),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        DropdownMenuItem(text = { Text("Info") }, onClick = { menuExpanded = false; onShowInfo(image) })
                                        DropdownMenuItem(text = { Text("Share") }, onClick = { menuExpanded = false; onShareItems(listOf(image)) })
                                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menuExpanded = false; onRenameItem(image) })
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                            onClick = { menuExpanded = false; onDeleteItems(listOf(image)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                    SlydeVerticalScrollbar(
                        state = listState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        contentPadding = PaddingValues(top = 6.dp, bottom = bottomInset),
                        testTag = "images_list_scrollbar"
                    )
                }
            }
        }

        val barMotion = LocalSlydeMotion.current
        AnimatedVisibility(
            visible = selectionMode,
            enter = if (barMotion.effectiveAnimationsEnabled) {
                fadeIn(tween(barMotion.scaledDuration(170), easing = SlydeEasing.EmphasizedDecelerate)) +
                    slideInVertically(tween(barMotion.scaledDuration(200), easing = SlydeEasing.EmphasizedDecelerate)) { it / 2 }
            } else EnterTransition.None,
            exit = if (barMotion.effectiveAnimationsEnabled) {
                fadeOut(tween(barMotion.scaledDuration(140), easing = SlydeEasing.EmphasizedAccelerate)) +
                    slideOutVertically(tween(barMotion.scaledDuration(165), easing = SlydeEasing.EmphasizedAccelerate)) { it / 2 }
            } else ExitTransition.None,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding() + 8.dp)
        ) {
            SelectionActionBar(
                selectedCount = selectedItems.size,
                selectedBytes = selectedBytes,
                onSelectAll = { selectedIds = sortedImages.map { it.stableKey }.toSet() },
                onClear = { selectedIds = emptySet() },
                onShare = { onShareItems(selectedItems) },
                onLock = onLockItems?.let { lockFn ->
                    {
                        val toLock = selectedItems
                        selectedIds = emptySet()
                        lockFn(toLock)
                    }
                },
                onDelete = {
                    val toDelete = selectedItems
                    selectedIds = emptySet()
                    onDeleteItems(toDelete)
                }
            )
        }
    }
}
