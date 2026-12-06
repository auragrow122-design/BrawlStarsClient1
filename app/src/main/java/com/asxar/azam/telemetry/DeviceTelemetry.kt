package com.asxar.azam.telemetry

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.view.Choreographer
import android.view.Display
import kotlin.math.roundToInt

data class DeviceTelemetrySnapshot(
    val usedRamMb: Long,
    val totalRamMb: Long,
    val availRamMb: Long,
    val lowMemory: Boolean,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val isCharging: Boolean,
    val displayRefreshHz: Int,
    val supportedRefreshRatesHz: List<Int>,
    val maxRefreshHz: Int,
    val supports120Hz: Boolean,
    val performanceStatus: String,
    val deviceModel: String,
    val androidVersion: String
)

object DeviceTelemetry {

    fun readSnapshot(context: Context): DeviceTelemetrySnapshot {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val availMb = memInfo.availMem / (1024L * 1024L)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)

        val batteryIntent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val refreshHz = display?.refreshRate?.roundToInt() ?: 60

        val supportedRates = display?.supportedModes
            ?.map { it.refreshRate.roundToInt() }
            ?.distinct()
            ?.sorted()
            ?: listOf(refreshHz)
        val maxHz = supportedRates.maxOrNull() ?: refreshHz
        val supports120 = supportedRates.any { it >= 115 }

        val perfState = when {
            tempC >= 43f -> "Thermal Warning (${tempC.roundToInt()}°C)"
            memInfo.lowMemory -> "Low RAM Pressure"
            tempC >= 38f -> "Warm · Balanced"
            else -> "Optimal"
        }

        return DeviceTelemetrySnapshot(
            usedRamMb = usedMb,
            totalRamMb = totalMb,
            availRamMb = availMb,
            lowMemory = memInfo.lowMemory,
            batteryPercent = pct,
            batteryTempC = tempC,
            isCharging = charging,
            displayRefreshHz = refreshHz,
            supportedRefreshRatesHz = supportedRates,
            maxRefreshHz = maxHz,
            supports120Hz = supports120,
            performanceStatus = perfState,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        )
    }

    fun applyWindowRefreshRate(activity: Activity, prefer120Hz: Boolean): Boolean {
        val dm = activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return false
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return false
        val currentMode = display.mode
        val lp = activity.window.attributes

        if (!prefer120Hz) {
            if (lp.preferredDisplayModeId != 0) {
                lp.preferredDisplayModeId = 0
                activity.window.attributes = lp
            }
            return true
        }

        val matchingHighMode = display.supportedModes
            .filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight &&
                    it.refreshRate >= 115f
            }
            .maxByOrNull { it.refreshRate }
            ?: display.supportedModes.maxByOrNull { it.refreshRate }

        return if (matchingHighMode != null && matchingHighMode.refreshRate >= 115f) {
            lp.preferredDisplayModeId = matchingHighMode.modeId
            activity.window.attributes = lp
            true
        } else {
            false
        }
    }

    fun openDisplaySettings(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}

data class LiveFrameMetrics(
    val vsyncFps: Int,
    val avgFrameMs: Float,
    val jitterMs: Float,
    val sub9msPct: Int
)

class LiveFpsTracker(
    private val onFpsMeasured: (Int) -> Unit
) : Choreographer.FrameCallback {

    private var active = false
    private var frameCount = 0
    private var lastWindowNs = 0L

    fun start() {
        if (active) return
        active = true
        frameCount = 0
        lastWindowNs = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        active = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!active) return
        if (lastWindowNs == 0L) {
            lastWindowNs = frameTimeNanos
        }
        frameCount++
        val elapsedNs = frameTimeNanos - lastWindowNs
        if (elapsedNs >= 500_000_000L) {
            val fps = ((frameCount * 1_000_000_000.0) / elapsedNs).toInt().coerceIn(1, 240)
            onFpsMeasured(fps)
            frameCount = 0
            lastWindowNs = frameTimeNanos
        }
        Choreographer.getInstance().postFrameCallback(this)
    }
}

class LiveFrameMetricsTracker(
    private val reportHintSession: Boolean = false,
    private val onMetricsMeasured: (LiveFrameMetrics) -> Unit
) : Choreographer.FrameCallback {

    private var active = false
    private var frameCount = 0
    private var lastWindowNs = 0L
    private var prevFrameNs = 0L
    private var minFrameMs = Float.MAX_VALUE
    private var maxFrameMs = 0f
    private var sub9msCount = 0

    fun start() {
        if (active) return
        active = true
        resetWindow(0L)
        prevFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        active = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    private fun resetWindow(nowNs: Long) {
        frameCount = 0
        lastWindowNs = nowNs
        minFrameMs = Float.MAX_VALUE
        maxFrameMs = 0f
        sub9msCount = 0
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!active) return
        if (lastWindowNs == 0L) {
            lastWindowNs = frameTimeNanos
            prevFrameNs = frameTimeNanos
            Choreographer.getInstance().postFrameCallback(this)
            return
        }

        val deltaNs = (frameTimeNanos - prevFrameNs).coerceAtLeast(1L)
        prevFrameNs = frameTimeNanos
        val deltaMs = deltaNs / 1_000_000f

        frameCount++
        if (deltaMs < minFrameMs) minFrameMs = deltaMs
        if (deltaMs > maxFrameMs) maxFrameMs = deltaMs
        if (deltaMs <= 9.2f) sub9msCount++

        if (reportHintSession) {
            com.asxar.azam.performance.Force120FpsManager.reportRenderFrameWorkDuration(deltaNs)
        }

        val elapsedNs = frameTimeNanos - lastWindowNs
        if (elapsedNs >= 500_000_000L && frameCount > 0) {
            val fps = ((frameCount * 1_000_000_000.0) / elapsedNs).toInt().coerceIn(1, 240)
            val avgMs = (elapsedNs / 1_000_000f) / frameCount
            val jitter = if (minFrameMs < Float.MAX_VALUE) (maxFrameMs - minFrameMs).coerceAtLeast(0f) else 0f
            val sub9Pct = ((sub9msCount * 100f) / frameCount).roundToInt().coerceIn(0, 100)
            onMetricsMeasured(
                LiveFrameMetrics(
                    vsyncFps = fps,
                    avgFrameMs = avgMs,
                    jitterMs = jitter,
                    sub9msPct = sub9Pct
                )
            )
            resetWindow(frameTimeNanos)
        }

        Choreographer.getInstance().postFrameCallback(this)
    }
}
