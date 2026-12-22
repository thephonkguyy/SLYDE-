package com.example.model

import android.net.Uri
import com.example.data.local.SwipeDecisionEntity

enum class SwipeDecisionType(val dbValue: String) {
    KEEP("KEEP"),
    PENDING_DELETE("PENDING_DELETE"),
    DELETED("DELETED")
}

enum class SwipeFilterCategory(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Docs & PDF"),
    LARGE_FILES("Large (>10MB)"),
    OTHER("Other");

    fun matches(category: FileCategory, sizeBytes: Long = 0L): Boolean = when (this) {
        ALL -> true
        IMAGES -> category == FileCategory.IMAGE
        VIDEOS -> category == FileCategory.VIDEO
        AUDIO -> category == FileCategory.AUDIO
        DOCUMENTS -> category == FileCategory.DOCUMENT || category == FileCategory.CODE
        LARGE_FILES -> sizeBytes >= 10L * 1024 * 1024
        OTHER -> category == FileCategory.ARCHIVE || category == FileCategory.APK || category == FileCategory.OTHER
    }

    fun matchingCategoryNames(): List<String> = when (this) {
        ALL, LARGE_FILES -> FileCategory.entries.map { it.name }
        IMAGES -> listOf(FileCategory.IMAGE.name)
        VIDEOS -> listOf(FileCategory.VIDEO.name)
        AUDIO -> listOf(FileCategory.AUDIO.name)
        DOCUMENTS -> listOf(FileCategory.DOCUMENT.name, FileCategory.CODE.name)
        OTHER -> listOf(FileCategory.ARCHIVE.name, FileCategory.APK.name, FileCategory.OTHER.name)
    }
}

data class SwipeDecisionRecord(
    val item: FileItem,
    val decision: SwipeDecisionType,
    val decidedAtMillis: Long,
    val deletedAtMillis: Long = 0L,
    val isMissingExternally: Boolean = false
)

fun FileItem.toSwipeDecisionEntity(decision: SwipeDecisionType, deletedAtMillis: Long = 0L): SwipeDecisionEntity {
    val now = System.currentTimeMillis()
    return SwipeDecisionEntity(
        uriString = uri.toString(),
        fileName = name,
        path = path,
        sizeBytes = sizeBytes,
        lastModifiedMillis = lastModifiedMillis,
        mimeType = mimeType,
        extension = extension,
        categoryName = category.name,
        sourceName = source.name,
        width = width,
        height = height,
        durationMillis = durationMillis,
        bucketName = bucketName,
        mediaStoreId = mediaStoreId,
        decision = decision.dbValue,
        decidedAtMillis = now,
        deletedAtMillis = deletedAtMillis
    )
}

fun SwipeDecisionEntity.toFileItem(): FileItem {
    val cat = runCatching { FileCategory.valueOf(categoryName) }.getOrDefault(FileCategory.OTHER)
    val src = runCatching { FileSource.valueOf(sourceName) }.getOrDefault(FileSource.MEDIA_STORE_FILE)
    val parsedUri = Uri.parse(uriString)
    return FileItem(
        id = mediaStoreId?.toString() ?: uriString,
        name = fileName,
        uri = parsedUri,
        path = path,
        sizeBytes = sizeBytes,
        lastModifiedMillis = lastModifiedMillis,
        mimeType = mimeType,
        extension = extension,
        category = cat,
        source = src,
        isDirectory = false,
        width = width,
        height = height,
        durationMillis = durationMillis,
        bucketName = bucketName,
        mediaStoreId = mediaStoreId
    )
}

fun SwipeDecisionEntity.toRecord(isMissingExternally: Boolean = false): SwipeDecisionRecord {
    val type = runCatching { SwipeDecisionType.valueOf(decision) }.getOrDefault(SwipeDecisionType.KEEP)
    return SwipeDecisionRecord(
        item = toFileItem(),
        decision = type,
        decidedAtMillis = decidedAtMillis,
        deletedAtMillis = deletedAtMillis,
        isMissingExternally = isMissingExternally
    )
}

data class StorageAnalyticsSnapshot(
    val totalDeviceBytes: Long = 0L,
    val usedDeviceBytes: Long = 0L,
    val freeDeviceBytes: Long = 0L,
    val accessibleTotalBytes: Long = 0L,
    val imagesBytes: Long = 0L,
    val imagesCount: Int = 0,
    val videosBytes: Long = 0L,
    val videosCount: Int = 0,
    val audioBytes: Long = 0L,
    val audioCount: Int = 0,
    val documentsBytes: Long = 0L,
    val documentsCount: Int = 0,
    val appsBytes: Long = 0L,
    val appsCount: Int = 0,
    val otherBytes: Long = 0L,
    val otherCount: Int = 0,
    /** Difference between total OS-reported used bytes and files indexed by this app (OS, private app data, caches). */
    val systemAndUnindexedBytes: Long = 0L,
    val pendingDeletionCount: Int = 0,
    val pendingDeletionBytes: Long = 0L,
    val largestFiles: List<FileItem> = emptyList(),
    val lastRefreshedMillis: Long = 0L
) {
    val usedFraction: Float
        get() = if (totalDeviceBytes > 0L) (usedDeviceBytes.toFloat() / totalDeviceBytes.toFloat()).coerceIn(0f, 1f) else 0f
}
