package com.example.ui.components

import com.example.data.system.DisplayRefreshRateHelper
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Immutable summary of measured frame-pacing metrics recorded during liquid-morph animation frames.
 * All rates and jank percentages derive strictly from observed wall-clock frame intervals — never
 * from the display's advertised refresh rate alone.
 */
data class MorphFrameMetricsSnapshot(
    val targetHz: Float,
    val totalFrames: Int,
    val droppedFrames: Int,
    val averageFrameTimeMs: Float,
    val p95FrameTimeMs: Float,
    val maxFrameTimeMs: Float,
    val averageFps: Float,
    val jankPercentage: Float
) {
    val targetFrameBudgetMs: Float
        get() = DisplayRefreshRateHelper.frameBudgetMs(targetHz)
}

/**
 * Zero-allocation ring-buffer frame-timing recorder active only while liquid-morph motion runs.
 * Stores raw nanosecond frame intervals in a fixed [LongArray] so recording at 120 Hz adds zero GC pressure.
 */
class LiquidMorphFrameMetrics(
    private val capacity: Int = 240
) {
    private val frameDeltasNs = LongArray(capacity.coerceAtLeast(16))
    private val sortBufferMs = FloatArray(capacity.coerceAtLeast(16))
    private var writeIndex = 0
    private var sampleCount = 0
    private var lastFrameNanos = 0L
    private var totalDropped = 0
    private var totalObserved = 0
    private var currentTargetHz = 60f

    fun setTargetRefreshRate(refreshRateHz: Float) {
        currentTargetHz = refreshRateHz.takeIf { it.isFinite() && it >= 24f } ?: 60f
    }

    /**
     * Marks the start of a new morph animation segment so prior idle gaps never skew frame times.
     */
    fun beginSession() {
        lastFrameNanos = 0L
    }

    /**
     * Records a single rendered frame timestamp (typically from `withFrameNanos`).
     * Zero allocations; skips intervals > 250 ms (app pause / idle gap).
     */
    fun recordFrameNanos(frameTimeNanos: Long) {
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameTimeNanos
            return
        }
        val deltaNs = frameTimeNanos - lastFrameNanos
        lastFrameNanos = frameTimeNanos
        if (deltaNs <= 0L || deltaNs > 250_000_000L) return

        frameDeltasNs[writeIndex] = deltaNs
        writeIndex = (writeIndex + 1) % frameDeltasNs.size
        if (sampleCount < frameDeltasNs.size) {
            sampleCount++
        }
        totalObserved++

        val deltaMs = deltaNs / 1_000_000f
        val jankThresholdMs = DisplayRefreshRateHelper.jankThresholdMs(currentTargetHz)
        if (deltaMs > jankThresholdMs) {
            totalDropped++
        }
    }

    fun snapshot(): MorphFrameMetricsSnapshot {
        val count = sampleCount
        if (count == 0) {
            return MorphFrameMetricsSnapshot(
                targetHz = currentTargetHz,
                totalFrames = 0,
                droppedFrames = 0,
                averageFrameTimeMs = 0f,
                p95FrameTimeMs = 0f,
                maxFrameTimeMs = 0f,
                averageFps = 0f,
                jankPercentage = 0f
            )
        }

        var sumMs = 0.0
        var maxMs = 0f
        for (i in 0 until count) {
            val ms = frameDeltasNs[i] / 1_000_000f
            sortBufferMs[i] = ms
            sumMs += ms
            if (ms > maxMs) maxMs = ms
        }
        sortBufferMs.sort(fromIndex = 0, toIndex = count)
        val p95Index = (ceil(count * 0.95) - 1.0).toInt().coerceIn(0, count - 1)
        val avgMs = (sumMs / count).toFloat()
        val avgFps = if (avgMs > 0.001f) (1000f / avgMs).coerceAtMost(currentTargetHz * 1.05f) else 0f
        val jankPct = if (totalObserved > 0) (totalDropped * 100f) / totalObserved else 0f

        return MorphFrameMetricsSnapshot(
            targetHz = currentTargetHz,
            totalFrames = totalObserved,
            droppedFrames = totalDropped,
            averageFrameTimeMs = avgMs,
            p95FrameTimeMs = max(sortBufferMs[p95Index], 0f),
            maxFrameTimeMs = maxMs,
            averageFps = avgFps,
            jankPercentage = jankPct
        )
    }

    fun reset() {
        writeIndex = 0
        sampleCount = 0
        lastFrameNanos = 0L
        totalDropped = 0
        totalObserved = 0
    }

    fun summaryLabel(): String {
        val s = snapshot()
        return "${s.averageFps.roundToInt()} FPS • p95 ${"%.1f".format(s.p95FrameTimeMs)} ms • jank ${"%.1f".format(s.jankPercentage)}% (${s.targetHz.roundToInt()} Hz target)"
    }
}
