package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import coil.size.Precision
import com.example.data.media.MediaDecoderModule
import com.example.data.storage.FileSystemRepository
import com.example.model.CleanerScanMode
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.SwipeFileTypeFilter
import com.example.model.SwipeFilterCategory
import com.example.model.SwipeFilterConfig
import com.example.model.SwipeSortOption
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.FormatTagChip
import com.example.ui.components.drawLiquidGlassFrontSpecularOverlay
import com.example.ui.components.drawLiquidGlassPerimeterFallback
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Compact media category pills tailored for the redesigned Swipe Cleaner header.
 * Keeps full compatibility with the existing [SwipeFilterConfig] and [SwipeFilterCategory].
 */
enum class SwipeMediaChip(
    val label: String,
    val tagKey: String,
    val filterCategory: SwipeFilterCategory,
    val fileTypes: Set<SwipeFileTypeFilter>
) {
    ALL_MEDIA("All Media", "all", SwipeFilterCategory.ALL, emptySet()),
    IMAGES("Images", "images", SwipeFilterCategory.IMAGES, setOf(SwipeFileTypeFilter.IMAGES)),
    VIDEOS("Videos", "videos", SwipeFilterCategory.VIDEOS, setOf(SwipeFileTypeFilter.VIDEOS)),
    AUDIO("Audio", "audio", SwipeFilterCategory.AUDIO, setOf(SwipeFileTypeFilter.AUDIO)),
    DOCS("Docs", "documents", SwipeFilterCategory.DOCUMENTS, setOf(SwipeFileTypeFilter.DOCUMENTS, SwipeFileTypeFilter.PDFS)),
    ARCHIVES("Archives", "archives", SwipeFilterCategory.OTHER, setOf(SwipeFileTypeFilter.ARCHIVES)),
    OTHER("Other", "other", SwipeFilterCategory.OTHER, setOf(SwipeFileTypeFilter.APKS, SwipeFileTypeFilter.OTHER));

    companion object {
        fun resolveActive(activeFilter: SwipeFilterCategory, config: SwipeFilterConfig): SwipeMediaChip {
            val types = config.fileTypes
            if (types.isNotEmpty()) {
                return when {
                    types == setOf(SwipeFileTypeFilter.IMAGES) -> IMAGES
                    types == setOf(SwipeFileTypeFilter.VIDEOS) -> VIDEOS
                    types == setOf(SwipeFileTypeFilter.AUDIO) -> AUDIO
                    types.all { it == SwipeFileTypeFilter.DOCUMENTS || it == SwipeFileTypeFilter.PDFS } -> DOCS
                    types == setOf(SwipeFileTypeFilter.ARCHIVES) -> ARCHIVES
                    types.all { it == SwipeFileTypeFilter.APKS || it == SwipeFileTypeFilter.OTHER } -> OTHER
                    else -> ALL_MEDIA
                }
            }
            return when (activeFilter) {
                SwipeFilterCategory.ALL, SwipeFilterCategory.LARGE_FILES -> ALL_MEDIA
                SwipeFilterCategory.IMAGES -> IMAGES
                SwipeFilterCategory.VIDEOS -> VIDEOS
                SwipeFilterCategory.AUDIO -> AUDIO
                SwipeFilterCategory.DOCUMENTS -> DOCS
                SwipeFilterCategory.OTHER -> OTHER
            }
        }
    }
}

