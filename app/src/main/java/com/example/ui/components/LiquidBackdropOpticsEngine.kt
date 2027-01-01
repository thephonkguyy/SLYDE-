package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect as AndroidRect
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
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
 * Tuned for mid-range 60 Hz GPUs such as Qualcomm Adreno 612 (480 DPI):
 *  1. Single-flight [Mutex] (`tryLock`) guarantees concurrent scroll/layout triggers never cancel
 *     an active capture or corrupt shared pixel/bitmap buffers.
 *  2. Properly rethrows [CancellationException] so normal coroutine lifecycle cancellation never
 *     increments failure counts, logs bogus runtime errors, or trips the 3-strike fallback.
 *  3. Captures at `0.20×` scale capped to `200×48` px (~45% less readback/blur/upload bandwidth
 *     than `267×60` while keeping identical perceived frosted glass softness).
 *  4. Recycles temporary `HARDWARE`-to-`ARGB_8888` copies immediately in `finally` (never
 *     recycling Compose-owned `ImageBitmap` buffers).
 *  5. Runs a fused integer fixed-point 2-pass separable box blur + vibrance lift on
 *     `Dispatchers.Default` into double-buffered `ARGB_8888` output bitmaps.
 *  6. Draws via a single GPU-accelerated `Canvas.drawBitmapMesh()` pass using reused crop bitmaps
 *     and cached vertex coordinates, eliminating redundant `clipOutPath` + `ColorMatrix` passes.
 */
