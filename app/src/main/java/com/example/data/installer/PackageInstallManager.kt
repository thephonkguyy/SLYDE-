package com.example.data.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

private const val STREAM_BUFFER_SIZE = 128 * 1024
private const val INSTALL_CACHE_SUBDIR = "apk_installer"
private const val MAX_MANIFEST_BYTES = 1024 * 1024
private const val MAX_ICON_BYTES = 4 * 1024 * 1024

enum class PackageKind(val label: String) {
    APK("APK"),
    XAPK("XAPK"),
    UNSUPPORTED("Unsupported")
}

enum class VersionConflictStatus(val label: String) {
    NEW_INSTALL("New install"),
    UPGRADE("Update available"),
    SAME_VERSION("Same version installed"),
    DOWNGRADE_CONFLICT("Older version conflict"),
    UNKNOWN("Ready")
}

@Immutable
data class SplitApkEntry(
    val entryName: String,
    val sizeBytes: Long,
    val isBase: Boolean,
    val splitName: String,
    val abiTag: String? = null
)

@Immutable
data class ObbAssetEntry(
    val entryName: String,
    val targetRelativePath: String,
    val packageName: String,
    val sizeBytes: Long
)

@Immutable
data class XapkManifestParseResult(
    val packageName: String?,
    val appName: String?,
    val versionName: String?,
    val versionCode: Long?,
    val minSdk: Int?,
    val targetSdk: Int?,
    val iconEntryName: String?,
    val splitManifestIds: Map<String, String>,
    val expansionPaths: Map<String, String>,
    val hasValidManifestJson: Boolean
)

@Immutable
data class ApkMetadata(
    val kind: PackageKind,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int?,
    val icon: ImageBitmap?,
    val fileSizeBytes: Long,
    val sourceFileName: String,
    val isInstalled: Boolean,
    val installedVersionName: String?,
    val installedVersionCode: Long?,
    val versionConflict: VersionConflictStatus,
    val splitEntries: List<SplitApkEntry> = emptyList(),
    val obbEntries: List<ObbAssetEntry> = emptyList(),
    val abiWarning: String? = null,
    val validationWarning: String? = null,
    val stagedSourcePath: String? = null,
    val signingSubject: String? = null,
    val signingSha256: String? = null
) {
    val isSplitPackage: Boolean get() = kind == PackageKind.XAPK && splitEntries.size > 1
    val hasObbFiles: Boolean get() = obbEntries.isNotEmpty()
    val totalExpandedBytes: Long
        get() = splitEntries.sumOf { it.sizeBytes } + obbEntries.sumOf { it.sizeBytes }
}

sealed interface PackageInstallState {
    data object Idle : PackageInstallState
    data class Inspecting(val fileName: String) : PackageInstallState
    data class Ready(val item: FileItem, val metadata: ApkMetadata) : PackageInstallState
    data class NeedsInstallPermission(val item: FileItem, val metadata: ApkMetadata) : PackageInstallState
    data class Preparing(
        val appName: String,
        val message: String,
        val progressFraction: Float
    ) : PackageInstallState
    data class AwaitingSystemConfirmation(
        val packageName: String,
        val appName: String,
        val sessionId: Int
    ) : PackageInstallState
    data class Installing(
        val appName: String,
        val message: String,
        val progressFraction: Float
    ) : PackageInstallState
    data class Success(
        val packageName: String,
        val appName: String,
        val summary: String,
        val obbNote: String? = null
    ) : PackageInstallState
    data class Cancelled(val appName: String, val message: String = "Installation was cancelled.") : PackageInstallState
    data class Error(
        val item: FileItem?,
        val metadata: ApkMetadata?,
        val title: String,
        val message: String,
        val detail: String? = null,
        val canRetry: Boolean = true
    ) : PackageInstallState
}

/**
 * Pure, testable helpers for XAPK manifest parsing, path validation (ZIP-Slip guard),
 * ABI split filtering, and version conflict comparison.
 */
object PackageArchiveUtils {
    private val KNOWN_ABIS = listOf(
        "arm64_v8a" to "arm64-v8a",
        "armeabi_v7a" to "armeabi-v7a",
        "armeabi" to "armeabi",
        "x86_64" to "x86_64",
        "x86" to "x86"
    )

    fun detectPackageKind(fileName: String): PackageKind {
        return when (FileFormatUtils.extractExtension(fileName).lowercase(Locale.ROOT)) {
            "apk" -> PackageKind.APK
            "xapk" -> PackageKind.XAPK
            else -> PackageKind.UNSUPPORTED
        }
    }

    fun isInstallablePackage(item: FileItem): Boolean {
        if (item.isDirectory) return false
        return detectPackageKind(item.name) != PackageKind.UNSUPPORTED
    }

    fun isSafeZipEntryName(entryName: String): Boolean {
        if (entryName.isBlank() || entryName.contains('\u0000')) return false
        if (entryName.startsWith("/") || entryName.startsWith("\\")) return false
        val normalized = entryName.replace('\\', '/')
        val segments = normalized.split('/')
        return segments.none { it == ".." }
    }

    fun detectAbiTag(entryName: String): String? {
        val lower = entryName.lowercase(Locale.ROOT)
        for ((underscoreAbi, standardAbi) in KNOWN_ABIS) {
            if (lower.contains("config.$underscoreAbi") ||
                lower.contains("split_$underscoreAbi") ||
                lower.contains(".$standardAbi.")
            ) {
                return standardAbi
            }
        }
        return null
    }

