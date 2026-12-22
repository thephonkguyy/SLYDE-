package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "recent_files")
data class RecentFileEntity(
    @PrimaryKey val uriString: String,
    val name: String,
    val path: String?,
    val sizeBytes: Long,
    val mimeType: String,
    val extension: String,
    val categoryName: String,
    val sourceName: String,
    val width: Int,
    val height: Int,
    val durationMillis: Long,
    val accessedAtMillis: Long
)

@Entity(tableName = "trash_items")
data class TrashItemEntity(
    @PrimaryKey val id: String,
    val originalName: String,
    val originalPath: String,
    val trashFilePath: String,
    val sizeBytes: Long,
    val mimeType: String,
    val extension: String,
    val categoryName: String,
    val originalModifiedMillis: Long,
    val trashedAtMillis: Long
)

@Entity(tableName = "saved_folders")
data class SavedFolderEntity(
    @PrimaryKey val uriString: String,
    val displayName: String,
    val addedAtMillis: Long
)

@Entity(
    tableName = "swipe_decisions",
    indices = [Index(value = ["decision"], name = "index_swipe_decisions_decision")]
)
data class SwipeDecisionEntity(
    @PrimaryKey val uriString: String,
    val fileName: String,
    val path: String?,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val mimeType: String,
    val extension: String,
    val categoryName: String,
    val sourceName: String,
    val width: Int,
    val height: Int,
    val durationMillis: Long,
    val bucketName: String?,
    val mediaStoreId: Long?,
    /** One of: "KEEP", "PENDING_DELETE", "DELETED" */
    val decision: String,
    val decidedAtMillis: Long,
    val deletedAtMillis: Long = 0L
)

@Entity(tableName = "favorite_files")
data class FavoriteFileEntity(
    @PrimaryKey val uriString: String,
    val addedAtMillis: Long
)

@Entity(tableName = "playback_positions")
data class PlaybackPositionEntity(
    @PrimaryKey val uriString: String,
    val positionMillis: Long,
    val durationMillis: Long,
    val updatedAtMillis: Long,
    val isCompleted: Boolean = false,
    val fileName: String = "",
    val categoryName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val lastOpenedAtMillis: Long = 0L
)

@Entity(tableName = "audio_playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAtMillis: Long
)

@Entity(
    tableName = "audio_playlist_tracks",
    primaryKeys = ["playlistId", "uriString"],
    indices = [Index(value = ["playlistId"], name = "index_audio_playlist_tracks_playlistId")]
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val uriString: String,
    val name: String,
    val path: String?,
    val sizeBytes: Long,
    val mimeType: String,
    val extension: String,
    val durationMillis: Long,
    val sortOrder: Int,
    val addedAtMillis: Long
)

@Entity(tableName = "cleaner_folders")
data class CleanerFolderEntity(
    @PrimaryKey val uriString: String,
    val displayName: String,
    val displayPath: String,
    val addedAtMillis: Long,
    val isSelectedForScan: Boolean = true,
    val lastFileCount: Int = 0,
    val lastTotalBytes: Long = 0L,
    val lastScannedAtMillis: Long = 0L
)

@Entity(
    tableName = "notification_history",
    indices = [
        Index(value = ["category"], name = "index_notification_history_category"),
        Index(value = ["createdAtMillis"], name = "index_notification_history_createdAtMillis")
    ]
)
data class NotificationHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val message: String,
    val category: String,
    val priority: String,
    val createdAtMillis: Long,
    val isRead: Boolean = false,
    val deepLinkRoute: String? = null,
    val deepLinkAction: String? = null,
    val dedupKey: String = ""
)

@Database(
    entities = [
        RecentFileEntity::class,
        TrashItemEntity::class,
        SavedFolderEntity::class,
        SwipeDecisionEntity::class,
        FavoriteFileEntity::class,
        PlaybackPositionEntity::class,
        CleanerFolderEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        NotificationHistoryEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recentFileDao(): RecentFileDao
    abstract fun trashItemDao(): TrashItemDao
    abstract fun savedFolderDao(): SavedFolderDao
    abstract fun swipeDecisionDao(): SwipeDecisionDao
    abstract fun favoriteFileDao(): FavoriteFileDao
    abstract fun playbackPositionDao(): PlaybackPositionDao
    abstract fun cleanerFolderDao(): CleanerFolderDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun notificationHistoryDao(): NotificationHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `swipe_decisions` (
                        `uriString` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `path` TEXT,
                        `sizeBytes` INTEGER NOT NULL,
                        `lastModifiedMillis` INTEGER NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `extension` TEXT NOT NULL,
                        `categoryName` TEXT NOT NULL,
                        `sourceName` TEXT NOT NULL,
                        `width` INTEGER NOT NULL,
                        `height` INTEGER NOT NULL,
                        `durationMillis` INTEGER NOT NULL,
                        `bucketName` TEXT,
                        `mediaStoreId` INTEGER,
                        `decision` TEXT NOT NULL,
                        `decidedAtMillis` INTEGER NOT NULL,
                        `deletedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`uriString`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `favorite_files` (
                        `uriString` TEXT NOT NULL,
                        `addedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`uriString`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_positions` (
                        `uriString` TEXT NOT NULL,
                        `positionMillis` INTEGER NOT NULL,
                        `durationMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`uriString`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cleaner_folders` (
                        `uriString` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `displayPath` TEXT NOT NULL,
                        `addedAtMillis` INTEGER NOT NULL,
                        `isSelectedForScan` INTEGER NOT NULL,
                        `lastFileCount` INTEGER NOT NULL,
                        `lastTotalBytes` INTEGER NOT NULL,
                        `lastScannedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`uriString`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `playback_positions` ADD COLUMN `isCompleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `playback_positions` ADD COLUMN `fileName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `playback_positions` ADD COLUMN `categoryName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `playback_positions` ADD COLUMN `mimeType` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `playback_positions` ADD COLUMN `sizeBytes` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `playback_positions` ADD COLUMN `lastOpenedAtMillis` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audio_playlists` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audio_playlist_tracks` (
                        `playlistId` INTEGER NOT NULL,
                        `uriString` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `path` TEXT,
                        `sizeBytes` INTEGER NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `extension` TEXT NOT NULL,
                        `durationMillis` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `addedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `uriString`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_swipe_decisions_decision` ON `swipe_decisions` (`decision`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_audio_playlist_tracks_playlistId` ON `audio_playlist_tracks` (`playlistId`)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notification_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `priority` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        `deepLinkRoute` TEXT,
                        `deepLinkAction` TEXT,
                        `dedupKey` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notification_history_category` ON `notification_history` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notification_history_createdAtMillis` ON `notification_history` (`createdAtMillis`)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "universal_files_local.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
