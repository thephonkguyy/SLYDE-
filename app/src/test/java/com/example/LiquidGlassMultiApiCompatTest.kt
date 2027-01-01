package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode
import android.graphics.Bitmap
import com.example.ui.components.BackdropLayerState
import com.example.ui.components.BitmapMeshOpticsScratch
import com.example.ui.components.FloatingCapsuleNavigationBar
import com.example.ui.components.LiquidBackdropStripCapturer
import com.example.ui.components.LiquidGlassCapabilities
import com.example.ui.components.LiquidGlassDiagnostics
import com.example.ui.components.LiquidGlassGpuInfo
import com.example.ui.components.LiquidGlassGpuProbe
import com.example.ui.components.LiquidGlassRenderTier
import com.example.ui.components.computeRefractionMeshVertices
import com.example.ui.components.fastSeparableBlurArgb
import com.example.ui.navigation.BottomNavTab
import com.example.ui.theme.UniversalFilesTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies universal Android version compatibility of SYLDE's adaptive Liquid Glass system
 * across every tier from minSdk (API 24 / Android 7.0) through API 36 (Android 16),
 * including runtime shader-failure and software-canvas fallback safety.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
class LiquidGlassMultiApiCompatTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val tabs = BottomNavTab.entries

    @After
    fun tearDown() {
        LiquidGlassCapabilities.resetCachesForTests()
    }

    @Test
    fun `capability tier resolution selects optimal safe fallback across all environments`() {
        assertEquals(
            LiquidGlassRenderTier.AGSL_SHADER,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = true,
                renderEffectBlurAvailable = true,
                runtimeShaderAvailable = true
            )
        )
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = true,
                renderEffectBlurAvailable = true,
                runtimeShaderAvailable = false
            )
        )
        assertEquals(
            LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = true,
                renderEffectBlurAvailable = false,
                runtimeShaderAvailable = false,
                bitmapOpticsAvailable = true
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = true,
                renderEffectBlurAvailable = false,
                runtimeShaderAvailable = false,
                bitmapOpticsAvailable = false
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveTier(
                isHardwareAccelerated = false,
                renderEffectBlurAvailable = true,
                runtimeShaderAvailable = true,
                bitmapOpticsAvailable = true
            )
        )

        // Effective tier downgrades cleanly when runtime shader/capture fails or backdrop is absent
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdrop = true,
                runtimeAgslFailed = true
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
                hasLiveBackdrop = true,
                runtimeAgslFailed = false,
                bitmapCaptureFailed = true
            )
        )
        assertEquals(
            LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
                hasLiveBackdrop = true,
                runtimeAgslFailed = false,
                bitmapCaptureFailed = false
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdrop = false,
                runtimeAgslFailed = false
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
                hasLiveBackdrop = false,
                runtimeAgslFailed = false
            )
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
                hasLiveBackdrop = false,
                runtimeAgslFailed = false
            )
        )

        // Simulated SDK detection checks
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.detect(sdkInt = 24, isHardwareAccelerated = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.detect(sdkInt = 28, isHardwareAccelerated = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
            LiquidGlassCapabilities.detect(sdkInt = 29, isHardwareAccelerated = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
            LiquidGlassCapabilities.detect(sdkInt = 30, isHardwareAccelerated = true).tier
        )
        // Software GL renderer degrades cleanly to luminous CANVAS_OPTICAL even on API 30+
        val swGpu = LiquidGlassGpuInfo(
            isProbed = true,
            vendor = "Google",
            renderer = "SwiftShader",
            glesVersionString = "OpenGL ES 3.0",
            glesMajor = 3,
            glesMinor = 0,
            shaderCompileSupported = true,
            isSoftwareRenderer = true
        )
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.detect(
                sdkInt = 30,
                isHardwareAccelerated = true,
                gpuInfo = swGpu
            ).tier
        )
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.detect(sdkInt = 31, isHardwareAccelerated = true, blurOverride = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.detect(sdkInt = 32, isHardwareAccelerated = true, blurOverride = true).tier
        )
        assertEquals(
            LiquidGlassRenderTier.AGSL_SHADER,
            LiquidGlassCapabilities.detect(
                sdkInt = 33,
                isHardwareAccelerated = true,
                blurOverride = true,
                shaderOverride = true
            ).tier
        )
        assertEquals(
            LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            LiquidGlassCapabilities.detect(
                sdkInt = 34,
                isHardwareAccelerated = true,
                blurOverride = true,
                shaderOverride = false
            ).tier
        )
        // API 33+ Skia/HWUI executes AGSL independently of raw EGL pbuffer renderer strings
        assertEquals(
            LiquidGlassRenderTier.AGSL_SHADER,
            LiquidGlassCapabilities.detect(
                sdkInt = 33,
                isHardwareAccelerated = true,
                gpuInfo = swGpu,
                blurOverride = true,
                shaderOverride = true
            ).tier
        )
    }

    @Test
    fun `gpu probe parses OpenGL ES versions and identifies software renderers accurately`() {
        assertEquals(3 to 2, LiquidGlassGpuProbe.parseGlesMajorMinor("OpenGL ES 3.2 V@0502.0"))
        assertEquals(3 to 0, LiquidGlassGpuProbe.parseGlesMajorMinor("OpenGL ES 3.0"))
        assertEquals(2 to 0, LiquidGlassGpuProbe.parseGlesMajorMinor("OpenGL ES 2.0"))
        assertEquals(0 to 0, LiquidGlassGpuProbe.parseGlesMajorMinor(""))
        assertEquals(0 to 0, LiquidGlassGpuProbe.parseGlesMajorMinor(null))

        assertTrue(LiquidGlassGpuProbe.isLikelySoftwareRenderer("SwiftShader Device", "Google"))
        assertTrue(LiquidGlassGpuProbe.isLikelySoftwareRenderer("llvmpipe (LLVM 12)", "Mesa"))
        assertTrue(LiquidGlassGpuProbe.isLikelySoftwareRenderer("softpipe", "VMware"))
        assertFalse(LiquidGlassGpuProbe.isLikelySoftwareRenderer("Adreno (TM) 618", "Qualcomm"))
        assertFalse(LiquidGlassGpuProbe.isLikelySoftwareRenderer("Mali-G52 MC2", "ARM"))
        assertFalse(LiquidGlassGpuProbe.isLikelySoftwareRenderer("PowerVR Rogue GE8320", "Imagination Technologies"))
    }

    @Test
    fun `fastSeparableBlurArgb blurs sharp vertical edge and boosts vibrance safely`() {
        val w = 24
        val h = 16
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        val scratch = IntArray(w * h)
        // Sharp bright cyan stripe on the right half, dark slate on the left half
        for (y in 0 until h) {
            for (x in 0 until w) {
                src[y * w + x] = if (x >= w / 2) 0xFF38BDF8.toInt() else 0xFF0F172A.toInt()
            }
        }
        fastSeparableBlurArgb(
            src = src,
            dst = dst,
            scratch = scratch,
            width = w,
            height = h,
            radius = 3,
            vibrance = 1.18f,
            passes = 2
        )
        val leftBefore = (src[(h / 2) * w + (w / 2 - 2)]) and 0xFF
        val leftAfter = (dst[(h / 2) * w + (w / 2 - 2)]) and 0xFF
        val rightBefore = (src[(h / 2) * w + (w / 2 + 1)]) and 0xFF
        val rightAfter = (dst[(h / 2) * w + (w / 2 + 1)]) and 0xFF
        assertTrue("Blur must bleed bright blue across the boundary into dark side", leftAfter > leftBefore)
        assertTrue("Blur must soften the sharp bright side near the boundary", rightAfter < rightBefore)
        assertTrue("Alpha must remain opaque", ((dst[(h / 2) * w + (w / 2)] ushr 24) and 0xFF) == 0xFF)
    }

    @Test
    fun `computeRefractionMeshVertices magnifies center outward and preserves full edge bleed`() {
        val cols = 14
        val rows = 6
        val w = 360f
        val h = 112f
        val verts = FloatArray((cols + 1) * (rows + 1) * 2)
        computeRefractionMeshVertices(
            outVerts = verts,
            cols = cols,
            rows = rows,
            widthPx = w,
            heightPx = h,
            magnification = 1.095f,
            meniscusRefractPx = 5.5f,
            focusXFraction = 0.5f,
            focusStrength = 0.6f,
            isCircular = false
        )
        // Every coordinate must be finite
        for (v in verts) {
            assertTrue("Vertex coordinate must be finite, got $v", v.isFinite())
        }
        // Top-left outer boundary must bleed beyond (0, 0)
        assertTrue(verts[0] < 0f && verts[1] < 0f)
        // Bottom-right outer boundary must bleed beyond (w, h)
        val lastIdx = verts.size - 2
        assertTrue(verts[lastIdx] > w && verts[lastIdx + 1] > h)
        // Interior vertex slightly left of center must expand outward (further left) due to magnification
        val midRow = rows / 2
        val leftOfCenterCol = cols / 2 - 2
        val sampleIdx = (midRow * (cols + 1) + leftOfCenterCol) * 2
        val baseX = (leftOfCenterCol.toFloat() / cols.toFloat()) * w
        assertTrue("Interior vertex left of center should shift left under convex magnification", verts[sampleIdx] < baseX)
    }

    @Test
    fun `computeRefractionMeshVertices uses smooth rounded-pill SDF normals at corners`() {
        val cols = 10
        val rows = 4
        val w = 320f
        val h = 56f
        val verts = FloatArray((cols + 1) * (rows + 1) * 2)
        computeRefractionMeshVertices(
            outVerts = verts,
            cols = cols,
            rows = rows,
            widthPx = w,
            heightPx = h,
            magnification = 1.06f,
            meniscusRefractPx = 5.0f,
            focusXFraction = 0.5f,
            focusStrength = 0.35f,
            isCircular = false,
            cornerRadiusPx = h * 0.5f
        )
        for (v in verts) {
            assertTrue("Rounded-pill SDF vertex must be finite, got $v", v.isFinite())
        }
        // Top-left interior corner (row=1, col=1) should show smooth diagonal displacement from rounded pill SDF
        val cIdx = (1 * (cols + 1) + 1) * 2
        val baseX = (1f / cols) * w
        val baseY = (1f / rows) * h
        assertTrue(
            "Top-left interior corner vertex should be displaced smoothly in both X and Y",
            verts[cIdx] != baseX && verts[cIdx + 1] != baseY
        )
    }

    @Test
    fun `backdropLayerState notifyContentUpdated emits without incrementing readyVersion`() {
        val state = BackdropLayerState()
        assertEquals(0, state.readyVersion)
        val emitted = runBlocking {
            val deferred = async(Dispatchers.Default) {
                withTimeoutOrNull(500L) {
                    state.contentUpdatedFlow.first()
                }
            }
            // Wait briefly for collector subscription on SharedFlow (replay = 0)
            delay(25L)
            state.notifyContentUpdated()
            deferred.await()
        }
        assertNotNull(emitted)
        assertEquals(0, state.readyVersion)
    }

    private fun verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop: Boolean) {
        var selectedIdx by mutableIntStateOf(0)
        var clearClicks = 0
        val backdropState = BackdropLayerState()

        composeTestRule.setContent {
            val backdropLayer = if (useLiveBackdrop) rememberGraphicsLayer() else null
            UniversalFilesTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.width(412.dp).height(220.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1E3A5F))
                            .then(
                                if (backdropLayer != null) {
                                    Modifier.drawWithContent {
                                        backdropLayer.record { this@drawWithContent.drawContent() }
                                        drawLayer(backdropLayer)
                                        backdropState.isReady = true
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    )
                    FloatingCapsuleNavigationBar(
                        tabs = tabs,
                        selectedIndex = selectedIdx,
                        hapticFeedbackEnabled = false,
                        animationsEnabled = true,
                        liquidGlassEnabled = true,
                        onTabSelected = { tab -> selectedIdx = tabs.indexOf(tab) },
                        onSwipeClearClick = { clearClicks++ },
                        backdropLayer = backdropLayer,
                        backdropOriginInRoot = if (backdropLayer != null) {
                            { Offset.Zero }
                        } else {
                            null
                        },
                        backdropState = backdropState,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        val density = composeTestRule.density
        val capsuleBounds = composeTestRule.onNodeWithTag("floating_nav_capsule")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val swipeBounds = composeTestRule.onNodeWithTag("nav_swipe_clear_button")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        composeTestRule.onNodeWithTag("nav_selection_indicator").assertIsDisplayed()

        // Identical navigation dimensions across every Android version
        assertEquals(66f, with(density) { capsuleBounds.height.toDp().value }, 1.0f)
        assertEquals(64f, with(density) { swipeBounds.height.toDp().value }, 1.0f)

        // All 5 tabs remain visible, accessible, tappable, and aligned with the moving disc
        tabs.forEachIndexed { idx, tab ->
            composeTestRule.onNodeWithTag("nav_${tab.route}")
                .assertIsDisplayed()
                .performClick()
            composeTestRule.waitForIdle()
            assertEquals(idx, selectedIdx)
            val tabBounds = composeTestRule.onNodeWithTag("nav_${tab.route}")
                .fetchSemanticsNode().boundsInRoot
            val indicatorBounds = composeTestRule.onNodeWithTag("nav_selection_indicator")
                .fetchSemanticsNode().boundsInRoot
            assertTrue(with(density) { tabBounds.width.toDp().value } >= 48f)
            assertTrue(with(density) { tabBounds.height.toDp().value } >= 48f)
            assertEquals(tabBounds.center.x, indicatorBounds.center.x, 2.0f)
        }

        // Return to HOME so the disc starts on index 0, then drag directly to FILES (index 3)
        composeTestRule.onNodeWithTag("nav_home").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, selectedIdx)
        val homeCenter = composeTestRule.onNodeWithTag("nav_home")
            .fetchSemanticsNode().boundsInRoot.center - capsuleBounds.topLeft
        val filesCenter = composeTestRule.onNodeWithTag("nav_files")
            .fetchSemanticsNode().boundsInRoot.center - capsuleBounds.topLeft
        composeTestRule.onNodeWithTag("floating_nav_capsule").performTouchInput {
            down(homeCenter)
            moveTo(filesCenter)
            up()
        }
        composeTestRule.waitForIdle()
        assertEquals(3, selectedIdx)

        composeTestRule.onNodeWithTag("nav_swipe_clear_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, clearClicks)
    }

    @Test
    @Config(sdk = [24], qualifiers = "w412dp-h915dp-xhdpi")
    fun `API 24 Android 7_0 uses CANVAS_OPTICAL fallback with zero crashes and full fidelity`() {
        assertFalse(LiquidGlassCapabilities.supportsLiveBackdropBlur(24))
        assertFalse(LiquidGlassCapabilities.supportsRuntimeShaders(24))
        assertEquals(LiquidGlassRenderTier.CANVAS_OPTICAL, LiquidGlassCapabilities.detect(24).tier)
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = false)
    }

    @Test
    @Config(sdk = [28], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `API 28 Android 9 uses CANVAS_OPTICAL fallback cleanly`() {
        assertEquals(LiquidGlassRenderTier.CANVAS_OPTICAL, LiquidGlassCapabilities.detect(28).tier)
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = false)
    }

    @Test
    @Config(sdk = [30], qualifiers = "w412dp-h915dp-420dpi")
    fun `API 30 Android 11 uses BITMAP_OPTICS_BACKDROP with live backdrop cleanly`() {
        assertFalse(LiquidGlassCapabilities.supportsLiveBackdropBlur(30))
        assertTrue(LiquidGlassCapabilities.supportsLiveBackdropCapture(30, isHardwareAccelerated = true))
        val profile = LiquidGlassCapabilities.detect(30, isHardwareAccelerated = true)
        assertEquals(LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP, profile.tier)
        assertTrue(profile.supportsLiveBackdrop)
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }

    @Test
    @Config(sdk = [30], qualifiers = "w412dp-h915dp-420dpi")
    fun `API 30 Android 11 degrades cleanly when live backdrop is unavailable`() {
        assertEquals(
            LiquidGlassRenderTier.CANVAS_OPTICAL,
            LiquidGlassCapabilities.resolveEffectiveTier(
                baseTier = LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
                hasLiveBackdrop = false,
                runtimeAgslFailed = false
            )
        )
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = false)
    }

    @Test
    @Config(sdk = [31], qualifiers = "w412dp-h915dp-420dpi")
    fun `API 31 Android 12 renders live backdrop safely without occluding active icons`() {
        assertFalse(LiquidGlassCapabilities.supportsRuntimeShaders(31))
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }

    @Test
    @Config(sdk = [32], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `API 32 Android 12L renders live backdrop safely without occluding active icons`() {
        assertFalse(LiquidGlassCapabilities.supportsRuntimeShaders(32))
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `API 33 Android 13 renders cleanly with live backdrop and survives recreation`() {
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
        assertNotNull(controller.get())
        controller.recreate()
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
    fun `API 34 Android 14 renders cleanly with live backdrop`() {
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxxhdpi")
    fun `API 36 Android 16 renders cleanly with live backdrop`() {
        verifyNavigationAndDimensionsOnCurrentApi(useLiveBackdrop = true)
    }

    @Test
    @Config(sdk = [30], qualifiers = "w360dp-h780dp-xxhdpi")
    fun `stripCapturer cancellation does not trip circuit breaker and records honest stats`() {
        LiquidGlassDiagnostics.resetForTests()
        val capturer = LiquidBackdropStripCapturer()
        assertEquals(0.20f, capturer.downscaleFactor, 0.001f)
        repeat(5) {
            capturer.recordCancellationForTestOrLifecycle()
        }
        assertFalse("Cancellations must never trip captureFailed circuit breaker", capturer.captureFailed)
        assertEquals(5, capturer.cancelledCaptureCount)
        assertEquals(null, LiquidGlassDiagnostics.state.value.lastRuntimeError)
        assertTrue(LiquidGlassDiagnostics.state.value.formatReport().contains("Strip Captures: 0 ok | 5 cancelled"))
        capturer.markNeedsRecapture()
        assertTrue(capturer.consumePendingRecapture())
        assertFalse(capturer.consumePendingRecapture())
    }

    @Test
    @Config(sdk = [30], qualifiers = "w360dp-h780dp-xxhdpi")
    fun `subBitmapCropCache reuses mutable bitmap across capture versions without reallocating`() {
        val src = Bitmap.createBitmap(200, 48, Bitmap.Config.ARGB_8888)
        src.eraseColor(0xFF1E3A5F.toInt())
        val cache = BitmapMeshOpticsScratch.SubBitmapCropCache()

        val first = cache.getOrCrop(source = src, version = 1, left = 0, top = 0, width = 100, height = 32)
        val second = cache.getOrCrop(source = src, version = 2, left = 20, top = 4, width = 100, height = 32)
        val third = cache.getOrCrop(source = src, version = 2, left = 20, top = 4, width = 100, height = 32)

        assertNotNull(first)
        assertTrue("Same crop dimensions must reuse exact Bitmap instance across versions", first === second)
        assertTrue("Identical crop version and rect must return cached Bitmap", second === third)
        assertEquals(1, cache.allocationCount)
    }

    @Test
    @Config(sdk = [30], qualifiers = "w360dp-h780dp-xxhdpi")
    fun `bitmapMeshOpticsScratch caches stationary vertices and recomputes when parameters change`() {
        val scratch = BitmapMeshOpticsScratch(cols = 10, rows = 4)
        scratch.ensureVertices(320f, 56f, 1.045f, 4.5f, 0.5f, 0.5f, 0f, 0f, false)
        scratch.ensureVertices(320f, 56f, 1.045f, 4.5f, 0.5f, 0.5f, 0f, 0f, false)
        scratch.ensureVertices(320f, 56f, 1.045f, 4.5f, 0.5f, 0.5f, 0.8f, 0f, false)
        assertEquals("Stationary inputs & zero-speed phase must skip recompute", 1, scratch.vertexRecomputeCount)

        scratch.ensureVertices(320f, 56f, 1.045f, 4.5f, 0.72f, 0.5f, 0f, 0f, false)
        assertEquals("Changed focusXFraction must recompute vertices", 2, scratch.vertexRecomputeCount)
    }
}
