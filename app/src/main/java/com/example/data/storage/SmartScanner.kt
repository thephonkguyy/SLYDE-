package com.example.data.storage

import android.content.Context
import android.os.Environment
import com.example.model.DuplicateGroup
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FolderStorageUsage
import com.example.model.SmartScanResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class SmartScanner(
    private val context: Context,
    private val fileSystemRepo: FileSystemRepository
) {
    private val largeFileThresholdBytes = 25L * 1024 * 1024 // 25 MB
    private val oldFileThresholdMillis = TimeUnit.DAYS.toMillis(180) // 6 months

    suspend fun runScan(
        images: List<FileItem>,
        videos: List<FileItem>,
        allFiles: List<FileItem>,
        visibilitySettings: StorageVisibilitySettings = StorageVisibilitySettings()
    ): SmartScanResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val combined = buildUniqueFilePool(images, videos, allFiles)
            .filter { StoragePrivacyPolicy.isEligibleForSwipeCleaner(it, visibilitySettings) }

        val largeFiles = combined
            .filter { !it.isDirectory && it.sizeBytes >= largeFileThresholdBytes }
            .sortedByDescending { it.sizeBytes }

        val oldFiles = combined
            .filter { !it.isDirectory && it.lastModifiedMillis > 0L && (now - it.lastModifiedMillis) > oldFileThresholdMillis }
            .sortedBy { it.lastModifiedMillis }

        val duplicateImages = findDuplicates(images)
        val duplicateVideos = findDuplicates(videos)
        val similarImages = findSimilarImages(images)

        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val downloadsFromDisk = if (downloadsDir.exists() && downloadsDir.canRead()) {
            downloadsDir.listFiles()
                ?.filter { it.isFile }
                ?.map { fileSystemRepo.fileToItem(it) }
                ?.filter { StoragePrivacyPolicy.isEligibleForSwipeCleaner(it, visibilitySettings) }
                .orEmpty()
        } else {
            emptyList()
        }
        val downloads = if (downloadsFromDisk.isNotEmpty()) {
            downloadsFromDisk.sortedByDescending { it.lastModifiedMillis }
        } else {
            val dlPath = downloadsDir.absolutePath
            combined.filter { it.path?.startsWith(dlPath) == true }.sortedByDescending { it.lastModifiedMillis }
        }

        val emptyFolders = scanEmptyFolders()
        val folderUsages = computeFolderUsages(combined)

        val duplicateSavings = duplicateImages.sumOf { it.reclaimableBytes } + duplicateVideos.sumOf { it.reclaimableBytes }
        val similarSavings = similarImages.sumOf { it.reclaimableBytes }
        val potentialSavingsBytes = duplicateSavings + similarSavings

        SmartScanResult(
            largeFiles = largeFiles,
            oldFiles = oldFiles,
            duplicateImages = duplicateImages,
            duplicateVideos = duplicateVideos,
            emptyFolders = emptyFolders,
            downloads = downloads,
            similarImages = similarImages,
            folderUsages = folderUsages,
            potentialSavingsBytes = potentialSavingsBytes,
            scannedAtMillis = System.currentTimeMillis(),
            isScanning = false
        )
    }

    private fun buildUniqueFilePool(
        images: List<FileItem>,
        videos: List<FileItem>,
        allFiles: List<FileItem>
    ): List<FileItem> {
        val seenKeys = HashSet<String>()
        val result = ArrayList<FileItem>()
        for (item in images + videos + allFiles) {
            val key = item.path ?: item.uri.toString()
            if (seenKeys.add(key)) result.add(item)
        }
        return result
    }

    private suspend fun findDuplicates(items: List<FileItem>): List<DuplicateGroup> {
        val sizeGroups = items
            .filter { !it.isDirectory && it.sizeBytes > 1024L }
            .groupBy { it.sizeBytes }
            .filterValues { it.size > 1 }

        val duplicateGroups = mutableListOf<DuplicateGroup>()
        for ((size, candidates) in sizeGroups) {
            currentCoroutineContext().ensureActive()
            val byHash = candidates.groupBy { item ->
                currentCoroutineContext().ensureActive()
                computeFastFingerprint(item)
            }
                .filterKeys { it != null }
                .filterValues { it.size > 1 }
            for ((hash, dupes) in byHash) {
                val safeHash = hash ?: continue
                duplicateGroups.add(
                    DuplicateGroup(
                        id = "${size}_$safeHash",
                        sizeBytes = size,
                        hashPreview = safeHash.take(10),
                        items = dupes.sortedBy { it.lastModifiedMillis }
                    )
                )
            }
        }
        return duplicateGroups.sortedByDescending { it.reclaimableBytes }
    }

    private suspend fun findSimilarImages(images: List<FileItem>): List<DuplicateGroup> {
        val validImages = images.filter { !it.isDirectory && it.width > 0 && it.height > 0 && it.sizeBytes > 5000L }
        val bucketMap = mutableMapOf<String, MutableList<FileItem>>()
        for (img in validImages) {
            val aspectBucket = (img.width.toFloat() / img.height.toFloat() * 5).toInt()
            val sizeBucket = img.sizeBytes / (200 * 1024)
            val key = "asp_${aspectBucket}_sz_${sizeBucket}"
            bucketMap.getOrPut(key) { mutableListOf() }.add(img)
        }

        val similarGroups = mutableListOf<DuplicateGroup>()
        var groupIdx = 0
        for ((key, group) in bucketMap) {
            currentCoroutineContext().ensureActive()
            if (group.size >= 2) {
                similarGroups.add(
                    DuplicateGroup(
                        id = "sim_${groupIdx}_$key",
                        sizeBytes = group.first().sizeBytes,
                        hashPreview = "Similar #${groupIdx + 1}",
                        items = group.sortedBy { it.lastModifiedMillis }
                    )
                )
                groupIdx++
            }
        }
        return similarGroups.sortedByDescending { it.reclaimableBytes }
    }

    private fun computeFolderUsages(items: List<FileItem>): List<FolderStorageUsage> {
        val folderMap = mutableMapOf<String, MutableList<FileItem>>()
        for (item in items) {
            val parentPath = if (!item.path.isNullOrBlank()) {
                File(item.path).parent ?: "Other"
            } else {
                item.bucketName ?: "Storage"
            }
            folderMap.getOrPut(parentPath) { mutableListOf() }.add(item)
        }

        return folderMap.map { (path, list) ->
            FolderStorageUsage(
                path = path,
                name = File(path).name.ifBlank { path },
                fileCount = list.size,
                totalBytes = list.sumOf { it.sizeBytes }
            )
        }.sortedByDescending { it.totalBytes }.take(15)
    }

    private fun computeFastFingerprint(item: FileItem): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(item.uri)?.use { stream ->
                val buffer = ByteArray(64 * 1024)
                val firstRead = stream.read(buffer)
                if (firstRead <= 0) return null
                digest.update(buffer, 0, firstRead)

                var chunks = 1
                val skipSize = if (item.sizeBytes > 16 * 1024 * 1024L) 512 * 1024L else 0L
                while (chunks < 16) {
                    if (skipSize > 0L && !skipFully(stream, skipSize, buffer)) break
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    chunks++
                }
                digest.update(item.sizeBytes.toString().toByteArray())
                val hashBytes = digest.digest()
                hashBytes.joinToString("") { "%02x".format(it) }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun skipFully(stream: InputStream, count: Long, scratch: ByteArray): Boolean {
        var remaining = count
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val r = stream.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                if (r <= 0) return false
                remaining -= r
            }
        }
        return true
    }

    private suspend fun scanEmptyFolders(): List<FileItem> {
        val result = mutableListOf<FileItem>()
        val roots = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
        )
        var visited = 0
        val maxDirsToVisit = 1500

        suspend fun walk(dir: File, depth: Int) {
            currentCoroutineContext().ensureActive()
            if (depth > 4 || visited >= maxDirsToVisit || !dir.exists() || !dir.canRead()) return
            visited++
            val children = dir.listFiles() ?: return
            if (children.isEmpty() && depth > 0) {
                result.add(fileSystemRepo.fileToItem(dir))
                return
            }
            for (child in children) {
                if (child.isDirectory &&
                    !StoragePrivacyPolicy.isHiddenDotEntry(child.name, child.absolutePath) &&
                    !StoragePrivacyPolicy.isProtectedLocation(child.name, child.absolutePath) &&
                    !StoragePrivacyPolicy.isCacheDirectory(child.name, child.absolutePath)
                ) {
                    walk(child, depth + 1)
                }
            }
        }

        roots.forEach { walk(it, 0) }
        return result.sortedBy { it.name.lowercase() }
    }
}
