package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SelectAll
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import coil.size.Precision
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.SortOption
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.CatApkColor
import com.example.ui.theme.CatArchiveColor
import com.example.ui.theme.CatAudioColor
import com.example.ui.theme.CatCodeColor
import com.example.ui.theme.CatDocumentColor
import com.example.ui.theme.CatFolderColor
import com.example.ui.theme.CatImageColor
import com.example.ui.theme.CatOtherColor
import com.example.ui.theme.CatVideoColor
import com.example.ui.theme.LocalGlassTokens

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp? = null,
    elevated: Boolean = false,
    accentGlow: Color? = null,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val glass = LocalGlassTokens.current
    val actualRadius = cornerRadius ?: glass.cardRadius
    val actualPadding = contentPadding ?: PaddingValues(glass.cardPadding)
    val shape = RoundedCornerShape(actualRadius)
    val bgColor = if (elevated) glass.glassSurfaceElevated else glass.glassSurface
    val borderColor = if (accentGlow != null) accentGlow.copy(alpha = 0.36f) else glass.glassBorder
    val border = BorderStroke(1.dp, borderColor)

    val innerContent: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle top specular highlight & optional accent wash
            if (accentGlow != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(accentGlow.copy(alpha = 0.14f), Color.Transparent),
                                center = Offset(0f, 0f),
                                radius = 480f
                            )
                        )
                )
            }
            Column(modifier = Modifier.padding(actualPadding), content = content)
        }
    }

    val textColor = MaterialTheme.colorScheme.onSurface

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier.slydePressScale(interactionSource = interactionSource, isCard = true),
            shape = shape,
            color = bgColor,
            contentColor = textColor,
            border = border,
            content = innerContent
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = bgColor,
            contentColor = textColor,
            border = border,
            content = innerContent
        )
    }
}

@Composable
fun AmbientBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val glass = LocalGlassTokens.current
    val bg = MaterialTheme.colorScheme.background
    val onBg = MaterialTheme.colorScheme.onBackground
    Surface(
        modifier = modifier.fillMaxSize(),
        color = bg,
        contentColor = onBg
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!glass.isAmoled) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glass.ambientGlowStart, Color.Transparent),
                            center = Offset(size.width * 0.12f, size.height * 0.04f),
                            radius = size.width * 0.9f
                        ),
                        radius = size.width * 0.9f,
                        center = Offset(size.width * 0.12f, size.height * 0.04f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glass.ambientGlowEnd, Color.Transparent),
                            center = Offset(size.width * 0.92f, size.height * 0.28f),
                            radius = size.width * 0.72f
                        ),
                        radius = size.width * 0.72f,
                        center = Offset(size.width * 0.92f, size.height * 0.28f)
                    )
                }
            }
            content()
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

fun categoryColor(category: FileCategory): Color = when (category) {
    FileCategory.IMAGE -> CatImageColor
    FileCategory.VIDEO -> CatVideoColor
    FileCategory.AUDIO -> CatAudioColor
    FileCategory.DOCUMENT -> CatDocumentColor
    FileCategory.ARCHIVE -> CatArchiveColor
    FileCategory.CODE -> CatCodeColor
    FileCategory.APK -> CatApkColor
    FileCategory.FOLDER -> CatFolderColor
    FileCategory.OTHER -> CatOtherColor
}

fun categoryIcon(category: FileCategory): ImageVector = when (category) {
    FileCategory.IMAGE -> Icons.Outlined.Image
    FileCategory.VIDEO -> Icons.Outlined.VideoFile
    FileCategory.AUDIO -> Icons.Outlined.AudioFile
    FileCategory.DOCUMENT -> Icons.Outlined.Description
    FileCategory.ARCHIVE -> Icons.Outlined.FolderZip
    FileCategory.CODE -> Icons.Outlined.Code
    FileCategory.APK -> Icons.Rounded.Android
    FileCategory.FOLDER -> Icons.Outlined.Folder
    FileCategory.OTHER -> Icons.Outlined.InsertDriveFile
}