    fun filterCompatibleSplits(
        splits: List<SplitApkEntry>,
        deviceAbis: Array<String>
    ): Pair<List<SplitApkEntry>, String?> {
        if (splits.isEmpty()) return emptyList<SplitApkEntry>() to "Archive contains no APK files."
        val abiSplits = splits.filter { it.abiTag != null }
        if (abiSplits.isEmpty()) return splits to null

        val matchingAbiSplits = abiSplits.filter { entry ->
            deviceAbis.any { it.equals(entry.abiTag, ignoreCase = true) }
        }
        val nonAbiSplits = splits.filter { it.abiTag == null }

        return if (matchingAbiSplits.isNotEmpty()) {
            val selectedAbi = deviceAbis.firstOrNull { devAbi ->
                matchingAbiSplits.any { it.abiTag.equals(devAbi, ignoreCase = true) }
            }
            val chosenAbiSplits = if (selectedAbi != null) {
                matchingAbiSplits.filter { it.abiTag.equals(selectedAbi, ignoreCase = true) }
            } else {
                listOf(matchingAbiSplits.first())
            }
            (nonAbiSplits + chosenAbiSplits) to null
        } else {
            val pkgAbis = abiSplits.mapNotNull { it.abiTag }.distinct().joinToString(", ")
            val devAbis = deviceAbis.joinToString(", ").ifBlank { "unknown" }
            val warn = "This XAPK contains ABI splits for ($pkgAbis) which may not match this device ($devAbis)."
            (nonAbiSplits + abiSplits) to warn
        }
    }

    fun resolveVersionConflict(
        installedVersionCode: Long?,
        archiveVersionCode: Long
    ): VersionConflictStatus {
        if (installedVersionCode == null) return VersionConflictStatus.NEW_INSTALL
        if (archiveVersionCode <= 0L) return VersionConflictStatus.UNKNOWN
        return when {
            archiveVersionCode > installedVersionCode -> VersionConflictStatus.UPGRADE
            archiveVersionCode == installedVersionCode -> VersionConflictStatus.SAME_VERSION
            else -> VersionConflictStatus.DOWNGRADE_CONFLICT
        }
    }

    fun parseXapkManifestJson(jsonText: String): XapkManifestParseResult {
        return runCatching {
            val root = JSONObject(jsonText)
            val splitMap = mutableMapOf<String, String>()
            val splitArr = root.optJSONArray("split_apks")
            if (splitArr != null) {
                for (i in 0 until splitArr.length()) {
                    val obj = splitArr.optJSONObject(i) ?: continue
                    val file = obj.optString("file").trim()
                    val id = obj.optString("id").trim().ifEmpty { file.removeSuffix(".apk") }
                    if (file.isNotEmpty() && isSafeZipEntryName(file)) {
                        splitMap[file] = id
                    }
                }
            }

            val expansionMap = mutableMapOf<String, String>()
            val expArr = root.optJSONArray("expansions")
            if (expArr != null) {
                for (i in 0 until expArr.length()) {
                    val obj = expArr.optJSONObject(i) ?: continue
                    val file = obj.optString("file").trim()
                    val installPath = obj.optString("install_path").trim()
                    if (file.isNotEmpty() && isSafeZipEntryName(file)) {
                        expansionMap[file] = installPath
                    }
                }
            }

            val minSdkRaw = root.optString("min_sdk_version").trim()
            val targetSdkRaw = root.optString("target_sdk_version").trim()
            val versionCodeRaw = root.optString("version_code").trim()

            XapkManifestParseResult(
                packageName = root.optString("package_name").trim().ifEmpty { null },
                appName = root.optString("name").trim().ifEmpty { null },
                versionName = root.optString("version_name").trim().ifEmpty { null },
                versionCode = versionCodeRaw.toLongOrNull() ?: root.optLong("version_code", 0L).takeIf { it > 0L },
                minSdk = minSdkRaw.toIntOrNull() ?: root.optInt("min_sdk_version", 0).takeIf { it > 0 },
                targetSdk = targetSdkRaw.toIntOrNull() ?: root.optInt("target_sdk_version", 0).takeIf { it > 0 },
                iconEntryName = root.optString("icon").trim().ifEmpty { null },
                splitManifestIds = splitMap,
                expansionPaths = expansionMap,
                hasValidManifestJson = true
            )
        }.getOrElse {
            XapkManifestParseResult(
                packageName = null,
                appName = null,
                versionName = null,
                versionCode = null,
                minSdk = null,
                targetSdk = null,
                iconEntryName = null,
                splitManifestIds = emptyMap(),
                expansionPaths = emptyMap(),
                hasValidManifestJson = false
            )
        }
    }

    fun isZipSignature(header: ByteArray): Boolean =
        header.size >= 4 &&
            header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            ((header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                (header[2] == 0x05.toByte() && header[3] == 0x06.toByte()))
}

/**
 * Manages real Android `.apk` inspection, `.xapk` split-package validation, unknown-app-source
 * authorization checks, native `PackageInstaller` session commits, and scoped-storage-compliant
 * OBB handling. Never silently installs or bypasses Android system confirmation dialogs.
 */
class PackageInstallManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val installCacheDir: File by lazy {
        File(appContext.cacheDir, INSTALL_CACHE_SUBDIR).apply { mkdirs() }
    }

    private val _state = MutableStateFlow<PackageInstallState>(PackageInstallState.Idle)
    val state: StateFlow<PackageInstallState> = _state.asStateFlow()

    @Volatile
    private var activeSessionId: Int = -1

    @Volatile
    private var activeItem: FileItem? = null

    @Volatile
    private var activeMetadata: ApkMetadata? = null