@Composable
internal fun SwipeTopBar(
    isRootTab: Boolean,
    pendingDeleteCount: Int,
    activeFilterCount: Int,
    activeFolderCount: Int,
    sortOption: SwipeSortOption,
    scanMode: CleanerScanMode,
    isPaused: Boolean,
    hasAnyFiltersApplied: Boolean,
    onBack: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenFilters: () -> Unit,
    onQuickSelectChip: (SwipeMediaChip) -> Unit,
    onQuickSelectPdfOnly: () -> Unit,
    onSortChange: (SwipeSortOption) -> Unit,
    onChangeScanMode: (CleanerScanMode) -> Unit,
    onTogglePause: () -> Unit,
    onClearFilters: () -> Unit,
    onResetScan: () -> Unit,
    onOpenBin: () -> Unit
) {
    val glass = LocalGlassTokens.current
    var showDocMenu by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary

    val circleBg = when {
        glass.isAmoled -> Color(0xFF14161B)
        glass.isDark -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
    }
    val circleBorder = when {
        glass.isDark -> Color.White.copy(alpha = 0.08f)
        else -> Color.Black.copy(alpha = 0.08f)
    }
    val activeAccentBg = primary.copy(alpha = if (glass.isDark) 0.16f else 0.12f)
    val activeAccentBorder = primary.copy(alpha = if (glass.isDark) 0.42f else 0.36f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isRootTab) 12.dp else 0.dp, end = 0.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isRootTab) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBack
                    ),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = circleBg,
                    border = BorderStroke(0.65.dp, circleBorder),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        Text(
            text = "Swipe Cleaner",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (isRootTab) 2.dp else 0.dp, end = 2.dp)
        )

        // 1. Folder selection
        TopBarCircleButton(
            icon = Icons.Outlined.FolderOpen,
            contentDescription = "Select folders",
            containerColor = if (activeFolderCount > 0) activeAccentBg else circleBg,
            borderColor = if (activeFolderCount > 0) activeAccentBorder else circleBorder,
            tint = if (activeFolderCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            onClick = onOpenFolders,
            testTag = "swipe_folders_button"
        )

        // 2. Filter controls
        TopBarCircleButton(
            icon = Icons.Outlined.Tune,
            contentDescription = "Open filters",
            containerColor = if (activeFilterCount > 0) activeAccentBg else circleBg,
            borderColor = if (activeFilterCount > 0) activeAccentBorder else circleBorder,
            tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            badgeCount = if (activeFilterCount > 0) activeFilterCount else null,
            badgeColor = MaterialTheme.colorScheme.primary,
            badgeContentColor = MaterialTheme.colorScheme.onPrimary,
            onClick = onOpenFilters,
            testTag = "swipe_filter_button"
        )

        // 3. Document / File type quick menu (also preserves Sort, Scan Mode, Pause, Clear, Reset)
        Box {
            TopBarCircleButton(
                icon = Icons.Outlined.Description,
                contentDescription = "Documents, file types and queue options",
                containerColor = circleBg,
                borderColor = circleBorder,
                tint = MaterialTheme.colorScheme.onBackground,
                onClick = { showDocMenu = true },
                testTag = "swipe_doc_menu_button"
            )
            DropdownMenu(
                expanded = showDocMenu,
                onDismissRequest = { showDocMenu = false }
            ) {
                Text(
                    text = "Quick Categories",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                DropdownMenuItem(
                    text = { Text("Documents & Text") },
                    leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        showDocMenu = false
                        onQuickSelectChip(SwipeMediaChip.DOCS)
                    }
                )
                DropdownMenuItem(
                    text = { Text("PDF Files Only") },
                    leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        showDocMenu = false
                        onQuickSelectPdfOnly()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Archives (.zip, .rar, .7z)") },
                    leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        showDocMenu = false
                        onQuickSelectChip(SwipeMediaChip.ARCHIVES)
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "Scan Source",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                CleanerScanMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = mode.label,
                                color = if (scanMode == mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingIcon = if (scanMode == mode) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = {
                            showDocMenu = false
                            if (mode == CleanerScanMode.SELECTED_FOLDERS && activeFolderCount == 0) {
                                onOpenFolders()
                            }
                            onChangeScanMode(mode)
                        }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "Sort Order",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                SwipeSortOption.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.label,
                                color = if (option == sortOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = null,
                                tint = if (option == sortOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            showDocMenu = false
                            onSortChange(option)
                        }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                DropdownMenuItem(
                    text = { Text(if (isPaused) "Resume Session" else "Pause Session") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        showDocMenu = false
                        onTogglePause()
                    }
                )
                if (hasAnyFiltersApplied) {
                    DropdownMenuItem(
                        text = { Text("Clear Active Filters") },
                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showDocMenu = false
                            onClearFilters()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Reset Scan Session") },
                    leadingIcon = { Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        showDocMenu = false
                        onResetScan()
                    }
                )
            }
        }

        // 4. Bin / Pending deletion with circular badge
        TopBarCircleButton(
            icon = Icons.Outlined.DeleteOutline,
            contentDescription = "Open Trash queue ($pendingDeleteCount pending)",
            containerColor = if (pendingDeleteCount > 0) AccentDanger.copy(alpha = if (glass.isDark) 0.16f else 0.12f) else circleBg,
            borderColor = if (pendingDeleteCount > 0) AccentDanger.copy(alpha = 0.4f) else circleBorder,
            tint = if (pendingDeleteCount > 0) AccentDanger else MaterialTheme.colorScheme.onBackground,
            badgeCount = if (pendingDeleteCount > 0) pendingDeleteCount else null,
            badgeColor = if (glass.isDark) Color(0xFF2B2F38) else MaterialTheme.colorScheme.surface,
            badgeContentColor = MaterialTheme.colorScheme.onBackground,
            onClick = onOpenBin,
            testTag = "swipe_open_bin_chip"
        )

        // 5. Exit / Close action
        TopBarCircleButton(
            icon = Icons.AutoMirrored.Rounded.ExitToApp,
            contentDescription = "Exit Swipe Cleaner",
            containerColor = circleBg,
            borderColor = circleBorder,
            tint = MaterialTheme.colorScheme.onBackground,
            onClick = onBack,
            testTag = "swipe_exit_button"
        )
    }
}

@Composable
private fun TopBarCircleButton(
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    borderColor: Color,
    tint: Color,
    onClick: () -> Unit,
    testTag: String,
    badgeCount: Int? = null,
    badgeColor: Color = AccentDanger,
    badgeContentColor: Color = Color.White
) {
    val glass = LocalGlassTokens.current
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Surface(
                shape = CircleShape,
                color = containerColor,
                border = BorderStroke(0.65.dp, borderColor),
                shadowElevation = if (!glass.isDark) 1.dp else 0.dp,
                modifier = Modifier
                    .size(36.dp)
                    .then(
                        if (glass.liquidGlassEnabled) {
                            Modifier.drawWithContent {
                                drawContent()
                                drawLiquidGlassFrontSpecularOverlay(
                                    density = density,
                                    cornerRadiusPx = size.minDimension * 0.5f,
                                    isDark = glass.isDark,
                                    rippleOriginX = size.width * 0.5f,
                                    ripplePhase = 0f,
                                    rippleStrength = 0f,
                                    isCircularDroplet = true
                                )
                            }
                        } else {
                            Modifier
                        }
                    )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDescription,
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (badgeCount != null && badgeCount > 0) {
                val label = if (badgeCount > 99) "99+" else "$badgeCount"
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-1).dp)
                        .height(16.dp)
                        .clip(CircleShape)
                        .background(badgeColor)
                        .border(0.75.dp, if (glass.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f), CircleShape)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 10.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = badgeContentColor
                    )
                }
            }
        }
    }
}

