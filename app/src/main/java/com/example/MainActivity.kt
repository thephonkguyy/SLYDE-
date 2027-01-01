package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.PieChartOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.FileCopy
import com.example.ui.components.SlydeAlertDialog
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.roundToInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.storage.StoragePermissionHelper
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.MediaSourceKind
import com.example.model.PlaybackSource
import com.example.model.ThemeMode
import androidx.compose.runtime.CompositionLocalProvider
import com.example.data.installer.PackageInstallState
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.ApkInstallerSheet
import com.example.ui.components.AudioPlayerSheet
import com.example.ui.components.BulkVaultLockProgressOverlay
import com.example.ui.components.CreateFolderDialog
import com.example.ui.components.DeletionConfirmDialog
import com.example.ui.components.FileInfoSheet
import com.example.ui.components.BackdropLayerState
import com.example.ui.components.FloatingCapsuleNavigationBar
import com.example.ui.components.GlassBackdropStatus
import com.example.ui.components.LiquidGlassCapabilities
import com.example.ui.components.LiquidGlassDiagnostics
import com.example.ui.components.LiquidGlassWarmup
import com.example.ui.components.rememberLiquidMorphController
import com.example.ui.components.FolderPickerDialog
import com.example.data.system.DisplayRefreshRateHelper
import com.example.ui.components.LocalAnimationsEnabled
import com.example.ui.components.LocalSlydeMotion
import com.example.ui.components.MediaSourcesBottomSheet
import com.example.ui.components.SlydeEasing
import com.example.ui.components.SlydeMotionConfig
import com.example.ui.components.isSystemReducedMotionEnabled
import com.example.ui.components.PdfPreviewScreen
import com.example.ui.components.RenameDialog
import com.example.ui.components.SlydeFixSplashOverlay
import com.example.ui.components.TextCodePreviewScreen
import com.example.ui.components.ZipInspectorScreen
import com.example.ui.navigation.BottomNavTab
import com.example.ui.navigation.Routes
import com.example.ui.navigation.SlydeNavigator
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.core.content.ContextCompat
import com.example.ui.screens.AboutSlydeScreen
import com.example.ui.screens.AppUpdatesScreen
import com.example.ui.screens.ArchiveViewerScreen
import com.example.ui.screens.AudioMiniPlayerBar
import com.example.ui.screens.BinScreen
import com.example.ui.screens.CleanupScreen
import com.example.ui.screens.DeviceMonitorScreen
import com.example.ui.screens.AppManagerScreen
import com.example.ui.screens.ApkEditorWorkspaceScreen
import com.example.ui.screens.ClipboardManagerScreen
import com.example.ui.screens.FileConverterScreen
import com.example.ui.screens.AutomationCenterScreen
import com.example.ui.screens.EpubReaderScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.HomeScreen
import androidx.compose.runtime.withFrameNanos
import com.example.ui.screens.ImageViewerScreen
import com.example.ui.screens.ImagesScreen
import com.example.ui.screens.ThumbnailTargetBounds
import com.example.ui.screens.OfficeDocumentScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageAnalyticsScreen
import com.example.ui.screens.SwipeCleanerScreen
import com.example.ui.screens.TrashScreen
import com.example.ui.screens.ApkExplorerEditorScreen
import com.example.ui.screens.UniversalAudioPlayerScreen
import com.example.ui.screens.UniversalFileViewerScreen
import com.example.ui.screens.UnsupportedFormatScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.screens.VideosScreen
import androidx.compose.material.icons.outlined.Lock
import com.example.ui.components.FirstTimeTutorialDialog
import com.example.ui.components.VaultConfigurePasscodeDialog
import com.example.ui.components.VaultPasscodeUnlockDialog
import com.example.ui.components.VaultRecoverUnlockDialog
import com.example.ui.components.VaultRecoveryKeyGeneratedDialog
import com.example.ui.components.VaultRestoreDestinationSheet
import com.example.ui.screens.NotificationCenterScreen
import com.example.ui.screens.NotificationHistoryScreen
import com.example.ui.screens.PrivateVaultScreen
import com.example.ui.screens.VaultSettingsScreen
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.SlydeFixTheme
import com.example.ui.viewmodel.ActiveViewer
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.UiEvent
import com.example.ui.viewmodel.VaultPasscodeRequest
import com.example.vault.VaultBiometricHelper
import com.example.receiver.IncomingFileResolver