    @Volatile
    private var pendingObbNote: String? = null

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun dismiss() {
        val current = _state.value
        if (current !is PackageInstallState.Preparing &&
            current !is PackageInstallState.Installing &&
            current !is PackageInstallState.AwaitingSystemConfirmation
        ) {
            cleanupStagedFiles()
            activeItem = null
            activeMetadata = null
            pendingObbNote = null
            _state.value = PackageInstallState.Idle
        }
    }

    fun forceReset() {
        cleanupStagedFiles()
        activeSessionId = -1
        activeItem = null
        activeMetadata = null
        pendingObbNote = null
        _state.value = PackageInstallState.Idle
    }

    suspend fun inspectPackage(item: FileItem) {
        val kind = PackageArchiveUtils.detectPackageKind(item.name)
        if (kind == PackageKind.UNSUPPORTED) {
            _state.value = PackageInstallState.Error(
                item = item,
                metadata = null,
                title = "Unsupported package",
                message = "Only .apk and .xapk Android package files are supported for installation.",
                canRetry = false
            )
            return
        }

        activeItem = item
        activeMetadata = null
        pendingObbNote = null
        _state.value = PackageInstallState.Inspecting(item.name)

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val stagedFile = resolveReadableFile(item, kind)
                if (!hasZipSignature(stagedFile)) {
                    throw IOException("File is corrupt, incomplete, or not a valid Android package archive.")
                }
                when (kind) {
                    PackageKind.APK -> inspectApkFile(item, stagedFile)
                    PackageKind.XAPK -> inspectXapkFile(item, stagedFile)
                    PackageKind.UNSUPPORTED -> error("Unsupported")
                }
            }
        }

        result.onSuccess { meta ->
            activeMetadata = meta
            if (!canRequestPackageInstalls()) {
                _state.value = PackageInstallState.NeedsInstallPermission(item, meta)
            } else {
                _state.value = PackageInstallState.Ready(item, meta)
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            _state.value = PackageInstallState.Error(
                item = item,
                metadata = null,
                title = "Couldn't read ${kind.label}",
                message = err.message ?: "The package file could not be validated.",
                detail = err.javaClass.simpleName,
                canRetry = true
            )
        }
    }

    /**
     * Re-checks unknown-source authorization after the user returns from Android Settings.
     */
    fun recheckInstallPermission() {
        val current = _state.value
        if (current is PackageInstallState.NeedsInstallPermission && canRequestPackageInstalls()) {
            _state.value = PackageInstallState.Ready(current.item, current.metadata)
        }
    }

    /**
     * Re-queries PackageManager to update installed status and version comparison after
     * an install or uninstall completes externally.
     */
    fun refreshInstalledStatus(metadata: ApkMetadata): ApkMetadata {
        if (metadata.packageName.isBlank() || metadata.packageName == "Unknown") return metadata
        val installedInfo = getInstalledPackageInfo(appContext.packageManager, metadata.packageName)
        val installedVerCode = installedInfo?.let { extractVersionCode(it) }
        val installedVerName = installedInfo?.versionName
        val conflict = PackageArchiveUtils.resolveVersionConflict(installedVerCode, metadata.versionCode)
        val updated = metadata.copy(
            isInstalled = installedInfo != null,
            installedVersionName = installedVerName,
            installedVersionCode = installedVerCode,
            versionConflict = conflict
        )
        activeMetadata = updated
        val current = _state.value
        if (current is PackageInstallState.Ready && current.metadata.packageName == metadata.packageName) {
            _state.value = current.copy(metadata = updated)
        } else if (current is PackageInstallState.NeedsInstallPermission && current.metadata.packageName == metadata.packageName) {
            _state.value = current.copy(metadata = updated)
        }
        return updated
    }

    fun isPackageLaunchable(packageName: String): Boolean {
        if (packageName.isBlank() || packageName == "Unknown") return false
        return runCatching {
            appContext.packageManager.getLaunchIntentForPackage(packageName) != null
        }.getOrDefault(false)
    }

    /**
     * Launches the installed application via its launcher Activity. Returns a descriptive
     * failure if the package is not installed or has no launchable entry point.
     */
    fun launchInstalledApp(packageName: String): Result<Unit> {
        if (packageName.isBlank() || packageName == "Unknown") {
            return Result.failure(IllegalStateException("Package name is unavailable."))
        }
        val pm = appContext.packageManager
        val installed = getInstalledPackageInfo(pm, packageName)
        if (installed == null) {
            return Result.failure(IllegalStateException("This app is not installed yet. Tap Install first."))
        }
        val launchIntent = runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return Result.failure(
                IllegalStateException("Installed, but this package has no launchable screen (for example, a background service, plugin, or system component).")
            )
        return runCatching {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(launchIntent)
        }
    }

    fun openAppInfoSettings(packageName: String): Boolean {
        if (packageName.isBlank() || packageName == "Unknown") return false
        return runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun launchUninstallIntent(packageName: String): Boolean {
        if (packageName.isBlank() || packageName == "Unknown") return false
        return runCatching {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Launches Android's native system installer for an APK via [Intent.ACTION_VIEW] with a
     * content:// FileProvider URI (always shows Android's native confirmation UI).
     */
    fun launchNativeApkInstallerIntent(item: FileItem, metadata: ApkMetadata): Boolean {
        return runCatching {
            val file = metadata.stagedSourcePath?.let(::File)?.takeIf { it.exists() && it.canRead() }
                ?: item.path?.let(::File)?.takeIf { it.exists() && it.canRead() }
                ?: return false
            val shareUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(shareUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            _state.value = PackageInstallState.AwaitingSystemConfirmation(
                packageName = metadata.packageName,
                appName = metadata.appName,
                sessionId = -1
            )
            true
        }.getOrDefault(false)
    }

    suspend fun startInstall(item: FileItem, metadata: ApkMetadata) {
        if (!canRequestPackageInstalls()) {
            _state.value = PackageInstallState.NeedsInstallPermission(item, metadata)
            return
        }

        activeItem = item
        activeMetadata = metadata
        pendingObbNote = null

        val result = withContext(Dispatchers.IO) {
            runCatching {
                when (metadata.kind) {
                    PackageKind.APK -> installSingleApkSession(item, metadata)
                    PackageKind.XAPK -> installXapkSession(item, metadata)
                    PackageKind.UNSUPPORTED -> throw IllegalArgumentException("Unsupported package type")
                }
            }
        }

        result.onFailure { err ->
            if (err is CancellationException) {
                _state.value = PackageInstallState.Cancelled(metadata.appName)
                return@onFailure
            }
            _state.value = PackageInstallState.Error(
                item = item,
                metadata = metadata,
                title = "Installation failed",
                message = err.message ?: "Unable to prepare package installer session.",
                detail = err.javaClass.simpleName,
                canRetry = true
            )
        }
    }

    /**
     * Handles real [PackageInstaller] session commit callbacks forwarded by [InstallResultReceiver].
     */
    fun onSessionEvent(event: InstallSessionEvent) {
        if (activeSessionId != -1 && event.sessionId != -1 && event.sessionId != activeSessionId) {
            return
        }
        val meta = activeMetadata
        val appName = meta?.appName ?: event.packageName ?: "App"
        val pkgName = event.packageName ?: meta?.packageName.orEmpty()

        when (event.status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                _state.value = PackageInstallState.AwaitingSystemConfirmation(
                    packageName = pkgName,
                    appName = appName,
                    sessionId = event.sessionId
                )
            }
            PackageInstaller.STATUS_SUCCESS -> {
                val obbNote = pendingObbNote
                cleanupStagedFiles()
                activeSessionId = -1
                _state.value = PackageInstallState.Success(
                    packageName = pkgName,
                    appName = appName,
                    summary = "$appName installed successfully.",
                    obbNote = obbNote
                )
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                cleanupStagedFiles()
                activeSessionId = -1
                _state.value = PackageInstallState.Cancelled(
                    appName = appName,
                    message = "Installation of $appName was cancelled."
                )
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                cleanupStagedFiles()
                activeSessionId = -1
                _state.value = PackageInstallState.Error(
                    item = activeItem,
                    metadata = meta,
                    title = "Version or signature conflict",
                    message = "This package conflicts with an already installed version of $appName. Uninstall the existing app first if signatures differ or this is a downgrade.",
                    detail = event.message,
                    canRetry = true
                )
            }
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                cleanupStagedFiles()
                activeSessionId = -1
                _state.value = PackageInstallState.Error(
                    item = activeItem,
                    metadata = meta,
                    title = "Incompatible package",
                    message = "$appName is not compatible with this device's CPU architecture or Android version.",
                    detail = event.message,
                    canRetry = false
                )
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                cleanupStagedFiles()
                activeSessionId = -1
                _state.value = PackageInstallState.Error(
                    item = activeItem,
                    metadata = meta,
                    title = "Insufficient storage",
                    message = "Not enough free storage space to install $appName. Free up space and try again.",
                    detail = event.message,
                    canRetry = true
                )
            }
            PackageInstaller.STATUS_FAILURE_INVALID -> {
                cleanupStagedFiles()
                activeSessionId = -1
                _state.value = PackageInstallState.Error(
                    item = activeItem,
                    metadata = meta,
                    title = "Invalid package",
                    message = "Android rejected this package because it is malformed, corrupted, or unsigned.",
                    detail = event.message,
                    canRetry = false
                )
            }
            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                cleanupStagedFiles()
                activeSessionId = -1
                _state.value = PackageInstallState.Error(
                    item = activeItem,
                    metadata = meta,
                    title = "Blocked by Android security",
                    message = "Installation was blocked by system policy or device security settings.",
                    detail = event.message,
                    canRetry = false
                )
            }
            else -> {
                cleanupStagedFiles()
                activeSessionId = -1
                _state.value = PackageInstallState.Error(
                    item = activeItem,
                    metadata = meta,
                    title = "Installation failed",
                    message = event.message?.takeIf { it.isNotBlank() }
                        ?: "Android could not complete installing $appName.",
                    detail = "Status code: ${event.status}",
                    canRetry = true
                )
            }
        }
    }

    private suspend fun installSingleApkSession(item: FileItem, metadata: ApkMetadata) {
        val apkFile = metadata.stagedSourcePath?.let(::File)?.takeIf { it.exists() && it.canRead() }
            ?: item.path?.let(::File)?.takeIf { it.exists() && it.canRead() }
            ?: resolveReadableFile(item, PackageKind.APK)

        ensureSufficientSpace(apkFile.length())
        _state.value = PackageInstallState.Preparing(
            appName = metadata.appName,
            message = "Preparing APK package…",
            progressFraction = 0.05f
        )

        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            if (metadata.packageName.isNotBlank()) setAppPackageName(metadata.packageName)
            setSize(apkFile.length().coerceAtLeast(1L))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }

        val sessionId = installer.createSession(params)
        activeSessionId = sessionId
        val session = installer.openSession(sessionId)
        try {
            val total = apkFile.length().coerceAtLeast(1L)
            FileInputStream(apkFile).use { input ->
                session.openWrite("base.apk", 0L, total).use { out ->
                    streamCopyWithProgress(input, out, total) { copied, target ->
                        val frac = (copied.toFloat() / target.toFloat()).coerceIn(0f, 1f)
                        _state.value = PackageInstallState.Preparing(
                            appName = metadata.appName,
                            message = "Streaming APK (${(frac * 100).toInt()}%)…",
                            progressFraction = 0.05f + frac * 0.85f
                        )
                    }
                    session.fsync(out)
                }
            }
            _state.value = PackageInstallState.Installing(
                appName = metadata.appName,
                message = "Opening Android installer…",
                progressFraction = 0.94f
            )
            session.commit(createCommitPendingIntent(sessionId).intentSender)
        } catch (t: Throwable) {
            runCatching { session.abandon() }
            activeSessionId = -1
            throw t
        } finally {
            runCatching { session.close() }
        }
    }

    private suspend fun installXapkSession(item: FileItem, metadata: ApkMetadata) {
        val xapkFile = metadata.stagedSourcePath?.let(::File)?.takeIf { it.exists() && it.canRead() }
            ?: resolveReadableFile(item, PackageKind.XAPK)

        val (selectedSplits, _) = PackageArchiveUtils.filterCompatibleSplits(
            splits = metadata.splitEntries,
            deviceAbis = Build.SUPPORTED_ABIS ?: emptyArray()
        )
        if (selectedSplits.isEmpty()) {
            throw IllegalStateException("No compatible APK split files found in this XAPK archive.")
        }

        val requiredBytes = selectedSplits.sumOf { it.sizeBytes } + metadata.obbEntries.sumOf { it.sizeBytes }
        ensureSufficientSpace(requiredBytes)

        val installer = appContext.packageManager.packageInstaller
        val totalSplitBytes = selectedSplits.sumOf { it.sizeBytes.coerceAtLeast(1L) }.coerceAtLeast(1L)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            if (metadata.packageName.isNotBlank() && metadata.packageName != "Unknown") {
                setAppPackageName(metadata.packageName)
            }
            setSize(totalSplitBytes)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }

        val sessionId = installer.createSession(params)
        activeSessionId = sessionId
        val session = installer.openSession(sessionId)
        var writtenTotal = 0L

        try {
            ZipFile(xapkFile).use { zip ->
                for ((idx, split) in selectedSplits.withIndex()) {
                    coroutineContext.ensureActive()
                    if (!PackageArchiveUtils.isSafeZipEntryName(split.entryName)) {
                        throw SecurityException("Unsafe archive entry rejected: ${split.entryName}")
                    }
                    val entry = zip.getEntry(split.entryName)
                        ?: throw IOException("Missing APK entry inside XAPK: ${split.entryName}")
                    val safeWriteName = split.entryName.substringAfterLast('/').ifBlank { "split_$idx.apk" }
                    val expectedEntrySize = entry.size.takeIf { it > 0L } ?: -1L
                    zip.getInputStream(entry).use { input ->
                        session.openWrite(safeWriteName, 0L, expectedEntrySize).use { out ->
                            val buf = ByteArray(STREAM_BUFFER_SIZE)
                            var read = input.read(buf)
                            while (read >= 0) {
                                coroutineContext.ensureActive()
                                if (read > 0) {
                                    out.write(buf, 0, read)
                                    writtenTotal += read
                                    val frac = (writtenTotal.toFloat() / totalSplitBytes.toFloat()).coerceIn(0f, 1f)
                                    _state.value = PackageInstallState.Preparing(
                                        appName = metadata.appName,
                                        message = "Adding split ${idx + 1}/${selectedSplits.size}: $safeWriteName",
                                        progressFraction = 0.05f + frac * 0.72f
                                    )
                                }
                                read = input.read(buf)
                            }
                            session.fsync(out)
                        }
                    }
                }

                // Extract OBB assets only to permitted Android locations (never bypassing scoped storage)
                if (metadata.obbEntries.isNotEmpty()) {
                    _state.value = PackageInstallState.Preparing(
                        appName = metadata.appName,
                        message = "Preparing ${metadata.obbEntries.size} OBB expansion file(s)…",
                        progressFraction = 0.84f
                    )
                    pendingObbNote = extractObbAssetsSafely(zip, metadata.obbEntries, metadata.packageName)
                }
            }

            _state.value = PackageInstallState.Installing(
                appName = metadata.appName,
                message = "Opening Android installer for ${selectedSplits.size} component(s)…",
                progressFraction = 0.94f
            )
            session.commit(createCommitPendingIntent(sessionId).intentSender)
        } catch (t: Throwable) {
            runCatching { session.abandon() }
            activeSessionId = -1
            throw t
        } finally {
            runCatching { session.close() }
        }
    }

    /**
     * Stages OBB expansion files into Android-permitted storage locations only.
     * On Android 11+ (API 30+), direct writes into `/Android/obb/<other.pkg>` are blocked by
     * scoped storage, so we place them cleanly in `Downloads/SLYDE_OBB/<pkg>/` and inform the user
     * honestly without attempting to bypass system restrictions.
     */
    private suspend fun extractObbAssetsSafely(
        zip: ZipFile,
        obbEntries: List<ObbAssetEntry>,
        packageName: String
    ): String {
        val safePkg = packageName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app_data" }
        var directWritten = 0
        var stagedToDownloads = 0

        val directObbDir = File(Environment.getExternalStorageDirectory(), "Android/obb/$safePkg")
        val fallbackDownloadsDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "SLYDE_OBB/$safePkg"
        )

        val canWriteDirectObb = Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            runCatching { (directObbDir.exists() || directObbDir.mkdirs()) && directObbDir.canWrite() }
                .getOrDefault(false)

        for (obb in obbEntries) {
            coroutineContext.ensureActive()
            if (!PackageArchiveUtils.isSafeZipEntryName(obb.entryName)) continue
            val entry = zip.getEntry(obb.entryName) ?: continue
            val fileName = obb.entryName.substringAfterLast('/').ifBlank { continue }

            val placedDirect = if (canWriteDirectObb) {
                runCatching {
                    val dest = File(directObbDir, fileName)
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(dest).use { output ->
                            input.copyTo(output, bufferSize = STREAM_BUFFER_SIZE)
                        }
                    }
                    true
                }.getOrDefault(false)
            } else {
                false
            }

            if (placedDirect) {
                directWritten++
            } else {
                val placedFallback = runCatching {
                    if (!fallbackDownloadsDir.exists()) fallbackDownloadsDir.mkdirs()
                    val dest = File(fallbackDownloadsDir, fileName)
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(dest).use { output ->
                            input.copyTo(output, bufferSize = STREAM_BUFFER_SIZE)
                        }
                    }
                    true
                }.getOrDefault(false)
                if (placedFallback) stagedToDownloads++
            }
        }

        return when {
            directWritten == obbEntries.size ->
                "Copied $directWritten OBB file(s) to Android/obb/$safePkg."
            stagedToDownloads > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                "Android 11+ restricts direct writes to Android/obb. Saved $stagedToDownloads OBB file(s) to Downloads/SLYDE_OBB/$safePkg."
            stagedToDownloads > 0 ->
                "Saved $stagedToDownloads OBB file(s) to Downloads/SLYDE_OBB/$safePkg."
            else ->
                "OBB files could not be extracted due to storage restrictions."
        }
    }

    private fun inspectApkFile(item: FileItem, apkFile: File): ApkMetadata {
        val pm = appContext.packageManager
        val info: PackageInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
            ?: throw IOException("Unable to parse AndroidManifest inside this APK. The file may be corrupt.")
        val appInfo = info.applicationInfo?.apply {
            sourceDir = apkFile.absolutePath
            publicSourceDir = apkFile.absolutePath
        }
        val pkgName = info.packageName.orEmpty()
        val appName = runCatching {
            appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: item.name.removeSuffix(".apk")
        val versionName = info.versionName ?: "1.0"
        val versionCode = extractVersionCode(info)
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo?.minSdkVersion else null
        val targetSdk = appInfo?.targetSdkVersion?.takeIf { it > 0 }
        val iconBitmap = runCatching { appInfo?.loadIcon(pm)?.toImageBitmapSafe(144) }.getOrNull()

        val installedInfo = getInstalledPackageInfo(pm, pkgName)
        val installedVerCode = installedInfo?.let { extractVersionCode(it) }
        val installedVerName = installedInfo?.versionName
        val conflict = PackageArchiveUtils.resolveVersionConflict(installedVerCode, versionCode)

        val warning = if (minSdk != null && minSdk > Build.VERSION.SDK_INT) {
            "Requires Android API $minSdk or newer (this device runs API ${Build.VERSION.SDK_INT})."
        } else null

        val (certSubject, certSha256) = extractArchiveSigningInfo(pm, apkFile.absolutePath)

        return ApkMetadata(
            kind = PackageKind.APK,
            packageName = pkgName,
            appName = appName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            icon = iconBitmap,
            fileSizeBytes = apkFile.length().coerceAtLeast(item.sizeBytes),
            sourceFileName = item.name,
            isInstalled = installedInfo != null,
            installedVersionName = installedVerName,
            installedVersionCode = installedVerCode,
            versionConflict = conflict,
            validationWarning = warning,
            stagedSourcePath = apkFile.absolutePath,
            signingSubject = certSubject,
            signingSha256 = certSha256
        )
    }

    private fun inspectXapkFile(item: FileItem, xapkFile: File): ApkMetadata {
        val pm = appContext.packageManager
        val discoveredSplits = mutableListOf<SplitApkEntry>()
        val discoveredObbs = mutableListOf<ObbAssetEntry>()
        var manifestResult: XapkManifestParseResult? = null
        var iconBytes: ByteArray? = null

        ZipFile(xapkFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry: ZipEntry = entries.nextElement()
                if (entry.isDirectory) continue
                val name = entry.name
                if (!PackageArchiveUtils.isSafeZipEntryName(name)) {
                    throw SecurityException("Unsafe archive path detected inside XAPK: $name")
                }
                val lower = name.lowercase(Locale.ROOT)
                when {
                    lower == "manifest.json" && entry.size <= MAX_MANIFEST_BYTES -> {
                        val jsonText = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                        manifestResult = PackageArchiveUtils.parseXapkManifestJson(jsonText)
                    }
                    lower.endsWith(".apk") -> {
                        val fileName = name.substringAfterLast('/')
                        val isBase = fileName.equals("base.apk", ignoreCase = true) ||
                            (!fileName.startsWith("config.", ignoreCase = true) &&
                                !fileName.contains("split_", ignoreCase = true))
                        discoveredSplits.add(
                            SplitApkEntry(
                                entryName = name,
                                sizeBytes = entry.size.coerceAtLeast(0L),
                                isBase = isBase,
                                splitName = fileName.removeSuffix(".apk"),
                                abiTag = PackageArchiveUtils.detectAbiTag(fileName)
                            )
                        )
                    }
                    lower.endsWith(".obb") -> {
                        val relPath = name.replace('\\', '/')
                        val pkgGuess = relPath.split('/').let { segs ->
                            val obbIdx = segs.indexOfFirst { it.equals("obb", ignoreCase = true) }
                            if (obbIdx >= 0 && obbIdx + 1 < segs.lastIndex) segs[obbIdx + 1] else ""
                        }
                        discoveredObbs.add(
                            ObbAssetEntry(
                                entryName = name,
                                targetRelativePath = relPath,
                                packageName = pkgGuess,
                                sizeBytes = entry.size.coerceAtLeast(0L)
                            )
                        )
                    }
                }
            }

            // Try reading embedded icon referenced by manifest.json or default icon.png
            val iconEntryName = manifestResult?.iconEntryName ?: "icon.png"
            if (PackageArchiveUtils.isSafeZipEntryName(iconEntryName)) {
                val iconEntry = zip.getEntry(iconEntryName)
                if (iconEntry != null && iconEntry.size in 1..MAX_ICON_BYTES) {
                    iconBytes = zip.getInputStream(iconEntry).use { it.readBytes() }
                }
            }
        }

        if (discoveredSplits.isEmpty()) {
            throw IOException("This XAPK archive contains no APK files. It may be corrupted or unsupported.")
        }

        val sortedSplits = discoveredSplits.sortedWith(
            compareByDescending<SplitApkEntry> { it.isBase }.thenBy { it.entryName.lowercase(Locale.ROOT) }
        )

        // Probe base APK directly when manifest.json is missing or incomplete
        var fallbackPkg: String? = null
        var fallbackLabel: String? = null
        var fallbackVerName: String? = null
        var fallbackVerCode: Long? = null
        var fallbackMinSdk: Int? = null
        var fallbackTargetSdk: Int? = null
        var fallbackIcon: ImageBitmap? = null
        var fallbackCertSubject: String? = null
        var fallbackCertSha256: String? = null

        val manifest = manifestResult
        val baseEntry = sortedSplits.first()
        val tempBase = File(installCacheDir, "probe_${UUID.randomUUID()}.apk")
        try {
            ZipFile(xapkFile).use { zip ->
                zip.getEntry(baseEntry.entryName)?.let { ze ->
                    zip.getInputStream(ze).use { input ->
                        FileOutputStream(tempBase).use { out -> input.copyTo(out, STREAM_BUFFER_SIZE) }
                    }
                }
            }
            if (tempBase.exists() && tempBase.length() > 0L) {
                val (subj, sha) = extractArchiveSigningInfo(pm, tempBase.absolutePath)
                fallbackCertSubject = subj
                fallbackCertSha256 = sha
                if (manifest == null || manifest.packageName.isNullOrBlank() || iconBytes == null) {
                    getArchivePackageInfo(pm, tempBase.absolutePath)?.let { info ->
                        fallbackPkg = info.packageName
                        fallbackVerName = info.versionName
                        fallbackVerCode = extractVersionCode(info)
                        val appInfo = info.applicationInfo?.apply {
                            sourceDir = tempBase.absolutePath
                            publicSourceDir = tempBase.absolutePath
                        }
                        fallbackLabel = runCatching { appInfo?.loadLabel(pm)?.toString() }.getOrNull()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            fallbackMinSdk = appInfo?.minSdkVersion
                        }
                        fallbackTargetSdk = appInfo?.targetSdkVersion?.takeIf { it > 0 }
                        if (iconBytes == null) {
                            fallbackIcon = runCatching { appInfo?.loadIcon(pm)?.toImageBitmapSafe(144) }.getOrNull()
                        }
                    }
                }
            }
        } finally {
            runCatching { tempBase.delete() }
        }

        val resolvedPkg = manifest?.packageName ?: fallbackPkg ?: "Unknown"
        val resolvedName = manifest?.appName ?: fallbackLabel ?: item.name.removeSuffix(".xapk")
        val resolvedVerName = manifest?.versionName ?: fallbackVerName ?: "Unknown"
        val resolvedVerCode = manifest?.versionCode ?: fallbackVerCode ?: 0L
        val resolvedMinSdk = manifest?.minSdk ?: fallbackMinSdk
        val resolvedTargetSdk = manifest?.targetSdk ?: fallbackTargetSdk
        val iconBitmap = iconBytes?.let { bytes ->
            runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } ?: fallbackIcon

        val installedInfo = if (resolvedPkg != "Unknown") getInstalledPackageInfo(pm, resolvedPkg) else null
        val installedVerCode = installedInfo?.let { extractVersionCode(it) }
        val installedVerName = installedInfo?.versionName
        val conflict = PackageArchiveUtils.resolveVersionConflict(installedVerCode, resolvedVerCode)

        val (_, abiWarn) = PackageArchiveUtils.filterCompatibleSplits(
            splits = sortedSplits,
            deviceAbis = Build.SUPPORTED_ABIS ?: emptyArray()
        )

        val validationWarn = when {
            manifest == null -> "manifest.json missing; parsed APK components directly."
            resolvedMinSdk != null && resolvedMinSdk > Build.VERSION.SDK_INT ->
                "Requires Android API $resolvedMinSdk or newer (this device runs API ${Build.VERSION.SDK_INT})."
            else -> null
        }

        return ApkMetadata(
            kind = PackageKind.XAPK,
            packageName = resolvedPkg,
            appName = resolvedName,
            versionName = resolvedVerName,
            versionCode = resolvedVerCode,
            minSdk = resolvedMinSdk,
            targetSdk = resolvedTargetSdk,
            icon = iconBitmap,
            fileSizeBytes = xapkFile.length().coerceAtLeast(item.sizeBytes),
            sourceFileName = item.name,
            isInstalled = installedInfo != null,
            installedVersionName = installedVerName,
            installedVersionCode = installedVerCode,
            versionConflict = conflict,
            splitEntries = sortedSplits,
            obbEntries = discoveredObbs.map { obb ->
                if (obb.packageName.isBlank() && resolvedPkg != "Unknown") obb.copy(packageName = resolvedPkg) else obb
            },
            abiWarning = abiWarn,
            validationWarning = validationWarn,
            stagedSourcePath = xapkFile.absolutePath,
            signingSubject = fallbackCertSubject,
            signingSha256 = fallbackCertSha256
        )
    }

    private suspend fun resolveReadableFile(item: FileItem, kind: PackageKind): File {
        val local = item.path?.let(::File)
        if (local != null && local.exists() && local.isFile && local.canRead()) {
            return local
        }
        // Stream from ContentResolver (SAF / USB OTG / MediaStore) into private cache without loading into RAM
        cleanupStagedFiles()
        if (!installCacheDir.exists()) installCacheDir.mkdirs()
        val ext = if (kind == PackageKind.XAPK) "xapk" else "apk"
        val dest = File(installCacheDir, "staged_${UUID.randomUUID()}.$ext")
        if (item.sizeBytes > 0L) {
            ensureSufficientSpace(item.sizeBytes)
        }
        val input = appContext.contentResolver.openInputStream(item.uri)
            ?: throw IOException("Unable to read package file. Check storage or USB drive access.")
        input.use { src ->
            FileOutputStream(dest).use { out ->
                streamCopyWithProgress(src, out, item.sizeBytes.coerceAtLeast(0L)) { _, _ -> }
            }
        }
        if (dest.length() == 0L) {
            runCatching { dest.delete() }
            throw IOException("Package file is empty (0 bytes).")
        }
        return dest
    }

    private suspend fun streamCopyWithProgress(
        input: InputStream,
        output: java.io.OutputStream,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit
    ) {
        val buf = ByteArray(STREAM_BUFFER_SIZE)
        var copied = 0L
        var lastEmit = 0L
        var read = input.read(buf)
        while (read >= 0) {
            coroutineContext.ensureActive()
            if (read > 0) {
                output.write(buf, 0, read)
                copied += read
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 120L || (totalBytes > 0L && copied >= totalBytes)) {
                    lastEmit = now
                    onProgress(copied, maxOf(totalBytes, copied))
                }
            }
            read = input.read(buf)
        }
    }

    private fun ensureSufficientSpace(requiredBytes: Long) {
        if (requiredBytes <= 0L) return
        val stat = runCatching { StatFs(appContext.cacheDir.absolutePath) }.getOrNull() ?: return
        val available = stat.availableBytes
        val safetyBuffer = 32L * 1024L * 1024L
        if (available < requiredBytes + safetyBuffer) {
            throw IOException(
                "Not enough free space. Needs ${FileFormatUtils.formatBytes(requiredBytes)}, " +
                    "only ${FileFormatUtils.formatBytes(available)} available."
            )
        }
    }

    private fun hasZipSignature(file: File): Boolean {
        return runCatching {
            FileInputStream(file).use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 && PackageArchiveUtils.isZipSignature(header)
            }
        }.getOrDefault(false)
    }

    private fun getArchivePackageInfo(pm: PackageManager, path: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(path, 0)
            }
        }.getOrNull()
    }

    private fun extractArchiveSigningInfo(pm: PackageManager, path: String): Pair<String?, String?> {
        return runCatching {
            val sigBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flags))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                val signingInfo = info?.signingInfo
                val sigs = if (signingInfo != null && signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info?.signatures?.firstOrNull()?.toByteArray()
            }
            if (sigBytes == null || sigBytes.isEmpty()) return@runCatching null to null
            val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
            val sha256Hex = digest.joinToString(":") { "%02X".format(it) }
            val subject = runCatching {
                val cf = CertificateFactory.getInstance("X.509")
                val cert = cf.generateCertificate(sigBytes.inputStream()) as? X509Certificate
                cert?.subjectX500Principal?.name
            }.getOrNull()
            subject to sha256Hex
        }.getOrDefault(null to null)
    }

    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        if (packageName.isBlank()) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.getOrNull()
    }

    private fun extractVersionCode(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    private fun createCommitPendingIntent(sessionId: Int): PendingIntent {
        val intent = Intent(appContext, InstallResultReceiver::class.java).apply {
            action = InstallResultReceiver.ACTION_INSTALL_COMMIT_RESULT
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // PackageInstaller MUST receive a mutable PendingIntent so Android can populate EXTRA_STATUS
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        return PendingIntent.getBroadcast(appContext, sessionId.coerceAtLeast(0), intent, flags)
    }

    private fun cleanupStagedFiles() {
        runCatching {
            installCacheDir.listFiles()?.forEach { child ->
                if (child.name.startsWith("staged_") || child.name.startsWith("probe_")) {
                    child.deleteRecursively()
                }
            }
        }
    }

    private fun Drawable.toImageBitmapSafe(targetSizePx: Int): ImageBitmap? {
        return runCatching {
            if (this is BitmapDrawable && bitmap != null && !bitmap.isRecycled) {
                bitmap.asImageBitmap()
            } else {
                val w = intrinsicWidth.takeIf { it > 0 } ?: targetSizePx
                val h = intrinsicHeight.takeIf { it > 0 } ?: targetSizePx
                val out = Bitmap.createBitmap(
                    w.coerceIn(1, targetSizePx * 2),
                    h.coerceIn(1, targetSizePx * 2),
                    Bitmap.Config.ARGB_8888
                )
                val canvas = Canvas(out)
                setBounds(0, 0, canvas.width, canvas.height)
                draw(canvas)
                out.asImageBitmap()
            }
        }.getOrNull()
    }
}
