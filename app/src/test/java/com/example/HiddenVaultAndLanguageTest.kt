package com.example

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.model.StorageAnalyticsSnapshot
import com.example.model.StoragePermissionsState
import com.example.model.StorageStats
import com.example.model.VaultAccessMethod
import com.example.notifications.NotificationCategory
import com.example.notifications.NotificationPolicies
import com.example.notifications.NotificationPreferences
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.StorageAnalyticsScreen
import com.example.ui.theme.SlydeFixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HiddenVaultAndLanguageTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun renderHome(
        vaultUnlocked: Boolean = false,
        vaultAccessMethod: VaultAccessMethod = VaultAccessMethod.LONG_PRESS_HOME_TITLE,
        pendingBinCount: Int = 2,
        onOpenVault: () -> Unit = {}
    ) {
        composeTestRule.setContent {
            SlydeFixTheme {
                HomeScreen(
                    stats = StorageStats(totalBytes = 100_000_000L, usedBytes = 40_000_000L, freeBytes = 60_000_000L),
                    analytics = StorageAnalyticsSnapshot(totalDeviceBytes = 100_000_000L, usedDeviceBytes = 40_000_000L, freeDeviceBytes = 60_000_000L),
                    permissions = StoragePermissionsState(),
                    recentFiles = emptyList(),
                    recentlyAddedFiles = emptyList(),
                    largeVideos = emptyList(),
                    largeImages = emptyList(),
                    swipeRemainingCount = 5,
                    pendingBinCount = pendingBinCount,
                    pendingBinBytes = 4_096L,
                    isIndexing = false,
                    contentPadding = PaddingValues(0.dp),
                    onRequestPermissions = {},
                    onOpenAllFilesAccess = {},
                    onRefresh = {},
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onOpenCleanup = {},
                    onOpenSwipeCleaner = {},
                    onOpenAnalytics = {},
                    onOpenBin = {},
                    onPickSafFolder = {},
                    onNavigateImages = {},
                    onNavigateVideos = {},
                    onNavigateFiles = {},
                    onNavigateCategorySearch = {},
                    onOpenFile = {},
                    vaultUnlocked = vaultUnlocked,
                    vaultAccessMethod = vaultAccessMethod,
                    onOpenVault = onOpenVault
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun homeScreenCompletelyHidesPrivateVaultEvenWhenUnlocked() {
        renderHome(vaultUnlocked = true)
        assertEquals(0, composeTestRule.onAllNodesWithTag("home_private_vault_card").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("Private Vault", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("Vault", substring = true).fetchSemanticsNodes().size)
        // Friendly wording check
        composeTestRule.onNodeWithText("Storage details").assertIsDisplayed()
    }

    @Test
    fun longPressOnHomeTitleOpensVaultWhenConfigured() {
        var opened = false
        renderHome(vaultAccessMethod = VaultAccessMethod.LONG_PRESS_HOME_TITLE) { opened = true }

        composeTestRule.onNodeWithTag("home_brand_title").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        assertTrue(opened)
    }

    @Test
    fun tripleTapOnHomeTitleOpensVaultWhenConfigured() {
        var opened = false
        renderHome(vaultAccessMethod = VaultAccessMethod.TRIPLE_TAP_HOME_TITLE) { opened = true }

        val title = composeTestRule.onNodeWithTag("home_brand_title")
        title.performClick()
        title.performClick()
        assertFalse(opened)
        title.performClick()
        composeTestRule.waitForIdle()
        assertTrue(opened)
    }

    @Test
    fun settingsOnlyMethodIgnoresHomeTitleGestures() {
        var opened = false
        renderHome(vaultAccessMethod = VaultAccessMethod.SETTINGS_ONLY) { opened = true }

        val title = composeTestRule.onNodeWithTag("home_brand_title")
        title.performTouchInput { longClick() }
        title.performClick()
        title.performClick()
        title.performClick()
        composeTestRule.waitForIdle()
        assertFalse(opened)
    }

    @Test
    fun storageAnalyticsUsesFriendlyLanguageWithoutStatFsJargon() {
        composeTestRule.setContent {
            SlydeFixTheme {
                StorageAnalyticsScreen(
                    snapshot = StorageAnalyticsSnapshot(
                        totalDeviceBytes = 100_000_000L,
                        usedDeviceBytes = 50_000_000L,
                        freeDeviceBytes = 50_000_000L,
                        accessibleTotalBytes = 30_000_000L,
                        systemAndUnindexedBytes = 20_000_000L,
                        pendingDeletionCount = 3,
                        pendingDeletionBytes = 10_000L
                    ),
                    isIndexing = false,
                    onBack = {},
                    onRefresh = {},
                    onOpenCategory = {},
                    onOpenBin = {},
                    onOpenFile = {},
                    onQueueForDeletion = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Storage details").assertIsDisplayed()
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText("Space you can free up"))
        composeTestRule.onNodeWithText("Space you can free up").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithText("StatFs", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("Storage Insights").fetchSemanticsNodes().size)
    }

    @Test
    fun notificationCategoriesAndSuggestionsUseFriendlyLanguage() {
        assertEquals("Working in the background", NotificationCategory.BACKGROUND_TASKS.title)
        assertEquals("Storage Alerts", NotificationCategory.STORAGE_ALERTS.title)

        val suggestions = NotificationPolicies.buildCleanupSuggestions(
            prefs = NotificationPreferences(allNotificationsEnabled = true, cleanupSuggestionsEnabled = true, trashNotificationsEnabled = true, pendingDeletionReminders = true),
            videos = emptyList(),
            images = emptyList(),
            allFiles = emptyList(),
            pendingTrashCount = 12,
            pendingTrashBytes = 50_000_000L,
            unfinishedSwipeCount = 25
        )
        assertTrue(suggestions.any { it.message.contains("waiting to be deleted") })
        assertTrue(suggestions.none { it.message.contains("review queue") })
        assertTrue(suggestions.none { it.message.contains("queued for review") })
    }
}
