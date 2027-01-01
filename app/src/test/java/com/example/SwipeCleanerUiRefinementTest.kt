package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.storage.FileSystemRepository
import com.example.model.AccentPreset
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.SwipeFilterCategory
import com.example.model.ThemeMode
import com.example.ui.screens.SwipeCleanerScreen
import com.example.ui.theme.SlydeFixTheme
import com.example.ui.viewmodel.SwipeCleanerStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class SwipeCleanerUiRefinementTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var fileSystemRepo: FileSystemRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        fileSystemRepo = FileSystemRepository(context)
    }

    private fun sampleApk(id: String = "apk_1", name: String = "sample_tool.apk") = FileItem(
        id = id,
        name = name,
        uri = Uri.parse("content://media/external/file/$id"),
        path = "/storage/emulated/0/Download/$name",
        sizeBytes = 12_400_000L,
        lastModifiedMillis = 1_710_000_000_000L,
        mimeType = "application/vnd.android.package-archive",
        extension = "apk",
        category = FileCategory.OTHER,
        source = FileSource.LOCAL_FILE
    )

    @Test
    fun refinedSwipeCleanerExposesAllTopBarStatsPreviewAndActionControls() {
        var openedFull = false
        var infoShown = false
        var locked = false
        var skipped = false
        var undone = false
        var backTapped = false
        var binTapped = false

        composeTestRule.setContent {
            SlydeFixTheme(
                themeMode = ThemeMode.DARK,
                accentPreset = AccentPreset.TITANIUM,
                liquidGlassEnabled = true
            ) {
                SwipeCleanerScreen(
                    queue = listOf(sampleApk(), sampleApk("apk_2", "second.apk")),
                    activeFilter = SwipeFilterCategory.ALL,
                    keptCount = 3,
                    pendingDeleteCount = 2,
                    pendingDeleteBytes = 24_800_000L,
                    canUndo = true,
                    fileSystemRepo = fileSystemRepo,
                    cleanerStats = SwipeCleanerStats(
                        foundCount = 10,
                        reviewedCount = 5,
                        remainingCount = 5,
                        keptCount = 3,
                        pendingDeleteCount = 2,
                        pendingDeleteBytes = 24_800_000L
                    ),
                    onBack = { backTapped = true },
                    onFilterChange = {},
                    onSwipeKeep = {},
                    onSwipeDelete = {},
                    onUndo = { undone = true },
                    onResetSession = {},
                    onOpenBin = { binTapped = true },
                    onOpenFullPreview = { openedFull = true },
                    onShowInfo = { infoShown = true },
                    onSkip = { skipped = true },
                    onLockToVault = { locked = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Top bar controls
        composeTestRule.onNodeWithContentDescription("Back").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_folders_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_filter_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_doc_menu_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_open_bin_chip").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("swipe_exit_button").assertIsDisplayed().performClick()
        assertTrue(binTapped)
        assertTrue(backTapped)

        // All 6 stats visible
        composeTestRule.onNodeWithText("Found").assertIsDisplayed()
        composeTestRule.onNodeWithText("Reviewed").assertIsDisplayed()
        composeTestRule.onNodeWithText("Remaining").assertIsDisplayed()
        composeTestRule.onNodeWithText("Kept").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pending").assertIsDisplayed()
        composeTestRule.onNodeWithText("Recovery").assertIsDisplayed()

        // Unsupported preview fallback + Open File action + expand + edge nav
        composeTestRule.onNodeWithText("Preview unavailable for this format.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_expand_preview_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_next_file_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open File").assertIsDisplayed().performClick()
        assertTrue(openedFull)

        // Lock button & all 5 bottom action buttons
        composeTestRule.onNodeWithTag("swipe_lock_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("swipe_undo_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("swipe_delete_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("swipe_skip_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("swipe_info_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("swipe_keep_button").assertIsDisplayed()
        assertTrue(locked)
        assertTrue(undone)
        assertTrue(skipped)
        assertTrue(infoShown)
    }

    @Test
    fun refinedSwipeCleanerRendersCleanlyAcrossThemesAndLiquidGlassModes() {
        val modes = listOf(
            Triple(ThemeMode.LIGHT, AccentPreset.BLUE, false),
            Triple(ThemeMode.AMOLED, AccentPreset.TITANIUM, false),
            Triple(ThemeMode.DARK, AccentPreset.GREEN, true)
        )
        val activeIndex = androidx.compose.runtime.mutableIntStateOf(0)
        composeTestRule.setContent {
            val (mode, accent, glass) = modes[activeIndex.intValue]
            SlydeFixTheme(
                themeMode = mode,
                accentPreset = accent,
                liquidGlassEnabled = glass
            ) {
                SwipeCleanerScreen(
                    queue = listOf(sampleApk()),
                    activeFilter = SwipeFilterCategory.ALL,
                    keptCount = 0,
                    pendingDeleteCount = 0,
                    pendingDeleteBytes = 0L,
                    canUndo = false,
                    fileSystemRepo = fileSystemRepo,
                    onBack = {},
                    onFilterChange = {},
                    onSwipeKeep = {},
                    onSwipeDelete = {},
                    onUndo = {},
                    onResetSession = {},
                    onOpenBin = {},
                    onOpenFullPreview = {},
                    onShowInfo = {}
                )
            }
        }
        modes.indices.forEach { idx ->
            composeTestRule.runOnIdle { activeIndex.intValue = idx }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("swipe_cleaner_screen").assertIsDisplayed()
            composeTestRule.onNodeWithTag("swipe_filter_all").assertIsDisplayed()
            composeTestRule.onNodeWithTag("swipe_filter_images").assertIsDisplayed()
            composeTestRule.onNodeWithTag("swipe_filter_videos").assertIsDisplayed()
            composeTestRule.onNodeWithTag("swipe_filter_audio").assertIsDisplayed()
            composeTestRule.onNodeWithTag("swipe_keep_button").assertIsDisplayed()
            composeTestRule.onNodeWithTag("swipe_delete_button").assertIsDisplayed()
        }
    }
}