class MainActivity : FragmentActivity() {
    private var attachedViewModel: MainViewModel? = null
    private var skipSplashFromNewIntent by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            attachedViewModel = viewModel
            LaunchedEffect(Unit) {
                viewModel.handleIncomingIntent(intent)
                viewModel.handleNotificationIntent(intent)
            }
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val openedFromIncoming = isIncomingLaunchIntent(intent)
            var showSplash by rememberSaveable { mutableStateOf(!openedFromIncoming) }
            if (skipSplashFromNewIntent && showSplash) {
                showSplash = false
            }
            val view = LocalView.current
            val useDarkSystemIcons = settings.themeMode == ThemeMode.LIGHT && !showSplash
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = useDarkSystemIcons
                    controller.isAppearanceLightNavigationBars = useDarkSystemIcons
                }
            }
            val lifecycleOwner = LocalLifecycleOwner.current
            var isAppVisible by remember { mutableStateOf(true) }
            var systemReducedMotion by remember { mutableStateOf(isSystemReducedMotionEnabled(this@MainActivity)) }
            DisposableEffect(lifecycleOwner, settings.motionPerformanceMode) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                            isAppVisible = true
                            systemReducedMotion = isSystemReducedMotionEnabled(this@MainActivity)
                            DisplayRefreshRateHelper.applyRefreshRatePreference(
                                this@MainActivity,
                                settings.motionPerformanceMode
                            )
                            viewModel.recheckPackageInstallPermission()
                            viewModel.refreshUsbDevices()
                        }
                        Lifecycle.Event.ON_STOP -> {
                            isAppVisible = false
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            LaunchedEffect(settings.motionPerformanceMode) {
                DisplayRefreshRateHelper.applyRefreshRatePreference(
                    this@MainActivity,
                    settings.motionPerformanceMode
                )
            }
            val motionConfig = remember(
                settings.animationsEnabled,
                settings.animationIntensity,
                settings.motionPerformanceMode,
                settings.hapticFeedbackEnabled,
                isAppVisible,
                systemReducedMotion
            ) {
                SlydeMotionConfig(
                    animationsEnabled = settings.animationsEnabled,
                    intensity = settings.animationIntensity,
                    performanceMode = settings.motionPerformanceMode,
                    hapticsEnabled = settings.hapticFeedbackEnabled,
                    isLifecycleActive = isAppVisible,
                    systemReducedMotion = systemReducedMotion
                )
            }
            SlydeFixTheme(
                themeMode = settings.themeMode,
                accentPreset = settings.accentPreset,
                glassIntensity = settings.glassIntensity,
                cardDensity = settings.cardDensity,
                liquidGlassEnabled = settings.liquidGlassEnabled
            ) {
                CompositionLocalProvider(
                    LocalAnimationsEnabled provides motionConfig.effectiveAnimationsEnabled,
                    LocalSlydeMotion provides motionConfig
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SlydeFixRoot(
                            viewModel = viewModel,
                            openedFromIncoming = openedFromIncoming,
                            isSplashShowing = showSplash
                        )
                        if (showSplash) {
                            SlydeFixSplashOverlay(
                                animationsEnabled = motionConfig.effectiveAnimationsEnabled,
                                onFinished = { showSplash = false }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isIncomingLaunchIntent(intent)) {
            skipSplashFromNewIntent = true
        }
        attachedViewModel?.handleIncomingIntent(intent)
        attachedViewModel?.handleNotificationIntent(intent)
    }

    private fun isIncomingLaunchIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.getBooleanExtra(IncomingFileResolver.EXTRA_OPEN_FROM_INCOMING, false)) return true
        val action = intent.action ?: return false
        return action in setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE) &&
            IncomingFileResolver.extractIncomingUris(intent).isNotEmpty()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlydeFixRoot(
    viewModel: MainViewModel,
    openedFromIncoming: Boolean = false,
    isSplashShowing: Boolean = false
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val isIndexing by viewModel.isIndexing.collectAsStateWithLifecycle()
    val images by viewModel.images.collectAsStateWithLifecycle()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val galleryImages by viewModel.galleryImages.collectAsStateWithLifecycle()
    val playerVideos by viewModel.playerVideos.collectAsStateWithLifecycle()
    val photoSourceFolders by viewModel.photoSourceFolders.collectAsStateWithLifecycle()
    val videoSourceFolders by viewModel.videoSourceFolders.collectAsStateWithLifecycle()
    val isRefreshingSources by viewModel.isRefreshingSources.collectAsStateWithLifecycle()
    val recentFiles by viewModel.recentFiles.collectAsStateWithLifecycle()
    val appTrashItems by viewModel.appTrashItems.collectAsStateWithLifecycle()
    val mediaTrashItems by viewModel.mediaTrashItems.collectAsStateWithLifecycle()
    val savedFolders by viewModel.savedFolders.collectAsStateWithLifecycle()
    val smartScan by viewModel.smartScan.collectAsStateWithLifecycle()
    val browser by viewModel.browser.collectAsStateWithLifecycle()
    val usbDevices by viewModel.usbDevices.collectAsStateWithLifecycle()
    val packageInstallState by viewModel.packageInstallState.collectAsStateWithLifecycle()
    val transferState by viewModel.transferState.collectAsStateWithLifecycle()
    val folderSizes by viewModel.folderSizes.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val activeViewer by viewModel.activeViewer.collectAsStateWithLifecycle()
    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val selectedPlaylistId by viewModel.selectedPlaylistId.collectAsStateWithLifecycle()
    val selectedPlaylistTracks by viewModel.selectedPlaylistTracks.collectAsStateWithLifecycle()
    val audioOutputDevices by viewModel.audioOutputDevices.collectAsStateWithLifecycle()
    val playbackHistory by viewModel.playbackHistory.collectAsStateWithLifecycle()
    val pendingDeletionPlan by viewModel.pendingDeletionPlan.collectAsStateWithLifecycle()
    val infoSheetItem by viewModel.infoSheetItem.collectAsStateWithLifecycle()
    val renameTarget by viewModel.renameTarget.collectAsStateWithLifecycle()
    val pendingCopyMove by viewModel.pendingCopyMove.collectAsStateWithLifecycle()
    val showCreateFolderDialog by viewModel.showCreateFolderDialog.collectAsStateWithLifecycle()
    val swipeFilter by viewModel.swipeFilter.collectAsStateWithLifecycle()
    val swipeSort by viewModel.swipeSort.collectAsStateWithLifecycle()
    val swipeFilterConfig by viewModel.swipeFilterConfig.collectAsStateWithLifecycle()
    val swipeCleanerStats by viewModel.swipeCleanerStats.collectAsStateWithLifecycle()
    val cleanerFolders by viewModel.cleanerFolders.collectAsStateWithLifecycle()
    val browsedCleanerFolder by viewModel.browsedCleanerFolder.collectAsStateWithLifecycle()
    val isSwipePaused by viewModel.isSwipePaused.collectAsStateWithLifecycle()
    val swipeQueue by viewModel.swipeQueue.collectAsStateWithLifecycle()
    val canUndoSwipe by viewModel.canUndoSwipe.collectAsStateWithLifecycle()
    val pendingDeletionRecords by viewModel.pendingDeletionRecords.collectAsStateWithLifecycle()
    val keepRecords by viewModel.keepRecords.collectAsStateWithLifecycle()
    val deletedHistoryRecords by viewModel.deletedHistoryRecords.collectAsStateWithLifecycle()
    val binDeletionProgress by viewModel.binDeletionProgress.collectAsStateWithLifecycle()
    val notificationPrefs by viewModel.notificationPrefs.collectAsStateWithLifecycle()
    val notificationHistory by viewModel.notificationHistory.collectAsStateWithLifecycle()
    val unreadNotificationCount by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val notificationChannelStatuses by viewModel.notificationChannelStatuses.collectAsStateWithLifecycle()
    val areAppNotificationsEnabled by viewModel.areAppNotificationsEnabled.collectAsStateWithLifecycle()
    val showManualTutorial by viewModel.showManualTutorial.collectAsStateWithLifecycle()

    val shouldShowFirstTimeTutorial = !isSplashShowing && !openedFromIncoming && !settings.tutorialCompleted && !settings.dontShowTutorialAgain
    val isTutorialVisible = showManualTutorial || shouldShowFirstTimeTutorial
    val pendingNotificationRoute by viewModel.pendingNotificationRoute.collectAsStateWithLifecycle()
    val notificationHistoryFilter by viewModel.notificationHistoryFilter.collectAsStateWithLifecycle()
    val notificationHistorySort by viewModel.notificationHistorySort.collectAsStateWithLifecycle()

    LaunchedEffect(pendingNotificationRoute) {
        val target = pendingNotificationRoute ?: return@LaunchedEffect
        viewModel.consumePendingNotificationRoute()
        runCatching {
            SlydeNavigator.navigateByRoute(navController, target)
        }
    }
    val binDeletionResult by viewModel.binDeletionResult.collectAsStateWithLifecycle()
    val analyticsSnapshot by viewModel.analyticsSnapshot.collectAsStateWithLifecycle()
    val favoriteUris by viewModel.favoriteUris.collectAsStateWithLifecycle()
    val thumbnailCacheBytes by viewModel.thumbnailCacheBytes.collectAsStateWithLifecycle()
    val recentlyAddedFiles by viewModel.recentlyAddedFiles.collectAsStateWithLifecycle()
    val largeVideos by viewModel.largeVideos.collectAsStateWithLifecycle()
    val largeImages by viewModel.largeImages.collectAsStateWithLifecycle()

    val vaultSettings by viewModel.vaultSettings.collectAsStateWithLifecycle()
    val vaultEntries by viewModel.vaultEntries.collectAsStateWithLifecycle()
    val vaultUnlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
    val vaultSecurityStatus by viewModel.vaultSecurityStatus.collectAsStateWithLifecycle()
    val isViewingVaultItem by viewModel.isViewingVaultItem.collectAsStateWithLifecycle()
    val vaultPasscodeRequest by viewModel.vaultPasscodeRequest.collectAsStateWithLifecycle()
    val vaultSetupPasscodeIsPin by viewModel.vaultSetupPasscodeIsPin.collectAsStateWithLifecycle()
    val vaultAuthError by viewModel.vaultAuthError.collectAsStateWithLifecycle()
    val showVaultRecoveryDialog by viewModel.showVaultRecoveryDialog.collectAsStateWithLifecycle()
    val generatedRecoveryKey by viewModel.generatedRecoveryKey.collectAsStateWithLifecycle()
    val pendingVaultRestoreEntries by viewModel.pendingVaultRestoreEntries.collectAsStateWithLifecycle()
    val pendingShareItems by viewModel.pendingShareItems.collectAsStateWithLifecycle()
    val bulkVaultLockProgress by viewModel.bulkVaultLockProgress.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val appUpdateMetadata by viewModel.appUpdateMetadata.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.checkForAppUpdatesOnLaunch()
    }

    var extraInfoMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var showQuickActionSheet by remember { mutableStateOf(false) }
    var mediaSourcesSheetKind by remember { mutableStateOf<MediaSourceKind?>(null) }
    var pendingMediaSourcePickerKind by remember { mutableStateOf<MediaSourceKind?>(null) }
    var galleryInitialTab by remember { mutableIntStateOf(0) }
    var lastPendingDescription by remember { mutableStateOf("Operation approved") }
    var askedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val galleryThumbnailTargets = remember { mutableMapOf<String, ThumbnailTargetBounds>() }
    val imagesThumbnailTargets = remember { mutableMapOf<String, ThumbnailTargetBounds>() }
    val videosThumbnailTargets = remember { mutableMapOf<String, ThumbnailTargetBounds>() }
    val galleryEnsureThumbnailVisible = remember { mutableStateOf<(suspend (String) -> Boolean)?>(null) }
    val imagesEnsureThumbnailVisible = remember { mutableStateOf<(suspend (String) -> Boolean)?>(null) }
    val videosEnsureThumbnailVisible = remember { mutableStateOf<(suspend (String) -> Boolean)?>(null) }
    var pendingViewerOpeningKey by remember { mutableStateOf<String?>(null) }
    var pendingViewerOpeningTarget by remember { mutableStateOf<ThumbnailTargetBounds?>(null) }
    var hiddenThumbnailKey by remember { mutableStateOf<String?>(null) }
    var lastViewedImageKey by remember { mutableStateOf<String?>(null) }
    var skipNextViewerExitAnim by remember { mutableStateOf(false) }

    LaunchedEffect(activeViewer) {
        if (activeViewer == null) {
            hiddenThumbnailKey = null
            pendingViewerOpeningKey = null
            pendingViewerOpeningTarget = null
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.markNotificationPermissionPrompted()
        viewModel.refreshNotificationStatuses()
    }

    val isVideoViewerActive = activeViewer is ActiveViewer.VideoPlayer
    LaunchedEffect(audioState.isPlaying, isVideoViewerActive) {
        if ((audioState.isPlaying || isVideoViewerActive) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedNotificationPermission) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                askedNotificationPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Enforce FLAG_SECURE (hide from Recents & block screenshots) on Vault screens and Vault file previews
    val shouldSecureWindow = currentRoute == Routes.VAULT_SETTINGS ||
        (currentRoute == Routes.VAULT && (vaultUnlocked || vaultSettings.hideFromRecents || vaultSettings.secureScreenEnabled)) ||
        isViewingVaultItem
    DisposableEffect(shouldSecureWindow) {
        val window = (context as? Activity)?.window
        if (shouldSecureWindow) {
            window?.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    // Refresh permissions whenever returning from Android System Settings & enforce background audio + Vault auto-lock policy
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settings.backgroundAudioPlayback) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshPermissionsAndIndexIfNeeded()
                    viewModel.onAppForegrounded()
                }
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Activity Result Launchers
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndIndex()
    }

    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onMediaStoreActionResult(result.resultCode == Activity.RESULT_OK, lastPendingDescription)
    }

    val confirmCredentialLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onSystemVaultAuthSucceeded()
        } else {
            viewModel.onSystemVaultAuthFailed("Device authentication cancelled.")
        }
    }

    val vaultSafRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.onVaultSafRestoreTreePicked(uri)
        } else {
            viewModel.clearPendingSafVaultRestore()
        }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.onSafTreePicked(uri)
            SlydeNavigator.navigateToTab(navController, Routes.FILES)
        }
    }

    val mediaSourceSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        val kind = pendingMediaSourcePickerKind
        pendingMediaSourcePickerKind = null
        if (uri != null && kind != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addCustomMediaSourceSafFolder(kind, uri)
        }
    }

    val cleanerSafTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.onCleanerSafFolderPicked(uri)
        }
    }

    val archiveSafDestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.onArchiveSafDestinationPicked(uri)
        } else {
            viewModel.clearPendingArchiveExtractRequest()
        }
    }

    var pendingUsbDeviceIdForSaf by remember { mutableStateOf<String?>(null) }
    val usbSafTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        val targetId = pendingUsbDeviceIdForSaf
        pendingUsbDeviceIdForSaf = null
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            viewModel.onUsbSafTreePicked(uri, targetId)
        }
    }

    val copyMoveSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)?.name
                ?.takeIf { it.isNotBlank() } ?: "External Folder"
            viewModel.executeCopyOrMoveToSaf(uri, label)
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.recheckPackageInstallPermission()
        viewModel.recheckAppUpdateInstallPermission()
    }

    var pendingExternalSaveItem by remember { mutableStateOf<FileItem?>(null) }
    val externalSaveSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        val item = pendingExternalSaveItem
        pendingExternalSaveItem = null
        if (uri != null && item != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.saveExternalItemToSafTree(item, uri)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.openExternalDocumentUri(uri)
        }
    }

    // Collect one-off UI events
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.Snackbar -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.LaunchIntentSender -> {
                    lastPendingDescription = event.description
                    runCatching {
                        intentSenderLauncher.launch(IntentSenderRequest.Builder(event.pendingIntent.intentSender).build())
                    }.onFailure {
                        snackbarHostState.showSnackbar("Unable to launch Android approval dialog")
                    }
                }
                is UiEvent.LaunchSystemVaultAuth -> {
                    val activity = context as? FragmentActivity
                    if (activity == null) {
                        viewModel.onSystemVaultAuthFailed("Authentication unavailable in current window.")
                    } else {
                        VaultBiometricHelper.authenticateWithSystem(
                            activity = activity,
                            method = event.method,
                            title = event.title,
                            subtitle = event.subtitle,
                            onSuccess = { viewModel.onSystemVaultAuthSucceeded() },
                            onUseCustomPasscode = if (event.allowPasscodeFallback) {
                                { viewModel.onSystemVaultAuthFallbackRequested() }
                            } else null,
                            onLaunchConfirmCredentialIntent = { credIntent ->
                                runCatching { confirmCredentialLauncher.launch(credIntent) }
                                    .onFailure { viewModel.onSystemVaultAuthFailed("Device credential prompt failed.") }
                            },
                            onError = { err -> viewModel.onSystemVaultAuthFailed(err) }
                        )
                    }
                }
            }
        }
    }

    val openAllFilesSettings: () -> Unit = {
        runCatching {
            context.startActivity(StoragePermissionHelper.buildAllFilesAccessIntent(context))
        }.onFailure {
            runCatching { context.startActivity(StoragePermissionHelper.buildAppSettingsIntent(context)) }
        }
    }
    val openAppSettings: () -> Unit = {
        runCatching { context.startActivity(StoragePermissionHelper.buildAppSettingsIntent(context)) }
    }
    val requestMediaPerms: () -> Unit = {
        mediaPermissionLauncher.launch(StoragePermissionHelper.requiredMediaPermissions())
    }

    val bottomTabs = remember { BottomNavTab.entries }
    val selectedTabIndex = remember(currentRoute) {
        SlydeNavigator.resolveActiveTabIndex(currentRoute, bottomTabs)
    }
    val showBottomBar = currentRoute in SlydeNavigator.bottomBarVisibleRoutes &&
        activeViewer == null &&
        !(audioState.isExpanded && audioState.currentTrack != null)
    val navMorphController = rememberLiquidMorphController(
        enabled = showBottomBar,
        animationsEnabled = LocalSlydeMotion.current.effectiveAnimationsEnabled
    )
    LaunchedEffect(currentRoute, showBottomBar) {
        navMorphController.resetToExpanded(immediate = !showBottomBar)
    }
    val navigateToTab: (BottomNavTab) -> Unit = { tab ->
        navMorphController.animateToExpanded()
        SlydeNavigator.navigateToTab(navController, tab.route)
    }
    val rootDensity = LocalDensity.current
    val rootLayoutDirection = LocalLayoutDirection.current
    LaunchedEffect(settings.liquidGlassEnabled) {
        if (settings.liquidGlassEnabled) {
            LiquidGlassWarmup.ensureWarmedUp(context)
        } else {
            LiquidGlassDiagnostics.updateDeviceContext(context)
            LiquidGlassDiagnostics.recordBackdropSample(GlassBackdropStatus.DISABLED)
        }
    }
    val supportsNavBackdropBlur = remember(settings.liquidGlassEnabled) {
        settings.liquidGlassEnabled &&
            LiquidGlassCapabilities.supportsLiveBackdropCapture(retryIfPreviouslyFailed = true)
    }
    val navBackdropLayer = if (supportsNavBackdropBlur) rememberGraphicsLayer() else null
    val navBackdropState = remember { BackdropLayerState() }
    var loggedBackdropError by remember { mutableStateOf(false) }
    var navBackdropOriginInRoot by remember { mutableStateOf(Offset.Unspecified) }
    val rootLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(navBackdropLayer, rootLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                // Force fresh backdrop recording after returning from background/lock on physical GPUs
                navBackdropState.isReady = false
            }
        }
        rootLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            rootLifecycleOwner.lifecycle.removeObserver(observer)
            navBackdropState.reset()
        }
    }

    AmbientBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                val fabMotion = LocalSlydeMotion.current
                AnimatedVisibility(
                    visible = showBottomBar && currentRoute == Routes.HOME,
                    enter = if (fabMotion.effectiveAnimationsEnabled) {
                        fadeIn(tween(fabMotion.scaledDuration(170), easing = SlydeEasing.EmphasizedDecelerate)) +
                            scaleIn(animationSpec = fabMotion.buttonSpring(), initialScale = 0.88f)
                    } else EnterTransition.None,
                    exit = if (fabMotion.effectiveAnimationsEnabled) {
                        fadeOut(tween(fabMotion.scaledDuration(120), easing = SlydeEasing.EmphasizedAccelerate)) +
                            scaleOut(tween(fabMotion.scaledDuration(120)), targetScale = 0.88f)
                    } else ExitTransition.None
                ) {
                    FloatingActionButton(
                        onClick = { showQuickActionSheet = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("home_quick_fab")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Quick actions")
                    }
                }
            },
            bottomBar = {
                val barMotion = LocalSlydeMotion.current
                val miniVisible = audioState.currentTrack != null && !audioState.isExpanded && activeViewer == null
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = miniVisible,
                        enter = if (barMotion.effectiveAnimationsEnabled) {
                            fadeIn(tween(barMotion.scaledDuration(180), easing = SlydeEasing.EmphasizedDecelerate)) +
                                slideInVertically(tween(barMotion.scaledDuration(210), easing = SlydeEasing.EmphasizedDecelerate)) { it / 2 }
                        } else EnterTransition.None,
                        exit = if (barMotion.effectiveAnimationsEnabled) {
                            fadeOut(tween(barMotion.scaledDuration(140), easing = SlydeEasing.EmphasizedAccelerate)) +
                                slideOutVertically(tween(barMotion.scaledDuration(160), easing = SlydeEasing.EmphasizedAccelerate)) { it / 2 }
                        } else ExitTransition.None
                    ) {
                        if (audioState.currentTrack != null) {
                            AudioMiniPlayerBar(
                                state = audioState,
                                onExpand = { viewModel.audioPlaybackManager.setExpanded(true) },
                                onTogglePlayPause = { viewModel.audioPlaybackManager.togglePlayPause() },
                                onNext = { viewModel.audioPlaybackManager.nextTrack() },
                                onClose = { viewModel.stopAndDismissAudioPlayer() },
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .let { if (!showBottomBar) it.navigationBarsPadding() else it }
                            )
                        }
                    }
                    if (showBottomBar) {
                        FloatingCapsuleNavigationBar(
                            tabs = bottomTabs,
                            selectedIndex = selectedTabIndex,
                            hapticFeedbackEnabled = settings.hapticFeedbackEnabled,
                            animationsEnabled = LocalSlydeMotion.current.effectiveAnimationsEnabled,
                            liquidGlassEnabled = settings.liquidGlassEnabled,
                            onTabSelected = navigateToTab,
                            onSwipeClearClick = {
                                SlydeNavigator.navigateSingleTop(navController, Routes.SWIPE_CLEANER)
                            },
                            backdropLayer = navBackdropLayer,
                            backdropState = navBackdropState,
                            backdropOriginInRoot = if (navBackdropLayer != null) {
                                { navBackdropOriginInRoot }
                            } else {
                                null
                            },
                            morphController = navMorphController
                        )
                    }
                }
            }
        ) { innerPadding ->
            val startRoute = remember {
                SlydeNavigator.resolveStartRoute(settings.defaultLandingTab.route)
            }
            val tabIndexByRoute = remember {
                bottomTabs.mapIndexed { idx, tab -> tab.route to idx }.toMap()
            }
            val navMotion = LocalSlydeMotion.current
            NavHost(
                navController = navController,
                startDestination = startRoute,
                enterTransition = {
                    if (!navMotion.effectiveAnimationsEnabled) {
                        EnterTransition.None
                    } else {
                        val fromIdx = tabIndexByRoute[initialState.destination.route]
                        val toIdx = tabIndexByRoute[targetState.destination.route]
                        if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                            val dir = if (toIdx > fromIdx) 1 else -1
                            fadeIn(tween(navMotion.scaledDuration(210), easing = SlydeEasing.EmphasizedDecelerate)) +
                                slideInHorizontally(tween(navMotion.scaledDuration(240), easing = SlydeEasing.EmphasizedDecelerate)) { w ->
                                    (w * navMotion.navSlideFraction).toInt() * dir
                                }
                        } else {
                            fadeIn(tween(navMotion.scaledDuration(195), easing = SlydeEasing.EmphasizedDecelerate)) +
                                scaleIn(
                                    animationSpec = tween(navMotion.scaledDuration(215), easing = SlydeEasing.EmphasizedDecelerate),
                                    initialScale = 0.982f
                                ) +
                                slideInHorizontally(tween(navMotion.scaledDuration(220), easing = SlydeEasing.EmphasizedDecelerate)) { w ->
                                    (w * (navMotion.navSlideFraction * 0.65f)).toInt()
                                }
                        }
                    }
                },
                exitTransition = {
                    if (!navMotion.effectiveAnimationsEnabled) {
                        ExitTransition.None
                    } else {
                        val fromIdx = tabIndexByRoute[initialState.destination.route]
                        val toIdx = tabIndexByRoute[targetState.destination.route]
                        if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                            val dir = if (toIdx > fromIdx) -1 else 1
                            fadeOut(tween(navMotion.scaledDuration(165), easing = SlydeEasing.EmphasizedAccelerate)) +
                                slideOutHorizontally(tween(navMotion.scaledDuration(200), easing = SlydeEasing.EmphasizedAccelerate)) { w ->
                                    (w * navMotion.navSlideFraction * 0.7f).toInt() * dir
                                }
                        } else {
                            fadeOut(tween(navMotion.scaledDuration(155), easing = SlydeEasing.EmphasizedAccelerate)) +
                                slideOutHorizontally(tween(navMotion.scaledDuration(185), easing = SlydeEasing.EmphasizedAccelerate)) { w ->
                                    -(w * (navMotion.navSlideFraction * 0.45f)).toInt()
                                }
                        }
                    }
                },
                popEnterTransition = {
                    if (!navMotion.effectiveAnimationsEnabled) {
                        EnterTransition.None
                    } else {
                        val fromIdx = tabIndexByRoute[initialState.destination.route]
                        val toIdx = tabIndexByRoute[targetState.destination.route]
                        if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                            val dir = if (toIdx > fromIdx) 1 else -1
                            fadeIn(tween(navMotion.scaledDuration(195), easing = SlydeEasing.EmphasizedDecelerate)) +
                                slideInHorizontally(tween(navMotion.scaledDuration(225), easing = SlydeEasing.EmphasizedDecelerate)) { w ->
                                    (w * navMotion.navSlideFraction).toInt() * dir
                                }
                        } else {
                            fadeIn(tween(navMotion.scaledDuration(185), easing = SlydeEasing.EmphasizedDecelerate)) +
                                slideInHorizontally(tween(navMotion.scaledDuration(210), easing = SlydeEasing.EmphasizedDecelerate)) { w ->
                                    -(w * (navMotion.navSlideFraction * 0.45f)).toInt()
                                }
                        }
                    }
                },
                popExitTransition = {
                    if (!navMotion.effectiveAnimationsEnabled) {
                        ExitTransition.None
                    } else {
                        val fromIdx = tabIndexByRoute[initialState.destination.route]
                        val toIdx = tabIndexByRoute[targetState.destination.route]
                        if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                            val dir = if (toIdx > fromIdx) -1 else 1
                            fadeOut(tween(navMotion.scaledDuration(160), easing = SlydeEasing.EmphasizedAccelerate)) +
                                slideOutHorizontally(tween(navMotion.scaledDuration(195), easing = SlydeEasing.EmphasizedAccelerate)) { w ->
                                    (w * navMotion.navSlideFraction * 0.7f).toInt() * dir
                                }
                        } else {
                            fadeOut(tween(navMotion.scaledDuration(160), easing = SlydeEasing.EmphasizedAccelerate)) +
                                scaleOut(
                                    animationSpec = tween(navMotion.scaledDuration(175), easing = SlydeEasing.EmphasizedAccelerate),
                                    targetScale = 0.982f
                                ) +
                                slideOutHorizontally(tween(navMotion.scaledDuration(195), easing = SlydeEasing.EmphasizedAccelerate)) { w ->
                                    (w * (navMotion.navSlideFraction * 0.65f)).toInt()
                                }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(navMorphController.nestedScrollConnection)
                    .let { base ->
                        if (navBackdropLayer != null) {
                            base
                                .onGloballyPositioned { coords ->
                                    val pos = coords.positionInRoot()
                                    if (navBackdropOriginInRoot != pos) {
                                        navBackdropOriginInRoot = pos
                                    }
                                }
                                .drawWithContent {
                                    val canRecord = !navBackdropLayer.isReleased &&
                                        !navBackdropState.isRecording &&
                                        size.width >= 1f &&
                                        size.height >= 1f &&
                                        drawContext.canvas.nativeCanvas.isHardwareAccelerated
                                    if (!canRecord) {
                                        navBackdropState.isReady = false
                                        drawContent()
                                        return@drawWithContent
                                    }
                                    var recordedOk = false
                                    navBackdropState.isRecording = true
                                    try {
                                        val recW = size.width.roundToInt().coerceAtLeast(1)
                                        val recH = size.height.roundToInt().coerceAtLeast(1)
                                        navBackdropLayer.record(
                                            density = rootDensity,
                                            layoutDirection = rootLayoutDirection,
                                            size = IntSize(recW, recH)
                                        ) {
                                            this@drawWithContent.drawContent()
                                        }
                                        recordedOk = true
                                    } catch (err: Throwable) {
                                        navBackdropState.isReady = false
                                        LiquidGlassDiagnostics.recordBackdropSample(
                                            status = GlassBackdropStatus.FAILED,
                                            error = "navBackdropLayer.record: ${err.message}"
                                        )
                                        if (!loggedBackdropError) {
                                            loggedBackdropError = true
                                            android.util.Log.w("LiquidGlass", "navBackdropLayer.record failed", err)
                                        }
                                    } finally {
                                        navBackdropState.isRecording = false
                                    }
                                    if (recordedOk && !navBackdropLayer.isReleased) {
                                        try {
                                            drawLayer(navBackdropLayer)
                                            val ready = navBackdropLayer.size.width > 0 &&
                                                navBackdropLayer.size.height > 0
                                            val wasReady = navBackdropState.isReady
                                            navBackdropState.isReady = ready
                                            if (ready) {
                                                if (!wasReady) {
                                                    LiquidGlassDiagnostics.recordBackdropSample(
                                                        status = GlassBackdropStatus.SAMPLING_OK,
                                                        widthPx = navBackdropLayer.size.width,
                                                        heightPx = navBackdropLayer.size.height
                                                    )
                                                }
                                                navBackdropState.notifyContentUpdated()
                                            }
                                        } catch (err: Throwable) {
                                            navBackdropState.isReady = false
                                            LiquidGlassDiagnostics.recordBackdropSample(
                                                status = GlassBackdropStatus.FAILED,
                                                error = "navBackdropLayer.drawLayer: ${err.message}"
                                            )
                                            if (!loggedBackdropError) {
                                                loggedBackdropError = true
                                                android.util.Log.w("LiquidGlass", "navBackdropLayer drawLayer failed", err)
                                            }
                                            drawContent()
                                        }
                                    } else {
                                        drawContent()
                                    }
                                }
                        } else {
                            base
                        }
                    }
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        stats = storageStats,
                        analytics = analyticsSnapshot,
                        permissions = permissions,
                        recentFiles = recentFiles,
                        recentlyAddedFiles = recentlyAddedFiles,
                        largeVideos = largeVideos,
                        largeImages = largeImages,
                        playbackHistory = playbackHistory,
                        swipeRemainingCount = swipeQueue.size,
                        pendingBinCount = pendingDeletionRecords.size,
                        pendingBinBytes = pendingDeletionRecords.sumOf { it.item.sizeBytes },
                        isIndexing = isIndexing,
                        contentPadding = innerPadding,
                        onRequestPermissions = requestMediaPerms,
                        onOpenAllFilesAccess = openAllFilesSettings,
                        onRefresh = { viewModel.refreshPermissionsAndIndex() },
                        onOpenSearch = { SlydeNavigator.navigateSingleTop(navController, Routes.SEARCH) },
                        onOpenSettings = { navigateToTab(BottomNavTab.SETTINGS) },
                        onOpenCleanup = { SlydeNavigator.navigateSingleTop(navController, Routes.CLEANUP) },
                        onOpenSwipeCleaner = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.SWIPE_CLEANER)
                        },
                        onOpenAnalytics = { SlydeNavigator.navigateSingleTop(navController, Routes.ANALYTICS) },
                        onOpenBin = { SlydeNavigator.navigateSingleTop(navController, Routes.BIN) },
                        onPickSafFolder = { safTreeLauncher.launch(null) },
                        onNavigateImages = { navigateToTab(BottomNavTab.IMAGES) },
                        onNavigateVideos = { navigateToTab(BottomNavTab.VIDEOS) },
                        onNavigateFiles = { navigateToTab(BottomNavTab.FILES) },
                        onNavigateCategorySearch = { category ->
                            viewModel.updateSearchCategory(category)
                            SlydeNavigator.navigateSingleTop(navController, Routes.SEARCH)
                        },
                        onOpenFile = { viewModel.openFileItem(it) },
                        onClearPlaybackHistory = { viewModel.clearPlaybackHistory() },
                        vaultUnlocked = vaultUnlocked,
                        vaultAccessMethod = settings.vaultAccessMethod,
                        onOpenVault = { SlydeNavigator.navigateSingleTop(navController, Routes.VAULT) }
                    )
                }

                composable(Routes.CLEAN) {
                    SwipeCleanerScreen(
                        queue = swipeQueue,
                        activeFilter = swipeFilter,
                        keptCount = keepRecords.size,
                        pendingDeleteCount = pendingDeletionRecords.size,
                        pendingDeleteBytes = pendingDeletionRecords.sumOf { it.item.sizeBytes },
                        canUndo = canUndoSwipe,
                        fileSystemRepo = viewModel.repository.fileSystem,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onFilterChange = { viewModel.setSwipeFilter(it) },
                        onSwipeKeep = { viewModel.swipeKeep(it) },
                        onSwipeDelete = { viewModel.swipeDelete(it) },
                        onUndo = { viewModel.undoLastSwipe() },
                        onResetSession = {
                            viewModel.clearSkippedSwipeItems()
                            viewModel.resetSwipeSession(it)
                        },
                        onOpenBin = { SlydeNavigator.navigateSingleTop(navController, Routes.BIN) },
                        onOpenFullPreview = { viewModel.openFileItem(it) },
                        onShowInfo = {
                            extraInfoMap = emptyMap()
                            viewModel.showFileInfo(it)
                        },
                        sortOption = swipeSort,
                        onSortChange = { viewModel.setSwipeSort(it) },
                        isPaused = isSwipePaused,
                        onTogglePause = {
                            if (isSwipePaused) viewModel.resumeSwipeSession() else viewModel.pauseSwipeSession()
                        },
                        onSkip = { viewModel.skipSwipeItem(it) },
                        settings = settings,
                        isRootTab = true,
                        cleanerStats = swipeCleanerStats,
                        filterConfig = swipeFilterConfig,
                        selectedFolders = cleanerFolders,
                        browsedFolder = browsedCleanerFolder,
                        onUpdateFilterConfig = { viewModel.updateSwipeFilterConfig(it) },
                        onClearFilters = { viewModel.clearSwipeFilters() },
                        onChangeScanMode = { viewModel.setCleanerScanMode(it) },
                        onPickCleanerFolder = { initialUri -> cleanerSafTreeLauncher.launch(initialUri) },
                        onToggleCleanerFolderSelected = { viewModel.toggleCleanerFolderSelected(it) },
                        onRemoveCleanerFolder = { viewModel.removeCleanerFolder(it) },
                        onRefreshCleanerFolder = { viewModel.refreshSingleCleanerFolder(it) },
                        onRefreshAllCleanerFolders = { viewModel.refreshCleanerFolders() },
                        onBrowseCleanerFolder = { viewModel.browseCleanerFolder(it) },
                        onDismissBrowsedFolder = { viewModel.dismissBrowsedCleanerFolder() },
                        onLockToVault = { viewModel.requestLockFileFromSwipeCleaner(it) }
                    )
                }

                composable(Routes.GALLERY) {
                    GalleryScreen(
                        images = galleryImages,
                        videos = playerVideos,
                        favoriteUris = favoriteUris,
                        permissions = permissions,
                        defaultLayout = settings.defaultLayout,
                        defaultSort = settings.defaultSort,
                        gridColumns = settings.gridColumns,
                        contentPadding = innerPadding,
                        initialTab = galleryInitialTab,
                        onRequestPermissions = requestMediaPerms,
                        onOpenSearch = { isVideo ->
                            viewModel.updateSearchCategory(if (isVideo) FileCategory.VIDEO else FileCategory.IMAGE)
                            SlydeNavigator.navigateSingleTop(navController, Routes.SEARCH)
                        },
                        onOpenImage = { item, list ->
                            pendingViewerOpeningKey = item.stableKey
                            pendingViewerOpeningTarget = galleryThumbnailTargets[item.stableKey]
                            skipNextViewerExitAnim = false
                            viewModel.openFileItem(item, list)
                        },
                        onPlayVideo = { item ->
                            pendingViewerOpeningKey = item.stableKey
                            pendingViewerOpeningTarget = galleryThumbnailTargets[item.stableKey]
                            skipNextViewerExitAnim = false
                            viewModel.openFileItem(item, videoContextList = playerVideos)
                        },
                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                        onGridColumnsChange = { viewModel.setGridColumns(it) },
                        onDeleteItems = { viewModel.requestDeletion(it) },
                        onShareItems = { viewModel.shareItems(it) },
                        onLockItems = { viewModel.requestLockMultipleFiles(it) },
                        onShowInfo = {
                            extraInfoMap = emptyMap()
                            viewModel.showFileInfo(it)
                        },
                        onRenameItem = { viewModel.requestRename(it) },
                        focusedImageKey = if (activeViewer == null) lastViewedImageKey else null,
                        hiddenThumbnailKey = hiddenThumbnailKey,
                        onThumbnailTargetPositioned = { key, target -> galleryThumbnailTargets[key] = target },
                        onThumbnailDisposed = { key -> galleryThumbnailTargets.remove(key) },
                        onRegisterEnsureThumbnailVisible = { resolver -> galleryEnsureThumbnailVisible.value = resolver },
                        selectedPhotoSourceCount = photoSourceFolders.count { it.isSelected && !it.permissionRevoked },
                        totalPhotoSourceCount = photoSourceFolders.size,
                        selectedVideoSourceCount = videoSourceFolders.count { it.isSelected && !it.permissionRevoked },
                        totalVideoSourceCount = videoSourceFolders.size,
                        onOpenMediaSources = { kind -> mediaSourcesSheetKind = kind }
                    )
                }

                composable(Routes.IMAGES) {
                    ImagesScreen(
                        images = galleryImages,
                        permissions = permissions,
                        defaultLayout = settings.defaultLayout,
                        defaultSort = settings.defaultSort,
                        contentPadding = innerPadding,
                        onRequestPermissions = requestMediaPerms,
                        onOpenSearch = {
                            viewModel.updateSearchCategory(FileCategory.IMAGE)
                            SlydeNavigator.navigateSingleTop(navController, Routes.SEARCH)
                        },
                        onOpenImage = { item, list ->
                            pendingViewerOpeningKey = item.stableKey
                            pendingViewerOpeningTarget = imagesThumbnailTargets[item.stableKey]
                            skipNextViewerExitAnim = false
                            viewModel.openFileItem(item, list)
                        },
                        onDeleteItems = { viewModel.requestDeletion(it) },
                        onShareItems = { viewModel.shareItems(it) },
                        onLockItems = { viewModel.requestLockMultipleFiles(it) },
                        onShowInfo = {
                            extraInfoMap = emptyMap()
                            viewModel.showFileInfo(it)
                        },
                        onRenameItem = { viewModel.requestRename(it) },
                        focusedImageKey = if (activeViewer == null) lastViewedImageKey else null,
                        hiddenThumbnailKey = hiddenThumbnailKey,
                        onThumbnailTargetPositioned = { key, target -> imagesThumbnailTargets[key] = target },
                        onThumbnailDisposed = { key -> imagesThumbnailTargets.remove(key) },
                        onRegisterEnsureThumbnailVisible = { resolver -> imagesEnsureThumbnailVisible.value = resolver },
                        selectedSourceCount = photoSourceFolders.count { it.isSelected && !it.permissionRevoked },
                        totalSourceCount = photoSourceFolders.size,
                        onOpenMediaSources = { mediaSourcesSheetKind = MediaSourceKind.PHOTO }
                    )
                }

                composable(Routes.VIDEOS) {
                    VideosScreen(
                        videos = playerVideos,
                        permissions = permissions,
                        defaultLayout = settings.defaultLayout,
                        defaultSort = settings.defaultSort,
                        contentPadding = innerPadding,
                        onRequestPermissions = requestMediaPerms,
                        onOpenSearch = {
                            viewModel.updateSearchCategory(FileCategory.VIDEO)
                            SlydeNavigator.navigateSingleTop(navController, Routes.SEARCH)
                        },
                        onPlayVideo = { item ->
                            pendingViewerOpeningKey = item.stableKey
                            pendingViewerOpeningTarget = videosThumbnailTargets[item.stableKey]
                            skipNextViewerExitAnim = false
                            viewModel.openFileItem(item, videoContextList = playerVideos)
                        },
                        onDeleteItems = { viewModel.requestDeletion(it) },
                        onShareItems = { viewModel.shareItems(it) },
                        onLockItems = { viewModel.requestLockMultipleFiles(it) },
                        onShowInfo = {
                            extraInfoMap = emptyMap()
                            viewModel.showFileInfo(it)
                        },
                        onRenameItem = { viewModel.requestRename(it) },
                        selectedSourceCount = videoSourceFolders.count { it.isSelected && !it.permissionRevoked },
                        totalSourceCount = videoSourceFolders.size,
                        onOpenMediaSources = { mediaSourcesSheetKind = MediaSourceKind.VIDEO },
                        hiddenThumbnailKey = hiddenThumbnailKey,
                        onThumbnailTargetPositioned = { key, target -> videosThumbnailTargets[key] = target },
                        onThumbnailDisposed = { key -> videosThumbnailTargets.remove(key) },
                        onRegisterEnsureThumbnailVisible = { resolver -> videosEnsureThumbnailVisible.value = resolver }
                    )
                }

                composable(Routes.FILES) {
                    FilesScreen(
                        browser = browser,
                        roots = remember { viewModel.getQuickAccessRoots() },
                        savedFolders = savedFolders,
                        permissions = permissions,
                        contentPadding = innerPadding,
                        showHiddenFiles = settings.showHiddenFiles,
                        showFileExtensions = settings.showFileExtensions,
                        storageVisibility = settings.storageVisibility,
                        onOpenLocalRoot = { path, title -> viewModel.openLocalDirectory(path, title) },
                        onOpenSafFolder = { uri, title -> viewModel.openSafDirectory(uri, title, isTreeRoot = true) },
                        onRemoveSafFolder = { viewModel.removeSavedFolder(it) },
                        onBreadcrumbClick = { viewModel.navigateBrowserToStackIndex(it) },
                        onNavigateUp = { viewModel.navigateBrowserUp() },
                        onSortChange = { viewModel.setBrowserSort(it) },
                        onPickSafFolder = { safTreeLauncher.launch(null) },
                        onOpenDocumentPicker = { openDocumentLauncher.launch(arrayOf("*/*")) },
                        onOpenAllFilesAccess = openAllFilesSettings,
                        onCreateFolder = { viewModel.requestCreateFolder() },
                        onOpenSearch = { SlydeNavigator.navigateSingleTop(navController, Routes.SEARCH) },
                        onOpenItem = { item ->
                            val imageList = if (item.category == FileCategory.IMAGE) {
                                browser.items.filter { it.category == FileCategory.IMAGE }
                            } else null
                            val videoList = if (item.category == FileCategory.VIDEO) {
                                browser.items.filter { it.category == FileCategory.VIDEO }
                            } else null
                            viewModel.openFileItem(item, imageList, videoContextList = videoList)
                        },
                        onOpenExternally = { viewModel.openExternally(it) },
                        onShowInfo = {
                            extraInfoMap = emptyMap()
                            viewModel.showFileInfo(it)
                        },
                        onRenameItem = { viewModel.requestRename(it) },
                        onCopyOrMove = { action, items -> viewModel.requestCopyOrMove(action, items) },
                        onShareItems = { viewModel.shareItems(it) },
                        onLockItems = { viewModel.requestLockMultipleFiles(it) },
                        onDeleteItems = { viewModel.requestDeletion(it) },
                        usbDevices = usbDevices,
                        folderSizes = folderSizes,
                        transferState = transferState,
                        liquidGlassEnabled = settings.liquidGlassEnabled,
                        onOpenUsbDevice = { device -> viewModel.openUsbDevice(device) },
                        onGrantUsbPermission = { device -> viewModel.requestUsbHostPermission(device) },
                        onRequestUsbFolderAccess = { device ->
                            pendingUsbDeviceIdForSaf = device.id
                            runCatching {
                                usbSafTreeLauncher.launch(viewModel.createSafTreeIntentForUsb(device))
                            }.onFailure {
                                pendingUsbDeviceIdForSaf = null
                                safTreeLauncher.launch(null)
                            }
                        },
                        onRefreshUsb = { viewModel.refreshUsbDevices() },
                        onInstallPackage = { item -> viewModel.openApkExplorer(item) },
                        onCalculateFolderSize = { item -> viewModel.calculateFolderSize(item) },
                        onCancelTransfer = { viewModel.cancelTransfer() },
                        onRetryTransfer = { viewModel.retryTransfer() },
                        onDismissTransfer = { viewModel.dismissTransfer() }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        permissions = permissions,
                        stats = storageStats,
                        savedFolders = savedFolders,
                        thumbnailCacheBytes = thumbnailCacheBytes,
                        contentPadding = innerPadding,
                        onThemeChange = { viewModel.setThemeMode(it) },
                        onAccentChange = { viewModel.setAccentPreset(it) },
                        onGlassIntensityChange = { viewModel.setGlassIntensity(it) },
                        onLiquidGlassChange = { viewModel.setLiquidGlassEnabled(it) },
                        onGridColumnsChange = { viewModel.setGridColumns(it) },
                        onLayoutChange = { viewModel.setDefaultLayout(it) },
                        onSortChange = { viewModel.setDefaultSort(it) },
                        onHapticChange = { viewModel.setHapticFeedback(it) },
                        onAnimationsChange = { viewModel.setAnimationsEnabled(it) },
                        onAnimationIntensityChange = { viewModel.setAnimationIntensity(it) },
                        onMotionPerformanceModeChange = { viewModel.setMotionPerformanceMode(it) },
                        onLandingTabChange = { viewModel.setDefaultLandingTab(it) },
                        onConfirmExitCleanupChange = { viewModel.setConfirmExitCleanup(it) },
                        onDefaultSwipeCategoryChange = { viewModel.setDefaultSwipeCategory(it) },
                        onDefaultSwipeSortChange = { viewModel.setDefaultSwipeSort(it) },
                        onSwipeSensitivityChange = { viewModel.setSwipeSensitivity(it) },
                        onShowSwipeSizeChange = { viewModel.setShowSwipeFileSize(it) },
                        onShowSwipeMetadataChange = { viewModel.setShowSwipeMetadata(it) },
                        onSkipReviewedChange = { viewModel.setSkipReviewedFiles(it) },
                        onEnableSwipeUndoChange = { viewModel.setEnableSwipeUndo(it) },
                        onOpenSwipeCleaner = { SlydeNavigator.navigateSingleTop(navController, Routes.SWIPE_CLEANER) },
                        onResetSwipeSession = {
                            viewModel.clearSkippedSwipeItems()
                            viewModel.resetSwipeSession(swipeFilter)
                        },
                        onOpenBin = { SlydeNavigator.navigateSingleTop(navController, Routes.BIN) },
                        onConfirmBeforeDeleteChange = { viewModel.setConfirmBeforeDelete(it) },
                        onPreferTrashChange = { viewModel.setPreferTrash(it) },
                        onWarnLargeDeleteChange = { viewModel.setWarnLargeFileDelete(it) },
                        onPermanentWarningChange = { viewModel.setShowPermanentDeleteWarning(it) },
                        onPlaybackSpeedChange = { viewModel.setDefaultPlaybackSpeed(it) },
                        onAutoRotateChange = { viewModel.setAutoRotateVideo(it) },
                        onRememberPositionChange = { viewModel.setRememberPlaybackPosition(it) },
                        onKeepScreenAwakeChange = { viewModel.setKeepScreenAwakeVideo(it) },
                        onPreferSubtitlesChange = { viewModel.setPreferSubtitles(it) },
                        onGestureControlsChange = { viewModel.setVideoGestureControls(it) },
                        onBackgroundAudioChange = { viewModel.setBackgroundAudioPlayback(it) },
                        onVideoBackgroundAudioChange = { viewModel.setVideoBackgroundAudio(it) },
                        onTrackHistoryChange = { viewModel.setTrackPlaybackHistory(it) },
                        onClearPlaybackHistory = { viewModel.clearPlaybackHistory() },
                        onShowHiddenFilesChange = { viewModel.setShowHiddenFiles(it) },
                        onShowFileExtensionsChange = { viewModel.setShowFileExtensions(it) },
                        onConfirmBeforeRenameChange = { viewModel.setConfirmBeforeRename(it) },
                        onHideHiddenFilesChange = { viewModel.setHideHiddenFiles(it) },
                        onHideSystemFoldersChange = { viewModel.setHideSystemFolders(it) },
                        onHideAppPrivateDirsChange = { viewModel.setHideAppPrivateDirs(it) },
                        onHideCacheDirsChange = { viewModel.setHideCacheDirs(it) },
                        onShowProtectedLocationsChange = { viewModel.setShowProtectedLocations(it) },
                        onRequestPermissions = requestMediaPerms,
                        onOpenAllFilesAccess = openAllFilesSettings,
                        onOpenAppSettings = openAppSettings,
                        onAddSafFolder = { safTreeLauncher.launch(null) },
                        onRemoveSafFolder = { viewModel.removeSavedFolder(it) },
                        onRefreshIndex = { viewModel.refreshPermissionsAndIndex() },
                        onClearThumbnailCache = { viewModel.clearThumbnailCache() },
                        vaultUnlocked = vaultUnlocked,
                        onVaultAccessMethodChange = { viewModel.setVaultAccessMethod(it) },
                        onOpenVault = { SlydeNavigator.navigateSingleTop(navController, Routes.VAULT) },
                        onOpenVaultSettings = { SlydeNavigator.navigateSingleTop(navController, Routes.VAULT) },
                        notificationsEnabled = notificationPrefs.allNotificationsEnabled,
                        unreadNotificationsCount = unreadNotificationCount,
                        onOpenNotifications = {
                            viewModel.refreshNotificationStatuses()
                            SlydeNavigator.navigateSingleTop(navController, Routes.NOTIFICATION_CENTER)
                        },
                        onOpenNotificationHistory = {
                            viewModel.openNotificationHistoryForCategory(null)
                            SlydeNavigator.navigateSingleTop(navController, Routes.NOTIFICATION_HISTORY)
                        },
                        onOpenDeviceMonitor = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.DEVICE_MONITOR)
                        },
                        onOpenAppManager = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.APP_MANAGER)
                        },
                        onOpenApkEditor = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.APK_EDITOR)
                        },
                        onOpenClipboardManager = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.CLIPBOARD_MANAGER)
                        },
                        onOpenFileConverter = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.FILE_CONVERTER)
                        },
                        onOpenAutomationCenter = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.AUTOMATION_CENTER)
                        },
                        onOpenAbout = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.ABOUT)
                        },
                        onOpenAppUpdates = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.APP_UPDATES)
                        },
                        onShowTutorialAgain = {
                            viewModel.openTutorialManually()
                        }
                    )
                }

                composable(Routes.SEARCH) {
                    SearchScreen(
                        searchState = searchState,
                        results = searchResults,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onQueryChange = { viewModel.updateSearchQuery(it) },
                        onCategoryChange = { viewModel.updateSearchCategory(it) },
                        onSizeChange = { viewModel.updateSearchSize(it) },
                        onDateChange = { viewModel.updateSearchDate(it) },
                        onSortChange = { viewModel.updateSearchSort(it) },
                        onOpenFile = { viewModel.openFileItem(it) },
                        onDeleteFile = { viewModel.requestDeletion(listOf(it)) }
                    )
                }

                composable(Routes.CLEANUP) {
                    CleanupScreen(
                        scanResult = smartScan,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onRescan = { viewModel.runSmartScan() },
                        onOpenTrash = { SlydeNavigator.navigateSingleTop(navController, Routes.TRASH) },
                        onOpenFile = { viewModel.openFileItem(it) },
                        onDeleteSelected = { viewModel.requestDeletion(it) }
                    )
                }

                composable(Routes.TRASH) {
                    TrashScreen(
                        appTrashItems = appTrashItems,
                        mediaTrashItems = mediaTrashItems,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onRestoreAppItem = { viewModel.restoreAppTrashItem(it) },
                        onDeleteAppItemPermanently = { viewModel.permanentlyDeleteAppTrashItem(it) },
                        onEmptyAppTrash = { viewModel.emptyAppTrash() },
                        onRestoreMediaItems = { viewModel.restoreMediaTrashItems(it) },
                        onDeleteMediaItemsPermanently = { viewModel.permanentlyDeleteMediaTrashItems(it) }
                    )
                }

                composable(Routes.SWIPE_CLEANER) {
                    SwipeCleanerScreen(
                        queue = swipeQueue,
                        activeFilter = swipeFilter,
                        keptCount = keepRecords.size,
                        pendingDeleteCount = pendingDeletionRecords.size,
                        pendingDeleteBytes = pendingDeletionRecords.sumOf { it.item.sizeBytes },
                        canUndo = canUndoSwipe,
                        fileSystemRepo = viewModel.repository.fileSystem,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onFilterChange = { viewModel.setSwipeFilter(it) },
                        onSwipeKeep = { viewModel.swipeKeep(it) },
                        onSwipeDelete = { viewModel.swipeDelete(it) },
                        onUndo = { viewModel.undoLastSwipe() },
                        onResetSession = {
                            viewModel.clearSkippedSwipeItems()
                            viewModel.resetSwipeSession(it)
                        },
                        onOpenBin = { SlydeNavigator.navigateSingleTop(navController, Routes.BIN) },
                        onOpenFullPreview = { viewModel.openFileItem(it) },
                        onShowInfo = {
                            extraInfoMap = emptyMap()
                            viewModel.showFileInfo(it)
                        },
                        sortOption = swipeSort,
                        onSortChange = { viewModel.setSwipeSort(it) },
                        isPaused = isSwipePaused,
                        onTogglePause = {
                            if (isSwipePaused) viewModel.resumeSwipeSession() else viewModel.pauseSwipeSession()
                        },
                        onSkip = { viewModel.skipSwipeItem(it) },
                        settings = settings,
                        isRootTab = false,
                        cleanerStats = swipeCleanerStats,
                        filterConfig = swipeFilterConfig,
                        selectedFolders = cleanerFolders,
                        browsedFolder = browsedCleanerFolder,
                        onUpdateFilterConfig = { viewModel.updateSwipeFilterConfig(it) },
                        onClearFilters = { viewModel.clearSwipeFilters() },
                        onChangeScanMode = { viewModel.setCleanerScanMode(it) },
                        onPickCleanerFolder = { initialUri -> cleanerSafTreeLauncher.launch(initialUri) },
                        onToggleCleanerFolderSelected = { viewModel.toggleCleanerFolderSelected(it) },
                        onRemoveCleanerFolder = { viewModel.removeCleanerFolder(it) },
                        onRefreshCleanerFolder = { viewModel.refreshSingleCleanerFolder(it) },
                        onRefreshAllCleanerFolders = { viewModel.refreshCleanerFolders() },
                        onBrowseCleanerFolder = { viewModel.browseCleanerFolder(it) },
                        onDismissBrowsedFolder = { viewModel.dismissBrowsedCleanerFolder() },
                        onLockToVault = { viewModel.requestLockFileFromSwipeCleaner(it) }
                    )
                }

                composable(Routes.ANALYTICS) {
                    StorageAnalyticsScreen(
                        snapshot = analyticsSnapshot,
                        isIndexing = isIndexing,
                        animationsEnabled = settings.animationsEnabled,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onRefresh = { viewModel.refreshPermissionsAndIndex() },
                        onOpenCategory = { cat ->
                            when (cat) {
                                FileCategory.IMAGE -> navigateToTab(BottomNavTab.IMAGES)
                                FileCategory.VIDEO -> navigateToTab(BottomNavTab.VIDEOS)
                                else -> {
                                    viewModel.updateSearchCategory(cat)
                                    SlydeNavigator.navigateSingleTop(navController, Routes.SEARCH)
                                }
                            }
                        },
                        onOpenBin = { SlydeNavigator.navigateSingleTop(navController, Routes.BIN) },
                        onOpenFile = { viewModel.openFileItem(it) },
                        onQueueForDeletion = { viewModel.markItemForPendingDelete(it) }
                    )
                }

                composable(Routes.BIN) {
                    BinScreen(
                        pendingRecords = pendingDeletionRecords,
                        keepRecords = keepRecords,
                        deletedRecords = deletedHistoryRecords,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onOpenFile = { viewModel.openFileItem(it) },
                        onShowInfo = {
                            extraInfoMap = emptyMap()
                            viewModel.showFileInfo(it)
                        },
                        onRestorePendingToKeep = { viewModel.restorePendingToKeep(it) },
                        onRemoveFromPendingQueue = { viewModel.removeFromPendingQueue(it) },
                        onMoveKeepToPending = { viewModel.moveKeepToPending(it) },
                        onUnreviewKeepRecord = { viewModel.unreviewKeepRecord(it) },
                        onEmptyPendingQueue = { viewModel.emptyPendingQueue() },
                        onPermanentlyDeleteItems = { viewModel.permanentlyDeleteBinItems(it) },
                        onClearDeletedHistory = { viewModel.clearDeletedHistory() },
                        deletionProgress = binDeletionProgress,
                        deletionResult = binDeletionResult,
                        onRetryFailedDeletions = { viewModel.retryFailedBinDeletions() },
                        onDismissDeletionResult = { viewModel.dismissBinDeletionResult() },
                        onUninstallAppPackage = { viewModel.uninstallAppPackage(it) }
                    )
                }

                composable(Routes.VAULT) {
                    PrivateVaultScreen(
                        isUnlocked = vaultUnlocked,
                        settings = vaultSettings,
                        entries = vaultEntries,
                        securityStatus = vaultSecurityStatus,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onUnlockVault = { viewModel.requestUnlockVault() },
                        onUnlockWithRecoveryKey = { viewModel.openRecoveryUnlockDialog() },
                        onLockVaultNow = { viewModel.lockVaultNow() },
                        onOpenVaultSettings = {
                            if (viewModel.canAccessVaultSettings()) {
                                SlydeNavigator.navigateSingleTop(navController, Routes.VAULT_SETTINGS)
                            }
                        },
                        onOpenEntry = { viewModel.openVaultEntryInViewer(it) },
                        onRequestRestore = { viewModel.requestRestoreVaultEntries(it) },
                        onRemoveOriginalCopy = { viewModel.removeOriginalCopyForVaultEntry(it) },
                        onDeleteEntriesPermanently = { viewModel.permanentlyDeleteVaultEntries(it) },
                        loadThumbnailBytes = { viewModel.loadVaultThumbnailBytes(it) }
                    )
                }

                composable(Routes.VAULT_SETTINGS) {
                    val redirectToLockedVault: () -> Unit = {
                        navController.navigate(Routes.VAULT) {
                            popUpTo(Routes.VAULT_SETTINGS) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                    LaunchedEffect(vaultUnlocked) {
                        if (!vaultUnlocked || !viewModel.canAccessVaultSettings()) {
                            redirectToLockedVault()
                        }
                    }
                    if (vaultUnlocked) {
                        VaultSettingsScreen(
                            settings = vaultSettings,
                            securityStatus = vaultSecurityStatus,
                            isUnlocked = true,
                            onUnauthorized = redirectToLockedVault,
                            onBack = { SlydeNavigator.navigateBackSafely(navController) },
                            onVaultEnabledChange = { viewModel.setVaultEnabled(it) },
                            onPreferredAuthMethodChange = { viewModel.setVaultPreferredAuthMethod(it) },
                            onConfigureCustomPin = { viewModel.requestConfigureVaultPasscode(isPin = true) },
                            onConfigureCustomPassword = { viewModel.requestConfigureVaultPasscode(isPin = false) },
                            onRequireAuthEveryTimeChange = { viewModel.setVaultRequireAuthEveryTime(it) },
                            onAutoLockTimeoutChange = { viewModel.setVaultAutoLockTimeout(it) },
                            onLockOnBackgroundChange = { viewModel.setVaultLockOnBackground(it) },
                            onHideFromRecentsChange = { viewModel.setVaultHideFromRecents(it) },
                            onStrictBiometricBindingChange = { viewModel.setVaultStrictBiometricBinding(it) },
                            onGenerateRecoveryKey = { viewModel.generateVaultRecoveryKey() },
                            onClearTempDecryptedFiles = { viewModel.clearVaultTempFiles() },
                            onResetSecurityConfig = { viewModel.resetVaultSecurityConfig() },
                            onDeleteAllVaultContents = { viewModel.permanentlyDeleteAllVaultContents() }
                        )
                    }
                }

                composable(Routes.NOTIFICATION_CENTER) {
                    NotificationCenterScreen(
                        prefs = notificationPrefs,
                        channelStatuses = notificationChannelStatuses,
                        appNotificationsEnabled = areAppNotificationsEnabled,
                        hasRuntimePermission = viewModel.notificationManager.hasRuntimePostPermission(),
                        unreadCount = unreadNotificationCount,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onMasterToggle = { viewModel.setMasterNotificationsEnabled(it) },
                        onUpdatePrefs = { transform -> viewModel.updateNotificationPrefs(transform) },
                        onRequestPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onOpenSystemAppSettings = {
                            runCatching {
                                context.startActivity(viewModel.notificationManager.buildAppNotificationSettingsIntent())
                            }
                        },
                        onOpenChannelSettings = { channelId ->
                            runCatching {
                                context.startActivity(viewModel.notificationManager.buildChannelSettingsIntent(channelId))
                            }
                        },
                        onOpenHistory = { category ->
                            viewModel.openNotificationHistoryForCategory(category)
                            SlydeNavigator.navigateSingleTop(navController, Routes.NOTIFICATION_HISTORY)
                        }
                    )
                }

                composable(Routes.NOTIFICATION_HISTORY) {
                    NotificationHistoryScreen(
                        history = notificationHistory,
                        selectedCategory = notificationHistoryFilter,
                        sortOrder = notificationHistorySort,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onSelectCategory = { viewModel.setNotificationHistoryFilter(it) },
                        onToggleSort = {
                            val next = if (notificationHistorySort == com.example.notifications.NotificationHistorySort.NEWEST) {
                                com.example.notifications.NotificationHistorySort.OLDEST
                            } else {
                                com.example.notifications.NotificationHistorySort.NEWEST
                            }
                            viewModel.setNotificationHistorySort(next)
                        },
                        onOpenItem = { entry ->
                            viewModel.markNotificationRead(entry.id)
                            val route = entry.deepLinkRoute
                            if (!route.isNullOrBlank()) {
                                runCatching {
                                    SlydeNavigator.navigateByRoute(navController, route)
                                }
                            }
                        },
                        onMarkAllRead = { viewModel.markAllNotificationsRead() },
                        onDeleteItem = { viewModel.deleteNotificationHistory(it) },
                        onClearAll = { viewModel.clearNotificationHistory() }
                    )
                }

                composable(Routes.DEVICE_MONITOR) {
                    DeviceMonitorScreen(
                        onBack = { SlydeNavigator.navigateBackSafely(navController) }
                    )
                }

                composable(Routes.APP_MANAGER) {
                    AppManagerScreen(
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onEditApplication = { workingFile -> viewModel.openRebuiltApkFile(workingFile) }
                    )
                }

                composable(Routes.APK_EDITOR) {
                    ApkEditorWorkspaceScreen(
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onOpenApkFile = { file -> viewModel.openRebuiltApkFile(file) },
                        onPickSafApk = { openDocumentLauncher.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")) }
                    )
                }

                composable(Routes.CLIPBOARD_MANAGER) {
                    ClipboardManagerScreen(
                        onBack = { SlydeNavigator.navigateBackSafely(navController) }
                    )
                }

                composable(Routes.FILE_CONVERTER) {
                    FileConverterScreen(
                        onBack = { SlydeNavigator.navigateBackSafely(navController) }
                    )
                }

                composable(Routes.AUTOMATION_CENTER) {
                    AutomationCenterScreen(
                        onBack = { SlydeNavigator.navigateBackSafely(navController) }
                    )
                }

                composable(Routes.ABOUT) {
                    AboutSlydeScreen(
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        updateState = appUpdateState,
                        onOpenAppUpdates = {
                            SlydeNavigator.navigateSingleTop(navController, Routes.APP_UPDATES)
                        },
                        onShowMessage = { msg -> viewModel.showMessage(msg) }
                    )
                }

                composable(Routes.APP_UPDATES) {
                    val installedIdentity = remember(context) {
                        viewModel.appUpdateManager.getInstalledIdentity()
                    }
                    AppUpdatesScreen(
                        installedIdentity = installedIdentity,
                        updateState = appUpdateState,
                        metadata = appUpdateMetadata,
                        onBack = { SlydeNavigator.navigateBackSafely(navController) },
                        onCheckForUpdates = { viewModel.checkForAppUpdates(manual = true) },
                        onDownloadUpdate = { release -> viewModel.downloadAppUpdate(release) },
                        onCancelDownload = { viewModel.cancelAppUpdateDownload() },
                        onRetryDownload = { viewModel.retryAppUpdateDownload() },
                        onInstallUpdate = { release, apkFile ->
                            viewModel.installVerifiedAppUpdate(release, apkFile)
                        },
                        onRequestInstallPermission = {
                            runCatching {
                                unknownSourcesLauncher.launch(viewModel.createAppUpdateUnknownSourcesIntent())
                            }.onFailure {
                                viewModel.showMessage("Unable to open Install Unknown Apps settings.")
                            }
                        },
                        onShowMessage = { msg -> viewModel.showMessage(msg) }
                    )
                }
            }
        }

        // Full-Screen Active Viewer / Player / Previewer Overlay
        val viewerMotion = LocalSlydeMotion.current
        AnimatedContent(
            targetState = activeViewer,
            transitionSpec = {
                val targetHandlesOwnEnter = targetState is ActiveViewer.ImageViewer || targetState is ActiveViewer.VideoPlayer
                val enter = if (!viewerMotion.effectiveAnimationsEnabled || targetHandlesOwnEnter) {
                    EnterTransition.None
                } else {
                    viewerMotion.popupEnterTransition()
                }
                val exit = if (!viewerMotion.effectiveAnimationsEnabled || (targetState == null && skipNextViewerExitAnim)) {
                    ExitTransition.None
                } else {
                    viewerMotion.popupExitTransition()
                }
                enter togetherWith exit
            },
            label = "activeViewer"
        ) { viewer ->
            when (viewer) {
                is ActiveViewer.ImageViewer -> {
                    val initialItemKey = viewer.items.getOrNull(viewer.initialIndex)?.stableKey
                    val openingThumb = if (!viewer.isExternal && initialItemKey != null && initialItemKey == pendingViewerOpeningKey) {
                        pendingViewerOpeningTarget
                    } else null
                    ImageViewerScreen(
                    items = viewer.items,
                    initialIndex = viewer.initialIndex,
                    favoriteUris = favoriteUris,
                    onPickAnotherFile = { openDocumentLauncher.launch(arrayOf("image/*", "*/*")) },
                    onBack = {
                        hiddenThumbnailKey = null
                        skipNextViewerExitAnim = false
                        viewModel.closeViewer()
                    },
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onShare = { viewModel.shareItems(listOf(it)) },
                    onDelete = { viewModel.requestDeletion(listOf(it)) },
                    onRename = { viewModel.requestRename(it) },
                    onInfo = {
                        extraInfoMap = emptyMap()
                        viewModel.showFileInfo(it)
                    },
                    isExternal = viewer.isExternal,
                    onSaveExternal = if (viewer.isExternal) {
                        { item ->
                            pendingExternalSaveItem = item
                            externalSaveSafLauncher.launch(null)
                        }
                    } else null,
                    onAddToVault = if (viewer.isExternal) {
                        { item -> viewModel.requestCopyExternalFileToVault(item) }
                    } else {
                        { item -> viewModel.requestLockFileFromGallery(item) }
                    },
                    onIndexChanged = { idx ->
                        lastViewedImageKey = viewer.items.getOrNull(idx)?.stableKey
                    },
                    onGetThumbnailBounds = { key ->
                        when (currentRoute) {
                            Routes.GALLERY -> galleryThumbnailTargets[key]?.rectInRoot
                            Routes.IMAGES -> imagesThumbnailTargets[key]?.rectInRoot
                            else -> null
                        }
                    },
                    onResolveThumbnailTarget = { key ->
                        val (ensureVisible, targetMap) = when (currentRoute) {
                            Routes.GALLERY -> galleryEnsureThumbnailVisible.value to galleryThumbnailTargets
                            Routes.IMAGES -> imagesEnsureThumbnailVisible.value to imagesThumbnailTargets
                            else -> null to null
                        }
                        if (ensureVisible == null || targetMap == null) {
                            null
                        } else {
                            val existsAndVisible = ensureVisible(key)
                            if (!existsAndVisible) {
                                null
                            } else {
                                targetMap[key] ?: run {
                                    withFrameNanos { }
                                    withFrameNanos { }
                                    targetMap[key]
                                }
                            }
                        }
                    },
                    onHiddenThumbnailKeyChanged = { key -> hiddenThumbnailKey = key },
                    onInteractiveDismiss = {
                        hiddenThumbnailKey = null
                        skipNextViewerExitAnim = true
                        viewModel.closeViewer()
                    },
                    openingTarget = openingThumb,
                    liquidGlassEnabled = settings.liquidGlassEnabled
                )
                }
                is ActiveViewer.VideoPlayer -> {
                    val openingVideoThumb = if (viewer.playbackSource == PlaybackSource.INTERNAL &&
                        viewer.item.stableKey == pendingViewerOpeningKey
                    ) {
                        pendingViewerOpeningTarget
                    } else null
                    VideoPlayerScreen(
                        item = viewer.item,
                        settings = settings,
                        playlistItems = viewer.playlistItems,
                        onSelectItem = { nextVideo ->
                            pendingViewerOpeningKey = null
                            pendingViewerOpeningTarget = null
                            viewModel.openFileItem(
                                item = nextVideo,
                                playbackSource = viewer.playbackSource,
                                videoContextList = viewer.playlistItems
                            )
                        },
                        onPickAnotherFile = { openDocumentLauncher.launch(arrayOf("video/*", "*/*")) },
                        onBack = {
                            hiddenThumbnailKey = null
                            skipNextViewerExitAnim = false
                            viewModel.closeViewer()
                        },
                        onOpenExternal = { viewModel.openExternally(it) },
                        onShowInfo = { item, extras ->
                            extraInfoMap = extras
                            viewModel.showFileInfo(item)
                        },
                        loadSavedPosition = { viewModel.getPlaybackPosition(it) },
                        onSavePosition = { uri, pos, dur -> viewModel.savePlaybackPosition(uri, pos, dur, viewer.item) },
                        playbackSource = viewer.playbackSource,
                        onSaveExternal = if (viewer.playbackSource == PlaybackSource.EXTERNAL) {
                            {
                                pendingExternalSaveItem = viewer.item
                                externalSaveSafLauncher.launch(null)
                            }
                        } else null,
                        onAddToVault = if (viewer.playbackSource == PlaybackSource.EXTERNAL) {
                            { viewModel.requestCopyExternalFileToVault(viewer.item) }
                        } else null,
                        onShareExternal = if (viewer.playbackSource == PlaybackSource.EXTERNAL) {
                            { viewModel.shareItems(listOf(viewer.item)) }
                        } else null,
                        openingTarget = openingVideoThumb,
                        onResolveThumbnailTarget = { key ->
                            val (ensureVisible, targetMap) = when (currentRoute) {
                                Routes.GALLERY -> galleryEnsureThumbnailVisible.value to galleryThumbnailTargets
                                Routes.VIDEOS -> videosEnsureThumbnailVisible.value to videosThumbnailTargets
                                else -> null to null
                            }
                            if (ensureVisible == null || targetMap == null) {
                                null
                            } else {
                                val existsAndVisible = ensureVisible(key)
                                if (!existsAndVisible) {
                                    null
                                } else {
                                    targetMap[key] ?: run {
                                        withFrameNanos { }
                                        withFrameNanos { }
                                        targetMap[key]
                                    }
                                }
                            }
                        },
                        onHiddenThumbnailKeyChanged = { key -> hiddenThumbnailKey = key },
                        onInteractiveDismiss = {
                            hiddenThumbnailKey = null
                            skipNextViewerExitAnim = true
                            viewModel.closeViewer()
                        }
                    )
                }
                is ActiveViewer.TextPreview -> TextCodePreviewScreen(
                    item = viewer.item,
                    fileSystemRepo = viewModel.repository.fileSystem,
                    initialFontSizeSp = settings.readerFontSizeSp,
                    initialThemeName = settings.readerThemeName,
                    onFontSizeChange = { viewModel.setReaderFontSizeSp(it) },
                    onThemeChange = { viewModel.setReaderThemeName(it) },
                    onBack = { viewModel.closeViewer() },
                    onOpenExternal = { viewModel.openExternally(viewer.item) },
                    onShare = { viewModel.shareItems(listOf(viewer.item)) }
                )
                is ActiveViewer.PdfPreview -> PdfPreviewScreen(
                    item = viewer.item,
                    onBack = { viewModel.closeViewer() },
                    onOpenExternal = { viewModel.openExternally(viewer.item) },
                    onShare = { viewModel.shareItems(listOf(viewer.item)) }
                )
                is ActiveViewer.EpubReader -> EpubReaderScreen(
                    item = viewer.item,
                    initialFontSizeSp = settings.readerFontSizeSp,
                    initialThemeName = settings.readerThemeName,
                    onFontSizeChange = { viewModel.setReaderFontSizeSp(it) },
                    onThemeChange = { viewModel.setReaderThemeName(it) },
                    onBack = { viewModel.closeViewer() },
                    onOpenExternal = { viewModel.openExternally(viewer.item) },
                    onShare = { viewModel.shareItems(listOf(viewer.item)) }
                )
                is ActiveViewer.OfficeViewer -> OfficeDocumentScreen(
                    item = viewer.item,
                    onBack = { viewModel.closeViewer() },
                    onOpenExternal = { viewModel.openExternally(viewer.item) },
                    onShare = { viewModel.shareItems(listOf(viewer.item)) }
                )
                is ActiveViewer.ArchiveViewer -> ArchiveViewerScreen(
                    item = viewer.item,
                    localQuickRoots = remember { viewModel.getQuickAccessRoots() },
                    onBack = { viewModel.closeViewer() },
                    onPreviewEntry = { arch, entryName -> viewModel.previewArchiveEntry(arch, entryName) },
                    onExtractToLocalDir = { arch, destDir, selected -> viewModel.extractArchiveToLocalDir(arch, destDir, selected) },
                    onPickSafDestination = { arch, selected ->
                        viewModel.requestSafArchiveExtraction(arch, selected)
                        archiveSafDestLauncher.launch(null)
                    },
                    onOpenExternal = { viewModel.openExternally(viewer.item) },
                    onShare = { viewModel.shareItems(listOf(viewer.item)) }
                )
                is ActiveViewer.ApkExplorer -> ApkExplorerEditorScreen(
                    item = viewer.item,
                    onBack = { viewModel.closeViewer() },
                    onPreviewEntry = { arch, entryName -> viewModel.previewArchiveEntry(arch, entryName) },
                    onOpenExternal = { viewModel.openExternally(viewer.item) },
                    onShare = { viewModel.shareItems(listOf(viewer.item)) },
                    onShareRebuiltFile = { file ->
                        val rebuilt = viewModel.repository.fileSystem.fileToItem(file)
                        viewModel.shareItems(listOf(rebuilt))
                    },
                    onOpenRebuiltFile = { file -> viewModel.openRebuiltApkFile(file) },
                    installState = packageInstallState,
                    onInstallClick = { viewModel.startPackageInstall() },
                    onNativeInstallClick = { viewModel.launchNativeApkInstall() },
                    onRequestInstallPermission = {
                        runCatching {
                            unknownSourcesLauncher.launch(viewModel.createUnknownSourcesSettingsIntent())
                        }
                    },
                    onRetryInspectPackage = { viewModel.openPackageInstaller(viewer.item) },
                    onOpenInstalledApp = { pkg ->
                        viewModel.launchInstalledApp(pkg.orEmpty())
                    },
                    onOpenAppInfo = { pkg -> viewModel.openAppInfoSettings(pkg) },
                    onUninstallApp = { pkg -> viewModel.launchUninstallApp(pkg) }
                )
                is ActiveViewer.UniversalViewer -> UniversalFileViewerScreen(
                    uri = viewer.item.uri,
                    fileName = viewer.item.name,
                    mimeType = viewer.item.mimeType,
                    fileSizeBytes = viewer.item.sizeBytes,
                    onBack = { viewModel.closeViewer() },
                    onOpenExternal = { viewModel.openExternally(viewer.item) },
                    onShare = { viewModel.shareItems(listOf(viewer.item)) }
                )
                is ActiveViewer.UnsupportedFile -> UnsupportedFormatScreen(
                    item = viewer.item,
                    detected = viewer.detected,
                    onBack = { viewModel.closeViewer() },
                    onOpenExternal = { viewModel.openExternally(viewer.item) },
                    onShare = { viewModel.shareItems(listOf(viewer.item)) },
                    onInspectUniversal = { viewModel.openUniversalViewer(viewer.item) }
                )
                null -> Unit
            }
        }

        // Fullscreen Universal Audio Player Overlay
        var retainedAudioState by remember { mutableStateOf<com.example.data.media.AudioPlayerUiState?>(null) }
        if (audioState.isExpanded && audioState.currentTrack != null) {
            retainedAudioState = audioState
        }
        val audioPlayerVisible = audioState.isExpanded && audioState.currentTrack != null
        AnimatedVisibility(
            visible = audioPlayerVisible,
            enter = if (viewerMotion.effectiveAnimationsEnabled) {
                fadeIn(tween(viewerMotion.scaledDuration(210), easing = SlydeEasing.EmphasizedDecelerate)) +
                    slideInVertically(tween(viewerMotion.scaledDuration(250), easing = SlydeEasing.EmphasizedDecelerate)) { it / 6 }
            } else EnterTransition.None,
            exit = if (viewerMotion.effectiveAnimationsEnabled) {
                fadeOut(tween(viewerMotion.scaledDuration(170), easing = SlydeEasing.EmphasizedAccelerate)) +
                    slideOutVertically(tween(viewerMotion.scaledDuration(200), easing = SlydeEasing.EmphasizedAccelerate)) { it / 6 }
            } else ExitTransition.None
        ) {
            val activeAudioUiState = if (audioPlayerVisible) audioState else retainedAudioState
            if (activeAudioUiState?.currentTrack != null) {
                UniversalAudioPlayerScreen(
                    state = activeAudioUiState,
                    favoriteUris = favoriteUris,
                    playlists = playlists,
                    selectedPlaylistId = selectedPlaylistId,
                    selectedPlaylistTracks = selectedPlaylistTracks,
                    outputDevices = audioOutputDevices,
                    onMinimize = { viewModel.audioPlaybackManager.setExpanded(false) },
                    onStopAndClose = { viewModel.stopAndDismissAudioPlayer() },
                    onTogglePlayPause = { viewModel.audioPlaybackManager.togglePlayPause() },
                    onSeekTo = { viewModel.audioPlaybackManager.seekTo(it) },
                    onSeekBy = { viewModel.audioPlaybackManager.seekBy(it) },
                    onNext = { viewModel.audioPlaybackManager.nextTrack() },
                    onPrevious = { viewModel.audioPlaybackManager.previousTrack() },
                    onSpeedChange = { viewModel.audioPlaybackManager.setSpeed(it) },
                    onCycleRepeat = { viewModel.audioPlaybackManager.cycleRepeatMode() },
                    onToggleShuffle = { viewModel.audioPlaybackManager.toggleShuffle() },
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onShare = { viewModel.shareItems(listOf(it)) },
                    onOpenExternal = { viewModel.openExternally(it) },
                    onPickAnotherFile = { openDocumentLauncher.launch(arrayOf("audio/*", "*/*")) },
                    onJumpToQueueIndex = { viewModel.audioPlaybackManager.jumpToQueueIndex(it) },
                    onRemoveFromQueue = { viewModel.audioPlaybackManager.removeFromQueue(it) },
                    onMoveQueueItem = { from, to -> viewModel.audioPlaybackManager.moveQueueItem(from, to) },
                    onRefreshOutputDevices = { viewModel.refreshAudioOutputDevices() },
                    onSelectOutputDevice = { viewModel.selectAudioOutputDevice(it) },
                    onCreatePlaylist = { name, track -> viewModel.createPlaylistAndOptionallyAdd(name, track) },
                    onSelectPlaylist = { viewModel.selectPlaylist(it) },
                    onPlayPlaylist = { tracks -> viewModel.audioPlaybackManager.playQueue(tracks, 0, expandPlayer = true) },
                    onAddTrackToPlaylist = { pid, track -> viewModel.addTrackToPlaylist(pid, track) },
                    onRemoveTrackFromPlaylist = { pid, uri -> viewModel.removeTrackFromPlaylist(pid, uri) },
                    onDeletePlaylist = { viewModel.deletePlaylist(it) }
                )
            }
        }
    }

    // Deletion Confirmation Dialog
    pendingDeletionPlan?.let { plan ->
        DeletionConfirmDialog(
            initialPlan = plan,
            showPermanentWarning = settings.showPermanentDeleteWarning,
            onDismiss = { viewModel.dismissDeletionDialog() },
            onConfirm = { moveToTrash -> viewModel.confirmDeletion(moveToTrash) }
        )
    }

    // File Info Sheet
    infoSheetItem?.let { item ->
        FileInfoSheet(
            item = item,
            extraMetadata = extraInfoMap,
            onDismiss = {
                extraInfoMap = emptyMap()
                viewModel.dismissFileInfo()
            }
        )
    }

    // Rename Dialog
    renameTarget?.let { target ->
        RenameDialog(
            currentName = target.name,
            onDismiss = { viewModel.dismissRename() },
            onConfirm = { newName -> viewModel.confirmRename(target, newName) }
        )
    }

    // Create Folder Dialog
    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { viewModel.dismissCreateFolder() },
            onConfirm = { viewModel.confirmCreateFolder(it) }
        )
    }

    // Copy / Move Folder Picker Dialog
    pendingCopyMove?.let { (action, _) ->
        FolderPickerDialog(
            action = action,
            roots = remember { viewModel.getQuickAccessRoots() },
            onDismiss = { viewModel.dismissCopyOrMove() },
            onSelectPath = { path -> viewModel.executeCopyOrMove(path) },
            usbDevices = usbDevices,
            onSelectSafDestination = { uri, label -> viewModel.executeCopyOrMoveToSaf(uri, label) },
            onPickOtherSafFolder = { copyMoveSafLauncher.launch(null) }
        )
    }

    // APK / XAPK Package Installer Sheet (fallback only when unified ApkExplorer is not open)
    if (packageInstallState !is PackageInstallState.Idle && activeViewer !is ActiveViewer.ApkExplorer) {
        ApkInstallerSheet(
            state = packageInstallState,
            liquidGlassEnabled = settings.liquidGlassEnabled,
            onInstallClick = { viewModel.startPackageInstall() },
            onNativeInstallClick = { viewModel.launchNativeApkInstall() },
            onInspectApkClick = {
                val st = packageInstallState
                if (st is PackageInstallState.Ready) {
                    val target = st.item
                    viewModel.dismissPackageInstaller()
                    viewModel.openApkExplorer(target)
                }
            },
            onRequestPermissionClick = {
                runCatching {
                    unknownSourcesLauncher.launch(viewModel.createUnknownSourcesSettingsIntent())
                }
            },
            onRetryClick = { viewModel.startPackageInstall() },
            onDismiss = { viewModel.dismissPackageInstaller() }
        )
    }

    // Quick Action Sheet from Home FAB
    if (showQuickActionSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQuickActionSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Quick Actions", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(4.dp))
                QuickSheetRow(Icons.Outlined.Swipe, "Swipe Cleaner", "Swipe right to keep, left to queue for Trash") {
                    showQuickActionSheet = false
                    SlydeNavigator.navigateSingleTop(navController, Routes.SWIPE_CLEANER)
                }
                QuickSheetRow(Icons.Outlined.PieChartOutline, "Storage Insights", "Interactive storage chart & largest files") {
                    showQuickActionSheet = false
                    SlydeNavigator.navigateSingleTop(navController, Routes.ANALYTICS)
                }
                QuickSheetRow(Icons.Outlined.AutoDelete, "Trash", "Review deleted and waiting files") {
                    showQuickActionSheet = false
                    SlydeNavigator.navigateSingleTop(navController, Routes.BIN)
                }
                QuickSheetRow(Icons.Outlined.CleaningServices, "Free up space", "Find large, old & duplicate files") {
                    showQuickActionSheet = false
                    SlydeNavigator.navigateSingleTop(navController, Routes.CLEANUP)
                }
                QuickSheetRow(Icons.Outlined.CreateNewFolder, "Pick a folder", "Allow access to a specific folder") {
                    showQuickActionSheet = false
                    safTreeLauncher.launch(null)
                }
                QuickSheetRow(Icons.Outlined.FileOpen, "Open any file", "Pick a document, zip, or media file") {
                    showQuickActionSheet = false
                    openDocumentLauncher.launch(arrayOf("*/*"))
                }
                QuickSheetRow(Icons.Outlined.Search, "Search files", "Filter by name, type, size & date") {
                    showQuickActionSheet = false
                    SlydeNavigator.navigateSingleTop(navController, Routes.SEARCH)
                }
            }
        }
    }

    // Independent Photo & Video Media Sources Bottom Sheet
    mediaSourcesSheetKind?.let { initialKind ->
        MediaSourcesBottomSheet(
            initialKind = initialKind,
            photoFolders = photoSourceFolders,
            videoFolders = videoSourceFolders,
            isRefreshing = isRefreshingSources,
            onDismiss = { mediaSourcesSheetKind = null },
            onToggleFolder = { kind, folderId -> viewModel.toggleMediaSourceFolder(kind, folderId) },
            onSelectAll = { kind -> viewModel.selectAllMediaSources(kind) },
            onDeselectAll = { kind -> viewModel.deselectAllMediaSources(kind) },
            onReset = { kind -> viewModel.resetMediaSources(kind) },
            onRefresh = { kind -> viewModel.refreshMediaSources(kind) },
            onAddCustomFolder = { kind ->
                pendingMediaSourcePickerKind = kind
                mediaSourceSafLauncher.launch(null)
            },
            onRemoveCustomFolder = { kind, uriStr ->
                viewModel.removeCustomMediaSourceSafFolder(kind, uriStr)
            }
        )
    }

    // Private Vault Auth / Passcode / Recovery / Restore Modals
    vaultPasscodeRequest?.let { req ->
        val (title, subtitle, isPin) = when (req) {
            is VaultPasscodeRequest.UnlockVault -> Triple(
                if (req.isPin) "Unlock with Vault PIN" else "Unlock with Vault Password",
                "Enter your PIN or password to view your private files.",
                req.isPin
            )
            is VaultPasscodeRequest.LockFromCleaner -> Triple(
                if (req.isPin) "Confirm Vault PIN" else "Confirm Vault Password",
                "Unlock to safely move ${req.item.name} into Private Vault.",
                req.isPin
            )
            is VaultPasscodeRequest.LockMultipleFromGallery -> Triple(
                if (req.isPin) "Confirm Vault PIN" else "Confirm Vault Password",
                "Unlock to safely move ${req.items.size} items into Private Vault.",
                req.isPin
            )
            is VaultPasscodeRequest.UnlockSettingsAction -> Triple(
                if (req.isPin) "Verify Vault PIN" else "Verify Vault Password",
                "Confirm it's you to continue.",
                req.isPin
            )
        }
        VaultPasscodeUnlockDialog(
            title = title,
            subtitle = subtitle,
            isPinMode = isPin,
            errorMessage = vaultAuthError,
            hasRecoveryKey = vaultSettings.recoveryKeyConfigured,
            onDismiss = { viewModel.dismissVaultPasscodeRequest() },
            onSubmit = { viewModel.submitVaultPasscode(it) },
            onOpenRecovery = { viewModel.openRecoveryUnlockDialog() }
        )
    }

    bulkVaultLockProgress?.let { progress ->
        BulkVaultLockProgressOverlay(
            total = progress.total,
            completed = progress.completed,
            currentName = progress.currentName,
            failedCount = progress.failedCount
        )
    }

    vaultSetupPasscodeIsPin?.let { isPin ->
        VaultConfigurePasscodeDialog(
            isPinMode = isPin,
            onDismiss = { viewModel.dismissConfigureVaultPasscode() },
            onSave = { viewModel.saveVaultPasscode(isPin, it) }
        )
    }

    generatedRecoveryKey?.let { code ->
        VaultRecoveryKeyGeneratedDialog(
            recoveryCode = code,
            onDone = { viewModel.dismissGeneratedRecoveryKey() }
        )
    }

    if (showVaultRecoveryDialog) {
        VaultRecoverUnlockDialog(
            errorMessage = vaultAuthError,
            onDismiss = { viewModel.dismissRecoveryUnlockDialog() },
            onRecover = { viewModel.submitRecoveryKey(it) }
        )
    }

    pendingShareItems?.let { items ->
        SlydeAlertDialog(
            onDismissRequest = { viewModel.dismissShareDialog() },
            title = { Text(if (items.size == 1) "Share ${items.first().name}" else "Share ${items.size} Files") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.executeShareAsMedia(items) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Share as Media", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Standard sharing for photos and videos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.executeShareAsDocument(items) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Share as Document", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text("Send original quality without compression (ideal for WhatsApp)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.executeCopyFiles(items) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.FileCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Copy File", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Copy file to clipboard", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissShareDialog() }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingVaultRestoreEntries?.let { entries ->
        VaultRestoreDestinationSheet(
            entries = entries,
            localQuickRoots = remember { viewModel.getQuickAccessRoots() },
            onDismiss = { viewModel.dismissRestoreVaultSheet() },
            onRestore = { kind, localDir, moveOut ->
                viewModel.executeRestoreVaultEntries(entries, kind, localDir, moveOut)
            },
            onPickSafFolder = { moveOut ->
                viewModel.prepareSafVaultRestore(entries, moveOut)
                vaultSafRestoreLauncher.launch(null)
            }
        )
    }

    if (isTutorialVisible) {
        FirstTimeTutorialDialog(
            animationsEnabled = settings.animationsEnabled,
            onDismiss = { dontShowAgain ->
                viewModel.dismissTutorial(dontShowAgain)
                if (shouldShowFirstTimeTutorial && currentRoute != Routes.HOME) {
                    SlydeNavigator.navigateToTab(navController, Routes.HOME)
                }
            }
        )
    }
}

@Composable
private fun QuickSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
