package com.asxar.azam.ui.screens.panels

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
import com.asxar.azam.launcher.BrawlStarsLauncher
import com.asxar.azam.projection.ScreenDetectionBus
import com.asxar.azam.projection.ScreenDetectionService
import com.asxar.azam.telemetry.DeviceTelemetry
import com.asxar.azam.telemetry.DeviceTelemetrySnapshot
import com.asxar.azam.telemetry.LiveFrameMetrics
import com.asxar.azam.telemetry.LiveFrameMetricsTracker
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarPrimaryButton
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun ScreenDetectionPanel(
    state: AsxarState,
    prefs: AppPreferences,
    hasOverlayPermission: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    val projectionSupported = remember {
        ScreenDetectionService.isMediaProjectionSupported(context)
    }

    var isStartingProjection by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val liveBoxes by ScreenDetectionBus.liveBoxes.collectAsStateWithLifecycle()
    val lastScan by ScreenDetectionBus.lastScanResult.collectAsStateWithLifecycle()
    val busError by ScreenDetectionBus.lastError.collectAsStateWithLifecycle()
    val alertPulse by ScreenDetectionBus.alertActive.collectAsStateWithLifecycle()

    var hasNotifPerm by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
        prefs.appendLog("Notification permission ${if (granted) "granted" else "denied"}")
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isStartingProjection = false
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            localError = null
            ScreenDetectionBus.clearError()
            ScreenDetectionService.start(context, result.resultCode, result.data!!)
        } else {
            localError = "Screen capture request was canceled by user."
            prefs.appendLog("MediaProjection capture canceled")
        }
    }

    var telemetry by remember {
        mutableStateOf<DeviceTelemetrySnapshot>(DeviceTelemetry.readSnapshot(context))
    }
    var frameMetrics by remember {
        mutableStateOf(LiveFrameMetrics(telemetry.displayRefreshHz, 16.6f, 0f, 0))
    }

    DisposableEffect(state.force120FpsEnabled) {
        val tracker = LiveFrameMetricsTracker(reportHintSession = state.force120FpsEnabled) { m ->
            frameMetrics = m
        }
        tracker.start()
        onDispose { tracker.stop() }
    }

    LaunchedEffect(Unit) {
        while (true) {
            telemetry = DeviceTelemetry.readSnapshot(context)
            delay(1000L)
        }
    }

    val isRunning = state.screenDetectionRunning
    val activeError = busError ?: localError

    val statusColor by animateColorAsState(
        targetValue = when {
            !projectionSupported -> AsxarColors.NeonAmber
            isRunning && liveBoxes.isNotEmpty() -> AsxarColors.NeonCrimson
            isRunning -> AsxarColors.NeonEmerald
            else -> primary
        },
        animationSpec = tween(160),
        label = "screenDetectionColor"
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
            title = "SCREEN DETECTION",
            subtitle = "Android MediaProjection · Live Visual Object & Enemy Highlight",
            onBack = onBack
        )

        if (!projectionSupported) {
            AsxarCard(borderColor = AsxarColors.NeonCrimson.copy(alpha = 0.65f)) {
                Text(
                    text = "MediaProjection Not Supported",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonCrimson
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "This Android device or ROM does not expose MediaProjectionManager.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        // LIVE STATUS & FPS/PERFORMANCE HEADER
        AsxarCard(borderColor = statusColor.copy(alpha = 0.65f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = when {
                                isStartingProjection -> "REQUESTING PERMISSION..."
                                isRunning && liveBoxes.isNotEmpty() -> "ENEMY DETECTED (${liveBoxes.size})"
                                isRunning -> "CAPTURE LIVE"
                                else -> "DETECTION STANDBY"
                            },
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = statusColor
                        )
                        Text(
                            text = state.lastVisionStatus,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = AsxarColors.TextSecondary
                        )
                    }
                }

                if (isStartingProjection) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = primary,
                        strokeWidth = 2.5.dp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                VisionMetric("UI FPS", "${frameMetrics.vsyncFps} / ${telemetry.displayRefreshHz}Hz", primary)
                VisionMetric(
                    "Scan Time",
                    if (lastScan != null) "${lastScan!!.processTimeMs} ms" else "--",
                    secondary
                )
                VisionMetric(
                    "Detected",
                    "${liveBoxes.size} / Total ${state.screenDetectionsTotal}",
                    if (liveBoxes.isNotEmpty()) AsxarColors.NeonCrimson else AsxarColors.NeonEmerald
                )
                VisionMetric("Free RAM", "${telemetry.availRamMb} MB", AsxarColors.TextPrimary)
            }
        }

        // DETECTION ALERT BANNER
        if (isRunning && alertPulse && state.detectionAlertEnabled) {
            AsxarCard(borderColor = AsxarColors.NeonCrimson) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = AsxarColors.NeonCrimson,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "DETECTION ALERT",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = AsxarColors.NeonCrimson
                        )
                        Text(
                            text = "${liveBoxes.size} suspected enemy-like visual target(s) spotted on screen.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = AsxarColors.TextPrimary
                        )
                    }
                }
            }
        }

        if (activeError != null) {
            AsxarCard(borderColor = AsxarColors.NeonCrimson.copy(alpha = 0.65f)) {
                Text(
                    text = "Capture Notice",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonCrimson
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = activeError,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        // PRIMARY START / STOP MEDIA PROJECTION BUTTON
        if (projectionSupported) {
            AsxarPrimaryButton(
                text = if (isRunning) "STOP SCREEN DETECTION" else "START SCREEN DETECTION",
                icon = if (isRunning) Icons.Default.Stop else Icons.Default.Radar,
                primaryColor = if (isRunning) AsxarColors.NeonCrimson else primary,
                secondaryColor = if (isRunning) Color(0xFF991B1B) else secondary,
                onClick = {
                    if (isRunning) {
                        ScreenDetectionService.stop(context)
                    } else {
                        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                        if (mpm == null) {
                            localError = "MediaProjectionManager unavailable on this device."
                        } else {
                            localError = null
                            isStartingProjection = true
                            runCatching {
                                projectionLauncher.launch(mpm.createScreenCaptureIntent())
                            }.onFailure { err ->
                                isStartingProjection = false
                                localError = err.localizedMessage ?: "Unable to launch screen capture prompt."
                            }
                        }
                    }
                }
            )
        }

        // REQUIRED PERMISSIONS CHECKLIST
        if (!hasOverlayPermission || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm)) {
            AsxarCard(borderColor = AsxarColors.NeonAmber.copy(alpha = 0.6f)) {
                Text(
                    text = "Permissions Needed for Full Overlay & Alerts",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonAmber
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (!hasOverlayPermission) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Enemy Highlight requires Display Over Other Apps",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = AsxarColors.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { BrawlStarsLauncher.openOverlayPermissionSettings(context) }) {
                            Text("Grant", color = primary)
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Detection Alerts require Notification Permission",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = AsxarColors.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text("Allow", color = secondary)
                        }
                    }
                }
            }
        }

        // WORKING FEATURE SWITCHES
        AsxarToggleRow(
            title = "Enemy Detection",
            subtitle = "Scans MediaProjection RGBA frames for clustered enemy-like visual signatures",
            checked = state.enemyDetectionEnabled,
            accentColor = secondary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(enemyDetectionEnabled = enabled) }
                prefs.appendLog("Enemy Detection ${if (enabled) "ON" else "OFF"}")
            }
        )

        AsxarToggleRow(
            title = "Enemy Highlight Layer",
            subtitle = if (hasOverlayPermission) {
                "Draws touch-passthrough Red/Blue target brackets over Brawl Stars"
            } else {
                "Overlay permission missing · tap Grant above to enable screen highlight layer"
            },
            checked = state.enemyHighlightEnabled,
            accentColor = primary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(enemyHighlightEnabled = enabled) }
                if (enabled && !hasOverlayPermission) {
                    BrawlStarsLauncher.openOverlayPermissionSettings(context)
                }
                prefs.appendLog("Enemy Highlight ${if (enabled) "ON" else "OFF"}")
            }
        )

        AsxarToggleRow(
            title = "Detection Alert",
            subtitle = "Triggers visual banner & system notification when suspected enemy appears",
            checked = state.detectionAlertEnabled,
            accentColor = AsxarColors.NeonCrimson,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(detectionAlertEnabled = enabled) }
                prefs.appendLog("Detection Alert ${if (enabled) "ON" else "OFF"}")
            }
        )

        // VISUAL SENSITIVITY SLIDER
        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Visual Recognition Sensitivity",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "${(state.visionSensitivity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = primary
                )
            }
            Slider(
                value = state.visionSensitivity,
                onValueChange = { v -> prefs.update { it.copy(visionSensitivity = v) } },
                valueRange = 0.2f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = primary,
                    activeTrackColor = primary,
                    inactiveTrackColor = AsxarColors.SurfaceDark
                )
            )
            Text(
                text = "Higher sensitivity detects smaller enemy indicators; lower reduces background false positives.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }

        // SCAN CADENCE SELECTOR
        AsxarCard {
            Text(
                text = "Screen Scan Cadence",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(100 to "Fast (100ms)", 160 to "Balanced", 250 to "Eco (250ms)").forEach { (ms, label) ->
                    val selected = state.visionScanIntervalMs == ms
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) secondary.copy(alpha = 0.2f) else AsxarColors.SurfaceDark)
                            .border(
                                1.dp,
                                if (selected) secondary else AsxarColors.CardBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                prefs.update { it.copy(visionScanIntervalMs = ms) }
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) secondary else AsxarColors.TextSecondary
                        )
                    }
                }
            }
        }

        // LIVE MINIMAP OF DETECTED SCREEN OBJECTS
        AsxarCard(borderColor = primary.copy(alpha = 0.35f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Live Spatial Detection Map",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = if (lastScan != null) "${lastScan!!.frameWidth}x${lastScan!!.frameHeight}" else "No Frame",
                    style = MaterialTheme.typography.labelMedium,
                    color = AsxarColors.TextMuted
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF050811), Color(0xFF0A0F1E))
                        )
                    )
                    .border(1.dp, AsxarColors.CardBorder, RoundedCornerShape(12.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    for (i in 1..2) {
                        drawLine(
                            color = primary.copy(alpha = 0.14f),
                            start = Offset(size.width * (i / 3f), 0f),
                            end = Offset(size.width * (i / 3f), size.height),
                            strokeWidth = 1f
                        )
                        drawLine(
                            color = primary.copy(alpha = 0.14f),
                            start = Offset(0f, size.height * (i / 3f)),
                            end = Offset(size.width, size.height * (i / 3f)),
                            strokeWidth = 1f
                        )
                    }
                    liveBoxes.forEach { box ->
                        val left = box.leftNorm * size.width
                        val top = box.topNorm * size.height
                        val bw = (box.rightNorm - box.leftNorm) * size.width
                        val bh = (box.bottomNorm - box.topNorm) * size.height
                        drawRect(
                            color = AsxarColors.NeonCrimson.copy(alpha = 0.22f),
                            topLeft = Offset(left, top),
                            size = Size(bw, bh)
                        )
                        drawRect(
                            color = AsxarColors.NeonCrimson,
                            topLeft = Offset(left, top),
                            size = Size(bw, bh),
                            style = Stroke(width = 2.5f)
                        )
                    }
                }
                if (!isRunning) {
                    Text(
                        text = "Tap START SCREEN DETECTION to begin live MediaProjection capture",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = AsxarColors.TextMuted,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp)
                    )
                }
            }
            if (liveBoxes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                liveBoxes.forEach { box ->
                    Text(
                        text = "• Target #${box.id} (${box.zoneLabel}) · ${(box.confidence * 100).roundToInt()}% confidence · ${box.clusterCells}px cluster",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = AsxarColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun VisionMetric(label: String, value: String, color: Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 10.sp),
            color = AsxarColors.TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = color
        )
    }
}
