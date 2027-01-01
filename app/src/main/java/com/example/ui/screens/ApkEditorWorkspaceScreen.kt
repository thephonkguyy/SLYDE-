package com.example.ui.screens

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.installer.InstalledAppApkPreparer
import com.example.data.installer.PreparedAppPackage
import com.example.model.FileFormatUtils
import com.example.ui.components.GlassCard
import com.example.ui.components.SlydePremiumDialog
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ApkProjectRecord(
    val id: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val status: String,
    val lastModified: Long,
    val filePath: String,
    val isSplit: Boolean
)

private const val PROJECTS_FILE_NAME = "slyde_apk_projects.json"

fun loadApkProjects(context: Context): List<ApkProjectRecord> {
    return runCatching {
        val file = File(context.filesDir, PROJECTS_FILE_NAME)
        if (!file.exists()) return emptyList()
        val jsonString = file.readText(Charsets.UTF_8)
        val arr = JSONArray(jsonString)
        val list = mutableListOf<ApkProjectRecord>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(
                ApkProjectRecord(
                    id = obj.optString("id"),
                    appName = obj.optString("appName"),
                    packageName = obj.optString("packageName"),
                    versionName = obj.optString("versionName", "1.0"),
                    status = obj.optString("status", "Ready"),
                    lastModified = obj.optLong("lastModified", System.currentTimeMillis()),
                    filePath = obj.optString("filePath"),
                    isSplit = obj.optBoolean("isSplit", false)
                )
            )
        }
        list.sortedByDescending { it.lastModified }
    }.getOrDefault(emptyList())
}

fun saveApkProject(context: Context, project: ApkProjectRecord) {
    runCatching {
        val file = File(context.filesDir, PROJECTS_FILE_NAME)
        val current = loadApkProjects(context).toMutableList()
        current.removeAll { it.packageName == project.packageName || it.filePath == project.filePath }
        current.add(0, project)
        val arr = JSONArray()
        current.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("appName", p.appName)
                    put("packageName", p.packageName)
                    put("versionName", p.versionName)
                    put("status", p.status)
                    put("lastModified", p.lastModified)
                    put("filePath", p.filePath)
                    put("isSplit", p.isSplit)
                }
            )
        }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }
}

fun deleteApkProjectRecord(context: Context, id: String) {
    runCatching {
        val file = File(context.filesDir, PROJECTS_FILE_NAME)
        val current = loadApkProjects(context).toMutableList()
        current.removeAll { it.id == id }
        val arr = JSONArray()
        current.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("appName", p.appName)
                    put("packageName", p.packageName)
                    put("versionName", p.versionName)
                    put("status", p.status)
                    put("lastModified", p.lastModified)
                    put("filePath", p.filePath)
                    put("isSplit", p.isSplit)
                }
            )
        }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }
}

