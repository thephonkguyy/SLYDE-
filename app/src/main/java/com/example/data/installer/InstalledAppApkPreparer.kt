package com.example.data.installer

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

private const val APP_EDITOR_WORKSPACE_DIR = "app_editor_workspace"
private const val PREPARER_BUFFER_SIZE = 64 * 1024
private const val SAFETY_STORAGE_BUFFER_BYTES = 16L * 1024L * 1024L

sealed interface PreparedAppPackage {
    val workingFile: File
    val displayName: String
    val packageName: String
    val versionName: String
    val isSplitBundle: Boolean
    val splitCount: Int
    val isSystemApp: Boolean

    data class SingleApk(
        override val workingFile: File,
        override val displayName: String,
        override val packageName: String,
        override val versionName: String,
        override val isSystemApp: Boolean
    ) : PreparedAppPackage {
        override val isSplitBundle: Boolean = false
        override val splitCount: Int = 1
    }

    data class SplitXapkBundle(
        override val workingFile: File,
        override val displayName: String,
        override val packageName: String,
        override val versionName: String,
        override val isSystemApp: Boolean,
        val splitFileNames: List<String>
    ) : PreparedAppPackage {
        override val isSplitBundle: Boolean = true
        override val splitCount: Int = splitFileNames.size
    }
}

data class ResolvedAppApkPaths(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int?,
    val isSystemApp: Boolean,
    val baseApkPath: String,
    val splitApkPaths: List<String>,
    val splitNames: List<String>
) {
    val hasSplits: Boolean get() = splitApkPaths.isNotEmpty()
    val allPaths: List<String> get() = listOf(baseApkPath) + splitApkPaths
}

/**
 * Prepares safe, isolated working copies of installed applications' APK(s) inside SYLDE's
 * private cache workspace so the original installed package is never modified directly.
 *
 * - Single-APK apps are copied to a verified working `.apk`.
 * - Split-APK apps are bundled together (base + all accessible splits + `manifest.json`)
 *   into a working `.xapk` package so base APK is never silently misrepresented as standalone.
 */
object InstalledAppApkPreparer {

    suspend fun prepareWorkingCopy(
        context: Context,
        packageName: String,
        onProgress: (String) -> Unit = {}
    ): Result<PreparedAppPackage> = withContext(Dispatchers.IO) {
        runCatching {
            val resolved = resolveInstalledApkPaths(context, packageName)
                .getOrElse { throw it }
            val workDir = File(context.cacheDir, APP_EDITOR_WORKSPACE_DIR).apply { mkdirs() }
            pruneOldWorkspaces(workDir, maxKeep = 3)
            val availableBytes = queryAvailableBytes(context.cacheDir)
            prepareFromResolvedPaths(
                resolved = resolved,
                outputDir = workDir,
                availableStorageBytes = availableBytes,
                onProgress = onProgress
            ).getOrElse { throw it }
        }
    }

    fun resolveInstalledApkPaths(
        context: Context,
        packageName: String
    ): Result<ResolvedAppApkPaths> = runCatching {
        if (packageName.isBlank()) {
            throw IllegalArgumentException("Package name is empty or invalid.")
        }
        val pm = context.packageManager
        val pkgInfo: PackageInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            throw IllegalStateException("Application '$packageName' is no longer installed.")
        } catch (se: SecurityException) {
            throw SecurityException("Access denied by Android for package '$packageName'.", se)
        }

        val appInfo = pkgInfo.applicationInfo
            ?: throw IllegalStateException("Package '$packageName' exposes no accessible application info.")

        val basePath = appInfo.sourceDir?.takeIf { it.isNotBlank() }
            ?: appInfo.publicSourceDir?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Android did not provide a readable APK path for '$packageName'.")

        val rawSplits = appInfo.splitSourceDirs?.filter { it.isNotBlank() }.orEmpty()
            .ifEmpty { appInfo.splitPublicSourceDirs?.filter { it.isNotBlank() }.orEmpty() }
        val rawSplitNames = pkgInfo.splitNames?.toList().orEmpty()
        val alignedNames = rawSplits.mapIndexed { idx, path ->
            rawSplitNames.getOrNull(idx)?.takeIf { it.isNotBlank() }
                ?: File(path).name.removeSuffix(".apk")
        }

        val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val appName = runCatching { appInfo.loadLabel(pm).toString() }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: packageName
        val verName = pkgInfo.versionName ?: "1.0"
        val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else null
        val targetSdk = appInfo.targetSdkVersion.takeIf { it > 0 }

