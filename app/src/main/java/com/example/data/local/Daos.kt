package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentFileDao {
    @Query("SELECT * FROM recent_files ORDER BY accessedAtMillis DESC LIMIT 25")
    fun observeRecent(): Flow<List<RecentFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: RecentFileEntity)

    @Query("DELETE FROM recent_files WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)

    @Query("DELETE FROM recent_files")
    suspend fun clearAll()
}

@Dao
interface TrashItemDao {
    @Query("SELECT * FROM trash_items ORDER BY trashedAtMillis DESC")
    fun observeTrash(): Flow<List<TrashItemEntity>>

    @Query("SELECT * FROM trash_items ORDER BY trashedAtMillis DESC")
    suspend fun getAll(): List<TrashItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: TrashItemEntity)

    @Query("DELETE FROM trash_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM trash_items")
    suspend fun clearAll()
}

@Dao
interface SavedFolderDao {
    @Query("SELECT * FROM saved_folders ORDER BY addedAtMillis DESC")
    fun observeFolders(): Flow<List<SavedFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: SavedFolderEntity)

    @Query("DELETE FROM saved_folders WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)
}

@Dao
interface SwipeDecisionDao {
    @Query("SELECT * FROM swipe_decisions ORDER BY decidedAtMillis DESC")
    fun observeAll(): Flow<List<SwipeDecisionEntity>>

    @Query("SELECT * FROM swipe_decisions WHERE decision = :decision ORDER BY decidedAtMillis DESC")
    fun observeByDecision(decision: String): Flow<List<SwipeDecisionEntity>>

    @Query("SELECT * FROM swipe_decisions")
    suspend fun getAllSnapshot(): List<SwipeDecisionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SwipeDecisionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SwipeDecisionEntity>)

    @Query("DELETE FROM swipe_decisions WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)

    @Query("DELETE FROM swipe_decisions WHERE uriString IN (:uriStrings)")
    suspend fun deleteByUris(uriStrings: List<String>)

    @Query("DELETE FROM swipe_decisions WHERE decision = :decision")
    suspend fun clearByDecision(decision: String)

    @Query("DELETE FROM swipe_decisions WHERE decision = :decision AND categoryName IN (:categories)")
    suspend fun clearByDecisionAndCategories(decision: String, categories: List<String>)

    @Query("UPDATE swipe_decisions SET decision = :newDecision, deletedAtMillis = :deletedAtMillis WHERE uriString IN (:uriStrings)")
    suspend fun updateDecision(uriStrings: List<String>, newDecision: String, deletedAtMillis: Long = 0L)

    @Query("UPDATE swipe_decisions SET decision = 'DELETED', deletedAtMillis = :deletedAtMillis WHERE uriString IN (:uriStrings) AND decision != 'KEEP'")
    suspend fun markNonKeepAsDeleted(uriStrings: List<String>, deletedAtMillis: Long)

    @Transaction
    suspend fun applyVerifiedDeletions(
        verifiedDeletedUris: List<String>,
        alreadyMissingUris: List<String>,
        deletedAtMillis: Long
    ) {
        if (verifiedDeletedUris.isNotEmpty()) {
            markNonKeepAsDeleted(verifiedDeletedUris, deletedAtMillis)
        }
        if (alreadyMissingUris.isNotEmpty()) {
            deleteByUris(alreadyMissingUris)
        }
    }
}

@Dao
interface FavoriteFileDao {
    @Query("SELECT uriString FROM favorite_files ORDER BY addedAtMillis DESC")
    fun observeFavoriteUris(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: FavoriteFileEntity)

    @Query("DELETE FROM favorite_files WHERE uriString = :uriString")
    suspend fun removeFavorite(uriString: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_files WHERE uriString = :uriString)")
    suspend fun isFavorite(uriString: String): Boolean
}

@Dao
interface PlaybackPositionDao {
    @Query("SELECT * FROM playback_positions ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<PlaybackPositionEntity>>

    @Query("SELECT * FROM playback_positions WHERE uriString = :uriString LIMIT 1")
    suspend fun getPosition(uriString: String): PlaybackPositionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PlaybackPositionEntity)

    @Query("DELETE FROM playback_positions WHERE uriString = :uriString")
    suspend fun delete(uriString: String)

    @Query("DELETE FROM playback_positions")
    suspend fun clearAll()
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM audio_playlists ORDER BY createdAtMillis DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM audio_playlist_tracks WHERE playlistId = :playlistId ORDER BY sortOrder ASC, addedAtMillis ASC")
    fun observeTracksForPlaylist(playlistId: Long): Flow<List<PlaylistTrackEntity>>

    @Query("SELECT * FROM audio_playlist_tracks WHERE playlistId = :playlistId ORDER BY sortOrder ASC, addedAtMillis ASC")
    suspend fun getTracksForPlaylist(playlistId: Long): List<PlaylistTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM audio_playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("DELETE FROM audio_playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    @Transaction
    suspend fun deletePlaylistWithTracks(playlistId: Long) {
        clearPlaylistTracks(playlistId)
        deletePlaylist(playlistId)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: PlaylistTrackEntity)

    @Query("DELETE FROM audio_playlist_tracks WHERE playlistId = :playlistId AND uriString = :uriString")
    suspend fun removeTrack(playlistId: Long, uriString: String)
}

@Dao
interface CleanerFolderDao {
    @Query("SELECT * FROM cleaner_folders ORDER BY addedAtMillis DESC")
    fun observeFolders(): Flow<List<CleanerFolderEntity>>

    @Query("SELECT * FROM cleaner_folders ORDER BY addedAtMillis DESC")
    suspend fun getAllSnapshot(): List<CleanerFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: CleanerFolderEntity)

    @Query("UPDATE cleaner_folders SET isSelectedForScan = :selected WHERE uriString = :uriString")
    suspend fun setSelectedForScan(uriString: String, selected: Boolean)

    @Query("UPDATE cleaner_folders SET lastFileCount = :count, lastTotalBytes = :bytes, lastScannedAtMillis = :scannedAtMillis WHERE uriString = :uriString")
    suspend fun updateScanStats(uriString: String, count: Int, bytes: Long, scannedAtMillis: Long)

    @Query("DELETE FROM cleaner_folders WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)
}

@Dao
interface NotificationHistoryDao {
    @Query("SELECT * FROM notification_history ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<NotificationHistoryEntity>>

    @Query("SELECT COUNT(*) FROM notification_history WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Query("SELECT * FROM notification_history ORDER BY createdAtMillis DESC")
    suspend fun getAllSnapshot(): List<NotificationHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: NotificationHistoryEntity): Long

    @Query("UPDATE notification_history SET isRead = 1 WHERE id = :id")
    suspend fun markAsRead(id: Long)

    @Query("UPDATE notification_history SET isRead = 1 WHERE isRead = 0")
    suspend fun markAllAsRead()

    @Query("DELETE FROM notification_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM notification_history")
    suspend fun clearAll()

    @Query(
        "DELETE FROM notification_history WHERE id NOT IN " +
            "(SELECT id FROM notification_history ORDER BY createdAtMillis DESC LIMIT :keepLimit)"
    )
    suspend fun pruneExcess(keepLimit: Int = 500)
}

