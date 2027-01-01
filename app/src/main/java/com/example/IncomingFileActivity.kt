package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.FileItem
import com.example.receiver.IncomingFileResolver
import com.example.receiver.IncomingFileViewModel
import com.example.receiver.IncomingUiEvent
import com.example.ui.screens.IncomingFileScreen
import com.example.ui.theme.SlydeFixTheme
import com.example.vault.VaultBiometricHelper
import androidx.compose.material3.SnackbarHostState

/**
 * Lightweight, zero-delay entry activity for Android Sharesheet (ACTION_SEND,
 * ACTION_SEND_MULTIPLE) and ACTION_VIEW intents. Opens directly into the
 * appropriate viewer without splash, onboarding, or background storage scans.
 */
class IncomingFileActivity : FragmentActivity() {

    private var attachedViewModel: IncomingFileViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val viewModel: IncomingFileViewModel = viewModel()
            attachedViewModel = viewModel

            LaunchedEffect(Unit) {
                viewModel.loadFromIntent(intent)
            }

            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val apkInstallState by viewModel.packageInstallState.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }
            var pendingArchiveExtract by remember { mutableStateOf<Pair<FileItem, Set<String>?>?>(null) }

            val activeIncomingEntry = state.activeEntry
            LaunchedEffect(activeIncomingEntry?.item?.uri, activeIncomingEntry?.isApkPackage) {
                if (activeIncomingEntry != null && activeIncomingEntry.isApkPackage && activeIncomingEntry.isReadable) {
                    viewModel.inspectApkPackage(activeIncomingEntry.item)
                }
            }

            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = false
                    controller.isAppearanceLightNavigationBars = false
                }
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

            val safSaveTreeLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri: Uri? ->
                if (uri != null) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }
                    viewModel.saveActiveToSafTree(uri)
                }
            }

            val unknownSourcesLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) {
                viewModel.recheckPackageInstallPermission()
            }

            val archiveSafDestLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri: Uri? ->
                val req = pendingArchiveExtract
                pendingArchiveExtract = null
                if (uri != null && req != null) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }
                    viewModel.extractArchiveToSafTree(req.first, uri, req.second)
                }
            }

            LaunchedEffect(Unit) {
                viewModel.events.collect { event ->
                    when (event) {
                        is IncomingUiEvent.Snackbar -> snackbarHostState.showSnackbar(event.message)
                        is IncomingUiEvent.LaunchSystemVaultAuth -> {
                            VaultBiometricHelper.authenticateWithSystem(
                                activity = this@IncomingFileActivity,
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
                        is IncomingUiEvent.OpenInSylde -> {
                            val mainIntent = Intent(this@IncomingFileActivity, MainActivity::class.java).apply {
                                action = if (event.uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_VIEW
                                data = event.uris.getOrNull(event.activeIndex) ?: event.uris.firstOrNull()
                                putExtra(IncomingFileResolver.EXTRA_OPEN_FROM_INCOMING, true)
                                putExtra(IncomingFileResolver.EXTRA_INCOMING_ACTIVE_INDEX, event.activeIndex)
                                putParcelableArrayListExtra(
                                    IncomingFileResolver.EXTRA_INCOMING_URIS,
                                    ArrayList(event.uris)
                                )
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(mainIntent)
                            finish()
                        }
                    }
                }
            }

            SlydeFixTheme(
                themeMode = settings.themeMode,
                accentPreset = settings.accentPreset,
                glassIntensity = settings.glassIntensity,
                cardDensity = settings.cardDensity,
                liquidGlassEnabled = settings.liquidGlassEnabled
            ) {
                IncomingFileScreen(
                    state = state,
                    settings = settings,
                    fileSystemRepo = viewModel.fileSystem,
                    localQuickRoots = remember { viewModel.getQuickAccessRoots() },
                    snackbarHostState = snackbarHostState,
                    onClose = { finish() },
                    onDismissSubPreview = { viewModel.dismissSubPreview() },
                    onPreviousItem = { viewModel.previousItem() },
                    onNextItem = { viewModel.nextItem() },
                    onSelectItem = { item -> viewModel.selectItemByUri(item.uri) },
                    onToggleLivePhoto = { viewModel.toggleLivePhotoMotion() },
                    onOpenInSylde = { viewModel.openInSyldeMainApp() },
                    onOpenSaveSheet = { viewModel.setShowSaveSheet(true) },
                    onDismissSaveSheet = { viewModel.setShowSaveSheet(false) },
                    onSaveToLocalFolder = { dir -> viewModel.saveActiveToLocalFolder(dir) },
                    onPickSafSaveFolder = { safSaveTreeLauncher.launch(null) },
                    onRequestAddToVault = { viewModel.requestAddToPrivateVault() },
                    onShare = { viewModel.shareActiveItem() },
                    onShowInfo = { viewModel.setShowInfoSheet(true) },
                    onDismissInfo = { viewModel.setShowInfoSheet(false) },
                    onOpenExternally = { viewModel.openActiveExternally() },
                    onPreviewArchiveEntry = { arch, entryName -> viewModel.previewArchiveEntry(arch, entryName) },
                    onExtractArchiveToLocalDir = { arch, dir, sel -> viewModel.extractArchiveToLocalDir(arch, dir, sel) },
                    onPickArchiveSafDest = { arch, sel ->
                        pendingArchiveExtract = arch to sel
                        archiveSafDestLauncher.launch(null)
                    },
                    onDismissPasscodePrompt = { viewModel.dismissPasscodePrompt() },
                    onSubmitPasscode = { chars -> viewModel.submitVaultPasscode(chars) },
                    onOpenRecoveryFromUnlock = { viewModel.openRecoveryDialog() },
                    onDismissRecoveryDialog = { viewModel.dismissRecoveryDialog() },
                    onSubmitRecoveryKey = { code -> viewModel.submitRecoveryKey(code) },
                    apkInstallState = apkInstallState,
                    onApkInstallClick = { viewModel.startPackageInstall() },
                    onApkNativeInstallClick = { viewModel.launchNativeApkInstall() },
                    onApkRequestInstallPermission = {
                        runCatching {
                            unknownSourcesLauncher.launch(viewModel.createUnknownSourcesSettingsIntent())
                        }
                    },
                    onApkRetryInspectPackage = {
                        activeIncomingEntry?.let { viewModel.inspectApkPackage(it.item) }
                    },
                    onApkOpenInstalledApp = { pkg ->
                        viewModel.launchInstalledApp(pkg.orEmpty())
                    },
                    onApkOpenAppInfo = { pkg -> viewModel.openAppInfoSettings(pkg) },
                    onApkUninstallApp = { pkg -> viewModel.launchUninstallApp(pkg) },
                    onApkShareRebuiltFile = { file ->
                        val item = viewModel.fileSystem.fileToItem(file)
                        viewModel.fileSystem.shareItems(listOf(item))
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        attachedViewModel?.loadFromIntent(intent)
    }
}
