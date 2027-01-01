package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val OPTICS_LOG_TAG = "LiquidGlass"

/**
 * Immutable snapshot of a live cropped & blurred backdrop region captured directly from
 * the content behind Liquid Glass controls on Android 7.0–11 (API 24–30).
 */
@Stable
class LiquidBackdropSnapshot(
    val bitmap: Bitmap,
    val originInRoot: Offset,
    val scale: Float,
    val fullWidthPx: Float,
    val fullHeightPx: Float,
    val version: Int
)

/**
 * Real-time cropped backdrop capture & optical processing engine for Android 11 (API 30) and
 * older compatible devices where API 31+ `RenderEffect` and API 33+ `RuntimeShader` do not exist.
 *
 * Pipeline (zero RenderScript dependency, zero full-screen readback, hardware-bitmap safe):
 *  1. Captures only the compact bottom strip behind the floating capsule/buttons into a reusable
 *     `1/4`-resolution [GraphicsLayer] (e.g. `~270 × 45` px — ~16× fewer pixels than full screen).
 *  2. Converts via `toImageBitmap()` → safe `ARGB_8888` copy (handles `Bitmap.Config.HARDWARE`
 *     Coil thumbnails without crashing).
 *  3. Runs a fast zero-allocation 2-pass separable Gaussian/box blur + vibrance lift on
 *     `Dispatchers.Default`, publishing into double-buffered bitmaps so the UI thread stays smooth.
 *  4. Draws the real blurred backdrop through GPU-accelerated `Canvas.drawBitmapMesh()` with
 *     convex lens magnification, water-drop meniscus edge bending, and subtle R/B chromatic rim split.
 */
