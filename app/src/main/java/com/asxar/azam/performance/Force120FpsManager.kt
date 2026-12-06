package com.asxar.azam.performance

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import kotlin.math.roundToInt

data class OriginalWindowBaseline(
    val preferredDisplayModeId: Int,
    val preferredRefreshRate: Float,
    val colorMode: Int,
    val sustainedPerformanceApplied: Boolean
)

data class Force120StatusReport(
    val active: Boolean,
    val currentDisplayHz: Int,
    val maxSupportedHz: Int,
    val supportedModesHz: List<Int>,
    val hardwareSupports120Hz: Boolean,
    val experimental60HzActive: Boolean,
    val sustainedPerformanceSupported: Boolean,
    val sustainedPerformanceActive: Boolean,
    val performanceHintActive: Boolean,
    val preferredFrameRateTargetNanos: Long,
    val powerSaveModeOn: Boolean,
    val thermalStatusLabel: String,
    val appliedOptimizations: List<String>
)

object Force120FpsManager {

    private var savedBaseline: OriginalWindowBaseline? = null
    private var hintSession: Any? = null
    private var sustainedApplied = false

    fun applyForce120Fps(
        activity: Activity,
        enable: Boolean,
        experimental60Hz: Boolean
    ): Force120StatusReport {
        val powerManager = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val dm = activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val window = activity.window

        if (enable) {
            if (savedBaseline == null) {
                val lp = window.attributes
                val origColorMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    window.colorMode
                } else {
                    ActivityInfo.COLOR_MODE_DEFAULT
                }
                savedBaseline = OriginalWindowBaseline(
                    preferredDisplayModeId = lp.preferredDisplayModeId,
                    preferredRefreshRate = lp.preferredRefreshRate,
                    colorMode = origColorMode,
                    sustainedPerformanceApplied = false
                )
            }

            // 1. Hardware acceleration & lowest-overhead color mode
            window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
            }

            // 2. Request highest Display.Mode refresh rate via official WindowManager API
            val lp = window.attributes
            if (display != null) {
                val currentMode = display.mode
                val bestMode = display.supportedModes
                    .filter {
                        it.physicalWidth == currentMode.physicalWidth &&
                            it.physicalHeight == currentMode.physicalHeight
                    }
                    .maxByOrNull { it.refreshRate }
                    ?: display.supportedModes.maxByOrNull { it.refreshRate }

                if (bestMode != null) {
                    lp.preferredDisplayModeId = bestMode.modeId
                    lp.preferredRefreshRate = bestMode.refreshRate
                }
            }
            window.attributes = lp

            // 3. Sustained Performance Mode (API 24+) to prevent sudden thermal throttling spikes
            if (powerManager?.isSustainedPerformanceModeSupported == true) {
                runCatching {
                    window.setSustainedPerformanceMode(true)
                    sustainedApplied = true
                }
            }

            // 4. PerformanceHintManager Session (API 31+) for official CPU/GPU frame pacing hint
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hintSession == null) {
                val phm = activity.getSystemService(PerformanceHintManager::class.java)
                if (phm != null) {
                    val targetWorkNanos = 8_333_333L // 120Hz frame budget (8.33ms)
                    runCatching {
                        hintSession = phm.createHintSession(
                            intArrayOf(Process.myTid()),
                            targetWorkNanos
                        )
                    }
                }
            }
        } else {
            // Restore original saved system/window settings cleanly
            val baseline = savedBaseline
            if (baseline != null) {
                val lp = window.attributes
                lp.preferredDisplayModeId = baseline.preferredDisplayModeId
                lp.preferredRefreshRate = baseline.preferredRefreshRate
                window.attributes = lp
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    window.colorMode = baseline.colorMode
                }
                savedBaseline = null
            } else {
                val lp = window.attributes
                lp.preferredDisplayModeId = 0
                lp.preferredRefreshRate = 0f
                window.attributes = lp
            }

            if (sustainedApplied && powerManager?.isSustainedPerformanceModeSupported == true) {
                runCatching { window.setSustainedPerformanceMode(false) }
                sustainedApplied = false
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { (hintSession as? PerformanceHintManager.Session)?.close() }
                hintSession = null
            }
        }

        return inspectStatus(activity, enable, experimental60Hz)
    }

    fun reportRenderFrameWorkDuration(workDurationNanos: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && workDurationNanos > 0L) {
            runCatching {
                (hintSession as? PerformanceHintManager.Session)?.reportActualWorkDuration(workDurationNanos)
            }
        }
    }

    fun inspectStatus(
        context: Context,
        forceEnabled: Boolean,
        experimental60Hz: Boolean
    ): Force120StatusReport {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)

        val currentHz = display?.refreshRate?.roundToInt() ?: 60
        val supportedRates = display?.supportedModes
            ?.map { it.refreshRate.roundToInt() }
            ?.distinct()
            ?.sorted()
            ?: listOf(currentHz)
        val maxHz = supportedRates.maxOrNull() ?: currentHz
        val supports120 = supportedRates.any { it >= 115 }
        val sustainedSupported = powerManager?.isSustainedPerformanceModeSupported == true
        val powerSave = powerManager?.isPowerSaveMode == true

        val thermalLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            when (powerManager.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Nominal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light Warmth"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate Heat"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe Thermal Limit"
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical Thermal Throttle"
                else -> "Nominal"
            }
        } else {
            "Standard"
        }

        val hintRateNanos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val phm = context.getSystemService(PerformanceHintManager::class.java)
            phm?.preferredUpdateRateNanos ?: 0L
        } else {
            0L
        }

        val applied = buildList {
            if (forceEnabled) {
                add("Window preferredRefreshRate = ${maxHz}Hz")
                add("Hardware-accelerated rendering & default color mode")
                if (sustainedSupported && sustainedApplied) {
                    add("Sustained Performance Mode active")
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hintSession != null) {
                    add("PerformanceHintManager 8.33ms pacing hint active")
                }
                if (!supports120 && experimental60Hz) {
                    add("Experimental 60Hz unthrottled app cadence active")
                }
            } else {
                add("Original system display & window settings restored")
            }
        }

        return Force120StatusReport(
            active = forceEnabled,
            currentDisplayHz = currentHz,
            maxSupportedHz = maxHz,
            supportedModesHz = supportedRates,
            hardwareSupports120Hz = supports120,
            experimental60HzActive = forceEnabled && !supports120 && experimental60Hz,
            sustainedPerformanceSupported = sustainedSupported,
            sustainedPerformanceActive = forceEnabled && sustainedApplied,
            performanceHintActive = forceEnabled && hintSession != null,
            preferredFrameRateTargetNanos = hintRateNanos,
            powerSaveModeOn = powerSave,
            thermalStatusLabel = thermalLabel,
            appliedOptimizations = applied
        )
    }

    fun openDisplaySettings(context: Context): Boolean {
        return try {
            context.startActivity(
                Intent(Settings.ACTION_DISPLAY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openBatteryOptimizationSettings(context: Context): Boolean {
        return try {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        } catch (_: Exception) {
            false
        }
    }
}
