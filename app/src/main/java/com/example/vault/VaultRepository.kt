package com.example.vault

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.data.storage.FileSystemRepository
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Arrays
import java.util.UUID

class VaultRepository(
    context: Context,
    private val fileSystemRepo: FileSystemRepository,
    private val keystoreBridge: VaultKeystoreBridge = AndroidKeystoreBridge()
) {
    private val appContext = context.applicationContext
    val preferences = VaultPreferences(appContext)
    val settings: StateFlow<VaultSettings> = preferences.settingsFlow

    private val vaultRootDir: File by lazy {
        File(appContext.filesDir, "sylde_vault").apply {
            mkdirs()
            File(this, ".nomedia").apply { if (!exists()) runCatching { createNewFile() } }
        }
    }
    private val blobsDir: File by lazy { File(vaultRootDir, "blobs").apply { mkdirs() } }
    private val metaDir: File by lazy { File(vaultRootDir, "meta").apply { mkdirs() } }
    private val indexFile: File by lazy { File(metaDir, "vault_index.enc") }
    private val tempDecryptedDir: File by lazy {
        File(appContext.cacheDir, "sylde_vault_tmp").apply {
            mkdirs()
            File(this, ".nomedia").apply { if (!exists()) runCatching { createNewFile() } }
        }
    }

    private val vaultMutex = Mutex()
    private var activeVrk: ByteArray? = null
    private var lastUnlockTimeMillis: Long = 0L

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _entries = MutableStateFlow<List<VaultEntryMetadata>>(emptyList())
    val entries: StateFlow<List<VaultEntryMetadata>> = _entries.asStateFlow()

    private val _securityStatus = MutableStateFlow(VaultSecurityStatus())
    val securityStatus: StateFlow<VaultSecurityStatus> = _securityStatus.asStateFlow()

    private fun currentKeystoreAlias(): String {
        return if (settings.value.strictKeystoreBiometricBinding) {
            ALIAS_STRICT_BIOMETRIC
        } else {
            ALIAS_STANDARD
        }
    }

    suspend fun refreshSecurityStatus(
        biometricsStrongAvailable: Boolean = _securityStatus.value.biometricsStrongAvailable,
        deviceCredentialAvailable: Boolean = _securityStatus.value.deviceCredentialAvailable,
        biometricStatusMessage: String = _securityStatus.value.biometricStatusMessage
    ) = withContext(Dispatchers.IO) {
        val alias = preferences.getKeystoreWrappedVrk()?.keyAlias ?: currentKeystoreAlias()
        val hw = keystoreBridge.inspectKeyStatus(alias)
        val blobFiles = blobsDir.listFiles()?.filter { it.isFile && it.name.endsWith(".senc") }.orEmpty()
        val tempFiles = tempDecryptedDir.listFiles()?.filter { it.isFile && it.name != ".nomedia" }.orEmpty()
        _securityStatus.value = VaultSecurityStatus(
            keyHardwareLevel = hw.levelLabel,
            isStrongBoxBacked = hw.isStrongBoxBacked,
            isInsideSecureHardware = hw.isInsideSecureHardware,
            keystoreKeyHealthy = hw.healthy,
            keystoreInvalidatedError = hw.errorReason,
            biometricsStrongAvailable = biometricsStrongAvailable,
            deviceCredentialAvailable = deviceCredentialAvailable,
            biometricStatusMessage = biometricStatusMessage,
            encryptedItemCount = blobFiles.size,
            encryptedTotalBytes = blobFiles.sumOf { it.length() },
            tempDecryptedFileCount = tempFiles.size,
            tempDecryptedBytes = tempFiles.sumOf { it.length() }
        )
    }

    suspend fun initializeOrUnlockWithKeystore(): Result<Unit> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            runCatching {
                val vrk = obtainOrCreateVrkViaKeystore().getOrThrow()
                setUnlockedWithVrk(vrk)
            }.also {
                refreshSecurityStatus()
            }
        }
    }

    suspend fun unlockWithCustomPin(pin: CharArray): Result<Unit> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            val slot = preferences.getCustomPinSlot()
                ?: return@withLock Result.failure(IllegalStateException("No custom Vault PIN configured"))
            VaultCryptoEngine.unwrapVrkWithPasscode(pin, slot).mapCatching { vrk ->
                setUnlockedWithVrk(vrk)
            }.also {
                Arrays.fill(pin, '\u0000')
                refreshSecurityStatus()
            }
        }
    }

    suspend fun unlockWithCustomPassword(password: CharArray): Result<Unit> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            val slot = preferences.getCustomPasswordSlot()
                ?: return@withLock Result.failure(IllegalStateException("No custom Vault Password configured"))
            VaultCryptoEngine.unwrapVrkWithPasscode(password, slot).mapCatching { vrk ->
                setUnlockedWithVrk(vrk)
            }.also {
                Arrays.fill(password, '\u0000')
                refreshSecurityStatus()
            }
        }
    }

    suspend fun recoverWithRecoveryKey(rawCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            val slot = preferences.getRecoverySlot()
                ?: return@withLock Result.failure(IllegalStateException("No Recovery Key was configured for this Vault."))
            val normalized = VaultCryptoEngine.normalizeRecoveryCode(rawCode)
            VaultCryptoEngine.unwrapVrkWithPasscode(normalized, slot).mapCatching { vrk ->
                // Re-wrap VRK under a fresh Android Keystore KEK after recovery
                val alias = currentKeystoreAlias()
                keystoreBridge.deleteKey(alias)
                val wrapped = keystoreBridge.wrapRootKey(
                    alias = alias,
                    vrk = vrk,
                    strictBiometricBinding = settings.value.strictKeystoreBiometricBinding
                ).getOrThrow()
                preferences.saveKeystoreWrappedVrk(wrapped)
                setUnlockedWithVrk(vrk)
            }.also {
                Arrays.fill(normalized, '\u0000')
                refreshSecurityStatus()
            }
        }
    }

    private fun requireUnlockedVrk(): ByteArray {
        checkAutoLockIfExpired()
        val vrk = activeVrk
        if (!_isUnlocked.value || vrk == null) {
            throw SecurityException("Authentication required to access or modify Private Vault.")
        }
        return vrk
    }

    private fun requireUnlockedSession() {
        requireUnlockedVrk()
    }

    suspend fun configureCustomPin(pin: CharArray): Result<Unit> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            runCatching {
                val vrk = requireUnlockedVrk()
                require(pin.size >= 4) { "PIN must be at least 4 digits" }
                val slot = VaultCryptoEngine.createPasscodeSlot(pin, vrk)
                preferences.saveCustomPinSlot(slot)
            }.also {
                Arrays.fill(pin, '\u0000')
            }
        }
    }

    suspend fun configureCustomPassword(password: CharArray): Result<Unit> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            runCatching {
                val vrk = requireUnlockedVrk()
                require(password.size >= 6) { "Password must be at least 6 characters" }
                val slot = VaultCryptoEngine.createPasscodeSlot(password, vrk)
                preferences.saveCustomPasswordSlot(slot)
            }.also {
                Arrays.fill(password, '\u0000')
            }
        }
    }

    suspend fun generateAndBindRecoveryKey(): Result<String> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            runCatching {
                val vrk = requireUnlockedVrk()
                val formattedCode = VaultCryptoEngine.generateRecoveryKeyCode()
                val normalized = VaultCryptoEngine.normalizeRecoveryCode(formattedCode)
                try {
                    val slot = VaultCryptoEngine.createPasscodeSlot(normalized, vrk)
                    preferences.saveRecoverySlot(slot)
                } finally {
                    Arrays.fill(normalized, '\u0000')
                }
                formattedCode
            }
        }
    }

    suspend fun setStrictKeystoreBiometricBinding(enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            runCatching {
                val vrk = requireUnlockedVrk()
                val newAlias = if (enabled) ALIAS_STRICT_BIOMETRIC else ALIAS_STANDARD
                keystoreBridge.deleteKey(newAlias)
                val wrapped = keystoreBridge.wrapRootKey(newAlias, vrk, strictBiometricBinding = enabled).getOrThrow()
                preferences.saveKeystoreWrappedVrk(wrapped)
                preferences.setStrictKeystoreBiometricBinding(enabled)
            }.also {
                refreshSecurityStatus()
            }
        }
    }

    fun setVaultEnabledAuthorized(enabled: Boolean): Result<Unit> = runCatching {
        requireUnlockedSession()
        preferences.setVaultEnabled(enabled)
        if (!enabled) {
            lockVault()
        }
    }

    fun setPreferredAuthMethodAuthorized(method: VaultAuthMethod): Result<Unit> = runCatching {
        requireUnlockedSession()
        preferences.setPreferredAuthMethod(method)
    }

    fun setRequireAuthEveryTimeAuthorized(required: Boolean): Result<Unit> = runCatching {
        requireUnlockedSession()
        preferences.setRequireAuthEveryTime(required)
    }

    fun setAutoLockTimeoutAuthorized(timeout: VaultAutoLockTimeout): Result<Unit> = runCatching {
        requireUnlockedSession()
        preferences.setAutoLockTimeout(timeout)
    }

    fun setLockOnBackgroundAuthorized(enabled: Boolean): Result<Unit> = runCatching {
        requireUnlockedSession()
        preferences.setLockOnBackground(enabled)
    }

    fun setHideFromRecentsAuthorized(enabled: Boolean): Result<Unit> = runCatching {
        requireUnlockedSession()
        preferences.setHideFromRecents(enabled)
        preferences.setSecureScreenEnabled(enabled)
    }

    suspend fun resetSecurityConfiguration(): Result<Unit> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            runCatching {
                val vrk = requireUnlockedVrk()
                keystoreBridge.deleteKey(ALIAS_STANDARD)
                keystoreBridge.deleteKey(ALIAS_STRICT_BIOMETRIC)
                val wrapped = keystoreBridge.wrapRootKey(
                    alias = ALIAS_STANDARD,
                    vrk = vrk,
                    strictBiometricBinding = false
                ).getOrThrow()
                preferences.saveKeystoreWrappedVrk(wrapped)
                preferences.clearCustomPinSlot()
                preferences.clearCustomPasswordSlot()
                preferences.clearRecoverySlot()
                preferences.setPreferredAuthMethod(VaultAuthMethod.DEVICE_DEFAULT)
                preferences.setStrictKeystoreBiometricBinding(false)
                preferences.setRequireAuthEveryTime(true)
                preferences.setAutoLockTimeout(VaultAutoLockTimeout.IMMEDIATE)
                preferences.setLockOnBackground(true)
                preferences.setHideFromRecents(true)
                preferences.setSecureScreenEnabled(true)
            }.also {
                refreshSecurityStatus()
            }
        }
    }

    fun lockVault() {
        activeVrk?.let { Arrays.fill(it, 0) }
        activeVrk = null
        lastUnlockTimeMillis = 0L
        _entries.value = emptyList()
        _isUnlocked.value = false
        clearTempDecryptedFilesSync()
    }

    fun checkAutoLockIfExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!_isUnlocked.value) return false
        val s = settings.value
        val expired = when {
            s.requireAuthEveryTime && s.autoLockTimeout == VaultAutoLockTimeout.IMMEDIATE -> false
            s.autoLockTimeout != VaultAutoLockTimeout.IMMEDIATE ->
                (nowMillis - lastUnlockTimeMillis) > s.autoLockTimeout.millis
            else -> false
        }
        if (expired) lockVault()
        return expired
    }

    fun touchActivityTimestamp(nowMillis: Long = System.currentTimeMillis()) {
        if (_isUnlocked.value) {
            lastUnlockTimeMillis = nowMillis
        }
    }

    suspend fun clearTempDecryptedFiles(): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val result = clearTempDecryptedFilesSync()
        refreshSecurityStatus()
        result
    }

    private fun clearTempDecryptedFilesSync(): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        tempDecryptedDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name != ".nomedia") {
                bytes += f.length()
                if (f.delete()) count++
            } else if (f.isDirectory) {
                bytes += f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                if (f.deleteRecursively()) count++
            }
        }
        return count to bytes
    }

    suspend fun lockFileIntoVault(
        item: FileItem,
        originalParentTreeUri: Uri? = null,
        sessionSecret: CharArray? = null
    ): VaultLockResult = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            try {
                if (item.isDirectory) {
                    return@withLock VaultLockResult.Failure("Folders cannot be encrypted directly. Lock individual files instead.")
                }

                // 1. Check available internal storage before touching anything
                val requiredBytes = item.sizeBytes + (4L * 1024L * 1024L)
                if (!hasEnoughFreeSpace(vaultRootDir, requiredBytes)) {
                    return@withLock VaultLockResult.Failure(
                        "Insufficient internal storage to encrypt and verify ${item.name} safely."
                    )
                }

                var tempVrk: ByteArray? = null
                val vrk = activeVrk
                    ?: (sessionSecret?.let { sec ->
                        val slot = preferences.getCustomPinSlot() ?: preferences.getCustomPasswordSlot()
                        slot?.let { VaultCryptoEngine.unwrapVrkWithPasscode(sec, it).getOrNull() }
                    } ?: obtainOrCreateVrkViaKeystore().getOrElse { err ->
                        return@withLock VaultLockResult.Failure(err.message ?: "Unable to unlock Vault encryption key.")
                    }).also { tempVrk = it }

                try {
                    val existingList = loadIndexInternal(vrk).getOrElse { err ->
                        return@withLock VaultLockResult.Failure(err.message ?: "Unable to read Vault index.")
                    }

                    // Prevent duplicate URI lock before reading
                    existingList.firstOrNull { it.originalUriString == item.uri.toString() }?.let { dup ->
                        return@withLock VaultLockResult.DuplicateAlreadyInVault(dup.originalName)
                    }

                    // 3. Encrypt streamingly to temp blob & verify decryption integrity
                    val entryId = UUID.randomUUID().toString()
                    val finalBlobName = "$entryId.senc"
                    val tempBlob = File(blobsDir, "$finalBlobName.tmp")
                    val finalBlob = File(blobsDir, finalBlobName)

                    val summary = openSourceInputStream(item)?.use { input ->
                        VaultCryptoEngine.encryptAndVerifyStream(input, tempBlob, vrk)
                    } ?: return@withLock VaultLockResult.Failure("Could not open source file for encryption.")

                    val verified = summary.getOrElse { err ->
                        tempBlob.delete()
                        return@withLock VaultLockResult.Failure("Encryption verification failed: ${err.message ?: "Unknown error"}")
                    }

                    // Duplicate content prevention (identical SHA-256 + byte size already inside Vault)
                    existingList.firstOrNull {
                        it.sha256Hex.equals(verified.sha256Hex, ignoreCase = true) && it.sizeBytes == verified.originalBytes
                    }?.let { dup ->
                        tempBlob.delete()
                        return@withLock VaultLockResult.DuplicateAlreadyInVault(dup.originalName)
                    }

                    if (!tempBlob.renameTo(finalBlob)) {
                        tempBlob.delete()
                        return@withLock VaultLockResult.Failure("Failed to finalize encrypted vault blob.")
                    }

                    val entry = VaultEntryMetadata(
                        id = entryId,
                        blobFileName = finalBlobName,
                        originalName = item.name,
                        originalPath = item.path,
                        originalUriString = item.uri.toString(),
                        originalParentTreeUri = originalParentTreeUri?.toString(),
                        mimeType = item.mimeType,
                        extension = item.extension,
                        categoryName = item.category.name,
                        sizeBytes = verified.originalBytes,
                        width = item.width,
                        height = item.height,
                        durationMillis = item.durationMillis,
                        originalLastModifiedMillis = item.lastModifiedMillis,
                        lockedAtMillis = System.currentTimeMillis(),
                        sha256Hex = verified.sha256Hex,
                        originalRemovalState = VaultOriginalRemovalState.PENDING_SYSTEM_APPROVAL
                    )

                    // 4. Attempt safe original removal ONLY AFTER encrypted verification succeeded
                    val removalOutcome = removeOriginalAfterVerifiedEncryption(item)
                    when (removalOutcome) {
                        is OriginalRemovalOutcome.RemovedVerified -> {
                            val updatedEntry = entry.copy(originalRemovalState = VaultOriginalRemovalState.REMOVED_VERIFIED)
                            saveIndexInternal(existingList + updatedEntry, vrk).getOrThrow()
                            if (activeVrk != null) _entries.value = (existingList + updatedEntry)
                            refreshSecurityStatus()
                            VaultLockResult.SuccessVerified(updatedEntry)
                        }
                        is OriginalRemovalOutcome.NeedsSystemApproval -> {
                            saveIndexInternal(existingList + entry, vrk).getOrThrow()
                            if (activeVrk != null) _entries.value = (existingList + entry)
                            refreshSecurityStatus()
                            VaultLockResult.PendingSystemDelete(
                                entry = entry,
                                pendingIntent = removalOutcome.pendingIntent,
                                sourceItem = item
                            )
                        }
                        is OriginalRemovalOutcome.StillExists -> {
                            val updatedEntry = entry.copy(originalRemovalState = VaultOriginalRemovalState.ORIGINAL_STILL_EXISTS)
                            saveIndexInternal(existingList + updatedEntry, vrk).getOrThrow()
                            if (activeVrk != null) _entries.value = (existingList + updatedEntry)
                            refreshSecurityStatus()
                            VaultLockResult.SuccessOriginalRemains(updatedEntry, removalOutcome.reason)
                        }
                    }
                } finally {
                    if (tempVrk != null && tempVrk !== activeVrk) {
                        Arrays.fill(tempVrk, 0)
                    }
                }
            } catch (e: Exception) {
                VaultLockResult.Failure(e.message ?: "Failed to lock file into Vault")
            }
        }
    }

    /**
     * Encrypts and SHA-256 verifies a copy of an externally shared file into Private Vault
     * WITHOUT modifying or deleting the source URI.
     */
    suspend fun lockIncomingCopyIntoVault(
        item: FileItem,
        sessionSecret: CharArray? = null
    ): VaultLockResult = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            try {
                if (item.isDirectory) {
                    return@withLock VaultLockResult.Failure("Folders cannot be locked directly.")
                }

                val requiredBytes = item.sizeBytes + (4L * 1024L * 1024L)
                if (!hasEnoughFreeSpace(vaultRootDir, requiredBytes)) {
                    return@withLock VaultLockResult.Failure(
                        "Insufficient internal storage to encrypt and verify ${item.name} safely."
                    )
                }

                var tempVrk: ByteArray? = null
                val vrk = activeVrk
                    ?: (sessionSecret?.let { sec ->
                        val slot = preferences.getCustomPinSlot() ?: preferences.getCustomPasswordSlot()
                        slot?.let { VaultCryptoEngine.unwrapVrkWithPasscode(sec, it).getOrNull() }
                    } ?: obtainOrCreateVrkViaKeystore().getOrElse { err ->
                        return@withLock VaultLockResult.Failure(err.message ?: "Unable to unlock Vault encryption key.")
                    }).also { tempVrk = it }

                try {
                    val existingList = loadIndexInternal(vrk).getOrElse { err ->
                        return@withLock VaultLockResult.Failure(err.message ?: "Unable to read Vault index.")
                    }

                    val entryId = UUID.randomUUID().toString()
                    val finalBlobName = "$entryId.senc"
                    val tempBlob = File(blobsDir, "$finalBlobName.tmp")
                    val finalBlob = File(blobsDir, finalBlobName)

                    val summary = openSourceInputStream(item)?.use { input ->
                        VaultCryptoEngine.encryptAndVerifyStream(input, tempBlob, vrk)
                    } ?: return@withLock VaultLockResult.Failure("Could not open shared file for Vault encryption.")

                    val verified = summary.getOrElse { err ->
                        tempBlob.delete()
                        return@withLock VaultLockResult.Failure("Encryption verification failed: ${err.message ?: "Unknown error"}")
                    }

                    existingList.firstOrNull {
                        it.sha256Hex.equals(verified.sha256Hex, ignoreCase = true) && it.sizeBytes == verified.originalBytes
                    }?.let { dup ->
                        tempBlob.delete()
                        return@withLock VaultLockResult.DuplicateAlreadyInVault(dup.originalName)
                    }

                    if (!tempBlob.renameTo(finalBlob)) {
                        tempBlob.delete()
                        return@withLock VaultLockResult.Failure("Failed to finalize encrypted vault blob.")
                    }

                    val entry = VaultEntryMetadata(
                        id = entryId,
                        blobFileName = finalBlobName,
                        originalName = item.name,
                        originalPath = item.path,
                        originalUriString = item.uri.toString(),
                        originalParentTreeUri = null,
                        mimeType = item.mimeType,
                        extension = item.extension,
                        categoryName = item.category.name,
                        sizeBytes = verified.originalBytes,
                        width = item.width,
                        height = item.height,
                        durationMillis = item.durationMillis,
                        originalLastModifiedMillis = item.lastModifiedMillis,
                        lockedAtMillis = System.currentTimeMillis(),
                        sha256Hex = verified.sha256Hex,
                        originalRemovalState = VaultOriginalRemovalState.ORIGINAL_STILL_EXISTS
                    )

                    saveIndexInternal(existingList + entry, vrk).getOrThrow()
                    if (activeVrk != null) _entries.value = (existingList + entry)
                    refreshSecurityStatus()
                    VaultLockResult.SuccessOriginalRemains(
                        entry = entry,
                        reason = "Saved encrypted copy to Private Vault. Original shared file was not modified."
                    )
                } finally {
                    if (tempVrk != null && tempVrk !== activeVrk) {
                        Arrays.fill(tempVrk, 0)
                    }
                }
            } catch (e: Exception) {
                VaultLockResult.Failure(e.message ?: "Failed to add shared file to Vault")
            }
        }
    }

    suspend fun updateOriginalRemovalState(entryId: String, newState: VaultOriginalRemovalState) = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            var tempVrk: ByteArray? = null
            val vrk = activeVrk
                ?: obtainOrCreateVrkViaKeystore().getOrNull()?.also { tempVrk = it }
                ?: return@withLock
            try {
                val list = loadIndexInternal(vrk).getOrNull() ?: return@withLock
                val updated = list.map { if (it.id == entryId) it.copy(originalRemovalState = newState) else it }
                saveIndexInternal(updated, vrk)
                if (activeVrk != null) _entries.value = updated
                refreshSecurityStatus()
            } finally {
                if (tempVrk != null && tempVrk !== activeVrk) {
                    Arrays.fill(tempVrk, 0)
                }
            }
        }
    }

    suspend fun requestDeleteOriginalForEntry(entry: VaultEntryMetadata): OriginalRemovalOutcome = withContext(Dispatchers.IO) {
        val item = FileItem(
            id = entry.originalUriString,
            name = entry.originalName,
            uri = Uri.parse(entry.originalUriString),
            path = entry.originalPath,
            sizeBytes = entry.sizeBytes,
            lastModifiedMillis = entry.originalLastModifiedMillis,
            mimeType = entry.mimeType,
            extension = entry.extension,
            category = entry.category,
            source = when {
                entry.originalPath != null && entry.originalUriString.startsWith("file:") -> FileSource.LOCAL_FILE
                entry.originalUriString.contains("media") -> FileSource.MEDIA_STORE_FILE
                else -> FileSource.SAF_DOCUMENT
            }
        )
        removeOriginalAfterVerifiedEncryption(item)
    }

    suspend fun decryptEntryToProtectedTempFile(entry: VaultEntryMetadata): Result<File> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            checkAutoLockIfExpired()
            val vrk = activeVrk ?: return@withLock Result.failure(SecurityException("Vault is locked. Authenticate first."))
            val blob = File(blobsDir, entry.blobFileName)
            val extSuffix = if (entry.extension.isNotBlank()) ".${entry.extension}" else ""
            val tempFile = File(tempDecryptedDir, "${UUID.randomUUID()}$extSuffix")
            val decryptRes = FileOutputStream(tempFile).use { out ->
                VaultCryptoEngine.decryptFileToStream(blob, out, vrk)
            }
            decryptRes.fold(
                onSuccess = { (_, shaHex) ->
                    if (!shaHex.equals(entry.sha256Hex, ignoreCase = true)) {
                        tempFile.delete()
                        Result.failure(SecurityException("Decrypted file hash mismatch! Possible tampering detected."))
                    } else {
                        tempFile.setReadable(true, true)
                        tempFile.setWritable(true, true)
                        refreshSecurityStatus()
                        Result.success(tempFile)
                    }
                },
                onFailure = { err ->
                    tempFile.delete()
                    Result.failure(err)
                }
            )
        }
    }

    suspend fun decryptThumbnailBytes(entry: VaultEntryMetadata, maxBytes: Int = 18 * 1024 * 1024): ByteArray? =
        withContext(Dispatchers.IO) {
            checkAutoLockIfExpired()
            val vrk = activeVrk ?: return@withContext null
            val blob = File(blobsDir, entry.blobFileName)
            if (!blob.exists()) return@withContext null
            VaultCryptoEngine.decryptFileToBytes(blob, vrk, maxBytes = maxBytes).getOrNull()
        }

    suspend fun restoreVaultEntry(
        entry: VaultEntryMetadata,
        destinationKind: VaultRestoreDestinationKind,
        customLocalDir: File? = null,
        customSafTreeUri: Uri? = null,
        moveOut: Boolean
    ): VaultRestoreResult = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            checkAutoLockIfExpired()
            val vrk = activeVrk ?: return@withLock VaultRestoreResult.Failure("Vault is locked. Authenticate first.")
            val blob = File(blobsDir, entry.blobFileName)
            if (!blob.exists()) {
                return@withLock VaultRestoreResult.Failure("Encrypted vault blob is missing.")
            }

            try {
                val restoredLabel: String
                val verifySha: String

                when (destinationKind) {
                    VaultRestoreDestinationKind.ORIGINAL_FOLDER -> {
                        val origParent = entry.originalPath?.let { File(it).parentFile }
                        if (origParent != null && (origParent.exists() || origParent.mkdirs()) && origParent.canWrite()) {
                            if (!hasEnoughFreeSpace(origParent, entry.sizeBytes + 512 * 1024L)) {
                                return@withLock VaultRestoreResult.Failure("Not enough free storage in ${origParent.name}")
                            }
                            val targetFile = fileSystemRepo.resolveUniqueFile(origParent, entry.originalName)
                            val res = FileOutputStream(targetFile).use { out ->
                                VaultCryptoEngine.decryptFileToStream(blob, out, vrk)
                            }.getOrElse { err ->
                                targetFile.delete()
                                return@withLock VaultRestoreResult.Failure(err.message ?: "Decryption failed")
                            }
                            verifySha = FileInputStream(targetFile).use { VaultCryptoEngine.computeSha256Hex(it) }
                            if (!verifySha.equals(entry.sha256Hex, ignoreCase = true) || res.first != entry.sizeBytes) {
                                targetFile.delete()
                                return@withLock VaultRestoreResult.Failure("Restored file failed integrity verification; vault copy preserved.")
                            }
                            restoredLabel = targetFile.absolutePath
                        } else if (!entry.originalParentTreeUri.isNullOrBlank()) {
                            val treeUri = Uri.parse(entry.originalParentTreeUri)
                            val safRes = restoreToSafTree(entry, blob, vrk, treeUri)
                                .getOrElse { err -> return@withLock VaultRestoreResult.Failure(err.message ?: "Restore failed") }
                            restoredLabel = safRes
                        } else {
                            // Fallback to Downloads/SLYDE_Restored when scoped original path isn't directly writable
                            val fallbackDir = File(
                                android.os.Environment.getExternalStoragePublicDirectory(
                                    android.os.Environment.DIRECTORY_DOWNLOADS
                                ),
                                "SLYDE_Restored"
                            ).apply { mkdirs() }
                            if (!fallbackDir.canWrite()) {
                                return@withLock VaultRestoreResult.Failure("Original location is protected by Scoped Storage. Choose a folder to restore.")
                            }
                            val targetFile = fileSystemRepo.resolveUniqueFile(fallbackDir, entry.originalName)
                            FileOutputStream(targetFile).use { out ->
                                VaultCryptoEngine.decryptFileToStream(blob, out, vrk)
                            }.getOrElse { err ->
                                targetFile.delete()
                                return@withLock VaultRestoreResult.Failure(err.message ?: "Decryption failed")
                            }
                            verifySha = FileInputStream(targetFile).use { VaultCryptoEngine.computeSha256Hex(it) }
                            if (!verifySha.equals(entry.sha256Hex, ignoreCase = true)) {
                                targetFile.delete()
                                return@withLock VaultRestoreResult.Failure("Restored file failed integrity verification; vault copy preserved.")
                            }
                            restoredLabel = targetFile.absolutePath
                        }
                    }

                    VaultRestoreDestinationKind.LOCAL_FOLDER -> {
                        val dir = customLocalDir ?: return@withLock VaultRestoreResult.Failure("Select a valid destination folder.")
                        if (!dir.exists()) dir.mkdirs()
                        if (!dir.canWrite()) {
                            return@withLock VaultRestoreResult.Failure("Selected folder is not writable without permission.")
                        }
                        val targetFile = fileSystemRepo.resolveUniqueFile(dir, entry.originalName)
                        FileOutputStream(targetFile).use { out ->
                            VaultCryptoEngine.decryptFileToStream(blob, out, vrk)
                        }.getOrElse { err ->
                            targetFile.delete()
                            return@withLock VaultRestoreResult.Failure(err.message ?: "Decryption failed")
                        }
                        verifySha = FileInputStream(targetFile).use { VaultCryptoEngine.computeSha256Hex(it) }
                        if (!verifySha.equals(entry.sha256Hex, ignoreCase = true)) {
                            targetFile.delete()
                            return@withLock VaultRestoreResult.Failure("Restored file failed verification; vault copy preserved.")
                        }
                        restoredLabel = targetFile.absolutePath
                    }

                    VaultRestoreDestinationKind.SAF_FOLDER -> {
                        val treeUri = customSafTreeUri ?: return@withLock VaultRestoreResult.Failure("No destination folder chosen.")
                        restoredLabel = restoreToSafTree(entry, blob, vrk, treeUri)
                            .getOrElse { err -> return@withLock VaultRestoreResult.Failure(err.message ?: "SAF restore failed") }
                    }
                }

                // Only remove vault encrypted copy AFTER verified restoration when Move Out is chosen
                if (moveOut) {
                    blob.delete()
                    val updated = _entries.value.filterNot { it.id == entry.id }
                    saveIndexInternal(updated, vrk)
                    _entries.value = updated
                    refreshSecurityStatus()
                }
                VaultRestoreResult.Success(restoredLabel, moveOut)
            } catch (e: Exception) {
                VaultRestoreResult.Failure(e.message ?: "Restore failed")
            }
        }
    }

    private fun restoreToSafTree(
        entry: VaultEntryMetadata,
        blob: File,
        vrk: ByteArray,
        treeUri: Uri
    ): Result<String> = runCatching {
        val tree = DocumentFile.fromTreeUri(appContext, treeUri)
            ?: error("Unable to open destination SAF folder")
        val existingNames = tree.listFiles().mapNotNull { it.name }.toSet()
        val uniqueName = resolveUniqueName(existingNames, entry.originalName)
        val created = tree.createFile(entry.mimeType, uniqueName)
            ?: error("Destination folder refused creating $uniqueName")
        val resolver = appContext.contentResolver
        try {
            resolver.openOutputStream(created.uri)?.use { out ->
                VaultCryptoEngine.decryptFileToStream(blob, out, vrk).getOrThrow()
            } ?: error("Unable to write to destination URI")

            val actualSha = resolver.openInputStream(created.uri)?.use {
                VaultCryptoEngine.computeSha256Hex(it)
            } ?: error("Unable to verify restored SAF file")

            if (!actualSha.equals(entry.sha256Hex, ignoreCase = true)) {
                runCatching { DocumentsContract.deleteDocument(resolver, created.uri) }
                error("Restored file failed SHA-256 verification; vault copy preserved.")
            }
            "${tree.name ?: "Folder"}/$uniqueName"
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, created.uri) }
            throw e
        }
    }

    suspend fun permanentlyDeleteEntries(entryIds: Set<String>): Result<Int> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            checkAutoLockIfExpired()
            val vrk = activeVrk ?: return@withLock Result.failure(SecurityException("Vault is locked"))
            val current = _entries.value
            var removed = 0
            val kept = mutableListOf<VaultEntryMetadata>()
            for (e in current) {
                if (e.id in entryIds) {
                    val blob = File(blobsDir, e.blobFileName)
                    if (!blob.exists() || blob.delete()) removed++
                } else {
                    kept.add(e)
                }
            }
            saveIndexInternal(kept, vrk).getOrThrow()
            _entries.value = kept
            refreshSecurityStatus()
            Result.success(removed)
        }
    }

    suspend fun permanentlyDeleteAllEntries(): Result<Int> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            runCatching {
                val vrk = requireUnlockedVrk()
                var removed = _entries.value.size
                blobsDir.listFiles()?.forEach { f ->
                    if (f.isFile) {
                        if (f.delete() && removed == 0) removed++
                    }
                }
                clearTempDecryptedFilesSync()
                saveIndexInternal(emptyList(), vrk).getOrThrow()
                _entries.value = emptyList()
                refreshSecurityStatus()
                removed
            }
        }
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

    private fun hasEnoughFreeSpace(dir: File, requiredBytes: Long): Boolean {
        val stat = runCatching { StatFs(dir.absolutePath) }.getOrNull()
        val total = if (stat != null && stat.totalBytes > 0L) stat.totalBytes else dir.totalSpace
        val available = if (stat != null && stat.totalBytes > 0L) stat.availableBytes else dir.usableSpace
        return total <= 0L || available >= requiredBytes
    }

    private fun openSourceInputStream(item: FileItem) = runCatching {
        appContext.contentResolver.openInputStream(item.uri)
            ?: item.path?.let { File(it) }?.takeIf { it.exists() && it.canRead() }?.inputStream()
    }.getOrNull()

    sealed interface OriginalRemovalOutcome {
        data object RemovedVerified : OriginalRemovalOutcome
        data class NeedsSystemApproval(val pendingIntent: android.app.PendingIntent) : OriginalRemovalOutcome
        data class StillExists(val reason: String) : OriginalRemovalOutcome
    }

    private fun removeOriginalAfterVerifiedEncryption(item: FileItem): OriginalRemovalOutcome {
        return when (item.source) {
            FileSource.LOCAL_FILE -> {
                val path = item.path ?: return OriginalRemovalOutcome.StillExists("Missing file path for original removal.")
                val f = File(path)
                if (!f.exists()) return OriginalRemovalOutcome.RemovedVerified
                val deleted = runCatching { f.delete() }.getOrDefault(false)
                if (deleted && !f.exists()) {
                    OriginalRemovalOutcome.RemovedVerified
                } else {
                    OriginalRemovalOutcome.StillExists("Android denied direct deletion at $path. Original file remains outside Vault.")
                }
            }
            FileSource.SAF_DOCUMENT -> {
                val deleted = runCatching {
                    DocumentsContract.deleteDocument(appContext.contentResolver, item.uri)
                }.getOrDefault(false)
                if (deleted && !uriExists(item.uri)) {
                    OriginalRemovalOutcome.RemovedVerified
                } else {
                    OriginalRemovalOutcome.StillExists("Document provider denied removing the original file.")
                }
            }
            FileSource.MEDIA_STORE_IMAGE,
            FileSource.MEDIA_STORE_VIDEO,
            FileSource.MEDIA_STORE_AUDIO,
            FileSource.MEDIA_STORE_FILE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val pending = runCatching {
                        MediaStore.createDeleteRequest(appContext.contentResolver, listOf(item.uri))
                    }.getOrNull()
                    if (pending != null) {
                        OriginalRemovalOutcome.NeedsSystemApproval(pending)
                    } else {
                        val rows = runCatching { appContext.contentResolver.delete(item.uri, null, null) }.getOrDefault(0)
                        if (rows > 0 && !uriExists(item.uri)) {
                            OriginalRemovalOutcome.RemovedVerified
                        } else {
                            OriginalRemovalOutcome.StillExists("Android prevented removing the original MediaStore copy.")
                        }
                    }
                } else {
                    val rows = runCatching { appContext.contentResolver.delete(item.uri, null, null) }.getOrDefault(0)
                    if (rows > 0 && !uriExists(item.uri)) {
                        OriginalRemovalOutcome.RemovedVerified
                    } else {
                        OriginalRemovalOutcome.StillExists("Original copy still exists outside the vault; please remove it manually.")
                    }
                }
            }
        }
    }

    private fun uriExists(uri: Uri): Boolean {
        return try {
            appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun obtainOrCreateVrkViaKeystore(): Result<ByteArray> {
        val existingWrapped = preferences.getKeystoreWrappedVrk()
        if (existingWrapped != null) {
            return keystoreBridge.unwrapRootKey(existingWrapped)
        }
        val freshVrk = VaultCryptoEngine.generateRandomBytes(32)
        val alias = currentKeystoreAlias()
        val wrappedRes = keystoreBridge.wrapRootKey(
            alias = alias,
            vrk = freshVrk,
            strictBiometricBinding = settings.value.strictKeystoreBiometricBinding
        )
        return wrappedRes.fold(
            onSuccess = { blob ->
                preferences.saveKeystoreWrappedVrk(blob)
                Result.success(freshVrk)
            },
            onFailure = { err ->
                Arrays.fill(freshVrk, 0)
                Result.failure(err)
            }
        )
    }

    private fun setUnlockedWithVrk(vrk: ByteArray) {
        val loaded = loadIndexInternal(vrk).getOrThrow()
        activeVrk?.let { Arrays.fill(it, 0) }
        activeVrk = vrk
        lastUnlockTimeMillis = System.currentTimeMillis()
        _entries.value = loaded
        _isUnlocked.value = true
    }

    private fun loadIndexInternal(vrk: ByteArray): Result<List<VaultEntryMetadata>> {
        if (!indexFile.exists()) return Result.success(emptyList())
        return runCatching {
            val encrypted = indexFile.readBytes()
            val plain = VaultCryptoEngine.decryptMetadataBytes(encrypted, vrk).getOrThrow()
            val jsonText = String(plain, Charsets.UTF_8)
            Arrays.fill(plain, 0)
            parseIndexJson(jsonText)
        }
    }

    private fun saveIndexInternal(entries: List<VaultEntryMetadata>, vrk: ByteArray): Result<Unit> {
        return runCatching {
            val jsonText = serializeIndexJson(entries)
            val plainBytes = jsonText.toByteArray(Charsets.UTF_8)
            val encrypted = VaultCryptoEngine.encryptMetadataBytes(plainBytes, vrk)
            Arrays.fill(plainBytes, 0)
            val tmp = File(metaDir, "vault_index.enc.tmp")
            tmp.writeBytes(encrypted)
            if (indexFile.exists()) indexFile.delete()
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun serializeIndexJson(entries: List<VaultEntryMetadata>): String {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("blob", e.blobFileName)
                    put("name", e.originalName)
                    put("path", e.originalPath ?: JSONObject.NULL)
                    put("uri", e.originalUriString)
                    put("tree", e.originalParentTreeUri ?: JSONObject.NULL)
                    put("mime", e.mimeType)
                    put("ext", e.extension)
                    put("cat", e.categoryName)
                    put("size", e.sizeBytes)
                    put("w", e.width)
                    put("h", e.height)
                    put("dur", e.durationMillis)
                    put("mod", e.originalLastModifiedMillis)
                    put("locked", e.lockedAtMillis)
                    put("sha", e.sha256Hex)
                    put("rem", e.originalRemovalState.name)
                    put("kv", e.keyVersion)
                }
            )
        }
        return arr.toString()
    }

    private fun parseIndexJson(jsonText: String): List<VaultEntryMetadata> {
        val arr = JSONArray(jsonText)
        val out = ArrayList<VaultEntryMetadata>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                VaultEntryMetadata(
                    id = o.getString("id"),
                    blobFileName = o.getString("blob"),
                    originalName = o.getString("name"),
                    originalPath = if (o.isNull("path")) null else o.getString("path"),
                    originalUriString = o.getString("uri"),
                    originalParentTreeUri = if (o.isNull("tree")) null else o.getString("tree"),
                    mimeType = o.getString("mime"),
                    extension = o.getString("ext"),
                    categoryName = o.getString("cat"),
                    sizeBytes = o.getLong("size"),
                    width = o.optInt("w", 0),
                    height = o.optInt("h", 0),
                    durationMillis = o.optLong("dur", 0L),
                    originalLastModifiedMillis = o.optLong("mod", 0L),
                    lockedAtMillis = o.optLong("locked", 0L),
                    sha256Hex = o.getString("sha"),
                    originalRemovalState = o.optString("rem")
                        .let { runCatching { VaultOriginalRemovalState.valueOf(it) }.getOrNull() }
                        ?: VaultOriginalRemovalState.REMOVED_VERIFIED,
                    keyVersion = o.optInt("kv", 1)
                )
            )
        }
        return out
    }

    companion object {
        const val ALIAS_STANDARD = "sylde_vault_master_kek_v1"
        const val ALIAS_STRICT_BIOMETRIC = "sylde_vault_biometric_kek_v1"
    }
}
