package com.asxar.azam.ui.screens.panels

import android.app.Activity
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
import com.asxar.azam.performance.Force120FpsManager
import com.asxar.azam.performance.Force120StatusReport
import com.asxar.azam.telemetry.LiveFrameMetrics
import com.asxar.azam.telemetry.LiveFrameMetricsTracker
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.sin

@Composable
fun Force120FpsPanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    val forceEnabled = state.force120FpsEnabled
    val exp60HzEnabled = state.experimental60HzMode

    var statusReport by remember {
        mutableStateOf<Force120StatusReport>(
            Force120FpsManager.inspectStatus(context, forceEnabled, exp60HzEnabled)
        )
    }

    var frameMetrics by remember {
        mutableStateOf(
            LiveFrameMetrics(
                vsyncFps = statusReport.currentDisplayHz,
                avgFrameMs = 1000f / statusReport.currentDisplayHz.coerceAtLeast(1),
                jitterMs = 0f,
                sub9msPct = 0
            )
        )
    }

    // Real measured cadence of the in-app unthrottled 120Hz simulation ticker (separate from screen Hz)
    var simCadenceHz by remember { mutableIntStateOf(0) }
    var orbPhase by remember { mutableFloatStateOf(0f) }

    // Real Choreographer frame-pacing & VSync FPS measurement (no faking)
    DisposableEffect(forceEnabled) {
        val tracker = LiveFrameMetricsTracker(reportHintSession = forceEnabled) { measured ->
            frameMetrics = measured
        }
        tracker.start()
        onDispose { tracker.stop() }
    }

    // Unthrottled VSync visual smoothness sweep (never capped at 60fps)
    LaunchedEffect(Unit) {
        var lastNs = 0L
        while (isActive) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dtSec = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val speed = if (forceEnabled) 4.2f else 2.2f
                    orbPhase = (orbPhase + dtSec * speed) % (Math.PI.toFloat() * 2f)
                }
                lastNs = frameNs
            }
        }
    }

    // Experimental 60Hz internal 120Hz simulation cadence loop (runs only inside app, truthful Hz measurement)
    LaunchedEffect(forceEnabled, exp60HzEnabled) {
        if (!forceEnabled || !exp60HzEnabled) {
            simCadenceHz = 0
            return@LaunchedEffect
        }
        withContext(Dispatchers.Default) {
            var tickCount = 0
            var windowStartNs = SystemClock.elapsedRealtimeNanos()
            while (isActive) {
                delay(8L)
                tickCount++
                val nowNs = SystemClock.elapsedRealtimeNanos()
                val elapsedNs = nowNs - windowStartNs
                if (elapsedNs >= 500_000_000L) {
                    val measuredRate = ((tickCount * 1_000_000_000.0) / elapsedNs).toInt().coerceIn(1, 240)
                    withContext(Dispatchers.Main) {
                        simCadenceHz = measuredRate
                    }
                    tickCount = 0
                    windowStartNs = nowNs
                }
            }
        }
    }

    // Refresh official system status report every 1s
    LaunchedEffect(forceEnabled, exp60HzEnabled) {
        while (isActive) {
            statusReport = Force120FpsManager.inspectStatus(context, forceEnabled, exp60HzEnabled)
            delay(1000L)
        }
    }

    fun setForce120State(enable: Boolean, exp60Hz: Boolean = exp60HzEnabled) {
        prefs.update {
            it.copy(
                force120FpsEnabled = enable,
                fps120ModeEnabled = enable,
                experimental60HzMode = exp60Hz
            )
        }
        if (activity != null) {
            statusReport = Force120FpsManager.applyForce120Fps(activity, enable, exp60Hz)
        } else {
            statusReport = Force120FpsManager.inspectStatus(context, enable, exp60Hz)
        }
        prefs.appendLog(
            if (enable) {
                "FORCE 120 FPS ENABLED (Screen: ${statusReport.currentDisplayHz}Hz, Max: ${statusReport.maxSupportedHz}Hz, Exp60Hz: $exp60Hz)"
            } else {
                "FORCE 120 FPS DISABLED · Original system settings restored"
            }
        )
    }

    val stateAccent by animateColorAsState(
        targetValue = if (forceEnabled) AsxarColors.NeonEmerald else primary,
        animationSpec = tween(180),
        label = "force120Accent"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "FORCE 120 FPS",
            subtitle = "Official Android Display & Performance Engine",
            onBack = onBack
        )

        // BIG HERO BUTTON: FORCE 120 FPS
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = if (forceEnabled) {
                            listOf(AsxarColors.NeonEmerald, primary)
                        } else {
                            listOf(primary, secondary)
                        }
                    )
                )
                .clickable { setForce120State(!forceEnabled) }
                .padding(vertical = 22.dp, horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = Color(0xFF040711),
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (forceEnabled) "FORCE 120 FPS · ACTIVE" else "FORCE 120 FPS",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.sp
                        ),
                        color = Color(0xFF040711)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (forceEnabled) {
                        "Tap to DISABLE and restore original system display settings"
                    } else {
                        "Tap to apply max Display.Mode, Sustained Performance & Hint Session"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFF08111F)
                )
            }
        }

        // EXPLICIT ENABLE / DISABLE SWITCH CARD
        AsxarCard(
            borderColor = (if (forceEnabled) AsxarColors.NeonEmerald else AsxarColors.CardBorder).copy(alpha = 0.7f),
            onClick = { setForce120State(!forceEnabled) }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (forceEnabled) AsxarColors.NeonEmerald else AsxarColors.NeonCrimson)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (forceEnabled) "STATUS: ENABLE" else "STATUS: DISABLE",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (forceEnabled) AsxarColors.NeonEmerald else AsxarColors.TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (forceEnabled) {
                            "Unthrottled app UI & Android performance APIs active"
                        } else {
                            "Original saved Window & Display settings restored"
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = AsxarColors.TextSecondary
                    )
                }

                Switch(
                    checked = forceEnabled,
                    onCheckedChange = { setForce120State(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF05070D),
                        checkedTrackColor = AsxarColors.NeonEmerald,
                        uncheckedThumbColor = AsxarColors.TextSecondary,
                        uncheckedTrackColor = AsxarColors.SurfaceDark,
                        uncheckedBorderColor = AsxarColors.CardBorder
                    )
                )
            }
        }

        // SEPARATED HONEST TELEMETRY: Screen Hz vs Real VSync FPS vs Experimental App Sim Rate
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsxarCard(
                modifier = Modifier.weight(1f),
                borderColor = primary.copy(alpha = 0.45f)
            ) {
                Text(
                    text = "SCREEN REFRESH",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = AsxarColors.TextMuted
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${statusReport.currentDisplayHz} Hz",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = primary
                )
                Text(
                    text = "Max HW: ${statusReport.maxSupportedHz} Hz",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = AsxarColors.TextSecondary
                )
            }

            AsxarCard(
                modifier = Modifier.weight(1f),
                borderColor = stateAccent.copy(alpha = 0.45f)
            ) {
                Text(
                    text = "REAL UI VSYNC FPS",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = AsxarColors.TextMuted
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${frameMetrics.vsyncFps} FPS",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = stateAccent
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "%.1fms avg · ±%.1fms",
                        frameMetrics.avgFrameMs,
                        frameMetrics.jitterMs
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        // LIVE UNTHROTTLED VSYNC CADENCE TESTER CANVAS
        AsxarCard(borderColor = secondary.copy(alpha = 0.4f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Unthrottled UI Frame Pacing",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = if (statusReport.experimental60HzActive && simCadenceHz > 0) {
                        "Sim: ${simCadenceHz} Hz"
                    } else {
                        "Sub-9ms: ${frameMetrics.sub9msPct}%"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = secondary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF060A14))
                    .border(1.dp, AsxarColors.CardBorder, RoundedCornerShape(10.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val normX = (sin(orbPhase) + 1f) * 0.5f
                    val x = 22f + normX * (size.width - 44f)
                    val y = size.height / 2f
                    drawLine(
                        color = primary.copy(alpha = 0.25f),
                        start = Offset(22f, y),
                        end = Offset(size.width - 22f, y),
                        strokeWidth = 3f
                    )
                    drawCircle(
                        color = secondary.copy(alpha = 0.28f),
                        radius = 18f,
                        center = Offset(x, y)
                    )
                    drawCircle(
                        color = stateAccent,
                        radius = 9f,
                        center = Offset(x, y)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "App rendering has zero artificial 60 FPS cap and runs at maximum VSync rate permitted by Android.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                color = AsxarColors.TextSecondary
            )
        }

        // EXPERIMENTAL MODE FOR 60 Hz SCREENS
        AsxarToggleRow(
            title = "Experimental 60 Hz Mode",
            subtitle = if (statusReport.hardwareSupports120Hz) {
                "Hardware already supports ${statusReport.maxSupportedHz} Hz. Optional unthrottled 120Hz internal app cadence."
            } else {
                "Device panel is ${statusReport.maxSupportedHz} Hz. Runs unthrottled ~120Hz internal app simulation cadence & render hints without faking screen Hz."
            },
            checked = exp60HzEnabled,
            accentColor = AsxarColors.NeonAmber,
            onCheckedChange = { enableExp ->
                setForce120State(forceEnabled, enableExp)
            }
        )

        if (!statusReport.hardwareSupports120Hz) {
            AsxarCard(borderColor = AsxarColors.NeonAmber.copy(alpha = 0.55f)) {
                Text(
                    text = "60 Hz Hardware Panel Detected (${statusReport.supportedModesHz.joinToString("/") { "${it}Hz" }})",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonAmber
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Android does not allow any app to overclock a physical 60 Hz display panel above 60 Hz. " +
                        "Screen Refresh stays honestly at ${statusReport.currentDisplayHz} Hz while Experimental Mode steps app simulation at ${if (simCadenceHz > 0) "${simCadenceHz} Hz" else "120 Hz target"} and applies all legal Android frame-pacing APIs.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        if (statusReport.powerSaveModeOn) {
            AsxarCard(
                borderColor = AsxarColors.NeonCrimson.copy(alpha = 0.65f),
                onClick = { Force120FpsManager.openBatteryOptimizationSettings(context) }
            ) {
                Text(
                    text = "Battery Saver Is Active (Capping Refresh Rate)",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonCrimson
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Android Power Save Mode often forces 60 Hz even on 120 Hz phones. Tap to open Battery settings.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        // LOW-OVERHEAD UI PERFORMANCE TOGGLE
        AsxarToggleRow(
            title = "Low-Overhead UI Rendering",
            subtitle = "Disables heavy gradient blur layers inside ASXAR_AZAM for lowest frame latency",
            checked = state.performanceModeEnabled,
            accentColor = secondary,
            onCheckedChange = { enablePerf ->
                prefs.update { it.copy(performanceModeEnabled = enablePerf) }
                prefs.appendLog("Low-Overhead UI ${if (enablePerf) "ON" else "OFF"}")
            }
        )

        // OFFICIAL ANDROID OPTIMIZATIONS AUDIT CARD
        AsxarCard(borderColor = stateAccent.copy(alpha = 0.35f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = stateAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Android System Optimization State",
                        style = MaterialTheme.typography.titleMedium,
                        color = AsxarColors.TextPrimary
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            AuditLine("Display Modes", statusReport.supportedModesHz.joinToString(", ") { "${it}Hz" })
            AuditLine(
                "Sustained Perf API",
                when {
                    !statusReport.sustainedPerformanceSupported -> "Not supported by SoC"
                    statusReport.sustainedPerformanceActive -> "ACTIVE"
                    else -> "Restored / Standby"
                }
            )
            AuditLine(
                "PerformanceHint Session",
                if (statusReport.performanceHintActive) "ACTIVE (8.33ms target)" else "Standby / Restored"
            )
            AuditLine("Thermal State", statusReport.thermalStatusLabel)
            Spacer(modifier = Modifier.height(8.dp))
            statusReport.appliedOptimizations.forEach { item ->
                Text(
                    text = "• $item",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = if (forceEnabled) AsxarColors.NeonEmerald else AsxarColors.TextSecondary
                )
            }
        }

        // WORKING SYSTEM SHORTCUTS
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsxarCard(
                modifier = Modifier.weight(1f),
                borderColor = primary.copy(alpha = 0.35f),
                onClick = { Force120FpsManager.openDisplaySettings(context) }
            ) {
                Icon(
                    imageVector = Icons.Default.DisplaySettings,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Display Hz",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "System refresh settings",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = AsxarColors.TextSecondary
                )
            }

            AsxarCard(
                modifier = Modifier.weight(1f),
                borderColor = secondary.copy(alpha = 0.35f),
                onClick = { Force120FpsManager.openBatteryOptimizationSettings(context) }
            ) {
                Icon(
                    imageVector = Icons.Default.BatteryChargingFull,
                    contentDescription = null,
                    tint = secondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Battery Mode",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "Unrestricted power",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        // FAIR-PLAY GUARANTEE
        AsxarCard(borderColor = AsxarColors.CardBorder) {
            Text(
                text = "Fair-Play & Anti-Tamper Compliance",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "ASXAR_AZAM uses official Android WindowManager, PowerManager, and PerformanceHintManager APIs only. " +
                    "It never modifies Supercell or Brawl Stars files, never hooks game memory, and restores your original settings upon disable.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }
    }
}

@Composable
private fun AuditLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = AsxarColors.TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = AsxarColors.TextPrimary
        )
    }
}
