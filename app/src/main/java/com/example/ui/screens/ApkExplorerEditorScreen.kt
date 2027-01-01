package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.WarningAmber
import com.example.ui.components.LiquidGlassSquashToggle
import com.example.ui.components.SlydeAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import com.example.data.installer.ApkDestinationStatus
import com.example.data.installer.ApkEditPlan
import com.example.data.installer.ApkEditorEngine
import com.example.data.installer.ApkEntryMeta
import com.example.data.installer.ApkFileSaver
import com.example.data.installer.ApkInspectSnapshot
import com.example.data.installer.ApkRebuildResult
import com.example.data.installer.ApkSaveDestination
import com.example.data.installer.ApkSaveDestinationStore
import com.example.data.installer.ApkSavePayload
import com.example.data.installer.ApkSaveProgress
import com.example.data.installer.ApkSaveRequest
import com.example.data.installer.PackageInstallState
import com.example.data.storage.ArchiveEngine
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.ApkArchiveBrowseUtils
import com.example.ui.components.ApkEntryPreviewDialog
import com.example.ui.components.ApkFolderListing
import com.example.ui.components.ApkManagementHeader
import com.example.ui.components.ApkSaveConflictDialog
import com.example.ui.components.ApkSaveDestinationSheet
import com.example.ui.components.ApkSaveProgressDialog
import com.example.ui.components.ApkVirtualFolder
import com.example.ui.components.CodeTextEditorDialog
import com.example.ui.components.GlassCard
import com.example.ui.components.SlydeLinearProgressIndicator
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry

