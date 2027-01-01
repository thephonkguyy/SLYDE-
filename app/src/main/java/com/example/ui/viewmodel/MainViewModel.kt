package com.example.ui.viewmodel

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.UniversalFilesApp
import com.example.data.local.CleanerFolderEntity
import com.example.data.local.NotificationHistoryEntity
import com.example.data.local.PlaybackPositionEntity
import com.example.data.local.PlaylistEntity
import com.example.data.local.SavedFolderEntity
import com.example.data.local.TrashItemEntity
import com.example.notifications.NotificationCategory
import com.example.notifications.NotificationChannelStatus
import com.example.notifications.NotificationHistorySort
import com.example.notifications.NotificationPolicies
import com.example.notifications.NotificationPreferences
import com.example.notifications.NotificationScheduler
import com.example.notifications.SlydeNotificationManager
import com.example.ui.navigation.Routes
import com.example.data.media.AudioMetadataExtractor
import com.example.data.media.AudioOutputRoute
import com.example.data.media.AudioPlaybackManager
import com.example.data.media.AudioPlayerUiState
import com.example.data.media.SyldeAudioService
import com.example.data.installer.ApkMetadata
import com.example.data.installer.PackageArchiveUtils
import com.example.data.installer.PackageInstallEvents
import com.example.data.installer.PackageInstallManager
import com.example.data.installer.PackageInstallState
import com.example.data.installer.AppUpdateManager
import com.example.data.installer.AppUpdateState
import com.example.data.installer.GithubReleaseInfo
import com.example.data.storage.ArchiveEngine
import com.example.data.storage.DeletionBatchProgress
import com.example.data.storage.DeletionBatchResult
import com.example.data.storage.DeletionStatus
import com.example.data.storage.FileDeletionManager
import com.example.data.storage.FileTransferManager
import com.example.data.storage.MediaSourceFilterEngine
import com.example.data.storage.PendingConsentBatch
import com.example.data.storage.SafFolderScanResult
import com.example.data.storage.StoragePermissionHelper
import com.example.data.storage.StoragePrivacyPolicy
import com.example.data.storage.TransferDestination
import com.example.data.storage.TransferProgressState
import com.example.data.storage.TransferRequest
import com.example.data.storage.TransferStatus
import com.example.data.storage.UsbOtgDevice
import com.example.data.storage.UsbOtgManager
import com.example.model.AccentPreset
import com.example.model.AnimationIntensity
import com.example.model.AppSettings
import com.example.model.BrowserLocation
import com.example.model.CardDensity
import com.example.model.CleanerScanMode
import com.example.model.DateFilter
import com.example.model.DeletionPlan
import com.example.model.DetectedFileType
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.FileTypeDetector
import com.example.model.GlassIntensity
import com.example.model.LandingTab
import com.example.model.MediaSourceFolder
import com.example.model.MediaSourceKind
import com.example.model.MotionPerformanceMode
import com.example.model.MediaSourcePreferences
import com.example.model.PendingFileAction
import com.example.model.PlaybackSource
import com.example.model.SelectedCleanerFolder
import com.example.model.SizeFilter
import com.example.model.SmartScanResult
import com.example.model.SortOption
import com.example.model.StorageAnalyticsSnapshot
import com.example.model.StoragePermissionsState
import com.example.model.StorageStats
import com.example.model.SwipeDateRangeFilter
import com.example.model.SwipeDecisionRecord
import com.example.model.SwipeDecisionType
import com.example.model.SwipeFileTypeFilter
import com.example.model.SwipeFilterCategory
import com.example.model.SwipeFilterConfig
import com.example.model.SwipeFilterEngine
import com.example.model.SwipeSensitivity
import com.example.model.SwipeSizeRangeFilter
import com.example.model.SwipeSortOption
import com.example.model.ThemeMode
import com.example.model.UniversalViewerKind
import com.example.model.ViewLayout
import com.example.model.toRecord
import com.example.vault.KeyInvalidatedException
import com.example.vault.VaultAuthMethod
import com.example.vault.VaultAutoLockTimeout
import com.example.vault.VaultBiometricHelper
import com.example.vault.VaultEntryMetadata
import com.example.vault.VaultLockResult
import com.example.vault.VaultOriginalRemovalState
import com.example.vault.VaultRepository
import com.example.vault.VaultRestoreDestinationKind
import com.example.vault.VaultRestoreResult
import com.example.vault.VaultSecurityStatus
import com.example.vault.VaultSettings
import com.example.receiver.IncomingFileResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Arrays
import java.util.concurrent.TimeUnit

sealed interface UiEvent {
    data class Snackbar(val message: String) : UiEvent
    data class LaunchIntentSender(val pendingIntent: PendingIntent, val description: String) : UiEvent
    data class LaunchSystemVaultAuth(
        val title: String,
        val subtitle: String,
        val method: VaultAuthMethod,
        val allowPasscodeFallback: Boolean
    ) : UiEvent
}

sealed interface VaultPasscodeRequest {
    data class UnlockVault(val isPin: Boolean) : VaultPasscodeRequest
    data class LockFromCleaner(
        val item: FileItem,
        val parentTreeUri: Uri?,
        val isPin: Boolean,
        val copyOnly: Boolean = false
    ) : VaultPasscodeRequest
    data class LockMultipleFromGallery(
        val items: List<FileItem>,
        val isPin: Boolean
    ) : VaultPasscodeRequest
    data class UnlockSettingsAction(val isPin: Boolean, val onAuthed: () -> Unit) : VaultPasscodeRequest
}

data class BulkVaultLockProgress(
    val total: Int,
    val completed: Int,
    val currentName: String,
    val failedCount: Int = 0
)

internal fun summarizeBulkVaultLockOutcome(
    lockedCount: Int,
    duplicateCount: Int,
    originalRemainsCount: Int,
    failedCount: Int,
    firstFailureMessage: String? = null
): String {
    val parts = mutableListOf<String>()
    if (lockedCount > 0) {
        parts += if (lockedCount == 1) "Locked 1 item in Private Vault" else "Locked $lockedCount items in Private Vault"
    }
    if (duplicateCount > 0) {
        parts += "$duplicateCount already in Vault"
    }
    if (originalRemainsCount > 0) {
        parts += "$originalRemainsCount original(s) still remain outside Vault"
    }
    if (failedCount > 0) {
        val failDetail = if (!firstFailureMessage.isNullOrBlank()) " ($firstFailureMessage)" else ""
        parts += "$failedCount failed (originals untouched)$failDetail"
    }
    return if (parts.isEmpty()) "No items were locked." else parts.joinToString(" • ") + "."
}

data class BrowserState(
    val stack: List<BrowserLocation> = emptyList(),
    val items: List<FileItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val sortOption: SortOption = SortOption.NAME_ASC
) {
    val currentLocation: BrowserLocation? get() = stack.lastOrNull()
}

data class SearchState(
    val query: String = "",
    val category: FileCategory? = null,
    val sizeFilter: SizeFilter = SizeFilter.ANY,
    val dateFilter: DateFilter = DateFilter.ANY,
    val sortOption: SortOption = SortOption.DATE_DESC
)

sealed interface ActiveViewer {
    data class ImageViewer(
        val items: List<FileItem>,
        val initialIndex: Int,
        val isExternal: Boolean = false
    ) : ActiveViewer
    data class VideoPlayer(
        val item: FileItem,
        val playlistItems: List<FileItem> = listOf(item),
        val playbackSource: PlaybackSource = PlaybackSource.INTERNAL
    ) : ActiveViewer
    data class TextPreview(val item: FileItem) : ActiveViewer
    data class PdfPreview(val item: FileItem) : ActiveViewer
    data class EpubReader(val item: FileItem) : ActiveViewer
    data class OfficeViewer(val item: FileItem) : ActiveViewer
    data class ArchiveViewer(val item: FileItem) : ActiveViewer
    data class ApkExplorer(val item: FileItem) : ActiveViewer
    data class UniversalViewer(val item: FileItem) : ActiveViewer
    data class UnsupportedFile(val item: FileItem, val detected: DetectedFileType) : ActiveViewer
}

