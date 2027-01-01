package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import com.example.ui.components.SlydeAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.storage.FileSystemRepository
import com.example.model.AppSettings
import com.example.model.CleanerScanMode
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.SelectedCleanerFolder
import com.example.model.SwipeFileTypeFilter
import com.example.model.SwipeFilterCategory
import com.example.model.SwipeFilterConfig
import com.example.model.SwipeSortOption
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.SelectFoldersBottomSheet
import com.example.ui.components.SwipeFilterBottomSheet
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.viewmodel.SwipeCleanerStats
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun SwipeCleanerScreen(
    queue: List<FileItem>,
    activeFilter: SwipeFilterCategory,
    keptCount: Int,
    pendingDeleteCount: Int,
    pendingDeleteBytes: Long,
    canUndo: Boolean,
    fileSystemRepo: FileSystemRepository,
    onBack: () -> Unit,
    onFilterChange: (SwipeFilterCategory) -> Unit,
    onSwipeKeep: (FileItem) -> Unit,
    onSwipeDelete: (FileItem) -> Unit,
    onUndo: () -> Unit,
    onResetSession: (SwipeFilterCategory) -> Unit,
    onOpenBin: () -> Unit,
    onOpenFullPreview: (FileItem) -> Unit,
    onShowInfo: (FileItem) -> Unit,
    sortOption: SwipeSortOption = SwipeSortOption.NEWEST,
    onSortChange: (SwipeSortOption) -> Unit = {},
    isPaused: Boolean = false,
    onTogglePause: () -> Unit = {},
    onSkip: (FileItem) -> Unit = {},
    settings: AppSettings = AppSettings(),
    isRootTab: Boolean = false,
    cleanerStats: SwipeCleanerStats = SwipeCleanerStats(),
    filterConfig: SwipeFilterConfig = SwipeFilterConfig(),
    selectedFolders: List<SelectedCleanerFolder> = emptyList(),
    browsedFolder: Pair<SelectedCleanerFolder, List<FileItem>>? = null,
    onUpdateFilterConfig: (SwipeFilterConfig) -> Unit = {},
    onClearFilters: () -> Unit = {},
    onChangeScanMode: (CleanerScanMode) -> Unit = {},
    onPickCleanerFolder: (Uri?) -> Unit = {},
    onToggleCleanerFolderSelected: (String) -> Unit = {},
    onRemoveCleanerFolder: (String) -> Unit = {},
    onRefreshCleanerFolder: (String) -> Unit = {},
    onRefreshAllCleanerFolders: () -> Unit = {},
    onBrowseCleanerFolder: (SelectedCleanerFolder) -> Unit = {},
    onDismissBrowsedFolder: () -> Unit = {},
    onLockToVault: (FileItem) -> Unit = {}
) {
    var showExitConfirm by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showFoldersSheet by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    var locallySwipedUris by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(queue) {
        if (locallySwipedUris.isNotEmpty()) {
            val currentQueueKeys = queue.mapTo(HashSet()) { it.stableKey }
            val stillInQueue = locallySwipedUris.filter { it in currentQueueKeys }.toSet()
            if (stillInQueue.size != locallySwipedUris.size) {
                locallySwipedUris = stillInQueue
            }
        }
    }
    val visibleQueue = remember(queue, locallySwipedUris) {
        queue.filter { it.stableKey !in locallySwipedUris }
    }

    val handleBack: () -> Unit = {
        if (!isRootTab && settings.confirmExitCleanup && (keptCount + pendingDeleteCount) > 0 && visibleQueue.isNotEmpty()) {
            showExitConfirm = true
        } else {
            onBack()
        }
    }
    BackHandler(enabled = !isRootTab, onBack = handleBack)

    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val thresholdPx = settings.swipeSensitivity.thresholdPx

    val foundTotal = maxOf(cleanerStats.foundCount, queue.size)
    val reviewedTotal = if (cleanerStats.reviewedCount > 0) cleanerStats.reviewedCount else (keptCount + pendingDeleteCount)
    val effectiveKept = if (cleanerStats.keptCount > 0) cleanerStats.keptCount else keptCount
    val remaining = visibleQueue.size
    val totalInScope = (reviewedTotal + remaining).coerceAtLeast(foundTotal).coerceAtLeast(1)
    val activeFolderCount = remember(selectedFolders) { selectedFolders.count { it.isSelectedForScan } }
    val activeBanner = remember(cleanerStats.activeBanner, filterConfig, selectedFolders) {
        cleanerStats.activeBanner.ifBlank {
            filterConfig.buildSummaryBanner(selectedFolders.filter { it.isSelectedForScan }.map { it.displayName })
        }
    }
    val activeChip = remember(activeFilter, filterConfig) {
        SwipeMediaChip.resolveActive(activeFilter, filterConfig)
    }

    // Non-destructive browse index for Previous (<) and Next (>) arrows
    var browseIndex by remember { mutableIntStateOf(0) }
    var lastUndoneTrigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(activeFilter, filterConfig.fileTypes, filterConfig.scanMode, sortOption) {
        locallySwipedUris = emptySet()
        browseIndex = 0
    }
    val safeIndex = if (visibleQueue.isEmpty()) 0 else browseIndex.coerceIn(0, visibleQueue.lastIndex)
    val currentItem = visibleQueue.getOrNull(safeIndex)
    val nextItem = visibleQueue.getOrNull(safeIndex + 1) ?: if (safeIndex > 0) visibleQueue.getOrNull(0) else null
    val canGoPrevious = safeIndex > 0
    val canGoNext = visibleQueue.size > 1 && safeIndex < visibleQueue.lastIndex

    // Gesture & motion state for the active media item
    val offsetX = remember { Animatable(0f) }
    val entranceScale = remember(currentItem?.uri, lastUndoneTrigger) {
        Animatable(if (lastUndoneTrigger > 0 && settings.animationsEnabled) 0.94f else 1f)
    }
    var isImageZoomed by remember(currentItem?.uri) { mutableStateOf(false) }
    var crossedThresholdDir by remember { mutableIntStateOf(0) }
    var isSwipeLocked by remember { mutableStateOf(false) }

    // Independent outgoing card animation layer to prevent any snap-back ghost frames
    var outgoingItem by remember { mutableStateOf<FileItem?>(null) }
    val outgoingOffsetX = remember { Animatable(0f) }
    val outgoingAlpha = remember { Animatable(1f) }

    LaunchedEffect(currentItem?.uri, lastUndoneTrigger) {
        if (entranceScale.value < 1f) {
            entranceScale.animateTo(
                1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            lastUndoneTrigger = 0
        }
    }

    val handleSelectChip: (SwipeMediaChip) -> Unit = { chip ->
        locallySwipedUris = emptySet()
        browseIndex = 0
        onFilterChange(chip.filterCategory)
        if (chip == SwipeMediaChip.ARCHIVES || chip == SwipeMediaChip.OTHER || chip == SwipeMediaChip.ALL_MEDIA) {
            onUpdateFilterConfig(
                filterConfig.copy(
                    fileTypes = chip.fileTypes,
                    onlyLargeFiles = false,
                    onlyVideos = false
                )
            )
        }
    }

    val triggerSwipe: (FileItem, Boolean) -> Unit = { item, keep ->
        if (!isSwipeLocked && !isPaused) {
            isSwipeLocked = true
            val releaseX = offsetX.value
            val targetX = if (keep) 1600f else -1600f
            val startX = if (abs(releaseX) > 10f) releaseX else (if (keep) 60f else -60f)

            // 1. Immediately invoke ViewModel callback to persist decision
            if (keep) onSwipeKeep(item) else onSwipeDelete(item)

            // 2. Immediately exclude from local visibleQueue so currentItem advances to the next item
            locallySwipedUris = locallySwipedUris + item.stableKey

            // 3. Mount item onto independent outgoing layer
            outgoingItem = item

            if (settings.hapticFeedbackEnabled) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }

            scope.launch {
                try {
                    // Ensure current active card sits at 0 immediately
                    offsetX.snapTo(0f)
                    crossedThresholdDir = 0

                    outgoingOffsetX.snapTo(startX)
                    outgoingAlpha.snapTo(1f)

                    val animDuration = if (settings.animationsEnabled) 190 else 30

                    // Animate outgoing card independently off the screen
                    val moveJob = launch {
                        outgoingOffsetX.animateTo(
                            targetValue = targetX,
                            animationSpec = tween(
                                durationMillis = animDuration,
                                easing = FastOutLinearInEasing
                            )
                        )
                    }
                    val fadeJob = launch {
                        outgoingAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(
                                durationMillis = animDuration,
                                easing = LinearEasing
                            )
                        )
                    }
                    moveJob.join()
                    fadeJob.join()
                } finally {
                    // Always dismiss outgoing layer and release lock even if cancelled mid-flight
                    outgoingItem = null
                    isSwipeLocked = false
                }
            }
        }
    }

    val handleSkip: (FileItem) -> Unit = { item ->
        if (!isSwipeLocked && !isPaused) {
            locallySwipedUris = locallySwipedUris + item.stableKey
            onSkip(item)
        }
    }

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("swipe_cleaner_screen")
        ) {
            // Subtle contextual ambient edge glow reacting smoothly to drag distance
            SwipeAmbientEdgeGlow(
                swipeOffsetPx = if (outgoingItem != null) outgoingOffsetX.value else offsetX.value,
                thresholdPx = thresholdPx
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 1. Compact Top Navigation Bar
                SwipeTopBar(
                    isRootTab = isRootTab,
                    pendingDeleteCount = pendingDeleteCount,
                    activeFilterCount = filterConfig.activeFilterCount,
                    activeFolderCount = activeFolderCount,
                    sortOption = sortOption,
                    scanMode = filterConfig.scanMode,
                    isPaused = isPaused,
                    hasAnyFiltersApplied = filterConfig.hasAnyFiltersApplied,
                    onBack = handleBack,
                    onOpenFolders = { showFoldersSheet = true },
                    onOpenFilters = { showFilterSheet = true },
                    onQuickSelectChip = handleSelectChip,
                    onQuickSelectPdfOnly = {
                        browseIndex = 0
                        onFilterChange(SwipeFilterCategory.DOCUMENTS)
                        onUpdateFilterConfig(
                            filterConfig.copy(
                                fileTypes = setOf(SwipeFileTypeFilter.PDFS),
                                onlyLargeFiles = false,
                                onlyVideos = false
                            )
                        )
                    },
                    onSortChange = onSortChange,
                    onChangeScanMode = onChangeScanMode,
                    onTogglePause = onTogglePause,
                    onClearFilters = {
                        browseIndex = 0
                        onClearFilters()
                    },
                    onResetScan = { showResetConfirm = true },
                    onOpenBin = onOpenBin
                )

                // 2. Compact Media Category Selector Pills
                SwipeCategoryPillsRow(
                    activeChip = activeChip,
                    onSelectChip = handleSelectChip
                )

                // 3. Compact 6-Metric Progress & Storage Summary Bar
                SwipeStatsBarCard(
                    foundTotal = foundTotal,
                    reviewedTotal = reviewedTotal,
                    remaining = remaining,
                    keptCount = effectiveKept,
                    pendingDeleteCount = pendingDeleteCount,
                    pendingDeleteBytes = pendingDeleteBytes,
                    progressFraction = reviewedTotal.toFloat() / totalInScope.toFloat(),
                    activeBanner = activeBanner,
                    sortLabel = filterConfig.sortOption.label,
                    animationsEnabled = settings.animationsEnabled,
                    onBannerClick = { showFilterSheet = true }
                )

                // 4. Main Content: Paused | Empty Summary | Immersive Preview + Footer + Bottom Action Bar
                if (isPaused) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        GlassCard(
                            cornerRadius = 26.dp,
                            elevated = true,
                            contentPadding = PaddingValues(28.dp),
                            modifier = Modifier.padding(horizontal = 28.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = "Paused",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text("Session Paused", style = MaterialTheme.typography.headlineMedium)
                                Text(
                                    text = "Progress is saved locally. $remaining file(s) remaining in ${activeChip.label}.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(onClick = onTogglePause, shape = RoundedCornerShape(14.dp)) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Resume Cleaning")
                                }
                            }
                        }
                    }
                } else if (currentItem == null && outgoingItem == null) {
                    CleanupSummaryView(
                        activeFilter = activeFilter,
                        reviewedTotal = reviewedTotal,
                        keptCount = keptCount,
                        pendingDeleteCount = pendingDeleteCount,
                        pendingDeleteBytes = pendingDeleteBytes,
                        onReviewDeletion = onOpenBin,
                        onResetSession = {
                            locallySwipedUris = emptySet()
                            browseIndex = 0
                            onResetSession(activeFilter)
                        },
                        onSwitchToAll = { handleSelectChip(SwipeMediaChip.ALL_MEDIA) },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        val isLandscapeWide = maxWidth > maxHeight && maxWidth >= 600.dp
                        val displayItem = currentItem ?: outgoingItem

                        if (isLandscapeWide) {
                            // Landscape / wide split: huge preview left, compact info + controls right
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SwipePreviewStage(
                                    currentItem = currentItem,
                                    nextItem = nextItem,
                                    outgoingItem = outgoingItem,
                                    outgoingOffsetX = outgoingOffsetX.value,
                                    outgoingAlpha = outgoingAlpha.value,
                                    offsetX = offsetX,
                                    entranceScale = entranceScale.value,
                                    thresholdPx = thresholdPx,
                                    isImageZoomed = isImageZoomed,
                                    isSwipeLocked = isSwipeLocked,
                                    canGoPrevious = canGoPrevious,
                                    canGoNext = canGoNext,
                                    fileSystemRepo = fileSystemRepo,
                                    hapticFeedbackEnabled = settings.hapticFeedbackEnabled,
                                    crossedThresholdDir = crossedThresholdDir,
                                    onCrossedThresholdChange = { crossedThresholdDir = it },
                                    onZoomChanged = { isImageZoomed = it },
                                    onTriggerSwipe = triggerSwipe,
                                    onPrevious = {
                                        if (canGoPrevious && !isSwipeLocked) {
                                            browseIndex = (safeIndex - 1).coerceAtLeast(0)
                                        }
                                    },
                                    onNext = {
                                        if (canGoNext && !isSwipeLocked) {
                                            browseIndex = (safeIndex + 1).coerceAtMost(visibleQueue.lastIndex)
                                        }
                                    },
                                    onOpenFullPreview = { currentItem?.let(onOpenFullPreview) },
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .fillMaxHeight()
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(0.75f)
                                        .fillMaxHeight(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (displayItem != null) {
                                        SwipeFileMetadataFooter(
                                            item = displayItem,
                                            showFileSize = settings.showSwipeFileSize,
                                            showMetadata = settings.showSwipeMetadata,
                                            onShowInfo = { onShowInfo(displayItem) },
                                            onLockToVault = { onLockToVault(displayItem) }
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        SwipeFloatingActionBar(
                                            canUndo = canUndo,
                                            showUndo = settings.enableSwipeUndo,
                                            onUndo = {
                                                if (settings.hapticFeedbackEnabled) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                locallySwipedUris = emptySet()
                                                browseIndex = 0
                                                lastUndoneTrigger++
                                                onUndo()
                                            },
                                            onDelete = { currentItem?.let { triggerSwipe(it, false) } },
                                            onSkip = { currentItem?.let { handleSkip(it) } },
                                            onInfo = { onShowInfo(displayItem) },
                                            onKeep = { currentItem?.let { triggerSwipe(it, true) } }
                                        )
                                    }
                                }
                            }
                        } else {
                            // Portrait: Immersive 65–75% preview height with side nav arrows, footer, and floating action bar
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SwipePreviewStage(
                                    currentItem = currentItem,
                                    nextItem = nextItem,
                                    outgoingItem = outgoingItem,
                                    outgoingOffsetX = outgoingOffsetX.value,
                                    outgoingAlpha = outgoingAlpha.value,
                                    offsetX = offsetX,
                                    entranceScale = entranceScale.value,
                                    thresholdPx = thresholdPx,
                                    isImageZoomed = isImageZoomed,
                                    isSwipeLocked = isSwipeLocked,
                                    canGoPrevious = canGoPrevious,
                                    canGoNext = canGoNext,
                                    fileSystemRepo = fileSystemRepo,
                                    hapticFeedbackEnabled = settings.hapticFeedbackEnabled,
                                    crossedThresholdDir = crossedThresholdDir,
                                    onCrossedThresholdChange = { crossedThresholdDir = it },
                                    onZoomChanged = { isImageZoomed = it },
                                    onTriggerSwipe = triggerSwipe,
                                    onPrevious = {
                                        if (canGoPrevious && !isSwipeLocked) {
                                            browseIndex = (safeIndex - 1).coerceAtLeast(0)
                                        }
                                    },
                                    onNext = {
                                        if (canGoNext && !isSwipeLocked) {
                                            browseIndex = (safeIndex + 1).coerceAtMost(visibleQueue.lastIndex)
                                        }
                                    },
                                    onOpenFullPreview = { currentItem?.let(onOpenFullPreview) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp)
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (displayItem != null) {
                                        SwipeFileMetadataFooter(
                                            item = displayItem,
                                            showFileSize = settings.showSwipeFileSize,
                                            showMetadata = settings.showSwipeMetadata,
                                            onShowInfo = { onShowInfo(displayItem) },
                                            onLockToVault = { onLockToVault(displayItem) }
                                        )
                                        SwipeFloatingActionBar(
                                            canUndo = canUndo,
                                            showUndo = settings.enableSwipeUndo,
                                            onUndo = {
                                                if (settings.hapticFeedbackEnabled) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                locallySwipedUris = emptySet()
                                                browseIndex = 0
                                                lastUndoneTrigger++
                                                onUndo()
                                            },
                                            onDelete = { currentItem?.let { triggerSwipe(it, false) } },
                                            onSkip = { currentItem?.let { handleSkip(it) } },
                                            onInfo = { onShowInfo(displayItem) },
                                            onKeep = { currentItem?.let { triggerSwipe(it, true) } }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResetConfirm) {
        SlydeAlertDialog(
            onDismissRequest = { showResetConfirm = false },
            cornerRadius = 22.dp,
            title = { Text("Reset Scan Session?") },
            text = {
                Text("This resets your kept picks in ${activeFilter.label} so you can look through them again. Anything waiting in Trash stays safe.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        browseIndex = 0
                        onResetSession(activeFilter)
                    },
                    modifier = Modifier.testTag("confirm_reset_scan_button")
                ) {
                    Text("Reset Scan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showFilterSheet) {
        SwipeFilterBottomSheet(
            currentConfig = filterConfig,
            selectedFolderCount = activeFolderCount,
            onDismiss = { showFilterSheet = false },
            onApply = {
                browseIndex = 0
                onUpdateFilterConfig(it)
            },
            onClearFilters = {
                browseIndex = 0
                onClearFilters()
            },
            onOpenSelectFolders = {
                showFilterSheet = false
                showFoldersSheet = true
            }
        )
    }

    if (showFoldersSheet) {
        SelectFoldersBottomSheet(
            folders = selectedFolders,
            browsedFolder = browsedFolder,
            onDismiss = { showFoldersSheet = false },
            onPickFolder = onPickCleanerFolder,
            onToggleFolderSelected = onToggleCleanerFolderSelected,
            onRemoveFolder = onRemoveCleanerFolder,
            onRefreshFolder = onRefreshCleanerFolder,
            onRefreshAll = onRefreshAllCleanerFolders,
            onBrowseFolder = onBrowseCleanerFolder,
            onDismissBrowse = onDismissBrowsedFolder,
            onUseSelectedFoldersMode = { onChangeScanMode(CleanerScanMode.SELECTED_FOLDERS) }
        )
    }

    if (showExitConfirm) {
        SlydeAlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("Exit Swipe Cleaner?") },
            text = { Text("Your progress ($keptCount kept, $pendingDeleteCount waiting in Trash) is saved automatically.") },
            confirmButton = {
                TextButton(onClick = {
                    showExitConfirm = false
                    onBack()
                }) { Text("Exit") }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("Keep Swiping") }
            }
        )
    }
}

@Composable
private fun SwipePreviewStage(
    currentItem: FileItem?,
    nextItem: FileItem?,
    outgoingItem: FileItem?,
    outgoingOffsetX: Float,
    outgoingAlpha: Float,
    offsetX: Animatable<Float, *>,
    entranceScale: Float,
    thresholdPx: Float,
    isImageZoomed: Boolean,
    isSwipeLocked: Boolean,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    fileSystemRepo: FileSystemRepository,
    hapticFeedbackEnabled: Boolean,
    crossedThresholdDir: Int,
    onCrossedThresholdChange: (Int) -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onTriggerSwipe: (FileItem, Boolean) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenFullPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val dragFraction = (abs(offsetX.value) / thresholdPx.coerceAtLeast(180f)).coerceIn(0f, 1f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Media stack with small side breathing room so translucent < > arrows sit cleanly near the edges
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 36.dp),
            contentAlignment = Alignment.Center
        ) {
            // LAYER 1 (Bottom): Next item preview (underneath current card)
            if (nextItem != null && (currentItem == null || nextItem.stableKey != currentItem.stableKey)) {
                key("next_${nextItem.stableKey}") {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(0.94f + 0.06f * dragFraction)
                            .alpha(0.45f + 0.55f * dragFraction)
                            .clearAndSetSemantics {}
                    ) {
                        SwipeFullScreenMediaViewport(
                            item = nextItem,
                            isTopCard = false,
                            swipeOffset = 0f,
                            thresholdPx = thresholdPx,
                            fileSystemRepo = fileSystemRepo,
                            onZoomChanged = {},
                            onOpenFullPreview = {}
                        )
                    }
                }
            }

            // LAYER 2 (Middle): Active current item
            if (currentItem != null) {
                key("current_${currentItem.stableKey}") {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = offsetX.value
                                rotationZ = (offsetX.value / 34f).coerceIn(-12f, 12f)
                                val dragScale = (1f - dragFraction * 0.025f) * entranceScale
                                scaleX = dragScale
                                scaleY = dragScale
                            }
                            .then(
                                if (!isImageZoomed && !isSwipeLocked) {
                                    Modifier.pointerInput(currentItem.uri, thresholdPx, isImageZoomed, isSwipeLocked) {
                                        detectHorizontalDragGestures(
                                            onDragEnd = {
                                                if (isSwipeLocked) return@detectHorizontalDragGestures
                                                when {
                                                    offsetX.value > thresholdPx -> onTriggerSwipe(currentItem, true)
                                                    offsetX.value < -thresholdPx -> onTriggerSwipe(currentItem, false)
                                                    else -> {
                                                        onCrossedThresholdChange(0)
                                                        scope.launch {
                                                            offsetX.animateTo(
                                                                0f,
                                                                animationSpec = spring(
                                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                                    stiffness = Spring.StiffnessMedium
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                if (isSwipeLocked) return@detectHorizontalDragGestures
                                                onCrossedThresholdChange(0)
                                                scope.launch {
                                                    offsetX.animateTo(
                                                        0f,
                                                        animationSpec = spring(
                                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                                            stiffness = Spring.StiffnessMedium
                                                        )
                                                    )
                                                }
                                            },
                                            onHorizontalDrag = { _, dragAmount ->
                                                if (isSwipeLocked) return@detectHorizontalDragGestures
                                                scope.launch {
                                                    val nextVal = offsetX.value + dragAmount
                                                    offsetX.snapTo(nextVal)
                                                    val newDir = when {
                                                        nextVal > (thresholdPx * 0.8f) -> 1
                                                        nextVal < -(thresholdPx * 0.8f) -> -1
                                                        else -> 0
                                                    }
                                                    if (newDir != 0 && newDir != crossedThresholdDir && hapticFeedbackEnabled) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                    onCrossedThresholdChange(newDir)
                                                }
                                            }
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        SwipeFullScreenMediaViewport(
                            item = currentItem,
                            isTopCard = true,
                            swipeOffset = offsetX.value,
                            thresholdPx = thresholdPx,
                            fileSystemRepo = fileSystemRepo,
                            onZoomChanged = onZoomChanged,
                            onOpenFullPreview = onOpenFullPreview
                        )
                    }
                }
            }

            // LAYER 3 (Top): Outgoing item flying away independently
            outgoingItem?.let { outgoing ->
                key("outgoing_${outgoing.stableKey}") {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = outgoingOffsetX
                                rotationZ = (outgoingOffsetX / 34f).coerceIn(-14f, 14f)
                                val progress = (abs(outgoingOffsetX) / thresholdPx.coerceAtLeast(180f)).coerceIn(0f, 1f)
                                val s = 1f - progress * 0.03f
                                scaleX = s
                                scaleY = s
                                alpha = outgoingAlpha
                            }
                    ) {
                        SwipeFullScreenMediaViewport(
                            item = outgoing,
                            isTopCard = true,
                            swipeOffset = outgoingOffsetX,
                            thresholdPx = thresholdPx,
                            fileSystemRepo = fileSystemRepo,
                            onZoomChanged = {},
                            onOpenFullPreview = {}
                        )
                    }
                }
            }
        }

        // Translucent left (<) and right (>) edge navigation buttons
        SwipeEdgeNavButton(
            isNext = false,
            enabled = canGoPrevious && !isSwipeLocked,
            onClick = onPrevious,
            testTag = "swipe_prev_file_button",
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 2.dp)
        )
        SwipeEdgeNavButton(
            isNext = true,
            enabled = canGoNext && !isSwipeLocked,
            onClick = onNext,
            testTag = "swipe_next_file_button",
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 2.dp)
        )
    }
}

@Composable
private fun CleanupSummaryView(
    activeFilter: SwipeFilterCategory,
    reviewedTotal: Int,
    keptCount: Int,
    pendingDeleteCount: Int,
    pendingDeleteBytes: Long,
    onReviewDeletion: () -> Unit,
    onResetSession: () -> Unit,
    onSwitchToAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(AccentSuccess.copy(alpha = 0.12f))
                .border(0.75.dp, AccentSuccess.copy(alpha = 0.28f), RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (reviewedTotal > 0) Icons.Outlined.CheckCircle else Icons.Outlined.Swipe,
                contentDescription = null,
                tint = AccentSuccess,
                modifier = Modifier.size(38.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (reviewedTotal > 0) "Swipe Cleaner Summary" else "No Files to Review",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (reviewedTotal > 0) {
                "You reviewed all available ${activeFilter.label.lowercase()} files. Inspect your Trash queue before deleting anything."
            } else {
                "Grant storage access or switch to All Media to begin swiping with SLYDE."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))

        GlassCard(cornerRadius = 22.dp, elevated = true, modifier = Modifier.fillMaxWidth()) {
            SummaryRow("Total reviewed", "$reviewedTotal", MaterialTheme.colorScheme.onBackground)
            Spacer(modifier = Modifier.height(10.dp))
            SummaryRow("Kept files", "$keptCount", AccentSuccess)
            Spacer(modifier = Modifier.height(10.dp))
            SummaryRow("Waiting in Trash", "$pendingDeleteCount", AccentDanger)
            Spacer(modifier = Modifier.height(10.dp))
            SummaryRow("Space you can free up", FileFormatUtils.formatBytes(pendingDeleteBytes), MaterialTheme.colorScheme.primary)
        }

        Spacer(modifier = Modifier.height(22.dp))

        if (pendingDeleteCount > 0) {
            Button(
                onClick = onReviewDeletion,
                colors = ButtonDefaults.buttonColors(containerColor = AccentDanger),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                modifier = Modifier.fillMaxWidth().testTag("review_deletion_button")
            ) {
                Text("REVIEW TRASH", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (keptCount > 0) {
            OutlinedButton(
                onClick = onResetSession,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Reset Review Session (${activeFilter.label})")
            }
        } else if (activeFilter != SwipeFilterCategory.ALL) {
            TextButton(onClick = onSwitchToAll) {
                Text("Switch filter to All Media")
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = valueColor, fontWeight = FontWeight.Bold)
    }
}
