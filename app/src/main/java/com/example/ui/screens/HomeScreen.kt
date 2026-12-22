package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PieChartOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.unit.sp
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.StorageAnalyticsSnapshot
import com.example.model.StoragePermissionsState
import com.example.model.StorageStats
import com.example.model.VaultAccessMethod
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.FileThumbnail
import com.example.ui.components.GlassCard
import com.example.ui.components.PermissionBannerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StorageRingGauge
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.CatApkColor
import com.example.ui.theme.CatAudioColor
import com.example.ui.theme.CatDocumentColor
import com.example.ui.theme.CatImageColor
import com.example.ui.theme.CatOtherColor
import com.example.ui.theme.CatVideoColor
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.StatusDelete
import com.example.ui.theme.StatusKeep
import com.example.ui.theme.StatusWarning
import java.util.Calendar

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    stats: StorageStats,
    analytics: StorageAnalyticsSnapshot,
    permissions: StoragePermissionsState,
    recentFiles: List<FileItem>,
    recentlyAddedFiles: List<FileItem>,
    largeVideos: List<FileItem>,
    largeImages: List<FileItem>,
    playbackHistory: List<com.example.data.local.PlaybackPositionEntity> = emptyList(),
    swipeRemainingCount: Int,
    pendingBinCount: Int,
    pendingBinBytes: Long,
    isIndexing: Boolean,
    contentPadding: PaddingValues,
    onRequestPermissions: () -> Unit,
    onOpenAllFilesAccess: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCleanup: () -> Unit,
    onOpenSwipeCleaner: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenBin: () -> Unit,
    onPickSafFolder: () -> Unit,
    onNavigateImages: () -> Unit,
    onNavigateVideos: () -> Unit,
    onNavigateFiles: () -> Unit,
    onNavigateCategorySearch: (FileCategory) -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onClearPlaybackHistory: () -> Unit = {},
    vaultUnlocked: Boolean = false,
    vaultAccessMethod: VaultAccessMethod = VaultAccessMethod.LONG_PRESS_HOME_TITLE,
    onOpenVault: () -> Unit = {}
) {
    val glass = LocalGlassTokens.current
    val percent = if (stats.totalBytes > 0L) "${(stats.usedFraction * 100).toInt()}%" else "—"
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val largeFilesCount = remember(analytics.largestFiles) {
        analytics.largestFiles.count { it.sizeBytes >= 25L * 1024 * 1024 }
    }
    val topLargeVideos = remember(largeVideos) { largeVideos.take(8) }
    val topLargeImages = remember(largeImages) { largeImages.take(8) }
    val topLargestFiles = remember(analytics.largestFiles) { analytics.largestFiles.take(5) }
    val topRecentlyAdded = remember(recentlyAddedFiles) { recentlyAddedFiles.take(5) }
    val topRecentFiles = remember(recentFiles) { recentFiles.take(6) }

    val homeListState = rememberLazyListState()
    val largeVideosRowState = rememberLazyListState()
    val largeImagesRowState = rememberLazyListState()
    val homeTopPad = contentPadding.calculateTopPadding() + 8.dp
    val homeBottomPad = contentPadding.calculateBottomPadding() + 108.dp

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = homeListState,
            modifier = Modifier.fillMaxSize().testTag("home_screen"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = homeTopPad,
                bottom = homeBottomPad
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        // Header: Greeting + App Title + Refresh + Search + Settings
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    var tapCount by remember { mutableIntStateOf(0) }
                    var lastTapMs by remember { mutableLongStateOf(0L) }
                    val titleInteraction = remember { MutableInteractionSource() }
                    val titleModifier = when (vaultAccessMethod) {
                        VaultAccessMethod.LONG_PRESS_HOME_TITLE -> Modifier.combinedClickable(
                            interactionSource = titleInteraction,
                            indication = null,
                            onClick = {},
                            onLongClick = onOpenVault
                        )
                        VaultAccessMethod.TRIPLE_TAP_HOME_TITLE -> Modifier.clickable(
                            interactionSource = titleInteraction,
                            indication = null
                        ) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapMs > 700L) {
                                tapCount = 1
                            } else {
                                tapCount++
                            }
                            lastTapMs = now
                            if (tapCount >= 3) {
                                tapCount = 0
                                onOpenVault()
                            }
                        }
                        else -> Modifier
                    }
                    Text(
                        text = "SLYDE",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            letterSpacing = 1.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = titleModifier.testTag("home_brand_title")
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Offline mode",
                            tint = StatusKeep,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Offline • Device-local only",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("home_refresh_button")) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh storage")
                    }
                    IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("home_search_button")) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search files")
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("home_settings_button")) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                }
            }
        }

        item {
            AnimatedVisibility(visible = isIndexing) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                )
            }
        }

        // Permission banner
        if (!permissions.hasAnyMediaAccess) {
            item {
                PermissionBannerCard(
                    title = "Grant Local Storage Access",
                    description = "Allow access to view real photos, videos, audio, and documents on this device. Nothing leaves your phone.",
                    primaryLabel = "Allow Access",
                    onPrimaryClick = onRequestPermissions,
                    secondaryLabel = "Pick Folder",
                    onSecondaryClick = onPickSafFolder
                )
            }
        } else if (permissions.isAndroid11OrNewer && !permissions.hasAllFilesAccess) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAllFilesAccess)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Turn on All Files Access to browse folders directly, or choose a folder manually.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text("Enable", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Hero Storage Analytics Card
        item {
            GlassCard(
                cornerRadius = 26.dp,
                elevated = true,
                onClick = onOpenAnalytics,
                contentPadding = PaddingValues(18.dp),
                modifier = Modifier.testTag("home_storage_analytics_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    StorageRingGauge(
                        usedFraction = stats.usedFraction,
                        usedLabel = "USED",
                        percentLabel = percent,
                        size = 114.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Storage details", style = MaterialTheme.typography.titleMedium)
                            Text("Details →", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        HomeMetricLine("Used", FileFormatUtils.formatBytes(stats.usedBytes), MaterialTheme.colorScheme.primary)
                        HomeMetricLine("Available", FileFormatUtils.formatBytes(stats.freeBytes), StatusKeep)
                        HomeMetricLine("Total", FileFormatUtils.formatBytes(stats.totalBytes), MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (analytics.accessibleTotalBytes > 0L) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Your files: ${FileFormatUtils.formatBytes(analytics.accessibleTotalBytes)} (excludes system & private app data)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Featured Clean / Swipe Cleaner Card
        item {
            GlassCard(
                cornerRadius = 22.dp,
                elevated = true,
                accentGlow = MaterialTheme.colorScheme.primary,
                onClick = onOpenSwipeCleaner,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("home_swipe_cleaner_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.36f), RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "Swipe Cleaner", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Swipe Cleaner", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (pendingBinCount > 0) {
                                "$swipeRemainingCount to review • $pendingBinCount in Trash (${FileFormatUtils.formatBytes(pendingBinBytes)})"
                            } else {
                                "$swipeRemainingCount files ready • Swipe Right Keep, Left Trash"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (pendingBinCount > 0) StatusDelete else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // Quick Actions Strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeActionChip(Icons.Outlined.AutoAwesome, "Swipe Cleaner", MaterialTheme.colorScheme.primary, onOpenSwipeCleaner)
                HomeActionChip(Icons.Outlined.Image, "Media Gallery", CatImageColor, onNavigateImages)
                HomeActionChip(Icons.Outlined.VideoLibrary, "Video Player", CatVideoColor, onNavigateVideos)
                HomeActionChip(Icons.Outlined.FolderOpen, "File Explorer", CatDocumentColor, onNavigateFiles)
                HomeActionChip(
                    Icons.Outlined.AutoDelete,
                    if (pendingBinCount > 0) "Trash ($pendingBinCount)" else "Trash",
                    if (pendingBinCount > 0) StatusDelete else MaterialTheme.colorScheme.onSurfaceVariant,
                    onOpenBin
                )
            }
        }

        // Cleanup Recommendation / Pending Deletion Summary
        if (pendingBinCount > 0 || largeFilesCount > 0) {
            item {
                GlassCard(
                    cornerRadius = 18.dp,
                    onClick = if (pendingBinCount > 0) onOpenBin else onOpenCleanup,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background((if (pendingBinCount > 0) StatusDelete else StatusWarning).copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (pendingBinCount > 0) Icons.Outlined.AutoDelete else Icons.Outlined.CleaningServices,
                                contentDescription = null,
                                tint = if (pendingBinCount > 0) StatusDelete else StatusWarning,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (pendingBinCount > 0) "Waiting in Trash" else "Free up space",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (pendingBinCount > 0) {
                                    "$pendingBinCount file(s) waiting to be deleted • ${FileFormatUtils.formatBytes(pendingBinBytes)}"
                                } else {
                                    "$largeFilesCount large file(s) over 25 MB found"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // 6-Category Breakdown Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(title = "Categories", actionLabel = "Storage details", onActionClick = onOpenAnalytics)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeCategoryTile(Icons.Outlined.Image, "Images", analytics.imagesCount, analytics.imagesBytes, CatImageColor, onNavigateImages, Modifier.weight(1f))
                    HomeCategoryTile(Icons.Outlined.VideoLibrary, "Videos", analytics.videosCount, analytics.videosBytes, CatVideoColor, onNavigateVideos, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeCategoryTile(Icons.Outlined.LibraryMusic, "Audio", analytics.audioCount, analytics.audioBytes, CatAudioColor, { onNavigateCategorySearch(FileCategory.AUDIO) }, Modifier.weight(1f))
                    HomeCategoryTile(Icons.Outlined.Description, "Documents", analytics.documentsCount, analytics.documentsBytes, CatDocumentColor, { onNavigateCategorySearch(FileCategory.DOCUMENT) }, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeCategoryTile(Icons.Rounded.Android, "Apps / APKs", analytics.appsCount, analytics.appsBytes, CatApkColor, { onNavigateCategorySearch(FileCategory.APK) }, Modifier.weight(1f))
                    HomeCategoryTile(Icons.Outlined.PieChartOutline, "Other", analytics.otherCount, analytics.otherBytes, CatOtherColor, { onNavigateCategorySearch(FileCategory.OTHER) }, Modifier.weight(1f))
                }
            }
        }

        // Large Videos Carousel
        if (topLargeVideos.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Large Videos", actionLabel = "See all", onActionClick = onNavigateVideos)
                    LazyRow(state = largeVideosRowState, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(topLargeVideos, key = { "lv_${it.stableKey}" }) { video ->
                            val key = "lv_${video.stableKey}"
                            MediaPreviewCard(
                                item = video,
                                onClick = { onOpenFile(video) },
                                showDuration = true,
                                modifier = Modifier.slydeListItemMotion(largeVideosRowState, key, isHorizontal = true)
                            )
                        }
                    }
                }
            }
        }

        // Large Images Carousel
        if (topLargeImages.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Large Images", actionLabel = "See all", onActionClick = onNavigateImages)
                    LazyRow(state = largeImagesRowState, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(topLargeImages, key = { "li_${it.stableKey}" }) { image ->
                            val key = "li_${image.stableKey}"
                            MediaPreviewCard(
                                item = image,
                                onClick = { onOpenFile(image) },
                                showDuration = false,
                                modifier = Modifier.slydeListItemMotion(largeImagesRowState, key, isHorizontal = true)
                            )
                        }
                    }
                }
            }
        }

        // Largest Files List
        if (topLargestFiles.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(title = "Largest Files", actionLabel = "Details", onActionClick = onOpenAnalytics)
                    GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        topLargestFiles.forEachIndexed { idx, file ->
                            CompactFileRow(file = file, onClick = { onOpenFile(file) }, emphasizeSize = true)
                            if (idx < topLargestFiles.lastIndex) {
                                HorizontalDivider(color = glass.glassBorder)
                            }
                        }
                    }
                }
            }
        }

        // Recently Added Files
        if (topRecentlyAdded.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(title = "Recently Added", actionLabel = "File Explorer", onActionClick = onNavigateFiles)
                    GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        topRecentlyAdded.forEachIndexed { idx, file ->
                            CompactFileRow(file = file, onClick = { onOpenFile(file) })
                            if (idx < topRecentlyAdded.lastIndex) {
                                HorizontalDivider(color = glass.glassBorder)
                            }
                        }
                    }
                }
            }
        }

        // Recently Accessed Files & Media History
        if (topRecentFiles.isNotEmpty()) {
            item {
                val historyByUri = remember(playbackHistory) {
                    playbackHistory.associateBy { it.uriString }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = "Recently Accessed",
                        actionLabel = "Clear",
                        onActionClick = onClearPlaybackHistory
                    )
                    GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        topRecentFiles.forEachIndexed { idx, file ->
                            val hist = historyByUri[file.uri.toString()]
                            CompactFileRow(
                                file = file,
                                onClick = { onOpenFile(file) },
                                playbackHistory = hist
                            )
                            if (idx < topRecentFiles.lastIndex) {
                                HorizontalDivider(color = glass.glassBorder)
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
private fun HomeMetricLine(label: String, value: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(text = value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun HomeActionChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    val glass = LocalGlassTokens.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = glass.glassSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, glass.glassBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
        }
    }
}

@Composable
private fun HomeCategoryTile(
    icon: ImageVector,
    label: String,
    count: Int,
    sizeBytes: Long,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        onClick = onClick,
        contentPadding = PaddingValues(13.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
            }
            Text("$count", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(FileFormatUtils.formatBytes(sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MediaPreviewCard(
    item: FileItem,
    onClick: () -> Unit,
    showDuration: Boolean,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.width(136.dp),
        cornerRadius = 16.dp,
        onClick = onClick,
        contentPadding = PaddingValues(6.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(92.dp)) {
            FileThumbnail(
                item = item,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 11.dp,
                sizePx = 260,
                showPlayOverlay = showDuration
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
            ) {
                Text(
                    text = FileFormatUtils.formatBytes(item.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun CompactFileRow(
    file: FileItem,
    onClick: () -> Unit,
    emphasizeSize: Boolean = false,
    playbackHistory: com.example.data.local.PlaybackPositionEntity? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (file.category == FileCategory.IMAGE || file.category == FileCategory.VIDEO) {
            FileThumbnail(item = file, modifier = Modifier.size(44.dp), cornerRadius = 11.dp, sizePx = 150)
        } else {
            CategoryIconBadge(category = file.category, size = 44.dp, iconSize = 21.dp)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val statusSub = when {
                playbackHistory?.isCompleted == true -> "Completed • ${FileFormatUtils.formatDate(file.lastModifiedMillis)}"
                playbackHistory != null && playbackHistory.positionMillis > 0L && playbackHistory.durationMillis > 0L ->
                    "Resume ${FileFormatUtils.formatDuration(playbackHistory.positionMillis)} / ${FileFormatUtils.formatDuration(playbackHistory.durationMillis)}"
                else -> FileFormatUtils.formatDate(file.lastModifiedMillis)
            }
            Text(
                text = statusSub,
                style = MaterialTheme.typography.labelSmall,
                color = if (playbackHistory?.isCompleted == true) StatusKeep else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (playbackHistory != null && !playbackHistory.isCompleted && playbackHistory.positionMillis > 0L && playbackHistory.durationMillis > 0L) {
                LinearProgressIndicator(
                    progress = { (playbackHistory.positionMillis.toFloat() / playbackHistory.durationMillis.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(2.dp))
                )
            }
        }
        Text(
            text = FileFormatUtils.formatBytes(file.sizeBytes),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (emphasizeSize) FontWeight.SemiBold else FontWeight.Medium,
            color = if (emphasizeSize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
