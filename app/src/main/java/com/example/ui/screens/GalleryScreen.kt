package com.example.ui.screens

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.material.icons.outlined.ViewAgenda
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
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
    var densityLevel by rememberSaveable { mutableStateOf(GalleryDensityLevel.fromGridColumns(gridColumns)) }
    var pendingAnchorKey by remember { mutableStateOf<String?>(null) }
    var densityBadgeVisible by remember { mutableStateOf(false) }
    var densityBadgeTick by remember { mutableIntStateOf(0) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedIds by remember(activeTab, selectedBucket) { mutableStateOf<Set<String>>(emptySet()) }
    DisposableEffect(Unit) {
        onDispose {
            selectedIds = emptySet()
        }
    }

    LaunchedEffect(densityBadgeTick) {
        if (densityBadgeTick > 0) {
            densityBadgeVisible = true
            delay(1100L)
            densityBadgeVisible = false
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
        FileFormatUtils.sortItems(base, sortOption).distinctBy { it.stableKey }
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
        FileFormatUtils.sortItems(base, sortOption).distinctBy { it.stableKey }
    }

    val imageGridEntries = remember(filteredImages, sortOption) {
        buildGalleryGridEntries(filteredImages, sortOption)
    }
    val videoGridEntries = remember(filteredVideos, sortOption) {
        buildGalleryGridEntries(filteredVideos, sortOption)
    }

    val activeItems = if (activeTab == 0) filteredImages else filteredVideos
    val activeGridEntries = if (activeTab == 0) imageGridEntries else videoGridEntries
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

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val density = LocalDensity.current
    val gridCornerPx = remember(density, densityLevel) {
        with(density) { densityLevel.cornerRadiusDp.dp.toPx() }
    }
    val listCornerPx = remember(density) { with(density) { 12.dp.toPx() } }

    val switchDensityAnchored: (GalleryDensityLevel) -> Unit = { next ->
        if (next != densityLevel) {
            val activeGrid = if (activeTab == 0) imageGridState else videoGridState
            val visibleIdx = activeGrid.layoutInfo.visibleItemsInfo.map { it.index }
            pendingAnchorKey = findFirstVisibleMediaKey(activeGridEntries, visibleIdx)
            densityLevel = next
            densityBadgeTick++
            onGridColumnsChange(next.toPreferenceColumns())
        }
    }

    // Preserve visible photo position whenever the user switches density (pinch or tap)
    LaunchedEffect(densityLevel, activeTab, activeGridEntries) {
        val anchor = pendingAnchorKey ?: return@LaunchedEffect
        val targetIdx = findGridEntryIndexByKey(activeGridEntries, anchor)
        if (targetIdx >= 0) {
            val activeGrid = if (activeTab == 0) imageGridState else videoGridState
            activeGrid.scrollToItem(targetIdx)
        }
        pendingAnchorKey = null
    }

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
        imageGridEntries,
        videoGridEntries,
        onRegisterEnsureThumbnailVisible
    ) {
        val resolver: suspend (String) -> Boolean = { key ->
            val onOverview = (activeTab == 0 && imageFilter == ImageFilter.ALBUMS && selectedBucket == null) ||
                (activeTab == 1 && videoFilter == VideoFilter.FOLDERS && selectedBucket == null)
            if (onOverview) {
                false
            } else if (layout == ViewLayout.GRID) {
                val entries = if (activeTab == 0) imageGridEntries else videoGridEntries
                val idx = findGridEntryIndexByKey(entries, key)
                if (idx < 0) {
                    false
                } else {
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
                }
            } else {
                val targetList = if (activeTab == 0) filteredImages else filteredVideos
                val idx = targetList.indexOfFirst { it.stableKey == key }
                if (idx < 0) {
                    false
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
    LaunchedEffect(focusedImageKey, activeTab, layout, imageGridEntries) {
        if (focusedImageKey != null && activeTab == 0) {
            if (layout == ViewLayout.GRID) {
                val idx = findGridEntryIndexByKey(imageGridEntries, focusedImageKey)
                if (idx >= 0) {
                    val isVisible = imageGridState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                    if (!isVisible) imageGridState.scrollToItem(idx)
                }
            } else {
                val idx = filteredImages.indexOfFirst { it.stableKey == focusedImageKey }
                if (idx >= 0) {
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
                            if (densityLevel == GalleryDensityLevel.FOCUS) {
                                layout = ViewLayout.LIST
                            } else {
                                switchDensityAnchored(densityLevel.nextCycle())
                            }
                        } else {
                            layout = ViewLayout.GRID
                            switchDensityAnchored(GalleryDensityLevel.STANDARD)
                        }
                    },
                    modifier = Modifier.testTag("gallery_layout_toggle")
                ) {
                    Icon(
                        imageVector = when {
                            layout == ViewLayout.LIST -> Icons.AutoMirrored.Rounded.ViewList
                            densityLevel == GalleryDensityLevel.WIDE || densityLevel == GalleryDensityLevel.FOCUS -> Icons.Outlined.ViewAgenda
                            else -> Icons.Outlined.GridView
                        },
                        contentDescription = "Cycle gallery density (${densityLevel.label}) or list layout"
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
                if (layout == ViewLayout.GRID) {
                    FilterChip(
                        selected = densityLevel == GalleryDensityLevel.WIDE || densityLevel == GalleryDensityLevel.FOCUS,
                        onClick = {
                            val next = if (densityLevel == GalleryDensityLevel.WIDE) {
                                GalleryDensityLevel.FOCUS
                            } else if (densityLevel == GalleryDensityLevel.FOCUS) {
                                GalleryDensityLevel.STANDARD
                            } else {
                                GalleryDensityLevel.WIDE
                            }
                            switchDensityAnchored(next)
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (densityLevel == GalleryDensityLevel.WIDE || densityLevel == GalleryDensityLevel.FOCUS) {
                                    Icons.Outlined.ViewAgenda
                                } else {
                                    Icons.Outlined.GridView
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(densityLevel.label) },
                        modifier = Modifier.testTag("gallery_density_chip")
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
                val isVideoTab = activeTab == 1
                val cols = densityLevel.columnsFor(isVideo = isVideoTab, isLandscape = isLandscape)
                val activeGridState = if (activeTab == 0) imageGridState else videoGridState
                val bottomInset = contentPadding.calculateBottomPadding() + if (selectionMode) 156.dp else 104.dp
                val cellCorner = densityLevel.cornerRadiusDp.dp
                val cellAspect = densityLevel.aspectRatioFor(isVideo = isVideoTab)
                val thumbSize = densityLevel.thumbSizePx
                var rawPinchScale by remember { mutableFloatStateOf(1f) }
                val animatedPinchScale by animateFloatAsState(
                    targetValue = rawPinchScale.coerceIn(0.94f, 1.06f),
                    animationSpec = tween(durationMillis = 120),
                    label = "galleryPinchScale"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(densityLevel, activeTab, activeGridEntries) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var cumulativeZoom = 1f
                                var isPinching = false
                                try {
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressedCount = event.changes.count { it.pressed }
                                        if (pressedCount >= 2) {
                                            isPinching = true
                                            val zoomChange = event.calculateZoom()
                                            if (zoomChange.isFinite() && zoomChange > 0f) {
                                                cumulativeZoom *= zoomChange
                                                rawPinchScale = cumulativeZoom.coerceIn(0.90f, 1.12f)
                                                if (cumulativeZoom >= 1.24f) {
                                                    val next = densityLevel.zoomIn()
                                                    if (next != densityLevel) {
                                                        switchDensityAnchored(next)
                                                    }
                                                    cumulativeZoom = 1f
                                                    rawPinchScale = 1f
                                                } else if (cumulativeZoom <= 0.80f) {
                                                    val next = densityLevel.zoomOut()
                                                    if (next != densityLevel) {
                                                        switchDensityAnchored(next)
                                                    }
                                                    cumulativeZoom = 1f
                                                    rawPinchScale = 1f
                                                }
                                            }
                                            event.changes.forEach { if (it.pressed) it.consume() }
                                        } else if (isPinching) {
                                            // Second finger lifted -> stop pinch smoothly
                                            rawPinchScale = 1f
                                        }
                                    } while (event.changes.any { it.pressed })
                                } finally {
                                    rawPinchScale = 1f
                                }
                            }
                        }
                        .testTag("gallery_grid_container")
                ) {
                    LazyVerticalGrid(
                        state = activeGridState,
                        columns = GridCells.Fixed(cols),
                        contentPadding = PaddingValues(
                            start = densityLevel.horizontalPaddingDp.dp,
                            end = densityLevel.horizontalPaddingDp.dp,
                            top = 4.dp,
                            bottom = bottomInset
                        ),
                        horizontalArrangement = Arrangement.spacedBy(densityLevel.spacingDp.dp),
                        verticalArrangement = Arrangement.spacedBy(densityLevel.spacingDp.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = animatedPinchScale
                                scaleY = animatedPinchScale
                            }
                            .testTag("gallery_grid")
                    ) {
                        items(
                            items = activeGridEntries,
                            key = { entry -> entry.entryKey },
                            contentType = { entry ->
                                if (entry is GalleryGridEntry.SectionHeader) "section_header" else "media_tile"
                            },
                            span = { entry ->
                                if (entry is GalleryGridEntry.SectionHeader) {
                                    GridItemSpan(maxLineSpan)
                                } else {
                                    GridItemSpan(1)
                                }
                            }
                        ) { entry ->
                            when (entry) {
                                is GalleryGridEntry.SectionHeader -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = if (densityLevel.horizontalPaddingDp < 8f) 12.dp else 4.dp,
                                                end = if (densityLevel.horizontalPaddingDp < 8f) 12.dp else 4.dp,
                                                top = 12.dp,
                                                bottom = 4.dp
                                            )
                                            .animateItem(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${entry.count}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                is GalleryGridEntry.MediaItem -> {
                                    val item = entry.item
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
                                            .aspectRatio(cellAspect)
                                            .animateItem()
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
                                            .clip(RoundedCornerShape(cellCorner))
                                            .border(
                                                width = if (isSelected) 2.5.dp else 0.dp,
                                                color = selectionBorderColor,
                                                shape = RoundedCornerShape(cellCorner)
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
                                            cornerRadius = cellCorner,
                                            sizePx = thumbSize
                                        )
                                        if (activeTab == 1) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .align(Alignment.BottomCenter)
                                                    .background(
                                                        Brush.verticalGradient(
                                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                                        )
                                                    )
                                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = FileFormatUtils.formatDuration(item.durationMillis),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                    if (densityLevel.showWideOverlay) {
                                                        Text(
                                                            text = item.name,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White.copy(alpha = 0.85f),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.padding(start = 8.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(if (densityLevel == GalleryDensityLevel.WIDE || densityLevel == GalleryDensityLevel.FOCUS) 40.dp else 30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.48f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.PlayArrow,
                                                    contentDescription = "Play",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(if (densityLevel == GalleryDensityLevel.WIDE || densityLevel == GalleryDensityLevel.FOCUS) 24.dp else 18.dp)
                                                )
                                            }
                                        } else if (densityLevel == GalleryDensityLevel.FOCUS && !selectionMode) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .align(Alignment.BottomCenter)
                                                    .background(
                                                        Brush.verticalGradient(
                                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f))
                                                        )
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = item.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White.copy(alpha = 0.92f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (selectionMode) {
                                            SelectionOverlayBadge(
                                                selected = isSelected,
                                                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                            )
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
                        }
                    }
                    // Subtle density pill shown briefly while pinching or cycling modes
                    androidx.compose.animation.AnimatedVisibility(
                        visible = densityBadgeVisible,
                        enter = fadeIn(tween(130)) + scaleIn(tween(130), initialScale = 0.92f),
                        exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.94f),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                            .testTag("gallery_density_indicator")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.90f),
                            shadowElevation = 4.dp
                        ) {
                            Text(
                                text = "${densityLevel.label} • $cols cols",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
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