@Stable
class LiquidBackdropStripCapturer(
    val downscaleFactor: Float = 0.20f,
    private val blurRadius: Int = 2,
    private val vibrance: Float = 1.18f
) {
    var snapshot by mutableStateOf<LiquidBackdropSnapshot?>(null)
        private set

    var captureFailed by mutableStateOf(false)
        private set

    var captureCount: Int = 0
        private set

    var cancelledCaptureCount: Int = 0
        private set

    var skippedCaptureCount: Int = 0
        private set

    var lastCaptureDurationMs: Float = 0f
        private set

    private var totalCaptureDurationMs: Float = 0f
    private var consecutiveFailures = 0
    private var versionCounter = 0
    private var lastCaptureTimeNs = 0L
    private var nextRetryAfterNs = 0L

    // Single-flight guard preventing overlapping captures from corrupting shared pixel arrays
    private val captureMutex = Mutex()

    // Track whether a caller requested a capture while another was in flight
    @Volatile
    private var pendingRecapture: Boolean = false

    // Double-buffered ARGB_8888 output bitmaps so draw threads never read a mutating buffer
    private var frontBitmap: Bitmap? = null
    private var backBitmap: Bitmap? = null
    private var srcPixels: IntArray = IntArray(0)
    private var scratchPixels: IntArray = IntArray(0)
    private var dstPixels: IntArray = IntArray(0)

    /** Returns true and clears the flag if another capture request arrived during the last run. */
    fun consumePendingRecapture(): Boolean {
        val hadPending = pendingRecapture
        pendingRecapture = false
        return hadPending
    }

    /**
     * Marks the cached snapshot stale for the next frame (e.g., on `ON_STOP` / resume) WITHOUT
     * clearing [snapshot], so Liquid Glass never flashes black or transparent while resuming.
     */
    fun markNeedsRecapture() {
        lastCaptureTimeNs = 0L
        nextRetryAfterNs = 0L
        consecutiveFailures = 0
        captureFailed = false
        pendingRecapture = true
    }

    /**
     * Captures a compact cropped strip of [sourceLayer] covering `[stripTopInRoot..stripBottomInRoot]`
     * and processes the real Gaussian blur + vibrance lift off the main thread.
     *
     * Must be invoked on the UI coroutine context (`toImageBitmap()` interacts with RenderNode).
     * Returns `true` if a new snapshot was published, `false` if skipped or failed safely.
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
        force: Boolean = false,
        isMorphing: Boolean = false
    ): Boolean {
        val nowNs = System.nanoTime()
        // Never permanently kill live refraction after transient emulator/startup hiccups —
        // retry automatically on an exponential backoff (1.5s -> 3s -> 6s).
        if (captureFailed && nowNs < nextRetryAfterNs) return false
        if (sourceLayer.isReleased || stripLayer.isReleased) return false
        if (!sourceState.isReady || sourceState.isRecording) return false
        if (sourceLayer.size.width <= 0 || sourceLayer.size.height <= 0) return false
        if (stripWidthPx < 8f || stripHeightPx < 8f) return false
        if (!sourceOriginInRoot.x.isFinite() || !sourceOriginInRoot.y.isFinite()) return false

        // ~20 Hz live backdrop refresh during scroll; ~14 Hz during active 60 Hz morph so UI/GPU
        // frame pacing stays locked at 60 Hz while selection lens, mesh & highlights stay 60 Hz.
        val minIntervalNs = if (isMorphing) 72_000_000L else 48_000_000L
        if (!force && !captureFailed && lastCaptureTimeNs != 0L && (nowNs - lastCaptureTimeNs) < minIntervalNs) {
            skippedCaptureCount++
            return false
        }

        if (!captureMutex.tryLock()) {
            // Do not cancel or queue an unbounded backlog; coalesce into one trailing recapture.
            pendingRecapture = true
            skippedCaptureCount++
            return false
        }

        try {
            val startNs = System.nanoTime()
            val smallW = (stripWidthPx * downscaleFactor).roundToInt().coerceIn(16, 200)
            val smallH = (stripHeightPx * downscaleFactor).roundToInt().coerceIn(12, 48)
            val actualScaleX = smallW / stripWidthPx
            val actualScaleY = smallH / stripHeightPx
            val offsetX = sourceOriginInRoot.x - stripLeftInRoot
            val offsetY = sourceOriginInRoot.y - stripTopInRoot

            var ownsCopiedBitmap = false
            val capturedBitmap: Bitmap? = try {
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
                val isHardwareConfig = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    raw.config == Bitmap.Config.HARDWARE
                if (raw.width <= 0 || raw.height <= 0 || raw.isRecycled) {
                    null
                } else if (isHardwareConfig || raw.config != Bitmap.Config.ARGB_8888) {
                    ownsCopiedBitmap = true
                    raw.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    raw
                }
            } catch (ce: CancellationException) {
                cancelledCaptureCount++
                throw ce
            } catch (err: Throwable) {
                handleFailure("strip capture failed", err)
                return false
            }

            if (capturedBitmap == null || capturedBitmap.isRecycled) {
                handleFailure("strip capture returned null bitmap", null)
                return false
            }

            val outBitmap: Bitmap = try {
                val bw = capturedBitmap.width
                val bh = capturedBitmap.height
                val pixelCount = bw * bh
                val requiredOut = ensureBackBuffer(bw, bh)
                if (srcPixels.size < pixelCount) {
                    srcPixels = IntArray(pixelCount)
                    scratchPixels = IntArray(pixelCount)
                    dstPixels = IntArray(pixelCount)
                }
                // Copy <=9,600 pixels synchronously on the UI thread so Compose's owned ImageBitmap
                // is never read concurrently from Dispatchers.Default during the next frame.
                capturedBitmap.getPixels(srcPixels, 0, bw, 0, 0, bw, bh)

                withContext(Dispatchers.Default) {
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
            } catch (ce: CancellationException) {
                cancelledCaptureCount++
                throw ce
            } catch (err: Throwable) {
                handleFailure("strip blur processing failed", err)
                return false
            } finally {
                // Recycle ONLY our private copy of a HARDWARE/non-ARGB8888 bitmap.
                // Never recycle Compose's owned ImageBitmap backing buffer.
                if (ownsCopiedBitmap && !capturedBitmap.isRecycled) {
                    capturedBitmap.recycle()
                }
            }

            if (outBitmap.isRecycled) return false

            // Swap double buffers cleanly on the UI thread
            val wasFailed = captureFailed
            val previousFront = frontBitmap
            frontBitmap = outBitmap
            backBitmap = previousFront
            consecutiveFailures = 0
            captureFailed = false
            nextRetryAfterNs = 0L
            lastCaptureTimeNs = System.nanoTime()
            versionCounter++
            captureCount++

            val elapsedMs = (lastCaptureTimeNs - startNs) / 1_000_000f
            lastCaptureDurationMs = elapsedMs
            totalCaptureDurationMs += elapsedMs
            val avgMs = totalCaptureDurationMs / captureCount

            snapshot = LiquidBackdropSnapshot(
                bitmap = outBitmap,
                originInRoot = Offset(stripLeftInRoot, stripTopInRoot),
                scale = actualScaleX,
                fullWidthPx = stripWidthPx,
                fullHeightPx = stripHeightPx,
                version = versionCounter
            )

            if (wasFailed || versionCounter == 1 || captureCount % 10 == 0) {
                LiquidGlassDiagnostics.recordBackdropSample(
                    status = GlassBackdropStatus.SAMPLING_OK,
                    widthPx = outBitmap.width,
                    heightPx = outBitmap.height
                )
                LiquidGlassDiagnostics.recordStripCaptureStats(
                    captureCount = captureCount,
                    cancelledCount = cancelledCaptureCount,
                    lastDurationMs = elapsedMs,
                    avgDurationMs = avgMs
                )
            }
            return true
        } finally {
            captureMutex.unlock()
        }
    }

    /** Records a graceful coroutine cancellation without penalizing the circuit breaker. */
    internal fun recordCancellationForTestOrLifecycle() {
        cancelledCaptureCount++
        LiquidGlassDiagnostics.recordStripCaptureStats(
            captureCount = captureCount,
            cancelledCount = cancelledCaptureCount,
            lastDurationMs = if (captureCount > 0) lastCaptureDurationMs else null,
            avgDurationMs = if (captureCount > 0) totalCaptureDurationMs / captureCount else null
        )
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
        // Guard against any wrapped cancellation reaching the failure counter
        if (err is CancellationException) {
            cancelledCaptureCount++
            return
        }
        consecutiveFailures++
        val backoffNs = when {
            consecutiveFailures <= 3 -> 1_500_000_000L
            consecutiveFailures <= 5 -> 3_000_000_000L
            else -> 6_000_000_000L
        }
        if (consecutiveFailures == 1) {
            Log.w(OPTICS_LOG_TAG, "Backdrop optics: $reason (attempt $consecutiveFailures)", err)
            LiquidGlassDiagnostics.recordRuntimeError("stripCapture", err)
        }
        if (consecutiveFailures >= 3) {
            captureFailed = true
            nextRetryAfterNs = System.nanoTime() + backoffNs
            Log.w(OPTICS_LOG_TAG, "Backdrop optics entering timed retry backoff (${backoffNs / 1_000_000L}ms) after failure: $reason")
            LiquidGlassDiagnostics.recordBackdropSample(
                status = GlassBackdropStatus.FAILED,
                error = "$reason (retrying automatically)"
            )
        }
    }

    fun reset() {
        snapshot = null
        captureFailed = false
        consecutiveFailures = 0
        lastCaptureTimeNs = 0L
        nextRetryAfterNs = 0L
        pendingRecapture = false
        frontBitmap = null
        backBitmap = null
    }
}

