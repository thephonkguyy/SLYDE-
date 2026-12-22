package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.NotificationHistoryEntity
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.ThemeMode
import com.example.notifications.NotificationCategory
import com.example.notifications.NotificationChannelStatus
import com.example.notifications.NotificationHistorySort
import com.example.notifications.NotificationPolicies
import com.example.notifications.NotificationPreferences
import com.example.notifications.NotificationPriority
import com.example.notifications.ReminderFrequency
import com.example.notifications.StorageAlertLevel
import com.example.notifications.VaultNotificationPrivacy
import com.example.ui.screens.NotificationCenterScreen
import com.example.ui.screens.NotificationHistoryScreen
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class NotificationEcosystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun storageLevels_defaultAndCustomThresholds() {
        val total = 100L * 1024L * 1024L * 1024L // 100 GB
        assertEquals(StorageAlertLevel.NORMAL, NotificationPolicies.evaluateStorageLevel(total, 50L * 1024L * 1024L * 1024L))
        assertEquals(StorageAlertLevel.LOW, NotificationPolicies.evaluateStorageLevel(total, 12L * 1024L * 1024L * 1024L))
        assertEquals(StorageAlertLevel.CRITICAL, NotificationPolicies.evaluateStorageLevel(total, 4L * 1024L * 1024L * 1024L))
        assertEquals(StorageAlertLevel.FULL, NotificationPolicies.evaluateStorageLevel(total, 100L * 1024L * 1024L))

        // Custom thresholds: Low 25%, Critical 10%
        assertEquals(
            StorageAlertLevel.LOW,
            NotificationPolicies.evaluateStorageLevel(total, 20L * 1024L * 1024L * 1024L, lowThresholdPercent = 25, criticalThresholdPercent = 10)
        )
        assertEquals(
            StorageAlertLevel.CRITICAL,
            NotificationPolicies.evaluateStorageLevel(total, 8L * 1024L * 1024L * 1024L, lowThresholdPercent = 25, criticalThresholdPercent = 10)
        )
    }

    @Test
    fun storageRecovery_onlyTriggersOnMeaningfulImprovement() {
        val gb = 1024L * 1024L * 1024L
        assertFalse(
            NotificationPolicies.shouldSendStorageRecovery(
                StorageAlertLevel.NORMAL, StorageAlertLevel.NORMAL, 50 * gb, 55 * gb
            )
        )
        assertFalse(
            NotificationPolicies.shouldSendStorageRecovery(
                StorageAlertLevel.LOW, StorageAlertLevel.CRITICAL, 12 * gb, 4 * gb
            )
        )
        assertTrue(
            NotificationPolicies.shouldSendStorageRecovery(
                StorageAlertLevel.CRITICAL, StorageAlertLevel.LOW, 4 * gb, 6 * gb
            )
        )
        assertTrue(
            NotificationPolicies.shouldSendStorageRecovery(
                StorageAlertLevel.LOW, StorageAlertLevel.NORMAL, 12 * gb, 20 * gb
            )
        )
    }

    @Test
    fun quietHours_handlesOvernightWrapDaysAndCriticalOverride() {
        val prefs = NotificationPreferences(
            quietHoursEnabled = true,
            quietHoursStartMinutes = 22 * 60, // 22:00
            quietHoursEndMinutes = 7 * 60,    // 07:00
            quietHoursDays = setOf(Calendar.MONDAY)
        )

        val mondayNight = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 15)
        }
        val tuesdayEarly = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.TUESDAY)
            set(Calendar.HOUR_OF_DAY, 6)
            set(Calendar.MINUTE, 30)
        }
        val tuesdayNoon = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.TUESDAY)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
        }

        assertTrue(NotificationPolicies.isWithinQuietHours(mondayNight, prefs))
        assertTrue(NotificationPolicies.isWithinQuietHours(tuesdayEarly, prefs))
        assertFalse(NotificationPolicies.isWithinQuietHours(tuesdayNoon, prefs))

        assertTrue(NotificationPolicies.shouldSuppressForQuietHours(NotificationPriority.HIGH, true))
        assertTrue(NotificationPolicies.shouldSuppressForQuietHours(NotificationPriority.NORMAL, true))
        assertFalse(NotificationPolicies.shouldSuppressForQuietHours(NotificationPriority.CRITICAL, true))
    }

    @Test
    fun cooldown_blocksDuplicatesUntilWindowExpires() {
        val t0 = 1_000_000L
        val cooldown = TimeUnit.HOURS.toMillis(1)
        assertTrue(NotificationPolicies.shouldAllowAfterCooldown(0L, t0, cooldown))
        assertFalse(NotificationPolicies.shouldAllowAfterCooldown(t0, t0 + 10_000L, cooldown))
        assertTrue(NotificationPolicies.shouldAllowAfterCooldown(t0, t0 + cooldown, cooldown))
        assertFalse(NotificationPolicies.shouldAllowAfterCooldown(t0, t0 + cooldown * 10, Long.MAX_VALUE))
        assertTrue(NotificationPolicies.shouldAllowAfterCooldown(t0, t0 + 1L, cooldown, forceBypass = true))
    }

    @Test
    fun cleanupSuggestions_generatesActionableItemsAndRespectsManualOnly() {
        val now = System.currentTimeMillis()
        val oldTs = now - TimeUnit.DAYS.toMillis(210)
        val largeVideo = FileItem(
            id = "v1", name = "movie.mp4", uri = Uri.parse("content://media/v1"),
            path = "/storage/emulated/0/Movies/movie.mp4", sizeBytes = 300L * 1024L * 1024L,
            lastModifiedMillis = now, mimeType = "video/mp4", extension = "mp4",
            category = FileCategory.VIDEO, source = FileSource.MEDIA_STORE_VIDEO
        )
        val downloads = List(2) { i ->
            FileItem(
                id = "d$i", name = "pkg$i.zip", uri = Uri.parse("content://media/d$i"),
                path = "/storage/emulated/0/Download/pkg$i.zip", sizeBytes = 150L * 1024L * 1024L,
                lastModifiedMillis = oldTs, mimeType = "application/zip", extension = "zip",
                category = FileCategory.ARCHIVE, source = FileSource.MEDIA_STORE_FILE
            )
        }
        val screenshots = List(26) { i ->
            FileItem(
                id = "s$i", name = "Screenshot_$i.png", uri = Uri.parse("content://media/s$i"),
                path = "/storage/emulated/0/Pictures/Screenshots/Screenshot_$i.png", sizeBytes = 500_000L,
                lastModifiedMillis = oldTs, mimeType = "image/png", extension = "png",
                category = FileCategory.IMAGE, source = FileSource.MEDIA_STORE_IMAGE, bucketName = "Screenshots"
            )
        }

        val suggestions = NotificationPolicies.buildCleanupSuggestions(
            prefs = NotificationPreferences(),
            videos = listOf(largeVideo),
            images = screenshots,
            allFiles = downloads,
            pendingTrashCount = 12,
            pendingTrashBytes = 40L * 1024L * 1024L,
            unfinishedSwipeCount = 20,
            nowMillis = now
        )
        val keys = suggestions.map { it.dedupKey }.toSet()
        assertTrue("cleanup_large_videos" in keys)
        assertTrue("cleanup_downloads" in keys)
        assertTrue("cleanup_screenshots" in keys)
        assertTrue("cleanup_old_files" in keys)
        assertTrue("cleanup_unfinished_swipe" in keys)
        assertTrue("cleanup_trash_queue" in keys)

        val offSuggestions = NotificationPolicies.buildCleanupSuggestions(
            prefs = NotificationPreferences(cleanupReminderFrequency = ReminderFrequency.MANUAL_ONLY),
            videos = listOf(largeVideo),
            images = screenshots,
            allFiles = downloads,
            pendingTrashCount = 12,
            pendingTrashBytes = 40L * 1024L * 1024L,
            unfinishedSwipeCount = 20,
            nowMillis = now
        )
        assertTrue(offSuggestions.isEmpty())
    }

    @Test
    fun masterSwitch_preservesIndividualCategoryPreferences() {
        val prefs = NotificationPreferences(
            allNotificationsEnabled = false,
            storageAlertsEnabled = true,
            trashNotificationsEnabled = false
        )
        assertFalse(prefs.isCategoryEnabled(NotificationCategory.STORAGE_ALERTS))
        assertTrue(prefs.isCategorySwitchChecked(NotificationCategory.STORAGE_ALERTS))
        assertFalse(prefs.isCategorySwitchChecked(NotificationCategory.TRASH))
    }

    @Test
    fun vaultChannel_setsSecretLockScreenVisibility() {
        val app = context as UniversalFilesApp
        app.notificationManager.createChannels()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val vaultChannel = nm.getNotificationChannel(NotificationCategory.PRIVATE_VAULT.channelId)
            assertEquals(Notification.VISIBILITY_SECRET, vaultChannel.lockscreenVisibility)
        }
    }

    @Test
    fun vaultAlerts_neverExposeFilenamesInHistory() = runBlocking {
        val app = context as UniversalFilesApp
        app.notificationPreferences.update {
            it.copy(
                allNotificationsEnabled = true,
                vaultSecurityEnabled = true,
                vaultAutoLockAlerts = true,
                vaultPrivacyMode = VaultNotificationPrivacy.HISTORY_ONLY
            )
        }
        app.notificationManager.notifyVaultAutoLocked()
        val items = app.repository.database.notificationHistoryDao().getAllSnapshot()
        assertTrue(items.isNotEmpty())
        val latest = items.first()
        assertEquals(NotificationCategory.PRIVATE_VAULT.name, latest.category)
        assertTrue(latest.title.contains("Vault", ignoreCase = true))
        assertFalse(latest.message.contains(".jpg", ignoreCase = true))
        assertFalse(latest.message.contains(".mp4", ignoreCase = true))
    }

    @Test
    fun notificationHistoryDao_crudOperationsWork() = runBlocking {
        val dao = db.notificationHistoryDao()
        val id1 = dao.insert(
            NotificationHistoryEntity(
                title = "Storage space is running low.",
                message = "Review large files.",
                category = NotificationCategory.STORAGE_ALERTS.name,
                priority = NotificationPriority.NORMAL.name,
                createdAtMillis = 1000L
            )
        )
        val id2 = dao.insert(
            NotificationHistoryEntity(
                title = "Trash cleanup completed.",
                message = "Freed 50 MB.",
                category = NotificationCategory.TRASH.name,
                priority = NotificationPriority.NORMAL.name,
                createdAtMillis = 2000L
            )
        )
        assertEquals(2, dao.observeUnreadCount().first())

        dao.markAsRead(id1)
        assertEquals(1, dao.observeUnreadCount().first())

        dao.markAllAsRead()
        assertEquals(0, dao.observeUnreadCount().first())

        dao.deleteById(id2)
        assertEquals(1, dao.getAllSnapshot().size)

        dao.clearAll()
        assertTrue(dao.getAllSnapshot().isEmpty())
    }

    @Test
    fun migration6To7_createsNotificationHistoryTable() {
        val callback = object : SupportSQLiteOpenHelper.Callback(6) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `favorite_files` (`uriString` TEXT NOT NULL, `addedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`uriString`))")
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(callback)
                .build()
        )
        val sqlite = helper.writableDatabase
        AppDatabase.MIGRATION_6_7.migrate(sqlite)
        sqlite.execSQL(
            "INSERT INTO notification_history (title, message, category, priority, createdAtMillis, isRead, deepLinkRoute, deepLinkAction, dedupKey) " +
                "VALUES ('Test', 'Body', 'TRASH', 'NORMAL', 1234, 0, 'bin', NULL, 'k1')"
        )
        sqlite.query("SELECT COUNT(*) FROM notification_history").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        helper.close()
    }

    @Test
    fun notificationCenterScreen_rendersPermissionBannerAndMasterSwitchAcrossThemes() {
        val statuses = NotificationCategory.entries.map {
            NotificationChannelStatus(it, appNotificationsEnabled = false, channelBlocked = false, importance = 3)
        }
        composeRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                NotificationCenterScreen(
                    prefs = NotificationPreferences(),
                    channelStatuses = statuses,
                    appNotificationsEnabled = false,
                    hasRuntimePermission = false,
                    unreadCount = 3,
                    onBack = {},
                    onMasterToggle = {},
                    onUpdatePrefs = {},
                    onRequestPermission = {},
                    onOpenSystemAppSettings = {},
                    onOpenChannelSettings = {},
                    onOpenHistory = {}
                )
            }
        }
        composeRule.onNodeWithTag("notification_center_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("notification_permission_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("master_notifications_switch").assertIsDisplayed()
        composeRule.onNodeWithText("Storage Alerts").assertIsDisplayed()
    }

    @Test
    fun notificationHistoryScreen_rendersHistoryItemsAndLightTheme() {
        val entries = listOf(
            NotificationHistoryEntity(
                id = 1L,
                title = "Storage almost full!",
                message = "Your device has very little storage remaining.",
                category = NotificationCategory.STORAGE_ALERTS.name,
                priority = NotificationPriority.HIGH.name,
                createdAtMillis = System.currentTimeMillis(),
                isRead = false,
                deepLinkRoute = "cleanup"
            )
        )
        composeRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.LIGHT) {
                NotificationHistoryScreen(
                    history = entries,
                    selectedCategory = null,
                    sortOrder = NotificationHistorySort.NEWEST,
                    onBack = {},
                    onSelectCategory = {},
                    onToggleSort = {},
                    onOpenItem = {},
                    onMarkAllRead = {},
                    onDeleteItem = {},
                    onClearAll = {}
                )
            }
        }
        composeRule.onNodeWithTag("notification_history_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Storage almost full!").assertIsDisplayed()
    }
}