@Stable
class LiquidBackdropStripCapturer(
    val downscaleFactor: Float = 0.25f,
    private val blurRadius: Int = 3,
    private val vibrance: Float = 1.18f
) {
    var snapshot by mutableStateOf<LiquidBackdropSnapshot?>(null)
        private set

    var captureFailed by mutableStateOf(false)
        private set

    private var consecutiveFailures = 0
    private var versionCounter = 0
    private var lastCaptureTimeNs = 0L

    // Double-buffered ARGB_8888 output bitmaps so draw threads never read a mutating buffer
    private var frontBitmap: Bitmap? = null
    private var backBitmap: Bitmap? = null
    private var srcPixels: IntArray = IntArray(0)
    private var scratchPixels: IntArray = IntArray(0)
    private var dstPixels: IntArray = IntArray(0)

    /**
     * Captures a compact cropped strip of [sourceLayer] covering `[stripTopInRoot..stripBottomInRoot]`
     * and processes the real Gaussian blur + vibrance lift off the main thread.
     *
     * Must be invoked on the UI coroutine context (`toImageBitmap()` interacts with RenderNode).
     */
    suspend fun captureStripIfNeeded(
        sourceLayer: GraphicsLayer,
        sourceState: BackdropLayerState,
        sourceOriginInRoot: Offset,
        stripLayer: GraphicsLayer,
        stripTopInRoot: Float,
        stripLeftInRoot: Float,
        stripWidthPx: Float,
        stripHeightPx: Float,
        density: Density,
        layoutDirection: LayoutDirection,
        force: Boolean = false
    ) {
        if (captureFailed) return
        if (sourceLayer.isReleased || stripLayer.isReleased) return
        if (!sourceState.isReady || sourceState.isRecording) return
        if (sourceLayer.size.width <= 0 || sourceLayer.size.height <= 0) return
        if (stripWidthPx < 8f || stripHeightPx < 8f) return
        if (!sourceOriginInRoot.x.isFinite() || !sourceOriginInRoot.y.isFinite()) return

        val nowNs = System.nanoTime()
        val minIntervalNs = 28_000_000L // ~35 Hz live backdrop refresh (lens mesh runs at full 60–120 Hz)
        if (!force && lastCaptureTimeNs != 0L && (nowNs - lastCaptureTimeNs) < minIntervalNs) {
            return
        }

        val smallW = (stripWidthPx * downscaleFactor).roundToInt().coerceIn(16, 320)
        val smallH = (stripHeightPx * downscaleFactor).roundToInt().coerceIn(12, 160)
        val actualScaleX = smallW / stripWidthPx
        val actualScaleY = smallH / stripHeightPx
        val offsetX = sourceOriginInRoot.x - stripLeftInRoot
        val offsetY = sourceOriginInRoot.y - stripTopInRoot

        val capturedBitmap = try {
            stripLayer.record(
                density = density,
                layoutDirection = layoutDirection,
                size = IntSize(smallW, smallH)
            ) {
                scale(
                    scaleX = actualScaleX,
                    scaleY = actualScaleY,
                    pivot = Offset.Zero
                ) {
                    translate(left = offsetX, top = offsetY) {
                        drawLayer(sourceLayer)
                    }
                }
            }
            val img = stripLayer.toImageBitmap()
            val raw = img.asAndroidBitmap()
            if (raw.width <= 0 || raw.height <= 0) {
                null
            } else if (raw.config == Bitmap.Config.HARDWARE || raw.config != Bitmap.Config.ARGB_8888) {
                raw.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                raw
            }
        } catch (err: Throwable) {
            handleFailure("strip capture failed", err)
            return
        }

        if (capturedBitmap == null || capturedBitmap.isRecycled) {
            handleFailure("strip capture returned null bitmap", null)
            return
        }

        val bw = capturedBitmap.width
        val bh = capturedBitmap.height
        val pixelCount = bw * bh
        val requiredOut = ensureBackBuffer(bw, bh)
        if (srcPixels.size < pixelCount) {
            srcPixels = IntArray(pixelCount)
            scratchPixels = IntArray(pixelCount)
            dstPixels = IntArray(pixelCount)
        }

        val outBitmap = try {
            withContext(Dispatchers.Default) {
                capturedBitmap.getPixels(srcPixels, 0, bw, 0, 0, bw, bh)
                fastSeparableBlurArgb(
                    src = srcPixels,
                    dst = dstPixels,
                    scratch = scratchPixels,
                    width = bw,
                    height = bh,
                    radius = blurRadius,
                    vibrance = vibrance,
                    passes = 2
                )
                requiredOut.setPixels(dstPixels, 0, bw, 0, 0, bw, bh)
                requiredOut
            }
        } catch (err: Throwable) {
            handleFailure("strip blur processing failed", err)
            return
        } finally {
            // Do not recycle if Compose owns the ImageBitmap backing buffer; recycle only copies
            if (capturedBitmap.isMutable.not() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Safe no-op: copied non-mutable software bitmaps are GC'd cleanly without double-recycle risk
            }
        }

        // Swap double buffers cleanly on the UI thread
        val previousFront = frontBitmap
        frontBitmap = outBitmap
        backBitmap = previousFront
        consecutiveFailures = 0
        lastCaptureTimeNs = nowNs
        versionCounter++
        snapshot = LiquidBackdropSnapshot(
            bitmap = outBitmap,
            originInRoot = Offset(stripLeftInRoot, stripTopInRoot),
            scale = actualScaleX,
            fullWidthPx = stripWidthPx,
            fullHeightPx = stripHeightPx,
            version = versionCounter
        )
        if (versionCounter == 1) {
            LiquidGlassDiagnostics.recordBackdropSample(
                status = GlassBackdropStatus.SAMPLING_OK,
                widthPx = outBitmap.width,
                heightPx = outBitmap.height
            )
        }
    }

    private fun ensureBackBuffer(width: Int, height: Int): Bitmap {
        val current = backBitmap
        if (current != null && !current.isRecycled && current.width == width && current.height == height) {
            return current
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            backBitmap = it
        }
    }

    private fun handleFailure(reason: String, err: Throwable?) {
        consecutiveFailures++
        if (consecutiveFailures == 1) {
            Log.w(OPTICS_LOG_TAG, "Android <=11 backdrop optics: $reason (attempt $consecutiveFailures)", err)
            LiquidGlassDiagnostics.recordRuntimeError("stripCapture", err)
        }
        if (consecutiveFailures >= 3) {
            captureFailed = true
            Log.w(OPTICS_LOG_TAG, "Android <=11 backdrop optics switched to CANVAS_OPTICAL fallback after repeated failures")
            LiquidGlassDiagnostics.recordBackdropSample(
                status = GlassBackdropStatus.FAILED,
                error = "$reason (after 3 attempts)"
            )
        }
    }

    fun reset() {
        snapshot = null
        captureFailed = false
        consecutiveFailures = 0
        lastCaptureTimeNs = 0L
        frontBitmap = null
        backBitmap = null
    }
}