@Composable
fun CategoryIconBadge(
    category: FileCategory,
    size: Dp = 42.dp,
    iconSize: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    val tint = categoryColor(category)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.24f), RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = categoryIcon(category),
            contentDescription = category.label,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun FileThumbnail(
    item: FileItem,
    modifier: Modifier = Modifier,
    sizePx: Int = 360,
    cornerRadius: Dp = 14.dp,
    showPlayOverlay: Boolean = false
) {
    val context = LocalContext.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val imageRequest = remember(context, item.uri, item.stableKey, item.category, item.path, sizePx) {
        if (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO) {
            ImageRequest.Builder(context)
                .data(item.uri)
                .size(sizePx)
                .precision(Precision.INEXACT)
                .crossfade(120)
                .apply {
                    val isVaultTmp = item.path?.contains("sylde_vault_tmp") == true ||
                        item.uri.toString().contains("sylde_vault_tmp")
                    if (!isVaultTmp && item.category == FileCategory.IMAGE) {
                        memoryCacheKey("thumb_${item.stableKey}_${sizePx}")
                    }
                    if (item.category == FileCategory.VIDEO) {
                        videoFrameMillis(1000L)
                    }
                }
                .build()
        } else {
            null
        }
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (showPlayOverlay && item.category == FileCategory.VIDEO) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play video",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            val tint = categoryColor(item.category)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = categoryIcon(item.category),
                    contentDescription = item.name,
                    tint = tint,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

fun storageUsageColor(usedFraction: Float): Color {
    val f = usedFraction.coerceIn(0f, 1f)
    return when {
        f >= 0.90f -> Color(0xFFDC2626) // Critical red
        f >= 0.75f -> Color(0xFFEF4444) // High red
        f >= 0.55f -> Color(0xFFF97316) // Moderate orange
        f >= 0.40f -> Color(0xFFFBBF24) // Moderate yellow
        else -> Color(0xFF10B981)      // Low green
    }
}

@Composable
fun StorageRingGauge(
    usedFraction: Float,
    usedLabel: String,
    percentLabel: String,
    modifier: Modifier = Modifier,
    size: Dp = 112.dp
) {
    val motion = LocalSlydeMotion.current
    val animatedFraction by animateFloatAsState(
        targetValue = usedFraction.coerceIn(0f, 1f),
        animationSpec = if (motion.effectiveAnimationsEnabled) motion.cardSpring() else androidx.compose.animation.core.tween(0),
        label = "storageRing"
    )
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val f = usedFraction.coerceIn(0f, 1f)
    val gradientColors = remember(f) {
        when {
            f >= 0.88f -> listOf(Color(0xFFF97316), Color(0xFFEF4444), Color(0xFFDC2626))
            f >= 0.65f -> listOf(Color(0xFFFBBF24), Color(0xFFF97316), Color(0xFFEF4444))
            f >= 0.35f -> listOf(Color(0xFF10B981), Color(0xFFFBBF24), Color(0xFFF97316))
            else -> listOf(Color(0xFF34D399), Color(0xFF10B981))
        }
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val strokeWidth = 11.dp.toPx()
            val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
            val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            if (animatedFraction > 0.005f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = gradientColors
                    ),
                    startAngle = 135f,
                    sweepAngle = 270f * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = percentLabel,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = usedLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SelectionOverlayBadge(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    val motion = LocalSlydeMotion.current
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.42f),
        animationSpec = motion.buttonSpring(),
        label = "selectBg"
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.90f,
        animationSpec = motion.buttonSpring(),
        label = "selectScale"
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = badgeScale
                scaleY = badgeScale
            }
            .size(26.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.5.dp, Color.White.copy(alpha = if (selected) 1f else 0.72f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun SelectionActionBar(
    selectedCount: Int,
    selectedBytes: Long,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    showCopyMove: Boolean = false,
    onCopy: (() -> Unit)? = null,
    onMove: (() -> Unit)? = null,
    onLock: (() -> Unit)? = null
) {
    val glass = LocalGlassTokens.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(22.dp),
        color = glass.glassSurfaceElevated,
        border = BorderStroke(1.dp, glass.glassBorderStrong),
        tonalElevation = 8.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClear, modifier = Modifier.testTag("selection_clear_button")) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear selection",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Column {
                        Text(
                            text = "$selectedCount selected",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${FileFormatUtils.formatBytes(selectedBytes)} recoverable",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(onClick = onSelectAll, modifier = Modifier.testTag("selection_all_button")) {
                    Icon(
                        imageVector = Icons.Rounded.SelectAll,
                        contentDescription = "Select all",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (showCopyMove) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                horizontalArrangement = if (showCopyMove) Arrangement.spacedBy(4.dp) else Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionActionPill(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    tint = MaterialTheme.colorScheme.onBackground,
                    onClick = onShare,
                    testTag = "bulk_share_button"
                )
                if (onLock != null) {
                    SelectionActionPill(
                        icon = Icons.Outlined.Lock,
                        label = "Lock",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onLock,
                        testTag = "bulk_lock_button"
                    )
                }
                if (showCopyMove && onCopy != null) {
                    SelectionActionPill(
                        icon = Icons.Rounded.FileCopy,
                        label = "Copy",
                        tint = MaterialTheme.colorScheme.onBackground,
                        onClick = onCopy,
                        testTag = "bulk_copy_button"
                    )
                }
                if (showCopyMove && onMove != null) {
                    SelectionActionPill(
                        icon = Icons.Rounded.DriveFileMove,
                        label = "Move",
                        tint = MaterialTheme.colorScheme.onBackground,
                        onClick = onMove,
                        testTag = "bulk_move_button"
                    )
                }
                SelectionActionPill(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "Delete",
                    tint = AccentDanger,
                    onClick = onDelete,
                    testTag = "bulk_delete_button"
                )
            }
        }
    }
}

@Composable
private fun SelectionActionPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .slydePressScale(interactionSource)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .testTag(testTag)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = tint)
    }
}

