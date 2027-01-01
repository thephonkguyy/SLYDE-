package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.MediaSourceKind
import com.example.model.SortOption
import com.example.model.StoragePermissionsState
import com.example.model.ViewLayout
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileThumbnail
import com.example.ui.components.FormatTagChip
import com.example.ui.components.GlassCard
import com.example.ui.components.MediaSourcesTriggerChip
import com.example.ui.components.ObsidianSegmentedControl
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
import com.example.ui.theme.StatusDelete

private enum class ImageFilter(val label: String) {
    ALL("All Photos"),
    ALBUMS("Albums"),
    SCREENSHOTS("Screenshots"),
    RECENT("Recent"),
    LARGE("Large"),
    FAVORITES("Favorites")
}

private enum class VideoFilter(val label: String) {
    ALL("All Videos"),
    RECENT("Recent"),
    LARGE("Large"),
    LONG("Long"),
    FOLDERS("Folders")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    images: List<FileItem>,
    videos: List<FileItem>,
    favoriteUris: Set<String>,
    permissions: StoragePermissionsState,
    defaultLayout: ViewLayout,
    defaultSort: SortOption,
    gridColumns: Int,
    contentPadding: PaddingValues,
    initialTab: Int = 0,
    onRequestPermissions: () -> Unit,
    onOpenSearch: (isVideo: Boolean) -> Unit,
    onOpenImage: (FileItem, List<FileItem>) -> Unit,
    onPlayVideo: (FileItem) -> Unit,
    onToggleFavorite: (FileItem) -> Unit,
    onGridColumnsChange: (Int) -> Unit,
    onDeleteItems: (List<FileItem>) -> Unit,
    onShareItems: (List<FileItem>) -> Unit,
    onShowInfo: (FileItem) -> Unit,
    onRenameItem: (FileItem) -> Unit,
    onLockItems: ((List<FileItem>) -> Unit)? = null,
    focusedImageKey: String? = null,
    hiddenThumbnailKey: String? = null,
    onThumbnailPositioned: ((String, Rect) -> Unit)? = null,
    onThumbnailTargetPositioned: ((String, ThumbnailTargetBounds) -> Unit)? = null,
    onThumbnailDisposed: ((String) -> Unit)? = null,
    onRegisterEnsureThumbnailVisible: (((suspend (String) -> Boolean)?) -> Unit)? = null,
    selectedPhotoSourceCount: Int = 0,
    totalPhotoSourceCount: Int = 0,
    selectedVideoSourceCount: Int = 0,
    totalVideoSourceCount: Int = 0,
    onOpenMediaSources: ((MediaSourceKind) -> Unit)? = null
) {
    var activeTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab) }
    var imageFilter by rememberSaveable { mutableStateOf(ImageFilter.ALL) }
    var videoFilter by rememberSaveable { mutableStateOf(VideoFilter.ALL) }
    var selectedBucket by rememberSaveable { mutableStateOf<String?>(null) }

    var layout by remember(defaultLayout) { mutableStateOf(defaultLayout) }
    var sortOption by remember(defaultSort) { mutableStateOf(defaultSort) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedIds by remember(activeTab, selectedBucket) { mutableStateOf<Set<String>>(emptySet()) }
    DisposableEffect(Unit) {
        onDispose {
            selectedIds = emptySet()
        }
    }

    BackHandler(enabled = selectedBucket != null) {
        selectedBucket = null
    }

    val filteredImages = remember(images, imageFilter, favoriteUris, sortOption, selectedBucket) {
        val base = when (imageFilter) {
            ImageFilter.ALL -> images
            ImageFilter.ALBUMS -> if (selectedBucket != null) images.filter { it.bucketName == selectedBucket } else images
            ImageFilter.SCREENSHOTS -> images.filter {
                it.bucketName?.contains("screenshot", ignoreCase = true) == true ||
                    it.name.contains("screenshot", ignoreCase = true)
            }
            ImageFilter.RECENT -> images.sortedByDescending { it.lastModifiedMillis }.take(80)
            ImageFilter.LARGE -> images.filter { it.sizeBytes >= 2L * 1024 * 1024 }.ifEmpty {
                images.sortedByDescending { it.sizeBytes }.take(50)
            }
            ImageFilter.FAVORITES -> images.filter { it.uri.toString() in favoriteUris }
        }
        FileFormatUtils.sortItems(base, sortOption)
    }

    val filteredVideos = remember(videos, videoFilter, sortOption, selectedBucket) {
        val base = when (videoFilter) {
            VideoFilter.ALL -> videos
            VideoFilter.RECENT -> videos.sortedByDescending { it.lastModifiedMillis }.take(60)
            VideoFilter.LARGE -> videos.filter { it.sizeBytes >= 25L * 1024 * 1024 }.ifEmpty {
                videos.sortedByDescending { it.sizeBytes }.take(40)
            }
            VideoFilter.LONG -> videos.filter { it.durationMillis >= 60_000L }.ifEmpty {
                videos.sortedByDescending { it.durationMillis }.take(40)
            }
            VideoFilter.FOLDERS -> if (selectedBucket != null) videos.filter { it.bucketName == selectedBucket } else videos
        }
        FileFormatUtils.sortItems(base, sortOption)
    }

    val activeItems = if (activeTab == 0) filteredImages else filteredVideos
    val activeTotalBytes = remember(activeItems) { activeItems.sumOf { it.sizeBytes } }
    val selectionMode = selectedIds.isNotEmpty()
    val selectedItems = remember(activeItems, selectedIds) {
        activeItems.filter { it.stableKey in selectedIds }
    }
    val selectedBytes = remember(selectedItems) { selectedItems.sumOf { it.sizeBytes } }

    val imageGridState = rememberLazyGridState()
    val videoGridState = rememberLazyGridState()
    val imageListState = rememberLazyListState()
    val videoListState = rememberLazyListState()
    val albumGridState = rememberLazyGridState()
    val videoFolderListState = rememberLazyListState()

    val density = LocalDensity.current
    val gridCornerPx = remember(density) { with(density) { 14.dp.toPx() } }
    val listCornerPx = remember(density) { with(density) { 12.dp.toPx() } }

    // Register an on-demand visibility resolver for both Photos and Videos tabs so opening/closing
    // preserves exact scroll offset when the thumbnail is already visible, and scrolls ONLY when the
    // target item is outside the viewport (waiting for layout before returning bounds).
    DisposableEffect(
        activeTab,
        layout,
        imageFilter,
        videoFilter,
        selectedBucket,
        filteredImages,
        filteredVideos,
        onRegisterEnsureThumbnailVisible
    ) {
        val resolver: suspend (String) -> Boolean = { key ->
            val onOverview = (activeTab == 0 && imageFilter == ImageFilter.ALBUMS && selectedBucket == null) ||
                (activeTab == 1 && videoFilter == VideoFilter.FOLDERS && selectedBucket == null)
            if (onOverview) {
                false
            } else {
                val targetList = if (activeTab == 0) filteredImages else filteredVideos
                val idx = targetList.indexOfFirst { it.stableKey == key }
                if (idx < 0) {
                    false
                } else if (layout == ViewLayout.GRID) {
                    val activeGrid = if (activeTab == 0) imageGridState else videoGridState
                    val info = activeGrid.layoutInfo
                    val vpStart = info.viewportStartOffset
                    val vpEnd = info.viewportEndOffset
                    val vpHeight = (vpEnd - vpStart).coerceAtLeast(1)
                    val visibleItem = info.visibleItemsInfo.firstOrNull { it.index == idx }
                    val fullyVisible = visibleItem != null &&
                        visibleItem.offset.y >= vpStart &&
                        (visibleItem.offset.y + visibleItem.size.height) <= vpEnd
                    if (!fullyVisible) {
                        val centerOffset = -(vpHeight / 3)
                        activeGrid.scrollToItem(index = idx, scrollOffset = centerOffset)
                        withFrameNanos { }
                        withFrameNanos { }
                    }
                    true
                } else {
                    val activeList = if (activeTab == 0) imageListState else videoListState
                    val info = activeList.layoutInfo
                    val vpStart = info.viewportStartOffset
                    val vpEnd = info.viewportEndOffset
                    val vpHeight = (vpEnd - vpStart).coerceAtLeast(1)
                    val visibleItem = info.visibleItemsInfo.firstOrNull { it.index == idx }
                    val fullyVisible = visibleItem != null &&
                        visibleItem.offset >= vpStart &&
                        (visibleItem.offset + visibleItem.size) <= vpEnd
                    if (!fullyVisible) {
                        val centerOffset = -(vpHeight / 3)
                        activeList.scrollToItem(index = idx, scrollOffset = centerOffset)
                        withFrameNanos { }
                        withFrameNanos { }
                    }
                    true
                }
            }
        }
        onRegisterEnsureThumbnailVisible?.invoke(resolver)
        onDispose { onRegisterEnsureThumbnailVisible?.invoke(null) }
    }

    // Ensure the photo last viewed in ImageViewer stays visible in the gallery without resetting scroll
    LaunchedEffect(focusedImageKey, activeTab, layout) {
        if (focusedImageKey != null && activeTab == 0) {
            val idx = filteredImages.indexOfFirst { it.stableKey == focusedImageKey }
            if (idx >= 0) {
                if (layout == ViewLayout.GRID) {
                    val isVisible = imageGridState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                    if (!isVisible) imageGridState.scrollToItem(idx)
                } else {
                    val isVisible = imageListState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                    if (!isVisible) imageListState.scrollToItem(idx)
                }
            }
        }
    }

    val imageBuckets = remember(images) {
        images.groupBy { it.bucketName ?: "Other" }
            .map { (name, list) -> Triple(name, list.size, list.firstOrNull()) }
            .sortedByDescending { it.second }
    }
    val videoBuckets = remember(videos) {
        videos.groupBy { it.bucketName ?: "Other" }
            .map { (name, list) -> Triple(name, list.size, list.firstOrNull()) }
            .sortedByDescending { it.second }
    }

    Box(modifier = Modifier.fillMaxSize().testTag("gallery_screen")) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedBucket ?: "Media Gallery",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${activeItems.size} items • ${FileFormatUtils.formatBytes(activeTotalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onOpenSearch(activeTab == 1) }) {
                    Icon(Icons.Outlined.Search, contentDescription = "Search Media Gallery")
                }
                IconButton(
                    onClick = {
                        if (layout == ViewLayout.GRID) {
                            val nextCols = when (gridColumns) {
                                2 -> 3
                                3 -> 4
                                else -> 0 // switch to list
                            }
                            if (nextCols == 0) layout = ViewLayout.LIST else onGridColumnsChange(nextCols)
                        } else {
                            layout = ViewLayout.GRID
                            onGridColumnsChange(2)
                        }
                    },
                    modifier = Modifier.testTag("gallery_layout_toggle")
                ) {
                    Icon(
                        imageVector = if (layout == ViewLayout.GRID) Icons.Outlined.GridView else Icons.AutoMirrored.Rounded.ViewList,
                        contentDescription = "Cycle grid size or list layout"
                    )
                }
                IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("gallery_sort_button")) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort gallery")
                    SortDropdownMenu(
                        expanded = showSortMenu,
                        currentSort = sortOption,
                        onDismiss = { showSortMenu = false },
                        onSelect = { sortOption = it }
                    )
                }
            }

            // Images | Videos Segmented Control
            ObsidianSegmentedControl(
                options = listOf("Images (${images.size})", "Videos (${videos.size})"),
                selectedIndex = activeTab,
                onSelect = {
                    activeTab = it
                    selectedBucket = null
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("gallery_segment_control")
            )

            // Sub-filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onOpenMediaSources != null) {
                    MediaSourcesTriggerChip(
                        selectedCount = if (activeTab == 0) selectedPhotoSourceCount else selectedVideoSourceCount,
                        totalCount = if (activeTab == 0) totalPhotoSourceCount else totalVideoSourceCount,
                        onClick = {
                            onOpenMediaSources(if (activeTab == 0) MediaSourceKind.PHOTO else MediaSourceKind.VIDEO)
                        },
                        testTag = "gallery_media_sources_button"
                    )
                }
                if (activeTab == 0) {
                    ImageFilter.entries.forEach { f ->
                        FilterChip(
                            selected = imageFilter == f,
                            onClick = {
                                imageFilter = f
                                selectedBucket = null
                            },
                            label = { Text(f.label) }
                        )
                    }
                } else {
                    VideoFilter.entries.forEach { f ->
                        FilterChip(
                            selected = videoFilter == f,
                            onClick = {
                                videoFilter = f
                                selectedBucket = null
                            },
                            label = { Text(f.label) }
                        )
                    }
                }
            }

            // Permissions gate
            val hasAccess = if (activeTab == 0) {
                permissions.hasMediaImages || permissions.hasPartialVisual || permissions.hasAllFilesAccess
            } else {
                permissions.hasMediaVideos || permissions.hasPartialVisual || permissions.hasAllFilesAccess
            }

            if (!hasAccess) {
                Box(modifier = Modifier.padding(16.dp)) {
                    PermissionBannerCard(
                        title = if (activeTab == 0) "Image Access Required" else "Video Access Required",
                        description = "Grant local media access to browse, preview, favorite, share, and safely clean files on this device.",
                        primaryLabel = "Allow Access",
                        onPrimaryClick = onRequestPermissions
                    )
                }
            } else if (activeTab == 0 && imageFilter == ImageFilter.ALBUMS && selectedBucket == null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        state = albumGridState,
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = contentPadding.calculateBottomPadding() + 104.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(imageBuckets, key = { it.first }) { (album, count, cover) ->
                            GlassCard(
                                modifier = Modifier.slydeGridItemMotion(albumGridState, album),
                                cornerRadius = 18.dp,
                                onClick = { selectedBucket = album },
                                contentPadding = PaddingValues(8.dp)
                            ) {
                                if (cover != null) {
                                    FileThumbnail(item = cover, modifier = Modifier.fillMaxWidth().aspectRatio(1.25f), cornerRadius = 12.dp, sizePx = 280)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(album, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("$count photos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    SlydeGridScrollbar(
                        state = albumGridState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        contentPadding = PaddingValues(top = 6.dp, bottom = contentPadding.calculateBottomPadding() + 104.dp),
                        testTag = "gallery_album_scrollbar"
                    )
                }
            } else if (activeTab == 1 && videoFilter == VideoFilter.FOLDERS && selectedBucket == null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = videoFolderListState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = contentPadding.calculateBottomPadding() + 104.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(videoBuckets, key = { it.first }) { (folder, count, _) ->
                            GlassCard(
                                modifier = Modifier.slydeListItemMotion(videoFolderListState, folder),
                                cornerRadius = 16.dp,
                                onClick = { selectedBucket = folder },
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Outlined.Folder, contentDescription = null, tint = CatVideoColor, modifier = Modifier.size(24.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(folder, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("$count videos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    SlydeVerticalScrollbar(
                        state = videoFolderListState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        contentPadding = PaddingValues(top = 6.dp, bottom = contentPadding.calculateBottomPadding() + 104.dp),
                        testTag = "gallery_folder_scrollbar"
                    )
                }
            } else if (activeItems.isEmpty()) {
                EmptyStateView(
                    icon = if (activeTab == 0) Icons.Outlined.Image else Icons.Outlined.VideoLibrary,
                    title = if (activeTab == 0 && imageFilter == ImageFilter.FAVORITES) "No favorites yet" else "No media in Media Gallery",
                    description = if (activeTab == 0 && imageFilter == ImageFilter.FAVORITES) {
                        "Tap the heart icon on any photo to keep it in your local Favorites collection."
                    } else {
                        "Accessible photos and videos on this device will appear in Media Gallery automatically."
                    }
                )
            } else if (layout == ViewLayout.GRID) {
                val cols = if (activeTab == 1) gridColumns.coerceAtMost(3) else gridColumns.coerceIn(2, 4)
                val activeGridState = if (activeTab == 0) imageGridState else videoGridState
                val bottomInset = contentPadding.calculateBottomPadding() + if (selectionMode) 156.dp else 104.dp
                var pinchScale by remember { mutableFloatStateOf(1f) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(gridColumns) {
                            detectTransformGestures { _, _, zoom, _ ->
                                pinchScale *= zoom
                                if (pinchScale > 1.25f) {
                                    val newCols = (gridColumns - 1).coerceIn(2, 5)
                                    if (newCols != gridColumns) {
                                        onGridColumnsChange(newCols)
                                    }
                                    pinchScale = 1f
                                } else if (pinchScale < 0.80f) {
                                    val newCols = (gridColumns + 1).coerceIn(2, 5)
                                    if (newCols != gridColumns) {
                                        onGridColumnsChange(newCols)
                                    }
                                    pinchScale = 1f
                                }
                            }
                        }
                ) {
                    LazyVerticalGrid(
                        state = activeGridState,
                        columns = GridCells.Fixed(cols),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 4.dp,
                            bottom = bottomInset
                        ),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(activeItems, key = { it.stableKey }) { item ->
                            val isSelected = item.stableKey in selectedIds
                            val isFav = item.uri.toString() in favoriteUris
                            if (onThumbnailDisposed != null) {
                                DisposableEffect(item.stableKey) {
                                    onDispose { onThumbnailDisposed(item.stableKey) }
                                }
                            }
                            val isHiddenForReturn = item.stableKey == hiddenThumbnailKey
                            val selectionBorderColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                animationSpec = LocalSlydeMotion.current.buttonSpring(),
                                label = "gallerySelectionBorder"
                            )
                            Box(
                                modifier = Modifier
                                    .aspectRatio(if (activeTab == 0) 1f else 1.35f)
                                    .slydeGridItemMotion(activeGridState, item.stableKey)
                                    .then(
                                        if (onThumbnailPositioned != null || onThumbnailTargetPositioned != null) {
                                            Modifier.onGloballyPositioned { coords ->
                                                if (!coords.isAttached) return@onGloballyPositioned
                                                val bounds = coords.boundsInRoot()
                                                onThumbnailPositioned?.invoke(item.stableKey, bounds)
                                                onThumbnailTargetPositioned?.invoke(
                                                    item.stableKey,
                                                    ThumbnailTargetBounds(rectInRoot = bounds, cornerRadiusPx = gridCornerPx)
                                                )
                                            }
                                        } else Modifier
                                    )
                                    .graphicsLayer {
                                        alpha = if (isHiddenForReturn) 0f else 1f
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 0.dp,
                                        color = selectionBorderColor,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                .combinedClickable(
                                    onClick = {
                                        if (selectionMode) {
                                            selectedIds = if (isSelected) selectedIds - item.stableKey else selectedIds + item.stableKey
                                        } else {
                                            if (activeTab == 0) onOpenImage(item, activeItems) else onPlayVideo(item)
                                        }
                                    },
                                    onLongClick = { selectedIds = selectedIds + item.stableKey }
                                )
                        ) {
                            FileThumbnail(
                                item = item,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 14.dp,
                                sizePx = if (cols >= 4) 220 else 360
                            )
                            if (activeTab == 1) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.BottomCenter)
                                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = FileFormatUtils.formatDuration(item.durationMillis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.48f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (selectionMode) {
                                SelectionOverlayBadge(selected = isSelected, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                            } else if (isFav && activeTab == 0) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = "Favorite",
                                    tint = StatusDelete,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(16.dp)
                                )
                            }
                        }
                    }
                    }
                    SlydeGridScrollbar(
                        state = activeGridState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        contentPadding = PaddingValues(top = 4.dp, bottom = bottomInset),
                        testTag = "gallery_grid_scrollbar"
                    )
                }
            } else {
                val activeListState = if (activeTab == 0) imageListState else videoListState
                val bottomInset = contentPadding.calculateBottomPadding() + if (selectionMode) 156.dp else 104.dp
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = activeListState,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = bottomInset
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(activeItems, key = { it.stableKey }) { item ->
                            val isSelected = item.stableKey in selectedIds
                            val isFav = item.uri.toString() in favoriteUris
                            var menuExpanded by remember { mutableStateOf(false) }
                            GlassCard(
                                cornerRadius = 16.dp,
                                contentPadding = PaddingValues(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .slydeListItemMotion(activeListState, item.stableKey)
                                    .combinedClickable(
                                    onClick = {
                                        if (selectionMode) {
                                            selectedIds = if (isSelected) selectedIds - item.stableKey else selectedIds + item.stableKey
                                        } else {
                                            if (activeTab == 0) onOpenImage(item, activeItems) else onPlayVideo(item)
                                        }
                                    },
                                    onLongClick = { selectedIds = selectedIds + item.stableKey }
                                )
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (onThumbnailDisposed != null) {
                                    DisposableEffect(item.stableKey) {
                                        onDispose { onThumbnailDisposed(item.stableKey) }
                                    }
                                }
                                val isHiddenForReturn = item.stableKey == hiddenThumbnailKey
                                FileThumbnail(
                                    item = item,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .then(
                                            if (onThumbnailPositioned != null || onThumbnailTargetPositioned != null) {
                                                Modifier.onGloballyPositioned { coords ->
                                                    if (!coords.isAttached) return@onGloballyPositioned
                                                    val bounds = coords.boundsInRoot()
                                                    onThumbnailPositioned?.invoke(item.stableKey, bounds)
                                                    onThumbnailTargetPositioned?.invoke(
                                                        item.stableKey,
                                                        ThumbnailTargetBounds(rectInRoot = bounds, cornerRadiusPx = listCornerPx)
                                                    )
                                                }
                                            } else Modifier
                                        )
                                        .graphicsLayer {
                                            alpha = if (isHiddenForReturn) 0f else 1f
                                        },
                                    cornerRadius = 12.dp,
                                    sizePx = 180,
                                    showPlayOverlay = activeTab == 1
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = buildString {
                                            append(FileFormatUtils.formatBytes(item.sizeBytes))
                                            if (item.durationMillis > 0L) append(" • ${FileFormatUtils.formatDuration(item.durationMillis)}")
                                            else if (item.resolutionLabel.isNotEmpty()) append(" • ${item.resolutionLabel}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selectionMode) {
                                    SelectionOverlayBadge(selected = isSelected)
                                } else {
                                    if (activeTab == 0) {
                                        IconButton(onClick = { onToggleFavorite(item) }) {
                                            Icon(
                                                imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                                contentDescription = "Toggle favorite",
                                                tint = if (isFav) StatusDelete else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Box {
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(Icons.Rounded.MoreVert, contentDescription = "More options", modifier = Modifier.size(20.dp))
                                        }
                                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                            DropdownMenuItem(text = { Text("Info") }, onClick = { menuExpanded = false; onShowInfo(item) })
                                            DropdownMenuItem(text = { Text("Share") }, onClick = { menuExpanded = false; onShareItems(listOf(item)) })
                                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menuExpanded = false; onRenameItem(item) })
                                            DropdownMenuItem(text = { Text("Delete", color = StatusDelete) }, onClick = { menuExpanded = false; onDeleteItems(listOf(item)) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                    SlydeVerticalScrollbar(
                        state = activeListState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        contentPadding = PaddingValues(top = 4.dp, bottom = bottomInset),
                        testTag = "gallery_list_scrollbar"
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
                .padding(bottom = contentPadding.calculateBottomPadding() + 78.dp)
        ) {
            SelectionActionBar(
                selectedCount = selectedItems.size,
                selectedBytes = selectedBytes,
                onSelectAll = { selectedIds = activeItems.mapTo(HashSet()) { it.stableKey } },
                onClear = { selectedIds = emptySet() },
                onShare = { onShareItems(selectedItems); selectedIds = emptySet() },
                onLock = onLockItems?.let { lockFn ->
                    {
                        val toLock = selectedItems
                        selectedIds = emptySet()
                        lockFn(toLock)
                    }
                },
                onDelete = { onDeleteItems(selectedItems); selectedIds = emptySet() }
            )
        }
    }
}
