package com.example

import com.example.model.GlassIntensity
import com.example.model.ThemeMode
import com.example.ui.components.FrameTimingAccumulator
import com.example.ui.components.GlassAccessibilityState
import com.example.ui.components.GlassBackdropStatus
import com.example.ui.components.GlassShaderStatus
import com.example.ui.components.LiquidGlassDiagnosticSnapshot
import com.example.ui.components.LiquidGlassDiagnostics
import com.example.ui.components.LiquidGlassLevel
import com.example.ui.components.LiquidGlassRenderTier
import com.example.ui.components.resolveGlassIntensityProfile
import com.example.ui.components.resolveLiquidGlassLevel
import com.example.ui.components.resolveLiquidGlassTierLabel
import com.example.ui.components.resolveRefractionStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiquidGlassRuntimeTest {

    @After
    fun tearDown() {
        LiquidGlassDiagnostics.resetForTests()
    }

    @Test
    fun `resolveLiquidGlassLevel honestly distinguishes FLAT FROSTED and LIQUID`() {
        val normalAccess = GlassAccessibilityState()
        val highContrastAccess = GlassAccessibilityState(systemContrast = 0.75f)

        // Toggle OFF -> FLAT
        assertEquals(
            LiquidGlassLevel.FLAT,
            resolveLiquidGlassLevel(
                liquidGlassEnabled = false,
                effectiveTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdropSample = true,
                accessibility = normalAccess,
                hardwareAccelerated = true
            ).first
        )

        // Software canvas -> FLAT
        assertEquals(
            LiquidGlassLevel.FLAT,
            resolveLiquidGlassLevel(
                liquidGlassEnabled = true,
                effectiveTier = LiquidGlassRenderTier.CANVAS_OPTICAL,
                hasLiveBackdropSample = false,
                accessibility = normalAccess,
                hardwareAccelerated = false
            ).first
        )

        // High contrast accessibility -> FROSTED (never claims full LIQUID)
        assertEquals(
            LiquidGlassLevel.FROSTED,
            resolveLiquidGlassLevel(
                liquidGlassEnabled = true,
                effectiveTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdropSample = true,
                accessibility = highContrastAccess,
                hardwareAccelerated = true
            ).first
        )

        // Tier 2 RenderEffect + BitmapMesh refraction -> LIQUID (while preserving real AGSL error)
        val hybridMeshResult = resolveLiquidGlassLevel(
            liquidGlassEnabled = true,
            effectiveTier = LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            hasLiveBackdropSample = true,
            accessibility = normalAccess,
            hardwareAccelerated = true,
            agslError = "compile failed",
            hasRefractionMesh = true
        )
        assertEquals(LiquidGlassLevel.LIQUID, hybridMeshResult.first)
        assertTrue(hybridMeshResult.second.contains("compile failed"))
        assertTrue(hybridMeshResult.second.contains("BitmapMesh"))

        // Tier 2 RenderEffect BEFORE BitmapMesh is ready -> honestly FROSTED until mesh arrives
        val blurOnlyResult = resolveLiquidGlassLevel(
            liquidGlassEnabled = true,
            effectiveTier = LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
            hasLiveBackdropSample = true,
            accessibility = normalAccess,
            hardwareAccelerated = true,
            agslError = "compile failed",
            hasRefractionMesh = false
        )
        assertEquals(LiquidGlassLevel.FROSTED, blurOnlyResult.first)
        assertTrue(blurOnlyResult.second.contains("compile failed"))

        // AGSL with live backdrop sample -> LIQUID
        assertEquals(
            LiquidGlassLevel.LIQUID,
            resolveLiquidGlassLevel(
                liquidGlassEnabled = true,
                effectiveTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdropSample = true,
                accessibility = normalAccess,
                hardwareAccelerated = true
            ).first
        )

        // AGSL ready and capturing first backdrop frame -> LIQUID (never misleadingly FROSTED)
        assertEquals(
            LiquidGlassLevel.LIQUID,
            resolveLiquidGlassLevel(
                liquidGlassEnabled = true,
                effectiveTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdropSample = false,
                accessibility = normalAccess,
                hardwareAccelerated = true
            ).first
        )

        // Android 10-11 live cropped strip + drawBitmapMesh refraction -> LIQUID
        assertEquals(
            LiquidGlassLevel.LIQUID,
            resolveLiquidGlassLevel(
                liquidGlassEnabled = true,
                effectiveTier = LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
                hasLiveBackdropSample = true,
                accessibility = normalAccess,
                hardwareAccelerated = true
            ).first
        )

        // Canvas optical fallback while capture retries automatically -> FROSTED
        val fallbackResult = resolveLiquidGlassLevel(
            liquidGlassEnabled = true,
            effectiveTier = LiquidGlassRenderTier.CANVAS_OPTICAL,
            hasLiveBackdropSample = false,
            accessibility = normalAccess,
            hardwareAccelerated = true,
            bitmapCaptureFailed = true
        )
        assertEquals(LiquidGlassLevel.FROSTED, fallbackResult.first)
        assertTrue(fallbackResult.second.contains("retrying automatically"))
    }

    @Test
    fun `tier labels and refraction status accurately reflect active optical pipeline`() {
        assertEquals(
            "Tier 1 — AGSL GPU Shader",
            resolveLiquidGlassTierLabel(LiquidGlassRenderTier.AGSL_SHADER)
        )
        assertEquals(
            "Tier 2 — RenderEffect + BitmapMesh",
            resolveLiquidGlassTierLabel(LiquidGlassRenderTier.RENDER_EFFECT_BLUR, hasRefractionMesh = true)
        )
        assertEquals(
            "Tier 2 — RenderEffect Hybrid",
            resolveLiquidGlassTierLabel(LiquidGlassRenderTier.RENDER_EFFECT_BLUR, hasRefractionMesh = false)
        )
        assertEquals(
            "Tier 3 — BitmapMesh Optical",
            resolveLiquidGlassTierLabel(LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP)
        )
        assertTrue(
            resolveRefractionStatus(
                liquidGlassEnabled = true,
                effectiveTier = LiquidGlassRenderTier.RENDER_EFFECT_BLUR,
                hasLiveBackdropSample = true,
                hasRefractionMesh = true
            ).contains("BitmapMesh")
        )
        assertTrue(
            resolveRefractionStatus(
                liquidGlassEnabled = false,
                effectiveTier = LiquidGlassRenderTier.AGSL_SHADER,
                hasLiveBackdropSample = true
            ).contains("Inactive")
        )
    }

    @Test
    fun `resolveGlassIntensityProfile scales blur refraction chroma and tint cleanly`() {
        val subtle = resolveGlassIntensityProfile(GlassIntensity.SUBTLE)
        val balanced = resolveGlassIntensityProfile(GlassIntensity.BALANCED)
        val liquid = resolveGlassIntensityProfile(GlassIntensity.LIQUID)

        assertTrue(liquid.agslCapsuleBlurDp < balanced.agslCapsuleBlurDp)
        assertTrue(balanced.agslCapsuleBlurDp < subtle.agslCapsuleBlurDp)
        assertTrue(liquid.refractionScale > balanced.refractionScale)
        assertTrue(balanced.refractionScale > subtle.refractionScale)
        assertTrue(liquid.chromaScale > balanced.chromaScale)
        assertTrue(balanced.chromaScale > subtle.chromaScale)
        assertTrue(liquid.amoledTintAlpha < balanced.amoledTintAlpha)
        assertTrue(balanced.amoledTintAlpha < subtle.amoledTintAlpha)
    }

    @Test
    fun `frame timing accumulator measures 120Hz cadence and ignores paused outliers`() {
        val acc = FrameTimingAccumulator(60)
        // 20 frames at ~120 Hz (8.33 ms) plus one huge 450 ms background pause outlier
        repeat(20) { acc.recordFrameDeltaNs(8_333_333L) }
        acc.recordFrameDeltaNs(450_000_000L)

        val metrics = acc.snapshot()
        assertNotNull(metrics)
        assertEquals(20, metrics!!.sampleCount)
        assertEquals(120f, metrics.measuredFps, 1.0f)
        assertEquals(8.33f, metrics.avgFrameMs, 0.1f)
        assertEquals(8.33f, metrics.p95FrameMs, 0.1f)
    }

    @Test
    fun `diagnostic report never fabricates FPS and includes all required fields`() {
        val unsampled = LiquidGlassDiagnosticSnapshot(
            gpuVendor = "Qualcomm",
            gpuRenderer = "Adreno (TM) 618",
            graphicsApi = "OpenGL ES 3.2",
            hardwareAccelerated = true,
            agslShaderStatus = GlassShaderStatus.UNSUPPORTED_API,
            backdropStatus = GlassBackdropStatus.SAMPLING_OK,
            backdropSizePx = "270×44",
            activeRenderTier = LiquidGlassRenderTier.BITMAP_OPTICS_BACKDROP,
            activeTierLabel = "Tier 3 — BitmapMesh Optical",
            refractionStatus = "Active (BitmapMesh curved meniscus refraction)",
            activeGlassLevel = LiquidGlassLevel.LIQUID,
            fallbackReason = "Using Android <=11 cropped live backdrop + blur + drawBitmapMesh refraction",
            lastRuntimeError = "PROBE: simulated log check",
            liquidGlassEnabled = true,
            glassIntensity = GlassIntensity.LIQUID,
            themeMode = ThemeMode.AMOLED
        ).formatReport()

        assertTrue(unsampled.contains("Adreno (TM) 618"))
        assertTrue(unsampled.contains("Active Glass Level: LIQUID"))
        assertTrue(unsampled.contains("Active Rendering Tier: Tier 3 — BitmapMesh Optical"))
        assertTrue(unsampled.contains("Active Engine Tier: BITMAP_OPTICS_BACKDROP"))
        assertTrue(unsampled.contains("Refraction Status: Active (BitmapMesh curved meniscus refraction)"))
        assertTrue(unsampled.contains("Backdrop Sampling: Sampling OK (270×44)"))
        assertTrue(unsampled.contains("Last Runtime Error: PROBE: simulated log check"))
        assertTrue(unsampled.contains("Not measured yet"))
        assertTrue(unsampled.contains("Liquid Glass Toggle: ON"))
    }
}
