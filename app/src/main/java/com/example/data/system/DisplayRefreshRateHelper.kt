package com.example.data.system

import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.view.WindowManager
import com.example.model.MotionPerformanceMode
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Snapshot of the device's real display refresh-rate capabilities.
 * Never fabricates or claims unsupported rates.
 */
data class DisplayRefreshInfo(
    val activeHz: Float = 60f,
    val maxSupportedHz: Float = 60f,
    val supportedRatesHz: List<Int> = listOf(60),
    val supportsHighRefresh: Boolean = maxSupportedHz >= 85f
) {
    val activeLabel: String get() = "${activeHz.roundToInt()} Hz"
    val maxLabel: String get() = "${maxSupportedHz.roundToInt()} Hz"
    val supportedSummary: String
        get() = if (supportedRatesHz.isNotEmpty()) {
            supportedRatesHz.joinToString(" • ") { "$it Hz" }
        } else {
            activeLabel
        }
}

/**
 * Pure resolution result returned by [DisplayRefreshRateHelper.selectTargetMode].
 */
data class DisplayModeSelection(
    val modeId: Int,
    val refreshRateHz: Float
)

/**
 * Inspects real Android display modes and safely requests supported refresh-rate hints.
 * Never forces an unsupported mode or throws on restricted devices.
 */
object DisplayRefreshRateHelper {

    fun queryDisplayInfo(context: Context): DisplayRefreshInfo {
        val display = resolveDisplay(context) ?: return DisplayRefreshInfo()
        val activeHz = display.refreshRate.takeIf { it.isFinite() && it > 1f } ?: 60f

        val modes: List<Display.Mode> = runCatching {
            display.supportedModes?.toList().orEmpty()
        }.getOrDefault(emptyList())

        val currentMode = runCatching { display.mode }.getOrNull()
        // Restrict candidate rates to the current physical resolution when available so
        // we never report rates that belong only to a lower-resolution mode.
        val matchingResModes = if (currentMode != null) {
            modes.filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }.ifEmpty { modes }
        } else {
            modes
        }

        val rates = matchingResModes
            .map { it.refreshRate.roundToInt() }
            .filter { it in 24..480 }
            .distinct()
            .sorted()
            .ifEmpty { listOf(activeHz.roundToInt().coerceIn(24, 480)) }

        val maxHz = matchingResModes.maxOfOrNull { it.refreshRate }
            ?.takeIf { it.isFinite() && it > 1f }
            ?: activeHz