enum class ApkPrepState {
    PREPARING,
    VALIDATING,
    LOADING_EDITOR,
    READY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkExplorerEditorScreen(
    item: FileItem,
    onBack: () -> Unit,
    onPreviewEntry: (archiveItem: FileItem, entryName: String) -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onShareRebuiltFile: ((File) -> Unit)? = null,
    onOpenRebuiltFile: ((File) -> Unit)? = null,
    initialEditMode: Boolean = false,
    externalEditMode: Boolean? = null,
    onEditModeChanged: ((Boolean) -> Unit)? = null,
    showTopChrome: Boolean = true,
    onExtractAll: (() -> Unit)? = null,
    installState: PackageInstallState = PackageInstallState.Idle,
    onInstallClick: () -> Unit = {},
    onNativeInstallClick: () -> Unit = {},
    onRequestInstallPermission: () -> Unit = {},
    onRetryInspectPackage: () -> Unit = {},
    onOpenInstalledApp: (String?) -> Unit = {},
    onOpenAppInfo: (String) -> Unit = {},
    onUninstallApp: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var snapshot by remember(item.uri) { mutableStateOf<ApkInspectSnapshot?>(null) }
    var error by remember(item.uri) { mutableStateOf<String?>(null) }
    var prepState by remember(item.uri) { mutableStateOf(ApkPrepState.PREPARING) }
    var prepProgress by remember(item.uri) { mutableFloatStateOf(0.25f) }
    var prepMessage by remember(item.uri) { mutableStateOf("Preparing APK working copy…") }
    val isXapkBundle = remember(item.name) { item.name.lowercase(Locale.ROOT).endsWith(".xapk") }
    var localEditMode by remember(item.uri) { mutableStateOf(initialEditMode) }
    val isEditMode = externalEditMode ?: localEditMode
    val setEditMode: (Boolean) -> Unit = { next ->
        localEditMode = next
        onEditModeChanged?.invoke(next)
    }

    var searchQuery by remember(item.uri) { mutableStateOf("") }
    var subfolderSearchExpanded by remember(item.uri) { mutableStateOf(false) }
    var browseByFolders by remember(item.uri) { mutableStateOf(true) }
    var currentDir by remember(item.uri) { mutableStateOf("") }
    var selectedEntries by remember(item.uri) { mutableStateOf<Set<String>>(emptySet()) }
    var selectionMode by remember(item.uri) { mutableStateOf(false) }
    var prepJob by remember(item.uri) { mutableStateOf<Job?>(null) }
    var rebuildJob by remember(item.uri) { mutableStateOf<Job?>(null) }
    var saveJob by remember(item.uri) { mutableStateOf<Job?>(null) }

    // Scroll state hoisted outside bodyContent and tracked per directory so opening folders
    // always starts cleanly below the folder header while Back/preview return preserves position.
    val rootListState = remember(item.uri) { LazyListState() }
    val folderListState = remember(item.uri) { LazyListState() }
    val savedDirScrollPositions = remember(item.uri) { mutableMapOf<String, Pair<Int, Int>>() }
    var pendingRestoreDir by remember(item.uri) { mutableStateOf<String?>(null) }
    var loadedDirForListing by remember(item.uri) { mutableStateOf<String?>(null) }
    var lastScrolledDir by remember(item.uri) { mutableStateOf<String?>(null) }

    val navigateToDirectory: (String, Boolean) -> Unit = { targetDir, isBack ->
        val normalizedTarget = ApkArchiveBrowseUtils.normalizeDirPrefix(targetDir)
        if (normalizedTarget != currentDir) {
            val activeState = if (currentDir.isEmpty()) rootListState else folderListState
            savedDirScrollPositions[currentDir] = activeState.firstVisibleItemIndex to activeState.firstVisibleItemScrollOffset
            pendingRestoreDir = if (isBack) normalizedTarget else null
            currentDir = normalizedTarget
        }
    }

    LaunchedEffect(currentDir, browseByFolders, loadedDirForListing) {
        if (!browseByFolders) return@LaunchedEffect
        if (loadedDirForListing != currentDir) return@LaunchedEffect
        if (lastScrolledDir == currentDir) return@LaunchedEffect
        lastScrolledDir = currentDir
        val targetState = if (currentDir.isEmpty()) rootListState else folderListState
        val restore = if (pendingRestoreDir == currentDir) savedDirScrollPositions[currentDir] else null
        pendingRestoreDir = null
        if (restore != null) {
            targetState.scrollToItem(restore.first.coerceAtLeast(0), restore.second.coerceAtLeast(0))
        } else {
            targetState.scrollToItem(0, 0)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            selectedEntries = emptySet()
            selectionMode = false
            prepJob?.cancel()
            rebuildJob?.cancel()
            saveJob?.cancel()
        }
    }

    var isRebuilding by remember(item.uri) { mutableStateOf(false) }
    var rebuildProgress by remember(item.uri) { mutableFloatStateOf(0f) }
    var rebuildStage by remember(item.uri) { mutableStateOf("") }
    var lastRebuildResult by remember(item.uri) { mutableStateOf<ApkRebuildResult?>(null) }
    var signWithV1Key by remember(item.uri) { mutableStateOf(true) }
    var isExtracting by remember(item.uri) { mutableStateOf(false) }

    // Destination folder & real save state
    val quickDestinations = remember(context) { ApkFileSaver.getQuickDestinations(context) }
    var rememberDestination by remember { mutableStateOf(ApkSaveDestinationStore.isRememberEnabled(context)) }
    var selectedDestination by remember {
        mutableStateOf(
            ApkSaveDestinationStore.loadRememberedDestination(context) ?: quickDestinations.first()
        )
    }
    var selectedDestinationStatus by remember {
        mutableStateOf(ApkDestinationStatus(selectedDestination, isAvailable = true))
    }
    LaunchedEffect(selectedDestination) {
        selectedDestinationStatus = withContext(Dispatchers.IO) {
            ApkFileSaver.checkDestinationStatus(context, selectedDestination)
        }
    }

    var showSaveSheet by remember { mutableStateOf(false) }
    var pendingSaveTitle by remember { mutableStateOf("") }
    var pendingSaveSubtitle by remember { mutableStateOf("") }
    var pendingSaveRequests by remember { mutableStateOf<List<ApkSaveRequest>>(emptyList()) }
    var pendingSaveModifiedEntry by remember { mutableStateOf<ApkEntryMeta?>(null) }
    var saveModifiedVersion by remember { mutableStateOf(true) }
    var pendingSaveAsRequest by remember { mutableStateOf<ApkSaveRequest?>(null) }
    var conflictRequests by remember { mutableStateOf<List<ApkSaveRequest>?>(null) }
    var conflictingNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var activeSaveProgress by remember { mutableStateOf<ApkSaveProgress?>(null) }

    // Non-destructive staged edits
    var deletedEntries by remember(item.uri) { mutableStateOf<Set<String>>(emptySet()) }
    var renamedEntries by remember(item.uri) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var editedTextEntries by remember(item.uri) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var replacedBinaryEntries by remember(item.uri) { mutableStateOf<Map<String, ByteArray>>(emptyMap()) }
    var addedFiles by remember(item.uri) { mutableStateOf<Map<String, ByteArray>>(emptyMap()) }
    var addedDirectories by remember(item.uri) { mutableStateOf<Set<String>>(emptySet()) }

    // Active sheets / dialogs
    var previewingEntry by remember { mutableStateOf<ApkEntryMeta?>(null) }
    var actionMenuEntry by remember { mutableStateOf<ApkEntryMeta?>(null) }
    var infoEntry by remember { mutableStateOf<ApkEntryMeta?>(null) }
    var editingEntryName by remember { mutableStateOf<String?>(null) }
    var editingEntryText by remember { mutableStateOf("") }
    var editingEntryEncoding by remember { mutableStateOf("UTF-8") }
    var pendingRestoreEditor by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var pendingReplaceEntryName by remember { mutableStateOf<String?>(null) }
    var renamingEntryName by remember { mutableStateOf<String?>(null) }
    var renameTargetInput by remember { mutableStateOf("") }
    var showAddFolderDialog by remember { mutableStateOf(false) }
    var newFolderNameInput by remember { mutableStateOf("") }
    var showChangesPreviewDialog by remember { mutableStateOf(false) }

    BackHandler {
        when {
            browseByFolders && searchQuery.isBlank() && currentDir.isNotEmpty() -> {
                val trimmed = currentDir.trimEnd('/')
                val parent = trimmed.substringBeforeLast('/', "")
                val nextDir = if (parent.isEmpty()) "" else "$parent/"
                navigateToDirectory(nextDir, true)
            }
            selectionMode -> {
                selectionMode = false
                selectedEntries = emptySet()
            }
            else -> onBack()
        }
    }

    val editPlan = remember(
        deletedEntries, renamedEntries, editedTextEntries, replacedBinaryEntries, addedFiles, addedDirectories
    ) {
        ApkEditPlan(
            deletedEntries = deletedEntries,
            renamedEntries = renamedEntries,
            replacedTextEntries = editedTextEntries,
            replacedBinaryEntries = replacedBinaryEntries,
            addedFiles = addedFiles,
            addedDirectories = addedDirectories
        )
    }

    val resetAllEdits = {
        deletedEntries = emptySet()
        renamedEntries = emptyMap()
        editedTextEntries = emptyMap()
        replacedBinaryEntries = emptyMap()
        addedFiles = emptyMap()
        addedDirectories = emptySet()
    }

    val addFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri: Uri? ->
        if (pickedUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                readPickedFileBounded(context, pickedUri, maxBytes = 8 * 1024 * 1024)
            }.onSuccess { (name, bytes) ->
                val targetDir = if (browseByFolders && currentDir.isNotEmpty()) currentDir else "assets/"
                val clean = "$targetDir${name.replace(Regex("[\\\\/]"), "_")}"
                if (!ApkEditorEngine.isSafeArchiveEntryPath(clean)) {
                    snackbarHostState.showSnackbar("Unsafe filename blocked.")
                } else {
                    addedFiles = addedFiles + (clean to bytes)
                    snackbarHostState.showSnackbar("Staged $clean for rebuild")
                }
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.message ?: "Failed to stage file")
            }
        }
    }

    val replaceFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri: Uri? ->
        val targetEntry = pendingReplaceEntryName
        pendingReplaceEntryName = null
        if (pickedUri == null || targetEntry == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                readPickedFileBounded(context, pickedUri, maxBytes = 8 * 1024 * 1024)
            }.onSuccess { (_, bytes) ->
                replacedBinaryEntries = replacedBinaryEntries + (targetEntry to bytes)
                editedTextEntries = editedTextEntries - targetEntry
                deletedEntries = deletedEntries - targetEntry
                snackbarHostState.showSnackbar("Staged replacement for $targetEntry (${FileFormatUtils.formatBytes(bytes.size.toLong())})")
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.message ?: "Failed to replace entry")
            }
        }
    }

    val saveRebuiltAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { destUri: Uri? ->
        val built = lastRebuildResult?.outputFile ?: return@rememberLauncherForActivityResult
        if (destUri == null || !built.exists()) return@rememberLauncherForActivityResult
        saveJob?.cancel()
        activeSaveProgress = ApkSaveProgress(1, 1, built.name, 0L, built.length(), 0f)
        saveJob = scope.launch {
            val req = ApkSaveRequest(
                fileName = built.name,
                payload = ApkSavePayload.LocalFile(built),
                expectedSizeBytes = built.length()
            )
            ApkFileSaver.saveRequestToUri(context, destUri, req) { written, total ->
                val frac = if (total > 0L) (written.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                activeSaveProgress = ApkSaveProgress(1, 1, built.name, written, total, frac)
            }.onSuccess {
                activeSaveProgress = null
                snackbarHostState.showSnackbar("Saved copy of ${built.name}")
            }.onFailure { err ->
                activeSaveProgress = null
                if (err !is kotlinx.coroutines.CancellationException) {
                    snackbarHostState.showSnackbar(err.message ?: "Failed saving rebuilt APK copy")
                } else {
                    snackbarHostState.showSnackbar("Save cancelled.")
                }
            }
        }
    }

    val saveSingleAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri: Uri? ->
        val req = pendingSaveAsRequest
        pendingSaveAsRequest = null
        if (destUri == null || req == null) return@rememberLauncherForActivityResult
        saveJob?.cancel()
        activeSaveProgress = ApkSaveProgress(1, 1, req.fileName, 0L, req.expectedSizeBytes, 0f)
        saveJob = scope.launch {
            ApkFileSaver.saveRequestToUri(context, destUri, req) { written, total ->
                val frac = if (total > 0L) (written.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                activeSaveProgress = ApkSaveProgress(1, 1, req.fileName, written, total, frac)
            }.onSuccess {
                activeSaveProgress = null
                snackbarHostState.showSnackbar("Saved ${req.fileName}")
            }.onFailure { err ->
                activeSaveProgress = null
                if (err is kotlinx.coroutines.CancellationException) {
                    snackbarHostState.showSnackbar("Save cancelled.")
                } else {
                    snackbarHostState.showSnackbar(err.message ?: "Failed saving ${req.fileName}")
                }
            }
        }
    }

    val pickSaveFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        ApkFileSaver.takePersistableSafPermissions(context, treeUri)
        val picked = ApkFileSaver.fromSafTreeUri(context, treeUri)
        selectedDestination = picked
        if (rememberDestination) {
            ApkSaveDestinationStore.saveDestination(context, picked)
        }
    }

    val executeSaveRequests: (List<ApkSaveRequest>) -> Unit = { requests ->
        saveJob?.cancel()
        val dest = selectedDestination
        activeSaveProgress = ApkSaveProgress(
            currentIndex = 1,
            totalCount = requests.size,
            currentFileName = requests.firstOrNull()?.fileName.orEmpty(),
            bytesWritten = 0L,
            totalBytes = requests.sumOf { it.expectedSizeBytes.coerceAtLeast(0L) },
            fraction = 0f
        )
        saveJob = scope.launch {
            val res = ApkFileSaver.saveRequestsToDestination(
                context = context,
                destination = dest,
                requests = requests,
                onProgress = { progress -> activeSaveProgress = progress }
            )
            activeSaveProgress = null
            res.onSuccess { summary ->
                if (summary.savedCount > 0 && selectedEntries.isNotEmpty() && requests.size > 1) {
                    selectionMode = false
                    selectedEntries = emptySet()
                }
                val msg = when {
                    summary.savedCount > 0 && !summary.hasFailures ->
                        if (summary.savedCount == 1) "Saved ${summary.savedNames.first()} to ${dest.displayName}"
                        else "Saved ${summary.savedCount} file(s) to ${dest.displayName}"
                    summary.savedCount > 0 && summary.hasFailures ->
                        "Saved ${summary.savedCount}, failed ${summary.failedItems.size}: ${summary.failedItems.first().second}"
                    else ->
                        summary.failedItems.firstOrNull()?.second ?: "Save failed."
                }
                snackbarHostState.showSnackbar(msg)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) {
                    snackbarHostState.showSnackbar("Save cancelled.")
                } else {
                    snackbarHostState.showSnackbar(err.message ?: "Save failed.")
                }
            }
        }
    }

    val startSaveWithConflictCheck: (List<ApkSaveRequest>) -> Unit = { requests ->
        if (activeSaveProgress != null) {
            scope.launch { snackbarHostState.showSnackbar("A save is already in progress.") }
        } else {
            scope.launch {
                val status = withContext(Dispatchers.IO) {
                    ApkFileSaver.checkDestinationStatus(context, selectedDestination)
                }
                selectedDestinationStatus = status
                if (!status.isAvailable) {
                    snackbarHostState.showSnackbar(status.reason ?: "Destination folder unavailable.")
                    return@launch
                }
                val conflicts = ApkFileSaver.checkExistingConflicts(
                    context = context,
                    destination = selectedDestination,
                    fileNames = requests.map { it.fileName }
                )
                if (conflicts.isNotEmpty()) {
                    conflictingNames = conflicts
                    conflictRequests = requests
                } else {
                    executeSaveRequests(requests)
                }
            }
        }
    }

    val openDownloadForEntry: (ApkEntryMeta) -> Unit = { entry ->
        val src = snapshot?.stagedSourceFile
        if (src != null && !entry.isDirectory) {
            val textOv = editedTextEntries[entry.name]
            val binOv = replacedBinaryEntries[entry.name]
            val hasMod = textOv != null || binOv != null
            saveModifiedVersion = true
            pendingSaveModifiedEntry = if (hasMod) entry else null
            val rawName = ApkFileSaver.sanitizeFileName(entry.name)
            val suggestedName = if (hasMod) ApkFileSaver.buildModifiedFileName(rawName) else rawName
            val size = when {
                binOv != null -> binOv.size.toLong()
                textOv != null -> textOv.toByteArray(Charsets.UTF_8).size.toLong()
                else -> entry.sizeBytes
            }
            pendingSaveTitle = if (hasMod) "Save Modified File" else "Download File"
            pendingSaveSubtitle = "$suggestedName • ${FileFormatUtils.formatBytes(size)}"
            pendingSaveRequests = listOf(
                ApkSaveRequest(
                    fileName = suggestedName,
                    payload = ApkSavePayload.ArchiveEntry(
                        sourceFile = src,
                        entryName = entry.name,
                        textOverride = textOv,
                        binaryOverride = binOv
                    ),
                    expectedSizeBytes = size
                )
            )
            showSaveSheet = true
        }
    }

    val launchSaveAsForEntry: (ApkEntryMeta) -> Unit = { entry ->
        val src = snapshot?.stagedSourceFile
        if (src != null && !entry.isDirectory) {
            val textOv = editedTextEntries[entry.name]
            val binOv = replacedBinaryEntries[entry.name]
            val hasMod = textOv != null || binOv != null
            val rawName = ApkFileSaver.sanitizeFileName(entry.name)
            val suggestedName = if (hasMod) ApkFileSaver.buildModifiedFileName(rawName) else rawName
            val size = when {
                binOv != null -> binOv.size.toLong()
                textOv != null -> textOv.toByteArray(Charsets.UTF_8).size.toLong()
                else -> entry.sizeBytes
            }
            pendingSaveAsRequest = ApkSaveRequest(
                fileName = suggestedName,
                payload = ApkSavePayload.ArchiveEntry(
                    sourceFile = src,
                    entryName = entry.name,
                    textOverride = textOv,
                    binaryOverride = binOv
                ),
                expectedSizeBytes = size
            )
            saveSingleAsLauncher.launch(suggestedName)
        }
    }

    val openDownloadForSelected: (Set<String>) -> Unit = { names ->
        val src = snapshot?.stagedSourceFile
        val entriesByName = snapshot?.entries?.associateBy { it.name }.orEmpty()
        val reqs = if (src == null) emptyList() else names.mapNotNull { entryName ->
            val meta = entriesByName[entryName] ?: return@mapNotNull null
            if (meta.isDirectory) return@mapNotNull null
            val textOv = editedTextEntries[entryName]
            val binOv = replacedBinaryEntries[entryName]
            val hasMod = textOv != null || binOv != null
            val rawName = ApkFileSaver.sanitizeFileName(entryName)
            val targetName = if (hasMod) ApkFileSaver.buildModifiedFileName(rawName) else rawName
            val size = when {
                binOv != null -> binOv.size.toLong()
                textOv != null -> textOv.toByteArray(Charsets.UTF_8).size.toLong()
                else -> meta.sizeBytes
            }
            ApkSaveRequest(
                fileName = targetName,
                payload = ApkSavePayload.ArchiveEntry(src, entryName, textOv, binOv),
                expectedSizeBytes = size
            )
        }
        if (reqs.isNotEmpty()) {
            val totalBytes = reqs.sumOf { it.expectedSizeBytes.coerceAtLeast(0L) }
            pendingSaveModifiedEntry = null
            pendingSaveTitle = if (reqs.size == 1) "Download File" else "Download ${reqs.size} Files"
            pendingSaveSubtitle = "${reqs.size} file(s) • ${FileFormatUtils.formatBytes(totalBytes)}"
            pendingSaveRequests = reqs
            showSaveSheet = true
        }
    }

    val openDownloadForFile: (File) -> Unit = { file ->
        if (file.exists()) {
            pendingSaveModifiedEntry = null
            pendingSaveTitle = "Save Rebuilt Package"
            pendingSaveSubtitle = "${file.name} • ${FileFormatUtils.formatBytes(file.length())}"
            pendingSaveRequests = listOf(
                ApkSaveRequest(
                    fileName = file.name,
                    payload = ApkSavePayload.LocalFile(file),
                    expectedSizeBytes = file.length()
                )
            )
            showSaveSheet = true
        }
    }

    LaunchedEffect(item.uri) {
        error = null
        snapshot = null
        prepState = ApkPrepState.PREPARING
        prepProgress = 0.25f
        prepMessage = "Preparing APK package…"

        prepJob?.cancel()
        prepJob = launch(Dispatchers.IO) {
            runCatching {
                coroutineContext.ensureActive()
                prepState = ApkPrepState.VALIDATING
                prepProgress = 0.55f
                prepMessage = "Validating package structure…"

                val snap = ApkEditorEngine.openForInspection(context, item.uri, item.name)
                    .getOrThrow()

                coroutineContext.ensureActive()
                prepState = ApkPrepState.LOADING_EDITOR
                prepProgress = 0.90f
                prepMessage = "Loading APK editor workspace…"

                snap
            }.onSuccess { snap ->
                prepState = ApkPrepState.READY
                prepProgress = 1.0f
                snapshot = snap
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    Log.w("ApkExplorerEditor", "Failed inspecting APK ${item.name}", err)
                    error = err.message ?: "Unable to read APK package (file may be corrupted or inaccessible)."
                }
            }
        }
    }

    DisposableEffect(snapshot) {
        val current = snapshot
        onDispose {
            if (current != null && current.isTemporarySourceCopy) {
                runCatching { current.stagedSourceFile.delete() }
            }
        }
    }

    val openTextEditorFor: (ApkEntryMeta) -> Unit = { entry ->
        val src = snapshot?.stagedSourceFile
        if (src != null && entry.isEditableText) {
            val existingOverride = editedTextEntries[entry.name]
            val binaryOverride = replacedBinaryEntries[entry.name]
            if (existingOverride != null) {
                editingEntryName = entry.name
                editingEntryText = existingOverride
                editingEntryEncoding = "UTF-8"
            } else if (binaryOverride != null) {
                runCatching { ApkEditorEngine.decodeTextWithEncoding(binaryOverride) }
                    .onSuccess { dec ->
                        editingEntryName = entry.name
                        editingEntryText = dec.text
                        editingEntryEncoding = dec.encodingName
                    }
                    .onFailure { err ->
                        scope.launch { snackbarHostState.showSnackbar(err.message ?: "Replaced entry is binary") }
                    }
            } else {
                scope.launch {
                    ApkEditorEngine.readTextEntryWithEncoding(src, entry.name)
                        .onSuccess { dec ->
                            editingEntryName = entry.name
                            editingEntryText = dec.text
                            editingEntryEncoding = dec.encodingName
                        }
                        .onFailure { err ->
                            snackbarHostState.showSnackbar(err.message ?: "Entry is not editable as text")
                        }
                }
            }
        }
    }

    val extractSingleEntry: (ApkEntryMeta) -> Unit = { entry ->
        val src = snapshot?.stagedSourceFile
        if (src != null && !entry.isDirectory) {
            scope.launch {
                val baseDir = context.getExternalFilesDir(null) ?: context.filesDir
                val outDir = File(baseDir, "ExtractedApkEntries")
                ApkEditorEngine.extractSingleEntryToDir(src, entry.name, outDir)
                    .onSuccess { outFile ->
                        snackbarHostState.showSnackbar("Extracted to ${outFile.parentFile?.name}/${outFile.name}")
                    }
                    .onFailure { err ->
                        snackbarHostState.showSnackbar(err.message ?: "Extraction failed")
                    }
            }
        }
    }

    val extractEntriesSet: (Set<String>?) -> Unit = { selected ->
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val folderName = item.name.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(base, "ExtractedApks/$folderName")
        isExtracting = true
        scope.launch {
            ArchiveEngine.extractToLocalDir(context, item.uri, item.name, dest, selected)
                .onSuccess { res ->
                    snackbarHostState.showSnackbar("Extracted ${res.extractedCount} file(s) to ExtractedApks/$folderName")
                    if (selected != null) {
                        selectionMode = false
                        selectedEntries = emptySet()
                    }
                }
                .onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "Extraction failed")
                }
            isExtracting = false
        }
    }

    val allEntries = snapshot?.entries.orEmpty()
    val showFolderHierarchy = browseByFolders && searchQuery.isBlank()
    val isInSubfolder = showFolderHierarchy && currentDir.isNotEmpty()

    var asyncFolderListing by remember(item.uri) { mutableStateOf<ApkFolderListing?>(null) }
    var asyncFilteredEntries by remember(item.uri) { mutableStateOf<List<ApkEntryMeta>>(emptyList()) }
    var isLoadingDirectory by remember(item.uri) { mutableStateOf(false) }

    LaunchedEffect(allEntries, currentDir, showFolderHierarchy, searchQuery) {
        if (allEntries.isEmpty()) {
            asyncFolderListing = ApkFolderListing(emptyList(), emptyList())
            asyncFilteredEntries = emptyList()
            isLoadingDirectory = false
            return@LaunchedEffect
        }
        isLoadingDirectory = true
        if (showFolderHierarchy) {
            val listing = withContext(Dispatchers.Default) {
                ApkArchiveBrowseUtils.listChildren(allEntries, currentDir)
            }
            asyncFolderListing = listing
            loadedDirForListing = currentDir
        } else {
            val filtered = withContext(Dispatchers.Default) {
                if (searchQuery.isBlank()) allEntries
                else allEntries.filter { it.name.contains(searchQuery, ignoreCase = true) }
            }
            asyncFilteredEntries = filtered
        }
        isLoadingDirectory = false
    }

    val visibleFiles = if (showFolderHierarchy) asyncFolderListing?.files.orEmpty() else asyncFilteredEntries
    val visibleFolders = if (showFolderHierarchy) asyncFolderListing?.folders.orEmpty() else emptyList()
    val selectedExtractable = remember(selectedEntries, allEntries) {
        ApkArchiveBrowseUtils.filterSelectedExtractable(selectedEntries, allEntries)
    }

    val bodyContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("apk_explorer_editor_screen")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (showTopChrome) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
            ) {
                if (showTopChrome) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("apk_screen_back")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Android Package Manager",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier.testTag("apk_screen_share")
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = "Share APK")
                        }
                        IconButton(onClick = onOpenExternal) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open externally")
                        }
                    }
                }

                if (isInSubfolder && snapshot != null && error == null) {
                    // Pinned compact Folder Header & Breadcrumb bar so opening a folder
                    // NEVER pushes the file list to the bottom of the screen.
                    val crumbs = remember(currentDir) { ApkArchiveBrowseUtils.breadcrumbs(currentDir) }
                    val currentFolderLabel = currentDir.trimEnd('/').substringAfterLast('/').ifBlank { "Root" }
                    Surface(
                        color = glass.glassSurfaceElevated,
                        border = BorderStroke(0.75.dp, glass.glassBorderStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apk_subfolder_pinned_header")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        val trimmed = currentDir.trimEnd('/')
                                        val parent = trimmed.substringBeforeLast('/', "")
                                        navigateToDirectory(if (parent.isEmpty()) "" else "$parent/", true)
                                    },
                                    modifier = Modifier.testTag("apk_folder_up_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up one folder")
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = currentFolderLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isLoadingDirectory) "Loading folder…"
                                        else "${visibleFolders.size + visibleFiles.size} item(s) • Save to: ${selectedDestination.displayName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { subfolderSearchExpanded = !subfolderSearchExpanded },
                                    modifier = Modifier.testTag("apk_subfolder_search_toggle")
                                ) {
                                    Icon(Icons.Outlined.Search, contentDescription = "Search APK")
                                }
                                IconButton(
                                    onClick = {
                                        selectionMode = !selectionMode
                                        if (!selectionMode) selectedEntries = emptySet()
                                    },
                                    modifier = Modifier.testTag("apk_subfolder_select_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.SelectAll,
                                        contentDescription = if (selectionMode) "Done selecting" else "Select files",
                                        tint = if (selectionMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .testTag("apk_subfolder_breadcrumbs"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                crumbs.forEachIndexed { idx, (label, path) ->
                                    val isCurrent = idx == crumbs.lastIndex
                                    TextButton(
                                        onClick = { navigateToDirectory(path, idx < crumbs.lastIndex) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("apk_breadcrumb_$label")
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!isCurrent) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (subfolderSearchExpanded) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Search APK files & manifest…") },
                                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            if (selectionMode && !isEditMode) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${selectedExtractable.size} selected",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        val pageFiles = visibleFiles.filter { !it.isDirectory }.map { it.name }.toSet()
                                        selectedEntries = selectedEntries + pageFiles
                                    }) { Text("Select All") }
                                    TextButton(
                                        onClick = { openDownloadForSelected(selectedExtractable) },
                                        enabled = selectedExtractable.isNotEmpty()
                                    ) {
                                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Download")
                                    }
                                }
                            }
                        }
                    }

                    LazyColumn(
                        state = folderListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("apk_subfolder_file_list"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isLoadingDirectory) {
                            item(key = "apk_folder_loading") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = visibleFolders,
                                key = { _, folder -> "folder_${folder.fullPrefix}" }
                            ) { _, folder ->
                                ApkFolderRow(
                                    folder = folder,
                                    onOpen = { navigateToDirectory(folder.fullPrefix, false) }
                                )
                            }

                            itemsIndexed(
                                items = visibleFiles,
                                key = { _, e -> "entry_${e.name}" }
                            ) { _, entry ->
                                val isDeleted = entry.name in deletedEntries
                                val renamedTo = renamedEntries[entry.name]
                                val isEdited = entry.name in editedTextEntries
                                val isReplaced = entry.name in replacedBinaryEntries
                                val isSelected = entry.name in selectedEntries
                                ApkEntryRow(
                                    entry = entry,
                                    displayName = entry.name.substringAfterLast('/'),
                                    isEditMode = isEditMode,
                                    showCheckbox = selectionMode && !isEditMode && !entry.isDirectory,
                                    isSelected = isSelected,
                                    isDeleted = isDeleted,
                                    renamedTo = renamedTo,
                                    isEdited = isEdited,
                                    isReplaced = isReplaced,
                                    onToggleSelect = {
                                        selectedEntries = if (isSelected) selectedEntries - entry.name else selectedEntries + entry.name
                                    },
                                    onInspect = {
                                        if (selectionMode && !isEditMode && !entry.isDirectory) {
                                            selectedEntries = if (isSelected) selectedEntries - entry.name else selectedEntries + entry.name
                                        } else if (!entry.isDirectory && !isDeleted) {
                                            previewingEntry = entry
                                        }
                                    },
                                    onEditText = { openTextEditorFor(entry) },
                                    onOpenMenu = { actionMenuEntry = entry },
                                    onToggleDelete = {
                                        deletedEntries = if (isDeleted) deletedEntries - entry.name else deletedEntries + entry.name
                                    }
                                )
                            }

                            if (visibleFolders.isEmpty() && visibleFiles.isEmpty()) {
                                item(key = "apk_empty_folder") {
                                    Text(
                                        text = "Folder is empty.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 24.dp, horizontal = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                LazyColumn(
                    state = rootListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("apk_root_file_list"),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Unified APK Identity, Metadata, INSTALL | OPEN | EDIT & Install Status
                    item(key = "apk_mgmt_header") {
                        ApkManagementHeader(
                            fileName = item.name,
                            fileSizeBytes = item.sizeBytes,
                            installState = installState,
                            isEditMode = isEditMode,
                            hasPendingEdits = editPlan.hasChanges,
                            pendingEditCount = editPlan.changeCount,
                            onInstallClick = onInstallClick,
                            onNativeInstallClick = onNativeInstallClick,
                            onRequestInstallPermission = onRequestInstallPermission,
                            onOpenInstalledApp = onOpenInstalledApp,
                            onToggleEditMode = { setEditMode(!isEditMode) },
                            onOpenAppInfo = onOpenAppInfo,
                            onUninstallApp = onUninstallApp,
                            onRetryInspect = onRetryInspectPackage
                        )
                    }

                    // Mode Switcher, Edit Actions, Search, View Mode & Extraction Controls
                    item(key = "apk_controls_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = glass.glassSurfaceElevated,
                            border = BorderStroke(1.dp, glass.glassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = !isEditMode,
                                        onClick = { setEditMode(false) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text("Inspect Mode", maxLines = 1) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("mode_inspect_chip")
                                    )
                                    FilterChip(
                                        selected = isEditMode,
                                        onClick = { setEditMode(true) },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = {
                                            Text(
                                                if (editPlan.hasChanges) "Edit Mode (${editPlan.changeCount})" else "Edit Mode",
                                                maxLines = 1
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AccentWarning.copy(alpha = 0.22f),
                                            selectedLabelColor = AccentWarning,
                                            selectedLeadingIconColor = AccentWarning
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("mode_edit_chip")
                                    )
                                }

                                if (isEditMode) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = AccentWarning.copy(alpha = 0.12f),
                                        border = BorderStroke(0.5.dp, AccentWarning.copy(alpha = 0.4f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AccentWarning, modifier = Modifier.size(18.dp))
                                            Text(
                                                text = "Modifying an APK invalidates its original signature. Edits rebuild into a NEW copy — original APK stays untouched. Binary AXML/res XML & DEX are inspect-only.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AccentWarning
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { addFileLauncher.launch(arrayOf("*/*")) },
                                            modifier = Modifier.weight(1f).testTag("apk_add_file_button")
                                        ) {
                                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Add File", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                newFolderNameInput = currentDir
                                                showAddFolderDialog = true
                                            },
                                            modifier = Modifier.weight(1f).testTag("apk_add_folder_button")
                                        ) {
                                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Add Folder", maxLines = 1)
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                if (selectedExtractable.isNotEmpty()) {
                                                    extractEntriesSet(selectedExtractable)
                                                } else if (onExtractAll != null) {
                                                    onExtractAll()
                                                } else {
                                                    extractEntriesSet(null)
                                                }
                                            },
                                            enabled = !isExtracting && snapshot != null,
                                            modifier = Modifier.weight(1f).testTag("apk_extract_all_button")
                                        ) {
                                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                when {
                                                    isExtracting -> "Extracting…"
                                                    selectedExtractable.isNotEmpty() -> "Extract (${selectedExtractable.size})"
                                                    else -> "Extract All"
                                                },
                                                maxLines = 1
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                selectionMode = !selectionMode
                                                if (!selectionMode) selectedEntries = emptySet()
                                            },
                                            enabled = snapshot != null,
                                            modifier = Modifier.testTag("apk_select_mode_button")
                                        ) {
                                            Icon(Icons.Outlined.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (selectionMode) "Done" else "Select", maxLines = 1)
                                        }
                                    }
                                }

                                if (selectionMode && !isEditMode) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${selectedExtractable.size} selected",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { openDownloadForSelected(selectedExtractable) },
                                            enabled = selectedExtractable.isNotEmpty(),
                                            modifier = Modifier.testTag("apk_download_selected_button")
                                        ) {
                                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Download")
                                        }
                                        TextButton(
                                            onClick = {
                                                val pageFiles = visibleFiles.filter { !it.isDirectory }.map { it.name }.toSet()
                                                selectedEntries = selectedEntries + pageFiles
                                            }
                                        ) { Text("Select Shown") }
                                        TextButton(
                                            onClick = { selectedEntries = emptySet() },
                                            enabled = selectedEntries.isNotEmpty()
                                        ) { Text("Clear") }
                                    }
                                }

                                // Remembered / active save destination strip
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            pendingSaveModifiedEntry = null
                                            pendingSaveTitle = "Save Destination"
                                            pendingSaveSubtitle = "Choose where downloaded files from this APK are saved."
                                            pendingSaveRequests = emptyList()
                                            showSaveSheet = true
                                        }
                                        .padding(horizontal = 2.dp, vertical = 2.dp)
                                        .testTag("apk_destination_strip"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = if (selectedDestinationStatus.isAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Save to: ${selectedDestination.displayName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Change",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Search APK files & manifest…") },
                                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // View mode toggle: Folders vs All Files
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = browseByFolders,
                                        onClick = { browseByFolders = true },
                                        leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                        label = { Text("Folders", maxLines = 1) },
                                        modifier = Modifier.testTag("apk_view_folders_chip")
                                    )
                                    FilterChip(
                                        selected = !browseByFolders,
                                        onClick = { browseByFolders = false },
                                        leadingIcon = { Icon(Icons.Outlined.List, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                        label = { Text("All Files", maxLines = 1) },
                                        modifier = Modifier.testTag("apk_view_all_chip")
                                    )
                                    Spacer(Modifier.weight(1f))
                                    snapshot?.summary?.let { sum ->
                                        Text(
                                            text = "${sum.totalEntries} items",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Breadcrumb navigation when browsing by folders
                    if (showFolderHierarchy) {
                        item(key = "apk_breadcrumbs") {
                            val crumbs = remember(currentDir) { ApkArchiveBrowseUtils.breadcrumbs(currentDir) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                crumbs.forEachIndexed { idx, (label, path) ->
                                    val isCurrent = idx == crumbs.lastIndex
                                    TextButton(
                                        onClick = { navigateToDirectory(path, idx < crumbs.lastIndex) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("apk_breadcrumb_$label")
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!isCurrent) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Package Metadata Summary Strip
                    snapshot?.summary?.let { sum ->
                        item(key = "apk_summary_strip") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "DEX: ${sum.dexCount} • Res: ${sum.resourceCount} • Libs: ${sum.nativeLibCount} • Assets: ${sum.assetCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (sum.hasV1SignatureFiles) {
                                    Text(
                                        text = "META-INF signed",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AccentSuccess
                                    )
                                }
                            }
                        }
                    }

                    // Rebuilt APK Result Banner with Save Copy, Share, Open Rebuilt APK
                    lastRebuildResult?.let { result ->
                        item(key = "apk_rebuild_result") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = (if (result.integrityVerified) AccentSuccess else AccentWarning).copy(alpha = 0.12f),
                                border = BorderStroke(
                                    0.8.dp,
                                    (if (result.integrityVerified) AccentSuccess else AccentWarning).copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("apk_rebuild_result_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (result.integrityVerified) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = if (result.integrityVerified) AccentSuccess else AccentWarning,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (result.isSigned) {
                                                "Rebuilt & Signed (${result.signatureScheme ?: "v1"})"
                                            } else {
                                                "Rebuilt APK Created (Unsigned)"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (result.integrityVerified) AccentSuccess else AccentWarning
                                        )
                                    }
                                    Text(
                                        text = "${result.outputFile.name} • ${FileFormatUtils.formatBytes(result.outputSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = result.statusNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        TextButton(
                                            onClick = { openDownloadForFile(result.outputFile) },
                                            modifier = Modifier.testTag("apk_download_rebuilt_button")
                                        ) {
                                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Download")
                                        }
                                        TextButton(
                                            onClick = { saveRebuiltAsLauncher.launch(result.outputFile.name) },
                                            modifier = Modifier.testTag("apk_save_rebuilt_copy")
                                        ) {
                                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Save As…")
                                        }
                                        if (onShareRebuiltFile != null) {
                                            TextButton(onClick = { onShareRebuiltFile(result.outputFile) }) {
                                                Text("Share")
                                            }
                                        }
                                        if (onOpenRebuiltFile != null) {
                                            TextButton(onClick = { onOpenRebuiltFile(result.outputFile) }) {
                                                Text("Open Rebuilt")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    when {
                        error != null -> {
                            item(key = "apk_error") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Text(
                                            text = error.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error,
                                            textAlign = TextAlign.Center
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    error = null
                                                    prepJob?.cancel()
                                                    prepJob = scope.launch(Dispatchers.IO) {
                                                        prepState = ApkPrepState.PREPARING
                                                        prepProgress = 0.25f
                                                        prepMessage = "Preparing APK package…"
                                                        ApkEditorEngine.openForInspection(context, item.uri, item.name)
                                                            .onSuccess { snap ->
                                                                prepState = ApkPrepState.READY
                                                                prepProgress = 1.0f
                                                                snapshot = snap
                                                            }
                                                            .onFailure { err ->
                                                                if (err !is kotlinx.coroutines.CancellationException) {
                                                                    error = err.message ?: "Unable to read APK package."
                                                                }
                                                            }
                                                    }
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.testTag("retry_apk_prep_button")
                                            ) {
                                                Text("Retry")
                                            }
                                            Button(
                                                onClick = onBack,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.testTag("cancel_apk_prep_button")
                                            ) {
                                                Text("Cancel")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        snapshot == null -> {
                            item(key = "apk_loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Text(
                                            text = prepMessage,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        SlydeLinearProgressIndicator(
                                            progress = prepProgress,
                                            modifier = Modifier.width(220.dp)
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        OutlinedButton(
                                            onClick = {
                                                prepJob?.cancel()
                                                prepJob = null
                                                snapshot?.let { if (it.isTemporarySourceCopy) runCatching { it.stagedSourceFile.delete() } }
                                                onBack()
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("cancel_apk_prep_button")
                                        ) {
                                            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Cancel Preparation")
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            itemsIndexed(
                                items = addedFiles.entries.toList(),
                                key = { _, e -> "addf_${e.key}" }
                            ) { _, (path, bytes) ->
                                GlassCard(cornerRadius = 14.dp, contentPadding = PaddingValues(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Outlined.NoteAdd, contentDescription = null, tint = AccentSuccess)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(path, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Added • ${FileFormatUtils.formatBytes(bytes.size.toLong())}", style = MaterialTheme.typography.labelSmall, color = AccentSuccess)
                                        }
                                        IconButton(onClick = { addedFiles = addedFiles - path }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Remove staged file")
                                        }
                                    }
                                }
                            }

                            itemsIndexed(
                                items = addedDirectories.toList(),
                                key = { _, d -> "addd_$d" }
                            ) { _, dirPath ->
                                GlassCard(cornerRadius = 14.dp, contentPadding = PaddingValues(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, tint = AccentSuccess)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(dirPath, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Added folder", style = MaterialTheme.typography.labelSmall, color = AccentSuccess)
                                        }
                                        IconButton(onClick = { addedDirectories = addedDirectories - dirPath }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Remove staged folder")
                                        }
                                    }
                                }
                            }

                            itemsIndexed(
                                items = visibleFolders,
                                key = { _, folder -> "folder_${folder.fullPrefix}" }
                            ) { _, folder ->
                                ApkFolderRow(
                                    folder = folder,
                                    onOpen = { navigateToDirectory(folder.fullPrefix, false) }
                                )
                            }

                            itemsIndexed(
                                items = visibleFiles,
                                key = { _, e -> "entry_${e.name}" }
                            ) { _, entry ->
                                val isDeleted = entry.name in deletedEntries
                                val renamedTo = renamedEntries[entry.name]
                                val isEdited = entry.name in editedTextEntries
                                val isReplaced = entry.name in replacedBinaryEntries
                                val isSelected = entry.name in selectedEntries
                                ApkEntryRow(
                                    entry = entry,
                                    displayName = if (showFolderHierarchy) entry.name.substringAfterLast('/') else entry.name,
                                    isEditMode = isEditMode,
                                    showCheckbox = selectionMode && !isEditMode && !entry.isDirectory,
                                    isSelected = isSelected,
                                    isDeleted = isDeleted,
                                    renamedTo = renamedTo,
                                    isEdited = isEdited,
                                    isReplaced = isReplaced,
                                    onToggleSelect = {
                                        selectedEntries = if (isSelected) selectedEntries - entry.name else selectedEntries + entry.name
                                    },
                                    onInspect = {
                                        if (selectionMode && !isEditMode && !entry.isDirectory) {
                                            selectedEntries = if (isSelected) selectedEntries - entry.name else selectedEntries + entry.name
                                        } else if (!entry.isDirectory && !isDeleted) {
                                            previewingEntry = entry
                                        }
                                    },
                                    onEditText = { openTextEditorFor(entry) },
                                    onOpenMenu = { actionMenuEntry = entry },
                                    onToggleDelete = {
                                        deletedEntries = if (isDeleted) deletedEntries - entry.name else deletedEntries + entry.name
                                    }
                                )
                            }

                            if (visibleFolders.isEmpty() && visibleFiles.isEmpty()) {
                                item(key = "apk_empty_folder") {
                                    Text(
                                        text = if (searchQuery.isNotBlank()) "No entries match \"$searchQuery\"." else "Folder is empty.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 24.dp, horizontal = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                }

                if (isEditMode && snapshot != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp, 20.dp, 0.dp, 0.dp),
                        color = glass.glassSurfaceElevated,
                        border = BorderStroke(1.dp, glass.glassBorderStrong),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isXapkBundle) {
                                            "Outer XAPK bundle (inner APKs keep own signatures)"
                                        } else {
                                            "Re-sign with local APK v1 (JAR) key"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isXapkBundle) {
                                            "Open individual split APKs via menu to edit & sign them"
                                        } else {
                                            "RSA-2048 / SHA-256 self-signed META-INF"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                LiquidGlassSquashToggle(
                                    checked = signWithV1Key && !isXapkBundle,
                                    enabled = !isXapkBundle,
                                    onCheckedChange = { signWithV1Key = it }
                                )
                            }

                            if (isRebuilding) {
                                LinearProgressIndicator(
                                    progress = { rebuildProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "Rebuilding: $rebuildStage",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (editPlan.hasChanges && !isRebuilding) {
                                    OutlinedButton(
                                        onClick = { showChangesPreviewDialog = true },
                                        modifier = Modifier.testTag("apk_preview_changes_button")
                                    ) {
                                        Icon(Icons.Rounded.Preview, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Changes (${editPlan.changeCount})", maxLines = 1)
                                    }
                                }
                                Button(
                                    onClick = {
                                        val src = snapshot?.stagedSourceFile ?: return@Button
                                        isRebuilding = true
                                        rebuildProgress = 0f
                                        rebuildStage = "Validating modifications..."
                                        rebuildJob?.cancel()
                                        rebuildJob = scope.launch {
                                            val outDir = ApkEditorEngine.getDefaultRebuildOutputDir(context)
                                            val res = ApkEditorEngine.rebuildToNewFile(
                                                sourceFile = src,
                                                outputDir = outDir,
                                                originalFileName = item.name,
                                                plan = editPlan,
                                                signOutput = signWithV1Key && !isXapkBundle,
                                                onProgress = { p, label ->
                                                    rebuildProgress = p
                                                    rebuildStage = label
                                                }
                                            )
                                            isRebuilding = false
                                            res.onSuccess { built ->
                                                lastRebuildResult = built
                                                snackbarHostState.showSnackbar(
                                                    when {
                                                        isXapkBundle -> "Saved split bundle: ${built.outputFile.name}"
                                                        built.isSigned -> "Saved signed APK: ${built.outputFile.name}"
                                                        else -> "Saved rebuilt APK (unsigned): ${built.outputFile.name}"
                                                    }
                                                )
                                            }.onFailure { err ->
                                                Log.e("ApkExplorerEditor", "APK rebuild failed", err)
                                                snackbarHostState.showSnackbar(err.message ?: "APK rebuild failed")
                                            }
                                        }
                                    },
                                    enabled = !isRebuilding,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("apk_rebuild_button")
                                ) {
                                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        when {
                                            isRebuilding -> "Rebuilding..."
                                            isXapkBundle -> "Save New XAPK"
                                            signWithV1Key -> "Rebuild & Sign"
                                            else -> "Save New APK"
                                        },
                                        maxLines = 1
                                    )
                                }
                                if (editPlan.hasChanges && !isRebuilding) {
                                    TextButton(onClick = resetAllEdits) { Text("Undo All") }
                                }
                            }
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

    if (showTopChrome) {
        AmbientBackdrop { bodyContent() }
    } else {
        bodyContent()
    }

    // Format-aware Internal Entry Preview Dialog (AXML, DEX, ARSC, ELF, Images, SVG, JSON/Code, Hex)
    previewingEntry?.let { entry ->
        snapshot?.stagedSourceFile?.let { src ->
            ApkEntryPreviewDialog(
                sourceFile = src,
                entry = entry,
                textOverride = editedTextEntries[entry.name],
                binaryOverride = replacedBinaryEntries[entry.name],
                onDismiss = { previewingEntry = null },
                onEditText = if (entry.isEditableText) {
                    {
                        setEditMode(true)
                        openTextEditorFor(entry)
                    }
                } else null,
                onPlayMediaExternally = { onPreviewEntry(item, entry.name) },
                onDownloadEntry = {
                    previewingEntry = null
                    openDownloadForEntry(entry)
                },
                onSaveEntryAs = { launchSaveAsForEntry(entry) }
            )
        }
    }

    // Contextual Actions Bottom Sheet
    actionMenuEntry?.let { entry ->
        val isDeleted = entry.name in deletedEntries
        ModalBottomSheet(
            onDismissRequest = { actionMenuEntry = null },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = entry.name.substringAfterLast('/'),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                Text(
                    text = "${entry.name} • ${FileFormatUtils.formatBytes(entry.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                if (!entry.isDirectory && !isDeleted) {
                    if (isXapkBundle && entry.name.lowercase(Locale.ROOT).endsWith(".apk") && onOpenRebuiltFile != null) {
                        ListItem(
                            headlineContent = { Text("Inspect / Edit Split APK") },
                            supportingContent = { Text("Extract a safe working copy and open in APK Editor") },
                            leadingContent = { Icon(Icons.Outlined.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            modifier = Modifier.clickable {
                                actionMenuEntry = null
                                val src = snapshot?.stagedSourceFile
                                if (src != null) {
                                    scope.launch {
                                        val workDir = File(context.cacheDir, "app_editor_workspace").apply { mkdirs() }
                                        ApkEditorEngine.extractSingleEntryToDir(src, entry.name, workDir)
                                            .onSuccess { extracted ->
                                                onOpenRebuiltFile(extracted)
                                            }
                                            .onFailure { err ->
                                                snackbarHostState.showSnackbar(err.message ?: "Could not open split APK")
                                            }
                                    }
                                }
                            }
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Preview") },
                        leadingContent = { Icon(Icons.Outlined.Visibility, contentDescription = null) },
                        modifier = Modifier.clickable {
                            actionMenuEntry = null
                            previewingEntry = entry
                        }
                    )
                    if (entry.isEditableText) {
                        ListItem(
                            headlineContent = { Text("Edit") },
                            supportingContent = { Text("Syntax highlighting, line numbers, search, undo/redo") },
                            leadingContent = { Icon(Icons.Outlined.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            modifier = Modifier.clickable {
                                actionMenuEntry = null
                                setEditMode(true)
                                openTextEditorFor(entry)
                            }
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Replace with File") },
                        supportingContent = { Text("Stage a compatible replacement (max 8 MB)") },
                        leadingContent = { Icon(Icons.Outlined.SwapHoriz, contentDescription = null) },
                        modifier = Modifier.clickable {
                            actionMenuEntry = null
                            setEditMode(true)
                            pendingReplaceEntryName = entry.name
                            replaceFileLauncher.launch(arrayOf("*/*"))
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Download") },
                        supportingContent = { Text("Save to ${selectedDestination.displayName} (choose folder)") },
                        leadingContent = { Icon(Icons.Outlined.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable {
                            actionMenuEntry = null
                            openDownloadForEntry(entry)
                        }.testTag("apk_menu_download")
                    )
                    ListItem(
                        headlineContent = { Text("Save As…") },
                        supportingContent = { Text("Pick exact filename & location with system picker") },
                        leadingContent = { Icon(Icons.Outlined.Save, contentDescription = null) },
                        modifier = Modifier.clickable {
                            actionMenuEntry = null
                            launchSaveAsForEntry(entry)
                        }.testTag("apk_menu_save_as")
                    )
                    ListItem(
                        headlineContent = { Text("Extract") },
                        supportingContent = { Text("Save to ExtractedApkEntries") },
                        leadingContent = { Icon(Icons.Outlined.Download, contentDescription = null) },
                        modifier = Modifier.clickable {
                            actionMenuEntry = null
                            extractSingleEntry(entry)
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Rename") },
                        leadingContent = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
                        modifier = Modifier.clickable {
                            actionMenuEntry = null
                            setEditMode(true)
                            renamingEntryName = entry.name
                            renameTargetInput = renamedEntries[entry.name] ?: entry.name
                        }
                    )
                }
                if (!entry.isDirectory) {
                    ListItem(
                        headlineContent = { Text(if (isDeleted) "Undo Delete" else "Delete") },
                        leadingContent = {
                            Icon(
                                if (isDeleted) Icons.Outlined.RestoreFromTrash else Icons.Outlined.Delete,
                                contentDescription = null,
                                tint = if (isDeleted) AccentSuccess else MaterialTheme.colorScheme.error
                            )
                        },
                        modifier = Modifier.clickable {
                            actionMenuEntry = null
                            setEditMode(true)
                            deletedEntries = if (isDeleted) deletedEntries - entry.name else deletedEntries + entry.name
                        }
                    )
                }
                ListItem(
                    headlineContent = { Text("File Information") },
                    leadingContent = { Icon(Icons.Outlined.Info, contentDescription = null) },
                    modifier = Modifier.clickable {
                        actionMenuEntry = null
                        infoEntry = entry
                    }
                )
            }
        }
    }

    // Syntax-highlighted Code / Text Editor
    editingEntryName?.let { entryName ->
        CodeTextEditorDialog(
            title = entryName,
            initialText = editingEntryText,
            encodingLabel = editingEntryEncoding,
            saveLabel = "Stage Edit",
            onDismiss = { editingEntryName = null },
            onSave = { updated ->
                editedTextEntries = editedTextEntries + (entryName to updated)
                replacedBinaryEntries = replacedBinaryEntries - entryName
                editingEntryName = null
                scope.launch { snackbarHostState.showSnackbar("Staged edit for $entryName") }
            },
            onSaveAs = { updated ->
                val suggested = ApkFileSaver.buildModifiedFileName(entryName)
                val bytes = updated.toByteArray(Charsets.UTF_8)
                pendingRestoreEditor = Triple(entryName, updated, editingEntryEncoding)
                editingEntryText = updated
                editingEntryName = null
                pendingSaveModifiedEntry = null
                pendingSaveTitle = "Save Modified File"
                pendingSaveSubtitle = "$suggested • ${FileFormatUtils.formatBytes(bytes.size.toLong())}"
                pendingSaveRequests = listOf(
                    ApkSaveRequest(
                        fileName = suggested,
                        payload = ApkSavePayload.InMemoryText(updated, Charsets.UTF_8),
                        expectedSizeBytes = bytes.size.toLong()
                    )
                )
                showSaveSheet = true
            }
        )
    }

    // Preview Changes Dialog
    if (showChangesPreviewDialog) {
        SlydeAlertDialog(
            onDismissRequest = { showChangesPreviewDialog = false },
            title = { Text("Staged Changes (${editPlan.changeCount})") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (editedTextEntries.isNotEmpty()) {
                        Text("Modified Text (${editedTextEntries.size})", style = MaterialTheme.typography.labelLarge, color = AccentWarning)
                        editedTextEntries.keys.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                    if (replacedBinaryEntries.isNotEmpty()) {
                        Text("Replaced Files (${replacedBinaryEntries.size})", style = MaterialTheme.typography.labelLarge, color = AccentWarning)
                        replacedBinaryEntries.forEach { (k, v) -> Text("• $k (${FileFormatUtils.formatBytes(v.size.toLong())})", style = MaterialTheme.typography.bodySmall) }
                    }
                    if (addedFiles.isNotEmpty()) {
                        Text("Added Files (${addedFiles.size})", style = MaterialTheme.typography.labelLarge, color = AccentSuccess)
                        addedFiles.forEach { (k, v) -> Text("• $k (${FileFormatUtils.formatBytes(v.size.toLong())})", style = MaterialTheme.typography.bodySmall) }
                    }
                    if (addedDirectories.isNotEmpty()) {
                        Text("Added Folders (${addedDirectories.size})", style = MaterialTheme.typography.labelLarge, color = AccentSuccess)
                        addedDirectories.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                    if (renamedEntries.isNotEmpty()) {
                        Text("Renamed (${renamedEntries.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        renamedEntries.forEach { (old, new) -> Text("• $old → $new", style = MaterialTheme.typography.bodySmall) }
                    }
                    if (deletedEntries.isNotEmpty()) {
                        Text("Deleted (${deletedEntries.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                        deletedEntries.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showChangesPreviewDialog = false }) { Text("Close") }
            },
            dismissButton = {
                TextButton(onClick = {
                    resetAllEdits()
                    showChangesPreviewDialog = false
                }) { Text("Undo All") }
            }
        )
    }

    // Entry File Information Dialog
    infoEntry?.let { entry ->
        val ratio = if (entry.sizeBytes > 0L) {
            "${((entry.compressedBytes * 100L) / entry.sizeBytes).coerceIn(0L, 100L)}%"
        } else "—"
        val methodLabel = if (entry.method == ZipEntry.STORED) "STORED (uncompressed)" else "DEFLATED"
        SlydeAlertDialog(
            onDismissRequest = { infoEntry = null },
            title = { Text("Entry Information") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Path: ${entry.name}", style = MaterialTheme.typography.bodySmall)
                    Text("Uncompressed: ${FileFormatUtils.formatBytes(entry.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    Text("Compressed: ${FileFormatUtils.formatBytes(entry.compressedBytes)} ($ratio)", style = MaterialTheme.typography.bodySmall)
                    Text("Method: $methodLabel", style = MaterialTheme.typography.bodySmall)
                    Text("Editable Text: ${if (entry.isEditableText) "Yes" else "No (binary or >256 KB)"}", style = MaterialTheme.typography.bodySmall)
                    Text("Signature File: ${if (entry.isSignatureFile) "Yes (META-INF)" else "No"}", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = { infoEntry = null }) { Text("Done") }
            }
        )
    }

    // Rename Entry Dialog
    renamingEntryName?.let { origName ->
        SlydeAlertDialog(
            onDismissRequest = { renamingEntryName = null },
            title = { Text("Rename Entry") },
            text = {
                OutlinedTextField(
                    value = renameTargetInput,
                    onValueChange = { renameTargetInput = it },
                    singleLine = true,
                    label = { Text("New archive path") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = renameTargetInput.replace('\\', '/').trimStart('/')
                    if (ApkEditorEngine.isSafeArchiveEntryPath(clean)) {
                        renamedEntries = renamedEntries + (origName to clean)
                        renamingEntryName = null
                    } else {
                        scope.launch { snackbarHostState.showSnackbar("Invalid or unsafe archive path.") }
                    }
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renamingEntryName = null }) { Text("Cancel") }
            }
        )
    }

    // Add Folder Dialog
    if (showAddFolderDialog) {
        SlydeAlertDialog(
            onDismissRequest = { showAddFolderDialog = false },
            title = { Text("Add Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderNameInput,
                    onValueChange = { newFolderNameInput = it },
                    singleLine = true,
                    label = { Text("e.g. assets/custom") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = newFolderNameInput.replace('\\', '/').trim('/').trim()
                    if (ApkEditorEngine.isSafeArchiveEntryPath(clean)) {
                        addedDirectories = addedDirectories + "$clean/"
                        showAddFolderDialog = false
                        scope.launch { snackbarHostState.showSnackbar("Staged folder $clean/") }
                    } else {
                        scope.launch { snackbarHostState.showSnackbar("Invalid or unsafe folder path.") }
                    }
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Destination Folder Picker & Download Sheet
    if (showSaveSheet) {
        val modEntry = pendingSaveModifiedEntry
        val hasModChoice = modEntry != null
        ApkSaveDestinationSheet(
            title = pendingSaveTitle,
            subtitle = pendingSaveSubtitle,
            selectedDestination = selectedDestination,
            selectedStatus = selectedDestinationStatus,
            quickDestinations = quickDestinations,
            rememberDestination = rememberDestination,
            hasModifiedChoice = hasModChoice,
            saveModifiedVersion = saveModifiedVersion,
            onToggleSaveModified = { useMod ->
                saveModifiedVersion = useMod
                val src = snapshot?.stagedSourceFile
                if (modEntry != null && src != null) {
                    val textOv = if (useMod) editedTextEntries[modEntry.name] else null
                    val binOv = if (useMod) replacedBinaryEntries[modEntry.name] else null
                    val rawName = ApkFileSaver.sanitizeFileName(modEntry.name)
                    val targetName = if (useMod) ApkFileSaver.buildModifiedFileName(rawName) else rawName
                    val size = when {
                        binOv != null -> binOv.size.toLong()
                        textOv != null -> textOv.toByteArray(Charsets.UTF_8).size.toLong()
                        else -> modEntry.sizeBytes
                    }
                    pendingSaveTitle = if (useMod) "Save Modified File" else "Save Original File"
                    pendingSaveSubtitle = "$targetName • ${FileFormatUtils.formatBytes(size)}"
                    pendingSaveRequests = listOf(
                        ApkSaveRequest(
                            fileName = targetName,
                            payload = ApkSavePayload.ArchiveEntry(src, modEntry.name, textOv, binOv),
                            expectedSizeBytes = size
                        )
                    )
                }
            },
            showSaveAsOption = pendingSaveRequests.size == 1,
            onSelectDestination = { dest ->
                selectedDestination = dest
                if (rememberDestination) {
                    ApkSaveDestinationStore.saveDestination(context, dest)
                }
            },
            onPickCustomFolder = { pickSaveFolderLauncher.launch(null) },
            onRememberChanged = { enabled ->
                rememberDestination = enabled
                ApkSaveDestinationStore.setRememberEnabled(context, enabled)
                if (enabled) {
                    ApkSaveDestinationStore.saveDestination(context, selectedDestination)
                }
            },
            onConfirmSave = {
                val reqs = pendingSaveRequests
                pendingRestoreEditor = null
                showSaveSheet = false
                if (reqs.isNotEmpty()) {
                    startSaveWithConflictCheck(reqs)
                }
            },
            onSaveAsSingle = {
                val first = pendingSaveRequests.firstOrNull()
                pendingRestoreEditor = null
                showSaveSheet = false
                if (first != null) {
                    pendingSaveAsRequest = first
                    saveSingleAsLauncher.launch(first.fileName)
                }
            },
            onDismiss = {
                showSaveSheet = false
                pendingRestoreEditor?.let { (name, text, enc) ->
                    editingEntryName = name
                    editingEntryText = text
                    editingEntryEncoding = enc
                    pendingRestoreEditor = null
                }
            }
        )
    }

    // Overwrite Confirmation Dialog (never silently overwrites existing files)
    conflictRequests?.let { reqs ->
        ApkSaveConflictDialog(
            conflictingNames = conflictingNames,
            destinationName = selectedDestination.displayName,
            onKeepBoth = {
                conflictRequests = null
                executeSaveRequests(reqs.map { it.copy(autoRenameOnConflict = true, overwriteExisting = false) })
            },
            onReplaceExisting = {
                conflictRequests = null
                executeSaveRequests(reqs.map { it.copy(overwriteExisting = true, autoRenameOnConflict = false) })
            },
            onDismiss = { conflictRequests = null }
        )
    }

    // Real Cancelable Save Progress Dialog
    activeSaveProgress?.let { prog ->
        ApkSaveProgressDialog(
            progress = prog,
            destinationName = selectedDestination.displayName,
            onCancel = {
                saveJob?.cancel()
                saveJob = null
                activeSaveProgress = null
            }
        )
    }
}

private suspend fun readPickedFileBounded(
    context: android.content.Context,
    uri: Uri,
    maxBytes: Int
): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
    val name = context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "staged_${System.currentTimeMillis()}"

    val bytes = context.contentResolver.openInputStream(uri)?.use { inp ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val r = inp.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (r <= 0) break
            out.write(buf, 0, r)
            total += r
        }
        if (inp.read() >= 0) error("Selected file exceeds ${maxBytes / (1024 * 1024)} MB staging limit.")
        out.toByteArray()
    } ?: error("Unable to read selected file.")

    name to bytes
}

@Composable
private fun ApkFolderRow(
    folder: ApkVirtualFolder,
    onOpen: () -> Unit
) {
    GlassCard(
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(12.dp),
        onClick = onOpen,
        modifier = Modifier.testTag("apk_folder_${folder.name}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = "Folder",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${folder.childFileCount} file(s) • ${FileFormatUtils.formatBytes(folder.totalSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open folder",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ApkEntryRow(
    entry: ApkEntryMeta,
    displayName: String,
    isEditMode: Boolean,
    showCheckbox: Boolean,
    isSelected: Boolean,
    isDeleted: Boolean,
    renamedTo: String?,
    isEdited: Boolean,
    isReplaced: Boolean,
    onToggleSelect: () -> Unit,
    onInspect: () -> Unit,
    onEditText: () -> Unit,
    onOpenMenu: () -> Unit,
    onToggleDelete: () -> Unit
) {
    val ext = remember(entry.name) { entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT) }
    GlassCard(
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(12.dp),
        onClick = onInspect
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showCheckbox) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
            Icon(
                imageVector = if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.InsertDriveFile,
                contentDescription = null,
                tint = when {
                    isDeleted -> MaterialTheme.colorScheme.error
                    isEdited || isReplaced || renamedTo != null -> AccentWarning
                    entry.isDirectory -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = renamedTo ?: displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isDeleted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!entry.isDirectory) {
                    val badge = when {
                        isDeleted -> " • Marked for delete"
                        isReplaced -> " • Replaced"
                        isEdited -> " • Modified"
                        renamedTo != null -> " • Renamed"
                        entry.isSignatureFile -> " • Signature file"
                        entry.name.equals("AndroidManifest.xml", ignoreCase = true) -> " • Binary AXML"
                        ext == "dex" -> " • DEX Bytecode"
                        entry.name.equals("resources.arsc", ignoreCase = true) -> " • Resource Table"
                        ext == "so" -> " • Native ELF"
                        entry.isEditableText -> " • Editable"
                        else -> ""
                    }
                    Text(
                        text = "${FileFormatUtils.formatBytes(entry.sizeBytes)}$badge",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (isEditMode && !entry.isDirectory) {
                if (entry.isEditableText && !isDeleted) {
                    IconButton(onClick = onEditText) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "Edit text entry",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(onClick = onToggleDelete) {
                    Icon(
                        imageVector = if (isDeleted) Icons.Outlined.RestoreFromTrash else Icons.Outlined.Delete,
                        contentDescription = if (isDeleted) "Undo delete" else "Delete entry",
                        tint = if (isDeleted) AccentSuccess else MaterialTheme.colorScheme.error
                    )
                }
            }
            if (!entry.isDirectory) {
                IconButton(onClick = onOpenMenu) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "More actions")
                }
            }
        }
    }
}
