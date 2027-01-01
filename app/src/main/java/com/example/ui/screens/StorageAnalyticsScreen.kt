package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.StorageAnalyticsSnapshot
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.FileThumbnail
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.storageUsageColor
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.CatApkColor
import com.example.ui.theme.CatAudioColor
import com.example.ui.theme.CatDocumentColor
import com.example.ui.theme.CatImageColor
import com.example.ui.theme.CatOtherColor
import com.example.ui.theme.CatVideoColor
import kotlin.math.atan2
import kotlin.math.sqrt

private data class DonutSlice(
    val label: String,
    val bytes: Long,
    val countLabel: String,
    val color: Color,
    val targetCategory: FileCategory?, // null for system/unindexed
    val isSystemSlice: Boolean = false
)

@Composable
fun StorageAnalyticsScreen(
    snapshot: StorageAnalyticsSnapshot,
    isIndexing: Boolean,
    animationsEnabled: Boolean = true,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenBin: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onQueueForDeletion: (FileItem) -> Unit
) {
    BackHandler(onBack = onBack)

    val slices = remember(snapshot) {
        listOf(
            DonutSlice("Images", snapshot.imagesBytes, "${snapshot.imagesCount} files", CatImageColor, FileCategory.IMAGE),
            DonutSlice("Videos", snapshot.videosBytes, "${snapshot.videosCount} files", CatVideoColor, FileCategory.VIDEO),
            DonutSlice("Audio", snapshot.audioBytes, "${snapshot.audioCount} files", CatAudioColor, FileCategory.AUDIO),
            DonutSlice("Documents", snapshot.documentsBytes, "${snapshot.documentsCount} files", CatDocumentColor, FileCategory.DOCUMENT),
            DonutSlice("Apps / APKs", snapshot.appsBytes, "${snapshot.appsCount} APKs", CatApkColor, FileCategory.APK),
            DonutSlice("Other Files", snapshot.otherBytes, "${snapshot.otherCount} files", CatOtherColor, FileCategory.OTHER),
            DonutSlice("OS & Private Apps", snapshot.systemAndUnindexedBytes, "Unindexed", Color(0xFF475569), null, isSystemSlice = true)
        ).filter { it.bytes > 0L }
    }

    var selectedSliceIndex by remember { mutableIntStateOf(-1) }
    val selectedSlice = slices.getOrNull(selectedSliceIndex)

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("storage_analytics_screen")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Storage details", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = if (snapshot.lastRefreshedMillis > 0L) {
                            "Updated ${FileFormatUtils.formatDateTime(snapshot.lastRefreshedMillis)}"
                        } else "Your device right now",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("analytics_refresh_button")) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh storage details")
                }
            }

            if (isIndexing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            }

            val analyticsListState = rememberLazyListState()
            LazyColumn(
                state = analyticsListState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Hero Donut Chart Card
                item(key = "analytics_hero_donut") {
                    GlassCard(
                        cornerRadius = 26.dp,
                        elevated = true,
                        contentPadding = PaddingValues(18.dp),
                        modifier = Modifier.slydeListItemMotion(analyticsListState, "analytics_hero_donut")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            InteractiveDonutChart(
                                totalDeviceBytes = snapshot.totalDeviceBytes,
                                slices = slices,
                                selectedIndex = selectedSliceIndex,
                                animationsEnabled = animationsEnabled,
                                onSliceSelected = { idx ->
                                    selectedSliceIndex = if (selectedSliceIndex == idx) -1 else idx
                                    val tapped = slices.getOrNull(idx)
                                    if (tapped != null && tapped.targetCategory != null && selectedSliceIndex == idx) {
                                        // First tap highlights, user can tap row or center button to drill in
                                    }
                                },
                                centerTitle = selectedSlice?.let { FileFormatUtils.formatBytes(it.bytes) }
                                    ?: if (snapshot.totalDeviceBytes > 0L) "${(snapshot.usedFraction * 100).toInt()}%" else "—",
                                centerSubtitle = selectedSlice?.label ?: "Device Used",
                                centerCaption = selectedSlice?.let {
                                    if (snapshot.totalDeviceBytes > 0L) {
                                        "${((it.bytes.toFloat() / snapshot.totalDeviceBytes.toFloat()) * 100f).toInt()}% of storage"
                                    } else it.countLabel
                                } ?: "${FileFormatUtils.formatBytes(snapshot.usedDeviceBytes)} / ${FileFormatUtils.formatBytes(snapshot.totalDeviceBytes)}"
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                AnalyticsKeyStat("Total", FileFormatUtils.formatBytes(snapshot.totalDeviceBytes), MaterialTheme.colorScheme.onBackground)
                                AnalyticsKeyStat("Used", FileFormatUtils.formatBytes(snapshot.usedDeviceBytes), storageUsageColor(snapshot.usedFraction))
                                AnalyticsKeyStat("Free", FileFormatUtils.formatBytes(snapshot.freeDeviceBytes), AccentSuccess)
                            }
                        }
                    }
                }

                // Device vs App-Accessible Transparency Banner
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Your phone is using ${FileFormatUtils.formatBytes(snapshot.usedDeviceBytes)} right now. " +
                                    "SLYDE can see ${FileFormatUtils.formatBytes(snapshot.accessibleTotalBytes)} of your files. " +
                                    "The other ${FileFormatUtils.formatBytes(snapshot.systemAndUnindexedBytes)} is system files, other apps, or private folders.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }

                // Pending Deletion / Potential Recovery Highlight Card
                item(key = "analytics_pending_card") {
                    GlassCard(
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .slydeListItemMotion(analyticsListState, "analytics_pending_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(AccentDanger.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.AutoDelete, contentDescription = null, tint = AccentDanger)
                                }
                                Column {
                                    Text("Space you can free up", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${snapshot.pendingDeletionCount} file(s) waiting to be deleted • ${FileFormatUtils.formatBytes(snapshot.pendingDeletionBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (snapshot.pendingDeletionCount > 0) AccentDanger else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Button(
                                onClick = onOpenBin,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (snapshot.pendingDeletionCount > 0) AccentDanger else MaterialTheme.colorScheme.primary
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Trash")
                            }
                        }
                    }
                }

                // Category Breakdown (Tappable to open file list!)
                item {
                    SectionHeader(title = "Category Breakdown")
                }

                items(slices, key = { it.label }) { slice ->
                    val frac = if (snapshot.totalDeviceBytes > 0L) {
                        (slice.bytes.toFloat() / snapshot.totalDeviceBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    GlassCard(
                        cornerRadius = 16.dp,
                        onClick = if (slice.targetCategory != null) {
                            { onOpenCategory(slice.targetCategory) }
                        } else null,
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier.slydeListItemMotion(analyticsListState, slice.label)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(slice.color)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(slice.label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = FileFormatUtils.formatBytes(slice.bytes),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                val targetProgress = frac.coerceAtLeast(if (slice.bytes > 0L) 0.01f else 0f)
                                val animatedBar by animateFloatAsState(
                                    targetValue = targetProgress,
                                    animationSpec = if (animationsEnabled) {
                                        tween(durationMillis = 550, easing = FastOutSlowInEasing)
                                    } else {
                                        spring(stiffness = Spring.StiffnessHigh)
                                    },
                                    label = "categoryBarProgress"
                                )
                                LinearProgressIndicator(
                                    progress = { animatedBar },
                                    color = slice.color,
                                    trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
                                )
                                Text(
                                    text = if (slice.isSystemSlice) {
                                        "Android OS, installed apps & restricted directories"
                                    } else {
                                        "${slice.countLabel} • ${(frac * 100f).toInt()}% of device storage"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (slice.targetCategory != null) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open ${slice.label}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Largest Files Section
                if (snapshot.largestFiles.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Largest Accessible Files")
                    }
                    items(snapshot.largestFiles, key = { it.stableKey }) { file ->
                        GlassCard(
                            cornerRadius = 16.dp,
                            onClick = { onOpenFile(file) },
                            contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                            modifier = Modifier.slydeListItemMotion(analyticsListState, file.stableKey)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (file.category == FileCategory.IMAGE || file.category == FileCategory.VIDEO) {
                                    FileThumbnail(item = file, modifier = Modifier.size(46.dp), sizePx = 150, cornerRadius = 12.dp)
                                } else {
                                    CategoryIconBadge(category = file.category, size = 46.dp, iconSize = 22.dp)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${FileFormatUtils.formatBytes(file.sizeBytes)} • ${file.category.label} • ${FileFormatUtils.formatDate(file.lastModifiedMillis)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onQueueForDeletion(file) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Move ${file.name} to Trash",
                                        tint = AccentDanger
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

@Composable
private fun AnalyticsKeyStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InteractiveDonutChart(
    totalDeviceBytes: Long,
    slices: List<DonutSlice>,
    selectedIndex: Int,
    animationsEnabled: Boolean = true,
    onSliceSelected: (Int) -> Unit,
    centerTitle: String,
    centerSubtitle: String,
    centerCaption: String
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)
    val sweepAngles = remember(slices, totalDeviceBytes) {
        val total = totalDeviceBytes.coerceAtLeast(1L).toFloat()
        slices.map { ((it.bytes / total) * 360f).coerceAtLeast(4f) }
    }
    val totalSweep = sweepAngles.sum().coerceAtLeast(1f)
    val scaleFactor = if (totalSweep > 340f) 340f / totalSweep else 1f
    val normalizedSweeps = sweepAngles.map { it * scaleFactor }

    val animProgress = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    LaunchedEffect(slices, totalDeviceBytes, animationsEnabled) {
        if (animationsEnabled) {
            animProgress.snapTo(0f)
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
            )
        } else {
            animProgress.snapTo(1f)
        }
    }

    val selectedBoost by animateFloatAsState(
        targetValue = if (selectedIndex >= 0) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "sliceBoost"
    )

    Box(
        modifier = Modifier
            .size(228.dp)
            .pointerInput(normalizedSweeps) {
                detectTapGestures { offset ->
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val dx = offset.x - cx
                    val dy = offset.y - cy
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist < size.width * 0.24f || dist > size.width * 0.52f) {
                        onSliceSelected(-1)
                        return@detectTapGestures
                    }
                    var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                    if (angle < 0f) angle += 360f
                    var cursor = 0f
                    for (i in normalizedSweeps.indices) {
                        val end = cursor + normalizedSweeps[i]
                        if (angle in cursor..end) {
                            onSliceSelected(i)
                            return@detectTapGestures
                        }
                        cursor = end + 2f
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            val baseStroke = 24.dp.toPx()
            val arcSize = Size(size.width - baseStroke, size.height - baseStroke)
            val topLeft = Offset(baseStroke / 2f, baseStroke / 2f)

            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = baseStroke, cap = StrokeCap.Butt)
            )

            var startAngle = -90f
            val progressValue = animProgress.value
            slices.forEachIndexed { idx, slice ->
                val sweep = (normalizedSweeps[idx] - 2f).coerceAtLeast(1.5f) * progressValue
                val strokeWidth = if (idx == selectedIndex) {
                    baseStroke + (8.dp.toPx() * selectedBoost)
                } else {
                    baseStroke
                }
                drawArc(
                    color = slice.color,
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                startAngle += normalizedSweeps[idx]
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 34.dp)) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Text(
                text = centerSubtitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = centerCaption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