data class SwipeCleanerStats(
    val foundCount: Int = 0,
    val reviewedCount: Int = 0,
    val remainingCount: Int = 0,
    val keptCount: Int = 0,
    val pendingDeleteCount: Int = 0,
    val pendingDeleteBytes: Long = 0L,
    val activeBanner: String = "ALL MEDIA"
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val repository = (application as UniversalFilesApp).repository

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    val settings: StateFlow<AppSettings> = repository.preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val recentFiles: StateFlow<List<FileItem>> = repository.recentFilesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val appTrashItems: StateFlow<List<TrashItemEntity>> = repository.appTrashFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedFolders: StateFlow<List<SavedFolderEntity>> = repository.savedFoldersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteUris: StateFlow<Set<String>> = repository.favoriteUrisFlow
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val playbackHistory: StateFlow<List<PlaybackPositionEntity>> = repository.playbackHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistEntity>> = repository.playlistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    val selectedPlaylistId: StateFlow<Long?> = _selectedPlaylistId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedPlaylistTracks: StateFlow<List<FileItem>> = _selectedPlaylistId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.observePlaylistTracks(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _audioOutputDevices = MutableStateFlow<List<AudioOutputRoute>>(emptyList())
    val audioOutputDevices: StateFlow<List<AudioOutputRoute>> = _audioOutputDevices.asStateFlow()

    private val _pendingArchiveExtractRequest = MutableStateFlow<Pair<FileItem, Set<String>?>?>(null)
    val pendingArchiveExtractRequest: StateFlow<Pair<FileItem, Set<String>?>?> = _pendingArchiveExtractRequest.asStateFlow()

    private val _thumbnailCacheBytes = MutableStateFlow(0L)
    val thumbnailCacheBytes: StateFlow<Long> = _thumbnailCacheBytes.asStateFlow()

    private val _permissions = MutableStateFlow(StoragePermissionHelper.checkPermissions(application))
    val permissions: StateFlow<StoragePermissionsState> = _permissions.asStateFlow()

    private val _isIndexing = MutableStateFlow(false)
    val isIndexing: StateFlow<Boolean> = _isIndexing.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _images = MutableStateFlow<List<FileItem>>(emptyList())
    val images: StateFlow<List<FileItem>> = _images.asStateFlow()

    private val _videos = MutableStateFlow<List<FileItem>>(emptyList())
    val videos: StateFlow<List<FileItem>> = _videos.asStateFlow()

    val mediaSourcePrefs: StateFlow<MediaSourcePreferences> = repository.preferences.mediaSourcePrefsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, MediaSourcePreferences())

    private val _mediaSourceSafScans = MutableStateFlow<Map<String, SafFolderScanResult>>(emptyMap())
    private val _isRefreshingSources = MutableStateFlow(false)
    val isRefreshingSources: StateFlow<Boolean> = _isRefreshingSources.asStateFlow()

    private var mediaObserverDebounceJob: Job? = null
    private var mediaContentObserver: ContentObserver? = null

    val photoSourceFolders: StateFlow<List<MediaSourceFolder>> = combine(
        _images,
        _mediaSourceSafScans,
        mediaSourcePrefs
    ) { imgs, scans, prefs ->
        MediaSourceFilterEngine.buildFoldersForKind(
            kind = MediaSourceKind.PHOTO,
            mediaStoreItems = imgs,
            safScans = scans,
            customSafUris = prefs.customPhotoSafUris,
            excludedIds = prefs.excludedPhotoFolderIds,
            resolveSafDisplayName = { uriStr ->
                repository.safFolderScanner.resolveDisplayNameAndPath(Uri.parse(uriStr))
            }
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val videoSourceFolders: StateFlow<List<MediaSourceFolder>> = combine(
        _videos,
        _mediaSourceSafScans,
        mediaSourcePrefs
    ) { vids, scans, prefs ->
        MediaSourceFilterEngine.buildFoldersForKind(
            kind = MediaSourceKind.VIDEO,
            mediaStoreItems = vids,
            safScans = scans,
            customSafUris = prefs.customVideoSafUris,
            excludedIds = prefs.excludedVideoFolderIds,
            resolveSafDisplayName = { uriStr ->
                repository.safFolderScanner.resolveDisplayNameAndPath(Uri.parse(uriStr))
            }
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val galleryImages: StateFlow<List<FileItem>> = combine(
        _images,
        _mediaSourceSafScans,
        mediaSourcePrefs
    ) { imgs, scans, prefs ->
        MediaSourceFilterEngine.filterAndDeduplicate(
            kind = MediaSourceKind.PHOTO,
            mediaStoreItems = imgs,
            safScans = scans,
            customSafUris = prefs.customPhotoSafUris,
            excludedIds = prefs.excludedPhotoFolderIds
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playerVideos: StateFlow<List<FileItem>> = combine(
        _videos,
        _mediaSourceSafScans,
        mediaSourcePrefs
    ) { vids, scans, prefs ->
        MediaSourceFilterEngine.filterAndDeduplicate(
            kind = MediaSourceKind.VIDEO,
            mediaStoreItems = vids,
            safScans = scans,
            customSafUris = prefs.customVideoSafUris,
            excludedIds = prefs.excludedVideoFolderIds
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _audioFiles = MutableStateFlow<List<FileItem>>(emptyList())
    val audioFiles: StateFlow<List<FileItem>> = _audioFiles.asStateFlow()

    private val _allIndexedFiles = MutableStateFlow<List<FileItem>>(emptyList())
    val allIndexedFiles: StateFlow<List<FileItem>> = _allIndexedFiles.asStateFlow()

    private val _mediaTrashItems = MutableStateFlow<List<FileItem>>(emptyList())
    val mediaTrashItems: StateFlow<List<FileItem>> = _mediaTrashItems.asStateFlow()

    private val _smartScan = MutableStateFlow(SmartScanResult())
    val smartScan: StateFlow<SmartScanResult> = _smartScan.asStateFlow()

    private val _browser = MutableStateFlow(BrowserState())
    val browser: StateFlow<BrowserState> = _browser.asStateFlow()

    private val _searchState = MutableStateFlow(SearchState())
    val searchState: StateFlow<SearchState> = _searchState.asStateFlow()

    private val _activeViewer = MutableStateFlow<ActiveViewer?>(null)
    val activeViewer: StateFlow<ActiveViewer?> = _activeViewer.asStateFlow()

    private val _audioSheetItem = MutableStateFlow<FileItem?>(null)
    val audioSheetItem: StateFlow<FileItem?> = _audioSheetItem.asStateFlow()

    val audioPlaybackManager = AudioPlaybackManager(
        context = application,
        onSavePlaybackPosition = { track, pos, dur ->
            val trackUriStr = track.uri.toString()
            if (!_isViewingVaultItem.value && !trackUriStr.contains("sylde_vault_tmp")) {
                viewModelScope.launch {
                    repository.savePlaybackPosition(
                        uriString = trackUriStr,
                        positionMillis = pos,
                        durationMillis = dur,
                        item = track,
                        trackHistory = settings.value.trackPlaybackHistory
                    )
                }
            }
        },
        onLoadSavedPosition = { uriString ->
            if (!_isViewingVaultItem.value && !uriString.contains("sylde_vault_tmp") && settings.value.rememberPlaybackPosition) {
                repository.getPlaybackPosition(uriString)
            } else 0L
        }
    )

    val audioState: StateFlow<AudioPlayerUiState> = audioPlaybackManager.state

    // ---- PRIVATE VAULT STATE ----
    val vaultSettings: StateFlow<VaultSettings> = repository.vault.settings
    val vaultEntries: StateFlow<List<VaultEntryMetadata>> = repository.vault.entries
    val vaultUnlocked: StateFlow<Boolean> = repository.vault.isUnlocked
    val vaultSecurityStatus: StateFlow<VaultSecurityStatus> = repository.vault.securityStatus

    private val _isViewingVaultItem = MutableStateFlow(false)
    val isViewingVaultItem: StateFlow<Boolean> = _isViewingVaultItem.asStateFlow()

    // ---- SMART NOTIFICATION ECOSYSTEM STATE ----
    private val appRef: UniversalFilesApp = application as UniversalFilesApp
    val notificationManager: SlydeNotificationManager = appRef.notificationManager

    // ---- APK / XAPK INSTALLER, USB OTG & STREAMING TRANSFER STATE ----
    val packageInstallManager = PackageInstallManager(application)
    val usbOtgManager = UsbOtgManager(application)
    val fileTransferManager = FileTransferManager(application, notificationManager)

    val packageInstallState: StateFlow<PackageInstallState> = packageInstallManager.state
    val usbDevices: StateFlow<List<UsbOtgDevice>> = usbOtgManager.devices
    val transferState: StateFlow<TransferProgressState> = fileTransferManager.state
    val appUpdateManager = AppUpdateManager(application)
    val appUpdateState: StateFlow<AppUpdateState> = appUpdateManager.state
    val appUpdateMetadata: StateFlow<com.example.data.installer.UpdateCheckMetadata> = appUpdateManager.metadata

    private val _folderSizes = MutableStateFlow<Map<String, Long>>(emptyMap())
    val folderSizes: StateFlow<Map<String, Long>> = _folderSizes.asStateFlow()

    val notificationPrefs: StateFlow<NotificationPreferences> =
        appRef.notificationPreferences.preferencesFlow
            .stateIn(viewModelScope, SharingStarted.Eagerly, NotificationPreferences())

    val hasPromptedNotificationPermission: StateFlow<Boolean> =
        appRef.notificationPreferences.hasPromptedPermissionFlow
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val notificationHistory: StateFlow<List<NotificationHistoryEntity>> =
        repository.notificationHistoryFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadNotificationCount: StateFlow<Int> =
        repository.unreadNotificationsCountFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _notificationChannelStatuses = MutableStateFlow<List<NotificationChannelStatus>>(
        runCatching { notificationManager.getChannelStatuses() }.getOrDefault(emptyList())
    )
    val notificationChannelStatuses: StateFlow<List<NotificationChannelStatus>> =
        _notificationChannelStatuses.asStateFlow()

    private val _areAppNotificationsEnabled = MutableStateFlow(
        runCatching { notificationManager.areAppNotificationsEnabled() }.getOrDefault(true)
    )
    val areAppNotificationsEnabled: StateFlow<Boolean> = _areAppNotificationsEnabled.asStateFlow()

    private val _pendingNotificationRoute = MutableStateFlow<String?>(null)
    val pendingNotificationRoute: StateFlow<String?> = _pendingNotificationRoute.asStateFlow()

    private val _notificationHistoryFilter = MutableStateFlow<NotificationCategory?>(null)
    val notificationHistoryFilter: StateFlow<NotificationCategory?> = _notificationHistoryFilter.asStateFlow()

    private val _notificationHistorySort = MutableStateFlow(NotificationHistorySort.NEWEST)
    val notificationHistorySort: StateFlow<NotificationHistorySort> = _notificationHistorySort.asStateFlow()

    private val _vaultPasscodeRequest = MutableStateFlow<VaultPasscodeRequest?>(null)
    val vaultPasscodeRequest: StateFlow<VaultPasscodeRequest?> = _vaultPasscodeRequest.asStateFlow()

    private val _vaultSetupPasscodeIsPin = MutableStateFlow<Boolean?>(null)
    val vaultSetupPasscodeIsPin: StateFlow<Boolean?> = _vaultSetupPasscodeIsPin.asStateFlow()

    private val _vaultAuthError = MutableStateFlow<String?>(null)
    val vaultAuthError: StateFlow<String?> = _vaultAuthError.asStateFlow()

    private val _showVaultRecoveryDialog = MutableStateFlow(false)
    val showVaultRecoveryDialog: StateFlow<Boolean> = _showVaultRecoveryDialog.asStateFlow()

    private val _generatedRecoveryKey = MutableStateFlow<String?>(null)
    val generatedRecoveryKey: StateFlow<String?> = _generatedRecoveryKey.asStateFlow()

    private val _pendingVaultRestoreEntries = MutableStateFlow<List<VaultEntryMetadata>?>(null)
    val pendingVaultRestoreEntries: StateFlow<List<VaultEntryMetadata>?> = _pendingVaultRestoreEntries.asStateFlow()

    private val _bulkVaultLockProgress = MutableStateFlow<BulkVaultLockProgress?>(null)
    val bulkVaultLockProgress: StateFlow<BulkVaultLockProgress?> = _bulkVaultLockProgress.asStateFlow()

    private var activeVaultTempFile: File? = null
    private var pendingSystemVaultAction: (() -> Unit)? = null
    private var pendingVaultMediaStoreDeleteEntryId: String? = null
    private var pendingVaultMediaStoreDeleteEntryIds: List<String> = emptyList()
    private var pendingVaultSafRestore: Pair<List<VaultEntryMetadata>, Boolean>? = null

    private val _pendingDeletionPlan = MutableStateFlow<DeletionPlan?>(null)
    val pendingDeletionPlan: StateFlow<DeletionPlan?> = _pendingDeletionPlan.asStateFlow()

    private val _infoSheetItem = MutableStateFlow<FileItem?>(null)
    val infoSheetItem: StateFlow<FileItem?> = _infoSheetItem.asStateFlow()

    private val _renameTarget = MutableStateFlow<FileItem?>(null)
    val renameTarget: StateFlow<FileItem?> = _renameTarget.asStateFlow()

    private val _pendingCopyMove = MutableStateFlow<Pair<PendingFileAction, List<FileItem>>?>(null)
    val pendingCopyMove: StateFlow<Pair<PendingFileAction, List<FileItem>>?> = _pendingCopyMove.asStateFlow()

    private val _pendingShareItems = MutableStateFlow<List<FileItem>?>(null)
    val pendingShareItems: StateFlow<List<FileItem>?> = _pendingShareItems.asStateFlow()

    private val _showCreateFolderDialog = MutableStateFlow(false)
    val showCreateFolderDialog: StateFlow<Boolean> = _showCreateFolderDialog.asStateFlow()

    private val _showManualTutorial = MutableStateFlow(false)
    val showManualTutorial: StateFlow<Boolean> = _showManualTutorial.asStateFlow()

    private val _swipeFilter = MutableStateFlow(SwipeFilterCategory.ALL)
    val swipeFilter: StateFlow<SwipeFilterCategory> = _swipeFilter.asStateFlow()

    private val _swipeSort = MutableStateFlow(SwipeSortOption.NEWEST)
    val swipeSort: StateFlow<SwipeSortOption> = _swipeSort.asStateFlow()

    private val _swipeFilterConfig = MutableStateFlow(SwipeFilterConfig())
    val swipeFilterConfig: StateFlow<SwipeFilterConfig> = _swipeFilterConfig.asStateFlow()

    private val _isSwipePaused = MutableStateFlow(false)
    val isSwipePaused: StateFlow<Boolean> = _isSwipePaused.asStateFlow()

    private val _skippedSwipeUris = MutableStateFlow<Set<String>>(emptySet())
    private val _optimisticReviewedUris = MutableStateFlow<Set<String>>(emptySet())

    private val cleanerFolderEntities: StateFlow<List<CleanerFolderEntity>> = repository.cleanerFoldersFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _cleanerFolderScans = MutableStateFlow<Map<String, SafFolderScanResult>>(emptyMap())
    private val _scanningFolderUris = MutableStateFlow<Set<String>>(emptySet())
    private val _browsedCleanerFolder = MutableStateFlow<Pair<SelectedCleanerFolder, List<FileItem>>?>(null)
    val browsedCleanerFolder: StateFlow<Pair<SelectedCleanerFolder, List<FileItem>>?> = _browsedCleanerFolder.asStateFlow()

    val cleanerFolders: StateFlow<List<SelectedCleanerFolder>> = combine(
        cleanerFolderEntities,
        _cleanerFolderScans,
        _scanningFolderUris
    ) { entities, scans, scanningSet ->
        entities.map { entity ->
            val scan = scans[entity.uriString]
            val hasPerm = scan?.hasPermission ?: repository.safFolderScanner.hasPersistedReadPermission(Uri.parse(entity.uriString))
            SelectedCleanerFolder(
                uriString = entity.uriString,
                displayName = scan?.displayName ?: entity.displayName,
                displayPath = scan?.displayPath ?: entity.displayPath,
                addedAtMillis = entity.addedAtMillis,
                isSelectedForScan = entity.isSelectedForScan,
                hasPermission = hasPerm,
                permissionRevoked = scan?.permissionRevoked ?: !hasPerm,
                accessibleFileCount = scan?.accessibleFiles?.size ?: entity.lastFileCount,
                totalIndexedBytes = scan?.totalIndexedBytes ?: entity.lastTotalBytes,
                lastScannedAtMillis = scan?.scannedAtMillis ?: entity.lastScannedAtMillis,
                isScanning = entity.uriString in scanningSet
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val selectedCleanerFolderFiles: StateFlow<List<FileItem>> = combine(
        cleanerFolderEntities,
        _cleanerFolderScans
    ) { entities, scans ->
        val enabledUris = entities.filter { it.isSelectedForScan }.map { it.uriString }.toSet()
        val files = ArrayList<FileItem>()
        for (uri in enabledUris) {
            val scan = scans[uri] ?: continue
            if (scan.hasPermission && !scan.permissionRevoked) {
                files.addAll(scan.accessibleFiles)
            }
        }
        SwipeFilterEngine.deduplicateFiles(files)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _lastSwipeUndoStack = MutableStateFlow<List<FileItem>>(emptyList())
    val canUndoSwipe: StateFlow<Boolean> = _lastSwipeUndoStack
        .combine(_swipeFilter) { stack, _ -> stack.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _missingExternalUris = MutableStateFlow<Set<String>>(emptySet())

    /** Tracks active Android MediaStore consent batch and accumulated batch results for Bin deletion. */
    private var activeBinConsentBatch: PendingConsentBatch? = null
    private val remainingBinConsentBatches = ArrayDeque<PendingConsentBatch>()
    private var accumulatedBinBatchResult: DeletionBatchResult? = null
    private var isBinDeletionInProgress: Boolean = false

    private val _binDeletionProgress = MutableStateFlow<DeletionBatchProgress?>(null)
    val binDeletionProgress: StateFlow<DeletionBatchProgress?> = _binDeletionProgress.asStateFlow()

    private val _binDeletionResult = MutableStateFlow<DeletionBatchResult?>(null)
    val binDeletionResult: StateFlow<DeletionBatchResult?> = _binDeletionResult.asStateFlow()

    private val allSwipeEntities = repository.swipeDecisionsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val swipeRecords: StateFlow<List<SwipeDecisionRecord>> = combine(
        allSwipeEntities,
        _missingExternalUris
    ) { entities, missingSet ->
        entities.map { entity ->
            val isMissing = entity.decision != SwipeDecisionType.DELETED.dbValue && entity.uriString in missingSet
            entity.toRecord(isMissingExternally = isMissing)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingDeletionRecords: StateFlow<List<SwipeDecisionRecord>> = swipeRecords
        .combine(_missingExternalUris) { records, _ ->
            records.filter { it.decision == SwipeDecisionType.PENDING_DELETE }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val keepRecords: StateFlow<List<SwipeDecisionRecord>> = swipeRecords
        .combine(_missingExternalUris) { records, _ ->
            records.filter { it.decision == SwipeDecisionType.KEEP }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deletedHistoryRecords: StateFlow<List<SwipeDecisionRecord>> = swipeRecords
        .combine(_missingExternalUris) { records, _ ->
            records.filter { it.decision == SwipeDecisionType.DELETED }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val visibilitySettingsFlow = settings
        .map { it.storageVisibility }
        .distinctUntilChanged()

    private val swipeBehaviorSettingsFlow = settings
        .map { it.skipReviewedFiles to it.storageVisibility }
        .distinctUntilChanged()

    private val combinedUniqueFiles: StateFlow<List<FileItem>> = combine(
        _images,
        _videos,
        _audioFiles,
        _allIndexedFiles,
        visibilitySettingsFlow
    ) { imgs, vids, auds, all, vis ->
        val seen = HashSet<String>(imgs.size + vids.size + auds.size + all.size)
        val pool = ArrayList<FileItem>(imgs.size + vids.size + auds.size + all.size)
        for (list in arrayOf(imgs, vids, auds, all)) {
            for (item in list) {
                if (item.isDirectory || item.isTrashed) continue
                if (!StoragePrivacyPolicy.shouldExposeInBrowsing(item, vis)) continue
                val key = item.path ?: item.uri.toString()
                if (seen.add(key)) pool.add(item)
            }
        }
        pool.sortedByDescending { it.lastModifiedMillis }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyAddedFiles: StateFlow<List<FileItem>> = combinedUniqueFiles
        .map { files -> files.take(15) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val largeVideos: StateFlow<List<FileItem>> = combine(_videos, visibilitySettingsFlow) { vids, vis ->
        vids.filter { StoragePrivacyPolicy.shouldExposeInBrowsing(it, vis) }
            .sortedByDescending { it.sizeBytes }
            .take(12)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val largeImages: StateFlow<List<FileItem>> = combine(_images, visibilitySettingsFlow) { imgs, vis ->
        imgs.filter { StoragePrivacyPolicy.shouldExposeInBrowsing(it, vis) }
            .sortedByDescending { it.sizeBytes }
            .take(12)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val swipeSourcePool: StateFlow<List<FileItem>> = combine(
        combinedUniqueFiles,
        selectedCleanerFolderFiles,
        _swipeFilterConfig
    ) { mediaFiles, folderFiles, config ->
        SwipeFilterEngine.buildSourcePool(
            scanMode = config.scanMode,
            onlySelectedFolders = config.onlySelectedFolders,
            mediaStoreFiles = mediaFiles,
            selectedFolderFiles = folderFiles
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val swipeQueue: StateFlow<List<FileItem>> = combine(
        swipeSourcePool,
        allSwipeEntities,
        combine(_swipeFilterConfig, swipeBehaviorSettingsFlow) { config, behavior ->
            config to behavior
        },
        favoriteUris,
        combine(_skippedSwipeUris, _optimisticReviewedUris) { skipped, optimistic ->
            skipped to optimistic
        }
    ) { pool, decisions, configAndBehavior, favs, (skipped, optimistic) ->
        val (config, behavior) = configAndBehavior
        val (skipReviewed, vis) = behavior
        val effectiveExcludeReviewed = config.excludePreviouslyReviewed && skipReviewed
        val effectiveConfig = if (effectiveExcludeReviewed == config.excludePreviouslyReviewed) {
            config
        } else {
            config.copy(excludePreviouslyReviewed = effectiveExcludeReviewed)
        }
        val reviewedUris = decisions.mapTo(HashSet()) { it.uriString }
        reviewedUris.addAll(optimistic)
        val reviewedPaths = decisions.mapNotNullTo(HashSet()) { it.path }

        val filtered = pool.filter { item ->
            val uriStr = item.uri.toString()
            if (uriStr in optimistic) return@filter false
            SwipeFilterEngine.matchesFilters(
                item = item,
                config = effectiveConfig,
                favoriteUris = favs,
                reviewedUris = reviewedUris,
                reviewedPaths = reviewedPaths,
                skippedUris = skipped,
                visibilitySettings = vis
            )
        }
        SwipeFilterEngine.sortQueue(filtered, effectiveConfig.sortOption)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val swipeCleanerStats: StateFlow<SwipeCleanerStats> = combine(
        swipeSourcePool,
        swipeQueue,
        allSwipeEntities,
        combine(_swipeFilterConfig, visibilitySettingsFlow, favoriteUris, ::Triple),
        cleanerFolders
    ) { pool, queue, decisions, configVisFavs, folders ->
        val (config, vis, favs) = configVisFavs
        val matchingAllInScope = pool.filter { item ->
            SwipeFilterEngine.matchesFilters(
                item = item,
                config = config.copy(excludePreviouslyReviewed = false),
                favoriteUris = favs,
                reviewedUris = emptySet(),
                reviewedPaths = emptySet(),
                skippedUris = emptySet(),
                visibilitySettings = vis
            )
        }
        val keptCount = decisions.count { it.decision == SwipeDecisionType.KEEP.dbValue }
        val pendingList = decisions.filter { it.decision == SwipeDecisionType.PENDING_DELETE.dbValue }
        val selectedFolderNames = folders.filter { it.isSelectedForScan }.map { it.displayName }

        SwipeCleanerStats(
            foundCount = maxOf(matchingAllInScope.size, queue.size),
            reviewedCount = keptCount + pendingList.size,
            remainingCount = queue.size,
            keptCount = keptCount,
            pendingDeleteCount = pendingList.size,
            pendingDeleteBytes = pendingList.sumOf { it.sizeBytes },
            activeBanner = config.buildSummaryBanner(selectedFolderNames)
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SwipeCleanerStats())

    val analyticsSnapshot: StateFlow<StorageAnalyticsSnapshot> = combine(
        _storageStats,
        combinedUniqueFiles,
        pendingDeletionRecords
    ) { stats, uniqueFiles, pending ->
        var imgB = 0L; var imgC = 0
        var vidB = 0L; var vidC = 0
        var audB = 0L; var audC = 0
        var docB = 0L; var docC = 0
        var apkB = 0L; var apkC = 0
        var othB = 0L; var othC = 0

        for (item in uniqueFiles) {
            when (item.category) {
                FileCategory.IMAGE -> { imgB += item.sizeBytes; imgC++ }
                FileCategory.VIDEO -> { vidB += item.sizeBytes; vidC++ }
                FileCategory.AUDIO -> { audB += item.sizeBytes; audC++ }
                FileCategory.DOCUMENT, FileCategory.CODE -> { docB += item.sizeBytes; docC++ }
                FileCategory.APK -> { apkB += item.sizeBytes; apkC++ }
                else -> { othB += item.sizeBytes; othC++ }
            }
        }
        val accessibleTotal = imgB + vidB + audB + docB + apkB + othB
        val systemAndUnindexed = (stats.usedBytes - accessibleTotal).coerceAtLeast(0L)
        StorageAnalyticsSnapshot(
            totalDeviceBytes = stats.totalBytes,
            usedDeviceBytes = stats.usedBytes,
            freeDeviceBytes = stats.freeBytes,
            accessibleTotalBytes = accessibleTotal,
            imagesBytes = imgB,
            imagesCount = imgC,
            videosBytes = vidB,
            videosCount = vidC,
            audioBytes = audB,
            audioCount = audC,
            documentsBytes = docB,
            documentsCount = docC,
            appsBytes = apkB,
            appsCount = apkC,
            otherBytes = othB,
            otherCount = othC,
            systemAndUnindexedBytes = systemAndUnindexed,
            pendingDeletionCount = pending.size,
            pendingDeletionBytes = pending.sumOf { it.item.sizeBytes },
            largestFiles = uniqueFiles.sortedByDescending { it.sizeBytes }.take(25),
            lastRefreshedMillis = System.currentTimeMillis()
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageAnalyticsSnapshot())

    private var indexJob: Job? = null
    private var reconcileJob: Job? = null
    private var scanJob: Job? = null
    private var lastIndexRefreshElapsedMs: Long = 0L

    val searchResults: StateFlow<List<FileItem>> = combine(
        _searchState,
        combinedUniqueFiles
    ) { state, pool ->
        val q = state.query.trim().lowercase()
        val now = System.currentTimeMillis()
        val filtered = pool.filter { item ->
            val matchQuery = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                item.extension.lowercase().contains(q) ||
                item.category.label.lowercase().contains(q)
            val matchCategory = state.category == null || item.category == state.category
            val matchSize = item.sizeBytes >= state.sizeFilter.minBytes
            val matchDate = when (val days = state.dateFilter.maxAgeDays) {
                null -> true
                in 1..Int.MAX_VALUE -> item.lastModifiedMillis > 0L && (now - item.lastModifiedMillis) <= TimeUnit.DAYS.toMillis(days.toLong())
                else -> item.lastModifiedMillis > 0L && (now - item.lastModifiedMillis) > TimeUnit.DAYS.toMillis((-days).toLong())
            }
            matchQuery && matchCategory && matchSize && matchDate
        }
        FileFormatUtils.sortItems(filtered, state.sortOption)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshPermissionsAndIndex()
        refreshCacheSize()
        refreshCleanerFolders()
        refreshVaultCapabilities()
        registerMediaContentObservers()
        usbOtgManager.start()
        viewModelScope.launch {
            PackageInstallEvents.events.collect { event ->
                packageInstallManager.onSessionEvent(event)
            }
        }
        viewModelScope.launch {
            usbOtgManager.lastDisconnectMessage.collect { msg ->
                if (!msg.isNullOrBlank()) {
                    _events.tryEmit(UiEvent.Snackbar(msg))
                    usbOtgManager.clearDisconnectMessage()
                }
            }
        }
        viewModelScope.launch {
            mediaSourcePrefs
                .map { it.customPhotoSafUris + it.customVideoSafUris }
                .distinctUntilChanged()
                .collect { uris ->
                    if (uris.isNotEmpty()) {
                        scanMediaSourceSafUris(uris)
                    }
                }
        }
    }

    private fun registerMediaContentObservers() {
        val app = getApplication<Application>()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                mediaObserverDebounceJob?.cancel()
                mediaObserverDebounceJob = viewModelScope.launch {
                    delay(900L)
                    refreshIndex()
                }
            }
        }
        runCatching {
            app.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            app.contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            mediaContentObserver = observer
        }
    }

    private fun scanMediaSourceSafUris(uris: Set<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isRefreshingSources.value = true
            val visibility = settings.value.storageVisibility
            val results = LinkedHashMap<String, SafFolderScanResult>(_mediaSourceSafScans.value)
            for (uriStr in uris) {
                val res = repository.safFolderScanner.scanFolder(Uri.parse(uriStr), visibility)
                results[uriStr] = res
            }
            _mediaSourceSafScans.value = results.filterKeys { it in uris }
            _isRefreshingSources.value = false
        }
    }

    fun toggleMediaSourceFolder(kind: MediaSourceKind, folderId: String) {
        viewModelScope.launch {
            val prefs = mediaSourcePrefs.value
            val currentExcluded = if (kind == MediaSourceKind.PHOTO) prefs.excludedPhotoFolderIds else prefs.excludedVideoFolderIds
            val nextExcluded = if (folderId in currentExcluded) currentExcluded - folderId else currentExcluded + folderId
            if (kind == MediaSourceKind.PHOTO) {
                repository.preferences.setExcludedPhotoSourceIds(nextExcluded)
            } else {
                repository.preferences.setExcludedVideoSourceIds(nextExcluded)
            }
        }
    }

    fun selectAllMediaSources(kind: MediaSourceKind) {
        viewModelScope.launch {
            if (kind == MediaSourceKind.PHOTO) {
                repository.preferences.setExcludedPhotoSourceIds(emptySet())
            } else {
                repository.preferences.setExcludedVideoSourceIds(emptySet())
            }
        }
    }

    fun deselectAllMediaSources(kind: MediaSourceKind) {
        viewModelScope.launch {
            val folders = if (kind == MediaSourceKind.PHOTO) photoSourceFolders.value else videoSourceFolders.value
            val allIds = folders.map { it.id }.toSet()
            if (kind == MediaSourceKind.PHOTO) {
                repository.preferences.setExcludedPhotoSourceIds(allIds)
            } else {
                repository.preferences.setExcludedVideoSourceIds(allIds)
            }
        }
    }

    fun resetMediaSources(kind: MediaSourceKind) {
        viewModelScope.launch {
            if (kind == MediaSourceKind.PHOTO) {
                repository.preferences.setExcludedPhotoSourceIds(emptySet())
                repository.preferences.setCustomPhotoSafUris(emptySet())
            } else {
                repository.preferences.setExcludedVideoSourceIds(emptySet())
                repository.preferences.setCustomVideoSafUris(emptySet())
            }
            val remaining = if (kind == MediaSourceKind.PHOTO) {
                mediaSourcePrefs.value.customVideoSafUris
            } else {
                mediaSourcePrefs.value.customPhotoSafUris
            }
            _mediaSourceSafScans.value = _mediaSourceSafScans.value.filterKeys { it in remaining }
            _events.tryEmit(UiEvent.Snackbar("Reset ${kind.label.lowercase()} sources to default"))
        }
    }

    fun addCustomMediaSourceSafFolder(kind: MediaSourceKind, treeUri: Uri) {
        val uriStr = treeUri.toString()
        viewModelScope.launch {
            val prefs = mediaSourcePrefs.value
            val folderId = MediaSourceFilterEngine.safFolderId(kind, uriStr)
            if (kind == MediaSourceKind.PHOTO) {
                repository.preferences.setCustomPhotoSafUris(prefs.customPhotoSafUris + uriStr)
                repository.preferences.setExcludedPhotoSourceIds(prefs.excludedPhotoFolderIds - folderId)
            } else {
                repository.preferences.setCustomVideoSafUris(prefs.customVideoSafUris + uriStr)
                repository.preferences.setExcludedVideoSourceIds(prefs.excludedVideoFolderIds - folderId)
            }
            _isRefreshingSources.value = true
            val scan = repository.safFolderScanner.scanFolder(treeUri, settings.value.storageVisibility)
            _mediaSourceSafScans.value = _mediaSourceSafScans.value + (uriStr to scan)
            _isRefreshingSources.value = false
            val targetCat = if (kind == MediaSourceKind.PHOTO) FileCategory.IMAGE else FileCategory.VIDEO
            val count = scan.accessibleFiles.count { !it.isDirectory && it.category == targetCat }
            _events.tryEmit(
                UiEvent.Snackbar(
                    if (scan.permissionRevoked) "Folder permission unavailable for ${scan.displayName}"
                    else "Added ${scan.displayName} ($count ${if (kind == MediaSourceKind.PHOTO) "photos" else "videos"})"
                )
            )
        }
    }

    fun removeCustomMediaSourceSafFolder(kind: MediaSourceKind, uriString: String) {
        viewModelScope.launch {
            val prefs = mediaSourcePrefs.value
            val folderId = MediaSourceFilterEngine.safFolderId(kind, uriString)
            val updatedPhoto = if (kind == MediaSourceKind.PHOTO) prefs.customPhotoSafUris - uriString else prefs.customPhotoSafUris
            val updatedVideo = if (kind == MediaSourceKind.VIDEO) prefs.customVideoSafUris - uriString else prefs.customVideoSafUris
            if (kind == MediaSourceKind.PHOTO) {
                repository.preferences.setCustomPhotoSafUris(updatedPhoto)
                repository.preferences.setExcludedPhotoSourceIds(prefs.excludedPhotoFolderIds - folderId)
            } else {
                repository.preferences.setCustomVideoSafUris(updatedVideo)
                repository.preferences.setExcludedVideoSourceIds(prefs.excludedVideoFolderIds - folderId)
            }
            val stillReferenced = updatedPhoto + updatedVideo
            _mediaSourceSafScans.value = _mediaSourceSafScans.value.filterKeys { it in stillReferenced }
            _events.tryEmit(UiEvent.Snackbar("Custom folder removed"))
        }
    }

    fun refreshMediaSources(kind: MediaSourceKind? = null) {
        viewModelScope.launch {
            _isRefreshingSources.value = true
            refreshPermissionsAndIndex()
            val prefs = mediaSourcePrefs.value
            val uris = when (kind) {
                MediaSourceKind.PHOTO -> prefs.customPhotoSafUris
                MediaSourceKind.VIDEO -> prefs.customVideoSafUris
                null -> prefs.customPhotoSafUris + prefs.customVideoSafUris
            }
            if (uris.isNotEmpty()) {
                val visibility = settings.value.storageVisibility
                val updated = LinkedHashMap<String, SafFolderScanResult>(_mediaSourceSafScans.value)
                for (uriStr in uris) {
                    updated[uriStr] = repository.safFolderScanner.scanFolder(Uri.parse(uriStr), visibility)
                }
                _mediaSourceSafScans.value = updated
            }
            _isRefreshingSources.value = false
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            _thumbnailCacheBytes.value = repository.getThumbnailCacheBytes()
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            val freed = repository.clearThumbnailCache()
            _thumbnailCacheBytes.value = 0L
            _events.tryEmit(UiEvent.Snackbar("Cleared ${FileFormatUtils.formatBytes(freed)} of thumbnail cache"))
        }
    }

    fun toggleFavorite(item: FileItem) {
        viewModelScope.launch {
            val added = repository.toggleFavorite(item.uri.toString())
            _events.tryEmit(UiEvent.Snackbar(if (added) "Added to Favorites" else "Removed from Favorites"))
        }
    }

    fun savePlaybackPosition(uriString: String, positionMillis: Long, durationMillis: Long, item: FileItem? = null) {
        if (_isViewingVaultItem.value || uriString.contains("sylde_vault_tmp")) return
        viewModelScope.launch {
            val matchedItem = item ?: (_videos.value + _audioFiles.value + _allIndexedFiles.value).firstOrNull { it.uri.toString() == uriString }
            repository.savePlaybackPosition(
                uriString = uriString,
                positionMillis = positionMillis,
                durationMillis = durationMillis,
                item = matchedItem,
                trackHistory = settings.value.trackPlaybackHistory
            )
        }
    }

    suspend fun getPlaybackPosition(uriString: String): Long {
        if (!settings.value.rememberPlaybackPosition) return 0L
        return repository.getPlaybackPosition(uriString)
    }

    fun clearPlaybackHistory() {
        viewModelScope.launch {
            repository.clearPlaybackHistory()
            _events.tryEmit(UiEvent.Snackbar("Playback & recent history cleared"))
        }
    }

    override fun onCleared() {
        indexJob?.cancel()
        indexJob = null
        reconcileJob?.cancel()
        reconcileJob = null
        scanJob?.cancel()
        scanJob = null
        mediaObserverDebounceJob?.cancel()
        mediaObserverDebounceJob = null
        mediaContentObserver?.let { obs ->
            runCatching { getApplication<Application>().contentResolver.unregisterContentObserver(obs) }
        }
        mediaContentObserver = null
        usbOtgManager.stop()
        audioPlaybackManager.release()
        super.onCleared()
    }

    fun refreshPermissionsAndIndexIfNeeded(minIntervalMs: Long = 15_000L) {
        val prevPerms = _permissions.value
        val nextPerms = StoragePermissionHelper.checkPermissions(getApplication())
        _permissions.value = nextPerms
        val elapsed = SystemClock.elapsedRealtime() - lastIndexRefreshElapsedMs
        if (nextPerms != prevPerms || lastIndexRefreshElapsedMs == 0L || elapsed >= minIntervalMs) {
            refreshIndex()
        }
    }

    fun refreshPermissionsAndIndex() {
        val permState = StoragePermissionHelper.checkPermissions(getApplication())
        _permissions.value = permState
        refreshIndex()
    }

    fun refreshIndex() {
        lastIndexRefreshElapsedMs = SystemClock.elapsedRealtime()
        indexJob?.cancel()
        indexJob = viewModelScope.launch {
            _isIndexing.value = true
            val permState = StoragePermissionHelper.checkPermissions(getApplication())
            _permissions.value = permState

            val (total, used, free) = repository.mediaStore.getDeviceStorageCapacity()
            val imgs = if (permState.hasMediaImages || permState.hasPartialVisual || permState.hasAllFilesAccess) {
                repository.mediaStore.queryImages()
            } else emptyList()
            val vids = if (permState.hasMediaVideos || permState.hasPartialVisual || permState.hasAllFilesAccess) {
                repository.mediaStore.queryVideos()
            } else emptyList()
            val auds = if (permState.hasMediaAudio || permState.hasAllFilesAccess) {
                repository.mediaStore.queryAudio()
            } else emptyList()
            val allFiles = if (permState.hasAnyMediaAccess) {
                repository.mediaStore.queryAllMediaStoreFiles()
            } else emptyList()
            val trashedMedia = if (permState.hasAnyMediaAccess) {
                repository.mediaStore.queryTrashedMediaItems()
            } else emptyList()

            _images.value = imgs
            _videos.value = vids
            _audioFiles.value = auds
            _allIndexedFiles.value = allFiles
            _mediaTrashItems.value = trashedMedia
            _storageStats.value = repository.mediaStore.computeStorageStats(total, used, free, imgs, vids, auds, allFiles)
            _isIndexing.value = false
            lastIndexRefreshElapsedMs = SystemClock.elapsedRealtime()

            // Reconcile persisted swipe decisions against real device files
            reconcileSwipeDecisions()

            // Reload current browser directory if open
            _browser.value.currentLocation?.let { loadBrowserLocation(it, pushToStack = false) }

            // Evaluate real storage alerts & cleanup suggestions
            runCatching {
                val largeFiles = (vids + allFiles)
                    .distinctBy { it.path ?: it.uri.toString() }
                    .filter { !it.isDirectory && it.sizeBytes >= NotificationPolicies.LARGE_FILE_DISCOVERY_BYTES }
                notificationManager.evaluateStorage(
                    totalBytes = total,
                    freeBytes = free,
                    largeFilesCount = largeFiles.size,
                    largeFilesBytes = largeFiles.sumOf { it.sizeBytes }
                )
                val pendingSwipe = repository.database.swipeDecisionDao().getAllSnapshot()
                    .filter { it.decision == SwipeDecisionType.PENDING_DELETE.dbValue }
                val appTrash = repository.database.trashItemDao().getAll()
                val reviewedUris = repository.database.swipeDecisionDao().getAllSnapshot()
                    .map { it.uriString }.toSet()
                val unfinishedSwipe = (imgs + vids + auds + allFiles)
                    .distinctBy { it.uri.toString() }
                    .count { !it.isDirectory && it.uri.toString() !in reviewedUris }
                notificationManager.evaluateCleanupSuggestions(
                    videos = vids,
                    images = imgs,
                    allFiles = allFiles,
                    pendingTrashCount = pendingSwipe.size + appTrash.size,
                    pendingTrashBytes = pendingSwipe.sumOf { it.sizeBytes } + appTrash.sumOf { it.sizeBytes },
                    unfinishedSwipeCount = unfinishedSwipe
                )
            }
        }
    }

    private fun reconcileSwipeDecisions() {
        reconcileJob?.cancel()
        reconcileJob = viewModelScope.launch {
            val missing = withContext(Dispatchers.IO) {
                val snapshot = repository.database.swipeDecisionDao().getAllSnapshot()
                val missingSet = HashSet<String>()
                for (entity in snapshot) {
                    if (entity.decision == SwipeDecisionType.DELETED.dbValue) continue
                    val exists = repository.verifyItemExists(entity.toRecord().item)
                    if (!exists) missingSet.add(entity.uriString)
                }
                missingSet
            }
            _missingExternalUris.value = missing
        }
    }

    fun runSmartScan() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            _smartScan.update { it.copy(isScanning = true) }
            runCatching {
                notificationManager.notifyBackgroundTaskProgress(
                    title = "Scanning storage…",
                    message = "Analyzing files for cleanup insights."
                )
            }
            val result = try {
                repository.smartScanner.runScan(
                    images = _images.value,
                    videos = _videos.value,
                    allFiles = _allIndexedFiles.value,
                    visibilitySettings = settings.value.storageVisibility
                )
            } catch (e: Exception) {
                _smartScan.update { it.copy(isScanning = false) }
                runCatching {
                    notificationManager.notifyBackgroundTaskResult(
                        title = "Storage scan failed.",
                        message = "SLYDE could not finish scanning device storage.",
                        failed = true
                    )
                }
                return@launch
            }
            _smartScan.value = result
            val foundCount = result.largeFiles.size +
                result.duplicateImages.size +
                result.duplicateVideos.size +
                result.oldFiles.size
            runCatching {
                notificationManager.notifyBackgroundTaskResult(
                    title = "Storage analysis complete.",
                    message = if (foundCount > 0) "$foundCount item group(s) are ready to review." else "No large cleanup items found.",
                    route = Routes.CLEANUP
                )
            }
        }
    }

    fun getQuickAccessRoots(): List<Pair<String, File>> = repository.fileSystem.getQuickAccessRoots()

    fun openLocalDirectory(path: String, title: String? = null) {
        val dir = File(path)
        val location = BrowserLocation(title = title ?: dir.name.ifEmpty { "Internal Storage" }, path = path)
        loadBrowserLocation(location, pushToStack = true)
    }

    fun openSafDirectory(uri: Uri, title: String, isTreeRoot: Boolean = true) {
        val location = BrowserLocation(
            title = title,
            safTreeUri = if (isTreeRoot) uri else _browser.value.currentLocation?.safTreeUri,
            safDocumentUri = uri
        )
        loadBrowserLocation(location, pushToStack = true)
    }

    fun navigateBrowserToStackIndex(index: Int) {
        val stack = _browser.value.stack
        if (index < 0) {
            _browser.update { it.copy(stack = emptyList(), items = emptyList(), error = null) }
            return
        }
        if (index in stack.indices) {
            val truncated = stack.take(index + 1)
            _browser.update { it.copy(stack = truncated) }
            loadBrowserLocation(truncated.last(), pushToStack = false)
        }
    }

    fun navigateBrowserUp(): Boolean {
        val stack = _browser.value.stack
        if (stack.isEmpty()) return false
        return if (stack.size == 1) {
            _browser.update { it.copy(stack = emptyList(), items = emptyList(), error = null) }
            true
        } else {
            val parentStack = stack.dropLast(1)
            _browser.update { it.copy(stack = parentStack) }
            loadBrowserLocation(parentStack.last(), pushToStack = false)
            true
        }
    }

    fun setBrowserSort(sort: SortOption) {
        _browser.update { state ->
            state.copy(
                sortOption = sort,
                items = FileFormatUtils.sortItems(state.items, sort, foldersFirst = true)
            )
        }
    }

    private fun loadBrowserLocation(location: BrowserLocation, pushToStack: Boolean) {
        viewModelScope.launch {
            _browser.update { state ->
                val newStack = if (pushToStack) state.stack + location else state.stack
                state.copy(stack = newStack, isLoading = true, error = null)
            }
            val result = if (location.isSaf && location.safDocumentUri != null) {
                val isRoot = location.safTreeUri == location.safDocumentUri
                repository.fileSystem.listSafDirectory(location.safDocumentUri, isTreeRoot = isRoot)
            } else if (location.path != null) {
                repository.fileSystem.listLocalDirectory(location.path)
            } else {
                Result.failure(IllegalStateException("Invalid location"))
            }
            result.onSuccess { items ->
                _browser.update { state ->
                    state.copy(
                        items = FileFormatUtils.sortItems(items, state.sortOption, foldersFirst = true),
                        isLoading = false,
                        error = null
                    )
                }
            }.onFailure { err ->
                _browser.update { state ->
                    state.copy(
                        items = emptyList(),
                        isLoading = false,
                        error = err.message ?: "Unable to open folder"
                    )
                }
            }
        }
    }

    fun onSafTreePicked(treeUri: Uri) {
        viewModelScope.launch {
            val doc = DocumentFile.fromTreeUri(getApplication(), treeUri)
            val name = doc?.name ?: treeUri.lastPathSegment ?: "Selected Folder"
            repository.saveSafFolder(treeUri, name)
            _events.tryEmit(UiEvent.Snackbar("Added folder: $name"))
            openSafDirectory(treeUri, name, isTreeRoot = true)
        }
    }

    fun removeSavedFolder(uriString: String) {
        viewModelScope.launch {
            repository.removeSafFolder(uriString)
            _events.tryEmit(UiEvent.Snackbar("Folder shortcut removed"))
        }
    }

    fun openFileItem(
        item: FileItem,
        imageContextList: List<FileItem>? = null,
        playbackSource: PlaybackSource = PlaybackSource.INTERNAL,
        videoContextList: List<FileItem>? = null
    ) {
        openFileItemInternal(
            item = item,
            imageContextList = imageContextList,
            recordHistory = true,
            playbackSource = playbackSource,
            videoContextList = videoContextList
        )
    }

    private fun openFileItemInternal(
        item: FileItem,
        imageContextList: List<FileItem>? = null,
        recordHistory: Boolean = true,
        playbackSource: PlaybackSource = PlaybackSource.INTERNAL,
        videoContextList: List<FileItem>? = null
    ) {
        if (item.isDirectory) {
            if (item.source == FileSource.SAF_DOCUMENT) {
                openSafDirectory(item.uri, item.name, isTreeRoot = false)
            } else if (item.path != null) {
                openLocalDirectory(item.path, item.name)
            }
            return
        }

        viewModelScope.launch {
            runCatching {
                val detected = FileTypeDetector.detect(getApplication(), item)
                val resolvedItem = item.copy(
                    mimeType = detected.detectedMimeType,
                    category = if (detected.category != FileCategory.OTHER) detected.category else item.category
                )
                if (recordHistory) {
                    _isViewingVaultItem.value = false
                    runCatching {
                        repository.recordRecentAccess(resolvedItem, trackHistory = settings.value.trackPlaybackHistory)
                    }.onFailure { err ->
                        android.util.Log.w("MainViewModel", "Failed recording recent access", err)
                    }
                }

                if (detected.extensionMismatch) {
                    _events.tryEmit(UiEvent.Snackbar("Detected actual format: ${detected.formatLabel} (.${detected.declaredExtension})"))
                }

                if (PackageArchiveUtils.isInstallablePackage(resolvedItem)) {
                    openApkExplorer(resolvedItem)
                    return@runCatching
                }

                when (detected.viewerKind) {
                    UniversalViewerKind.IMAGE -> {
                        val list = imageContextList ?: findSiblingItems(resolvedItem, FileCategory.IMAGE)
                        val idx = list.indexOfFirst { it.uri == resolvedItem.uri }.coerceAtLeast(0)
                        _activeViewer.value = ActiveViewer.ImageViewer(
                            items = list,
                            initialIndex = idx,
                            isExternal = playbackSource == PlaybackSource.EXTERNAL
                        )
                    }
                    UniversalViewerKind.VIDEO -> {
                        val siblings = videoContextList?.ifEmpty { listOf(resolvedItem) }
                            ?: findSiblingItems(resolvedItem, FileCategory.VIDEO)
                        _activeViewer.value = ActiveViewer.VideoPlayer(resolvedItem, siblings, playbackSource)
                    }
                    UniversalViewerKind.AUDIO -> {
                        val siblings = findSiblingItems(resolvedItem, FileCategory.AUDIO)
                        val idx = siblings.indexOfFirst { it.uri == resolvedItem.uri }.coerceAtLeast(0)
                        refreshAudioOutputDevices()
                        audioPlaybackManager.playQueue(
                            items = siblings,
                            startIndex = idx,
                            expandPlayer = true,
                            resumeIfSaved = settings.value.rememberPlaybackPosition
                        )
                    }
                    UniversalViewerKind.PDF -> {
                        _activeViewer.value = ActiveViewer.PdfPreview(resolvedItem)
                    }
                    UniversalViewerKind.TEXT_CODE -> {
                        _activeViewer.value = ActiveViewer.TextPreview(resolvedItem)
                    }
                    UniversalViewerKind.EPUB -> {
                        _activeViewer.value = ActiveViewer.EpubReader(resolvedItem)
                    }
                    UniversalViewerKind.OFFICE_OOXML -> {
                        _activeViewer.value = ActiveViewer.OfficeViewer(resolvedItem)
                    }
                    UniversalViewerKind.ARCHIVE_BROWSEABLE -> {
                        if (detected.formatLabel == "APK" || detected.formatLabel == "XAPK") {
                            _activeViewer.value = ActiveViewer.ApkExplorer(resolvedItem)
                        } else {
                            _activeViewer.value = ActiveViewer.ArchiveViewer(resolvedItem)
                        }
                    }
                    UniversalViewerKind.ARCHIVE_EXTERNAL_ONLY,
                    UniversalViewerKind.EXTERNAL_FALLBACK,
                    UniversalViewerKind.CORRUPT_OR_EMPTY -> {
                        if (detected.formatLabel in setOf("AXML", "DEX", "ARSC", "ELF")) {
                            _activeViewer.value = ActiveViewer.UniversalViewer(resolvedItem)
                        } else {
                            _activeViewer.value = ActiveViewer.UnsupportedFile(resolvedItem, detected)
                        }
                    }
                }
            }.onFailure { err ->
                android.util.Log.e("MainViewModel", "Failed opening file ${item.name} (${item.uri})", err)
                _events.tryEmit(UiEvent.Snackbar("Unable to open ${item.name}: ${err.message ?: "file unavailable"}"))
            }
        }
    }

    fun openApkExplorer(item: FileItem) {
        _activeViewer.value = ActiveViewer.ApkExplorer(item)
        openPackageInstaller(item)
    }

    fun openRebuiltApkFile(file: File) {
        val rebuiltItem = repository.fileSystem.fileToItem(file)
        openApkExplorer(rebuiltItem)
    }

    fun openUniversalViewer(item: FileItem) {
        _activeViewer.value = ActiveViewer.UniversalViewer(item)
    }

    fun openExternalDocumentUri(uri: Uri) {
        viewModelScope.launch {
            val item = withContext(Dispatchers.IO) {
                buildFileItemFromExternalUri(uri)
            }
            openFileItem(item, listOf(item))
        }
    }

    private suspend fun findSiblingItems(item: FileItem, category: FileCategory): List<FileItem> {
        val browserMatches = _browser.value.items.filter { !it.isDirectory && it.category == category }
        if (browserMatches.any { it.uri == item.uri }) return browserMatches

        val path = item.path
        if (path != null) {
            val localSiblings = withContext(Dispatchers.IO) {
                val parent = File(path).parentFile
                if (parent != null && parent.isDirectory && parent.canRead()) {
                    parent.listFiles()
                        ?.filter { !it.isDirectory }
                        ?.map { repository.fileSystem.fileToItem(it) }
                        ?.filter { it.category == category }
                        ?.sortedBy { it.name.lowercase() }
                        .orEmpty()
                } else emptyList()
            }
            if (localSiblings.any { it.uri == item.uri }) return localSiblings
        }

        val library = when (category) {
            FileCategory.IMAGE -> _images.value
            FileCategory.VIDEO -> _videos.value
            FileCategory.AUDIO -> _audioFiles.value
            else -> emptyList()
        }
        return if (library.any { it.uri == item.uri }) library else listOf(item)
    }

    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(SyldeAudioService.EXTRA_OPEN_AUDIO_PLAYER, false)) {
            audioPlaybackManager.setExpanded(true)
            return
        }
        if (intent.getBooleanExtra(SyldeAudioService.EXTRA_OPEN_VIDEO_PLAYER, false)) {
            audioPlaybackManager.setExpanded(false)
            return
        }
        val uris = IncomingFileResolver.extractIncomingUris(intent)
        if (uris.isEmpty()) return
        val app = getApplication<Application>()
        uris.forEach { uri ->
            IncomingFileResolver.takePersistablePermissionIfOffered(app.contentResolver, uri, intent.flags)
        }
        val activeIdx = intent.getIntExtra(IncomingFileResolver.EXTRA_INCOMING_ACTIVE_INDEX, 0)
            .coerceIn(0, uris.lastIndex)
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                uris.mapIndexed { idx, uri ->
                    buildFileItemFromExternalUri(uri, intent.type).let { built ->
                        val sanitized = IncomingFileResolver.sanitizeUntrustedFileName(built.name, idx)
                        if (sanitized != built.name) built.copy(name = sanitized) else built
                    }
                }
            }
            val targetItem = items.getOrNull(activeIdx) ?: return@launch
            val contextList = if (targetItem.category == FileCategory.IMAGE) {
                items.filter { it.category == FileCategory.IMAGE }.ifEmpty { listOf(targetItem) }
            } else {
                listOf(targetItem)
            }
            val videoList = items.filter { it.category == FileCategory.VIDEO }.ifEmpty { listOf(targetItem) }
            openFileItem(
                item = targetItem,
                imageContextList = contextList,
                playbackSource = PlaybackSource.EXTERNAL,
                videoContextList = videoList
            )
        }
    }

    /**
     * Safely saves a copy of an externally received file to a user-chosen SAF directory
     * without modifying or deleting the original source URI.
     */
    fun saveExternalItemToSafTree(item: FileItem, treeUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = getApplication<Application>()
                    val rootDoc = DocumentFile.fromTreeUri(ctx, treeUri)
                        ?: error("Couldn't access that folder.")
                    if (!rootDoc.canWrite()) error("Write permission missing for selected folder.")
                    val sanitized = IncomingFileResolver.sanitizeUntrustedFileName(item.name, 0)
                    val existingNames = rootDoc.listFiles().mapNotNull { it.name }.toSet()
                    val uniqueName = resolveUniqueSaveName(existingNames, sanitized)
                    val mime = item.mimeType.ifBlank { "application/octet-stream" }
                    val created = rootDoc.createFile(mime, uniqueName)
                        ?: error("Destination folder refused creating $uniqueName")
                    val resolver = ctx.contentResolver
                    try {
                        val inp = resolver.openInputStream(item.uri)
                            ?: error("Shared file is no longer readable.")
                        inp.use { stream ->
                            resolver.openOutputStream(created.uri)?.use { out ->
                                stream.copyTo(out, bufferSize = 64 * 1024)
                            } ?: error("Unable to write to destination folder.")
                        }
                    } catch (e: Exception) {
                        runCatching { DocumentsContract.deleteDocument(resolver, created.uri) }
                        throw e
                    }
                    "${rootDoc.name ?: "Folder"}/$uniqueName"
                }
            }
            result.onSuccess { label ->
                _events.tryEmit(UiEvent.Snackbar("Saved copy to $label"))
            }.onFailure { err ->
                _events.tryEmit(UiEvent.Snackbar(err.message ?: "Failed to save copy to folder"))
            }
        }
    }

    private fun resolveUniqueSaveName(existingNames: Set<String>, desired: String): String {
        if (desired !in existingNames) return desired
        val dot = desired.lastIndexOf('.')
        val base = if (dot > 0) desired.substring(0, dot) else desired
        val ext = if (dot > 0) desired.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = "$base ($counter)$ext"
            if (candidate !in existingNames) return candidate
            counter++
        }
    }

    fun buildFileItemFromExternalUri(uri: Uri, fallbackMime: String? = null): FileItem {
        val resolver = getApplication<Application>().contentResolver
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "shared_file"
        var sizeBytes = 0L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0 && !c.isNull(nIdx)) displayName = c.getString(nIdx)
                    if (sIdx >= 0 && !c.isNull(sIdx)) sizeBytes = c.getLong(sIdx)
                }
            }
        }
        val mime = FileFormatUtils.resolveMimeType(displayName, resolver.getType(uri) ?: fallbackMime)
        val localPath = if (uri.scheme == "file") uri.path else null
        return FileItem(
            id = uri.toString(),
            name = displayName,
            uri = uri,
            path = localPath,
            sizeBytes = sizeBytes,
            lastModifiedMillis = System.currentTimeMillis(),
            mimeType = mime,
            extension = FileFormatUtils.extractExtension(displayName),
            category = FileFormatUtils.categorize(displayName, mime),
            source = if (localPath != null) FileSource.LOCAL_FILE else FileSource.SAF_DOCUMENT
        )
    }

    fun previewArchiveEntry(archiveItem: FileItem, entryName: String) {
        viewModelScope.launch {
            ArchiveEngine.extractSingleEntryToCache(
                context = getApplication(),
                archiveUri = archiveItem.uri,
                archiveName = archiveItem.name,
                entryName = entryName,
                fileSystemRepo = repository.fileSystem
            ).onSuccess { extractedItem ->
                openFileItem(extractedItem, listOf(extractedItem))
            }.onFailure { err ->
                _events.tryEmit(UiEvent.Snackbar(err.message ?: "Unable to preview entry"))
            }
        }
    }

    fun extractArchiveToLocalDir(archiveItem: FileItem, destDir: File, selectedEntries: Set<String>?) {
        viewModelScope.launch {
            ArchiveEngine.extractToLocalDir(
                context = getApplication(),
                archiveUri = archiveItem.uri,
                archiveName = archiveItem.name,
                destDir = destDir,
                selectedEntryNames = selectedEntries
            ).onSuccess { res ->
                val note = if (res.skippedCount > 0) " (${res.skippedCount} unsafe skipped)" else ""
                _events.tryEmit(UiEvent.Snackbar("Extracted ${res.extractedCount} file(s) to ${destDir.name}$note"))
            }.onFailure { err ->
                _events.tryEmit(UiEvent.Snackbar(err.message ?: "Extraction failed"))
            }
        }
    }

    fun requestSafArchiveExtraction(archiveItem: FileItem, selectedEntries: Set<String>?) {
        _pendingArchiveExtractRequest.value = archiveItem to selectedEntries
    }

    fun clearPendingArchiveExtractRequest() {
        _pendingArchiveExtractRequest.value = null
    }

    fun onArchiveSafDestinationPicked(treeUri: Uri) {
        val req = _pendingArchiveExtractRequest.value ?: return
        _pendingArchiveExtractRequest.value = null
        val (archiveItem, selectedEntries) = req
        viewModelScope.launch {
            ArchiveEngine.extractToSafTree(
                context = getApplication(),
                archiveUri = archiveItem.uri,
                archiveName = archiveItem.name,
                treeUri = treeUri,
                selectedEntryNames = selectedEntries
            ).onSuccess { res ->
                _events.tryEmit(UiEvent.Snackbar("Extracted ${res.extractedCount} file(s) to ${res.destinationLabel}"))
            }.onFailure { err ->
                _events.tryEmit(UiEvent.Snackbar(err.message ?: "Couldn't unpack this file."))
            }
        }
    }

    fun refreshAudioOutputDevices() {
        _audioOutputDevices.value = AudioMetadataExtractor.queryOutputDevices(getApplication())
    }

    fun selectAudioOutputDevice(route: AudioOutputRoute?) {
        val ok = audioPlaybackManager.setPreferredAudioDevice(route?.deviceInfo)
        val msg = when {
            route == null -> "Audio routing set to automatic"
            ok -> "Audio output: ${route.name}"
            else -> "Device output routing requires Android 9+"
        }
        _events.tryEmit(UiEvent.Snackbar(msg))
    }

    fun createPlaylistAndOptionallyAdd(name: String, track: FileItem?) {
        viewModelScope.launch {
            val id = repository.createPlaylist(name)
            _selectedPlaylistId.value = id
            if (track != null) repository.addTrackToPlaylist(id, track)
            _events.tryEmit(UiEvent.Snackbar("Created playlist \"$name\""))
        }
    }

    fun selectPlaylist(playlistId: Long) {
        _selectedPlaylistId.value = if (_selectedPlaylistId.value == playlistId) null else playlistId
    }

    fun addTrackToPlaylist(playlistId: Long, item: FileItem) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, item)
            _events.tryEmit(UiEvent.Snackbar("Added ${item.name} to playlist"))
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, uriString: String) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, uriString)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            if (_selectedPlaylistId.value == playlistId) _selectedPlaylistId.value = null
            _events.tryEmit(UiEvent.Snackbar("Playlist deleted"))
        }
    }

    private fun isProtectedVaultTempItem(item: FileItem): Boolean {
        return _isViewingVaultItem.value ||
            item.path?.contains("sylde_vault") == true ||
            item.uri.toString().contains("sylde_vault")
    }

    fun openExternally(item: FileItem) {
        if (isProtectedVaultTempItem(item)) {
            _events.tryEmit(UiEvent.Snackbar("Vault files cannot be opened in external apps. Restore a copy first."))
            return
        }
        val opened = repository.fileSystem.openExternally(item)
        if (!opened) {
            _events.tryEmit(UiEvent.Snackbar("No installed app can open .${item.extension.ifEmpty { "file" }} files"))
        }
    }

    fun shareItems(items: List<FileItem>) {
        if (items.any { isProtectedVaultTempItem(it) }) {
            _events.tryEmit(UiEvent.Snackbar("Encrypted Vault files cannot be shared externally. Restore a copy first."))
            return
        }
        if (items.isNotEmpty()) {
            _pendingShareItems.value = items
        }
    }

    fun executeShareAsMedia(items: List<FileItem>) {
        _pendingShareItems.value = null
        if (!repository.fileSystem.shareItems(items)) {
            _events.tryEmit(UiEvent.Snackbar("Unable to share selected file(s)"))
        }
    }

    fun executeShareAsDocument(items: List<FileItem>) {
        _pendingShareItems.value = null
        if (!repository.fileSystem.shareItemsAsDocument(items)) {
            _events.tryEmit(UiEvent.Snackbar("Unable to share selected file(s) as document"))
        }
    }

    fun executeCopyFiles(items: List<FileItem>) {
        _pendingShareItems.value = null
        if (repository.fileSystem.copyFiles(items)) {
            _events.tryEmit(UiEvent.Snackbar(if (items.size == 1) "File copied to clipboard" else "${items.size} files copied"))
        } else {
            _events.tryEmit(UiEvent.Snackbar("Unable to copy file(s)"))
        }
    }

    fun dismissShareDialog() {
        _pendingShareItems.value = null
    }

    fun closeViewer() {
        val wasApkExplorer = _activeViewer.value is ActiveViewer.ApkExplorer
        _activeViewer.value = null
        if (wasApkExplorer) {
            packageInstallManager.dismiss()
        }
        cleanupActiveVaultPreviewState()
    }

    fun stopAndDismissAudioPlayer() {
        audioPlaybackManager.stopAndDismiss()
        if (_isViewingVaultItem.value) {
            cleanupActiveVaultPreviewState()
        }
    }

    private fun cleanupActiveVaultPreviewState() {
        activeVaultTempFile?.let { runCatching { it.delete() } }
        activeVaultTempFile = null
        _isViewingVaultItem.value = false
        viewModelScope.launch {
            repository.vault.clearTempDecryptedFiles()
        }
    }

    fun dismissAudioSheet() {
        _audioSheetItem.value = null
    }

    fun showFileInfo(item: FileItem) {
        _infoSheetItem.value = item
    }

    fun dismissFileInfo() {
        _infoSheetItem.value = null
    }

    fun requestRename(item: FileItem) {
        _renameTarget.value = item
    }

    fun dismissRename() {
        _renameTarget.value = null
    }

    fun confirmRename(item: FileItem, newName: String) {
        _renameTarget.value = null
        viewModelScope.launch {
            repository.fileSystem.renameItem(item, newName)
                .onSuccess {
                    _events.tryEmit(UiEvent.Snackbar("Renamed to $it"))
                    refreshIndex()
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.Snackbar(err.message ?: "Rename failed"))
                }
        }
    }

    fun requestCreateFolder() {
        _showCreateFolderDialog.value = true
    }

    fun dismissCreateFolder() {
        _showCreateFolderDialog.value = false
    }

    fun confirmCreateFolder(name: String) {
        _showCreateFolderDialog.value = false
        val loc = _browser.value.currentLocation ?: return
        viewModelScope.launch {
            val result = if (loc.isSaf && loc.safDocumentUri != null) {
                repository.fileSystem.createSafFolder(loc.safDocumentUri, name).map { Unit }
            } else if (loc.path != null) {
                repository.fileSystem.createFolder(loc.path, name).map { Unit }
            } else {
                Result.failure(IllegalStateException("Open a folder first"))
            }
            result.onSuccess {
                _events.tryEmit(UiEvent.Snackbar("Created folder \"$name\""))
                loadBrowserLocation(loc, pushToStack = false)
            }.onFailure { err ->
                _events.tryEmit(UiEvent.Snackbar(err.message ?: "Failed to create folder"))
            }
        }
    }

    fun requestCopyOrMove(action: PendingFileAction, items: List<FileItem>) {
        if (items.isEmpty()) return
        _pendingCopyMove.value = action to items
    }

    fun dismissCopyOrMove() {
        _pendingCopyMove.value = null
    }

    fun executeCopyOrMove(targetDirPath: String) {
        val (action, items) = _pendingCopyMove.value ?: return
        _pendingCopyMove.value = null
        val isMove = action == PendingFileAction.MOVE
        val sourceLabel = _browser.value.currentLocation?.title ?: "Phone"
        val destLabel = java.io.File(targetDirPath).name.ifBlank { "Folder" }
        val request = TransferRequest(
            items = items,
            destination = TransferDestination.LocalDirectory(targetDirPath, destLabel),
            move = isMove,
            sourceLabel = sourceLabel
        )
        fileTransferManager.startTransfer(request) { result ->
            val msg = when (result.status) {
                TransferStatus.COMPLETED -> {
                    val verb = if (isMove) "Moved" else "Copied"
                    if (result.failedCount > 0) "$verb ${result.completedCount} item(s), ${result.failedCount} failed."
                    else "$verb ${result.completedCount} item(s) to $destLabel"
                }
                TransferStatus.CANCELLED -> "Transfer cancelled"
                TransferStatus.FAILED -> result.errorMessage ?: "Transfer failed"
                else -> null
            }
            if (msg != null) _events.tryEmit(UiEvent.Snackbar(msg))
            viewModelScope.launch {
                _browser.value.currentLocation?.let { loadBrowserLocation(it, pushToStack = false) }
                refreshIndex()
            }
        }
    }

    fun executeCopyOrMoveToSaf(targetTreeUri: Uri, targetLabel: String) {
        val (action, items) = _pendingCopyMove.value ?: return
        _pendingCopyMove.value = null
        val isMove = action == PendingFileAction.MOVE
        val sourceLabel = _browser.value.currentLocation?.title ?: "Phone"
        val knownFree = usbDevices.value.firstOrNull { it.safTreeUri == targetTreeUri }?.freeBytes?.takeIf { it > 0L }
        val request = TransferRequest(
            items = items,
            destination = TransferDestination.SafDirectory(targetTreeUri, targetLabel),
            move = isMove,
            sourceLabel = sourceLabel
        )
        fileTransferManager.startTransfer(request, knownFreeSpaceBytes = knownFree) { result ->
            val msg = when (result.status) {
                TransferStatus.COMPLETED -> {
                    val verb = if (isMove) "Moved" else "Copied"
                    if (result.failedCount > 0) "$verb ${result.completedCount} item(s), ${result.failedCount} failed."
                    else "$verb ${result.completedCount} item(s) to $targetLabel"
                }
                TransferStatus.CANCELLED -> "Transfer cancelled"
                TransferStatus.FAILED -> result.errorMessage ?: "Transfer failed"
                else -> null
            }
            if (msg != null) _events.tryEmit(UiEvent.Snackbar(msg))
            usbOtgManager.refresh()
            viewModelScope.launch {
                _browser.value.currentLocation?.let { loadBrowserLocation(it, pushToStack = false) }
                refreshIndex()
            }
        }
    }

    fun cancelTransfer() {
        fileTransferManager.cancelTransfer()
    }

    fun retryTransfer() {
        fileTransferManager.retryLastTransfer { result ->
            if (result.status == TransferStatus.COMPLETED) {
                viewModelScope.launch {
                    _browser.value.currentLocation?.let { loadBrowserLocation(it, pushToStack = false) }
                    refreshIndex()
                }
            }
        }
    }

    fun dismissTransfer() {
        fileTransferManager.dismissStatus()
    }

    // ---- APK / XAPK INSTALLER ACTIONS ----
    fun openPackageInstaller(item: FileItem) {
        viewModelScope.launch {
            packageInstallManager.inspectPackage(item)
        }
    }

    fun startPackageInstall() {
        val st = packageInstallManager.state.value
        val (item, metadata) = when (st) {
            is PackageInstallState.Ready -> st.item to st.metadata
            is PackageInstallState.NeedsInstallPermission -> st.item to st.metadata
            is PackageInstallState.Error -> if (st.item != null && st.metadata != null) st.item to st.metadata else return
            else -> return
        }
        viewModelScope.launch {
            packageInstallManager.startInstall(item, metadata)
        }
    }

    fun launchNativeApkInstall() {
        val st = packageInstallManager.state.value
        val (item, metadata) = when (st) {
            is PackageInstallState.Ready -> st.item to st.metadata
            is PackageInstallState.NeedsInstallPermission -> st.item to st.metadata
            is PackageInstallState.Error -> if (st.item != null && st.metadata != null) st.item to st.metadata else return
            else -> return
        }
        val launched = packageInstallManager.launchNativeApkInstallerIntent(item, metadata)
        if (!launched) {
            _events.tryEmit(UiEvent.Snackbar("Could not open Android's package installer."))
        }
    }

    fun launchInstalledApp(packageName: String) {
        packageInstallManager.launchInstalledApp(packageName)
            .onFailure { err ->
                _events.tryEmit(UiEvent.Snackbar(err.message ?: "Unable to open installed app."))
            }
    }

    fun openAppInfoSettings(packageName: String) {
        if (!packageInstallManager.openAppInfoSettings(packageName)) {
            _events.tryEmit(UiEvent.Snackbar("Unable to open Android App Info."))
        }
    }

    fun launchUninstallApp(packageName: String) {
        if (!packageInstallManager.launchUninstallIntent(packageName)) {
            _events.tryEmit(UiEvent.Snackbar("Unable to launch Android uninstall dialog."))
        }
    }

    fun recheckPackageInstallPermission() {
        packageInstallManager.recheckInstallPermission()
    }

    fun createUnknownSourcesSettingsIntent(): Intent =
        packageInstallManager.createUnknownSourcesSettingsIntent()

    fun dismissPackageInstaller() {
        packageInstallManager.dismiss()
    }

    // ---- USB OTG ACTIONS ----
    fun refreshUsbDevices() {
        usbOtgManager.refresh()
    }

    fun requestUsbHostPermission(device: UsbOtgDevice) {
        val requested = usbOtgManager.requestUsbHostPermission(device.id)
        if (!requested) {
            _events.tryEmit(UiEvent.Snackbar("USB device is no longer connected."))
        }
    }

    fun createSafTreeIntentForUsb(device: UsbOtgDevice?): Intent =
        usbOtgManager.createSafTreeIntentForVolume(device)

    fun onUsbSafTreePicked(uri: Uri, targetDeviceId: String? = null) {
        viewModelScope.launch {
            val updated = usbOtgManager.onSafTreeGrantedForDevice(uri, targetDeviceId)
            val matched = updated.firstOrNull { it.safTreeUri == uri }
                ?: if (targetDeviceId != null) updated.firstOrNull { it.id == targetDeviceId } else null
            if (matched != null && matched.canOpen) {
                _events.tryEmit(UiEvent.Snackbar("Connected ${matched.displayName}"))
                openSafDirectory(uri, matched.displayName, isTreeRoot = true)
            } else {
                _events.tryEmit(UiEvent.Snackbar("USB folder access saved."))
            }
        }
    }

    fun openUsbDevice(device: UsbOtgDevice) {
        val uri = device.safTreeUri
        if (uri == null) {
            _events.tryEmit(UiEvent.Snackbar("Grant folder access to browse ${device.displayName}."))
            return
        }
        openSafDirectory(uri, device.displayName, isTreeRoot = true)
    }

    fun calculateFolderSize(item: FileItem) {
        if (!item.isDirectory) return
        viewModelScope.launch {
            usbOtgManager.calculateFolderSize(item)
                .onSuccess { bytes ->
                    _folderSizes.update { current -> current + (item.stableKey to bytes) }
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.Snackbar(err.message ?: "Could not calculate folder size."))
                }
        }
    }

    fun requestDeletion(items: List<FileItem>, forcePermanent: Boolean = false) {
        if (items.isEmpty()) return
        val preferTrash = if (forcePermanent) false else settings.value.preferTrashOverPermanent
        val plan = repository.deletionEngine.buildDeletionPlan(items, preferTrash)
        if (settings.value.confirmBeforeDelete || forcePermanent || !plan.supportsTrashForAll) {
            _pendingDeletionPlan.value = plan
        } else {
            executeDeletionPlan(plan)
        }
    }

    fun dismissDeletionDialog() {
        _pendingDeletionPlan.value = null
    }

    fun confirmDeletion(moveToTrash: Boolean) {
        val current = _pendingDeletionPlan.value ?: return
        _pendingDeletionPlan.value = null
        val updatedPlan = repository.deletionEngine.buildDeletionPlan(current.items, moveToTrash)
        executeDeletionPlan(updatedPlan)
    }

    private fun executeDeletionPlan(plan: DeletionPlan) {
        viewModelScope.launch {
            val result = repository.deletionEngine.executeDeletion(plan)
            if (result.pendingMediaStoreIntent != null) {
                _events.tryEmit(
                    UiEvent.LaunchIntentSender(
                        pendingIntent = result.pendingMediaStoreIntent,
                        description = if (result.pendingMoveToTrash) "Trash approved" else "Deletion approved"
                    )
                )
            } else {
                _events.tryEmit(UiEvent.Snackbar(result.message))
            }
            if (result.deletedCount > 0 || result.trashedCount > 0) {
                refreshIndex()
                if (_smartScan.value.scannedAtMillis > 0L) runSmartScan()
            }
        }
    }

    fun onMediaStoreActionResult(approved: Boolean, description: String) {
        val vaultEntryIds = buildList {
            pendingVaultMediaStoreDeleteEntryId?.let { add(it) }
            addAll(pendingVaultMediaStoreDeleteEntryIds)
        }.distinct()
        pendingVaultMediaStoreDeleteEntryId = null
        pendingVaultMediaStoreDeleteEntryIds = emptyList()
        if (vaultEntryIds.isNotEmpty()) {
            viewModelScope.launch {
                val count = vaultEntryIds.size
                if (approved) {
                    vaultEntryIds.forEach { entryId ->
                        repository.vault.updateOriginalRemovalState(entryId, VaultOriginalRemovalState.REMOVED_VERIFIED)
                    }
                    val msg = if (count == 1) {
                        "Original removed. File is secured in Private Vault."
                    } else {
                        "Originals removed. $count items are secured in Private Vault."
                    }
                    _events.tryEmit(UiEvent.Snackbar(msg))
                    refreshIndex()
                    refreshCleanerFolders()
                } else {
                    vaultEntryIds.forEach { entryId ->
                        repository.vault.updateOriginalRemovalState(entryId, VaultOriginalRemovalState.ORIGINAL_STILL_EXISTS)
                    }
                    val msg = if (count == 1) {
                        "Secured in Private Vault, but the original copy still exists outside the Vault."
                    } else {
                        "Secured $count items in Private Vault, but original copies still exist outside the Vault."
                    }
                    _events.tryEmit(UiEvent.Snackbar(msg))
                }
            }
            return
        }

        val consentBatch = activeBinConsentBatch
        activeBinConsentBatch = null
        if (consentBatch != null) {
            viewModelScope.launch {
                val verifiedOutcomes = repository.fileDeletionManager.verifyConsentBatchResult(consentBatch, approved)
                val deletedUris = verifiedOutcomes
                    .filter { it.status == DeletionStatus.DELETED }
                    .map { it.item.uri.toString() }
                val missingUris = verifiedOutcomes
                    .filter { it.status == DeletionStatus.ALREADY_MISSING }
                    .map { it.item.uri.toString() }

                if (deletedUris.isNotEmpty() || missingUris.isNotEmpty()) {
                    repository.applyVerifiedDeletions(deletedUris, missingUris)
                }

                val previous = accumulatedBinBatchResult ?: DeletionBatchResult(
                    outcomes = emptyList(),
                    totalRequested = consentBatch.items.size
                )
                val nextQueue = remainingBinConsentBatches.toList()
                val merged = FileDeletionManager.mergeConsentOutcomes(
                    previous = previous,
                    batchItems = consentBatch.items,
                    verifiedConsentOutcomes = verifiedOutcomes,
                    remainingBatches = nextQueue
                )
                accumulatedBinBatchResult = merged

                if (remainingBinConsentBatches.isNotEmpty()) {
                    val nextBatch = remainingBinConsentBatches.removeFirst()
                    activeBinConsentBatch = nextBatch
                    _events.tryEmit(
                        UiEvent.LaunchIntentSender(
                            pendingIntent = nextBatch.pendingIntent,
                            description = if (nextBatch.isTrashRequest) "Trash approval" else "Permanent deletion approved"
                        )
                    )
                } else {
                    isBinDeletionInProgress = false
                    _binDeletionProgress.value = null
                    _binDeletionResult.value = merged
                    accumulatedBinBatchResult = null
                    _events.tryEmit(UiEvent.Snackbar(merged.summaryMessage))
                    runCatching {
                        val deletedCount = merged.deletedOutcomes.size
                        val recoveredBytes = merged.deletedOutcomes.sumOf { it.item.sizeBytes }
                        val failedCount = merged.failedOutcomes.size
                        val permNeeded = merged.cancelledOutcomes.size
                        if (deletedCount > 0) {
                            notificationManager.notifyTrashDeletionComplete(deletedCount, recoveredBytes)
                        }
                        if (failedCount > 0) {
                            notificationManager.notifyTrashDeletionFailed(failedCount, permissionNeeded = false)
                        } else if (permNeeded > 0) {
                            notificationManager.notifyTrashDeletionFailed(permNeeded, permissionNeeded = true)
                        }
                    }
                    _activeViewer.value = null
                    refreshIndex()
                    if (_smartScan.value.scannedAtMillis > 0L) runSmartScan()
                }
            }
            return
        }

        if (approved) {
            _events.tryEmit(UiEvent.Snackbar("$description by Android"))
            _activeViewer.value = null
            refreshIndex()
            if (_smartScan.value.scannedAtMillis > 0L) runSmartScan()
        } else {
            _events.tryEmit(UiEvent.Snackbar("Operation cancelled. No files were deleted."))
        }
    }

    // ---- SWIPE CLEANER, FILTERS, FOLDERS & BIN ACTIONS ----

    fun setSwipeFilter(category: SwipeFilterCategory) {
        _swipeFilter.value = category
        _swipeFilterConfig.update { current ->
            when (category) {
                SwipeFilterCategory.ALL -> current.copy(
                    fileTypes = emptySet(),
                    onlyLargeFiles = false,
                    onlyVideos = false
                )
                SwipeFilterCategory.IMAGES -> current.copy(
                    fileTypes = setOf(SwipeFileTypeFilter.IMAGES),
                    onlyLargeFiles = false,
                    onlyVideos = false
                )
                SwipeFilterCategory.VIDEOS -> current.copy(
                    fileTypes = setOf(SwipeFileTypeFilter.VIDEOS),
                    onlyLargeFiles = false,
                    onlyVideos = false
                )
                SwipeFilterCategory.AUDIO -> current.copy(
                    fileTypes = setOf(SwipeFileTypeFilter.AUDIO),
                    onlyLargeFiles = false,
                    onlyVideos = false
                )
                SwipeFilterCategory.DOCUMENTS -> current.copy(
                    fileTypes = setOf(SwipeFileTypeFilter.DOCUMENTS, SwipeFileTypeFilter.PDFS),
                    onlyLargeFiles = false,
                    onlyVideos = false
                )
                SwipeFilterCategory.LARGE_FILES -> current.copy(
                    fileTypes = emptySet(),
                    onlyLargeFiles = true,
                    onlyVideos = false
                )
                SwipeFilterCategory.OTHER -> current.copy(
                    fileTypes = setOf(SwipeFileTypeFilter.ARCHIVES, SwipeFileTypeFilter.APKS, SwipeFileTypeFilter.OTHER),
                    onlyLargeFiles = false,
                    onlyVideos = false
                )
            }
        }
    }

    fun setSwipeSort(sort: SwipeSortOption) {
        _swipeSort.value = sort
        _swipeFilterConfig.update { it.copy(sortOption = sort) }
    }

    fun setCleanerScanMode(mode: CleanerScanMode) {
        _swipeFilterConfig.update {
            it.copy(
                scanMode = mode,
                onlySelectedFolders = if (mode == CleanerScanMode.SELECTED_FOLDERS) true else if (mode == CleanerScanMode.ALL_ACCESSIBLE_MEDIA) false else it.onlySelectedFolders
            )
        }
        viewModelScope.launch { repository.preferences.setDefaultCleanerScanMode(mode) }
    }

    fun updateSwipeFilterConfig(config: SwipeFilterConfig) {
        _swipeFilterConfig.value = config
        _swipeSort.value = config.sortOption
    }

    fun clearSwipeFilters() {
        val current = _swipeFilterConfig.value
        val nextMode = if (current.scanMode == CleanerScanMode.CUSTOM_FILTERS) {
            CleanerScanMode.ALL_ACCESSIBLE_MEDIA
        } else {
            current.scanMode
        }
        _swipeFilter.value = SwipeFilterCategory.ALL
        _swipeFilterConfig.value = SwipeFilterConfig(
            scanMode = nextMode,
            sortOption = current.sortOption,
            excludePreviouslyReviewed = current.excludePreviouslyReviewed
        )
        _events.tryEmit(UiEvent.Snackbar("Filters cleared. Your reviewed decisions are preserved."))
    }

    fun onCleanerSafFolderPicked(treeUri: Uri, switchToSelectedMode: Boolean = false) {
        viewModelScope.launch {
            val uriStr = treeUri.toString()
            _scanningFolderUris.update { it + uriStr }
            val result = repository.safFolderScanner.scanFolder(treeUri, settings.value.storageVisibility)
            _scanningFolderUris.update { it - uriStr }
            _cleanerFolderScans.update { it + (uriStr to result) }
            repository.saveCleanerFolder(
                uri = treeUri,
                displayName = result.displayName,
                displayPath = result.displayPath,
                isSelectedForScan = true,
                fileCount = result.accessibleFiles.size,
                totalBytes = result.totalIndexedBytes,
                scannedAtMillis = result.scannedAtMillis
            )
            if (switchToSelectedMode) {
                setCleanerScanMode(CleanerScanMode.SELECTED_FOLDERS)
            }
            val msg = if (result.permissionRevoked) {
                "Permission missing for ${result.displayName}"
            } else {
                "Added ${result.displayName} (${result.accessibleFiles.size} accessible files)"
            }
            _events.tryEmit(UiEvent.Snackbar(msg))
        }
    }

    fun toggleCleanerFolderSelected(uriString: String) {
        viewModelScope.launch {
            val current = cleanerFolderEntities.value.firstOrNull { it.uriString == uriString } ?: return@launch
            repository.setCleanerFolderSelected(uriString, !current.isSelectedForScan)
        }
    }

    fun removeCleanerFolder(uriString: String) {
        viewModelScope.launch {
            repository.removeCleanerFolder(uriString)
            _cleanerFolderScans.update { it - uriString }
            _events.tryEmit(UiEvent.Snackbar("Removed folder from Swipe Cleaner"))
        }
    }

    fun refreshCleanerFolders() {
        viewModelScope.launch {
            val folders = repository.getCleanerFoldersSnapshot()
            if (folders.isEmpty()) return@launch
            val vis = settings.value.storageVisibility
            for (folder in folders) {
                val uriStr = folder.uriString
                _scanningFolderUris.update { it + uriStr }
                val res = repository.safFolderScanner.scanFolder(Uri.parse(uriStr), vis)
                _scanningFolderUris.update { it - uriStr }
                _cleanerFolderScans.update { it + (uriStr to res) }
                if (!res.permissionRevoked) {
                    repository.updateCleanerFolderStats(
                        uriString = uriStr,
                        count = res.accessibleFiles.size,
                        totalBytes = res.totalIndexedBytes,
                        scannedAtMillis = res.scannedAtMillis
                    )
                }
            }
        }
    }

    fun refreshSingleCleanerFolder(uriString: String) {
        viewModelScope.launch {
            _scanningFolderUris.update { it + uriString }
            val res = repository.safFolderScanner.scanFolder(Uri.parse(uriString), settings.value.storageVisibility)
            _scanningFolderUris.update { it - uriString }
            _cleanerFolderScans.update { it + (uriString to res) }
            if (!res.permissionRevoked) {
                repository.updateCleanerFolderStats(
                    uriString = uriString,
                    count = res.accessibleFiles.size,
                    totalBytes = res.totalIndexedBytes,
                    scannedAtMillis = res.scannedAtMillis
                )
            }
        }
    }

    fun browseCleanerFolder(folder: SelectedCleanerFolder) {
        viewModelScope.launch {
            val existing = _cleanerFolderScans.value[folder.uriString]
            if (existing != null && !existing.permissionRevoked) {
                _browsedCleanerFolder.value = folder to existing.accessibleFiles
            } else {
                _scanningFolderUris.update { it + folder.uriString }
                val res = repository.safFolderScanner.scanFolder(Uri.parse(folder.uriString), settings.value.storageVisibility)
                _scanningFolderUris.update { it - folder.uriString }
                _cleanerFolderScans.update { it + (folder.uriString to res) }
                _browsedCleanerFolder.value = folder.copy(
                    hasPermission = res.hasPermission,
                    permissionRevoked = res.permissionRevoked,
                    accessibleFileCount = res.accessibleFiles.size,
                    totalIndexedBytes = res.totalIndexedBytes
                ) to res.accessibleFiles
            }
        }
    }

    fun dismissBrowsedCleanerFolder() {
        _browsedCleanerFolder.value = null
    }

    fun pauseSwipeSession() {
        _isSwipePaused.value = true
    }

    fun resumeSwipeSession() {
        _isSwipePaused.value = false
    }

    fun skipSwipeItem(item: FileItem) {
        _skippedSwipeUris.update { it + item.uri.toString() }
    }

    fun clearSkippedSwipeItems() {
        _skippedSwipeUris.value = emptySet()
        _optimisticReviewedUris.value = emptySet()
    }

    fun swipeKeep(item: FileItem) {
        val uriStr = item.uri.toString()
        _optimisticReviewedUris.update { it + uriStr }
        viewModelScope.launch {
            repository.saveSwipeDecision(item, SwipeDecisionType.KEEP)
            _lastSwipeUndoStack.update { (it + item).takeLast(30) }
            _optimisticReviewedUris.update { it - uriStr }
        }
    }

    fun swipeDelete(item: FileItem) {
        val uriStr = item.uri.toString()
        _optimisticReviewedUris.update { it + uriStr }
        viewModelScope.launch {
            repository.saveSwipeDecision(item, SwipeDecisionType.PENDING_DELETE)
            _lastSwipeUndoStack.update { (it + item).takeLast(30) }
            _optimisticReviewedUris.update { it - uriStr }
        }
    }

    fun undoLastSwipe() {
        val stack = _lastSwipeUndoStack.value
        val last = stack.lastOrNull() ?: return
        _lastSwipeUndoStack.value = stack.dropLast(1)
        val uriStr = last.uri.toString()
        _optimisticReviewedUris.update { it - uriStr }
        viewModelScope.launch {
            repository.removeSwipeDecision(uriStr)
            _events.tryEmit(UiEvent.Snackbar("Undid swipe for ${last.name}"))
        }
    }

    fun resetSwipeSession(category: SwipeFilterCategory = _swipeFilter.value) {
        _optimisticReviewedUris.value = emptySet()
        viewModelScope.launch {
            val cats = if (category == SwipeFilterCategory.ALL) null else category.matchingCategoryNames()
            repository.clearSwipeDecisionsByStatus(SwipeDecisionType.KEEP, cats)
            _lastSwipeUndoStack.value = emptyList()
            _events.tryEmit(UiEvent.Snackbar("Review session reset for ${category.label}"))
        }
    }

    fun markItemForPendingDelete(item: FileItem) {
        viewModelScope.launch {
            repository.saveSwipeDecision(item, SwipeDecisionType.PENDING_DELETE)
            _events.tryEmit(UiEvent.Snackbar("Added ${item.name} to Pending Deletion"))
        }
    }

    fun restorePendingToKeep(records: List<SwipeDecisionRecord>) {
        if (records.isEmpty()) return
        viewModelScope.launch {
            repository.updateSwipeDecisions(records.map { it.item.uri.toString() }, SwipeDecisionType.KEEP)
            _events.tryEmit(UiEvent.Snackbar("Moved ${records.size} file(s) to Keep"))
        }
    }

    fun removeFromPendingQueue(records: List<SwipeDecisionRecord>) {
        if (records.isEmpty()) return
        viewModelScope.launch {
            repository.removeSwipeDecisions(records.map { it.item.uri.toString() })
            _events.tryEmit(UiEvent.Snackbar("Removed ${records.size} file(s) from deletion queue"))
        }
    }

    fun moveKeepToPending(record: SwipeDecisionRecord) {
        viewModelScope.launch {
            repository.saveSwipeDecision(record.item, SwipeDecisionType.PENDING_DELETE)
            _events.tryEmit(UiEvent.Snackbar("Moved ${record.item.name} to Pending Deletion"))
        }
    }

    fun unreviewKeepRecord(record: SwipeDecisionRecord) {
        viewModelScope.launch {
            repository.removeSwipeDecision(record.item.uri.toString())
            _events.tryEmit(UiEvent.Snackbar("Returned ${record.item.name} to Swipe Cleaner"))
        }
    }

    fun emptyPendingQueue() {
        viewModelScope.launch {
            repository.clearSwipeDecisionsByStatus(SwipeDecisionType.PENDING_DELETE)
            _events.tryEmit(UiEvent.Snackbar("Cleared pending deletion queue (no files were deleted)"))
        }
    }

    fun clearDeletedHistory() {
        viewModelScope.launch {
            repository.clearSwipeDecisionsByStatus(SwipeDecisionType.DELETED)
            _events.tryEmit(UiEvent.Snackbar("Cleared deleted history log"))
        }
    }

    fun permanentlyDeleteBinItems(items: List<FileItem>) {
        if (items.isEmpty()) return
        if (isBinDeletionInProgress) {
            _events.tryEmit(UiEvent.Snackbar("A deletion batch is already in progress."))
            return
        }
        isBinDeletionInProgress = true
        _binDeletionResult.value = null
        activeBinConsentBatch = null
        remainingBinConsentBatches.clear()
        accumulatedBinBatchResult = null

        viewModelScope.launch {
            val batchResult = try {
                repository.fileDeletionManager.deleteBatch(
                    items = items,
                    moveToTrash = false,
                    onProgress = { progress -> _binDeletionProgress.value = progress }
                )
            } catch (e: Exception) {
                isBinDeletionInProgress = false
                _binDeletionProgress.value = null
                _events.tryEmit(UiEvent.Snackbar(e.message ?: "Unable to delete selected files."))
                return@launch
            }

            val deletedUris = batchResult.deletedOutcomes.map { it.item.uri.toString() }
            val missingUris = batchResult.alreadyMissingOutcomes.map { it.item.uri.toString() }
            if (deletedUris.isNotEmpty() || missingUris.isNotEmpty()) {
                repository.applyVerifiedDeletions(deletedUris, missingUris)
            }

            if (batchResult.pendingConsentBatches.isNotEmpty()) {
                accumulatedBinBatchResult = batchResult
                remainingBinConsentBatches.addAll(batchResult.pendingConsentBatches.drop(1))
                val firstBatch = batchResult.pendingConsentBatches.first()
                activeBinConsentBatch = firstBatch
                _binDeletionProgress.value = null
                _events.tryEmit(
                    UiEvent.LaunchIntentSender(
                        pendingIntent = firstBatch.pendingIntent,
                        description = "Permanent deletion approved"
                    )
                )
            } else {
                isBinDeletionInProgress = false
                _binDeletionProgress.value = null
                _binDeletionResult.value = batchResult
                _events.tryEmit(UiEvent.Snackbar(batchResult.summaryMessage))
                runCatching {
                    val deletedCount = batchResult.deletedOutcomes.size
                    val recoveredBytes = batchResult.deletedOutcomes.sumOf { it.item.sizeBytes }
                    val failedCount = batchResult.failedOutcomes.size
                    if (deletedCount > 0) {
                        notificationManager.notifyTrashDeletionComplete(deletedCount, recoveredBytes)
                    }
                    if (failedCount > 0) {
                        notificationManager.notifyTrashDeletionFailed(failedCount, permissionNeeded = false)
                    }
                }
                refreshIndex()
                if (_smartScan.value.scannedAtMillis > 0L) runSmartScan()
            }
        }
    }

    fun retryFailedBinDeletions() {
        val retryItems = _binDeletionResult.value?.let { res ->
            (res.failedOutcomes + res.cancelledOutcomes)
                .filter { it.canRetry }
                .map { it.item }
        }.orEmpty()
        if (retryItems.isEmpty()) {
            _binDeletionResult.value = null
            return
        }
        _binDeletionResult.value = null
        permanentlyDeleteBinItems(retryItems)
    }

    fun dismissBinDeletionResult() {
        _binDeletionResult.value = null
    }

    fun uninstallAppPackage(item: FileItem) {
        val intent = repository.fileDeletionManager.buildUninstallIntent(item)
        if (intent == null) {
            _events.tryEmit(UiEvent.Snackbar("Not an installed application package."))
            return
        }
        runCatching {
            getApplication<Application>().startActivity(intent)
        }.onFailure {
            _events.tryEmit(UiEvent.Snackbar("Unable to launch Android uninstall dialog."))
        }
    }

    fun restoreAppTrashItem(entity: TrashItemEntity) {
        viewModelScope.launch {
            repository.deletionEngine.restoreAppTrashItem(entity)
                .onSuccess {
                    _events.tryEmit(UiEvent.Snackbar("Restored ${entity.originalName}"))
                    refreshIndex()
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.Snackbar(err.message ?: "Restore failed"))
                }
        }
    }

    fun permanentlyDeleteAppTrashItem(entity: TrashItemEntity) {
        viewModelScope.launch {
            val ok = repository.deletionEngine.permanentlyDeleteAppTrashItem(entity)
            _events.tryEmit(UiEvent.Snackbar(if (ok) "Permanently deleted ${entity.originalName}" else "Failed to delete file"))
            runCatching {
                if (ok) {
                    notificationManager.notifyTrashDeletionComplete(1, entity.sizeBytes)
                } else {
                    notificationManager.notifyTrashDeletionFailed(1)
                }
            }
        }
    }

    fun emptyAppTrash() {
        viewModelScope.launch {
            val snapshotBytes = repository.database.trashItemDao().getAll().sumOf { it.sizeBytes }
            val count = repository.deletionEngine.emptyAppTrash()
            _events.tryEmit(UiEvent.Snackbar("Permanently removed $count app-trashed file(s)"))
            runCatching {
                if (count > 0) {
                    notificationManager.notifyTrashDeletionComplete(count, snapshotBytes)
                }
            }
        }
    }

    fun restoreMediaTrashItems(items: List<FileItem>) {
        val intent = repository.deletionEngine.buildRestoreMediaStoreIntent(items.map { it.uri })
        if (intent != null) {
            _events.tryEmit(UiEvent.LaunchIntentSender(intent, "Restore approved"))
        } else {
            _events.tryEmit(UiEvent.Snackbar("Android Trash restore requires Android 11+"))
        }
    }

    fun permanentlyDeleteMediaTrashItems(items: List<FileItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val batch = repository.fileDeletionManager.deleteBatch(items, moveToTrash = false)
            val firstBatch = batch.pendingConsentBatches.firstOrNull()
            if (firstBatch != null) {
                _events.tryEmit(UiEvent.LaunchIntentSender(firstBatch.pendingIntent, "Permanent deletion approved"))
            } else {
                _events.tryEmit(UiEvent.Snackbar(batch.summaryMessage))
                refreshIndex()
            }
        }
    }

    // Search updates
    fun updateSearchQuery(q: String) = _searchState.update { it.copy(query = q) }
    fun updateSearchCategory(cat: FileCategory?) = _searchState.update { it.copy(category = cat) }
    fun updateSearchSize(size: SizeFilter) = _searchState.update { it.copy(sizeFilter = size) }
    fun updateSearchDate(date: DateFilter) = _searchState.update { it.copy(dateFilter = date) }
    fun updateSearchSort(sort: SortOption) = _searchState.update { it.copy(sortOption = sort) }

    // Settings updates
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repository.preferences.setThemeMode(mode) }
    fun setAccentPreset(preset: AccentPreset) = viewModelScope.launch { repository.preferences.setAccentPreset(preset) }
    fun setGlassIntensity(intensity: GlassIntensity) = viewModelScope.launch { repository.preferences.setGlassIntensity(intensity) }
    fun setLiquidGlassEnabled(enabled: Boolean) = viewModelScope.launch { repository.preferences.setLiquidGlassEnabled(enabled) }
    fun setCardDensity(density: CardDensity) = viewModelScope.launch { repository.preferences.setCardDensity(density) }
    fun setGridColumns(cols: Int) = viewModelScope.launch { repository.preferences.setGridColumns(cols) }
    fun setDefaultLayout(layout: ViewLayout) = viewModelScope.launch { repository.preferences.setDefaultLayout(layout) }
    fun setDefaultSort(sort: SortOption) = viewModelScope.launch { repository.preferences.setDefaultSort(sort) }

    fun setHapticFeedback(enabled: Boolean) = viewModelScope.launch { repository.preferences.setHapticFeedback(enabled) }
    fun setAnimationsEnabled(enabled: Boolean) = viewModelScope.launch { repository.preferences.setAnimationsEnabled(enabled) }
    fun showMessage(message: String) {
        _events.tryEmit(UiEvent.Snackbar(message))
    }

    fun setAnimationIntensity(intensity: AnimationIntensity) = viewModelScope.launch { repository.preferences.setAnimationIntensity(intensity) }
    fun setMotionPerformanceMode(mode: MotionPerformanceMode) = viewModelScope.launch { repository.preferences.setMotionPerformanceMode(mode) }
    fun setDefaultLandingTab(tab: LandingTab) = viewModelScope.launch { repository.preferences.setDefaultLandingTab(tab) }
    fun setConfirmExitCleanup(enabled: Boolean) = viewModelScope.launch { repository.preferences.setConfirmExitCleanup(enabled) }

    fun openTutorialManually() {
        _showManualTutorial.value = true
    }

    fun dismissTutorial(dontShowAgain: Boolean = false) {
        _showManualTutorial.value = false
        viewModelScope.launch {
            repository.preferences.setTutorialCompleted(true)
            if (dontShowAgain) {
                repository.preferences.setDontShowTutorialAgain(true)
            }
        }
    }

    fun setDontShowTutorialAgain(dontShow: Boolean) = viewModelScope.launch {
        repository.preferences.setDontShowTutorialAgain(dontShow)
    }

    fun resetTutorial() = viewModelScope.launch {
        repository.preferences.resetTutorial()
    }

    fun setDefaultSwipeCategory(cat: SwipeFilterCategory) {
        _swipeFilter.value = cat
        viewModelScope.launch { repository.preferences.setDefaultSwipeCategory(cat.name) }
    }
    fun setDefaultSwipeSort(sort: SwipeSortOption) {
        _swipeSort.value = sort
        _swipeFilterConfig.update { it.copy(sortOption = sort) }
        viewModelScope.launch { repository.preferences.setDefaultSwipeSort(sort) }
    }
    fun setSwipeSensitivity(sens: SwipeSensitivity) = viewModelScope.launch { repository.preferences.setSwipeSensitivity(sens) }
    fun setShowSwipeFileSize(show: Boolean) = viewModelScope.launch { repository.preferences.setShowSwipeFileSize(show) }
    fun setShowSwipeMetadata(show: Boolean) = viewModelScope.launch { repository.preferences.setShowSwipeMetadata(show) }
    fun setSkipReviewedFiles(skip: Boolean) {
        _swipeFilterConfig.update { it.copy(excludePreviouslyReviewed = skip) }
        viewModelScope.launch { repository.preferences.setSkipReviewedFiles(skip) }
    }
    fun setEnableSwipeUndo(enable: Boolean) = viewModelScope.launch { repository.preferences.setEnableSwipeUndo(enable) }

    fun setDefaultPlaybackSpeed(speed: Float) = viewModelScope.launch { repository.preferences.setDefaultPlaybackSpeed(speed) }
    fun setAutoRotateVideo(enabled: Boolean) = viewModelScope.launch { repository.preferences.setAutoRotateVideo(enabled) }
    fun setRememberPlaybackPosition(enabled: Boolean) = viewModelScope.launch { repository.preferences.setRememberPlaybackPosition(enabled) }
    fun setKeepScreenAwakeVideo(enabled: Boolean) = viewModelScope.launch { repository.preferences.setKeepScreenAwakeVideo(enabled) }
    fun setPreferSubtitles(enabled: Boolean) = viewModelScope.launch { repository.preferences.setPreferSubtitles(enabled) }
    fun setVideoGestureControls(enabled: Boolean) = viewModelScope.launch { repository.preferences.setVideoGestureControls(enabled) }
    fun setTrackPlaybackHistory(enabled: Boolean) = viewModelScope.launch { repository.preferences.setTrackPlaybackHistory(enabled) }
    fun setBackgroundAudioPlayback(enabled: Boolean) = viewModelScope.launch { repository.preferences.setBackgroundAudioPlayback(enabled) }
    fun setVideoBackgroundAudio(enabled: Boolean) = viewModelScope.launch { repository.preferences.setVideoBackgroundAudio(enabled) }
    fun setReaderFontSizeSp(sizeSp: Float) = viewModelScope.launch { repository.preferences.setReaderFontSizeSp(sizeSp) }
    fun setReaderThemeName(name: String) = viewModelScope.launch { repository.preferences.setReaderThemeName(name) }

    fun setConfirmBeforeDelete(enabled: Boolean) = viewModelScope.launch { repository.preferences.setConfirmBeforeDelete(enabled) }
    fun setPreferTrash(enabled: Boolean) = viewModelScope.launch { repository.preferences.setPreferTrash(enabled) }
    fun setWarnLargeFileDelete(enabled: Boolean) = viewModelScope.launch { repository.preferences.setWarnLargeFileDelete(enabled) }
    fun setShowPermanentDeleteWarning(enabled: Boolean) = viewModelScope.launch { repository.preferences.setShowPermanentDeleteWarning(enabled) }

    fun setShowHiddenFiles(enabled: Boolean) = viewModelScope.launch { repository.preferences.setShowHiddenFiles(enabled) }
    fun setShowFileExtensions(enabled: Boolean) = viewModelScope.launch { repository.preferences.setShowFileExtensions(enabled) }
    fun setConfirmBeforeRename(enabled: Boolean) = viewModelScope.launch { repository.preferences.setConfirmBeforeRename(enabled) }

    fun setHideHiddenFiles(hide: Boolean) = viewModelScope.launch {
        repository.preferences.setHideHiddenFiles(hide)
        refreshCleanerFolders()
    }
    fun setHideSystemFolders(hide: Boolean) = viewModelScope.launch { repository.preferences.setHideSystemFolders(hide) }
    fun setHideAppPrivateDirs(hide: Boolean) = viewModelScope.launch { repository.preferences.setHideAppPrivateDirs(hide) }
    fun setHideCacheDirs(hide: Boolean) = viewModelScope.launch {
        repository.preferences.setHideCacheDirs(hide)
        refreshCleanerFolders()
    }
    fun setShowProtectedLocations(show: Boolean) = viewModelScope.launch { repository.preferences.setShowProtectedLocations(show) }

    // ---- PRIVATE VAULT AUTH, LOCKING, VIEWING & SETTINGS ----

    fun refreshVaultCapabilities() {
        val caps = VaultBiometricHelper.inspectCapabilities(getApplication())
        viewModelScope.launch {
            repository.vault.refreshSecurityStatus(
                biometricsStrongAvailable = caps.hasStrongBiometric,
                deviceCredentialAvailable = caps.hasDeviceCredential,
                biometricStatusMessage = caps.statusSummary
            )
        }
    }

    private fun clearSensitiveVaultUiState() {
        pendingSystemVaultAction = null
        pendingVaultSafRestore = null
        _vaultPasscodeRequest.value = null
        _vaultSetupPasscodeIsPin.value = null
        _generatedRecoveryKey.value = null
        _showVaultRecoveryDialog.value = false
        _pendingVaultRestoreEntries.value = null
        _vaultAuthError.value = null
        if (_isViewingVaultItem.value) {
            _activeViewer.value = null
            if (audioState.value.currentTrack != null) {
                audioPlaybackManager.stopAndDismiss()
            }
            cleanupActiveVaultPreviewState()
        }
    }

    fun onAppBackgrounded() {
        audioPlaybackManager.pauseIfBackgroundDisabled(settings.value.backgroundAudioPlayback)
        if (vaultSettings.value.lockOnBackground) {
            val wasUnlocked = repository.vault.isUnlocked.value
            clearSensitiveVaultUiState()
            repository.vault.lockVault()
            if (wasUnlocked) {
                viewModelScope.launch {
                    runCatching { notificationManager.notifyVaultAutoLocked() }
                }
            }
        }
    }

    fun onAppForegrounded() {
        if (repository.vault.checkAutoLockIfExpired()) {
            clearSensitiveVaultUiState()
            viewModelScope.launch {
                runCatching { notificationManager.notifyVaultAutoLocked() }
            }
        }
        refreshVaultCapabilities()
        refreshNotificationStatuses()
    }

    fun lockVaultNow() {
        clearSensitiveVaultUiState()
        repository.vault.lockVault()
        _events.tryEmit(UiEvent.Snackbar("Private Vault locked."))
    }

    fun canAccessVaultSettings(): Boolean {
        if (repository.vault.checkAutoLockIfExpired()) {
            clearSensitiveVaultUiState()
            return false
        }
        return repository.vault.isUnlocked.value
    }

    private fun requireFreshAuthForSensitiveAction(
        title: String,
        subtitle: String,
        action: () -> Unit
    ) {
        if (!canAccessVaultSettings()) {
            _events.tryEmit(UiEvent.Snackbar("Authenticate to unlock Private Vault first."))
            return
        }
        val s = vaultSettings.value
        val caps = VaultBiometricHelper.inspectCapabilities(getApplication())
        val (supported, _) = VaultBiometricHelper.isMethodSupported(s.preferredAuthMethod, s, caps)
        val hasPasscodeFallback = s.customPinConfigured || s.customPasswordConfigured

        when {
            s.preferredAuthMethod == VaultAuthMethod.CUSTOM_PIN && s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockSettingsAction(isPin = true, onAuthed = action)
            }
            s.preferredAuthMethod == VaultAuthMethod.CUSTOM_PASSWORD && s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockSettingsAction(isPin = false, onAuthed = action)
            }
            supported && s.preferredAuthMethod in listOf(
                VaultAuthMethod.DEVICE_DEFAULT,
                VaultAuthMethod.DEVICE_BIOMETRICS_ONLY,
                VaultAuthMethod.DEVICE_SCREEN_LOCK
            ) -> {
                pendingSystemVaultAction = action
                _events.tryEmit(
                    UiEvent.LaunchSystemVaultAuth(
                        title = title,
                        subtitle = subtitle,
                        method = s.preferredAuthMethod,
                        allowPasscodeFallback = hasPasscodeFallback
                    )
                )
            }
            caps.hasAnySystemLock -> {
                pendingSystemVaultAction = action
                _events.tryEmit(
                    UiEvent.LaunchSystemVaultAuth(
                        title = title,
                        subtitle = subtitle,
                        method = VaultAuthMethod.DEVICE_DEFAULT,
                        allowPasscodeFallback = hasPasscodeFallback
                    )
                )
            }
            s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockSettingsAction(isPin = true, onAuthed = action)
            }
            s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockSettingsAction(isPin = false, onAuthed = action)
            }
            else -> {
                _events.tryEmit(UiEvent.Snackbar("No screen lock or Vault passcode is set up yet."))
            }
        }
    }

    fun requestUnlockVault() {
        if (vaultUnlocked.value) return
        val s = vaultSettings.value
        val caps = VaultBiometricHelper.inspectCapabilities(getApplication())
        val (supported, _) = VaultBiometricHelper.isMethodSupported(s.preferredAuthMethod, s, caps)
        val hasPasscodeFallback = s.customPinConfigured || s.customPasswordConfigured

        when {
            s.preferredAuthMethod == VaultAuthMethod.CUSTOM_PIN && s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockVault(isPin = true)
            }
            s.preferredAuthMethod == VaultAuthMethod.CUSTOM_PASSWORD && s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockVault(isPin = false)
            }
            supported && s.preferredAuthMethod in listOf(
                VaultAuthMethod.DEVICE_DEFAULT,
                VaultAuthMethod.DEVICE_BIOMETRICS_ONLY,
                VaultAuthMethod.DEVICE_SCREEN_LOCK
            ) -> {
                pendingSystemVaultAction = {
                    viewModelScope.launch {
                        repository.vault.initializeOrUnlockWithKeystore()
                            .onFailure { err ->
                                handleKeystoreFailure(err)
                            }
                    }
                }
                _events.tryEmit(
                    UiEvent.LaunchSystemVaultAuth(
                        title = "Unlock Private Vault",
                        subtitle = "Unlock to view your private files",
                        method = s.preferredAuthMethod,
                        allowPasscodeFallback = hasPasscodeFallback
                    )
                )
            }
            caps.hasAnySystemLock -> {
                pendingSystemVaultAction = {
                    viewModelScope.launch {
                        repository.vault.initializeOrUnlockWithKeystore()
                            .onFailure { err -> handleKeystoreFailure(err) }
                    }
                }
                _events.tryEmit(
                    UiEvent.LaunchSystemVaultAuth(
                        title = "Unlock Private Vault",
                        subtitle = "Authenticate with your device lock",
                        method = VaultAuthMethod.DEVICE_DEFAULT,
                        allowPasscodeFallback = hasPasscodeFallback
                    )
                )
            }
            s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockVault(isPin = true)
            }
            s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockVault(isPin = false)
            }
            s.recoveryKeyConfigured -> {
                _vaultAuthError.value = null
                _showVaultRecoveryDialog.value = true
            }
            else -> {
                _events.tryEmit(
                    UiEvent.Snackbar("Set up an Android screen lock or Custom Vault PIN in Vault Settings first.")
                )
            }
        }
    }

    fun requestCopyExternalFileToVault(item: FileItem) {
        requestVaultLockInternal(item, copyOnly = true)
    }

    fun requestLockFileFromSwipeCleaner(item: FileItem) {
        requestVaultLockInternal(item, copyOnly = false)
    }

    fun requestLockFileFromGallery(item: FileItem) {
        requestVaultLockInternal(item, copyOnly = false)
    }

    fun requestLockMultipleFiles(items: List<FileItem>) {
        val lockable = items.filterNot { it.isDirectory }.distinctBy { it.stableKey }
        if (lockable.isEmpty()) {
            _events.tryEmit(UiEvent.Snackbar("No files selected to lock."))
            return
        }
        if (lockable.size == 1) {
            requestLockFileFromGallery(lockable.first())
            return
        }
        if (!vaultSettings.value.vaultEnabled) {
            _events.tryEmit(UiEvent.Snackbar("Enable Private Vault in Settings to lock files."))
            return
        }
        val s = vaultSettings.value
        val caps = VaultBiometricHelper.inspectCapabilities(getApplication())
        val (supported, _) = VaultBiometricHelper.isMethodSupported(s.preferredAuthMethod, s, caps)
        val hasPasscodeFallback = s.customPinConfigured || s.customPasswordConfigured
        val promptSubtitle = "Unlock to move ${lockable.size} items to your Vault"

        when {
            s.preferredAuthMethod == VaultAuthMethod.CUSTOM_PIN && s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.LockMultipleFromGallery(lockable, isPin = true)
            }
            s.preferredAuthMethod == VaultAuthMethod.CUSTOM_PASSWORD && s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.LockMultipleFromGallery(lockable, isPin = false)
            }
            supported && s.preferredAuthMethod in listOf(
                VaultAuthMethod.DEVICE_DEFAULT,
                VaultAuthMethod.DEVICE_BIOMETRICS_ONLY,
                VaultAuthMethod.DEVICE_SCREEN_LOCK
            ) -> {
                pendingSystemVaultAction = {
                    performLockMultipleIntoVault(lockable, sessionSecret = null)
                }
                _events.tryEmit(
                    UiEvent.LaunchSystemVaultAuth(
                        title = "Secure ${lockable.size} Items in Vault",
                        subtitle = promptSubtitle,
                        method = s.preferredAuthMethod,
                        allowPasscodeFallback = hasPasscodeFallback
                    )
                )
            }
            caps.hasAnySystemLock -> {
                pendingSystemVaultAction = {
                    performLockMultipleIntoVault(lockable, sessionSecret = null)
                }
                _events.tryEmit(
                    UiEvent.LaunchSystemVaultAuth(
                        title = "Secure ${lockable.size} Items in Vault",
                        subtitle = promptSubtitle,
                        method = VaultAuthMethod.DEVICE_DEFAULT,
                        allowPasscodeFallback = hasPasscodeFallback
                    )
                )
            }
            s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.LockMultipleFromGallery(lockable, isPin = true)
            }
            s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.LockMultipleFromGallery(lockable, isPin = false)
            }
            else -> {
                _events.tryEmit(
                    UiEvent.Snackbar("Configure an Android screen lock or Custom Vault PIN in Vault Settings before locking files.")
                )
            }
        }
    }

    private fun requestVaultLockInternal(item: FileItem, copyOnly: Boolean) {
        if (!vaultSettings.value.vaultEnabled) {
            _events.tryEmit(UiEvent.Snackbar("Enable Private Vault in Settings to lock files."))
            return
        }
        val parentTreeUri = if (copyOnly) null else findParentSafTreeUriForItem(item)
        val s = vaultSettings.value
        val caps = VaultBiometricHelper.inspectCapabilities(getApplication())
        val (supported, _) = VaultBiometricHelper.isMethodSupported(s.preferredAuthMethod, s, caps)
        val hasPasscodeFallback = s.customPinConfigured || s.customPasswordConfigured
        val promptSubtitle = if (copyOnly) {
            "Unlock to save a private copy of ${item.name}"
        } else {
            "Unlock to move ${item.name} to your Vault"
        }

        when {
            s.preferredAuthMethod == VaultAuthMethod.CUSTOM_PIN && s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.LockFromCleaner(item, parentTreeUri, isPin = true, copyOnly = copyOnly)
            }
            s.preferredAuthMethod == VaultAuthMethod.CUSTOM_PASSWORD && s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.LockFromCleaner(item, parentTreeUri, isPin = false, copyOnly = copyOnly)
            }
            supported && s.preferredAuthMethod in listOf(
                VaultAuthMethod.DEVICE_DEFAULT,
                VaultAuthMethod.DEVICE_BIOMETRICS_ONLY,
                VaultAuthMethod.DEVICE_SCREEN_LOCK
            ) -> {
                pendingSystemVaultAction = {
                    performLockFileIntoVault(item, parentTreeUri, sessionSecret = null, copyOnly = copyOnly)
                }
                _events.tryEmit(
                    UiEvent.LaunchSystemVaultAuth(
                        title = if (copyOnly) "Add to Private Vault" else "Secure in Private Vault",
                        subtitle = promptSubtitle,
                        method = s.preferredAuthMethod,
                        allowPasscodeFallback = hasPasscodeFallback
                    )
                )
            }
            caps.hasAnySystemLock -> {
                pendingSystemVaultAction = {
                    performLockFileIntoVault(item, parentTreeUri, sessionSecret = null, copyOnly = copyOnly)
                }
                _events.tryEmit(
                    UiEvent.LaunchSystemVaultAuth(
                        title = if (copyOnly) "Add to Private Vault" else "Secure in Private Vault",
                        subtitle = promptSubtitle,
                        method = VaultAuthMethod.DEVICE_DEFAULT,
                        allowPasscodeFallback = hasPasscodeFallback
                    )
                )
            }
            s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.LockFromCleaner(item, parentTreeUri, isPin = true, copyOnly = copyOnly)
            }
            s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.LockFromCleaner(item, parentTreeUri, isPin = false, copyOnly = copyOnly)
            }
            else -> {
                _events.tryEmit(
                    UiEvent.Snackbar("Configure an Android screen lock or Custom Vault PIN in Vault Settings before locking files.")
                )
            }
        }
    }

    private fun findParentSafTreeUriForItem(item: FileItem): Uri? {
        val uriStr = item.uri.toString()
        val matching = cleanerFolderEntities.value.firstOrNull { folder ->
            val scan = _cleanerFolderScans.value[folder.uriString]
            scan?.accessibleFiles?.any { it.uri.toString() == uriStr } == true
        }
        return matching?.let { Uri.parse(it.uriString) }
    }

    fun onSystemVaultAuthSucceeded() {
        val action = pendingSystemVaultAction
        pendingSystemVaultAction = null
        action?.invoke()
    }

    fun onSystemVaultAuthFallbackRequested() {
        pendingSystemVaultAction = null
        val s = vaultSettings.value
        when {
            s.customPinConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockVault(isPin = true)
            }
            s.customPasswordConfigured -> {
                _vaultAuthError.value = null
                _vaultPasscodeRequest.value = VaultPasscodeRequest.UnlockVault(isPin = false)
            }
            s.recoveryKeyConfigured -> {
                _vaultAuthError.value = null
                _showVaultRecoveryDialog.value = true
            }
        }
    }

    fun onSystemVaultAuthFailed(message: String) {
        pendingSystemVaultAction = null
        if (!message.contains("cancelled", ignoreCase = true)) {
            _events.tryEmit(UiEvent.Snackbar(message))
        }
    }

    fun dismissVaultPasscodeRequest() {
        pendingSystemVaultAction = null
        _vaultPasscodeRequest.value = null
        _vaultAuthError.value = null
    }

    fun submitVaultPasscode(secret: CharArray) {
        val req = _vaultPasscodeRequest.value ?: return
        viewModelScope.launch {
            when (req) {
                is VaultPasscodeRequest.UnlockVault -> {
                    val res = if (req.isPin) {
                        repository.vault.unlockWithCustomPin(secret)
                    } else {
                        repository.vault.unlockWithCustomPassword(secret)
                    }
                    res.onSuccess {
                        _vaultPasscodeRequest.value = null
                        _vaultAuthError.value = null
                    }.onFailure { err ->
                        _vaultAuthError.value = err.message ?: "Incorrect passcode."
                    }
                }
                is VaultPasscodeRequest.LockFromCleaner -> {
                    val res = if (req.isPin) {
                        repository.vault.unlockWithCustomPin(secret.copyOf())
                    } else {
                        repository.vault.unlockWithCustomPassword(secret.copyOf())
                    }
                    if (res.isSuccess) {
                        _vaultPasscodeRequest.value = null
                        _vaultAuthError.value = null
                        performLockFileIntoVault(req.item, req.parentTreeUri, secret, copyOnly = req.copyOnly)
                    } else {
                        Arrays.fill(secret, '\u0000')
                        _vaultAuthError.value = res.exceptionOrNull()?.message ?: "Incorrect passcode."
                    }
                }
                is VaultPasscodeRequest.LockMultipleFromGallery -> {
                    val res = if (req.isPin) {
                        repository.vault.unlockWithCustomPin(secret.copyOf())
                    } else {
                        repository.vault.unlockWithCustomPassword(secret.copyOf())
                    }
                    if (res.isSuccess) {
                        _vaultPasscodeRequest.value = null
                        _vaultAuthError.value = null
                        performLockMultipleIntoVault(req.items, secret)
                    } else {
                        Arrays.fill(secret, '\u0000')
                        _vaultAuthError.value = res.exceptionOrNull()?.message ?: "Incorrect passcode."
                    }
                }
                is VaultPasscodeRequest.UnlockSettingsAction -> {
                    val res = if (req.isPin) {
                        repository.vault.unlockWithCustomPin(secret)
                    } else {
                        repository.vault.unlockWithCustomPassword(secret)
                    }
                    res.onSuccess {
                        _vaultPasscodeRequest.value = null
                        _vaultAuthError.value = null
                        req.onAuthed()
                    }.onFailure { err ->
                        _vaultAuthError.value = err.message ?: "Incorrect passcode."
                    }
                }
            }
        }
    }

    private fun performLockFileIntoVault(
        item: FileItem,
        parentTreeUri: Uri?,
        sessionSecret: CharArray?,
        copyOnly: Boolean = false
    ) {
        viewModelScope.launch {
            val result = if (copyOnly) {
                repository.vault.lockIncomingCopyIntoVault(item, sessionSecret)
            } else {
                repository.vault.lockFileIntoVault(
                    item = item,
                    originalParentTreeUri = parentTreeUri,
                    sessionSecret = sessionSecret
                )
            }
            sessionSecret?.let { Arrays.fill(it, '\u0000') }

            when (result) {
                is VaultLockResult.SuccessVerified -> {
                    if (copyOnly) {
                        _events.tryEmit(UiEvent.Snackbar("Secured copy of ${item.name} in Private Vault"))
                    } else {
                        removeSecuredItemFromNormalIndexing(item)
                        _events.tryEmit(UiEvent.Snackbar("Photo locked successfully."))
                    }
                    runCatching { notificationManager.notifyFileOperationComplete("", "", isVaultTransfer = true) }
                }
                is VaultLockResult.PendingSystemDelete -> {
                    removeSecuredItemFromNormalIndexing(item)
                    pendingVaultMediaStoreDeleteEntryId = result.entry.id
                    _events.tryEmit(
                        UiEvent.LaunchIntentSender(
                            pendingIntent = result.pendingIntent,
                            description = "Original copy removed after locking"
                        )
                    )
                    runCatching { notificationManager.notifyFileOperationComplete("", "", isVaultTransfer = true) }
                }
                is VaultLockResult.SuccessOriginalRemains -> {
                    if (copyOnly) {
                        _events.tryEmit(UiEvent.Snackbar("Secured copy of ${item.name} in Private Vault"))
                    } else {
                        removeSecuredItemFromNormalIndexing(item)
                        _events.tryEmit(
                            UiEvent.Snackbar("${result.entry.originalName} secured in Vault, but original copy still exists: ${result.reason}")
                        )
                    }
                    runCatching { notificationManager.notifyFileOperationComplete("", "", isVaultTransfer = true) }
                }
                is VaultLockResult.DuplicateAlreadyInVault -> {
                    _events.tryEmit(UiEvent.Snackbar("${item.name} is already secured in Private Vault (${result.existingName})."))
                }
                is VaultLockResult.Failure -> {
                    _events.tryEmit(UiEvent.Snackbar(result.message))
                    runCatching { notificationManager.notifyFileOperationComplete("", "", isVaultTransfer = true, failed = true) }
                }
            }
        }
    }

    private fun performLockMultipleIntoVault(
        items: List<FileItem>,
        sessionSecret: CharArray?
    ) {
        viewModelScope.launch {
            val total = items.size
            var lockedCount = 0
            var duplicateCount = 0
            var originalRemainsCount = 0
            var failedCount = 0
            var firstFailureMessage: String? = null
            val securedItems = mutableListOf<FileItem>()
            val pendingDeletes = mutableListOf<Triple<VaultEntryMetadata, FileItem, PendingIntent>>()

            try {
                items.forEachIndexed { index, item ->
                    _bulkVaultLockProgress.value = BulkVaultLockProgress(
                        total = total,
                        completed = index,
                        currentName = item.name,
                        failedCount = failedCount
                    )
                    val parentTreeUri = findParentSafTreeUriForItem(item)
                    val result = repository.vault.lockFileIntoVault(
                        item = item,
                        originalParentTreeUri = parentTreeUri,
                        sessionSecret = sessionSecret?.copyOf()
                    )
                    when (result) {
                        is VaultLockResult.SuccessVerified -> {
                            lockedCount++
                            securedItems += item
                        }
                        is VaultLockResult.PendingSystemDelete -> {
                            lockedCount++
                            securedItems += item
                            pendingDeletes += Triple(result.entry, item, result.pendingIntent)
                        }
                        is VaultLockResult.SuccessOriginalRemains -> {
                            lockedCount++
                            originalRemainsCount++
                            securedItems += item
                        }
                        is VaultLockResult.DuplicateAlreadyInVault -> {
                            duplicateCount++
                        }
                        is VaultLockResult.Failure -> {
                            failedCount++
                            if (firstFailureMessage == null) {
                                firstFailureMessage = result.message
                            }
                        }
                    }
                    _bulkVaultLockProgress.value = BulkVaultLockProgress(
                        total = total,
                        completed = index + 1,
                        currentName = item.name,
                        failedCount = failedCount
                    )
                }
            } finally {
                sessionSecret?.let { Arrays.fill(it, '\u0000') }
                _bulkVaultLockProgress.value = null
            }

            if (securedItems.isNotEmpty()) {
                removeSecuredItemsFromNormalIndexing(securedItems)
                runCatching {
                    notificationManager.notifyFileOperationComplete("", "", isVaultTransfer = true, failed = failedCount > 0 && lockedCount == 0)
                }
            } else if (failedCount > 0) {
                runCatching {
                    notificationManager.notifyFileOperationComplete("", "", isVaultTransfer = true, failed = true)
                }
            }

            if (pendingDeletes.isNotEmpty()) {
                val entryIds = pendingDeletes.map { it.first.id }
                val uris = pendingDeletes.map { it.second.uri }
                val combinedIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uris.size > 1) {
                    runCatching {
                        android.provider.MediaStore.createDeleteRequest(
                            getApplication<Application>().contentResolver,
                            uris
                        )
                    }.getOrNull()
                } else {
                    null
                }
                val intentToLaunch = combinedIntent ?: pendingDeletes.first().third
                pendingVaultMediaStoreDeleteEntryIds = if (combinedIntent != null) entryIds else listOf(entryIds.first())
                _events.tryEmit(
                    UiEvent.LaunchIntentSender(
                        pendingIntent = intentToLaunch,
                        description = if (uris.size == 1) "Original copy removed after locking" else "Original copies removed after locking"
                    )
                )
            }

            _events.tryEmit(
                UiEvent.Snackbar(
                    summarizeBulkVaultLockOutcome(
                        lockedCount = lockedCount,
                        duplicateCount = duplicateCount,
                        originalRemainsCount = originalRemainsCount,
                        failedCount = failedCount,
                        firstFailureMessage = firstFailureMessage
                    )
                )
            )
        }
    }

    private suspend fun removeSecuredItemFromNormalIndexing(item: FileItem) {
        removeSecuredItemsFromNormalIndexing(listOf(item))
    }

    private suspend fun removeSecuredItemsFromNormalIndexing(items: List<FileItem>) {
        if (items.isEmpty()) return
        val uriSet = items.mapTo(HashSet()) { it.uri.toString() }
        items.forEach { item ->
            val uriStr = item.uri.toString()
            repository.removeSwipeDecision(uriStr)
            repository.removeRecent(uriStr)
        }
        _skippedSwipeUris.update { it - uriSet }
        _lastSwipeUndoStack.update { stack -> stack.filterNot { it.uri.toString() in uriSet } }
        _activeViewer.update { viewer ->
            if (viewer is ActiveViewer.ImageViewer) {
                val remaining = viewer.items.filterNot { it.uri.toString() in uriSet }
                if (remaining.size == viewer.items.size) {
                    viewer
                } else if (remaining.isEmpty()) {
                    null
                } else {
                    viewer.copy(
                        items = remaining,
                        initialIndex = viewer.initialIndex.coerceIn(0, remaining.lastIndex)
                    )
                }
            } else {
                viewer
            }
        }
        refreshIndex()
        refreshCleanerFolders()
    }

    private fun handleKeystoreFailure(err: Throwable) {
        val msg = err.message ?: "Unable to unlock Private Vault."
        _events.tryEmit(UiEvent.Snackbar(msg))
        if (err is KeyInvalidatedException && vaultSettings.value.recoveryKeyConfigured) {
            _vaultAuthError.value = "Biometric key invalidated. Enter your Recovery Key to rescue your Vault."
            _showVaultRecoveryDialog.value = true
        }
    }

    fun openRecoveryUnlockDialog() {
        _vaultPasscodeRequest.value = null
        _vaultAuthError.value = null
        _showVaultRecoveryDialog.value = true
    }

    fun dismissRecoveryUnlockDialog() {
        _showVaultRecoveryDialog.value = false
        _vaultAuthError.value = null
    }

    fun submitRecoveryKey(rawCode: String) {
        viewModelScope.launch {
            repository.vault.recoverWithRecoveryKey(rawCode)
                .onSuccess {
                    _showVaultRecoveryDialog.value = false
                    _vaultAuthError.value = null
                    _events.tryEmit(UiEvent.Snackbar("Private Vault recovered & unlocked."))
                }
                .onFailure { err ->
                    _vaultAuthError.value = err.message ?: "Invalid Recovery Key."
                }
        }
    }

    fun openVaultEntryInViewer(entry: VaultEntryMetadata) {
        viewModelScope.launch {
            repository.vault.touchActivityTimestamp()
            repository.vault.decryptEntryToProtectedTempFile(entry)
                .onSuccess { tempFile ->
                    activeVaultTempFile?.let { old -> if (old.absolutePath != tempFile.absolutePath) runCatching { old.delete() } }
                    activeVaultTempFile = tempFile
                    _isViewingVaultItem.value = true
                    val baseTempItem = repository.fileSystem.fileToItem(tempFile)
                    val viewerItem = entry.toTempViewerFileItem(baseTempItem)
                    openFileItemInternal(viewerItem, listOf(viewerItem), recordHistory = false)
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.Snackbar(err.message ?: "Couldn't open this file."))
                }
        }
    }

    suspend fun loadVaultThumbnailBytes(entry: VaultEntryMetadata): ByteArray? {
        return repository.vault.decryptThumbnailBytes(entry)
    }

    fun removeOriginalCopyForVaultEntry(entry: VaultEntryMetadata) {
        viewModelScope.launch {
            when (val outcome = repository.vault.requestDeleteOriginalForEntry(entry)) {
                is VaultRepository.OriginalRemovalOutcome.RemovedVerified -> {
                    repository.vault.updateOriginalRemovalState(entry.id, VaultOriginalRemovalState.REMOVED_VERIFIED)
                    _events.tryEmit(UiEvent.Snackbar("Original copy removed & verified."))
                    refreshIndex()
                }
                is VaultRepository.OriginalRemovalOutcome.NeedsSystemApproval -> {
                    pendingVaultMediaStoreDeleteEntryId = entry.id
                    _events.tryEmit(
                        UiEvent.LaunchIntentSender(
                            pendingIntent = outcome.pendingIntent,
                            description = "Original copy removed"
                        )
                    )
                }
                is VaultRepository.OriginalRemovalOutcome.StillExists -> {
                    _events.tryEmit(UiEvent.Snackbar(outcome.reason))
                }
            }
        }
    }

    fun requestRestoreVaultEntries(entries: List<VaultEntryMetadata>) {
        if (entries.isEmpty()) return
        _pendingVaultRestoreEntries.value = entries
    }

    fun dismissRestoreVaultSheet() {
        _pendingVaultRestoreEntries.value = null
    }

    fun executeRestoreVaultEntries(
        entries: List<VaultEntryMetadata>,
        kind: VaultRestoreDestinationKind,
        localDir: File?,
        moveOut: Boolean
    ) {
        _pendingVaultRestoreEntries.value = null
        if (!canAccessVaultSettings()) {
            _events.tryEmit(UiEvent.Snackbar("Authenticate to unlock Private Vault first."))
            return
        }
        val runRestore: () -> Unit = {
            viewModelScope.launch {
                var successCount = 0
                var lastFailure: String? = null
                for (entry in entries) {
                    when (val res = repository.vault.restoreVaultEntry(entry, kind, customLocalDir = localDir, moveOut = moveOut)) {
                        is VaultRestoreResult.Success -> successCount++
                        is VaultRestoreResult.Failure -> lastFailure = res.message
                    }
                }
                val verb = if (moveOut) "Moved out" else "Restored copy of"
                val msg = if (lastFailure == null) {
                    "$verb $successCount file(s) safely."
                } else {
                    "$verb $successCount/${entries.size}. $lastFailure"
                }
                _events.tryEmit(UiEvent.Snackbar(msg))
                runCatching {
                    notificationManager.notifyFileOperationComplete(
                        title = "",
                        message = "",
                        isVaultTransfer = true,
                        failed = lastFailure != null
                    )
                }
                refreshIndex()
            }
        }
        if (entries.size > 1) {
            requireFreshAuthForSensitiveAction(
                title = "Confirm Export",
                subtitle = "Unlock again to move out ${entries.size} Vault files",
                action = runRestore
            )
        } else {
            runRestore()
        }
    }

    fun prepareSafVaultRestore(entries: List<VaultEntryMetadata>, moveOut: Boolean) {
        _pendingVaultRestoreEntries.value = null
        if (!canAccessVaultSettings()) {
            _events.tryEmit(UiEvent.Snackbar("Authenticate to unlock Private Vault first."))
            return
        }
        if (entries.size > 1) {
            requireFreshAuthForSensitiveAction(
                title = "Confirm Bulk Export",
                subtitle = "Authenticate again to choose a folder for ${entries.size} Vault files",
                action = { pendingVaultSafRestore = entries to moveOut }
            )
        } else {
            pendingVaultSafRestore = entries to moveOut
        }
    }

    fun clearPendingSafVaultRestore() {
        pendingVaultSafRestore = null
    }

    fun onVaultSafRestoreTreePicked(treeUri: Uri) {
        val pending = pendingVaultSafRestore ?: return
        pendingVaultSafRestore = null
        val (entries, moveOut) = pending
        viewModelScope.launch {
            var successCount = 0
            var lastFailure: String? = null
            for (entry in entries) {
                when (
                    val res = repository.vault.restoreVaultEntry(
                        entry = entry,
                        destinationKind = VaultRestoreDestinationKind.SAF_FOLDER,
                        customSafTreeUri = treeUri,
                        moveOut = moveOut
                    )
                ) {
                    is VaultRestoreResult.Success -> successCount++
                    is VaultRestoreResult.Failure -> lastFailure = res.message
                }
            }
            val verb = if (moveOut) "Moved out" else "Restored copy of"
            val msg = if (lastFailure == null) {
                "$verb $successCount file(s) to selected folder."
            } else {
                "$verb $successCount/${entries.size}. $lastFailure"
            }
            _events.tryEmit(UiEvent.Snackbar(msg))
            runCatching {
                notificationManager.notifyFileOperationComplete(
                    title = "",
                    message = "",
                    isVaultTransfer = true,
                    failed = lastFailure != null
                )
            }
            refreshIndex()
        }
    }

    fun permanentlyDeleteVaultEntries(entries: List<VaultEntryMetadata>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            repository.vault.permanentlyDeleteEntries(entries.map { it.id }.toSet())
                .onSuccess { count ->
                    _events.tryEmit(UiEvent.Snackbar("Permanently deleted $count encrypted file(s) from Vault."))
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.Snackbar(err.message ?: "Delete failed"))
                }
        }
    }

    fun setVaultEnabled(enabled: Boolean) {
        if (!canAccessVaultSettings()) {
            _events.tryEmit(UiEvent.Snackbar("Authenticate to unlock Private Vault first."))
            return
        }
        if (!enabled) {
            requireFreshAuthForSensitiveAction(
                title = "Disable Private Vault",
                subtitle = "Confirm your identity to disable Vault protection",
                action = {
                    repository.vault.setVaultEnabledAuthorized(false)
                        .onSuccess {
                            clearSensitiveVaultUiState()
                            _events.tryEmit(UiEvent.Snackbar("Private Vault turned off. Your locked files are still safe."))
                            viewModelScope.launch { runCatching { notificationManager.notifyVaultSecurityConfigChanged() } }
                        }
                        .onFailure { err ->
                            _events.tryEmit(UiEvent.Snackbar(err.message ?: "Please unlock first."))
                        }
                }
            )
        } else {
            repository.vault.setVaultEnabledAuthorized(true)
                .onSuccess {
                    viewModelScope.launch { runCatching { notificationManager.notifyVaultSecurityConfigChanged() } }
                }
                .onFailure { err -> _events.tryEmit(UiEvent.Snackbar(err.message ?: "Authentication required.")) }
        }
    }

    fun setVaultPreferredAuthMethod(method: VaultAuthMethod) {
        requireFreshAuthForSensitiveAction(
            title = "Change Unlock Method",
            subtitle = "Confirm your identity to update authentication settings",
            action = {
                repository.vault.setPreferredAuthMethodAuthorized(method)
                    .onSuccess {
                        viewModelScope.launch { runCatching { notificationManager.notifyVaultAuthMethodUpdated() } }
                    }
                    .onFailure { err -> _events.tryEmit(UiEvent.Snackbar(err.message ?: "Authentication required.")) }
            }
        )
    }

    fun requestConfigureVaultPasscode(isPin: Boolean) {
        val label = if (isPin) "PIN" else "Password"
        requireFreshAuthForSensitiveAction(
            title = "Change Vault $label",
            subtitle = "Confirm your identity before setting a new custom $label",
            action = { _vaultSetupPasscodeIsPin.value = isPin }
        )
    }

    fun dismissConfigureVaultPasscode() {
        _vaultSetupPasscodeIsPin.value = null
    }

    fun saveVaultPasscode(isPin: Boolean, secret: CharArray) {
        _vaultSetupPasscodeIsPin.value = null
        viewModelScope.launch {
            val res = if (isPin) repository.vault.configureCustomPin(secret)
            else repository.vault.configureCustomPassword(secret)
            res.onSuccess {
                _events.tryEmit(UiEvent.Snackbar(if (isPin) "Custom Vault PIN saved." else "Custom Vault Password saved."))
                runCatching { notificationManager.notifyVaultAuthMethodUpdated() }
            }.onFailure { err ->
                _events.tryEmit(UiEvent.Snackbar(err.message ?: "Failed to save passcode"))
            }
        }
    }

    fun setVaultRequireAuthEveryTime(required: Boolean) {
        repository.vault.setRequireAuthEveryTimeAuthorized(required)
            .onFailure { err -> _events.tryEmit(UiEvent.Snackbar(err.message ?: "Authentication required.")) }
    }

    fun setVaultAutoLockTimeout(timeout: VaultAutoLockTimeout) {
        repository.vault.setAutoLockTimeoutAuthorized(timeout)
            .onFailure { err -> _events.tryEmit(UiEvent.Snackbar(err.message ?: "Authentication required.")) }
    }

    fun setVaultLockOnBackground(enabled: Boolean) {
        repository.vault.setLockOnBackgroundAuthorized(enabled)
            .onFailure { err -> _events.tryEmit(UiEvent.Snackbar(err.message ?: "Authentication required.")) }
    }

    fun setVaultHideFromRecents(enabled: Boolean) {
        repository.vault.setHideFromRecentsAuthorized(enabled)
            .onFailure { err -> _events.tryEmit(UiEvent.Snackbar(err.message ?: "Authentication required.")) }
    }

    fun setVaultStrictBiometricBinding(enabled: Boolean) {
        requireFreshAuthForSensitiveAction(
            title = "Update Biometric Lock",
            subtitle = "Confirm your lock to change fingerprint/face protection",
            action = {
                viewModelScope.launch {
                    repository.vault.setStrictKeystoreBiometricBinding(enabled)
                        .onSuccess {
                            _events.tryEmit(
                                UiEvent.Snackbar(
                                    if (enabled) "Strict fingerprint/face lock turned on."
                                    else "Strict fingerprint/face lock turned off."
                                )
                            )
                            runCatching { notificationManager.notifyVaultSecurityConfigChanged() }
                        }
                        .onFailure { err ->
                            _events.tryEmit(UiEvent.Snackbar(err.message ?: "Couldn't update that lock setting."))
                        }
                }
            }
        )
    }

    fun generateVaultRecoveryKey() {
        requireFreshAuthForSensitiveAction(
            title = "Generate Recovery Key",
            subtitle = "Confirm your identity to create or replace the recovery key",
            action = {
                viewModelScope.launch {
                    repository.vault.generateAndBindRecoveryKey()
                        .onSuccess { code ->
                            _generatedRecoveryKey.value = code
                            runCatching { notificationManager.notifyVaultRecoveryChanged() }
                        }
                        .onFailure { err -> _events.tryEmit(UiEvent.Snackbar(err.message ?: "Unable to generate Recovery Key.")) }
                }
            }
        )
    }

    fun resetVaultSecurityConfig() {
        requireFreshAuthForSensitiveAction(
            title = "Reset Security Configuration",
            subtitle = "Confirm your identity to reset Vault authentication settings",
            action = {
                viewModelScope.launch {
                    repository.vault.resetSecurityConfiguration()
                        .onSuccess {
                            _events.tryEmit(UiEvent.Snackbar("Vault security settings reset. Encrypted files remain preserved."))
                            runCatching { notificationManager.notifyVaultSecurityConfigChanged() }
                        }
                        .onFailure { err ->
                            _events.tryEmit(UiEvent.Snackbar(err.message ?: "Unable to reset security configuration."))
                        }
                }
            }
        )
    }

    fun permanentlyDeleteAllVaultContents() {
        requireFreshAuthForSensitiveAction(
            title = "Delete All Vault Contents",
            subtitle = "Confirm your identity to permanently destroy all encrypted files",
            action = {
                viewModelScope.launch {
                    repository.vault.permanentlyDeleteAllEntries()
                        .onSuccess { count ->
                            _events.tryEmit(UiEvent.Snackbar("Permanently deleted $count encrypted file(s) from Vault."))
                        }
                        .onFailure { err ->
                            _events.tryEmit(UiEvent.Snackbar(err.message ?: "Unable to delete Vault contents."))
                        }
                }
            }
        )
    }

    fun dismissGeneratedRecoveryKey() {
        _generatedRecoveryKey.value = null
    }

    fun clearVaultTempFiles() {
        viewModelScope.launch {
            val (count, bytes) = repository.vault.clearTempDecryptedFiles()
            _events.tryEmit(
                UiEvent.Snackbar(
                    if (count > 0) "Cleared $count temporary file(s) (${FileFormatUtils.formatBytes(bytes)})."
                    else "No temporary Vault files to clear."
                )
            )
        }
    }

    // ---- SMART NOTIFICATION ECOSYSTEM CONTROLS ----

    fun refreshNotificationStatuses() {
        runCatching {
            _areAppNotificationsEnabled.value = notificationManager.areAppNotificationsEnabled()
            _notificationChannelStatuses.value = notificationManager.getChannelStatuses()
        }
    }

    fun markNotificationPermissionPrompted() {
        viewModelScope.launch {
            appRef.notificationPreferences.markPermissionPrompted()
        }
    }

    fun setVaultAccessMethod(method: com.example.model.VaultAccessMethod) {
        viewModelScope.launch {
            repository.preferences.setVaultAccessMethod(method)
        }
    }

    fun setMasterNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            appRef.notificationPreferences.update { it.copy(allNotificationsEnabled = enabled) }
            if (!enabled) {
                notificationManager.cancelOptionalNotifications()
            }
            runCatching { NotificationScheduler.syncSchedule(appRef, enabled) }
            refreshNotificationStatuses()
        }
    }

    fun updateNotificationPrefs(transform: (NotificationPreferences) -> NotificationPreferences) {
        viewModelScope.launch {
            appRef.notificationPreferences.update(transform)
            refreshNotificationStatuses()
        }
    }

    fun setNotificationHistoryFilter(category: NotificationCategory?) {
        _notificationHistoryFilter.value = category
    }

    fun setNotificationHistorySort(sort: NotificationHistorySort) {
        _notificationHistorySort.value = sort
    }

    fun openNotificationHistoryForCategory(category: NotificationCategory?) {
        _notificationHistoryFilter.value = category
    }

    fun markNotificationRead(id: Long) {
        viewModelScope.launch {
            repository.markNotificationRead(id)
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            repository.markAllNotificationsRead()
        }
    }

    fun deleteNotificationHistory(id: Long) {
        viewModelScope.launch {
            repository.deleteNotificationHistory(id)
        }
    }

    fun clearNotificationHistory() {
        viewModelScope.launch {
            repository.clearNotificationHistory()
            _events.tryEmit(UiEvent.Snackbar("Notification history cleared."))
        }
    }

    fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val route = intent.getStringExtra(SlydeNotificationManager.EXTRA_NOTIFICATION_ROUTE)
        val action = intent.getStringExtra(SlydeNotificationManager.EXTRA_NOTIFICATION_ACTION)
        val historyId = intent.getLongExtra(SlydeNotificationManager.EXTRA_NOTIFICATION_HISTORY_ID, 0L)
        if (historyId > 0L) {
            markNotificationRead(historyId)
        }
        if (!route.isNullOrBlank()) {
            _pendingNotificationRoute.value = route
            intent.removeExtra(SlydeNotificationManager.EXTRA_NOTIFICATION_ROUTE)
        }
        if (action == SlydeNotificationManager.ACTION_RETRY_FAILED_BIN) {
            intent.removeExtra(SlydeNotificationManager.EXTRA_NOTIFICATION_ACTION)
            retryFailedBinDeletions()
        }
    }

    fun consumePendingNotificationRoute() {
        _pendingNotificationRoute.value = null
    }

    fun checkForAppUpdatesOnLaunch() {
        if (!appUpdateManager.shouldRunAutoCheck()) return
        viewModelScope.launch {
            appUpdateManager.checkForUpdates(manual = false)
        }
    }

    fun checkForAppUpdates(manual: Boolean = true) {
        viewModelScope.launch {
            appUpdateManager.checkForUpdates(manual)
        }
    }

    fun downloadAppUpdate(release: GithubReleaseInfo) {
        appUpdateManager.startDownload(release)
    }

    fun cancelAppUpdateDownload() {
        appUpdateManager.cancelDownload()
    }

    fun retryAppUpdateDownload() {
        appUpdateManager.retryDownload()
    }

    fun installVerifiedAppUpdate(release: GithubReleaseInfo, apkFile: java.io.File) {
        viewModelScope.launch {
            appUpdateManager.installVerifiedUpdate(release, apkFile)
        }
    }

    fun recheckAppUpdateInstallPermission() {
        viewModelScope.launch {
            appUpdateManager.recheckInstallPermissionAndContinue()
        }
    }

    fun createAppUpdateUnknownSourcesIntent(): Intent =
        appUpdateManager.createUnknownSourcesSettingsIntent()

    fun resetAppUpdateState() {
        appUpdateManager.resetState()
    }
}

