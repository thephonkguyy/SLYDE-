package com.example.vault

import android.app.PendingIntent
import android.net.Uri
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource

enum class VaultAuthMethod(val label: String, val description: String) {
    DEVICE_DEFAULT(
        "Device Biometrics & Screen Lock",
        "Uses registered fingerprint, face authentication, or device PIN, pattern, or password."
    ),
    DEVICE_BIOMETRICS_ONLY(
        "Device Biometrics Only",
        "Requires registered strong fingerprint or face authentication."
    ),
    DEVICE_SCREEN_LOCK(
        "Device Screen Lock",
        "Requires your Android device PIN, pattern, or password."
    ),
    CUSTOM_PIN(
        "Custom Vault PIN",
        "Independent numeric PIN verified with PBKDF2WithHmacSHA256."
    ),
    CUSTOM_PASSWORD(
        "Custom Vault Password",
        "Independent alphanumeric password verified with PBKDF2WithHmacSHA256."
    )
}

enum class VaultAutoLockTimeout(val label: String, val millis: Long) {
    IMMEDIATE("Immediate", 0L),
    SECONDS_15("15 seconds", 15_000L),
    SECONDS_30("30 seconds", 30_000L),
    MINUTE_1("1 minute", 60_000L),
    MINUTES_5("5 minutes", 300_000L)
}

enum class VaultSortOption(val label: String) {
    DATE_DESC("Locked newest"),
    DATE_ASC("Locked oldest"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    SIZE_DESC("Largest first"),
    SIZE_ASC("Smallest first"),
    TYPE("File type")
}

enum class VaultOriginalRemovalState {
    REMOVED_VERIFIED,
    ORIGINAL_STILL_EXISTS,
    PENDING_SYSTEM_APPROVAL
}

data class VaultSettings(
    val vaultEnabled: Boolean = true,
    val preferredAuthMethod: VaultAuthMethod = VaultAuthMethod.DEVICE_DEFAULT,
    val requireAuthEveryTime: Boolean = true,
    val autoLockTimeout: VaultAutoLockTimeout = VaultAutoLockTimeout.IMMEDIATE,
    val lockOnBackground: Boolean = true,
    val hideFromRecents: Boolean = true,
    val secureScreenEnabled: Boolean = true,
    val strictKeystoreBiometricBinding: Boolean = false,
    val customPinConfigured: Boolean = false,
    val customPasswordConfigured: Boolean = false,
    val recoveryKeyConfigured: Boolean = false,
    val cloudSyncEnabled: Boolean = false
)

data class VaultEntryMetadata(
    val id: String,
    val blobFileName: String,
    val originalName: String,
    val originalPath: String?,
    val originalUriString: String,
    val originalParentTreeUri: String?,
    val mimeType: String,
    val extension: String,
    val categoryName: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMillis: Long,
    val originalLastModifiedMillis: Long,
    val lockedAtMillis: Long,
    val sha256Hex: String,
    val originalRemovalState: VaultOriginalRemovalState,
    val keyVersion: Int = 1
) {
    val category: FileCategory
        get() = runCatching { FileCategory.valueOf(categoryName) }.getOrDefault(FileCategory.OTHER)

    fun toTempViewerFileItem(tempFile: FileItem): FileItem {
        return tempFile.copy(
            name = originalName,
            mimeType = mimeType,
            extension = extension,
            category = category,
            sizeBytes = sizeBytes,
            width = width,
            height = height,
            durationMillis = durationMillis,
            lastModifiedMillis = originalLastModifiedMillis
        )
    }
}

data class VaultSecurityStatus(
    val keyHardwareLevel: String = "Android Keystore",
    val isStrongBoxBacked: Boolean = false,
    val isInsideSecureHardware: Boolean = false,
    val keystoreKeyHealthy: Boolean = true,
    val keystoreInvalidatedError: String? = null,
    val biometricsStrongAvailable: Boolean = false,
    val deviceCredentialAvailable: Boolean = false,
    val biometricStatusMessage: String = "",
    val encryptedItemCount: Int = 0,
    val encryptedTotalBytes: Long = 0L,
    val tempDecryptedFileCount: Int = 0,
    val tempDecryptedBytes: Long = 0L
)

data class KeyHardwareReport(
    val initialized: Boolean,
    val levelLabel: String,
    val isStrongBoxBacked: Boolean,
    val isInsideSecureHardware: Boolean,
    val healthy: Boolean,
    val errorReason: String? = null
)

sealed interface VaultLockResult {
    data class SuccessVerified(val entry: VaultEntryMetadata) : VaultLockResult
    data class SuccessOriginalRemains(val entry: VaultEntryMetadata, val reason: String) : VaultLockResult
    data class PendingSystemDelete(
        val entry: VaultEntryMetadata,
        val pendingIntent: PendingIntent,
        val sourceItem: FileItem
    ) : VaultLockResult
    data class DuplicateAlreadyInVault(val existingName: String) : VaultLockResult
    data class Failure(val message: String) : VaultLockResult
}

sealed interface VaultRestoreResult {
    data class Success(val destinationLabel: String, val movedOut: Boolean) : VaultRestoreResult
    data class Failure(val message: String) : VaultRestoreResult
}

enum class VaultRestoreDestinationKind {
    ORIGINAL_FOLDER,
    LOCAL_FOLDER,
    SAF_FOLDER
}

data class PendingVaultAction(
    val title: String,
    val subtitle: String,
    val onAuthenticated: () -> Unit
)
