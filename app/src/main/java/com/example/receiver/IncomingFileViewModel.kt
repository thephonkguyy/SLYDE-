package com.example.receiver

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.UniversalFilesApp
import com.example.data.installer.PackageInstallEvents
import com.example.data.installer.PackageInstallManager
import com.example.data.installer.PackageInstallState
import com.example.data.storage.ArchiveEngine
import com.example.data.storage.FileSystemRepository
import com.example.model.AppSettings
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.vault.KeyInvalidatedException
import com.example.vault.VaultAuthMethod
import com.example.vault.VaultBiometricHelper
import com.example.vault.VaultLockResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Arrays
import java.util.Locale

sealed interface IncomingUiEvent {
    data class Snackbar(val message: String) : IncomingUiEvent
    data class LaunchSystemVaultAuth(
        val title: String,
        val subtitle: String,
        val method: VaultAuthMethod,
        val allowPasscodeFallback: Boolean
    ) : IncomingUiEvent
    data class OpenInSylde(val uris: List<Uri>, val activeIndex: Int) : IncomingUiEvent
}

data class IncomingVaultPasscodePrompt(
    val item: FileItem,
    val isPin: Boolean
)

data class IncomingSessionState(
    val isResolving: Boolean = true,
    val items: List<IncomingResolvedEntry> = emptyList(),
    val activeIndex: Int = 0,
    val subPreviewEntry: IncomingResolvedEntry? = null,
    val fatalError: String? = null,
    val livePhotoMotionActive: Boolean = false,
    val showInfoSheet: Boolean = false,
    val showSaveSheet: Boolean = false,
    val isSaving: Boolean = false,
    val isVaultBusy: Boolean = false,
    val passcodePrompt: IncomingVaultPasscodePrompt? = null,
    val vaultAuthError: String? = null,
    val showRecoveryDialog: Boolean = false
) {
    val activeEntry: IncomingResolvedEntry?
        get() = subPreviewEntry ?: items.getOrNull(activeIndex)
}

class IncomingFileViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as UniversalFilesApp
    val fileSystem: FileSystemRepository = app.fileSystem
    private val vaultRepository by lazy { app.vaultRepository }
    val packageInstallManager = PackageInstallManager(application)
    val packageInstallState: StateFlow<PackageInstallState> = packageInstallManager.state

    val settings: StateFlow<AppSettings> = app.preferences.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )

    private val _uiState = MutableStateFlow(IncomingSessionState())
    val uiState: StateFlow<IncomingSessionState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<IncomingUiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    private var pendingVaultItem: FileItem? = null

    init {
        viewModelScope.launch {
            PackageInstallEvents.events.collect { event ->
                packageInstallManager.onSessionEvent(event)
            }
        }
    }

    override fun onCleared() {
        packageInstallManager.dismiss()
        super.onCleared()
    }

    fun loadFromIntent(intent: Intent?) {
        val uris = IncomingFileResolver.extractIncomingUris(intent)
        if (uris.isEmpty()) {
            _uiState.value = IncomingSessionState(
                isResolving = false,
                items = emptyList(),
                fatalError = "No shared file or URI was provided to open."
            )
            return
        }

        _uiState.update {
            it.copy(
                isResolving = true,
                fatalError = null,
                subPreviewEntry = null,
                livePhotoMotionActive = false
            )
        }

        viewModelScope.launch {
            val resolved = IncomingFileResolver.resolveAll(getApplication(), intent)
            if (resolved.isEmpty()) {
                _uiState.value = IncomingSessionState(
                    isResolving = false,
                    items = emptyList(),
                    fatalError = "Unable to access the shared file."
                )
                return@launch
            }

            _uiState.update {
                it.copy(
                    isResolving = false,
                    items = resolved,
                    activeIndex = 0,
                    fatalError = null
                )
            }

            // Load secondary EXIF/codec metadata asynchronously AFTER first frame renders
            loadMetadataForIndex(0)
        }
    }

    fun selectIndex(index: Int) {
        val current = _uiState.value
        if (index !in current.items.indices) return
        _uiState.update {
            it.copy(
                activeIndex = index,
                subPreviewEntry = null,
                livePhotoMotionActive = false
            )
        }
        loadMetadataForIndex(index)
    }

    fun selectItemByUri(uri: Uri) {
        val idx = _uiState.value.items.indexOfFirst { it.uri == uri }
        if (idx >= 0) selectIndex(idx)
    }

    fun nextItem() {
        val current = _uiState.value
        if (current.activeIndex < current.items.lastIndex) {
            selectIndex(current.activeIndex + 1)
        }
    }

    fun previousItem() {
        val current = _uiState.value
        if (current.activeIndex > 0) {
            selectIndex(current.activeIndex - 1)
        }
    }

    fun toggleLivePhotoMotion() {
        val entry = _uiState.value.items.getOrNull(_uiState.value.activeIndex) ?: return
        if (entry.livePhotoVideoUri == null) return
        _uiState.update { it.copy(livePhotoMotionActive = !it.livePhotoMotionActive) }
    }

    fun setShowInfoSheet(show: Boolean) {
        _uiState.update { it.copy(showInfoSheet = show) }
    }

    fun setShowSaveSheet(show: Boolean) {
        _uiState.update { it.copy(showSaveSheet = show) }
    }

    fun dismissSubPreview() {
        _uiState.update { it.copy(subPreviewEntry = null) }
    }

    fun previewArchiveEntry(archiveItem: FileItem, entryName: String) {
        viewModelScope.launch {
            ArchiveEngine.extractSingleEntryToCache(
                context = getApplication(),
                archiveUri = archiveItem.uri,
                archiveName = archiveItem.name,
                entryName = entryName,
                fileSystemRepo = fileSystem
            ).onSuccess { extractedItem ->
                val resolved = IncomingFileResolver.resolveSingleUri(
                    context = getApplication(),
                    uri = extractedItem.uri,
                    index = 0,
                    fallbackMime = extractedItem.mimeType
                )
                _uiState.update { it.copy(subPreviewEntry = resolved) }
            }.onFailure { err ->
                _events.tryEmit(IncomingUiEvent.Snackbar(err.message ?: "Unable to preview archive entry"))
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
                val msg = if (res.skippedCount > 0) {
                    "Extracted ${res.extractedCount} file(s) (${res.skippedCount} unsafe path(s) skipped)"
                } else {
                    "Extracted ${res.extractedCount} file(s) to ${destDir.name}"
                }
                _events.tryEmit(IncomingUiEvent.Snackbar(msg))
            }.onFailure { err ->
                _events.tryEmit(IncomingUiEvent.Snackbar(err.message ?: "Extraction failed"))
            }
        }
    }

    fun extractArchiveToSafTree(archiveItem: FileItem, treeUri: Uri, selectedEntries: Set<String>?) {
        viewModelScope.launch {
            ArchiveEngine.extractToSafTree(
                context = getApplication(),
                archiveUri = archiveItem.uri,
                archiveName = archiveItem.name,
                treeUri = treeUri,
                selectedEntryNames = selectedEntries
            ).onSuccess { res ->
                _events.tryEmit(IncomingUiEvent.Snackbar("Extracted ${res.extractedCount} file(s) to ${res.destinationLabel}"))
            }.onFailure { err ->
                _events.tryEmit(IncomingUiEvent.Snackbar(err.message ?: "Couldn't unpack this file."))
            }
        }
    }

    private fun loadMetadataForIndex(index: Int) {
        val target = _uiState.value.items.getOrNull(index) ?: return
        if (target.isMetadataLoaded || !target.isReadable) return
        viewModelScope.launch {
            val meta = IncomingFileResolver.loadExtendedMetadataAsync(getApplication(), target)
            _uiState.update { state ->
                val updated = state.items.mapIndexed { idx, entry ->
                    if (idx == index && entry.uri == target.uri) {
                        val updatedItem = if (meta.resolution != null && entry.item.resolutionLabel.isEmpty()) {
                            val parts = meta.resolution.split('x')
                            val w = parts.getOrNull(0)?.toIntOrNull() ?: 0
                            val h = parts.getOrNull(1)?.toIntOrNull() ?: 0
                            entry.item.copy(width = w, height = h)
                        } else {
                            entry.item
                        }
                        entry.copy(
                            item = updatedItem,
                            extendedMetadata = meta,
                            isMetadataLoaded = true
                        )
                    } else entry
                }
                state.copy(items = updated)
            }
        }
    }

    fun getQuickAccessRoots(): List<Pair<String, File>> = fileSystem.getQuickAccessRoots()

    fun saveActiveToLocalFolder(destDir: File) {
        val entry = _uiState.value.activeEntry ?: return
        if (!entry.isReadable) {
            _events.tryEmit(IncomingUiEvent.Snackbar("Cannot save unreadable file."))
            return
        }
        _uiState.update { it.copy(showSaveSheet = false, isSaving = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!destDir.exists()) destDir.mkdirs()
                    if (!destDir.isDirectory || !destDir.canWrite()) {
                        error("Can't save to '${destDir.name}' yet. Pick a folder instead.")
                    }
                    val targetName = buildSafeSaveFileName(entry)
                    val targetFile = fileSystem.resolveUniqueFile(destDir, targetName)
                    val resolver = getApplication<Application>().contentResolver
                    val input = resolver.openInputStream(entry.uri)
                        ?: error("Unable to open shared file stream.")
                    try {
                        input.use { inp ->
                            FileOutputStream(targetFile).use { out ->
                                inp.copyTo(out, bufferSize = 64 * 1024)
                            }
                        }
                    } catch (e: Exception) {
                        targetFile.delete()
                        throw e
                    }
                    targetFile
                }
            }
            _uiState.update { it.copy(isSaving = false) }
            result.onSuccess { savedFile ->
                _events.tryEmit(IncomingUiEvent.Snackbar("Saved copy to ${savedFile.parentFile?.name ?: "folder"}/${savedFile.name}"))
                runCatching {
                    val nm = (getApplication<Application>() as UniversalFilesApp).notificationManager
                    nm.notifyFileOperationComplete(
                        title = "Shared file saved.",
                        message = "Saved a copy to ${savedFile.parentFile?.name ?: "storage"}.",
                        isSaveAction = true
                    )
                }
            }.onFailure { err ->
                _events.tryEmit(IncomingUiEvent.Snackbar(err.message ?: "Failed to save copy"))
                runCatching {
                    val nm = (getApplication<Application>() as UniversalFilesApp).notificationManager
                    nm.notifyFileOperationComplete(
                        title = "Save failed.",
                        message = "Unable to save shared file to the selected folder.",
                        isSaveAction = true,
                        failed = true
                    )
                }
            }
        }
    }

    fun saveActiveToSafTree(treeUri: Uri) {
        val entry = _uiState.value.activeEntry ?: return
        if (!entry.isReadable) {
            _events.tryEmit(IncomingUiEvent.Snackbar("Cannot save unreadable file."))
            return
        }
        _uiState.update { it.copy(showSaveSheet = false, isSaving = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = getApplication<Application>()
                    val rootDoc = DocumentFile.fromTreeUri(ctx, treeUri)
                        ?: error("Couldn't access that folder.")
                    if (!rootDoc.canWrite()) error("Write permission missing for selected folder.")
                    val desired = buildSafeSaveFileName(entry)
                    val existingNames = rootDoc.listFiles().mapNotNull { it.name }.toSet()
                    val uniqueName = resolveUniqueName(existingNames, desired)
                    val mime = entry.detected.detectedMimeType.ifBlank { entry.item.mimeType }
                    val created = rootDoc.createFile(mime, uniqueName)
                        ?: error("Destination folder refused creating $uniqueName")
                    val resolver = ctx.contentResolver
                    try {
                        val inp = resolver.openInputStream(entry.uri)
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
            _uiState.update { it.copy(isSaving = false) }
            result.onSuccess { label ->
                _events.tryEmit(IncomingUiEvent.Snackbar("Saved copy to $label"))
                runCatching {
                    val nm = (getApplication<Application>() as UniversalFilesApp).notificationManager
                    nm.notifyFileOperationComplete(
                        title = "Shared file saved.",
                        message = "Saved a copy to ${label.substringBefore('/')}.",
                        isSaveAction = true
                    )
                }
            }.onFailure { err ->
                _events.tryEmit(IncomingUiEvent.Snackbar(err.message ?: "Couldn't save a copy to that folder."))
                runCatching {
                    val nm = (getApplication<Application>() as UniversalFilesApp).notificationManager
                    nm.notifyFileOperationComplete(
                        title = "Save failed.",
                        message = "Unable to save shared file to the selected folder.",
                        isSaveAction = true,
                        failed = true
                    )
                }
            }
        }
    }

    fun requestAddToPrivateVault() {
        val entry = _uiState.value.activeEntry ?: return
        if (!entry.isReadable) {
            _events.tryEmit(IncomingUiEvent.Snackbar("Can't lock this file right now."))
            return
        }
        val vs = vaultRepository.settings.value
        if (!vs.vaultEnabled) {
            _events.tryEmit(IncomingUiEvent.Snackbar("Private Vault is disabled in Settings."))
            return
        }

        val caps = VaultBiometricHelper.inspectCapabilities(getApplication())
        val method = vs.preferredAuthMethod
        val (supported, reason) = VaultBiometricHelper.isMethodSupported(method, vs, caps)

        pendingVaultItem = entry.item

        if (!supported) {
            when {
                vs.customPinConfigured -> {
                    _uiState.update {
                        it.copy(
                            passcodePrompt = IncomingVaultPasscodePrompt(entry.item, isPin = true),
                            vaultAuthError = null
                        )
                    }
                }
                vs.customPasswordConfigured -> {
                    _uiState.update {
                        it.copy(
                            passcodePrompt = IncomingVaultPasscodePrompt(entry.item, isPin = false),
                            vaultAuthError = null
                        )
                    }
                }
                caps.hasAnySystemLock -> {
                    _events.tryEmit(
                        IncomingUiEvent.LaunchSystemVaultAuth(
                            title = "Add to Private Vault",
                            subtitle = "Unlock to save a private copy of ${entry.item.name}.",
                            method = VaultAuthMethod.DEVICE_DEFAULT,
                            allowPasscodeFallback = false
                        )
                    )
                }
                else -> {
                    pendingVaultItem = null
                    _events.tryEmit(
                        IncomingUiEvent.Snackbar(
                            reason ?: "Set a screen lock or configure a Custom Vault PIN inside SLYDE Settings."
                        )
                    )
                }
            }
            return
        }

        when (method) {
            VaultAuthMethod.CUSTOM_PIN -> {
                _uiState.update {
                    it.copy(
                        passcodePrompt = IncomingVaultPasscodePrompt(entry.item, isPin = true),
                        vaultAuthError = null
                    )
                }
            }
            VaultAuthMethod.CUSTOM_PASSWORD -> {
                _uiState.update {
                    it.copy(
                        passcodePrompt = IncomingVaultPasscodePrompt(entry.item, isPin = false),
                        vaultAuthError = null
                    )
                }
            }
            else -> {
                val hasCustomFallback = vs.customPinConfigured || vs.customPasswordConfigured
                _events.tryEmit(
                    IncomingUiEvent.LaunchSystemVaultAuth(
                        title = "Add to Private Vault",
                        subtitle = "Unlock to lock a copy of ${entry.item.name} in your Vault.",
                        method = method,
                        allowPasscodeFallback = hasCustomFallback
                    )
                )
            }
        }
    }

    fun onSystemVaultAuthSucceeded() {
        val target = pendingVaultItem ?: return
        pendingVaultItem = null
        executeCopyToVault(target, sessionSecret = null)
    }

    fun onSystemVaultAuthFailed(reason: String) {
        pendingVaultItem = null
        _events.tryEmit(IncomingUiEvent.Snackbar(reason))
    }

    fun onSystemVaultAuthFallbackRequested() {
        val target = pendingVaultItem ?: return
        val vs = vaultRepository.settings.value
        val usePin = vs.customPinConfigured
        if (!usePin && !vs.customPasswordConfigured) {
            pendingVaultItem = null
            _events.tryEmit(IncomingUiEvent.Snackbar("No custom Vault passcode configured."))
            return
        }
        _uiState.update {
            it.copy(
                passcodePrompt = IncomingVaultPasscodePrompt(target, isPin = usePin),
                vaultAuthError = null
            )
        }
    }

    fun dismissPasscodePrompt() {
        pendingVaultItem = null
        _uiState.update { it.copy(passcodePrompt = null, vaultAuthError = null) }
    }

    fun submitVaultPasscode(secret: CharArray) {
        val prompt = _uiState.value.passcodePrompt ?: run {
            Arrays.fill(secret, '\u0000')
            return
        }
        viewModelScope.launch {
            val unlockRes = if (prompt.isPin) {
                vaultRepository.unlockWithCustomPin(secret.copyOf())
            } else {
                vaultRepository.unlockWithCustomPassword(secret.copyOf())
            }
            unlockRes.onSuccess {
                _uiState.update { it.copy(passcodePrompt = null, vaultAuthError = null) }
                pendingVaultItem = null
                executeCopyToVault(prompt.item, secret)
            }.onFailure { err ->
                Arrays.fill(secret, '\u0000')
                _uiState.update { it.copy(vaultAuthError = err.message ?: "Incorrect passcode") }
            }
        }
    }

    fun openRecoveryDialog() {
        _uiState.update { it.copy(showRecoveryDialog = true, vaultAuthError = null) }
    }

    fun dismissRecoveryDialog() {
        _uiState.update { it.copy(showRecoveryDialog = false, vaultAuthError = null) }
    }

    fun submitRecoveryKey(code: String) {
        viewModelScope.launch {
            vaultRepository.recoverWithRecoveryKey(code)
                .onSuccess {
                    val target = pendingVaultItem
                    pendingVaultItem = null
                    _uiState.update {
                        it.copy(
                            showRecoveryDialog = false,
                            passcodePrompt = null,
                            vaultAuthError = null
                        )
                    }
                    if (target != null) {
                        executeCopyToVault(target, sessionSecret = null)
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(vaultAuthError = err.message ?: "Invalid recovery key") }
                }
        }
    }

    private fun executeCopyToVault(item: FileItem, sessionSecret: CharArray?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isVaultBusy = true) }
            try {
                val res = vaultRepository.lockIncomingCopyIntoVault(item, sessionSecret)
                when (res) {
                    is VaultLockResult.SuccessVerified,
                    is VaultLockResult.SuccessOriginalRemains -> {
                        _events.tryEmit(IncomingUiEvent.Snackbar("Secured copy of ${item.name} in Private Vault"))
                        runCatching {
                            (getApplication<Application>() as UniversalFilesApp).notificationManager
                                .notifyFileOperationComplete(
                                    title = "",
                                    message = "",
                                    isVaultTransfer = true
                                )
                        }
                    }
                    is VaultLockResult.DuplicateAlreadyInVault -> {
                        _events.tryEmit(IncomingUiEvent.Snackbar("Already secured in Private Vault (${res.existingName})"))
                    }
                    is VaultLockResult.PendingSystemDelete -> {
                        _events.tryEmit(IncomingUiEvent.Snackbar("Secured copy in Private Vault"))
                        runCatching {
                            (getApplication<Application>() as UniversalFilesApp).notificationManager
                                .notifyFileOperationComplete(
                                    title = "",
                                    message = "",
                                    isVaultTransfer = true
                                )
                        }
                    }
                    is VaultLockResult.Failure -> {
                        val isInvalidated = res.message.contains("invalidated", ignoreCase = true)
                        if (isInvalidated && vaultRepository.settings.value.recoveryKeyConfigured) {
                            _uiState.update { it.copy(showRecoveryDialog = true, vaultAuthError = res.message) }
                        } else {
                            _events.tryEmit(IncomingUiEvent.Snackbar(res.message))
                        }
                        runCatching {
                            (getApplication<Application>() as UniversalFilesApp).notificationManager
                                .notifyFileOperationComplete(
                                    title = "",
                                    message = "",
                                    isVaultTransfer = true,
                                    failed = true
                                )
                        }
                    }
                }
            } catch (e: KeyInvalidatedException) {
                if (vaultRepository.settings.value.recoveryKeyConfigured) {
                    _uiState.update { it.copy(showRecoveryDialog = true, vaultAuthError = e.message) }
                } else {
                    _events.tryEmit(IncomingUiEvent.Snackbar(e.message ?: "Vault keystore invalidated."))
                }
            } finally {
                sessionSecret?.let { Arrays.fill(it, '\u0000') }
                _uiState.update { it.copy(isVaultBusy = false) }
            }
        }
    }

    fun shareActiveItem() {
        val entry = _uiState.value.activeEntry ?: return
        if (!fileSystem.shareItems(listOf(entry.item))) {
            _events.tryEmit(IncomingUiEvent.Snackbar("Unable to share this file."))
        }
    }

    fun inspectApkPackage(item: FileItem) {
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
        if (!packageInstallManager.launchNativeApkInstallerIntent(item, metadata)) {
            _events.tryEmit(IncomingUiEvent.Snackbar("Could not open Android's package installer."))
        }
    }

    fun recheckPackageInstallPermission() {
        packageInstallManager.recheckInstallPermission()
    }

    fun createUnknownSourcesSettingsIntent(): Intent =
        packageInstallManager.createUnknownSourcesSettingsIntent()

    fun launchInstalledApp(packageName: String) {
        packageInstallManager.launchInstalledApp(packageName)
            .onFailure { err ->
                _events.tryEmit(IncomingUiEvent.Snackbar(err.message ?: "Unable to open installed app."))
            }
    }

    fun openAppInfoSettings(packageName: String) {
        if (!packageInstallManager.openAppInfoSettings(packageName)) {
            _events.tryEmit(IncomingUiEvent.Snackbar("Unable to open Android App Info."))
        }
    }

    fun launchUninstallApp(packageName: String) {
        if (!packageInstallManager.launchUninstallIntent(packageName)) {
            _events.tryEmit(IncomingUiEvent.Snackbar("Unable to launch Android uninstall dialog."))
        }
    }

    fun openActiveExternally() {
        val entry = _uiState.value.activeEntry ?: return
        if (entry.isApkPackage) {
            _events.tryEmit(
                IncomingUiEvent.Snackbar("Tap Install to launch Android's official package confirmation dialog.")
            )
            return
        }
        if (!fileSystem.openExternally(entry.item)) {
            _events.tryEmit(IncomingUiEvent.Snackbar("No compatible external app found to open ${entry.item.name}"))
        }
    }

    fun openInSyldeMainApp() {
        val state = _uiState.value
        val validUris = state.items.filter { it.isReadable }.map { it.uri }
        if (validUris.isEmpty()) return
        val activeUri = state.items.getOrNull(state.activeIndex)?.uri
        val idx = validUris.indexOf(activeUri).coerceAtLeast(0)
        _events.tryEmit(IncomingUiEvent.OpenInSylde(validUris, idx))
    }

    private fun buildSafeSaveFileName(entry: IncomingResolvedEntry): String {
        val baseName = IncomingFileResolver.sanitizeUntrustedFileName(entry.item.name, entry.index)
        val hasExt = FileFormatUtils.extractExtension(baseName).isNotEmpty()
        if (hasExt) return baseName
        val detectedExt = entry.item.extension.ifBlank {
            entry.detected.formatLabel.lowercase(Locale.ROOT).takeIf { it != "unknown" && it != "empty" }.orEmpty()
        }
        return if (detectedExt.isNotBlank()) "$baseName.$detectedExt" else baseName
    }

    private fun resolveUniqueName(existingNames: Set<String>, desired: String): String {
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
}
