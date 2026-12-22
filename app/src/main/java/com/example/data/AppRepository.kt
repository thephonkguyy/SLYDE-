package com.example.data

import android.content.Context
import android.net.Uri
import com.example.data.local.AppDatabase
import com.example.data.local.CleanerFolderEntity
import com.example.data.local.PreferencesManager
import com.example.data.local.RecentFileEntity
import com.example.data.local.SavedFolderEntity
import com.example.data.local.TrashItemEntity
import com.example.data.storage.DeletionEngine
import com.example.data.storage.FileSystemRepository
import com.example.data.storage.MediaStoreRepository
import com.example.data.storage.SafFolderScanner
import com.example.data.storage.SmartScanner
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AppRepository(
    context: Context,
    val fileSystem: FileSystemRepository = FileSystemRepository(context.applicationContext),
    val preferences: PreferencesManager = PreferencesManager(context.applicationContext),
    val vault: com.example.vault.VaultRepository = com.example.vault.VaultRepository(context.applicationContext, fileSystem)
) {
    private val appContext = context.applicationContext
    val database = AppDatabase.getInstance(appContext)
    val mediaStore = MediaStoreRepository(appContext)
    val fileDeletionManager = com.example.data.storage.FileDeletionManager(appContext)
    val deletionEngine = DeletionEngine(appContext, database.trashItemDao(), fileSystem, fileDeletionManager)
    val smartScanner = SmartScanner(appContext, fileSystem)
    val safFolderScanner = SafFolderScanner(appContext)

    val recentFilesFlow: Flow<List<FileItem>> = database.recentFileDao().observeRecent().map { entities ->
        entities.map { e ->
            FileItem(
                id = e.uriString,
                name = e.name,
                uri = Uri.parse(e.uriString),
                path = e.path,
                sizeBytes = e.sizeBytes,
                lastModifiedMillis = e.accessedAtMillis,
                mimeType = e.mimeType,
                extension = e.extension,
                category = runCatching { FileCategory.valueOf(e.categoryName) }.getOrDefault(FileCategory.OTHER),
                source = runCatching { FileSource.valueOf(e.sourceName) }.getOrDefault(FileSource.MEDIA_STORE_FILE),
                width = e.width,
                height = e.height,
                durationMillis = e.durationMillis
            )
        }
    }

    val appTrashFlow: Flow<List<TrashItemEntity>> = database.trashItemDao().observeTrash()
    val savedFoldersFlow: Flow<List<SavedFolderEntity>> = database.savedFolderDao().observeFolders()
    val cleanerFoldersFlow: Flow<List<CleanerFolderEntity>> = database.cleanerFolderDao().observeFolders()
    val swipeDecisionsFlow: Flow<List<com.example.data.local.SwipeDecisionEntity>> = database.swipeDecisionDao().observeAll()
    val favoriteUrisFlow: Flow<List<String>> = database.favoriteFileDao().observeFavoriteUris()
    val playbackHistoryFlow: Flow<List<com.example.data.local.PlaybackPositionEntity>> = database.playbackPositionDao().observeAll()
    val playlistsFlow: Flow<List<com.example.data.local.PlaylistEntity>> = database.playlistDao().observePlaylists()
    val notificationHistoryFlow: Flow<List<com.example.data.local.NotificationHistoryEntity>> =
        database.notificationHistoryDao().observeAll()
    val unreadNotificationsCountFlow: Flow<Int> =
        database.notificationHistoryDao().observeUnreadCount()

    suspend fun toggleFavorite(uriString: String): Boolean {
        val currentlyFav = database.favoriteFileDao().isFavorite(uriString)
        return if (currentlyFav) {
            database.favoriteFileDao().removeFavorite(uriString)
            false
        } else {
            database.favoriteFileDao().addFavorite(
                com.example.data.local.FavoriteFileEntity(
                    uriString = uriString,
                    addedAtMillis = System.currentTimeMillis()
                )
            )
            true
        }
    }

    suspend fun savePlaybackPosition(
        uriString: String,
        positionMillis: Long,
        durationMillis: Long,
        item: FileItem? = null,
        trackHistory: Boolean = true
    ) {
        if (!trackHistory || durationMillis <= 0L) return
        val existing = database.playbackPositionDao().getPosition(uriString)
        val completed = positionMillis >= (durationMillis * 0.95).toLong()
        val storedPos = when {
            completed -> 0L
            positionMillis > 3000L -> positionMillis
            else -> existing?.positionMillis ?: 0L
        }
        val now = System.currentTimeMillis()
        database.playbackPositionDao().upsert(
            com.example.data.local.PlaybackPositionEntity(
                uriString = uriString,
                positionMillis = storedPos,
                durationMillis = durationMillis,
                updatedAtMillis = now,
                isCompleted = completed,
                fileName = item?.name ?: existing?.fileName.orEmpty(),
                categoryName = item?.category?.name ?: existing?.categoryName.orEmpty(),
                mimeType = item?.mimeType ?: existing?.mimeType.orEmpty(),
                sizeBytes = item?.sizeBytes ?: existing?.sizeBytes ?: 0L,
                lastOpenedAtMillis = now
            )
        )
    }

    suspend fun getPlaybackPosition(uriString: String): Long {
        val entry = database.playbackPositionDao().getPosition(uriString) ?: return 0L
        return if (entry.isCompleted) 0L else entry.positionMillis
    }

    suspend fun clearPlaybackHistory() {
        database.playbackPositionDao().clearAll()
        database.recentFileDao().clearAll()
    }

    fun observePlaylistTracks(playlistId: Long): Flow<List<FileItem>> {
        return database.playlistDao().observeTracksForPlaylist(playlistId).map { rows ->
            rows.map { r ->
                FileItem(
                    id = r.uriString,
                    name = r.name,
                    uri = Uri.parse(r.uriString),
                    path = r.path,
                    sizeBytes = r.sizeBytes,
                    lastModifiedMillis = r.addedAtMillis,
                    mimeType = r.mimeType,
                    extension = r.extension,
                    category = FileCategory.AUDIO,
                    source = FileSource.MEDIA_STORE_AUDIO,
                    durationMillis = r.durationMillis
                )
            }
        }
    }

    suspend fun createPlaylist(name: String): Long {
        val clean = name.trim().ifEmpty { "Playlist" }
        return database.playlistDao().insertPlaylist(
            com.example.data.local.PlaylistEntity(
                name = clean,
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun deletePlaylist(playlistId: Long) {
        database.playlistDao().deletePlaylistWithTracks(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, item: FileItem) {
        val existing = database.playlistDao().getTracksForPlaylist(playlistId)
        val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        database.playlistDao().upsertTrack(
            com.example.data.local.PlaylistTrackEntity(
                playlistId = playlistId,
                uriString = item.uri.toString(),
                name = item.name,
                path = item.path,
                sizeBytes = item.sizeBytes,
                mimeType = item.mimeType,
                extension = item.extension,
                durationMillis = item.durationMillis,
                sortOrder = nextOrder,
                addedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, uriString: String) {
        database.playlistDao().removeTrack(playlistId, uriString)
    }

    suspend fun getThumbnailCacheBytes(): Long = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val dir = appContext.cacheDir.resolve("media_thumbs")
        if (!dir.exists()) return@withContext 0L
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun clearThumbnailCache(): Long = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val before = getThumbnailCacheBytes()
        runCatching {
            val loader = coil.Coil.imageLoader(appContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        val dir = appContext.cacheDir.resolve("media_thumbs")
        if (dir.exists()) runCatching { dir.deleteRecursively() }
        before
    }

    suspend fun saveSwipeDecision(item: FileItem, decision: com.example.model.SwipeDecisionType) {
        val deletedAt = if (decision == com.example.model.SwipeDecisionType.DELETED) System.currentTimeMillis() else 0L
        val entity = with(item) {
            com.example.data.local.SwipeDecisionEntity(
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
                decidedAtMillis = System.currentTimeMillis(),
                deletedAtMillis = deletedAt
            )
        }
        database.swipeDecisionDao().upsert(entity)
    }

    suspend fun removeSwipeDecision(uriString: String) {
        database.swipeDecisionDao().deleteByUri(uriString)
    }

    suspend fun removeSwipeDecisions(uriStrings: List<String>) {
        if (uriStrings.isNotEmpty()) database.swipeDecisionDao().deleteByUris(uriStrings)
    }

    suspend fun updateSwipeDecisions(uriStrings: List<String>, newDecision: com.example.model.SwipeDecisionType) {
        if (uriStrings.isEmpty()) return
        val deletedAt = if (newDecision == com.example.model.SwipeDecisionType.DELETED) System.currentTimeMillis() else 0L
        database.swipeDecisionDao().updateDecision(uriStrings, newDecision.dbValue, deletedAt)
    }

    suspend fun clearSwipeDecisionsByStatus(
        decision: com.example.model.SwipeDecisionType,
        categoryNames: List<String>? = null
    ) {
        if (categoryNames == null) {
            database.swipeDecisionDao().clearByDecision(decision.dbValue)
        } else {
            database.swipeDecisionDao().clearByDecisionAndCategories(decision.dbValue, categoryNames)
        }
    }

    suspend fun applyVerifiedDeletions(
        verifiedDeletedUris: List<String>,
        alreadyMissingUris: List<String>
    ) {
        if (verifiedDeletedUris.isEmpty() && alreadyMissingUris.isEmpty()) return
        database.swipeDecisionDao().applyVerifiedDeletions(
            verifiedDeletedUris = verifiedDeletedUris,
            alreadyMissingUris = alreadyMissingUris,
            deletedAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun verifyItemExists(item: FileItem): Boolean {
        return fileDeletionManager.verifyItemExists(item)
    }

    suspend fun recordRecentAccess(item: FileItem, trackHistory: Boolean = true) {
        if (!trackHistory || item.isDirectory || item.isTrashed) return
        database.recentFileDao().upsert(
            RecentFileEntity(
                uriString = item.uri.toString(),
                name = item.name,
                path = item.path,
                sizeBytes = item.sizeBytes,
                mimeType = item.mimeType,
                extension = item.extension,
                categoryName = item.category.name,
                sourceName = item.source.name,
                width = item.width,
                height = item.height,
                durationMillis = item.durationMillis,
                accessedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeRecent(uriString: String) {
        database.recentFileDao().deleteByUri(uriString)
    }

    suspend fun saveSafFolder(uri: Uri, displayName: String) {
        database.savedFolderDao().insert(
            SavedFolderEntity(
                uriString = uri.toString(),
                displayName = displayName,
                addedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeSafFolder(uriString: String) {
        database.savedFolderDao().deleteByUri(uriString)
    }

    suspend fun saveCleanerFolder(
        uri: Uri,
        displayName: String,
        displayPath: String,
        isSelectedForScan: Boolean = true,
        fileCount: Int = 0,
        totalBytes: Long = 0L,
        scannedAtMillis: Long = 0L
    ) {
        database.cleanerFolderDao().upsert(
            CleanerFolderEntity(
                uriString = uri.toString(),
                displayName = displayName,
                displayPath = displayPath,
                addedAtMillis = System.currentTimeMillis(),
                isSelectedForScan = isSelectedForScan,
                lastFileCount = fileCount,
                lastTotalBytes = totalBytes,
                lastScannedAtMillis = scannedAtMillis
            )
        )
    }

    suspend fun setCleanerFolderSelected(uriString: String, selected: Boolean) {
        database.cleanerFolderDao().setSelectedForScan(uriString, selected)
    }

    suspend fun updateCleanerFolderStats(uriString: String, count: Int, totalBytes: Long, scannedAtMillis: Long) {
        database.cleanerFolderDao().updateScanStats(uriString, count, totalBytes, scannedAtMillis)
    }

    suspend fun removeCleanerFolder(uriString: String) {
        database.cleanerFolderDao().deleteByUri(uriString)
    }

    suspend fun getCleanerFoldersSnapshot(): List<CleanerFolderEntity> {
        return database.cleanerFolderDao().getAllSnapshot()
    }

    suspend fun recordNotificationHistory(
        title: String,
        message: String,
        category: String,
        priority: String,
        deepLinkRoute: String? = null,
        deepLinkAction: String? = null,
        dedupKey: String = "",
        createdAtMillis: Long = System.currentTimeMillis()
    ): Long {
        val id = database.notificationHistoryDao().insert(
            com.example.data.local.NotificationHistoryEntity(
                title = title,
                message = message,
                category = category,
                priority = priority,
                createdAtMillis = createdAtMillis,
                isRead = false,
                deepLinkRoute = deepLinkRoute,
                deepLinkAction = deepLinkAction,
                dedupKey = dedupKey
            )
        )
        database.notificationHistoryDao().pruneExcess(500)
        return id
    }

    suspend fun markNotificationRead(id: Long) {
        database.notificationHistoryDao().markAsRead(id)
    }

    suspend fun markAllNotificationsRead() {
        database.notificationHistoryDao().markAllAsRead()
    }

    suspend fun deleteNotificationHistory(id: Long) {
        database.notificationHistoryDao().deleteById(id)
    }

    suspend fun clearNotificationHistory() {
        database.notificationHistoryDao().clearAll()
    }
}