/**
 * Pure Kotlin multi-pass separable box blur approximating a true Gaussian kernel with
 * fused integer fixed-point luminance-preserving vibrance lift.
 * Uses reciprocal fixed-point multiply instead of per-pixel integer division and fuses
 * vibrance into the final vertical pass to avoid an extra full-buffer memory sweep.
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
    // 16-bit fixed-point reciprocal: (sum * invKernel) ushr 16 == floor(sum / kernelSize)
    val invKernel = ((1 shl 16) + kernelSize - 1) / kernelSize
    val safePasses = passes.coerceIn(1, 3)
    val applyVibrance = abs(vibrance - 1f) > 0.01f
    val satFp = (vibrance.coerceIn(0.6f, 1.6f) * 256f).roundToInt()

    for (passIdx in 0 until safePasses) {
        val isFinalPassWithVibrance = applyVibrance && passIdx == safePasses - 1

        // Horizontal pass: dst -> scratch
        for (y in 0 until height) {
            val rowOffset = y * width
            var rSum = 0
            var gSum = 0
            var bSum = 0
            var aSum = 0

            for (k in -safeRadius..safeRadius) {
                val sx = k.coerceIn(0, width - 1)
                val px = dst[rowOffset + sx]
                aSum += (px ushr 24) and 0xFF
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }

            for (x in 0 until width) {
                val aOut = ((aSum * invKernel) ushr 16).coerceIn(0, 255)
                val rOut = ((rSum * invKernel) ushr 16).coerceIn(0, 255)
                val gOut = ((gSum * invKernel) ushr 16).coerceIn(0, 255)
                val bOut = ((bSum * invKernel) ushr 16).coerceIn(0, 255)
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

        // Vertical pass: scratch -> dst (fuses integer vibrance boost on the final pass)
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
                val aOut = ((aSum * invKernel) ushr 16).coerceIn(0, 255)
                var rOut = ((rSum * invKernel) ushr 16).coerceIn(0, 255)
                var gOut = ((gSum * invKernel) ushr 16).coerceIn(0, 255)
                var bOut = ((bSum * invKernel) ushr 16).coerceIn(0, 255)

                if (isFinalPassWithVibrance) {
                    val luma = (54 * rOut + 183 * gOut + 19 * bOut) shr 8
                    rOut = (luma + (((rOut - luma) * satFp) shr 8)).coerceIn(0, 255)
                    gOut = (luma + (((gOut - luma) * satFp) shr 8)).coerceIn(0, 255)
                    bOut = (luma + (((bOut - luma) * satFp) shr 8)).coerceIn(0, 255)
                }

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
    isCircular: Boolean = false,
    cornerRadiusPx: Float = 0f
) {
    val safeCols = cols.coerceAtLeast(2)
    val safeRows = rows.coerceAtLeast(2)
    val needed = (safeCols + 1) * (safeRows + 1) * 2
    if (outVerts.size < needed || widthPx <= 1f || heightPx <= 1f) return

    val halfW = widthPx * 0.5f
    val halfH = heightPx * 0.5f
    val invHalfW = 1f / max(halfW, 1f)
    val invHalfH = 1f / max(halfH, 1f)
    val minHalf = min(halfW, halfH)
    val sdfRadius = if (isCircular) minHalf else cornerRadiusPx.coerceIn(0f, minHalf).let {
        if (it > 0.5f) it else minHalf
    }
    val innerBoxX = max(halfW - sdfRadius, 0f)
    val innerBoxY = max(halfH - sdfRadius, 0f)
    val focusX = widthPx * focusXFraction.coerceIn(0f, 1f)
    val magDelta = (magnification - 1f).coerceIn(0f, 0.25f)
    val safeRefract = meniscusRefractPx.coerceIn(0f, minHalf * 0.45f)
    val safeSpeed = motionSpeed.coerceIn(0f, 1f)
    val invFocusX = 1f / max(halfH * 1.45f, 1f)
    val invFocusY = 1f / max(halfH * 1.15f, 1f)
    val rimBand = max(minHalf * 0.42f, 2f)

    // Small outward bleed keeps outer clip edges 100% covered during inward/outward lens bending
    val edgeBleed = max(safeRefract * 0.65f, 2f)
    val invCols = 1f / safeCols.toFloat()
    val invRows = 1f / safeRows.toFloat()

    var idx = 0
    for (r in 0..safeRows) {
        val v = r * invRows
        val baseY = v * heightPx
        val py = baseY - halfH
        val ny = py * invHalfH
        val nySq = ny * ny
        val isOuterY = r == 0 || r == safeRows

        for (c in 0..safeCols) {
            val u = c * invCols
            val baseX = u * widthPx
            val px = baseX - halfW
            val nx = px * invHalfW

            if (isOuterY || c == 0 || c == safeCols) {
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
                val radial = sqrt(nx * nx + nySq).coerceIn(0f, 1.5f)
                val centerMag = magDelta * (1f - (radial * 0.42f).coerceAtMost(0.85f))
                var dx = px * centerMag
                var dy = py * centerMag

                if (focusStrength > 0.01f) {
                    val fdx = baseX - focusX
                    val fdy = py
                    val fNormX = fdx * invFocusX
                    val fNormY = fdy * invFocusY
                    val fField = exp(-(fNormX * fNormX + fNormY * fNormY)) * focusStrength * 0.048f
                    dx += fdx * fField
                    dy += fdy * fField
                }

                // True rounded-rectangle / pill SDF distance + outward unit normal so water-drop
                // meniscus refraction wraps seamlessly around all four curved corners.
                val qx = abs(px) - innerBoxX
                val qy = abs(py) - innerBoxY
                val oqx = max(qx, 0f)
                val oqy = max(qy, 0f)
                val qLen = sqrt(oqx * oqx + oqy * oqy)
                val sdfDist = qLen + min(max(qx, qy), 0f) - sdfRadius
                val distIn = max(-sdfDist, 0f)
                val rawNormX: Float
                val rawNormY: Float
                if (qLen > 0.0001f) {
                    rawNormX = oqx / qLen
                    rawNormY = oqy / qLen
                } else if (qx > qy) {
                    rawNormX = 1f
                    rawNormY = 0f
                } else {
                    rawNormX = 0f
                    rawNormY = 1f
                }
                val normX = if (px < 0f) -rawNormX else rawNormX
                val normY = if (py < 0f) -rawNormY else rawNormY

                val edgeBand = 1f - (distIn / rimBand).coerceIn(0f, 1f)
                val meniscusWeight = edgeBand * edgeBand
                val wave = if (safeSpeed > 0.02f) {
                    1f + 0.28f * safeSpeed * sin(u * 6.283185f + motionWavePhase)
                } else {
                    1f
                }
                val disp = safeRefract * meniscusWeight * wave
                dx += normX * disp
                dy += normY * disp

                outVerts[idx++] = (baseX + dx).let { if (it.isFinite()) it else baseX }
                outVerts[idx++] = (baseY + dy).let { if (it.isFinite()) it else baseY }
            }
        }
    }
}

/**
 * Reusable zero-allocation scratch state for GPU `drawBitmapMesh` Liquid Glass rendering
 * across Android 7–11 (API 24–30) and fallback paths.
 * Caches vertex coordinates so stationary surfaces skip trig/sqrt math completely.
 */
