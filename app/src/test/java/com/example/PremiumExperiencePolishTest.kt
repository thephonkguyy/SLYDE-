package com.example

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.example.data.system.DisplayRefreshInfo
import com.example.data.system.DisplayRefreshRateHelper
import com.example.model.AnimationIntensity
import com.example.model.AppSettings
import com.example.model.DeletionPlan
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.MotionPerformanceMode
import com.example.model.StoragePermissionsState
import com.example.model.StorageStats
import com.example.model.ThemeMode
import com.example.ui.components.ClassicScrollDefaults
import com.example.ui.components.DeletionConfirmDialog
import com.example.ui.components.LocalAnimationsEnabled
import com.example.ui.components.LocalSlydeMotion
import com.example.ui.components.RenameDialog
import com.example.ui.components.SlydeMotionConfig
import com.example.ui.components.computeDynamicScale
import com.example.ui.components.computeEdgeRevealAlpha
import com.example.ui.screens.AboutSlydeScreen
import com.example.ui.screens.DEVELOPER_INSTAGRAM_HANDLE
import com.example.ui.screens.DEVELOPER_INSTAGRAM_URL
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SlydeFixTheme
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PremiumExperiencePolishTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun motionConfig_scalesByIntensity_andPausesWhenBackgroundedOrBatterySaver() {
        val minimal = SlydeMotionConfig(intensity = AnimationIntensity.MINIMAL)
        val balanced = SlydeMotionConfig(intensity = AnimationIntensity.BALANCED)
        val expressive = SlydeMotionConfig(intensity = AnimationIntensity.EXPRESSIVE)
        val batterySaver = SlydeMotionConfig(performanceMode = MotionPerformanceMode.BATTERY_SAVER)
        val backgrounded = SlydeMotionConfig(isLifecycleActive = false)
        val disabled = SlydeMotionConfig(animationsEnabled = false)
        val reducedMotion = SlydeMotionConfig(systemReducedMotion = true)

        assertTrue(minimal.scrollAmplitudeScale < balanced.scrollAmplitudeScale)
        assertTrue(balanced.scrollAmplitudeScale < expressive.scrollAmplitudeScale)
        assertTrue(minimal.durationScale < balanced.durationScale)
        assertTrue(balanced.durationScale < expressive.durationScale)
        assertTrue(balanced.buttonPressedScale > balanced.cardPressedScale)

        assertFalse(batterySaver.effectiveAnimationsEnabled)
        assertEquals(0f, batterySaver.scrollAmplitudeScale, 0.0001f)
        assertFalse(backgrounded.effectiveAnimationsEnabled)
        assertEquals(0, backgrounded.scaledDuration(250))
        assertFalse(disabled.effectiveAnimationsEnabled)
        assertFalse(reducedMotion.effectiveAnimationsEnabled)
        assertEquals(0f, reducedMotion.scrollAmplitudeScale, 0.0001f)
        assertEquals(0, reducedMotion.scaledDuration(250))
    }

    @Test
    fun scrollDynamicScale_isSymmetricAroundCenter_inAllDirections() {
        val center = computeDynamicScale(
            itemStart = 450f,
            itemSize = 100f,
            viewportStart = 0f,
            viewportSize = 1000f,
            maxScale = 1.04f,
            amplitudeScale = 1f,
            focalFraction = 0.50f
        )
        val leading = computeDynamicScale(
            itemStart = 200f,
            itemSize = 100f,
            viewportStart = 0f,
            viewportSize = 1000f,
            maxScale = 1.04f,
            amplitudeScale = 1f,
            focalFraction = 0.50f
        )
        val trailing = computeDynamicScale(
            itemStart = 700f,
            itemSize = 100f,
            viewportStart = 0f,
            viewportSize = 1000f,
            maxScale = 1.04f,
            amplitudeScale = 1f,
            focalFraction = 0.50f
        )
        val off = computeDynamicScale(
            itemStart = 450f,
            itemSize = 100f,
            viewportStart = 0f,
            viewportSize = 1000f,
            maxScale = 1.04f,
            amplitudeScale = 0f
        )

        assertEquals(ClassicScrollDefaults.HARD_MAX_SCALE, center, 0.001f)
        assertTrue(center <= ClassicScrollDefaults.HARD_MAX_SCALE)
        assertEquals(leading, trailing, 0.001f)
        assertTrue(center > leading)
        assertEquals(1f, off, 0.0001f)
    }

    @Test
    fun edgeRevealAlpha_isSubtleAtEdges_andOpaqueInCenter() {
        val leadingEdge = computeEdgeRevealAlpha(
            itemStart = -80f,
            itemSize = 100f,
            viewportStart = 0f,
            viewportSize = 1000f,
            amplitudeScale = 1f
        )
        val centerItem = computeEdgeRevealAlpha(
            itemStart = 450f,
            itemSize = 100f,
            viewportStart = 0f,
            viewportSize = 1000f,
            amplitudeScale = 1f
        )
        val reduced = computeEdgeRevealAlpha(
            itemStart = -80f,
            itemSize = 100f,
            viewportStart = 0f,
            viewportSize = 1000f,
            amplitudeScale = 0f
        )

        assertTrue(leadingEdge >= ClassicScrollDefaults.EDGE_REVEAL_MIN_ALPHA)
        assertTrue(leadingEdge < 1f)
        assertEquals(1f, centerItem, 0.001f)
        assertEquals(1f, reduced, 0.001f)
    }

    @Test
    fun refreshRateSelection_neverForcesUnsupportedHighRefresh() {
        val modes60Only = listOf(1 to 60f)
        val modes120 = listOf(1 to 60f, 2 to 90f, 3 to 120f)

        assertNull(DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.AUTO, modes120))
        assertNull(DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.HIGH_REFRESH, modes60Only))

        val high = DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.HIGH_REFRESH, modes120)
        assertEquals(3, high?.modeId)
        assertEquals(120f, high?.refreshRateHz ?: 0f, 0.1f)

        val smooth60 = DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.SMOOTH_60, modes120)
        assertEquals(1, smooth60?.modeId)
        assertEquals(60f, smooth60?.refreshRateHz ?: 0f, 0.1f)

        val battery = DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.BATTERY_SAVER, modes120)
        assertEquals(60f, battery?.refreshRateHz ?: 0f, 0.1f)

        val info60 = DisplayRefreshInfo(activeHz = 60f, maxSupportedHz = 60f, supportedRatesHz = listOf(60))
        val msg = DisplayRefreshRateHelper.describeEffectiveBehavior(MotionPerformanceMode.HIGH_REFRESH, info60)
        assertTrue(msg.contains("60 Hz"))
    }

    @Test
    fun aboutScreen_displaysBrandingCredits_andExactInstagramUrl() {
        var instagramClicked = false
        var backClicked = false

        composeTestRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.DARK) {
                AboutSlydeScreen(
                    onBack = { backClicked = true },
                    onOpenInstagram = { instagramClicked = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("SLYDE").assertIsDisplayed()
        composeTestRule.onNodeWithText("Your media. Your space.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_list").performScrollToNode(hasTestTag("about_developer_credits_card"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("about_instagram_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Pranav").assertIsDisplayed()
        composeTestRule.onNodeWithText("Instagram: $DEVELOPER_INSTAGRAM_HANDLE").assertIsDisplayed()
        composeTestRule.onNodeWithText("Designed and developed with care.").assertIsDisplayed()
        assertEquals(
            "https://www.instagram.com/prrnnvhhh?dmpr=MWxyNGt3aGk0d3hycw==",
            DEVELOPER_INSTAGRAM_URL
        )

        composeTestRule.onNodeWithTag("about_instagram_button").performClick()
        assertTrue(instagramClicked)

        composeTestRule.onNodeWithTag("about_back_button").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun settingsScreen_motionAndPerformanceControls_andAboutEntryWork() {
        var selectedIntensity: AnimationIntensity? = null
        var selectedMode: MotionPerformanceMode? = null
        var openedAbout = false

        composeTestRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(
                    LocalAnimationsEnabled provides false,
                    LocalSlydeMotion provides SlydeMotionConfig(animationsEnabled = false)
                ) {
                    SettingsScreen(
                        settings = AppSettings(themeMode = ThemeMode.LIGHT, animationsEnabled = false),
                        permissions = StoragePermissionsState(),
                        stats = StorageStats(),
                        savedFolders = emptyList(),
                        thumbnailCacheBytes = 0L,
                        contentPadding = PaddingValues(0.dp),
                        onThemeChange = {},
                        onAccentChange = {},
                        onGlassIntensityChange = {},
                        onCardDensityChange = {},
                        onGridColumnsChange = {},
                        onLayoutChange = {},
                        onSortChange = {},
                        onHapticChange = {},
                        onAnimationsChange = {},
                        onAnimationIntensityChange = { selectedIntensity = it },
                        onMotionPerformanceModeChange = { selectedMode = it },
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
                        onClearThumbnailCache = {},
                        onOpenAbout = { openedAbout = true }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_motion_section"))
        composeTestRule.onNodeWithTag("settings_motion_section").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("motion_display_info_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Expressive").performScrollTo().performClick()
        assertEquals(AnimationIntensity.EXPRESSIVE, selectedIntensity)

        composeTestRule.onNodeWithTag("motion_mode_battery_saver").performScrollTo().performClick()
        assertEquals(MotionPerformanceMode.BATTERY_SAVER, selectedMode)

        composeTestRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_about_section"))
        composeTestRule.onNodeWithTag("settings_about_section").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("open_about_slyde_button").performScrollTo().performClick()
        assertTrue(openedAbout)
    }

    @Test
    fun premiumPopups_renderAndInvokeCallbacks() {
        var deletedTrashFlag: Boolean? = null
        val sampleItem = FileItem(
            id = "1",
            name = "clip.mp4",
            uri = Uri.parse("content://media/external/video/media/1"),
            path = "/storage/emulated/0/Movies/clip.mp4",
            sizeBytes = 10_000_000L,
            lastModifiedMillis = 1_700_000_000_000L,
            mimeType = "video/mp4",
            extension = "mp4",
            category = FileCategory.VIDEO,
            source = FileSource.MEDIA_STORE_VIDEO
        )
        val plan = DeletionPlan(
            items = listOf(sampleItem),
            moveToTrash = true,
            supportsTrashForAll = true,
            permanentCount = 0,
            trashableCount = 1
        )

        composeTestRule.setContent {
            SlydeFixTheme(themeMode = ThemeMode.AMOLED) {
                CompositionLocalProvider(LocalSlydeMotion provides SlydeMotionConfig(animationsEnabled = false)) {
                    DeletionConfirmDialog(
                        initialPlan = plan,
                        showPermanentWarning = true,
                        onDismiss = {},
                        onConfirm = { deletedTrashFlag = it }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_delete_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(true, deletedTrashFlag)
    }
}