/**
 * Pure Kotlin multi-pass separable box blur approximating a true Gaussian kernel with
 * luminance-preserving vibrance & slight shadow lift for OLED Liquid Glass clarity.
 * Zero allocations inside the inner loop; 100% unit-testable on JVM.
 */
internal fun fastSeparableBlurArgb(
    src: IntArray,
    dst: IntArray,
    scratch: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    vibrance: Float = 1.16f,
    passes: Int = 2
) {
    val total = width * height
    if (width <= 0 || height <= 0 || src.size < total || dst.size < total || scratch.size < total) return
    val safeRadius = radius.coerceIn(0, min(width, height) - 1)
    if (safeRadius == 0) {
        System.arraycopy(src, 0, dst, 0, total)
        return
    }

    // Copy src -> dst for in-place ping-pong blur passes
    System.arraycopy(src, 0, dst, 0, total)
    val kernelSize = safeRadius * 2 + 1

    repeat(passes.coerceIn(1, 3)) {
        // Horizontal pass: dst -> scratch
        for (y in 0 until height) {
            val rowOffset = y * width
            var rSum = 0
            var gSum = 0
            var bSum = 0
            var aSum = 0

            // Seed sliding window with clamped left edge
            for (k in -safeRadius..safeRadius) {
                val sx = k.coerceIn(0, width - 1)
                val px = dst[rowOffset + sx]
                aSum += (px ushr 24) and 0xFF
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }

            for (x in 0 until width) {
                val aOut = aSum / kernelSize
                val rOut = rSum / kernelSize
                val gOut = gSum / kernelSize
                val bOut = bSum / kernelSize
                scratch[rowOffset + x] = (aOut shl 24) or (rOut shl 16) or (gOut shl 8) or bOut

                val removeX = (x - safeRadius).coerceIn(0, width - 1)
                val addX = (x + safeRadius + 1).coerceIn(0, width - 1)
                val pRem = dst[rowOffset + removeX]
                val pAdd = dst[rowOffset + addX]

                aSum += ((pAdd ushr 24) and 0xFF) - ((pRem ushr 24) and 0xFF)
                rSum += ((pAdd ushr 16) and 0xFF) - ((pRem ushr 16) and 0xFF)
                gSum += ((pAdd ushr 8) and 0xFF) - ((pRem ushr 8) and 0xFF)
                bSum += (pAdd and 0xFF) - (pRem and 0xFF)
            }
        }

        // Vertical pass: scratch -> dst
        for (x in 0 until width) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            var aSum = 0

            for (k in -safeRadius..safeRadius) {
                val sy = k.coerceIn(0, height - 1)
                val px = scratch[sy * width + x]
                aSum += (px ushr 24) and 0xFF
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }

            for (y in 0 until height) {
                val aOut = aSum / kernelSize
                val rOut = rSum / kernelSize
                val gOut = gSum / kernelSize
                val bOut = bSum / kernelSize
                dst[y * width + x] = (aOut shl 24) or (rOut shl 16) or (gOut shl 8) or bOut

                val removeY = (y - safeRadius).coerceIn(0, height - 1)
                val addY = (y + safeRadius + 1).coerceIn(0, height - 1)
                val pRem = scratch[removeY * width + x]
                val pAdd = scratch[addY * width + x]

                aSum += ((pAdd ushr 24) and 0xFF) - ((pRem ushr 24) and 0xFF)
                rSum += ((pAdd ushr 16) and 0xFF) - ((pRem ushr 16) and 0xFF)
                gSum += ((pAdd ushr 8) and 0xFF) - ((pRem ushr 8) and 0xFF)
                bSum += (pAdd and 0xFF) - (pRem and 0xFF)
            }
        }
    }

    // Apply gentle vibrance boost so blurred colors breathe visibly through frosted glass
    if (abs(vibrance - 1f) > 0.01f) {
        val sat = vibrance.coerceIn(0.6f, 1.6f)
        for (i in 0 until total) {
            val px = dst[i]
            val a = (px ushr 24) and 0xFF
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val nr = (luma + (r - luma) * sat).roundToInt().coerceIn(0, 255)
            val ng = (luma + (g - luma) * sat).roundToInt().coerceIn(0, 255)
            val nb = (luma + (b - luma) * sat).roundToInt().coerceIn(0, 255)
            dst[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
    }
}

/**
 * Pure Kotlin optical vertex mesh builder for GPU-accelerated `Canvas.drawBitmapMesh()`.
 *
 * Computes destination vertex positions that produce:
 *  - Subtle convex radial magnification across the glass interior (stronger on the selection disc).
 *  - Water-drop meniscus curvature pulling pixels gently inward near the rounded perimeter.
 *  - Slight dynamic focal swell tracking the active tab / drag pointer / motion energy.
 *  - Zero edge tearing: outer ring vertices remain strictly beyond or flush with `[0..width] × [0..height]`.
 */
internal fun computeRefractionMeshVertices(
    outVerts: FloatArray,
    cols: Int,
    rows: Int,
    widthPx: Float,
    heightPx: Float,
    magnification: Float = 1.045f,
    meniscusRefractPx: Float = 4.5f,
    focusXFraction: Float = 0.5f,
    focusStrength: Float = 0.0f,
    motionWavePhase: Float = 0f,
    motionSpeed: Float = 0f,
    isCircular: Boolean = false
) {
    val safeCols = cols.coerceAtLeast(2)
    val safeRows = rows.coerceAtLeast(2)
    val needed = (safeCols + 1) * (safeRows + 1) * 2
    if (outVerts.size < needed || widthPx <= 1f || heightPx <= 1f) return

    val halfW = widthPx * 0.5f
    val halfH = heightPx * 0.5f
    val focusX = widthPx * focusXFraction.coerceIn(0f, 1f)
    val magDelta = (magnification - 1f).coerceIn(0f, 0.25f)
    val safeRefract = meniscusRefractPx.coerceIn(0f, min(halfW, halfH) * 0.45f)
    val safeSpeed = motionSpeed.coerceIn(0f, 1f)

    // Small outward bleed keeps outer clip edges 100% covered during inward/outward lens bending
    val edgeBleed = max(safeRefract * 0.65f, 2f)

    var idx = 0
    for (r in 0..safeRows) {
        val v = r.toFloat() / safeRows.toFloat()
        val baseY = v * heightPx
        val ny = (baseY - halfH) / max(halfH, 1f)

        for (c in 0..safeCols) {
            val u = c.toFloat() / safeCols.toFloat()
            val baseX = u * widthPx
            val nx = (baseX - halfW) / max(halfW, 1f)

            val isOuterBoundary = r == 0 || r == safeRows || c == 0 || c == safeCols
            if (isOuterBoundary) {
                // Push outer perimeter outward cleanly so clipping never exposes empty corners
                outVerts[idx++] = when (c) {
                    0 -> -edgeBleed
                    safeCols -> widthPx + edgeBleed
                    else -> baseX
                }
                outVerts[idx++] = when (r) {
                    0 -> -edgeBleed
                    safeRows -> heightPx + edgeBleed
                    else -> baseY
                }
            } else {
                // Distance from center in normalized elliptical/circular coordinates
                val radial = sqrt(nx * nx + ny * ny).coerceIn(0f, 1.5f)
                // Convex whole-surface magnification (expands center source pixels outward)
                val centerMag = magDelta * (1f - (radial * 0.42f).coerceAtMost(0.85f))
                var dx = (baseX - halfW) * centerMag
                var dy = (baseY - halfH) * centerMag

                // Subtle focal swell tracking active tab / dragged droplet
                if (focusStrength > 0.01f) {
                    val fdx = baseX - focusX
                    val fdy = baseY - halfH
                    val fNormX = fdx / max(halfH * 1.45f, 1f)
                    val fNormY = fdy / max(halfH * 1.15f, 1f)
                    val fDistSq = fNormX * fNormX + fNormY * fNormY
                    val fField = kotlin.math.exp(-fDistSq) * focusStrength * 0.045f
                    dx += fdx * fField
                    dy += fdy * fField
                }

                // Water-drop meniscus edge bending (stronger near rounded border & corners)
                val edgeDistX = 1f - abs(nx)
                val edgeDistY = 1f - abs(ny)
                val minEdge = if (isCircular) {
                    (1f - radial).coerceIn(0f, 1f)
                } else {
                    min(edgeDistX, edgeDistY).coerceIn(0f, 1f)
                }
                val edgeBand = (1f - (minEdge / 0.42f).coerceIn(0f, 1f))
                val meniscusWeight = edgeBand * edgeBand
                val len = max(sqrt(nx * nx + ny * ny), 0.0001f)
                val wave = if (safeSpeed > 0.02f) {
                    1f + 0.25f * safeSpeed * kotlin.math.sin(u * 6.283185f + motionWavePhase)
                } else {
                    1f
                }
                dx += (nx / len) * safeRefract * meniscusWeight * wave
                dy += (ny / len) * safeRefract * meniscusWeight * wave

                outVerts[idx++] = (baseX + dx).let { if (it.isFinite()) it else baseX }
                outVerts[idx++] = (baseY + dy).let { if (it.isFinite()) it else baseY }
            }
        }
    }
}

/**
 * Reusable zero-allocation scratch state for GPU `drawBitmapMesh` Liquid Glass rendering
 * across Android 7–11 (API 24–30) and fallback paths.
 */
internal class BitmapMeshOpticsScratch(
    val cols: Int = 14,
    val rows: Int = 6
) {
    val verts: FloatArray = FloatArray((cols + 1) * (rows + 1) * 2)
    val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val chromaPaintRed: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0.28f, 0f
                )
            )
        )
    }
    val chromaPaintBlue: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0.35f, 0f, 0f, 0f,
                    0f, 0f, 1f, 0f, 0f,
                    0f, 0f, 0f, 0.32f, 0f
                )
            )
        )
    }
    val croppedSubRect: AndroidRect = AndroidRect()
    val destRect: RectF = RectF()
    val innerChromaHolePath: Path = Path()
    val subBitmapCache = SubBitmapCropCache()

    class SubBitmapCropCache {
        var bitmap: Bitmap? = null
        var lastVersion: Int = -1
        var lastSrcLeft: Int = -1
        var lastSrcTop: Int = -1
        var lastSrcW: Int = -1
        var lastSrcH: Int = -1

        fun getOrCrop(
            source: Bitmap,
            version: Int,
            left: Int,
            top: Int,
            width: Int,
            height: Int
        ): Bitmap? {
            if (source.isRecycled || width <= 0 || height <= 0) return null
            val safeL = left.coerceIn(0, max(source.width - 1, 0))
            val safeT = top.coerceIn(0, max(source.height - 1, 0))
            val safeW = width.coerceIn(1, source.width - safeL)
            val safeH = height.coerceIn(1, source.height - safeT)
            val existing = bitmap
            if (existing != null &&
                !existing.isRecycled &&
                lastVersion == version &&
                lastSrcLeft == safeL &&
                lastSrcTop == safeT &&
                lastSrcW == safeW &&
                lastSrcH == safeH
            ) {
                return existing
            }
            return runCatching {
                Bitmap.createBitmap(source, safeL, safeT, safeW, safeH).also { cropped ->
                    bitmap = cropped
                    lastVersion = version
                    lastSrcLeft = safeL
                    lastSrcTop = safeT
                    lastSrcW = safeW
                    lastSrcH = safeH
                }
            }.getOrNull()
        }
    }
}