internal class BitmapMeshOpticsScratch(
    val cols: Int = 10,
    val rows: Int = 4
) {
    val verts: FloatArray = FloatArray((cols + 1) * (rows + 1) * 2)
    val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val subBitmapCache = SubBitmapCropCache()

    // Cached vertex computation inputs to skip redundant trig/sqrt math on stationary frames
    private var hasCachedVerts = false
    private var lastW = -1f
    private var lastH = -1f
    private var lastMag = -1f
    private var lastRefract = -1f
    private var lastFocusX = -1f
    private var lastFocusStrength = -1f
    private var lastPhase = -1f
    private var lastSpeed = -1f
    private var lastIsCircular = false
    private var lastCornerRadius = -1f

    internal var vertexRecomputeCount: Int = 0
        private set

    fun ensureVertices(
        widthPx: Float,
        heightPx: Float,
        magnification: Float,
        meniscusRefractPx: Float,
        focusXFraction: Float,
        focusStrength: Float,
        motionWavePhase: Float,
        motionSpeed: Float,
        isCircular: Boolean,
        cornerRadiusPx: Float = 0f
    ) {
        val dirty = !hasCachedVerts ||
            abs(widthPx - lastW) > 0.25f ||
            abs(heightPx - lastH) > 0.25f ||
            abs(magnification - lastMag) > 0.0005f ||
            abs(meniscusRefractPx - lastRefract) > 0.05f ||
            abs(focusXFraction - lastFocusX) > 0.004f ||
            abs(focusStrength - lastFocusStrength) > 0.008f ||
            abs(motionSpeed - lastSpeed) > 0.008f ||
            (motionSpeed > 0.02f && abs(motionWavePhase - lastPhase) > 0.01f) ||
            isCircular != lastIsCircular ||
            abs(cornerRadiusPx - lastCornerRadius) > 0.5f
        if (!dirty) return

        computeRefractionMeshVertices(
            outVerts = verts,
            cols = cols,
            rows = rows,
            widthPx = widthPx,
            heightPx = heightPx,
            magnification = magnification,
            meniscusRefractPx = meniscusRefractPx,
            focusXFraction = focusXFraction,
            focusStrength = focusStrength,
            motionWavePhase = motionWavePhase,
            motionSpeed = motionSpeed,
            isCircular = isCircular,
            cornerRadiusPx = cornerRadiusPx
        )
        hasCachedVerts = true
        lastW = widthPx
        lastH = heightPx
        lastMag = magnification
        lastRefract = meniscusRefractPx
        lastFocusX = focusXFraction
        lastFocusStrength = focusStrength
        lastPhase = motionWavePhase
        lastSpeed = motionSpeed
        lastIsCircular = isCircular
        lastCornerRadius = cornerRadiusPx
        vertexRecomputeCount++
    }

    /**
     * Reusable mutable crop buffer eliminating repeated `Bitmap.createBitmap(...)` allocations
     * on every capture version or selection-disc slide.
     */
    class SubBitmapCropCache {
        var bitmap: Bitmap? = null
        private var blitCanvas: AndroidCanvas? = null
        private val srcRect = AndroidRect()
        private val dstRect = AndroidRect()
        private val copyPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        }
        var lastVersion: Int = -1
        var lastSrcLeft: Int = -1
        var lastSrcTop: Int = -1
        var lastSrcW: Int = -1
        var lastSrcH: Int = -1
        internal var allocationCount: Int = 0
            private set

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
                val target = if (existing != null &&
                    !existing.isRecycled &&
                    existing.isMutable &&
                    existing.width == safeW &&
                    existing.height == safeH
                ) {
                    existing
                } else {
                    Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888).also { created ->
                        bitmap = created
                        blitCanvas = AndroidCanvas(created)
                        allocationCount++
                    }
                }
                val canvas = blitCanvas ?: AndroidCanvas(target).also { blitCanvas = it }
                srcRect.set(safeL, safeT, safeL + safeW, safeT + safeH)
                dstRect.set(0, 0, safeW, safeH)
                canvas.drawBitmap(source, srcRect, dstRect, copyPaint)
                lastVersion = version
                lastSrcLeft = safeL
                lastSrcTop = safeT
                lastSrcW = safeW
                lastSrcH = safeH
                target
            }.getOrNull()
        }
    }
}

