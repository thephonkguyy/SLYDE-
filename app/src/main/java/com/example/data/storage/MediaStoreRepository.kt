package com.example.data.storage

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.StorageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreRepository(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun getDeviceStorageCapacity(): Triple<Long, Long, Long> = withContext(Dispatchers.IO) {
        try {
            val targetPath = if (Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED) {
                Environment.getExternalStorageDirectory().path
            } else {
                Environment.getDataDirectory().path
            }
            val stat = StatFs(targetPath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            val used = (total - free).coerceAtLeast(0L)
            Triple(total, used, free)
        } catch (_: Exception) {
            Triple(0L, 0L, 0L)
        }
    }

    suspend fun queryImages(): List<FileItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<FileItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )
        runCatching {
            resolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Images.Media._ID)
                if (idCol < 0) return@use
                val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: "image_$id"
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val modified = if (dateCol >= 0) cursor.getLong(dateCol) * 1000L else 0L
                    val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val mime = FileFormatUtils.resolveMimeType(name, rawMime)
                    val width = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                    val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                    val uri = ContentUris.withAppendedId(collection, id)
                    items.add(
                        FileItem(
                            id = id.toString(),
                            name = name,
                            uri = uri,
                            path = path,
                            sizeBytes = size,
                            lastModifiedMillis = modified,
                            mimeType = mime,
                            extension = FileFormatUtils.extractExtension(name),
                            category = FileCategory.IMAGE,
                            source = FileSource.MEDIA_STORE_IMAGE,
                            width = width,
                            height = height,
                            bucketName = bucket,
                            mediaStoreId = id
                        )
                    )
                }
            }
        }
        items
    }

    suspend fun queryVideos(): List<FileItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<FileItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
        runCatching {
            resolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
                if (idCol < 0) return@use
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: "video_$id"
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val modified = if (dateCol >= 0) cursor.getLong(dateCol) * 1000L else 0L
                    val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val mime = FileFormatUtils.resolveMimeType(name, rawMime)
                    val width = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                    val duration = if (durationCol >= 0) cursor.getLong(durationCol).coerceAtLeast(0L) else 0L
                    val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                    val uri = ContentUris.withAppendedId(collection, id)
                    items.add(
                        FileItem(
                            id = id.toString(),
                            name = name,
                            uri = uri,
                            path = path,
                            sizeBytes = size,
                            lastModifiedMillis = modified,
                            mimeType = mime,
                            extension = FileFormatUtils.extractExtension(name),
                            category = FileCategory.VIDEO,
                            source = FileSource.MEDIA_STORE_VIDEO,
                            width = width,
                            height = height,
                            durationMillis = duration,
                            bucketName = bucket,
                            mediaStoreId = id
                        )
                    )
                }
            }
        }
        items
    }

    suspend fun queryAudio(): List<FileItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<FileItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DURATION
        )
        runCatching {
            resolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                if (idCol < 0) return@use
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: "audio_$id"
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val modified = if (dateCol >= 0) cursor.getLong(dateCol) * 1000L else 0L
                    val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val mime = FileFormatUtils.resolveMimeType(name, rawMime)
                    val duration = if (durationCol >= 0) cursor.getLong(durationCol).coerceAtLeast(0L) else 0L
                    val uri = ContentUris.withAppendedId(collection, id)
                    items.add(
                        FileItem(
                            id = id.toString(),
                            name = name,
                            uri = uri,
                            path = path,
                            sizeBytes = size,
                            lastModifiedMillis = modified,
                            mimeType = mime,
                            extension = FileFormatUtils.extractExtension(name),
                            category = FileCategory.AUDIO,
                            source = FileSource.MEDIA_STORE_AUDIO,
                            durationMillis = duration,
                            mediaStoreId = id
                        )
                    )
                }
            }
        }
        items
    }

    suspend fun queryAllMediaStoreFiles(): List<FileItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<FileItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE
        )
        runCatching {
            resolver.query(
                collection,
                projection,
                "${MediaStore.Files.FileColumns.SIZE} > 0",
                null,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                if (idCol < 0) return@use
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val name = rawName ?: path?.substringAfterLast('/') ?: continue
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val modified = if (dateCol >= 0) cursor.getLong(dateCol) * 1000L else 0L
                    val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val mime = FileFormatUtils.resolveMimeType(name, rawMime)
                    val category = FileFormatUtils.categorize(name, mime, false)
                    val uri = ContentUris.withAppendedId(collection, id)
                    items.add(
                        FileItem(
                            id = id.toString(),
                            name = name,
                            uri = uri,
                            path = path,
                            sizeBytes = size,
                            lastModifiedMillis = modified,
                            mimeType = mime,
                            extension = FileFormatUtils.extractExtension(name),
                            category = category,
                            source = FileSource.MEDIA_STORE_FILE,
                            mediaStoreId = id
                        )
                    )
                }
            }
        }
        items
    }

    suspend fun queryTrashedMediaItems(): List<FileItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        val items = mutableListOf<FileItem>()
        val collections = listOf(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) to FileSource.MEDIA_STORE_IMAGE,
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) to FileSource.MEDIA_STORE_VIDEO,
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) to FileSource.MEDIA_STORE_AUDIO
        )
        for ((collection, source) in collections) {
            val bundle = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                putStringArray(
                    ContentResolver.QUERY_ARG_SORT_COLUMNS,
                    arrayOf(MediaStore.MediaColumns.DATE_MODIFIED)
                )
                putInt(
                    ContentResolver.QUERY_ARG_SORT_DIRECTION,
                    ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                )
            }
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.DATE_EXPIRES
            )
            runCatching {
                resolver.query(collection, projection, bundle, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                    if (idCol < 0) return@use
                    val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val dateCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    val expCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = (if (nameCol >= 0) cursor.getString(nameCol) else null) ?: "trashed_$id"
                        val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                        val modified = if (dateCol >= 0) cursor.getLong(dateCol) * 1000L else 0L
                        val expires = if (expCol >= 0) cursor.getLong(expCol) * 1000L else 0L
                        val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                        val mime = FileFormatUtils.resolveMimeType(name, rawMime)
                        val uri: Uri = ContentUris.withAppendedId(collection, id)
                        items.add(
                            FileItem(
                                id = id.toString(),
                                name = name,
                                uri = uri,
                                path = path,
                                sizeBytes = size,
                                lastModifiedMillis = modified,
                                mimeType = mime,
                                extension = FileFormatUtils.extractExtension(name),
                                category = FileFormatUtils.categorize(name, mime),
                                source = source,
                                mediaStoreId = id,
                                isTrashed = true,
                                trashExpiresAtMillis = expires
                            )
                        )
                    }
                }
            }
        }
        items.sortedByDescending { it.lastModifiedMillis }
    }

    fun computeStorageStats(
        totalBytes: Long,
        usedBytes: Long,
        freeBytes: Long,
        images: List<FileItem>,
        videos: List<FileItem>,
        audio: List<FileItem>,
        allFiles: List<FileItem>
    ): StorageStats {
        val docs = allFiles.filter { it.category == FileCategory.DOCUMENT || it.category == FileCategory.CODE }
        val archives = allFiles.filter { it.category == FileCategory.ARCHIVE || it.category == FileCategory.APK }
        val others = allFiles.filter { it.category == FileCategory.OTHER }
        return StorageStats(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            freeBytes = freeBytes,
            imageCount = images.size,
            imageBytes = images.sumOf { it.sizeBytes },
            videoCount = videos.size,
            videoBytes = videos.sumOf { it.sizeBytes },
            audioCount = audio.size,
            audioBytes = audio.sumOf { it.sizeBytes },
            documentCount = docs.size,
            documentBytes = docs.sumOf { it.sizeBytes },
            archiveCount = archives.size,
            archiveBytes = archives.sumOf { it.sizeBytes },
            otherCount = others.size,
            otherBytes = others.sumOf { it.sizeBytes }
        )
    }
}
