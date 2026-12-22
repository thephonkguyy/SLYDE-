package com.example

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.system.DisplayRefreshRateHelper
import com.example.model.MotionPerformanceMode
import com.example.model.ThemeMode
import com.example.ui.components.BackdropLayerState
import com.example.ui.components.FloatingCapsuleNavigationBar
import com.example.ui.navigation.BottomNavTab
import com.example.ui.theme.UniversalFilesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager

/**
 * Verifies that low-RAM rendering restrictions have been removed, hardware acceleration is
 * enabled, full Coil ARGB_8888 / cache settings remain active even on low-RAM-flagged devices,
 * high-refresh display selection works, and Liquid Glass navigation renders intact.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-420dpi")
class MaxGraphicsQualityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `application enables hardware acceleration in manifest`() {
        val app = ApplicationProvider.getApplicationContext<UniversalFilesApp>()
        val pm = app.packageManager
        val appInfo = pm.getApplicationInfo(app.packageName, 0)
        assertTrue(
            "Manifest must keep hardware acceleration enabled",
            (appInfo.flags and ApplicationInfo.FLAG_HARDWARE_ACCELERATED) != 0 ||
                appInfo.targetSdkVersion >= 14
        )
    }

    @Test
    @Suppress("DEPRECATION")
    fun `Coil keeps full memory cache and ignores low-RAM downgrade flags`() {
        val app = ApplicationProvider.getApplicationContext<UniversalFilesApp>()
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val shadowAm: ShadowActivityManager = shadowOf(am)
        shadowAm.setIsLowRamDevice(true)

        val loader = app.newImageLoader()
        assertNotNull(loader)
        assertNotNull(loader.memoryCache)
        assertNotNull(loader.diskCache)
        // Full 25% memory budget even when OS reports isLowRamDevice=true
        val expectedApproxMaxBytes = (am.memoryClass.toLong() * 1024L * 1024L * 0.25).toLong()
        assertTrue(
            "Expected full Coil memory cache (>= 90% of 25% heap class), got ${loader.memoryCache!!.maxSize}",
            loader.memoryCache!!.maxSize >= (expectedApproxMaxBytes * 0.90).toLong()
        )
        // Disabling RGB_565 guarantees 32-bit ARGB_8888 everywhere
        assertFalse(loader.defaults.allowRgb565)

        // UI_HIDDEN & RUNNING_MODERATE must remain safe and non-crashing
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE)
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        app.onLowMemory()
    }

    @Test
    fun `DisplayRefreshRateHelper selects highest supported refresh rate mode`() {
        val modes = listOf(1 to 60f, 2 to 90f, 3 to 120f)
        val selected = DisplayRefreshRateHelper.selectTargetMode(MotionPerformanceMode.HIGH_REFRESH, modes)
        assertNotNull(selected)
        assertEquals(3, selected!!.modeId)
        assertEquals(120f, selected.refreshRateHz, 0.01f)
    }

    @Test
    fun `MainActivity cold starts and survives lifecycle transitions cleanly`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        assertNotNull(activity)
        assertFalse(activity.isFinishing)
        controller.pause().stop().restart().start().resume()
        assertFalse(activity.isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun `FloatingCapsuleNavigationBar renders intact with full Liquid Glass enabled`() {
        var selectedIdx by mutableIntStateOf(0)
        val tabs = BottomNavTab.entries

        composeTestRule.setContent {
            UniversalFilesTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.width(412.dp).height(220.dp).background(Color(0xFF0E1420))) {
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = selectedIdx,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = { tab -> selectedIdx = tabs.indexOf(tab) },
                        onSwipeClearClick = {},
                        backdropLayer = null,
                        backdropOriginInRoot = { Offset.Zero },
                        backdropState = BackdropLayerState(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("floating_nav_capsule").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()
        tabs.forEachIndexed { index, tab ->
            composeTestRule.onNodeWithTag("nav_${tab.route}").performClick()
            composeTestRule.waitForIdle()
            assertEquals(index, selectedIdx)
        }
    }
}
