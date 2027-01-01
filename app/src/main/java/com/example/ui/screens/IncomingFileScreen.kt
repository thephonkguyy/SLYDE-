package com.example.ui.screens

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MotionPhotosOn
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.installer.PackageInstallState
import com.example.data.media.MediaDecoderModule
import com.example.data.storage.FileSystemRepository
import com.example.ui.components.SyldeMediaSlider
import com.example.model.AppSettings
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.PlaybackSource
import com.example.model.UniversalViewerKind
import com.example.receiver.IncomingErrorKind
import com.example.receiver.IncomingResolvedEntry
import com.example.receiver.IncomingSessionState
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileInfoSheet
import com.example.ui.components.PdfPreviewScreen
import com.example.ui.components.TextCodePreviewScreen
import com.example.ui.components.VaultPasscodeUnlockDialog
import com.example.ui.components.VaultRecoverUnlockDialog
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun IncomingFileScreen(
    state: IncomingSessionState,
    settings: AppSettings,
    fileSystemRepo: FileSystemRepository,
    localQuickRoots: List<Pair<String, File>>,
    snackbarHostState: SnackbarHostState,
    onClose: () -> Unit,
    onDismissSubPreview: () -> Unit,
    onPreviousItem: () -> Unit,
    onNextItem: () -> Unit,
    onSelectItem: (FileItem) -> Unit = {},
    onToggleLivePhoto: () -> Unit,
    onOpenInSylde: () -> Unit,
    onOpenSaveSheet: () -> Unit,
    onDismissSaveSheet: () -> Unit,
    onSaveToLocalFolder: (File) -> Unit,
    onPickSafSaveFolder: () -> Unit,
    onRequestAddToVault: () -> Unit,
    onShare: () -> Unit,
    onShowInfo: () -> Unit,
    onDismissInfo: () -> Unit,
    onOpenExternally: () -> Unit,
    onPreviewArchiveEntry: (FileItem, String) -> Unit,
    onExtractArchiveToLocalDir: (FileItem, File, Set<String>?) -> Unit,
    onPickArchiveSafDest: (FileItem, Set<String>?) -> Unit,
    onDismissPasscodePrompt: () -> Unit,
    onSubmitPasscode: (CharArray) -> Unit,
    onOpenRecoveryFromUnlock: () -> Unit,
    onDismissRecoveryDialog: () -> Unit,
    onSubmitRecoveryKey: (String) -> Unit,
    apkInstallState: PackageInstallState = PackageInstallState.Idle,
    onApkInstallClick: () -> Unit = {},
    onApkNativeInstallClick: () -> Unit = {},
    onApkRequestInstallPermission: () -> Unit = {},
    onApkRetryInspectPackage: () -> Unit = {},
    onApkOpenInstalledApp: (String?) -> Unit = {},
    onApkOpenAppInfo: (String) -> Unit = {},
    onApkUninstallApp: (String) -> Unit = {},
    onApkShareRebuiltFile: ((File) -> Unit)? = null
) {
    val entry = state.activeEntry
    var incomingApkEditMode by remember(entry?.item?.uri) { mutableStateOf(false) }
    var incomingUniversalViewerActive by remember(entry?.item?.uri) { mutableStateOf(false) }

    BackHandler {
        when {
            incomingUniversalViewerActive -> incomingUniversalViewerActive = false
            state.subPreviewEntry != null -> onDismissSubPreview()
            else -> onClose()
        }
    }

    val isFullscreenExternalVideo = entry != null &&
        entry.isReadable &&
        !state.livePhotoMotionActive &&
        entry.detected.viewerKind == UniversalViewerKind.VIDEO

    val hasNonImageItems = remember(state.items) {
        state.items.any { !it.isReadable || it.detected.viewerKind != UniversalViewerKind.IMAGE }
    }

    val isFullscreenExternalImage = entry != null &&
        entry.isReadable &&
        !state.livePhotoMotionActive &&
        entry.detected.viewerKind == UniversalViewerKind.IMAGE &&
        entry.livePhotoVideoUri == null &&
        !hasNonImageItems

    if (isFullscreenExternalVideo) {
        val videoEntry = entry
        val videoPlaylist = remember(state.items, videoEntry.item) {
            state.items
                .filter { it.isReadable && it.detected.viewerKind == UniversalViewerKind.VIDEO }
                .map { it.item }
                .ifEmpty { listOf(videoEntry.item) }
        }
        val combinedWarning = buildList {
            videoEntry.extendedMetadata?.codecCompatibilityWarning?.takeIf { it.isNotBlank() }?.let(::add)
            if (videoEntry.detected.extensionMismatch) {
                add("Detected ${videoEntry.detected.formatLabel} content despite .${videoEntry.detected.declaredExtension} filename.")
            }
        }.joinToString(" • ").ifBlank { null }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("incoming_file_screen")
        ) {
            VideoPlayerScreen(
                item = videoEntry.item,
                settings = settings,
                playlistItems = videoPlaylist,
                onSelectItem = onSelectItem,
                onBack = {
                    if (state.subPreviewEntry != null) onDismissSubPreview() else onClose()
                },
                onOpenExternal = { onOpenExternally() },
                onShowInfo = { _, _ -> onShowInfo() },
                instantMode = true,
                playbackSource = PlaybackSource.EXTERNAL,
                codecWarning = combinedWarning,
                isActionBusy = state.isSaving || state.isVaultBusy,
                showBrowseButton = false,
                onOpenInSlyde = onOpenInSylde,
                onSaveExternal = onOpenSaveSheet,
                onAddToVault = onRequestAddToVault,
                onShareExternal = onShare
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }
    } else if (isFullscreenExternalImage) {
        val imageEntry = entry
        val imagePlaylist = remember(state.items, imageEntry.item) {
            state.items
                .filter { it.isReadable && it.detected.viewerKind == UniversalViewerKind.IMAGE }
                .map { it.item }
                .ifEmpty { listOf(imageEntry.item) }
        }
        val initialIdx = remember(imagePlaylist, imageEntry.item.uri) {
            imagePlaylist.indexOfFirst { it.uri == imageEntry.item.uri }.coerceAtLeast(0)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("incoming_file_screen")
        ) {
            ImageViewerScreen(
                items = imagePlaylist,
                initialIndex = initialIdx,
                isExternal = true,
                onBack = {
                    if (state.subPreviewEntry != null) onDismissSubPreview() else onClose()
                },
                onShare = { onShare() },
                onInfo = { onShowInfo() },
                instantMode = true,
                onSaveExternal = { onOpenSaveSheet() },
                onAddToVault = { onRequestAddToVault() },
                liquidGlassEnabled = settings.liquidGlassEnabled
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }
    } else {
        Scaffold(
            containerColor = Color.Black,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            modifier = Modifier
                .fillMaxSize()
                .testTag("incoming_file_screen")
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .padding(innerPadding)
            ) {
                // Compact zero-delay top chrome
                IncomingTopBar(
                    state = state,
                    entry = entry,
                    onBack = {
                        if (state.subPreviewEntry != null) onDismissSubPreview() else onClose()
                    },
                    onPrevious = onPreviousItem,
                    onNext = onNextItem,
                    onToggleLivePhoto = onToggleLivePhoto
                )

                // Main instant content area — no fade/scale transition delay
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        state.fatalError != null -> {
                            EmptyStateView(
                                icon = Icons.Outlined.ErrorOutline,
                                title = "Unable to Open File",
                                description = state.fatalError,
                                actionLabel = "Close",
                                onActionClick = onClose,
                                modifier = Modifier.testTag("incoming_error_state")
                            )
                        }
                        state.isResolving && entry == null -> {
                            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                        }
                        entry == null -> {
                            EmptyStateView(
                                icon = Icons.Outlined.ErrorOutline,
                                title = "No File Available",
                                description = "The shared file could not be loaded.",
                                actionLabel = "Close",
                                onActionClick = onClose,
                                modifier = Modifier.testTag("incoming_error_state")
                            )
                        }
                        !entry.isReadable -> {
                            IncomingUnreadableView(
                                entry = entry,
                                onClose = onClose
                            )
                        }
                        state.livePhotoMotionActive && entry.livePhotoVideoUri != null -> {
                            val motionItem = remember(entry.livePhotoVideoUri) {
                                entry.item.copy(
                                    id = "motion_${entry.item.id}",
                                    uri = entry.livePhotoVideoUri,
                                    name = entry.livePhotoVideoName ?: "Motion Clip",
                                    extension = "mov",
                                    mimeType = "video/quicktime"
                                )
                            }
                            VideoPlayerScreen(
                                item = motionItem,
                                settings = settings,
                                onBack = { onToggleLivePhoto() },
                                onOpenExternal = { onOpenExternally() },
                                onShowInfo = { _, _ -> onShowInfo() },
                                instantMode = true,
                                playbackSource = PlaybackSource.EXTERNAL,
                                showBrowseButton = false,
                                onShareExternal = onShare
                            )
                        }
                        else -> {
                            if (incomingUniversalViewerActive) {
                                UniversalFileViewerScreen(
                                    uri = entry.item.uri,
                                    fileName = entry.item.name,
                                    mimeType = entry.item.mimeType,
                                    fileSizeBytes = entry.item.sizeBytes,
                                    onBack = { incomingUniversalViewerActive = false },
                                    onOpenExternal = onOpenExternally,
                                    onShare = onShare
                                )
                            } else {
                                IncomingContentRouter(
                                    entry = entry,
                                    settings = settings,
                                    fileSystemRepo = fileSystemRepo,
                                    localQuickRoots = localQuickRoots,
                                    apkEditMode = incomingApkEditMode,
                                    onApkEditModeChanged = { incomingApkEditMode = it },
                                    onOpenUniversalViewer = { incomingUniversalViewerActive = true },
                                    onBack = {
                                        if (state.subPreviewEntry != null) onDismissSubPreview() else onClose()
                                    },
                                    onOpenExternally = onOpenExternally,
                                    onShare = onShare,
                                    onPreviewArchiveEntry = onPreviewArchiveEntry,
                                    onExtractArchiveToLocalDir = onExtractArchiveToLocalDir,
                                    onPickArchiveSafDest = onPickArchiveSafDest,
                                    apkInstallState = apkInstallState,
                                    onApkInstallClick = onApkInstallClick,
                                    onApkNativeInstallClick = onApkNativeInstallClick,
                                    onApkRequestInstallPermission = onApkRequestInstallPermission,
                                    onApkRetryInspectPackage = onApkRetryInspectPackage,
                                    onApkOpenInstalledApp = onApkOpenInstalledApp,
                                    onApkOpenAppInfo = onApkOpenAppInfo,
                                    onApkUninstallApp = onApkUninstallApp,
                                    onApkShareRebuiltFile = onApkShareRebuiltFile
                                )
                            }
                        }
                    }
                }

                // Compact bottom quick actions bar
                if (entry != null && !incomingUniversalViewerActive) {
                    val showEditAction = entry.isReadable && (
                        entry.isApkPackage ||
                            entry.detected.viewerKind == UniversalViewerKind.TEXT_CODE
                        )
                    IncomingQuickActionsBar(
                        entry = entry,
                        isBusy = state.isSaving || state.isVaultBusy,
                        showEditAction = showEditAction,
                        isEditActive = entry.isApkPackage && incomingApkEditMode,
                        onEdit = {
                            if (entry.isApkPackage) {
                                incomingApkEditMode = !incomingApkEditMode
                            } else {
                                incomingUniversalViewerActive = true
                            }
                        },
                        onOpenInSylde = onOpenInSylde,
                        onSave = onOpenSaveSheet,
                        onAddToVault = onRequestAddToVault,
                        onShare = onShare,
                        onInfo = onShowInfo,
                        onOpenExternally = onOpenExternally
                    )
                }
            }
        }
    }

    if (state.showInfoSheet && entry != null) {
        val extras = buildMap {
            putAll(entry.extendedMetadata?.extraPairs.orEmpty())
            if (entry.detected.detectedBySignature && "Format" !in this && "Detected Format" !in this) {
                put("Detected Format", entry.detected.formatLabel)
            }
            if (entry.isApkPackage) {
                put("Security Mode", "Inspect & Edit copy (installation disabled)")
            }
        }
        FileInfoSheet(
            item = entry.item,
            extraMetadata = extras,
            onDismiss = onDismissInfo
        )
    }

    if (state.showSaveSheet && entry != null) {
        IncomingSaveDestinationSheet(
            fileName = entry.item.name,
            localQuickRoots = localQuickRoots,
            onDismiss = onDismissSaveSheet,
            onSelectLocalFolder = onSaveToLocalFolder,
            onPickSafFolder = onPickSafSaveFolder
        )
    }

    state.passcodePrompt?.let { prompt ->
        VaultPasscodeUnlockDialog(
            title = if (prompt.isPin) "Confirm Vault PIN" else "Confirm Vault Password",
            subtitle = "Unlock to save a private copy of ${prompt.item.name} in your Vault.",
            isPinMode = prompt.isPin,
            errorMessage = state.vaultAuthError,
            hasRecoveryKey = false,
            onDismiss = onDismissPasscodePrompt,
            onSubmit = onSubmitPasscode,
            onOpenRecovery = onOpenRecoveryFromUnlock
        )
    }

    if (state.showRecoveryDialog) {
        VaultRecoverUnlockDialog(
            errorMessage = state.vaultAuthError,
            onDismiss = onDismissRecoveryDialog,
            onRecover = onSubmitRecoveryKey
        )
    }
}

