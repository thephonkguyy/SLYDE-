package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.system.DeviceMonitorEngine
import com.example.data.system.GraphTimeWindow
import com.example.ui.screens.DeviceMonitorScreen
import com.example.ui.theme.SlydeFixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceMonitorTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun deviceMonitorEngine_samplesRealMetricsAccurately() {
        val engine = DeviceMonitorEngine()
        val snapshot = engine.sample(context)

        assertNotNull(snapshot)
        assertTrue(snapshot.ram.totalBytes > 0L)
        assertTrue(snapshot.ram.availBytes >= 0L)
        assertTrue(snapshot.ram.usedBytes >= 0L)
        assertTrue(snapshot.ram.usagePercentage in 0f..100f)

        assertTrue(snapshot.cpu.coreCount >= 1)
        assertTrue(snapshot.cpu.processorName.isNotBlank())
        assertTrue(snapshot.cpu.slydeCpuUsagePercent >= 0f)

        assertTrue(snapshot.appMemory.jvmHeapMaxBytes > 0L)
        assertTrue(snapshot.appMemory.jvmHeapUsedBytes >= 0L)
        assertTrue(snapshot.appMemory.pid >= 0)

        assertTrue(snapshot.device.manufacturer.isNotBlank())
        assertTrue(snapshot.device.model.isNotBlank())
        assertTrue(snapshot.statusMessage.isNotBlank())
    }

    @Test
    fun deviceMonitorScreen_rendersCardsAndHandlesInteractions() {
        var backCalled = false

        composeTestRule.setContent {
            SlydeFixTheme {
                DeviceMonitorScreen(
                    onBack = { backCalled = true }
                )
            }
        }

        composeTestRule.waitForIdle()

        // Verify key cards and headers are present
        composeTestRule.onNodeWithTag("device_monitor_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("Device Monitor").assertIsDisplayed()
        composeTestRule.onNodeWithText("Device RAM Overview").assertIsDisplayed()

        // Toggle Live monitoring button
        composeTestRule.onNodeWithTag("device_monitor_toggle_live").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Monitoring paused").assertIsDisplayed()

        // Manual refresh button
        composeTestRule.onNodeWithTag("device_monitor_manual_refresh").performClick()
        composeTestRule.waitForIdle()

        // Back button
        composeTestRule.onNodeWithTag("device_monitor_back").performClick()
        assertTrue(backCalled)
    }

    @Test
    fun graphTimeWindow_hasConsistentSampleBounds() {
        assertEquals(30, GraphTimeWindow.LIVE.maxSamples)
        assertEquals(45, GraphTimeWindow.ONE_MINUTE.maxSamples)
        assertEquals(180, GraphTimeWindow.FIVE_MINUTES.maxSamples)
        assertEquals(540, GraphTimeWindow.FIFTEEN_MINUTES.maxSamples)
    }
}