        ResolvedAppApkPaths(
            packageName = packageName,
            appName = appName,
            versionName = verName,
            versionCode = verCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            isSystemApp = isSys,
            baseApkPath = basePath,
            splitApkPaths = rawSplits,
            splitNames = alignedNames
        )
    }

    /**
     * Pure-ish helper tested directly by Robolectric with temp files and simulated storage limits.
     */
    suspend fun prepareFromResolvedPaths(
        resolved: ResolvedAppApkPaths,
        outputDir: File,
        availableStorageBytes: Long? = null,
        safetyMarginBytes: Long = SAFETY_STORAGE_BUFFER_BYTES,
        onProgress: (String) -> Unit = {}
    ): Result<PreparedAppPackage> = withContext(Dispatchers.IO) {
        runCatching {
            val baseFile = File(resolved.baseApkPath)
            if (!baseFile.exists()) {
                val hint = if (resolved.isSystemApp) {
                    "System application APK path is missing or protected by the OS."
                } else {
                    "Installed base APK file could not be found."
                }
                throw IOException("$hint (${baseFile.name})")
            }
            if (!baseFile.isFile || !baseFile.canRead()) {
                val hint = if (resolved.isSystemApp) {
                    "This system application's APK is protected and cannot be read."
                } else {
                    "Read permission denied for installed APK."
                }
                throw SecurityException(hint)
            }
            if (!hasValidZipHeader(baseFile)) {
                throw IOException("Base APK is unreadable, empty, or not a valid Android package archive.")
            }

            val splitFiles = resolved.splitApkPaths.mapIndexed { idx, path ->
                val f = File(path)
                val splitId = resolved.splitNames.getOrNull(idx)
                    ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    ?.ifBlank { "split_$idx" }
                    ?: "split_$idx"
                f to splitId
            }

            // Refuse to silently drop inaccessible split APKs and masquerade base as a complete app
            val inaccessibleSplits = splitFiles.filter { (f, _) -> !f.exists() || !f.isFile || !f.canRead() }
            if (inaccessibleSplits.isNotEmpty()) {
                val names = inaccessibleSplits.joinToString(", ") { it.first.name }
                throw IOException(
                    "This app uses split APKs, and ${inaccessibleSplits.size} split file(s) could not be accessed ($names). Cannot create a complete working copy."
                )
            }
            val invalidSplit = splitFiles.firstOrNull { (f, _) -> !hasValidZipHeader(f) }
            if (invalidSplit != null) {
                throw IOException("Split APK '${invalidSplit.first.name}' is corrupted or unreadable.")
            }

            val totalRequiredBytes = baseFile.length() + splitFiles.sumOf { it.first.length() }
            if (availableStorageBytes != null && availableStorageBytes < totalRequiredBytes + safetyMarginBytes) {
                throw IOException(
                    "Insufficient storage space to create a working copy. Needs about " +
                        "${(totalRequiredBytes / (1024 * 1024)).coerceAtLeast(1)} MB plus free headroom."
                )
            }

            if (!outputDir.exists()) outputDir.mkdirs()
            if (!outputDir.isDirectory || !outputDir.canWrite()) {
                throw IOException("Workspace directory '${outputDir.name}' is not writable.")
            }

            val safeLabel = sanitizeFileComponent(resolved.appName.ifBlank { resolved.packageName })
            val safeVer = sanitizeFileComponent(resolved.versionName.ifBlank { "1.0" })
            val token = UUID.randomUUID().toString().take(8)

            if (splitFiles.isEmpty()) {
                onProgress("Creating safe working copy of ${resolved.appName}…")
                val workFile = File(outputDir, "${safeLabel}_${safeVer}_${token}_work.apk")
                try {
                    FileInputStream(baseFile).use { input ->
                        FileOutputStream(workFile).use { output ->
                            val buf = ByteArray(PREPARER_BUFFER_SIZE)
                            var r = input.read(buf)
                            while (r >= 0) {
                                coroutineContext.ensureActive()
                                if (r > 0) output.write(buf, 0, r)
                                r = input.read(buf)
                            }
                        }
                    }
                } catch (t: Throwable) {
                    runCatching { workFile.delete() }
                    throw t
                }
                if (workFile.length() <= 0L || !hasValidZipHeader(workFile)) {
                    runCatching { workFile.delete() }
                    throw IOException("Working APK copy verification failed.")
                }
                PreparedAppPackage.SingleApk(
                    workingFile = workFile,
                    displayName = resolved.appName,
                    packageName = resolved.packageName,
                    versionName = resolved.versionName,
                    isSystemApp = resolved.isSystemApp
                )
            } else {
                onProgress("Bundling base APK and ${splitFiles.size} split APK(s)…")
                val workFile = File(outputDir, "${safeLabel}_${safeVer}_${token}_splits.xapk")
                val entryNames = mutableListOf<String>()
                try {
                    val splitJsonArray = JSONArray()
                    ZipOutputStream(FileOutputStream(workFile)).use { zos ->
                        // Add base.apk
                        copyFileIntoZip(zos, baseFile, "base.apk")
                        entryNames.add("base.apk")
                        splitJsonArray.put(
                            JSONObject().apply {
                                put("file", "base.apk")
                                put("id", "base")
                            }
                        )

                        // Add every split APK with safe, unique entry name
                        val usedNames = hashSetOf("base.apk", "manifest.json")
                        splitFiles.forEachIndexed { idx, (splitFile, rawSplitId) ->
                            coroutineContext.ensureActive()
                            onProgress("Adding split ${idx + 1}/${splitFiles.size}: ${splitFile.name}")
                            val candidateBase = if (rawSplitId.startsWith("split_")) rawSplitId else "split_$rawSplitId"
                            var entryName = "$candidateBase.apk"
                            var suffix = 1
                            while (!usedNames.add(entryName)) {
                                entryName = "${candidateBase}_$suffix.apk"
                                suffix++
                            }
                            copyFileIntoZip(zos, splitFile, entryName)
                            entryNames.add(entryName)
                            splitJsonArray.put(
                                JSONObject().apply {
                                    put("file", entryName)
                                    put("id", rawSplitId)
                                }
                            )
                        }

                        // Write XAPK manifest.json so PackageInstallManager & Inspector recognize all splits
                        val manifestObj = JSONObject().apply {
                            put("xapk_version", 2)
                            put("package_name", resolved.packageName)
                            put("name", resolved.appName)
                            put("version_code", resolved.versionCode.toString())
                            put("version_name", resolved.versionName)
                            resolved.minSdk?.let { put("min_sdk_version", it.toString()) }
                            resolved.targetSdk?.let { put("target_sdk_version", it.toString()) }
                            put("total_size", totalRequiredBytes)
                            put("split_apks", splitJsonArray)
                        }
                        val manifestBytes = manifestObj.toString(2).toByteArray(Charsets.UTF_8)
                        zos.putNextEntry(ZipEntry("manifest.json"))
                        zos.write(manifestBytes)
                        zos.closeEntry()
                    }
                } catch (t: Throwable) {
                    runCatching { workFile.delete() }
                    throw t
                }
                if (workFile.length() <= 0L || !hasValidZipHeader(workFile)) {
                    runCatching { workFile.delete() }
                    throw IOException("Working split bundle verification failed.")
                }
                PreparedAppPackage.SplitXapkBundle(
                    workingFile = workFile,
                    displayName = resolved.appName,
                    packageName = resolved.packageName,
                    versionName = resolved.versionName,
                    isSystemApp = resolved.isSystemApp,
                    splitFileNames = entryNames
                )
            }
        }
    }

    private suspend fun copyFileIntoZip(zos: ZipOutputStream, src: File, entryName: String) {
        val entry = ZipEntry(entryName).apply {
            method = ZipEntry.DEFLATED
            time = src.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
        }
        zos.putNextEntry(entry)
        FileInputStream(src).use { input ->
            val buf = ByteArray(PREPARER_BUFFER_SIZE)
            var r = input.read(buf)
            while (r >= 0) {
                coroutineContext.ensureActive()
                if (r > 0) zos.write(buf, 0, r)
                r = input.read(buf)
            }
        }
        zos.closeEntry()
    }

    private fun hasValidZipHeader(file: File): Boolean = runCatching {
        if (file.length() < 4L) return@runCatching false
        FileInputStream(file).use { input ->
            val header = ByteArray(4)
            input.read(header) == 4 && PackageArchiveUtils.isZipSignature(header)
        }
    }.getOrDefault(false)

    private fun sanitizeFileComponent(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .take(48)
            .ifBlank { "app" }

    private fun queryAvailableBytes(dir: File): Long? = runCatching {
        StatFs(dir.absolutePath).availableBytes
    }.getOrNull()

    private fun pruneOldWorkspaces(workDir: File, maxKeep: Int) {
        runCatching {
            val files = workDir.listFiles()?.filter { it.isFile }
                ?.sortedByDescending { it.lastModified() }
                ?: return
            files.drop(maxKeep).forEach { runCatching { it.delete() } }
        }
    }
}