@Composable
internal fun SwipeCategoryPillsRow(
    activeChip: SwipeMediaChip,
    onSelectChip: (SwipeMediaChip) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SwipeMediaChip.entries.forEach { chip ->
            val isSelected = chip == activeChip
            val bgColor = when {
                isSelected -> primary.copy(alpha = if (glass.isDark) 0.16f else 0.12f)
                glass.isAmoled -> Color.White.copy(alpha = 0.025f)
                glass.isDark -> Color.White.copy(alpha = 0.03f)
                else -> Color.Black.copy(alpha = 0.025f)
            }
            val borderColor = when {
                isSelected -> primary.copy(alpha = if (glass.isDark) 0.48f else 0.42f)
                glass.isDark -> Color.White.copy(alpha = 0.09f)
                else -> Color.Black.copy(alpha = 0.09f)
            }
            val textColor = when {
                isSelected && glass.isDark -> MaterialTheme.colorScheme.onBackground
                isSelected -> primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectChip(chip) }
                    )
                    .testTag("swipe_filter_${chip.tagKey}"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = bgColor,
                    border = BorderStroke(if (isSelected) 0.85.dp else 0.6.dp, borderColor)
                ) {
                    Text(
                        text = chip.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            letterSpacing = (-0.1).sp
                        ),
                        color = textColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SwipeStatsBarCard(
    foundTotal: Int,
    reviewedTotal: Int,
    remaining: Int,
    keptCount: Int,
    pendingDeleteCount: Int,
    pendingDeleteBytes: Long,
    progressFraction: Float,
    activeBanner: String,
    sortLabel: String,
    animationsEnabled: Boolean,
    onBannerClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val density = LocalDensity.current
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction.coerceIn(0f, 1f),
        animationSpec = if (animationsEnabled) tween(320) else tween(0),
        label = "swipeStatsProgress"
    )
    val cardBg = when {
        glass.isAmoled -> Color(0xFF0C0E12)
        glass.isDark -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (glass.liquidGlassEnabled) 0.80f else 0.96f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = if (glass.liquidGlassEnabled) 0.88f else 0.98f)
    }
    val cardBorder = if (glass.isDark) Color.White.copy(alpha = 0.075f) else Color.Black.copy(alpha = 0.07f)
    val accentColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            border = BorderStroke(0.65.dp, cardBorder),
            shadowElevation = if (!glass.isDark) 1.dp else 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (glass.liquidGlassEnabled) {
                        Modifier.drawWithContent {
                            drawContent()
                            drawLiquidGlassFrontSpecularOverlay(
                                density = density,
                                cornerRadiusPx = 18.dp.toPx(),
                                isDark = glass.isDark,
                                rippleOriginX = size.width * 0.5f,
                                ripplePhase = 0f,
                                rippleStrength = 0f,
                                isCircularDroplet = false
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactStatCell("Found", "$foundTotal", MaterialTheme.colorScheme.onBackground, animationsEnabled, Modifier.weight(1f))
                    CompactStatCell("Reviewed", "$reviewedTotal", accentColor, animationsEnabled, Modifier.weight(1f))
                    CompactStatCell("Remaining", "$remaining", MaterialTheme.colorScheme.onBackground, animationsEnabled, Modifier.weight(1f))
                    CompactStatCell("Kept", "$keptCount", AccentSuccess, animationsEnabled, Modifier.weight(1f))
                    CompactStatCell("Pending", "$pendingDeleteCount", AccentDanger, animationsEnabled, Modifier.weight(1f))
                    CompactStatCell("Recovery", FileFormatUtils.formatBytes(pendingDeleteBytes), accentColor, animationsEnabled, Modifier.weight(1.28f))
                }

                // Clean slim rounded progress track without glow clutter
                val trackColor = if (glass.isDark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.08f)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .height(3.5.dp)
                ) {
                    val radius = size.height / 2f
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = CornerRadius(radius, radius)
                    )
                    val filledW = (size.width * animatedProgress).coerceAtLeast(if (animatedProgress > 0f) size.height else 0f)
                    if (filledW > 0f) {
                        drawRoundRect(
                            color = accentColor,
                            topLeft = Offset.Zero,
                            size = Size(filledW, size.height),
                            cornerRadius = CornerRadius(radius, radius)
                        )
                    }
                }
            }
        }

        if (activeBanner.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentColor.copy(alpha = if (glass.isDark) 0.10f else 0.07f),
                border = BorderStroke(0.6.dp, accentColor.copy(alpha = 0.24f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onBannerClick)
                    .testTag("swipe_active_filter_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = activeBanner,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 0.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = sortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactStatCell(
    label: String,
    value: String,
    valueColor: Color,
    animationsEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val valueStyle = MaterialTheme.typography.titleSmall.copy(
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum"
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (animationsEnabled) {
            AnimatedContent(
                targetState = value,
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                label = "statValue_$label"
            ) { target ->
                Text(
                    text = target,
                    style = valueStyle,
                    color = valueColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Text(
                text = value,
                style = valueStyle,
                color = valueColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Subtle ambient edge tint behind the preview area while swiping left (delete) or right (keep).
 */
@Composable
internal fun SwipeAmbientEdgeGlow(
    swipeOffsetPx: Float,
    thresholdPx: Float,
    modifier: Modifier = Modifier
) {
    val safeThreshold = thresholdPx.coerceAtLeast(120f)
    val leftStrength = ((-swipeOffsetPx) / safeThreshold).coerceIn(0f, 1f)
    val rightStrength = (swipeOffsetPx / safeThreshold).coerceIn(0f, 1f)
    if (leftStrength <= 0.01f && rightStrength <= 0.01f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        if (leftStrength > 0.01f) {
            val alpha = 0.14f * leftStrength
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(AccentDanger.copy(alpha = alpha), Color.Transparent),
                    startX = 0f,
                    endX = size.width * 0.42f
                )
            )
        }
        if (rightStrength > 0.01f) {
            val alpha = 0.14f * rightStrength
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, AccentSuccess.copy(alpha = alpha)),
                    startX = size.width * 0.58f,
                    endX = size.width
                )
            )
        }
    }
}

@Composable
internal fun SwipeEdgeNavButton(
    isNext: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val density = LocalDensity.current
    val bg = when {
        glass.isAmoled -> Color(0xFF14161B).copy(alpha = if (enabled) 0.88f else 0.36f)
        glass.isDark -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 0.84f else 0.32f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = if (enabled) 0.94f else 0.44f)
    }
    val border = if (glass.isDark) Color.White.copy(alpha = if (enabled) 0.10f else 0.04f)
    else Color.Black.copy(alpha = if (enabled) 0.09f else 0.04f)
    val iconTint = MaterialTheme.colorScheme.onBackground.copy(alpha = if (enabled) 0.88f else 0.25f)

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = bg,
            border = BorderStroke(0.65.dp, border),
            shadowElevation = if (!glass.isDark && enabled) 1.5.dp else 0.dp,
            modifier = Modifier
                .size(34.dp)
                .then(
                    if (glass.liquidGlassEnabled && enabled) {
                        Modifier.drawWithContent {
                            drawContent()
                            drawLiquidGlassFrontSpecularOverlay(
                                density = density,
                                cornerRadiusPx = size.minDimension * 0.5f,
                                isDark = glass.isDark,
                                rippleOriginX = size.width * 0.5f,
                                ripplePhase = 0f,
                                rippleStrength = 0f,
                                isCircularDroplet = true
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isNext) Icons.AutoMirrored.Rounded.KeyboardArrowRight else Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = if (isNext) "Next file" else "Previous file",
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun SwipeFullScreenMediaViewport(
    item: FileItem,
    isTopCard: Boolean,
    swipeOffset: Float,
    thresholdPx: Float,
    fileSystemRepo: FileSystemRepository,
    onZoomChanged: (Boolean) -> Unit,
    onOpenFullPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val density = LocalDensity.current
    val safeThreshold = thresholdPx.coerceAtLeast(180f)
    val keepAlpha = (swipeOffset / safeThreshold).coerceIn(0f, 1f)
    val deleteAlpha = (-swipeOffset / safeThreshold).coerceIn(0f, 1f)

    val subtleBorderColor = when {
        keepAlpha > 0.12f -> AccentSuccess.copy(alpha = 0.28f + 0.50f * keepAlpha)
        deleteAlpha > 0.12f -> AccentDanger.copy(alpha = 0.28f + 0.50f * deleteAlpha)
        glass.isDark -> Color.White.copy(alpha = 0.07f)
        else -> Color.Black.copy(alpha = 0.075f)
    }

    val cardBg = when {
        glass.isAmoled -> Color(0xFF07080B)
        glass.isDark -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(cardBg)
            .border(
                width = if (keepAlpha > 0.12f || deleteAlpha > 0.12f) 1.dp else 0.65.dp,
                color = subtleBorderColor,
                shape = RoundedCornerShape(24.dp)
            )
            .then(
                if (glass.liquidGlassEnabled) {
                    Modifier.drawWithContent {
                        drawContent()
                        drawLiquidGlassFrontSpecularOverlay(
                            density = density,
                            cornerRadiusPx = 24.dp.toPx(),
                            isDark = glass.isDark,
                            rippleOriginX = size.width * 0.5f,
                            ripplePhase = 0f,
                            rippleStrength = 0f,
                            isCircularDroplet = false
                        )
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        key(item.stableKey) {
            when {
            item.category == FileCategory.IMAGE -> {
                ZoomableImagePreview(
                    item = item,
                    isActive = isTopCard,
                    onZoomChanged = onZoomChanged,
                    onOpenFullPreview = onOpenFullPreview
                )
            }
            item.category == FileCategory.VIDEO -> {
                SwipeVideoPreviewCard(
                    item = item,
                    isActive = isTopCard,
                    onOpenFullPreview = onOpenFullPreview
                )
            }
            item.category == FileCategory.AUDIO -> {
                InlineAudioPreviewRedesigned(item = item, isActive = isTopCard)
            }
            FileFormatUtils.isPdf(item) -> {
                InlinePdfFirstPagePreviewRedesigned(item = item, isActive = isTopCard)
            }
            FileFormatUtils.canPreviewAsText(item) -> {
                InlineTextSnippetPreviewRedesigned(item = item, fileSystemRepo = fileSystemRepo)
            }
            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)
                ) {
                    CategoryIconBadge(category = item.category, size = 72.dp, iconSize = 36.dp)
                    FormatTagChip(label = item.extension.ifEmpty { item.category.label })
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Preview unavailable for this format.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (isTopCard) {
                        Spacer(modifier = Modifier.height(2.dp))
                        OutlinedButton(
                            onClick = onOpenFullPreview,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = "Open File",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

        // Unobtrusive fullscreen expand action (top-right, no heavy header bar)
        if (isTopCard) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenFullPreview
                    )
                    .padding(6.dp)
                    .testTag("swipe_expand_preview_button"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (glass.isDark) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.85f),
                    border = BorderStroke(0.65.dp, if (glass.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInFull,
                            contentDescription = "Expand fullscreen preview",
                            tint = if (glass.isDark) Color.White.copy(alpha = 0.90f) else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Contextual Keep badge during right drag
        if (keepAlpha > 0.10f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp)
                    .alpha(keepAlpha)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentSuccess.copy(alpha = 0.16f))
                    .border(1.dp, AccentSuccess.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = AccentSuccess, modifier = Modifier.size(16.dp))
                    Text("KEEP", color = AccentSuccess, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Contextual Delete badge during left drag
        if (deleteAlpha > 0.10f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 54.dp)
                    .alpha(deleteAlpha)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentDanger.copy(alpha = 0.16f))
                    .border(1.dp, AccentDanger.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = AccentDanger, modifier = Modifier.size(16.dp))
                    Text("DELETE", color = AccentDanger, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ZoomableImagePreview(
    item: FileItem,
    isActive: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onOpenFullPreview: () -> Unit
) {
    val context = LocalContext.current
    var scale by remember(item.uri) { mutableFloatStateOf(1f) }
    var offset by remember(item.uri) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(item.uri) {
        onZoomChanged(false)
    }

    LaunchedEffect(scale) {
        onZoomChanged(scale > 1.02f)
    }

    val clampOffset: (Offset, Float) -> Offset = { candidate, currentScale ->
        if (currentScale <= 1.02f || containerSize == IntSize.Zero) {
            Offset.Zero
        } else {
            val maxX = (containerSize.width * (currentScale - 1f)) / 2f
            val maxY = (containerSize.height * (currentScale - 1f)) / 2f
            Offset(
                x = candidate.x.coerceIn(-maxX, maxX),
                y = candidate.y.coerceIn(-maxY, maxY)
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .then(
                if (isActive) {
                    Modifier
                        .pointerInput(item.uri) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(item.uri) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pointerCount = event.changes.count { it.pressed }
                                    if (pointerCount >= 2) {
                                        // Multi-touch pinch zoom always takes ownership
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val newScale = (scale * zoom).coerceIn(1f, 4f)
                                        scale = newScale
                                        offset = clampOffset(offset + pan, newScale)
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    } else if (pointerCount == 1 && scale > 1.02f) {
                                        // Single-finger pan while zoomed in
                                        val pan = event.calculatePan()
                                        if (pan != Offset.Zero) {
                                            offset = clampOffset(offset + pan, scale)
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                                if (scale <= 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                }
                            }
                        }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        key(item.stableKey) {
            val imageRequest = remember(context, item.uri, item.stableKey) {
                ImageRequest.Builder(context)
                    .data(item.uri)
                    .memoryCacheKey(item.stableKey)
                    .diskCacheKey(item.stableKey)
                    .size(1440)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }
            SubcomposeAsyncImage(
                model = imageRequest,
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                loading = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                error = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BrokenImage,
                            contentDescription = "Preview unavailable",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Could not decode this .${item.extension.ifEmpty { "image" }} image",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (isActive) {
                            TextButton(onClick = onOpenFullPreview) {
                                Text("Open Externally")
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        }
    }
}

@Composable
private fun SwipeVideoPreviewCard(
    item: FileItem,
    isActive: Boolean,
    onOpenFullPreview: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onOpenFullPreview)
            .testTag("swipe_video_preview_card"),
        contentAlignment = Alignment.Center
    ) {
        key(item.stableKey) {
            val videoThumbRequest = remember(context, item.uri, item.stableKey) {
                ImageRequest.Builder(context)
                    .data(item.uri)
                    .videoFrameMillis(0L)
                    .memoryCacheKey(item.stableKey)
                    .diskCacheKey(item.stableKey)
                    .size(960)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }
            SubcomposeAsyncImage(
                model = videoThumbRequest,
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                loading = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                error = {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Clean play action pill that opens Player 1
        Surface(
            onClick = onOpenFullPreview,
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.58f),
            border = BorderStroke(1.25.dp, Color.White.copy(alpha = 0.45f)),
            modifier = Modifier.size(62.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        if (item.durationMillis > 0L) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    FileFormatUtils.formatDuration(item.durationMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun InlineAudioPreviewRedesigned(item: FileItem, isActive: Boolean) {
    val context = LocalContext.current
    var isPlaying by remember(item.uri) { mutableStateOf(false) }
    var progress by remember(item.uri) { mutableFloatStateOf(0f) }
    var audioError by remember(item.uri) { mutableStateOf<String?>(null) }

    val player = if (isActive && isPlaying) {
        remember(item.uri) {
            MediaDecoderModule.createAudioPlayer(context).apply {
                setMediaItem(MediaItem.fromUri(item.uri))
                prepare()
                playWhenReady = true
            }
        }
    } else null

    DisposableEffect(player) {
        val listener = player?.let { p ->
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        isPlaying = false
                        progress = 0f
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    isPlaying = false
                    audioError = "Audio format unsupported (.${item.extension.ifEmpty { "audio" }})."
                }
            }.also { p.addListener(it) }
        }
        onDispose {
            if (player != null && listener != null) {
                player.removeListener(listener)
            }
            player?.release()
        }
    }

    LaunchedEffect(player, isPlaying) {
        while (player != null && isPlaying) {
            val dur = player.duration.coerceAtLeast(1L)
            progress = (player.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            delay(220L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                .border(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), RoundedCornerShape(26.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.AudioFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(46.dp)
            )
        }
        if (item.extension.isNotEmpty()) {
            FormatTagChip(label = item.extension)
        }
        Surface(
            onClick = {
                audioError = null
                isPlaying = !isPlaying
            },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(62.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause audio" else "Play audio",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        if (isPlaying || progress > 0f) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
        } else if (audioError != null) {
            Text(
                text = audioError.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun InlinePdfFirstPagePreviewRedesigned(item: FileItem, isActive: Boolean) {
    val context = LocalContext.current
    var bitmap by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    var pageCount by remember(item.uri) { mutableIntStateOf(0) }
    var failed by remember(item.uri) { mutableStateOf(false) }

    DisposableEffect(item.uri) {
        onDispose {
            bitmap = null
        }
    }

    LaunchedEffect(item.uri, isActive) {
        if (!isActive || bitmap != null) return@LaunchedEffect
        val rendered = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openFileDescriptor(item.uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount <= 0) return@use null
                        val count = renderer.pageCount
                        renderer.openPage(0).use { page ->
                            val w = (page.width * 2).coerceIn(540, 1080)
                            val h = (page.height * w / page.width.coerceAtLeast(1)).coerceIn(540, 1600)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp to count
                        }
                    }
                }
            }.getOrNull()
        }
        if (rendered != null) {
            bitmap = rendered.first
            pageCount = rendered.second
        } else {
            failed = true
        }
    }

    val currentBitmap = bitmap
    when {
        currentBitmap != null -> Box(modifier = Modifier.fillMaxSize()) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = "PDF preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            if (pageCount > 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Page 1 of $pageCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }
        failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CategoryIconBadge(category = FileCategory.DOCUMENT, size = 72.dp, iconSize = 36.dp)
            Text("PDF preview unavailable", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
    }
}

@Composable
private fun InlineTextSnippetPreviewRedesigned(item: FileItem, fileSystemRepo: FileSystemRepository) {
    var snippet by remember(item.uri) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.uri) {
        fileSystemRepo.readTextPreview(item.uri, maxBytes = 4000)
            .onSuccess { (text, _) -> snippet = text }
            .onFailure { snippet = "Could not load text preview." }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = snippet ?: "Loading preview...",
            fontFamily = JetBrainsMono,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun SwipeFileMetadataFooter(
    item: FileItem,
    showFileSize: Boolean,
    showMetadata: Boolean,
    onShowInfo: () -> Unit,
    onLockToVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val primary = MaterialTheme.colorScheme.primary
    val badgeBg = primary.copy(alpha = if (glass.isDark) 0.14f else 0.10f)
    val badgeBorder = primary.copy(alpha = if (glass.isDark) 0.30f else 0.26f)
    val lockBg = primary.copy(alpha = if (glass.isDark) 0.12f else 0.09f)
    val lockBorder = primary.copy(alpha = if (glass.isDark) 0.34f else 0.30f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onShowInfo
                ),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.25).sp
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.extension.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg,
                        border = BorderStroke(0.6.dp, badgeBorder)
                    ) {
                        Text(
                            text = item.extension.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.4.sp
                            ),
                            color = primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (showFileSize) {
                    Text(
                        text = FileFormatUtils.formatBytes(item.sizeBytes),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (showMetadata) {
                    if (showFileSize) {
                        Text("·", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                    }
                    Text(
                        text = FileFormatUtils.formatDate(item.lastModifiedMillis),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.resolutionLabel.isNotEmpty()) {
                        Text("·", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        Text(
                            text = item.resolutionLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.durationMillis > 0L) {
                        Text("·", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        Text(
                            text = FileFormatUtils.formatDuration(item.durationMillis),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.5.dp)
                )
                Text(
                    text = item.bucketName ?: item.path?.substringBeforeLast('/')?.substringAfterLast('/')
                        ?: item.source.name.replace('_', ' '),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Right-aligned Lock pill button (Private Vault)
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onLockToVault
                )
                .testTag("swipe_lock_button"),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = lockBg,
                border = BorderStroke(0.75.dp, lockBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Lock to Private Vault",
                        tint = primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Lock",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    }
}

@Composable
internal fun SwipeFloatingActionBar(
    canUndo: Boolean,
    showUndo: Boolean,
    onUndo: () -> Unit,
    onDelete: () -> Unit,
    onSkip: () -> Unit,
    onInfo: () -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    val density = LocalDensity.current
    val barBg = when {
        glass.isAmoled -> Color(0xFF0E1014).copy(alpha = if (glass.liquidGlassEnabled) 0.86f else 0.98f)
        glass.isDark -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (glass.liquidGlassEnabled) 0.82f else 0.97f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = if (glass.liquidGlassEnabled) 0.90f else 0.99f)
    }
    val barBorder = if (glass.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.075f)
    val neutralBg = when {
        glass.isAmoled -> Color(0xFF1A1D24)
        glass.isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val neutralBorder = if (glass.isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.06f)

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = barBg,
        border = BorderStroke(0.65.dp, barBorder),
        shadowElevation = if (!glass.isDark) 3.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .then(
                if (glass.liquidGlassEnabled) {
                    Modifier.drawWithContent {
                        drawContent()
                        drawLiquidGlassPerimeterFallback(
                            density = density,
                            cornerRadiusPx = 32.dp.toPx(),
                            isDark = glass.isDark,
                            focusX = size.width * 0.5f,
                            focusMagStrength = 0.25f,
                            rippleOriginX = size.width * 0.5f,
                            ripplePhase = 0f,
                            rippleStrength = 0f,
                            isCircularDroplet = false
                        )
                        drawLiquidGlassFrontSpecularOverlay(
                            density = density,
                            cornerRadiusPx = 32.dp.toPx(),
                            isDark = glass.isDark,
                            rippleOriginX = size.width * 0.5f,
                            ripplePhase = 0f,
                            rippleStrength = 0f,
                            isCircularDroplet = false
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showUndo) {
                ActionCircleButton(
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = "Undo previous swipe",
                    containerColor = neutralBg,
                    borderColor = neutralBorder,
                    tint = if (canUndo) MaterialTheme.colorScheme.onBackground
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    visualSize = 48.dp,
                    iconSize = 20.dp,
                    enabled = canUndo,
                    onClick = onUndo,
                    testTag = "swipe_undo_button"
                )
            }
            ActionCircleButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Queue for deletion",
                containerColor = AccentDanger.copy(alpha = if (glass.isDark) 0.14f else 0.10f),
                borderColor = AccentDanger.copy(alpha = 0.42f),
                borderWidth = 0.85.dp,
                tint = AccentDanger,
                visualSize = 54.dp,
                iconSize = 24.dp,
                onClick = onDelete,
                testTag = "swipe_delete_button"
            )
            ActionCircleButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = "Skip file",
                containerColor = neutralBg,
                borderColor = neutralBorder,
                tint = MaterialTheme.colorScheme.onBackground,
                visualSize = 48.dp,
                iconSize = 21.dp,
                onClick = onSkip,
                testTag = "swipe_skip_button"
            )
            ActionCircleButton(
                icon = Icons.Outlined.Info,
                contentDescription = "File details",
                containerColor = neutralBg,
                borderColor = neutralBorder,
                tint = MaterialTheme.colorScheme.onBackground,
                visualSize = 48.dp,
                iconSize = 20.dp,
                onClick = onInfo,
                testTag = "swipe_info_button"
            )
            ActionCircleButton(
                icon = Icons.Rounded.Check,
                contentDescription = "Keep file",
                containerColor = AccentSuccess.copy(alpha = if (glass.isDark) 0.14f else 0.10f),
                borderColor = AccentSuccess.copy(alpha = 0.42f),
                borderWidth = 0.85.dp,
                tint = AccentSuccess,
                visualSize = 54.dp,
                iconSize = 24.dp,
                onClick = onKeep,
                testTag = "swipe_keep_button"
            )
        }
    }
}

@Composable
private fun ActionCircleButton(
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    borderColor: Color,
    tint: Color,
    visualSize: Dp,
    iconSize: Dp,
    enabled: Boolean = true,
    borderWidth: Dp = 0.65.dp,
    onClick: () -> Unit,
    testTag: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "swipeActionScale"
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(visualSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}