@Composable
fun SortDropdownMenu(
    expanded: Boolean,
    currentSort: SortOption,
    onDismiss: () -> Unit,
    onSelect: (SortOption) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        SortOption.entries.forEach { option ->
            DropdownMenuItem(
                text = {
                    Text(
                        text = option.label,
                        color = if (option == currentSort) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                },
                trailingIcon = if (option == currentSort) {
                    {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else null,
                onClick = {
                    onSelect(option)
                    onDismiss()
                }
            )
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onActionClick != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onActionClick,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
            ) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun PermissionBannerCard(
    title: String,
    description: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        elevated = true,
        cornerRadius = 22.dp
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "Permission",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onPrimaryClick,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("grant_storage_permission_button")
                    ) {
                        Text(text = primaryLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (secondaryLabel != null && onSecondaryClick != null) {
                        TextButton(onClick = onSecondaryClick) {
                            Text(text = secondaryLabel, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FormatTagChip(
    label: String,
    tint: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = 0.16f))
            .border(0.75.dp, tint.copy(alpha = 0.30f), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
fun ObsidianSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = glass.glassSurfaceSecondary,
        border = BorderStroke(1.dp, glass.glassBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val bg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f) else Color.Transparent,
                    label = "segBg"
                )
                val borderCol by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.48f) else Color.Transparent,
                    label = "segBorder"
                )
                val textCol by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "segText"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(0.75.dp, borderCol, RoundedCornerShape(12.dp))
                        .clickable { onSelect(index) }
                        .padding(vertical = 11.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = textCol,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun BulkVaultLockProgressOverlay(
    total: Int,
    completed: Int,
    currentName: String,
    failedCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val safeTotal = total.coerceAtLeast(1)
    val progress = (completed.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
    SlydePremiumDialog(
        onDismissRequest = {},
        dismissOnBackPress = false,
        dismissOnClickOutside = false,
        cornerRadius = 26.dp,
        modifier = modifier.testTag("bulk_vault_lock_progress")
    ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Locking to Private Vault",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Locking in Private Vault",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "$completed of $safeTotal processed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("bulk_vault_lock_counter")
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                )
                Text(
                    text = currentName.ifBlank { "Encrypting and verifying…" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("bulk_vault_lock_filename")
                )
                if (failedCount > 0) {
                    Text(
                        text = "$failedCount item(s) could not be locked (originals kept safe).",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentDanger
                    )
                }
            }
    }
}

@Composable
fun SlydeLinearProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    height: Dp = 6.dp,
    brush: Brush? = null,
    showTipDot: Boolean = false
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val radius = size.height / 2f
        drawRoundRect(
            color = trackColor,
            cornerRadius = CornerRadius(radius, radius)
        )
        if (clamped > 0f) {
            val fillWidth = (size.width * clamped).coerceIn(0f, size.width)
            if (fillWidth > 0f) {
                    if (brush != null) {
                        drawRoundRect(
                            brush = brush,
                            size = Size(fillWidth, size.height),
                            cornerRadius = CornerRadius(radius, radius)
                        )
                    } else {
                        drawRoundRect(
                            color = color,
                            size = Size(fillWidth, size.height),
                            cornerRadius = CornerRadius(radius, radius)
                        )
                    }
                if (showTipDot) {
                    val tipX = fillWidth.coerceIn(radius, size.width - radius)
                    drawCircle(
                        color = color,
                        radius = radius * 0.8f,
                        center = androidx.compose.ui.geometry.Offset(tipX, size.height / 2f)
                    )
                }
            }
        }
    }
}

@Composable
fun SlydeLinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    height: Dp = 6.dp,
    brush: Brush? = null,
    showTipDot: Boolean = false
) {
    SlydeLinearProgressIndicator(
        progress = progress(),
        modifier = modifier,
        color = color,
        trackColor = trackColor,
        height = height,
        brush = brush,
        showTipDot = showTipDot
    )
}


