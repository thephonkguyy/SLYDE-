package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import com.example.data.installer.InstalledAppApkPreparer
import com.example.data.installer.PreparedAppPackage
import com.example.model.FileFormatUtils
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.GlassCard
import com.example.ui.components.SlydePremiumDialog
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val installTime: Long,
    val updateTime: Long,
    val sourceDir: String,
    val icon: ImageBitmap?,
    val fileSizeBytes: Long
)

enum class AppFilter(val label: String) {
    USER("User Apps"),
    SYSTEM("System Apps"),
    ALL("All Apps")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppManagerScreen(
    onBack: () -> Unit,
    onEditApplication: (File) -> Unit = {}
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var apps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var filterType by remember { mutableStateOf<AppFilter>(AppFilter.USER) }
    var selectedApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var preparingStatus by remember { mutableStateOf<String?>(null) }
    var prepJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            prepJob?.cancel()
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                PackageManager.GET_META_DATA
            } else {
                0
            }
            val packages = pm.getInstalledPackages(flags)
            val list = packages.mapNotNull { pkg ->
                val appInfo = pkg.applicationInfo ?: return@mapNotNull null
                val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val name = runCatching { appInfo.loadLabel(pm).toString() }.getOrNull() ?: pkg.packageName
                val iconBmp = runCatching {
                    appInfo.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
                }.getOrNull()
                val srcDir = appInfo.sourceDir.orEmpty()
                val fileSz = runCatching { File(srcDir).length() }.getOrDefault(0L)
                val vCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    pkg.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pkg.versionCode.toLong()
                }

