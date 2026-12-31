package com.example

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.system.ClipboardEntryType
import com.example.data.system.ClipboardHistoryStore
import com.example.data.system.PersistedClipboardEntry
import com.example.model.AppSettings
import com.example.model.StoragePermissionsState
import com.example.model.StorageStats
import com.example.ui.screens.AppActionSheetContent
import com.example.ui.screens.AppManagerScreen
import com.example.ui.screens.AutomationCenterScreen
import com.example.ui.screens.ClipboardManagerScreen
import com.example.ui.screens.InstalledAppItem
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SlydeFixTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyldeUiBugFixesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun clipboardManager_headerDoesNotOverlapCards_andEditPersistsWhilePreservingPin() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = ClipboardHistoryStore(context)
        runBlocking {
            store.saveEntries(
                listOf(
                    PersistedClipboardEntry(
                        id = "pin_1",
                        text = "Original pinned note",
                        timestamp = 1_700_000_000_000L,
                        isPinned = true,
                        type = ClipboardEntryType.TEXT
                    ),
                    PersistedClipboardEntry(
                        id = "norm_2",
                        text = "Second normal note",
                        timestamp = 1_699_000_000_000L,
                        isPinned = false,
                        type = ClipboardEntryType.TEXT
                    )
                )
            )
        }

        composeRule.setContent {
            SlydeFixTheme {
                ClipboardManagerScreen(onBack = {}, store = store)
            }
        }
        composeRule.waitForIdle()

        val headerBounds = composeRule.onNodeWithTag("clipboard_header").getUnclippedBoundsInRoot()
        val firstCardBounds = composeRule.onNodeWithTag("clipboard_card_pin_1").getUnclippedBoundsInRoot()
        assertTrue(
            "Clipboard header bottom (${headerBounds.bottom}) must sit above first card top (${firstCardBounds.top})",
            headerBounds.bottom <= firstCardBounds.top
        )

        // Delete button must satisfy 48dp minimum touch target
        val deleteBounds = composeRule.onNodeWithTag("delete_btn_pin_1").getUnclippedBoundsInRoot()
        assertTrue("Delete button width should be >= 48.dp, was ${deleteBounds.right - deleteBounds.left}", (deleteBounds.right - deleteBounds.left) >= 47.5.dp)
        assertTrue("Delete button height should be >= 48.dp, was ${deleteBounds.bottom - deleteBounds.top}", (deleteBounds.bottom - deleteBounds.top) >= 47.5.dp)

        // Open Edit dialog -> Cancel must preserve original
        composeRule.onNodeWithTag("edit_btn_pin_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_clipboard_input").performTextClearance()
        composeRule.onNodeWithTag("edit_clipboard_input").performTextInput("Should be discarded")
        composeRule.onNodeWithTag("edit_clipboard_cancel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Original pinned note").assertIsDisplayed()

        // Open Edit dialog -> Save must update text, timestamp, keep pinned, and persist
        composeRule.onNodeWithTag("edit_btn_pin_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_clipboard_input").performTextClearance()
        composeRule.onNodeWithTag("edit_clipboard_input").performTextInput("Updated pinned note")
        composeRule.onNodeWithTag("edit_clipboard_save").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Updated pinned note").assertIsDisplayed()

        val reloaded = runBlocking { store.loadEntries() }
        val updated = reloaded.first { it.id == "pin_1" }
        assertEquals("Updated pinned note", updated.text)
        assertTrue("Pinned status must be preserved after editing", updated.isPinned)
        assertTrue("Timestamp must update after editing", updated.timestamp > 1_700_000_000_000L)
    }

    @Test
    fun automationCenter_noHeaderOrCardOverlap_andDeleteButtonIsAccessible() {
        composeRule.setContent {
            SlydeFixTheme {
                AutomationCenterScreen(onBack = {})
            }
        }
        composeRule.waitForIdle()

        val headerBounds = composeRule.onNodeWithTag("automation_header").getUnclippedBoundsInRoot()
        val firstCardBounds = composeRule.onNodeWithTag("automation_card_rule_screenshot").getUnclippedBoundsInRoot()
        assertTrue(
            "Automation header bottom (${headerBounds.bottom}) must sit above first card top (${firstCardBounds.top})",
            headerBounds.bottom <= firstCardBounds.top
        )

        val metaBounds = composeRule.onNodeWithTag("automation_meta_rule_screenshot").getUnclippedBoundsInRoot()
        val runBounds = composeRule.onNodeWithTag("run_rule_screenshot").getUnclippedBoundsInRoot()
        assertTrue(
            "Automation meta right (${metaBounds.right}) must not overlap Run Now left (${runBounds.left})",
            metaBounds.right <= runBounds.left
        )

        val deleteBounds = composeRule.onNodeWithTag("delete_rule_screenshot").getUnclippedBoundsInRoot()
        assertTrue("Delete button width should be >= 48.dp, was ${deleteBounds.right - deleteBounds.left}", (deleteBounds.right - deleteBounds.left) >= 47.5.dp)
        assertTrue("Delete button height should be >= 48.dp, was ${deleteBounds.bottom - deleteBounds.top}", (deleteBounds.bottom - deleteBounds.top) >= 47.5.dp)
    }

    @Test
    fun appManager_headerAboveList_andEditActionOrderedCorrectly() {
        val sampleApp = InstalledAppItem(
            packageName = "com.example.demo",
            appName = "Demo App",
            versionName = "1.0.0",
            versionCode = 1L,
            isSystemApp = false,
            installTime = 0L,
            updateTime = 0L,
            sourceDir = "/tmp/demo.apk",
            icon = null,
            fileSizeBytes = 1024L
        )
        var editClicked = false

        composeRule.setContent {
            SlydeFixTheme {
                AppActionSheetContent(
                    app = sampleApp,
                    onDismiss = {},
                    onOpen = {},
                    onSettings = {},
                    onUninstall = {},
                    onExportApk = {},
                    onEditApplication = { editClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        val exportBounds = composeRule.onNodeWithTag("action_export_apk").getUnclippedBoundsInRoot()
        val editBounds = composeRule.onNodeWithTag("action_edit_application").getUnclippedBoundsInRoot()
        val uninstallBounds = composeRule.onNodeWithTag("action_uninstall_application").getUnclippedBoundsInRoot()
        assertTrue("Edit Application must be below Export APK File", exportBounds.bottom <= editBounds.top)
        assertTrue("Edit Application must be above Uninstall Application", editBounds.bottom <= uninstallBounds.top)

        composeRule.onNodeWithTag("action_edit_application").performClick()
        assertTrue("Clicking Edit Application must trigger callback", editClicked)
    }

    @Test
    fun appManagerScreen_headerDoesNotOverlapList() {
        composeRule.setContent {
            SlydeFixTheme {
                AppManagerScreen(onBack = {})
            }
        }
        composeRule.waitForIdle()
        val headerBounds = composeRule.onNodeWithTag("app_manager_header").getUnclippedBoundsInRoot()
        val listBounds = composeRule.onNodeWithTag("app_manager_list").getUnclippedBoundsInRoot()
        assertTrue(
            "AppManager header bottom (${headerBounds.bottom}) must sit above list top (${listBounds.top})",
            headerBounds.bottom <= listBounds.top
        )
    }

    @Test
    fun settingsScreen_scrollsAndExpandsSectionsWithStableKeys() {
        composeRule.setContent {
            SlydeFixTheme {
                SettingsScreen(
                    settings = AppSettings(),
                    permissions = StoragePermissionsState(),
                    stats = StorageStats(totalBytes = 1_000_000L, usedBytes = 500_000L, freeBytes = 500_000L),
                    savedFolders = emptyList(),
                    thumbnailCacheBytes = 0L,
                    contentPadding = PaddingValues(0.dp),
                    onThemeChange = {},
                    onAccentChange = {},
                    onGlassIntensityChange = {},
                    onGridColumnsChange = {},
                    onLayoutChange = {},
                    onSortChange = {},
                    onHapticChange = {},
                    onAnimationsChange = {},
                    onLandingTabChange = {},
                    onConfirmExitCleanupChange = {},
                    onDefaultSwipeCategoryChange = {},
                    onDefaultSwipeSortChange = {},
                    onSwipeSensitivityChange = {},
                    onShowSwipeSizeChange = {},
                    onShowSwipeMetadataChange = {},
                    onSkipReviewedChange = {},
                    onEnableSwipeUndoChange = {},
                    onOpenSwipeCleaner = {},
                    onResetSwipeSession = {},
                    onOpenBin = {},
                    onConfirmBeforeDeleteChange = {},
                    onPreferTrashChange = {},
                    onWarnLargeDeleteChange = {},
                    onPermanentWarningChange = {},
                    onPlaybackSpeedChange = {},
                    onAutoRotateChange = {},
                    onRememberPositionChange = {},
                    onKeepScreenAwakeChange = {},
                    onPreferSubtitlesChange = {},
                    onGestureControlsChange = {},
                    onShowHiddenFilesChange = {},
                    onShowFileExtensionsChange = {},
                    onConfirmBeforeRenameChange = {},
                    onRequestPermissions = {},
                    onOpenAllFilesAccess = {},
                    onOpenAppSettings = {},
                    onAddSafFolder = {},
                    onRemoveSafFolder = {},
                    onRefreshIndex = {},
                    onClearThumbnailCache = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_screen").performScrollToKey("settings_utilities")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Utilities & Automation").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_clipboard_manager_button").assertIsDisplayed()
        composeRule.onNodeWithTag("open_automation_center_button").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_screen").performScrollToKey("settings_about")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_about_section").assertIsDisplayed()
    }
}