        return DisplayRefreshInfo(
            activeHz = activeHz,
            maxSupportedHz = maxHz,
            supportedRatesHz = rates,
            supportsHighRefresh = maxHz >= 85f
        )
    }

    /**
     * Pure helper for selecting the best supported display mode for [preference].
     * Returns `null` for [MotionPerformanceMode.AUTO] or when no valid mode matches,
     * meaning the system should manage the refresh rate adaptively.
     */
    fun selectTargetMode(
        preference: MotionPerformanceMode,
        availableModes: List<Pair<Int, Float>>
    ): DisplayModeSelection? {
        if (availableModes.isEmpty()) return null
        val valid = availableModes.filter { it.second.isFinite() && it.second >= 24f }
        if (valid.isEmpty()) return null

        return when (preference) {
            MotionPerformanceMode.AUTO -> null

            MotionPerformanceMode.SMOOTH_60 -> {
                val nearest60 = valid.minByOrNull { abs(it.second - 60f) } ?: return null
                // Prefer <= 65 Hz mode if present; otherwise pick closest available.
                val under65 = valid.filter { it.second <= 65f }.maxByOrNull { it.second }
                val chosen = under65 ?: nearest60
                DisplayModeSelection(chosen.first, chosen.second)
            }

            MotionPerformanceMode.HIGH_REFRESH -> {
                val highest = valid.maxByOrNull { it.second } ?: return null
                if (highest.second >= 85f) {
                    DisplayModeSelection(highest.first, highest.second)
                } else {
                    // Device does not support 90/120 Hz — fall back gracefully to system auto.
                    null
                }
            }

            MotionPerformanceMode.BATTERY_SAVER -> {
                val lowestAtLeast60 = valid.filter { it.second in 55f..65f }.minByOrNull { it.second }
                val lowest = lowestAtLeast60 ?: valid.minByOrNull { it.second } ?: return null
                DisplayModeSelection(lowest.first, lowest.second)
            }
        }
    }

    /**
     * Checks Android system Battery Saver status so high-refresh requests always respect
     * user/system power restrictions.
     */
    fun isPowerSaveActive(context: Context): Boolean {
        return runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        }.getOrDefault(false)
    }

    /**
     * Target wall-clock frame budget in milliseconds for a real display refresh rate.
     */
    fun frameBudgetMs(refreshRateHz: Float): Float {
        val safeHz = refreshRateHz.takeIf { it.isFinite() && it >= 24f } ?: 60f
        return 1000f / safeHz
    }

    /**
     * Threshold in milliseconds beyond which a frame is considered dropped/janky
     * relative to the actual display refresh rate (1.35x frame budget).
     */
    fun jankThresholdMs(refreshRateHz: Float): Float = frameBudgetMs(refreshRateHz) * 1.35f

    /**
     * Applies the user's [MotionPerformanceMode] hint to the hosting [Activity] window
     * using only modes actually reported by the hardware display, while honoring Android
     * Battery Saver restrictions.
     */
    fun applyRefreshRatePreference(activity: Activity, preference: MotionPerformanceMode) {
        runCatching {
            val window = activity.window ?: return
            val params = window.attributes ?: return

            val effectivePreference = if (isPowerSaveActive(activity) && preference == MotionPerformanceMode.HIGH_REFRESH) {
                MotionPerformanceMode.AUTO
            } else {
                preference
            }

            if (effectivePreference == MotionPerformanceMode.AUTO) {
                if (params.preferredDisplayModeId != 0 || params.preferredRefreshRate != 0f) {
                    params.preferredDisplayModeId = 0
                    params.preferredRefreshRate = 0f
                    window.attributes = params
                }
                return
            }

            val display = resolveDisplay(activity) ?: return
            val currentMode = display.mode ?: return
            val sameResModes = display.supportedModes
                .orEmpty()
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .ifEmpty { display.supportedModes.orEmpty().toList() }

            val selection = selectTargetMode(
                preference = effectivePreference,
                availableModes = sameResModes.map { it.modeId to it.refreshRate }
            )

            val newModeId = selection?.modeId ?: 0
            val newRefresh = selection?.refreshRateHz ?: 0f
            if (params.preferredDisplayModeId != newModeId || abs(params.preferredRefreshRate - newRefresh) > 0.5f) {
                params.preferredDisplayModeId = newModeId
                params.preferredRefreshRate = newRefresh
                window.attributes = params
            }
        }
    }

    /**
     * Returns a concise, honest status label describing how the selected mode maps
     * to this device's actual display capabilities.
     */
    fun describeEffectiveBehavior(
        preference: MotionPerformanceMode,
        info: DisplayRefreshInfo
    ): String {
        return when (preference) {
            MotionPerformanceMode.AUTO ->
                "Adaptive system pacing (up to ${info.maxLabel})"
            MotionPerformanceMode.SMOOTH_60 -> {
                val nearest = selectTargetMode(
                    preference,
                    info.supportedRatesHz.mapIndexed { idx, hz -> idx to hz.toFloat() }
                )
                "Targeting ${nearest?.refreshRateHz?.roundToInt() ?: info.activeHz.roundToInt()} Hz pacing"
            }
            MotionPerformanceMode.HIGH_REFRESH -> {
                if (info.supportsHighRefresh) {
                    "Requesting ${info.maxLabel} on supported screens"
                } else {
                    "This display tops out at ${info.maxLabel} (90/120 Hz unavailable)"
                }
            }
            MotionPerformanceMode.BATTERY_SAVER -> {
                val lowest = selectTargetMode(
                    preference,
                    info.supportedRatesHz.mapIndexed { idx, hz -> idx to hz.toFloat() }
                )
                "Reduced motion • Targeting ${lowest?.refreshRateHz?.roundToInt() ?: info.activeHz.roundToInt()} Hz"
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplay(context: Context): Display? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && context is Activity) {
                context.display
            } else {
                val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                dm?.getDisplay(Display.DEFAULT_DISPLAY)
                    ?: (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
            }
        }.getOrNull()
    }
}
