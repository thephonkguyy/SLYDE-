package com.example.data.storage

import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.MediaSourceFolder
import com.example.model.MediaSourceKind
import java.io.File
import java.util.Locale

/**
 * Pure filtering, ranking, and deduplication engine for independent Photo & Video media sources.
 * Combines accessible MediaStore buckets with user-selected SAF folders while strictly keeping
 * photo and video collections separate and preventing duplicate entries.
 */
object MediaSourceFilterEngine {

    fun normalizeBucketName(item: FileItem): String {
        val rawBucket = item.bucketName?.trim()
        if (!rawBucket.isNullOrEmpty()) return rawBucket
        val parentDir = item.path?.let { runCatching { File(it).parentFile?.name }.getOrNull() }?.trim()
        if (!parentDir.isNullOrEmpty()) return parentDir
        return "Other"
    }

    fun resolveRelativeHint(item: FileItem): String? {
        val path = item.path ?: return null
        val norm = path.replace('\\', '/')
        val marker = "/0/"
        val idx = norm.indexOf(marker)
        val rel = if (idx >= 0) {
            norm.substring(idx + marker.length).substringBeforeLast('/', "")
        } else {
            norm.substringBeforeLast('/', "")
        }
        return rel.takeIf { it.isNotBlank() }
    }