/**
 * Draws a real cropped, Gaussian-blurred, optically magnified & meniscus-refracted region of
 * [snapshot] directly onto the current Compose [DrawScope] using GPU-accelerated
 * `Canvas.drawBitmapMesh()` with curved rounded-pill SDF corner normals.
 * When [chromaPx] > 0.25f, layers a lightweight radial edge-only chromatic dispersion whisper
 * matching the displaced meniscus contour without expensive full-buffer `ColorMatrix` passes.
 */
internal fun DrawScope.drawRefractedBackdropMesh(
    snapshot: LiquidBackdropSnapshot,
    surfaceOriginInRoot: Offset,
    scratch: BitmapMeshOpticsScratch,
    magnification: Float = 1.045f,
    meniscusRefractPx: Float = 5f,
    chromaPx: Float = 0f,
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

    scratch.ensureVertices(
        widthPx = size.width,
        heightPx = size.height,
        magnification = magnification,
        meniscusRefractPx = meniscusRefractPx,
        focusXFraction = focusXFraction,
        focusStrength = focusStrength,
        motionWavePhase = motionWavePhase,
        motionSpeed = motionSpeed,
        isCircular = isCircular,
        cornerRadiusPx = cornerRadiusPx
    )

    scratch.paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()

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
        // Subtle edge-shifted chromatic prism sheen along the curved meniscus when requested
        if (chromaPx > 0.25f) {
            val shift = chromaPx.coerceAtMost(3.2f)
            val savedAlpha = scratch.paint.alpha
            scratch.paint.alpha = (savedAlpha * 0.14f).roundToInt().coerceAtLeast(8)
            canvas.save()
            canvas.translate(-shift, 0f)
            canvas.drawBitmapMesh(cropped, scratch.cols, scratch.rows, scratch.verts, 0, null, 0, scratch.paint)
            canvas.restore()
            canvas.save()
            canvas.translate(shift, 0f)
            canvas.drawBitmapMesh(cropped, scratch.cols, scratch.rows, scratch.verts, 0, null, 0, scratch.paint)
            canvas.restore()
            scratch.paint.alpha = savedAlpha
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