/**
 * Draws a real cropped, Gaussian-blurred, optically magnified & meniscus-refracted region of
 * [snapshot] directly onto the current Compose [DrawScope] using GPU-accelerated `drawBitmapMesh`.
 *
 * Also adds a delicate offset R/B chromatic dispersion pass restricted strictly to the curved outer
 * meniscus rim band when [chromaPx] > 0 so the center stays crystal-clear.
 */
internal fun DrawScope.drawRefractedBackdropMesh(
    snapshot: LiquidBackdropSnapshot,
    surfaceOriginInRoot: Offset,
    scratch: BitmapMeshOpticsScratch,
    magnification: Float = 1.045f,
    meniscusRefractPx: Float = 5f,
    chromaPx: Float = 1.6f,
    focusXFraction: Float = 0.5f,
    focusStrength: Float = 0.0f,
    motionWavePhase: Float = 0f,
    motionSpeed: Float = 0f,
    isCircular: Boolean = false,
    alpha: Float = 1f,
    cornerRadiusPx: Float = 0f,
    rimBandPx: Float = 12f,
    clipToPath: Path? = null
) {
    val srcBmp = snapshot.bitmap
    if (srcBmp.isRecycled || size.width < 2f || size.height < 2f) return
    val scale = snapshot.scale.coerceAtLeast(0.05f)

    // Map this surface's root coordinates into the cropped downscaled backdrop bitmap
    val srcLeftF = (surfaceOriginInRoot.x - snapshot.originInRoot.x) * scale
    val srcTopF = (surfaceOriginInRoot.y - snapshot.originInRoot.y) * scale
    val srcWidthF = size.width * scale
    val srcHeightF = size.height * scale

    val cropL = srcLeftF.roundToInt().coerceIn(0, max(srcBmp.width - 1, 0))
    val cropT = srcTopF.roundToInt().coerceIn(0, max(srcBmp.height - 1, 0))
    val cropW = srcWidthF.roundToInt().coerceIn(1, srcBmp.width - cropL)
    val cropH = srcHeightF.roundToInt().coerceIn(1, srcBmp.height - cropT)

    val cropped = scratch.subBitmapCache.getOrCrop(
        source = srcBmp,
        version = snapshot.version,
        left = cropL,
        top = cropT,
        width = cropW,
        height = cropH
    ) ?: return

    computeRefractionMeshVertices(
        outVerts = scratch.verts,
        cols = scratch.cols,
        rows = scratch.rows,
        widthPx = size.width,
        heightPx = size.height,
        magnification = magnification,
        meniscusRefractPx = meniscusRefractPx,
        focusXFraction = focusXFraction,
        focusStrength = focusStrength,
        motionWavePhase = motionWavePhase,
        motionSpeed = motionSpeed,
        isCircular = isCircular
    )

    scratch.paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()

    val drawChromaEdgeOnly = clipToPath == null &&
        chromaPx > 0.25f &&
        rimBandPx > 1f &&
        size.width > rimBandPx * 2.5f &&
        size.height > rimBandPx * 2.5f

    if (drawChromaEdgeOnly && clipToPath == null) {
        val effCorner = if (isCircular) {
            min(size.width, size.height) * 0.5f
        } else {
            (if (cornerRadiusPx > 0f) cornerRadiusPx else min(size.width, size.height) * 0.5f)
                .coerceAtMost(min(size.width, size.height) * 0.5f)
        }
        val innerCorner = (effCorner - rimBandPx).coerceAtLeast(1f)
        scratch.innerChromaHolePath.reset()
        scratch.innerChromaHolePath.addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = rimBandPx,
                top = rimBandPx,
                right = size.width - rimBandPx,
                bottom = size.height - rimBandPx,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(innerCorner, innerCorner)
            )
        )
    }

    val drawMesh: (AndroidCanvas) -> Unit = { canvas ->
        canvas.drawBitmapMesh(
            cropped,
            scratch.cols,
            scratch.rows,
            scratch.verts,
            0,
            null,
            0,
            scratch.paint
        )
        // Subtle chromatic dispersion split restricted strictly to the curved outer meniscus rim
        if (drawChromaEdgeOnly) {
            val saved = canvas.save()
            if (clipToPath == null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    canvas.clipOutPath(scratch.innerChromaHolePath.asAndroidPath())
                } else {
                    @Suppress("DEPRECATION")
                    canvas.clipPath(
                        scratch.innerChromaHolePath.asAndroidPath(),
                        android.graphics.Region.Op.DIFFERENCE
                    )
                }
            }
            canvas.save()
            canvas.translate(-chromaPx, -chromaPx * 0.22f)
            canvas.drawBitmapMesh(
                cropped,
                scratch.cols,
                scratch.rows,
                scratch.verts,
                0,
                null,
                0,
                scratch.chromaPaintBlue
            )
            canvas.restore()

            canvas.save()
            canvas.translate(chromaPx, chromaPx * 0.22f)
            canvas.drawBitmapMesh(
                cropped,
                scratch.cols,
                scratch.rows,
                scratch.verts,
                0,
                null,
                0,
                scratch.chromaPaintRed
            )
            canvas.restore()
            canvas.restoreToCount(saved)
        }
    }

    if (clipToPath != null) {
        clipPath(clipToPath) {
            drawIntoCanvas { canvas ->
                drawMesh(canvas.nativeCanvas)
            }
        }
    } else {
        drawIntoCanvas { canvas ->
            drawMesh(canvas.nativeCanvas)
        }
    }
}