enum class ApkEditorTab(val label: String, val icon: ImageVector) {
    PROJECTS("Projects", Icons.Outlined.Folder),
    APPS("Apps", Icons.Outlined.Apps),
    EXPORTED_APK("Exported APKs", Icons.Outlined.FolderZip),
    EXPORTED_BUNDLES("Exported Bundles", Icons.Outlined.Extension),
    STORAGE("From Storage", Icons.Outlined.FolderOpen)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkEditorWorkspaceScreen(
    onBack: () -> Unit,
    onOpenApkFile: (File) -> Unit,
    onPickSafApk: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableStateOf(ApkEditorTab.PROJECTS) }
    var projects by remember { mutableStateOf(loadApkProjects(context)) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var isLoadingApps by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var appFilter by remember { mutableStateOf(AppFilter.USER) }
    var preparingStatus by remember { mutableStateOf<String?>(null) }
    var prepJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            prepJob?.cancel()
        }
    }

    var exportedApks by remember { mutableStateOf<List<File>>(emptyList()) }
    var exportedBundles by remember { mutableStateOf<List<File>>(emptyList()) }
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) { SimpleDateFormat("MMM dd, HH:mm", locale) }

    fun refreshStorageFiles() {
        scope.launch(Dispatchers.IO) {
            val rebuiltDir = com.example.data.installer.ApkEditorEngine.getDefaultRebuildOutputDir(context)
            val cacheDir = File(context.cacheDir, "app_editor_workspace")
            val allFiles = mutableListOf<File>()
            rebuiltDir.listFiles()?.let { allFiles.addAll(it.filter { f -> f.isFile }) }
            cacheDir.listFiles()?.let { allFiles.addAll(it.filter { f -> f.isFile }) }

            val apks = allFiles.filter { it.extension.lowercase(Locale.ROOT) == "apk" }
                .sortedByDescending { it.lastModified() }
            val bundles = allFiles.filter { it.extension.lowercase(Locale.ROOT) in setOf("xapk", "apks", "zip") }
                .sortedByDescending { it.lastModified() }

            withContext(Dispatchers.Main) {
                exportedApks = apks
                exportedBundles = bundles
                projects = loadApkProjects(context)
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshStorageFiles()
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
                installedApps = list
                isLoadingApps = false
            }
        }
    }

    fun prepareAndOpenApp(item: InstalledAppItem) {
        prepJob?.cancel()
        prepJob = scope.launch {
            preparingStatus = "Preparing working copy for ${item.appName}..."
            val result = InstalledAppApkPreparer.prepareWorkingCopy(context, item.packageName) { statusMsg ->
                preparingStatus = statusMsg
            }
            preparingStatus = null
            result.onSuccess { prepared ->
                val record = ApkProjectRecord(
                    id = java.util.UUID.randomUUID().toString(),
                    appName = prepared.displayName,
                    packageName = prepared.packageName,
                    versionName = prepared.versionName,
                    status = if (prepared.isSplitBundle) "Split XAPK Bundle" else "Ready to Edit",
                    lastModified = System.currentTimeMillis(),
                    filePath = prepared.workingFile.absolutePath,
                    isSplit = prepared.isSplitBundle
                )
                saveApkProject(context, record)
                projects = loadApkProjects(context)
                onOpenApkFile(prepared.workingFile)
            }.onFailure { err ->
                if (err !is CancellationException) {
                    snackbarHostState.showSnackbar(err.message ?: "Failed to prepare APK working copy.")
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("apk_editor_workspace_screen"),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "APK Editor Workspace",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Inspect, modify, rebuild & sign Android packages",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { refreshStorageFiles() }) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh workspace"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.95f)
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ApkEditorTab.entries.forEach { tab ->
                        val selected = selectedTab == tab
                        FilterChip(
                            selected = selected,
                            onClick = { selectedTab = tab },
                            leadingIcon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = { Text(tab.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("apk_editor_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                when (selectedTab) {
                    ApkEditorTab.PROJECTS -> {
                        if (projects.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(56.dp)
                                    )
                                    Text(
                                        "No Active APK Projects",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "Select an installed app from the 'Apps' tab or pick an APK from storage to create an isolated editing project.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    Button(
                                        onClick = { selectedTab = ApkEditorTab.APPS }
                                    ) {
                                        Icon(Icons.Outlined.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Browse Installed Apps")
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                items(projects, key = { it.id }) { proj ->
                                    val file = File(proj.filePath)
                                    val exists = file.exists()
                                    GlassCard(
                                        cornerRadius = 16.dp,
                                        contentPadding = PaddingValues(16.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = proj.appName,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = proj.packageName,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (proj.isSplit) MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                ) {
                                                    Text(
                                                        text = if (proj.isSplit) "XAPK Split" else "Standard APK",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (proj.isSplit) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Version: ${proj.versionName} • Modified: ${dateFormatter.format(Date(proj.lastModified))}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (!exists) {
                                                    Text(
                                                        text = "File missing",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        deleteApkProjectRecord(context, proj.id)
                                                        projects = loadApkProjects(context)
                                                    }
                                                ) {
                                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Remove")
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Button(
                                                    onClick = {
                                                        if (exists) {
                                                            onOpenApkFile(file)
                                                        } else {
                                                            scope.launch {
                                                                snackbarHostState.showSnackbar("Working copy file no longer exists on disk.")
                                                            }
                                                        }
                                                    }
                                                ) {
                                                    Icon(Icons.Outlined.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Open Editor")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ApkEditorTab.APPS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search installed apps...") },
                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Outlined.Clear, contentDescription = "Clear")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("apk_editor_app_search")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppFilter.entries.forEach { f ->
                                    val sel = appFilter == f
                                    FilterChip(
                                        selected = sel,
                                        onClick = { appFilter = f },
                                        label = { Text(f.label) }
                                    )
                                }
                            }

                            if (isLoadingApps) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                val filtered = installedApps.filter { app ->
                                    val matchesSearch = app.appName.contains(searchQuery, ignoreCase = true) ||
                                        app.packageName.contains(searchQuery, ignoreCase = true)
                                    val matchesFilter = when (appFilter) {
                                        AppFilter.USER -> !app.isSystemApp
                                        AppFilter.SYSTEM -> app.isSystemApp
                                        AppFilter.ALL -> true
                                    }
                                    matchesSearch && matchesFilter
                                }

                                if (filtered.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text("No matching applications found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(bottom = 24.dp)
                                    ) {
                                        items(filtered, key = { it.packageName }) { app ->
                                            GlassCard(
                                                cornerRadius = 14.dp,
                                                contentPadding = PaddingValues(12.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    if (app.icon != null) {
                                                        Image(
                                                            bitmap = app.icon,
                                                            contentDescription = null,
                                                            modifier = Modifier
                                                                .size(44.dp)
                                                                .clip(RoundedCornerShape(10.dp))
                                                        )
                                                    } else {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(44.dp)
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(Icons.Outlined.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                                        }
                                                    }

                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                text = app.appName,
                                                                style = MaterialTheme.typography.titleSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f, fill = false)
                                                            )
                                                            if (app.isSystemApp) {
                                                                Surface(
                                                                    shape = CircleShape,
                                                                    color = MaterialTheme.colorScheme.surfaceVariant
                                                                ) {
                                                                    Text(
                                                                        "System",
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Text(
                                                            text = "${app.packageName} • v${app.versionName} • ${FileFormatUtils.formatBytes(app.fileSizeBytes)}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }

                                                    Button(
                                                        onClick = { prepareAndOpenApp(app) },
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                                    ) {
                                                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Edit")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ApkEditorTab.EXPORTED_APK -> {
                        if (exportedApks.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No exported APK files found in workspace.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                items(exportedApks, key = { it.absolutePath }) { file ->
                                    GlassCard(cornerRadius = 14.dp, contentPadding = PaddingValues(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Outlined.FolderZip, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(file.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${FileFormatUtils.formatBytes(file.length())} • ${dateFormatter.format(Date(file.lastModified()))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Button(onClick = { onOpenApkFile(file) }) {
                                                Text("Open")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ApkEditorTab.EXPORTED_BUNDLES -> {
                        if (exportedBundles.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No exported XAPK/split bundles found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                items(exportedBundles, key = { it.absolutePath }) { file ->
                                    GlassCard(cornerRadius = 14.dp, contentPadding = PaddingValues(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Outlined.Extension, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(file.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("Bundle • ${FileFormatUtils.formatBytes(file.length())}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Button(onClick = { onOpenApkFile(file) }) {
                                                Text("Open")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ApkEditorTab.STORAGE -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.padding(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(56.dp)
                                )
                                Text(
                                    "Pick APK or XAPK from Device Storage",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Text(
                                    "Open any Android package archive (.apk) or split bundle (.xapk, .apks) directly from Downloads, SD Card, or USB OTG storage to inspect and edit.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Button(
                                    onClick = onPickSafApk,
                                    modifier = Modifier.testTag("pick_apk_from_storage_button")
                                ) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Browse Storage Files")
                                }
                            }
                        }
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
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(34.dp), strokeWidth = 3.dp)
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Text(
                            text = "Creating isolated working copy...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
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
}