                InstalledAppItem(
                    packageName = pkg.packageName,
                    appName = name,
                    versionName = pkg.versionName ?: "1.0",
                    versionCode = vCode,
                    isSystemApp = isSys,
                    installTime = pkg.firstInstallTime,
                    updateTime = pkg.lastUpdateTime,
                    sourceDir = srcDir,
                    icon = iconBmp,
                    fileSizeBytes = fileSz
                )
            }.sortedBy { it.appName.lowercase(Locale.ROOT) }

            withContext(Dispatchers.Main) {
                apps = list
                isLoading = false
            }
        }
    }

    val filteredApps = remember(apps, searchQuery, filterType) {
        apps.filter { app ->
            val matchesSearch = app.appName.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
            val matchesFilter = when (filterType) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.isSystemApp
                AppFilter.SYSTEM -> app.isSystemApp
            }
            matchesSearch && matchesFilter
        }
    }

    AmbientBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("app_manager_screen")
        ) {
            val listState = rememberLazyListState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Header sits strictly above LazyColumn so content never overlaps it
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = glass.glassSurfaceElevated,
                    border = BorderStroke(1.dp, glass.glassBorderStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("app_manager_header")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("app_manager_back")) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "App Manager",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${apps.size} installed applications",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search installed apps…") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("app_search_input")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            AppFilter.entries.forEach { f ->
                                FilterChip(
                                    selected = filterType == f,
                                    onClick = { filterType = f },
                                    label = { Text(f.label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.testTag("filter_chip_${f.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("app_manager_list"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 40.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isLoading) {
                        item(key = "apps_loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    } else if (filteredApps.isEmpty()) {
                        item(key = "apps_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No applications found",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filteredApps, key = { it.packageName }) { app ->
                            AppCard(
                                app = app,
                                onClick = { selectedApp = app },
                                onOpen = {
                                    runCatching {
                                        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                                        if (intent != null) {
                                            context.startActivity(intent)
                                        } else {
                                            scope.launch { snackbarHostState.showSnackbar("No launch activity for ${app.appName}") }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            )
        }
    }

    val currentApp = selectedApp
    if (currentApp != null) {
        ModalBottomSheet(
            onDismissRequest = { selectedApp = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
            ) {
                AppActionSheetContent(
                    app = currentApp,
                    onDismiss = { selectedApp = null },
                onOpen = {
                    selectedApp = null
                    runCatching {
                        context.packageManager.getLaunchIntentForPackage(currentApp.packageName)?.let {
                            context.startActivity(it)
                        }
                    }
                },
                onSettings = {
                    selectedApp = null
                    runCatching {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${currentApp.packageName}")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        context.startActivity(intent)
                    }
                },
                onUninstall = {
                    selectedApp = null
                    runCatching {
                        val intent = Intent(
                            Intent.ACTION_DELETE,
                            Uri.parse("package:${currentApp.packageName}")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        context.startActivity(intent)
                    }
                },
                onEditApplication = {
                    selectedApp = null
                    preparingStatus = "Preparing working copy of ${currentApp.appName}…"
                    prepJob?.cancel()
                    prepJob = scope.launch {
                        val result = InstalledAppApkPreparer.prepareWorkingCopy(
                            context = context,
                            packageName = currentApp.packageName,
                            onProgress = { msg -> preparingStatus = msg }
                        )
                        preparingStatus = null
                        result.onSuccess { prepared ->
                            if (prepared is PreparedAppPackage.SplitXapkBundle) {
                                snackbarHostState.showSnackbar(
                                    "Opened split-APK bundle (${prepared.splitCount} APKs). Original app untouched."
                                )
                            }
                            onEditApplication(prepared.workingFile)
                        }.onFailure { err ->
                            if (err !is CancellationException) {
                                snackbarHostState.showSnackbar(
                                    err.message ?: "Unable to prepare APK working copy for ${currentApp.appName}."
                                )
                            }
                        }
                    }
                },
                onExportApk = {
                    selectedApp = null
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            val src = File(currentApp.sourceDir)
                            if (!src.exists()) throw IllegalStateException("Source APK not found.")
                            val outDir = File(context.getExternalFilesDir(null), "ExportedAPKs")
                            if (!outDir.exists()) outDir.mkdirs()
                            val dest = File(outDir, "${currentApp.appName}_${currentApp.versionName}.apk")
                            FileInputStream(src).use { input ->
                                FileOutputStream(dest).use { output ->
                                    input.copyTo(output)
                                }
                            }
                            withContext(Dispatchers.Main) {
                                snackbarHostState.showSnackbar("Exported APK to ${dest.absolutePath}")
                            }
                        }.onFailure { err ->
                            withContext(Dispatchers.Main) {
                                snackbarHostState.showSnackbar("Export failed: ${err.message}")
                            }
                        }
                    }
                }
            )
            }
        }
    }

    preparingStatus?.let { statusMessage ->
        SlydePremiumDialog(
            onDismissRequest = {
                prepJob?.cancel()
                prepJob = null
                preparingStatus = null
            },
            maxWidth = 360.dp,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Preparing APK Editor",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            prepJob?.cancel()
                            prepJob = null
                            preparingStatus = null
                        }
                    ) {
                        Text("Cancel")
                    }
                }
            }
        }
    }
}

@Composable
private fun AppCard(
    app: InstalledAppItem,
    onClick: () -> Unit,
    onOpen: () -> Unit
) {
    GlassCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(14.dp),
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                if (app.icon != null) {
                    Image(
                        bitmap = app.icon,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp)
                    )
                } else {
                    Icon(
                        Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${app.packageName} • v${app.versionName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${FileFormatUtils.formatBytes(app.fileSizeBytes)} • ${if (app.isSystemApp) "System" else "User"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (app.isSystemApp) MaterialTheme.colorScheme.onSurfaceVariant else ElectricBlue
                )
            }

            IconButton(
                onClick = onOpen,
                modifier = Modifier.testTag("open_app_${app.packageName}")
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Open app",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
internal fun AppActionSheetContent(
    app: InstalledAppItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onSettings: () -> Unit,
    onUninstall: () -> Unit,
    onExportApk: () -> Unit,
    onEditApplication: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                if (app.icon != null) {
                    Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(44.dp))
                } else {
                    Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(app.appName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

        ActionSheetButton(
            imageVector = Icons.Rounded.PlayArrow,
            label = "Open Application",
            onClick = onOpen,
            modifier = Modifier.testTag("action_open_application")
        )
        ActionSheetButton(
            imageVector = Icons.Outlined.Settings,
            label = "App System Settings",
            onClick = onSettings,
            modifier = Modifier.testTag("action_app_settings")
        )
        ActionSheetButton(
            imageVector = Icons.Outlined.Download,
            label = "Export APK File",
            onClick = onExportApk,
            modifier = Modifier.testTag("action_export_apk")
        )
        ActionSheetButton(
            imageVector = Icons.Outlined.Edit,
            label = "Edit Application",
            onClick = onEditApplication,
            modifier = Modifier.testTag("action_edit_application")
        )
        if (!app.isSystemApp) {
            ActionSheetButton(
                imageVector = Icons.Outlined.Delete,
                label = "Uninstall Application",
                tint = MaterialTheme.colorScheme.error,
                onClick = onUninstall,
                modifier = Modifier.testTag("action_uninstall_application")
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun ActionSheetButton(
    imageVector: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.06f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(imageVector, contentDescription = null, tint = tint)
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = tint)
        }
    }
}
