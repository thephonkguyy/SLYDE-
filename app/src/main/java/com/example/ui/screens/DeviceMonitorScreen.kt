package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.system.AppMemoryInfo
import com.example.data.system.CpuInfo
import com.example.data.system.CpuSample
import com.example.data.system.DeviceMonitorEngine
import com.example.data.system.DeviceMonitorSnapshot
import com.example.data.system.GraphTimeWindow
import com.example.data.system.MemorySample
import com.example.data.system.RamInfo
import com.example.model.FileFormatUtils
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.slydeListItemMotion
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Premium SLYDE Device Monitor: Live RAM, Memory, CPU, and System Specs.
 * Built with genuine Android system metrics, live canvas trend graphs,
 * circular RAM gauge, and automatic background pause for zero battery drain.
 */
@Composable
fun DeviceMonitorScreen(
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val glass = LocalGlassTokens.current
    val scope = rememberCoroutineScope()

    val engine = remember { DeviceMonitorEngine() }
    var snapshot by remember { mutableStateOf<DeviceMonitorSnapshot?>(null) }
    var isMonitoringActive by remember { mutableStateOf(true) }
    var selectedTimeWindow by remember { mutableStateOf(GraphTimeWindow.LIVE) }

    val memoryHistory = remember { mutableStateListOf<MemorySample>() }
    val cpuHistory = remember { mutableStateListOf<CpuSample>() }

    // Manual refresh action
    val sampleNow: () -> Unit = {
        val s = engine.sample(context)
        snapshot = s
        memoryHistory.add(
            MemorySample(
                timestamp = s.timestamp,
                usedRamBytes = s.ram.usedBytes,
                availRamBytes = s.ram.availBytes,
                appRamBytes = s.appMemory.appTotalPssBytes
            )
        )
        if (memoryHistory.size > 600) {
            memoryHistory.removeAt(0)
        }

        cpuHistory.add(
            CpuSample(
                timestamp = s.timestamp,
                systemCpuPercent = s.cpu.overallCpuUsagePercent,
                appCpuPercent = s.cpu.slydeCpuUsagePercent
            )
        )
        if (cpuHistory.size > 600) {
            cpuHistory.removeAt(0)
        }
    }

    // Initial immediate sample
    LaunchedEffect(Unit) {
        sampleNow()
    }

    // Lifecycle-aware sampling loop (stops when screen is backgrounded or left)
    var isAppForegrounded by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isAppForegrounded = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isAppForegrounded = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isMonitoringActive, isAppForegrounded) {
        if (!isMonitoringActive || !isAppForegrounded) return@LaunchedEffect
        while (isActive) {
            delay(1500L)
            sampleNow()
        }
    }

    val currentSnapshot = snapshot

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("device_monitor_screen")
        ) {
            val monitorListState = rememberLazyListState()
            LazyColumn(
                state = monitorListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 84.dp,
                    bottom = 40.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (currentSnapshot != null) {
                    // 1. Status Message & Refresh Bar
                    item(key = "dm_status") {
                        Box(modifier = Modifier.slydeListItemMotion(monitorListState, "dm_status")) {
                            StatusSummaryCard(
                                snapshot = currentSnapshot,
                                isLive = isMonitoringActive,
                                onToggleLive = { isMonitoringActive = !isMonitoringActive },
                                onManualRefresh = { scope.launch { sampleNow() } }
                            )
                        }
                    }

                    // 2. RAM Inspection Card with Circular Gauge
                    item(key = "dm_ram") {
                        Box(modifier = Modifier.slydeListItemMotion(monitorListState, "dm_ram")) {
                            RamInspectionCard(
                                ram = currentSnapshot.ram,
                                appMemory = currentSnapshot.appMemory
                            )
                        }
                    }

                    // 3. Live RAM Usage Trend Graph
                    item(key = "dm_ram_graph") {
                        Box(modifier = Modifier.slydeListItemMotion(monitorListState, "dm_ram_graph")) {
                            MemoryGraphCard(
                                samples = memoryHistory,
                                totalRamBytes = currentSnapshot.ram.totalBytes,
                                selectedWindow = selectedTimeWindow,
                                onSelectWindow = { selectedTimeWindow = it }
                            )
                        }
                    }

                    // 4. CPU Inspection Card
                    item(key = "dm_cpu") {
                        Box(modifier = Modifier.slydeListItemMotion(monitorListState, "dm_cpu")) {
                            CpuInspectionCard(
                                cpu = currentSnapshot.cpu
                            )
                        }
                    }

                    // 5. Live CPU Trend Graph
                    item(key = "dm_cpu_graph") {
                        Box(modifier = Modifier.slydeListItemMotion(monitorListState, "dm_cpu_graph")) {
                            CpuGraphCard(
                                samples = cpuHistory,
                                isRestricted = currentSnapshot.cpu.isSystemCpuRestricted,
                                selectedWindow = selectedTimeWindow
                            )
                        }
                    }

                    // 6. SLYDE App Resource Consumption Card
                    item(key = "dm_app_mem") {
                        Box(modifier = Modifier.slydeListItemMotion(monitorListState, "dm_app_mem")) {
                            AppMemoryCard(
                                appMemory = currentSnapshot.appMemory,
                                totalRamBytes = currentSnapshot.ram.totalBytes
                            )
                        }
                    }

                    // 7. Device Hardware & OS Specifications Card
                    item(key = "dm_specs") {
                        Box(modifier = Modifier.slydeListItemMotion(monitorListState, "dm_specs")) {
                            DeviceSpecificationsCard(
                                device = currentSnapshot.device,
                                coreCount = currentSnapshot.cpu.coreCount,
                                totalRam = currentSnapshot.ram.totalBytes
                            )
                        }
                    }
                } else {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Sampling system metrics...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Top Floating Navigation Bar
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = glass.glassSurfaceElevated,
                border = BorderStroke(1.dp, glass.glassBorderStrong),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("device_monitor_back")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = "Device Monitor",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isMonitoringActive) "Live system inspection" else "Monitoring paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isMonitoringActive) EmeraldGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { isMonitoringActive = !isMonitoringActive },
                        modifier = Modifier.testTag("device_monitor_toggle_live")
                    ) {
                        Icon(
                            imageVector = if (isMonitoringActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isMonitoringActive) "Pause live sampling" else "Resume live sampling",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { scope.launch { sampleNow() } },
                        modifier = Modifier.testTag("device_monitor_manual_refresh")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh now",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

/**
 * Status message card displaying simple, non-alarmist health evaluation
 * and sampling controls.
 */
@Composable
private fun StatusSummaryCard(
    snapshot: DeviceMonitorSnapshot,
    isLive: Boolean,
    onToggleLive: () -> Unit,
    onManualRefresh: () -> Unit
) {
    val statusColor = when {
        snapshot.ram.isLowMemory -> AccentDanger
        snapshot.ram.usagePercentage >= 88f -> AccentWarning
        else -> AccentSuccess
    }

    GlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (snapshot.ram.isLowMemory || snapshot.ram.usagePercentage >= 88f) {
                        Icons.Outlined.WarningAmber
                    } else {
                        Icons.Outlined.CheckCircle
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = snapshot.statusMessage,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Last updated: ${snapshot.formattedTime}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * RAM inspection card featuring a circular usage gauge and clean physical memory breakdown.
 */
@Composable
private fun RamInspectionCard(
    ram: RamInfo,
    appMemory: AppMemoryInfo
) {
    val animatedPercentage by animateFloatAsState(
        targetValue = ram.usagePercentage,
        animationSpec = spring(stiffness = 380f),
        label = "ramPercentage"
    )

    val gaugeColor = when {
        ram.usagePercentage >= 90f -> AccentDanger
        ram.usagePercentage >= 78f -> AccentWarning
        else -> MaterialTheme.colorScheme.primary
    }

    GlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Device RAM Overview",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Physical device memory managed by Linux kernel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Circular RAM Gauge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(190.dp)) {
                    val strokeWidth = 14.dp.toPx()
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    val arcOffset = Offset(strokeWidth / 2f, strokeWidth / 2f)

                    // Track background ring
                    drawArc(
                        color = Color.White.copy(alpha = 0.10f),
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = arcOffset,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )

                    // Active sweep arc
                    val sweepProgress = (animatedPercentage / 100f).coerceIn(0f, 1f) * 270f
                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to gaugeColor.copy(alpha = 0.8f),
                            0.75f to gaugeColor,
                            1f to gaugeColor
                        ),
                        startAngle = 135f,
                        sweepAngle = sweepProgress,
                        useCenter = false,
                        topLeft = arcOffset,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                // Center readout: Used RAM / Total RAM
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "${FileFormatUtils.formatBytes(ram.usedBytes)} / ${FileFormatUtils.formatBytes(ram.totalBytes)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${String.format(java.util.Locale.US, "%.1f", animatedPercentage)}% Used",
                        style = MaterialTheme.typography.labelMedium,
                        color = gaugeColor,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${FileFormatUtils.formatBytes(ram.availBytes)} available",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Detailed Memory Breakdown Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricRow("Total Physical RAM", FileFormatUtils.formatBytes(ram.totalBytes))
                MetricRow("Currently Available", FileFormatUtils.formatBytes(ram.availBytes), highlightColor = EmeraldGreen)
                MetricRow("Active Used Memory", FileFormatUtils.formatBytes(ram.usedBytes))
                ram.freeBytes?.let {
                    MetricRow("Kernel Free RAM", FileFormatUtils.formatBytes(it))
                }
                ram.cachedBytes?.let {
                    MetricRow("OS File Cache & Buffers", FileFormatUtils.formatBytes(it + (ram.buffersBytes ?: 0L)))
                }
                MetricRow("SLYDE App Memory", FileFormatUtils.formatBytes(appMemory.appTotalPssBytes), highlightColor = ElectricBlue)
                MetricRow(
                    "Low Memory Threshold",
                    "${FileFormatUtils.formatBytes(ram.thresholdBytes)} (${if (ram.isLowMemory) "ACTIVE" else "Inactive"})",
                    highlightColor = if (ram.isLowMemory) AccentDanger else null
                )
                if (ram.swapTotalBytes != null && ram.swapTotalBytes > 0L) {
                    val swapUsed = ram.swapTotalBytes - (ram.swapFreeBytes ?: 0L)
                    MetricRow(
                        "Swap / ZRAM",
                        "${FileFormatUtils.formatBytes(swapUsed)} / ${FileFormatUtils.formatBytes(ram.swapTotalBytes)}"
                    )
                }
            }
        }
    }
}

/**
 * Smooth historical memory canvas graph with time window filtering.
 */
@Composable
private fun MemoryGraphCard(
    samples: List<MemorySample>,
    totalRamBytes: Long,
    selectedWindow: GraphTimeWindow,
    onSelectWindow: (GraphTimeWindow) -> Unit
) {
    val windowSamples = remember(samples.size, selectedWindow) {
        samples.takeLast(selectedWindow.maxSamples)
    }

    GlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "RAM Usage History",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Window selector chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GraphTimeWindow.entries.forEach { win ->
                        val isSelected = win == selectedWindow
                        Surface(
                            onClick = { onSelectWindow(win) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = win.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Canvas Graph
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.28f))
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                if (windowSamples.size >= 2) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxRam = totalRamBytes.toFloat().coerceAtLeast(1f)
                        val stepX = size.width / (windowSamples.size - 1).toFloat()

                        // Grid lines
                        val gridLines = 3
                        for (i in 1..gridLines) {
                            val y = size.height * (i.toFloat() / (gridLines + 1).toFloat())
                            drawLine(
                                color = Color.White.copy(alpha = 0.08f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        // Path 1: Used RAM
                        val usedPath = Path()
                        val usedAreaPath = Path()
                        windowSamples.forEachIndexed { idx, s ->
                            val x = idx * stepX
                            val y = size.height * (1f - (s.usedRamBytes.toFloat() / maxRam).coerceIn(0f, 1f))
                            if (idx == 0) {
                                usedPath.moveTo(x, y)
                                usedAreaPath.moveTo(x, size.height)
                                usedAreaPath.lineTo(x, y)
                            } else {
                                usedPath.lineTo(x, y)
                                usedAreaPath.lineTo(x, y)
                            }
                        }
                        usedAreaPath.lineTo(size.width, size.height)
                        usedAreaPath.close()

                        drawPath(
                            path = usedAreaPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(ElectricViolet.copy(alpha = 0.28f), Color.Transparent)
                            )
                        )
                        drawPath(
                            path = usedPath,
                            color = ElectricViolet,
                            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Path 2: SLYDE App Memory
                        val appPath = Path()
                        windowSamples.forEachIndexed { idx, s ->
                            val x = idx * stepX
                            val y = size.height * (1f - (s.appRamBytes.toFloat() / maxRam).coerceIn(0f, 1f))
                            if (idx == 0) appPath.moveTo(x, y) else appPath.lineTo(x, y)
                        }
                        drawPath(
                            path = appPath,
                            color = ElectricBlue,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Gathering historical samples...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendItem("Used RAM", ElectricViolet)
                LegendItem("SLYDE App", ElectricBlue)
                Text(
                    text = "${FileFormatUtils.formatBytes(totalRamBytes)} Max",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * CPU inspection card displaying processor architecture, core count,
 * frequency, and real CPU usage.
 */
@Composable
private fun CpuInspectionCard(
    cpu: CpuInfo
) {
    GlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.DeveloperBoard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CPU & Processor",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${cpu.coreCount} Compute Cores • Safe hardware sampling",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricRow("Processor Model", cpu.processorName)
                MetricRow("Core Count", "${cpu.coreCount} Cores")
                MetricRow(
                    "System CPU Load",
                    if (cpu.overallCpuUsagePercent != null) {
                        "${String.format(java.util.Locale.US, "%.1f", cpu.overallCpuUsagePercent)}%"
                    } else {
                        "Restricted by Android system"
                    },
                    highlightColor = cpu.overallCpuUsagePercent?.let { if (it > 80f) AccentWarning else EmeraldGreen }
                )
                MetricRow(
                    "SLYDE CPU Usage",
                    "${String.format(java.util.Locale.US, "%.1f", cpu.slydeCpuUsagePercent)}%",
                    highlightColor = ElectricBlue
                )
                MetricRow(
                    "Reported Frequency",
                    if (cpu.currentFrequencyKHz != null && cpu.currentFrequencyKHz > 0) {
                        if (cpu.currentFrequencyKHz >= 1_000_000) {
                            "${String.format(java.util.Locale.US, "%.2f", cpu.currentFrequencyKHz / 1_000_000f)} GHz"
                        } else {
                            "${cpu.currentFrequencyKHz / 1000} MHz"
                        }
                    } else {
                        "Not available on this device"
                    }
                )
                if (cpu.minFrequencyKHz != null && cpu.maxFrequencyKHz != null && cpu.maxFrequencyKHz > 0) {
                    val minStr = "${cpu.minFrequencyKHz / 1000} MHz"
                    val maxStr = if (cpu.maxFrequencyKHz >= 1_000_000) {
                        "${String.format(java.util.Locale.US, "%.2f", cpu.maxFrequencyKHz / 1_000_000f)} GHz"
                    } else "${cpu.maxFrequencyKHz / 1000} MHz"
                    MetricRow("Operating Range", "$minStr – $maxStr")
                }
            }
        }
    }
}

/**
 * Live CPU usage canvas graph.
 */
@Composable
private fun CpuGraphCard(
    samples: List<CpuSample>,
    isRestricted: Boolean,
    selectedWindow: GraphTimeWindow
) {
    val windowSamples = remember(samples.size, selectedWindow) {
        samples.takeLast(selectedWindow.maxSamples)
    }

    GlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = "CPU Activity History",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.28f))
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                if (windowSamples.size >= 2) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stepX = size.width / (windowSamples.size - 1).toFloat()

                        // Grid lines (25%, 50%, 75%)
                        for (i in 1..3) {
                            val y = size.height * (i / 4f)
                            drawLine(
                                color = Color.White.copy(alpha = 0.08f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        // System CPU line (if available)
                        if (!isRestricted) {
                            val sysPath = Path()
                            windowSamples.forEachIndexed { idx, s ->
                                val pct = s.systemCpuPercent ?: 0f
                                val x = idx * stepX
                                val y = size.height * (1f - (pct / 100f).coerceIn(0f, 1f))
                                if (idx == 0) sysPath.moveTo(x, y) else sysPath.lineTo(x, y)
                            }
                            drawPath(
                                path = sysPath,
                                color = ElectricViolet,
                                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }

                        // SLYDE CPU line
                        val appPath = Path()
                        windowSamples.forEachIndexed { idx, s ->
                            val x = idx * stepX
                            val y = size.height * (1f - (s.appCpuPercent / 100f).coerceIn(0f, 1f))
                            if (idx == 0) appPath.moveTo(x, y) else appPath.lineTo(x, y)
                        }
                        drawPath(
                            path = appPath,
                            color = ElectricBlue,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Gathering CPU samples...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isRestricted) {
                    LegendItem("Global System CPU", ElectricViolet)
                }
                LegendItem("SLYDE Process CPU", ElectricBlue)
                Text(
                    text = "100% Max",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * SLYDE app memory consumption card inspecting JVM heap, Native heap, and PSS.
 */
@Composable
private fun AppMemoryCard(
    appMemory: AppMemoryInfo,
    totalRamBytes: Long
) {
    val jvmRatio = (appMemory.jvmHeapUsedBytes.toFloat() / appMemory.jvmHeapMaxBytes.toFloat()).coerceIn(0f, 1f)
    val nativeRatio = (appMemory.nativeHeapAllocatedBytes.toFloat() / appMemory.nativeHeapSizeBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

    GlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ElectricBlue.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Storage,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SLYDE App Memory",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Isolated application process allocation (PID ${appMemory.pid})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricRow("Total Process PSS", FileFormatUtils.formatBytes(appMemory.appTotalPssBytes), highlightColor = ElectricBlue)

                // JVM Heap
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("JVM Java Heap", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${FileFormatUtils.formatBytes(appMemory.jvmHeapUsedBytes)} / ${FileFormatUtils.formatBytes(appMemory.jvmHeapMaxBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    LinearProgressIndicator(
                        progress = { jvmRatio },
                        color = ElectricBlue,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                    )
                }

                // Native Heap
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Native C++ Heap", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${FileFormatUtils.formatBytes(appMemory.nativeHeapAllocatedBytes)} / ${FileFormatUtils.formatBytes(appMemory.nativeHeapSizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    LinearProgressIndicator(
                        progress = { nativeRatio },
                        color = ElectricViolet,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                    )
                }

                MetricRow(
                    "Device RAM Share",
                    String.format(java.util.Locale.US, "%.2f%% of device RAM", (appMemory.appTotalPssBytes.toDouble() / totalRamBytes.toDouble()) * 100.0)
                )
            }
        }
    }
}

/**
 * Compact read-only device information section.
 */
@Composable
private fun DeviceSpecificationsCard(
    device: com.example.data.system.StaticDeviceInfo,
    coreCount: Int,
    totalRam: Long
) {
    val storageRatio = if (device.totalStorageBytes > 0) {
        ((device.totalStorageBytes - device.availableStorageBytes).toFloat() / device.totalStorageBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    GlassCard(cornerRadius = 24.dp, contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(EmeraldGreen.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                        tint = EmeraldGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Device Specifications",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Hardware and system parameters (Read-only)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricRow("Manufacturer", device.manufacturer)
                MetricRow("Model", device.model)
                MetricRow("Android Version", "Android ${device.androidVersion} (API ${device.sdkInt})")
                MetricRow("Board Hardware", device.boardHardware)
                MetricRow("CPU Core Count", "$coreCount Cores")
                MetricRow("Total Physical RAM", FileFormatUtils.formatBytes(totalRam))

                if (device.totalStorageBytes > 0L) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Internal Storage", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${FileFormatUtils.formatBytes(device.totalStorageBytes - device.availableStorageBytes)} / ${FileFormatUtils.formatBytes(device.totalStorageBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        LinearProgressIndicator(
                            progress = { storageRatio },
                            color = EmeraldGreen,
                            trackColor = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        )
                        Text(
                            "${FileFormatUtils.formatBytes(device.availableStorageBytes)} available",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
    highlightColor: Color? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = highlightColor ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun LegendItem(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