@Composable
private fun IncomingTopBar(
    state: IncomingSessionState,
    entry: IncomingResolvedEntry?,
    onBack: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleLivePhoto: () -> Unit
) {
    val glass = LocalGlassTokens.current
    Surface(
        color = Color(0xFF0A0A0E),
        border = BorderStroke(0.5.dp, glass.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("incoming_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Close preview",
                    tint = Color.White
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = entry?.item?.name ?: "SLYDE",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaParts = buildList {
                    if (state.subPreviewEntry != null) add("Archive Entry")
                    if (entry != null) {
                        add(entry.detected.formatLabel.ifBlank { "FILE" })
                        if (entry.item.sizeBytes > 0L) add(FileFormatUtils.formatBytes(entry.item.sizeBytes))
                        entry.extendedMetadata?.colorProfile?.let { cp ->
                            if (cp.contains("HDR", ignoreCase = true) || cp.contains("Dolby", ignoreCase = true)) {
                                add(cp)
                            }
                        }
                    }
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (entry?.livePhotoVideoUri != null && state.subPreviewEntry == null) {
                Surface(
                    onClick = onToggleLivePhoto,
                    shape = RoundedCornerShape(999.dp),
                    color = if (state.livePhotoMotionActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.White.copy(alpha = 0.12f)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .padding(end = 4.dp)
                        .testTag("incoming_live_photo_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MotionPhotosOn,
                            contentDescription = "Toggle Live Photo motion",
                            tint = if (state.livePhotoMotionActive) MaterialTheme.colorScheme.onPrimary else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (state.livePhotoMotionActive) "LIVE" else "STILL",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (state.livePhotoMotionActive) MaterialTheme.colorScheme.onPrimary else Color.White
                        )
                    }
                }
            }

            if (state.items.size > 1 && state.subPreviewEntry == null) {
                IconButton(
                    onClick = onPrevious,
                    enabled = state.activeIndex > 0,
                    modifier = Modifier.testTag("incoming_prev_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Previous shared file",
                        tint = if (state.activeIndex > 0) Color.White else Color.White.copy(alpha = 0.3f)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.testTag("incoming_multi_counter")
                ) {
                    Text(
                        text = "${state.activeIndex + 1} / ${state.items.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                IconButton(
                    onClick = onNext,
                    enabled = state.activeIndex < state.items.lastIndex,
                    modifier = Modifier.testTag("incoming_next_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Next shared file",
                        tint = if (state.activeIndex < state.items.lastIndex) Color.White else Color.White.copy(alpha = 0.3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun IncomingContentRouter(
    entry: IncomingResolvedEntry,
    settings: AppSettings,
    fileSystemRepo: FileSystemRepository,
    localQuickRoots: List<Pair<String, File>>,
    apkEditMode: Boolean,
    onApkEditModeChanged: (Boolean) -> Unit,
    onOpenUniversalViewer: () -> Unit,
    onBack: () -> Unit,
    onOpenExternally: () -> Unit,
    onShare: () -> Unit,
    onPreviewArchiveEntry: (FileItem, String) -> Unit,
    onExtractArchiveToLocalDir: (FileItem, File, Set<String>?) -> Unit,
    onPickArchiveSafDest: (FileItem, Set<String>?) -> Unit,
    apkInstallState: PackageInstallState = PackageInstallState.Idle,
    onApkInstallClick: () -> Unit = {},
    onApkNativeInstallClick: () -> Unit = {},
    onApkRequestInstallPermission: () -> Unit = {},
    onApkRetryInspectPackage: () -> Unit = {},
    onApkOpenInstalledApp: (String?) -> Unit = {},
    onApkOpenAppInfo: (String) -> Unit = {},
    onApkUninstallApp: (String) -> Unit = {},
    onApkShareRebuiltFile: ((File) -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (entry.detected.extensionMismatch) {
            Surface(
                color = AccentWarning.copy(alpha = 0.16f),
                border = BorderStroke(0.5.dp, AccentWarning.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AccentWarning, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Detected ${entry.detected.formatLabel} content despite .${entry.detected.declaredExtension} filename.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        if (entry.isApkPackage) {
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("incoming_apk_safety_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Android Package Manager — install via system confirmation, inspect, or edit into a new copy.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (entry.detected.viewerKind) {
                UniversalViewerKind.IMAGE -> ImageViewerScreen(
                    items = listOf(entry.item),
                    initialIndex = 0,
                    isExternal = true,
                    onBack = onBack,
                    onShare = { onShare() },
                    onInfo = { },
                    instantMode = true,
                    liquidGlassEnabled = settings.liquidGlassEnabled
                )
                UniversalViewerKind.VIDEO -> VideoPlayerScreen(
                    item = entry.item,
                    settings = settings,
                    onBack = onBack,
                    onOpenExternal = { onOpenExternally() },
                    onShowInfo = { _, _ -> },
                    instantMode = true,
                    playbackSource = PlaybackSource.EXTERNAL,
                    showBrowseButton = false,
                    onShareExternal = onShare
                )
                UniversalViewerKind.AUDIO -> InstantAudioPlayerView(item = entry.item)
                UniversalViewerKind.PDF -> PdfPreviewScreen(
                    item = entry.item,
                    onBack = onBack,
                    onOpenExternal = onOpenExternally,
                    onShare = onShare,
                    showTopBar = false
                )
                UniversalViewerKind.TEXT_CODE -> TextCodePreviewScreen(
                    item = entry.item,
                    fileSystemRepo = fileSystemRepo,
                    initialFontSizeSp = settings.readerFontSizeSp,
                    initialThemeName = settings.readerThemeName,
                    onBack = onBack,
                    onOpenExternal = onOpenExternally,
                    onShare = onShare,
                    showTopBar = false
                )
                UniversalViewerKind.EPUB -> EpubReaderScreen(
                    item = entry.item,
                    initialFontSizeSp = settings.readerFontSizeSp,
                    initialThemeName = settings.readerThemeName,
                    onBack = onBack,
                    onOpenExternal = onOpenExternally,
                    onShare = onShare,
                    showTopBar = false
                )
                UniversalViewerKind.OFFICE_OOXML -> OfficeDocumentScreen(
                    item = entry.item,
                    onBack = onBack,
                    onOpenExternal = onOpenExternally,
                    onShare = onShare,
                    showTopBar = false
                )
                UniversalViewerKind.ARCHIVE_BROWSEABLE -> {
                    if (entry.isApkPackage) {
                        ApkExplorerEditorScreen(
                            item = entry.item,
                            onBack = onBack,
                            onPreviewEntry = onPreviewArchiveEntry,
                            onOpenExternal = onOpenExternally,
                            onShare = onShare,
                            onShareRebuiltFile = onApkShareRebuiltFile,
                            externalEditMode = apkEditMode,
                            onEditModeChanged = onApkEditModeChanged,
                            showTopChrome = false,
                            installState = apkInstallState,
                            onInstallClick = onApkInstallClick,
                            onNativeInstallClick = onApkNativeInstallClick,
                            onRequestInstallPermission = onApkRequestInstallPermission,
                            onRetryInspectPackage = onApkRetryInspectPackage,
                            onOpenInstalledApp = onApkOpenInstalledApp,
                            onOpenAppInfo = onApkOpenAppInfo,
                            onUninstallApp = onApkUninstallApp
                        )
                    } else {
                        ArchiveViewerScreen(
                            item = entry.item,
                            localQuickRoots = localQuickRoots,
                            onBack = onBack,
                            onPreviewEntry = onPreviewArchiveEntry,
                            onExtractToLocalDir = onExtractArchiveToLocalDir,
                            onPickSafDestination = onPickArchiveSafDest,
                            onOpenExternal = onOpenExternally,
                            onShare = onShare,
                            showTopBar = false
                        )
                    }
                }
                UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY,
                UniversalViewerKind.EXTERNAL_FALLBACK,
                UniversalViewerKind.CORRUPT_OR_EMPTY -> UnsupportedFormatScreen(
                    item = entry.item,
                    detected = entry.detected,
                    onBack = onBack,
                    onOpenExternal = onOpenExternally,
                    onShare = onShare,
                    showTopBar = false,
                    onInspectUniversal = onOpenUniversalViewer
                )
            }
        }
    }
}


@OptIn(UnstableApi::class)
@Composable
private fun InstantAudioPlayerView(item: FileItem) {
    val context = LocalContext.current
    var isPlaying by remember(item.uri) { mutableStateOf(true) }
    var positionMs by remember(item.uri) { mutableLongStateOf(0L) }
    var durationMs by remember(item.uri) { mutableLongStateOf(item.durationMillis.coerceAtLeast(1L)) }
    var errorMsg by remember(item.uri) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(item.uri) {
        MediaDecoderModule.createAudioPlayer(context).apply {
            setMediaItem(MediaItem.fromUri(item.uri))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
            }

            override fun onPlayerError(error: PlaybackException) {
                errorMsg = error.localizedMessage ?: "Audio format not supported by device decoder."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, isPlaying, errorMsg) {
        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
        while (isPlaying && errorMsg == null) {
            delay(200L)
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp)
            .testTag("incoming_audio_preview"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                modifier = Modifier.size(112.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.AudioFile,
                        contentDescription = "Audio track",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(52.dp)
                    )
                }
            }

            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (errorMsg != null) {
                Text(
                    text = errorMsg ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = AccentDanger,
                    textAlign = TextAlign.Center
                )
            } else {
                SyldeMediaSlider(
                    value = (positionMs.toFloat() / durationMs.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f),
                    onValueChange = { frac ->
                        val target = (frac * durationMs).toLong()
                        positionMs = target
                        exoPlayer.seekTo(target)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(FileFormatUtils.formatDuration(positionMs), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                    Text(FileFormatUtils.formatDuration(durationMs), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                        positionMs = target
                        exoPlayer.seekTo(target)
                    }) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds", tint = Color.White)
                    }
                    Surface(
                        onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    IconButton(onClick = {
                        val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)
                        positionMs = target
                        exoPlayer.seekTo(target)
                    }) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomingUnreadableView(
    entry: IncomingResolvedEntry,
    onClose: () -> Unit
) {
    val title = when (entry.errorKind) {
        IncomingErrorKind.PERMISSION_REVOKED -> "Permission Expired or Revoked"
        IncomingErrorKind.UNAVAILABLE_PROVIDER -> "File No Longer Available"
        IncomingErrorKind.BLOCKED_PRIVATE_PATH -> "Protected Path Blocked"
        IncomingErrorKind.UNSUPPORTED_SCHEME -> "Unsupported File Link"
        IncomingErrorKind.EMPTY_OR_CORRUPT -> "Empty or Corrupted File"
        else -> "Cannot Open File"
    }
    EmptyStateView(
        icon = Icons.Outlined.ErrorOutline,
        title = title,
        description = entry.errorMessage ?: "SLYDE could not read this shared item.",
        actionLabel = "Close",
        onActionClick = onClose,
        modifier = Modifier.testTag("incoming_error_state")
    )
}

@Composable
private fun IncomingQuickActionsBar(
    entry: IncomingResolvedEntry,
    isBusy: Boolean,
    showEditAction: Boolean = false,
    isEditActive: Boolean = false,
    onEdit: () -> Unit = {},
    onOpenInSylde: () -> Unit,
    onSave: () -> Unit,
    onAddToVault: () -> Unit,
    onShare: () -> Unit,
    onInfo: () -> Unit,
    onOpenExternally: () -> Unit
) {
    val glass = LocalGlassTokens.current
    Surface(
        color = Color(0xFF0A0A0E),
        border = BorderStroke(0.5.dp, glass.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (entry.isReadable) {
                if (showEditAction) {
                    QuickActionPill(
                        icon = Icons.Outlined.Edit,
                        label = if (isEditActive) "Inspect" else "Edit",
                        tint = if (isEditActive) AccentSuccess else AccentWarning,
                        testTag = "incoming_edit_button",
                        onClick = onEdit
                    )
                }
                QuickActionPill(
                    icon = Icons.Outlined.OpenInBrowser,
                    label = "Open in SLYDE",
                    tint = MaterialTheme.colorScheme.primary,
                    testTag = "incoming_open_in_sylde",
                    onClick = onOpenInSylde
                )
                QuickActionPill(
                    icon = Icons.Rounded.Download,
                    label = "Save",
                    tint = AccentSuccess,
                    enabled = !isBusy,
                    testTag = "incoming_save_button",
                    onClick = onSave
                )
                QuickActionPill(
                    icon = Icons.Outlined.Lock,
                    label = "Vault",
                    tint = MaterialTheme.colorScheme.secondary,
                    enabled = !isBusy,
                    testTag = "incoming_vault_button",
                    onClick = onAddToVault
                )
                QuickActionPill(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    tint = Color.White,
                    testTag = "incoming_share_button",
                    onClick = onShare
                )
                QuickActionPill(
                    icon = Icons.Outlined.Info,
                    label = "Info",
                    tint = Color.White,
                    testTag = "incoming_info_button",
                    onClick = onInfo
                )
                if (!entry.isApkPackage) {
                    QuickActionPill(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        label = "External",
                        tint = Color.White.copy(alpha = 0.85f),
                        testTag = "incoming_external_button",
                        onClick = onOpenExternally
                    )
                }
            } else {
                QuickActionPill(
                    icon = Icons.Outlined.Info,
                    label = "Info",
                    tint = Color.White,
                    testTag = "incoming_info_button",
                    onClick = onInfo
                )
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = if (enabled) 0.08f else 0.04f),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) tint else tint.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.4f)
            )
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IncomingSaveDestinationSheet(
    fileName: String,
    localQuickRoots: List<Pair<String, File>>,
    onDismiss: () -> Unit,
    onSelectLocalFolder: (File) -> Unit,
    onPickSafFolder: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Save Copy to Device", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Saves a separate copy of $fileName without overwriting existing files or modifying the shared source.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onPickSafFolder,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("incoming_save_saf_button")
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Pick a folder")
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val writableRoots = localQuickRoots.filter { (_, dir) ->
                (dir.exists() || dir.parentFile?.canWrite() == true) && dir.canWrite()
            }
            if (writableRoots.isEmpty()) {
                OutlinedButton(
                    onClick = onPickSafFolder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Pick Destination Folder")
                }
            } else {
                writableRoots.forEach { (label, dir) ->
                    Surface(
                        onClick = { onSelectLocalFolder(dir) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    dir.absolutePath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