    fun mediaStoreFolderId(kind: MediaSourceKind, bucketDisplayName: String): String {
        val normalized = bucketDisplayName.trim().lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "other" }
        val prefix = if (kind == MediaSourceKind.PHOTO) "ms_photo" else "ms_video"
        return "$prefix:$normalized"
    }

    fun safFolderId(kind: MediaSourceKind, uriString: String): String {
        val prefix = if (kind == MediaSourceKind.PHOTO) "saf_photo" else "saf_video"
        return "$prefix:$uriString"
    }

    fun friendlyDisplayName(kind: MediaSourceKind, bucketName: String, relativePath: String?): String {
        val lowerBucket = bucketName.lowercase(Locale.ROOT)
        val lowerRel = relativePath?.lowercase(Locale.ROOT).orEmpty()
        return if (kind == MediaSourceKind.VIDEO) {
            when {
                lowerBucket == "camera" && lowerRel.contains("dcim") -> "Camera Videos"
                lowerBucket == "camera" -> "Camera Videos"
                lowerBucket == "movies" -> "Movies"
                lowerBucket.contains("screen") && lowerBucket.contains("record") -> "Screen Recordings"
                lowerBucket == "screenrecordings" || lowerBucket == "screen_recordings" -> "Screen Recordings"
                lowerBucket == "download" || lowerBucket == "downloads" -> "Downloads"
                lowerBucket.contains("whatsapp") && lowerBucket.contains("video") -> "WhatsApp Videos"
                lowerBucket.contains("telegram") && lowerBucket.contains("video") -> "Telegram Videos"
                else -> bucketName
            }
        } else {
            when {
                lowerBucket == "camera" -> "Camera"
                lowerBucket == "pictures" -> "Pictures"
                lowerBucket.contains("screenshot") -> "Screenshots"
                lowerBucket == "download" || lowerBucket == "downloads" -> "Downloads"
                lowerBucket.contains("whatsapp") && lowerBucket.contains("image") -> "WhatsApp Images"
                lowerBucket.contains("telegram") && lowerBucket.contains("image") -> "Telegram Images"
                else -> bucketName
            }
        }
    }

    fun friendlyFolderRank(kind: MediaSourceKind, displayName: String, relativePath: String?): Int {
        val lower = displayName.lowercase(Locale.ROOT)
        val rel = relativePath?.lowercase(Locale.ROOT).orEmpty()
        return if (kind == MediaSourceKind.PHOTO) {
            when {
                lower == "camera" || (lower.contains("camera") && rel.contains("dcim")) -> 1
                lower == "pictures" -> 2
                lower.contains("screenshot") -> 3
                lower == "download" || lower == "downloads" -> 4
                lower.contains("whatsapp") && lower.contains("image") -> 5
                lower.contains("telegram") && lower.contains("image") -> 6
                else -> 50
            }
        } else {
            when {
                lower.contains("camera") -> 1
                lower == "movies" -> 2
                lower.contains("screen") && lower.contains("record") -> 3
                lower == "download" || lower == "downloads" -> 4
                lower.contains("whatsapp") && lower.contains("video") -> 5
                lower.contains("telegram") && lower.contains("video") -> 6
                else -> 50
            }
        }
    }

    /**
     * Dynamically builds the list of available photo OR video folders based strictly on
     * real MediaStore content and user-selected SAF folders. Never fabricates missing folders.
     */
    fun buildFoldersForKind(
        kind: MediaSourceKind,
        mediaStoreItems: List<FileItem>,
        safScans: Map<String, SafFolderScanResult>,
        customSafUris: Set<String>,
        excludedIds: Set<String>,
        resolveSafDisplayName: (String) -> Pair<String, String> = { uri ->
            uri.substringAfterLast('/').ifBlank { "Selected Folder" } to uri
        }
    ): List<MediaSourceFolder> {
        val targetCategory = if (kind == MediaSourceKind.PHOTO) FileCategory.IMAGE else FileCategory.VIDEO
        val result = ArrayList<MediaSourceFolder>()

        // 1. Group real MediaStore items by normalized bucket name
        val msGroups = mediaStoreItems
            .asSequence()
            .filter { !it.isDirectory && it.category == targetCategory }
            .groupBy { normalizeBucketName(it) }

        for ((bucketName, groupItems) in msGroups) {
            val id = mediaStoreFolderId(kind, bucketName)
            val sampleRel = groupItems.firstNotNullOfOrNull { resolveRelativeHint(it) }
            val display = friendlyDisplayName(kind, bucketName, sampleRel)
            val unique = deduplicateItems(groupItems)
            result.add(
                MediaSourceFolder(
                    id = id,
                    displayName = display,
                    kind = kind,
                    isCustomSaf = false,
                    itemCount = unique.size,
                    totalBytes = unique.sumOf { it.sizeBytes },
                    bucketKey = bucketName,
                    relativePath = sampleRel,
                    permissionRevoked = false,
                    isSelected = id !in excludedIds,
                    categoryRank = friendlyFolderRank(kind, display, sampleRel)
                )
            )
        }

        // 2. Append user-selected SAF folders for this kind (including empty or revoked folders so user can manage them)
        for (uriStr in customSafUris) {
            val scan = safScans[uriStr]
            val id = safFolderId(kind, uriStr)
            val (fallbackName, fallbackPath) = resolveSafDisplayName(uriStr)
            val rawName = scan?.displayName ?: fallbackName
            val displayPath = scan?.displayPath ?: fallbackPath
            val matchingFiles = scan?.accessibleFiles
                ?.filter { !it.isDirectory && it.category == targetCategory }
                .orEmpty()
            val uniqueFiles = deduplicateItems(matchingFiles)
            val revoked = scan?.permissionRevoked ?: false
            result.add(
                MediaSourceFolder(
                    id = id,
                    displayName = rawName,
                    kind = kind,
                    isCustomSaf = true,
                    itemCount = if (revoked) 0 else uniqueFiles.size,
                    totalBytes = if (revoked) 0L else uniqueFiles.sumOf { it.sizeBytes },
                    safUriString = uriStr,
                    relativePath = displayPath,
                    permissionRevoked = revoked,
                    isSelected = !revoked && id !in excludedIds,
                    categoryRank = if (revoked) 200 else 75
                )
            )
        }

        return result.sortedWith(
            compareBy<MediaSourceFolder> { it.categoryRank }
                .thenByDescending { it.itemCount }
                .thenBy { it.displayName.lowercase(Locale.ROOT) }
        )
    }

    /**
     * Filters MediaStore + SAF items for [kind] according to [excludedIds] and returns a
     * deduplicated list guaranteed never to mix photos with videos.
     */
    fun filterAndDeduplicate(
        kind: MediaSourceKind,
        mediaStoreItems: List<FileItem>,
        safScans: Map<String, SafFolderScanResult>,
        customSafUris: Set<String>,
        excludedIds: Set<String>
    ): List<FileItem> {
        val targetCategory = if (kind == MediaSourceKind.PHOTO) FileCategory.IMAGE else FileCategory.VIDEO
        val collected = ArrayList<FileItem>()

        for (item in mediaStoreItems) {
            if (item.isDirectory || item.category != targetCategory) continue
            val bucket = normalizeBucketName(item)
            val id = mediaStoreFolderId(kind, bucket)
            if (id !in excludedIds) {
                collected.add(item)
            }
        }

        for (uriStr in customSafUris) {
            val id = safFolderId(kind, uriStr)
            if (id in excludedIds) continue
            val scan = safScans[uriStr] ?: continue
            if (!scan.hasPermission || scan.permissionRevoked) continue
            for (item in scan.accessibleFiles) {
                if (!item.isDirectory && item.category == targetCategory) {
                    collected.add(item)
                }
            }
        }

        return deduplicateItems(collected)
    }

    /**
     * Deduplicates media items across MediaStore and overlapping SAF folders using URI,
     * canonical file path, and (lowercase name + sizeBytes + second-level timestamp).
     */
    fun deduplicateItems(items: List<FileItem>): List<FileItem> {
        if (items.size <= 1) return items
        val seenUris = HashSet<String>(items.size)
        val seenPaths = HashSet<String>(items.size)
        val seenSignatures = HashSet<String>(items.size)
        val output = ArrayList<FileItem>(items.size)

        for (item in items) {
            val uriKey = item.uri.toString()
            if (uriKey in seenUris) continue

            val pathKey = item.path?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)
            if (pathKey != null && pathKey in seenPaths) continue

            val sigKey = if (item.sizeBytes > 0L) {
                "${item.name.lowercase(Locale.ROOT)}|${item.sizeBytes}|${item.lastModifiedMillis / 1000L}"
            } else {
                null
            }
            if (sigKey != null && sigKey in seenSignatures) continue

            seenUris.add(uriKey)
            if (pathKey != null) seenPaths.add(pathKey)
            if (sigKey != null) seenSignatures.add(sigKey)
            output.add(item)
        }
        return output
    }
}
