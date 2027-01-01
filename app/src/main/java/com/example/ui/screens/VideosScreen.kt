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
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.example.ui.theme.CatVideoColor

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideosScreen(
    videos: List<FileItem>,
    permissions: StoragePermissionsState,
    defaultLayout: ViewLayout,
    defaultSort: SortOption,
    contentPadding: PaddingValues,
    onRequestPermissions: () -> Unit,
    onOpenSearch: () -> Unit,
    onPlayVideo: (FileItem) -> Unit,
    onDeleteItems: (List<FileItem>) -> Unit,
    onShareItems: (List<FileItem>) -> Unit,
    onShowInfo: (FileItem) -> Unit,
    onRenameItem: (FileItem) -> Unit,
    onLockItems: ((List<FileItem>) -> Unit)? = null,
    selectedSourceCount: Int = 0,
    totalSourceCount: Int = 0,
    onOpenMediaSources: (() -> Unit)? = null,
    hiddenThumbnailKey: String? = null,
    onThumbnailTargetPositioned: ((String, ThumbnailTargetBounds) -> Unit)? = null,
    onThumbnailDisposed: ((String) -> Unit)? = null,
    onRegisterEnsureThumbnailVisible: (((suspend (String) -> Boolean)?) -> Unit)? = null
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
    val gridCornerPx = remember(density) { with(density) { 16.dp.toPx() } }
    val listCornerPx = remember(density) { with(density) { 12.dp.toPx() } }

    val sortedVideos = remember(videos, sortOption) {
        FileFormatUtils.sortItems(videos, sortOption)
    }
    DisposableEffect(layout, sortedVideos, onRegisterEnsureThumbnailVisible) {
        val resolver: suspend (String) -> Boolean = { key ->
            val idx = sortedVideos.indexOfFirst { it.stableKey == key }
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
    val sortedTotalBytes = remember(sortedVideos) { sortedVideos.sumOf { it.sizeBytes } }
    val selectionMode = selectedIds.isNotEmpty()
    val selectedItems = remember(sortedVideos, selectedIds) {
        sortedVideos.filter { it.stableKey in selectedIds }
    }
    val selectedBytes = remember(selectedItems) { selectedItems.sumOf { it.sizeBytes } }

    Box(modifier = Modifier.fillMaxSize().testTag("videos_screen")) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Video Player",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${sortedVideos.size} videos • ${FileFormatUtils.formatBytes(sortedTotalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search videos")
                    }
                    IconButton(onClick = {
                        layout = if (layout == ViewLayout.GRID) ViewLayout.LIST else ViewLayout.GRID
                    }) {
                        Icon(
                            imageVector = if (layout == ViewLayout.GRID) Icons.AutoMirrored.Rounded.ViewList else Icons.Outlined.GridView,
                            contentDescription = "Toggle grid or list"
                        )
                    }
                    IconButton(onClick = { showSortMenu = true }) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort videos")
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
                        testTag = "videos_media_sources_button"
                    )
                }
            }

            if (!permissions.hasMediaVideos && !permissions.hasPartialVisual && !permissions.hasAllFilesAccess) {
                Box(modifier = Modifier.padding(16.dp)) {
                    PermissionBannerCard(
                        title = "Video Access Required",
                        description = "Allow video access to browse and play MP4, MOV, MKV, AVI, WEBM, and other device-supported videos with Media3 ExoPlayer.",
                        primaryLabel = "Allow Videos",
                        onPrimaryClick = onRequestPermissions
                    )
                }
            } else if (sortedVideos.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.VideoLibrary,
                    title = "No videos in Video Player",
                    description = "Videos stored on this device (MP4, MOV, MKV, WEBM, 3GP, M4V, TS, etc.) will appear here for universal playback."
                )
            } else if (layout == ViewLayout.GRID) {
                val bottomInset = contentPadding.calculateBottomPadding() + if (selectionMode) 150.dp else 92.dp
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 6.dp,
                            bottom = bottomInset
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(sortedVideos, key = { it.stableKey }) { video ->
                            val isSelected = video.stableKey in selectedIds
                            val qBadge = FileFormatUtils.qualityBadge(video.width, video.height)
                            if (onThumbnailDisposed != null) {
                                DisposableEffect(video.stableKey) {
                                    onDispose { onThumbnailDisposed(video.stableKey) }
                                }
                            }
                            val isHiddenForReturn = video.stableKey == hiddenThumbnailKey
                            val gridBorderColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                animationSpec = LocalSlydeMotion.current.buttonSpring(),
                                label = "videosGridBorder"
                            )
                            Box(
                                modifier = Modifier
                                    .aspectRatio(16f / 11f)
                                    .slydeGridItemMotion(gridState, video.stableKey)
                                    .then(
                                        if (onThumbnailTargetPositioned != null) {
                                            Modifier.onGloballyPositioned { coords ->
                                                if (!coords.isAttached) return@onGloballyPositioned
                                                onThumbnailTargetPositioned(
                                                    video.stableKey,
                                                    ThumbnailTargetBounds(rectInRoot = coords.boundsInRoot(), cornerRadiusPx = gridCornerPx)
                                                )
                                            }
                                        } else Modifier
                                    )
                                    .graphicsLayer { alpha = if (isHiddenForReturn) 0f else 1f }
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 0.dp,
                                        color = gridBorderColor,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                .combinedClickable(
                                    onClick = {
                                        if (selectionMode) {
                                            selectedIds = if (isSelected) selectedIds - video.stableKey else selectedIds + video.stableKey
                                        } else {
                                            onPlayVideo(video)
                                        }
                                    },
                                    onLongClick = {
                                        selectedIds = if (isSelected) selectedIds - video.stableKey else selectedIds + video.stableKey
                                    }
                                )
                        ) {
                            FileThumbnail(
                                item = video,
                                modifier = Modifier.fillMaxSize(),
                                sizePx = 420,
                                cornerRadius = 16.dp,
                                showPlayOverlay = !selectionMode
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                                    .background(
                                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f)))
                                    )
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Column {
                                    Text(
                                        text = video.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = FileFormatUtils.formatBytes(video.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.78f)
                                        )
                                        Text(
                                            text = FileFormatUtils.formatDuration(video.durationMillis),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (video.extension.isNotEmpty()) {
                                    BadgeDark(video.extension.uppercase())
                                }
                                if (qBadge != null) {
                                    BadgeDark(qBadge)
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
                        testTag = "videos_grid_scrollbar"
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
                        items(sortedVideos, key = { it.stableKey }) { video ->
                            val isSelected = video.stableKey in selectedIds
                            var menuExpanded by remember { mutableStateOf(false) }
                            val listBorderColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                animationSpec = LocalSlydeMotion.current.buttonSpring(),
                                label = "videosListBorder"
                            )
                            GlassCard(
                                cornerRadius = 16.dp,
                                contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                modifier = Modifier
                                    .slydeListItemMotion(listState, video.stableKey)
                                    .border(
                                        width = if (isSelected) 1.5.dp else 0.dp,
                                        color = listBorderColor,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                .combinedClickable(
                                    onClick = {
                                        if (selectionMode) {
                                            selectedIds = if (isSelected) selectedIds - video.stableKey else selectedIds + video.stableKey
                                        } else {
                                            onPlayVideo(video)
                                        }
                                    },
                                    onLongClick = {
                                        selectedIds = if (isSelected) selectedIds - video.stableKey else selectedIds + video.stableKey
                                    }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box {
                                    if (onThumbnailDisposed != null) {
                                        DisposableEffect(video.stableKey) {
                                            onDispose { onThumbnailDisposed(video.stableKey) }
                                        }
                                    }
                                    val isHiddenForReturn = video.stableKey == hiddenThumbnailKey
                                    FileThumbnail(
                                        item = video,
                                        modifier = Modifier
                                            .size(width = 84.dp, height = 58.dp)
                                            .then(
                                                if (onThumbnailTargetPositioned != null) {
                                                    Modifier.onGloballyPositioned { coords ->
                                                        if (!coords.isAttached) return@onGloballyPositioned
                                                        onThumbnailTargetPositioned(
                                                            video.stableKey,
                                                            ThumbnailTargetBounds(rectInRoot = coords.boundsInRoot(), cornerRadiusPx = listCornerPx)
                                                        )
                                                    }
                                                } else Modifier
                                            )
                                            .graphicsLayer { alpha = if (isHiddenForReturn) 0f else 1f },
                                        sizePx = 220,
                                        cornerRadius = 12.dp,
                                        showPlayOverlay = !selectionMode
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
                                        text = video.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (video.extension.isNotEmpty()) FormatTagChip(label = video.extension, tint = CatVideoColor)
                                        Text(
                                            text = "${FileFormatUtils.formatDuration(video.durationMillis)} • ${FileFormatUtils.formatBytes(video.sizeBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = buildString {
                                            if (video.resolutionLabel.isNotEmpty()) append("${video.resolutionLabel} • ")
                                            append(FileFormatUtils.formatDate(video.lastModifiedMillis))
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        DropdownMenuItem(text = { Text("Info") }, onClick = { menuExpanded = false; onShowInfo(video) })
                                        DropdownMenuItem(text = { Text("Share") }, onClick = { menuExpanded = false; onShareItems(listOf(video)) })
                                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menuExpanded = false; onRenameItem(video) })
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                            onClick = { menuExpanded = false; onDeleteItems(listOf(video)) }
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
                        testTag = "videos_list_scrollbar"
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
                onSelectAll = { selectedIds = sortedVideos.map { it.stableKey }.toSet() },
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

@Composable
private fun BadgeDark(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.68f))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}
