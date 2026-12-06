package com.asxar.azam.ui.screens

import android.app.Activity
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
import com.asxar.azam.launcher.BrawlStarsLauncher
import com.asxar.azam.launcher.LaunchOutcome
import com.asxar.azam.overlay.FloatingPanelService
import com.asxar.azam.performance.Force120FpsManager
import com.asxar.azam.telemetry.DeviceTelemetry
import com.asxar.azam.telemetry.DeviceTelemetrySnapshot
import com.asxar.azam.telemetry.LiveFrameMetrics
import com.asxar.azam.telemetry.LiveFrameMetricsTracker
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarPrimaryButton
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MainMenuScreen(
    state: AsxarState,
    prefs: AppPreferences,
    hasOverlayPermission: Boolean,
    brawlStarsInstalled: Boolean,
    onOpenScreenDetection: () -> Unit,
    onOpenForce120Fps: () -> Unit,
    onOpenGamePanel: () -> Unit,
    onOpenTriggerBot: () -> Unit,
    onOpenTrainingClient: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    var showInstallDialog by remember { mutableStateOf(false) }
    var launchErrorMsg by remember { mutableStateOf<String?>(null) }

    var telemetry by remember {
        mutableStateOf<DeviceTelemetrySnapshot>(DeviceTelemetry.readSnapshot(context))
    }
    var frameMetrics by remember {
        mutableStateOf(
            LiveFrameMetrics(
                vsyncFps = telemetry.displayRefreshHz,
                avgFrameMs = 1000f / telemetry.displayRefreshHz.coerceAtLeast(1),
                jitterMs = 0f,
                sub9msPct = 0
            )
        )
    }

    val any120Active = state.force120FpsEnabled || state.fps120ModeEnabled

    DisposableEffect(any120Active) {
        val tracker = LiveFrameMetricsTracker(reportHintSession = any120Active) { measured ->
            frameMetrics = measured
        }
        tracker.start()
        onDispose { tracker.stop() }
    }

    LaunchedEffect(Unit) {
        while (true) {
            telemetry = DeviceTelemetry.readSnapshot(context)
            delay(1200L)
        }
    }

    fun toggleForce120(enable: Boolean) {
        prefs.update {
            it.copy(
                force120FpsEnabled = enable,
                fps120ModeEnabled = enable
            )
        }
        if (activity != null) {
            Force120FpsManager.applyForce120Fps(activity, enable, state.experimental60HzMode)
        }
        prefs.appendLog(
            if (enable) "FORCE 120 FPS ENABLED (Screen: ${telemetry.displayRefreshHz}Hz / Max: ${telemetry.maxRefreshHz}Hz)"
            else "FORCE 120 FPS DISABLED · Original settings restored"
        )
    }

    val handleLaunchBrawlStars = {
        when (val result = BrawlStarsLauncher.launchBrawlStars(context)) {
            LaunchOutcome.Launched -> {
                prefs.update { it.copy(gameModeEnabled = true) }
            }
            LaunchOutcome.NotInstalled -> {
                prefs.update { it.copy(gameModeEnabled = false) }
                showInstallDialog = true
            }
            is LaunchOutcome.Error -> {
                prefs.update { it.copy(gameModeEnabled = false) }
                launchErrorMsg = result.message
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Brand Dashboard Header Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (state.performanceModeEnabled) {
                        Brush.linearGradient(listOf(Color(0xFF0C1220), Color(0xFF0C1220)))
                    } else {
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0E162B),
                                Color(0xFF15122B),
                                Color(0xFF0A101E)
                            )
                        )
                    }
                )
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(listOf(primary, secondary)),
                    shape = RoundedCornerShape(20.dp)
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(primary.copy(alpha = 0.14f))
                            .border(1.dp, primary.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "BRAWL STARS CLIENT",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.0.sp
                            ),
                            color = AsxarColors.TextPrimary
                        )
                        Text(
                            text = "com.supercell.brawlstars Companion · ASXAR_AZAM Engine",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = primary
                        )
                    }
                }

                // Live Separated Telemetry Strip (Real UI VSync FPS vs Hardware Screen Hz)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatusTextItem(
                        label = "Real UI FPS",
                        value = "${frameMetrics.vsyncFps} FPS (${String.format(Locale.US, "%.1f", frameMetrics.avgFrameMs)}ms)",
                        valueColor = primary
                    )
                    StatusTextItem(
                        label = "Screen Hz",
                        value = "${telemetry.displayRefreshHz} / ${telemetry.maxRefreshHz}Hz",
                        valueColor = secondary
                    )
                    StatusTextItem(
                        label = "Temp / State",
                        value = "${telemetry.batteryTempC.roundToInt()}°C · ${telemetry.performanceStatus.substringBefore(" (")}",
                        valueColor = if (telemetry.batteryTempC >= 42f) AsxarColors.NeonAmber else AsxarColors.NeonEmerald
                    )
                }

                // Feature Status Matrix
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatusTextItem(
                        label = "GAME MODE",
                        value = if (state.gameModeEnabled) "ON" else "OFF",
                        valueColor = if (state.gameModeEnabled) AsxarColors.NeonEmerald else AsxarColors.TextMuted
                    )
                    StatusTextItem(
                        label = "FORCE 120",
                        value = when {
                            any120Active && telemetry.supports120Hz -> "ENABLE (120Hz)"
                            any120Active && state.experimental60HzMode -> "EXP 60Hz"
                            any120Active -> "ENABLE (${telemetry.maxRefreshHz}Hz)"
                            else -> "DISABLE"
                        },
                        valueColor = when {
                            any120Active && telemetry.supports120Hz -> AsxarColors.NeonEmerald
                            any120Active -> AsxarColors.NeonAmber
                            else -> AsxarColors.TextMuted
                        }
                    )
                    StatusTextItem(
                        label = "PERF MODE",
                        value = if (state.performanceModeEnabled) "ON" else "OFF",
                        valueColor = if (state.performanceModeEnabled) secondary else AsxarColors.TextMuted
                    )
                    StatusTextItem(
                        label = "VISION SCAN",
                        value = if (state.screenDetectionRunning) {
                            "LIVE (${state.lastDetectedEnemyCount})"
                        } else {
                            "STANDBY"
                        },
                        valueColor = if (state.screenDetectionRunning) {
                            if (state.lastDetectedEnemyCount > 0) AsxarColors.NeonCrimson else AsxarColors.NeonEmerald
                        } else {
                            AsxarColors.TextMuted
                        }
                    )
                    StatusTextItem(
                        label = "TRIGGER SIM",
                        value = if (state.triggerBotSimEnabled) "ACTIVE" else "OFF",
                        valueColor = if (state.triggerBotSimEnabled) AsxarColors.NeonEmerald else AsxarColors.TextMuted
                    )
                }
            }
        }

        // Clear Capability Disclosure: Real Brawl Stars Integration vs Training Mode
        AsxarCard(borderColor = secondary.copy(alpha = 0.5f)) {
            Text(
                text = "REAL vs TRAINING MODE",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = secondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "REAL (поверх Brawl Stars): запуск официальной игры, плавающий HUD-оверлей (FPS / Hz / RAM / °C), Force 120 FPS (система) и Screen Detection через MediaProjection.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.NeonEmerald
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "TRAINING MODE (только в симуляции): Auto Aim, Trigger Bot, Auto Dodge и ESP работают только внутри тренировочной арены и не вмешиваются в настоящую Brawl Stars.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }

        // Primary Launch Button: PLAY BRAWL STARS
        AsxarPrimaryButton(
            text = "PLAY BRAWL STARS",
            icon = Icons.Default.PlayArrow,
            primaryColor = primary,
            secondaryColor = secondary,
            onClick = handleLaunchBrawlStars
        )

        // Dashboard Animated Control Switches
        AsxarToggleRow(
            title = "GAME MODE",
            subtitle = if (brawlStarsInstalled) {
                "ON launches official Brawl Stars with overlay; OFF stops floating HUD"
            } else {
                "Brawl Stars not found on device · tap PLAY to install"
            },
            checked = state.gameModeEnabled,
            accentColor = AsxarColors.NeonEmerald,
            onCheckedChange = { enable ->
                if (enable) {
                    handleLaunchBrawlStars()
                } else {
                    prefs.update { it.copy(gameModeEnabled = false) }
                    FloatingPanelService.stop(context)
                    prefs.appendLog("Game Mode turned OFF")
                }
            }
        )

        // Large Prominent FORCE 120 FPS Action Button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = if (any120Active) {
                            listOf(AsxarColors.NeonEmerald, primary)
                        } else {
                            listOf(Color(0xFF0E1D38), Color(0xFF1A1238))
                        }
                    )
                )
                .border(
                    width = 1.5.dp,
                    color = if (any120Active) AsxarColors.NeonEmerald else primary.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable { toggleForce120(!any120Active) }
                .padding(vertical = 18.dp, horizontal = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = if (any120Active) Color(0xFF040711) else primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (any120Active) "FORCE 120 FPS · ENABLE" else "FORCE 120 FPS",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            ),
                            color = if (any120Active) Color(0xFF040711) else AsxarColors.TextPrimary
                        )
                        Text(
                            text = if (any120Active) {
                                "Tap to DISABLE & restore original settings"
                            } else {
                                "Screen: ${telemetry.displayRefreshHz}Hz · UI FPS: ${frameMetrics.vsyncFps} · Tap to activate"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                            color = if (any120Active) Color(0xFF081421) else AsxarColors.TextSecondary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (any120Active) Color(0xFF040711).copy(alpha = 0.16f)
                            else primary.copy(alpha = 0.16f)
                        )
                        .clickable { onOpenForce120Fps() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "CONFIG",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (any120Active) Color(0xFF040711) else primary
                    )
                }
            }
        }

        // ENABLE / DISABLE Switch for FORCE 120 FPS
        AsxarToggleRow(
            title = "FORCE 120 FPS (ENABLE / DISABLE)",
            subtitle = "Screen: ${telemetry.displayRefreshHz} Hz · Supported: ${telemetry.supportedRefreshRatesHz.joinToString("/") { "${it}Hz" }} · Exp 60Hz: ${if (state.experimental60HzMode) "ON" else "OFF"}",
            checked = any120Active,
            accentColor = AsxarColors.NeonEmerald,
            onCheckedChange = { enable -> toggleForce120(enable) }
        )

        // Warning when device hardware does not support 120Hz
        if (any120Active && !telemetry.supports120Hz) {
            AsxarCard(
                borderColor = AsxarColors.NeonAmber.copy(alpha = 0.65f),
                onClick = onOpenForce120Fps
            ) {
                Text(
                    text = "Экран ${telemetry.maxRefreshHz} Гц (120 Гц не поддерживается матрицей)",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonAmber
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Реальная частота экрана: ${telemetry.displayRefreshHz} Гц. Нажмите, чтобы открыть настройки FORCE 120 FPS и Экспериментальный режим 60 Гц.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        AsxarToggleRow(
            title = "PERFORMANCE MODE",
            subtitle = "Low-overhead UI rendering · ${telemetry.performanceStatus} · ${telemetry.availRamMb}MB RAM free",
            checked = state.performanceModeEnabled,
            accentColor = secondary,
            onCheckedChange = { enable ->
                prefs.update { it.copy(performanceModeEnabled = enable) }
                prefs.appendLog("Performance Mode ${if (enable) "enabled" else "disabled"}")
            }
        )

        if (!hasOverlayPermission && state.autoLaunchOverlayWithGame) {
            AsxarCard(
                borderColor = AsxarColors.NeonAmber.copy(alpha = 0.45f),
                onClick = { BrawlStarsLauncher.openOverlayPermissionSettings(context) }
            ) {
                Text(
                    text = "Grant Floating Overlay Permission",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonAmber
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap to allow ASXAR_AZAM to display its draggable transparent panel over Brawl Stars.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        // Dedicated SCREEN DETECTION (MediaProjection) Entry
        MenuRowButton(
            title = "SCREEN DETECTION",
            subtitle = if (state.screenDetectionRunning) {
                "LIVE MediaProjection · Detected: ${state.lastDetectedEnemyCount} · Latency: ${state.lastVisionProcessMs}ms"
            } else {
                "MediaProjection Enemy Detection, Highlight Overlay & Detection Alert"
            },
            icon = Icons.Default.Radar,
            accent = if (state.screenDetectionRunning) AsxarColors.NeonCrimson else primary,
            onClick = onOpenScreenDetection
        )

        // Dedicated TRIGGER BOT Tab Entry
        MenuRowButton(
            title = "TRIGGER BOT",
            subtitle = if (state.triggerBotSimEnabled) {
                "BOT ACTIVE · Auto Shoot: ${if (state.triggerBotAutoShootEnabled) "ON" else "OFF"} · Delay: ${state.triggerBotReactionDelayMs}ms (Test Sim)"
            } else {
                "BOT DISABLED · Detection Zone, Auto Shoot & Reaction Delay Simulator"
            },
            icon = Icons.Default.CenterFocusStrong,
            accent = if (state.triggerBotSimEnabled) AsxarColors.NeonEmerald else secondary,
            onClick = onOpenTriggerBot
        )

        // Dedicated TRAINING CLIENT Entry (Isolated Training Mode)
        MenuRowButton(
            title = "TRAINING MODE (CLIENT)",
            subtitle = "Демо-тренажёр · Auto Aim, Trigger Bot, Auto Dodge, ESP & Configs (${state.tcActivePresetName}) · Не влияет на реальную игру",
            icon = Icons.Default.CenterFocusStrong,
            accent = AsxarColors.NeonCrimson,
            onClick = onOpenTrainingClient
        )

        // Main Menu Navigation Items
        MenuRowButton(
            title = "GAME PANEL",
            subtitle = "Legit Mode, AI Screen Analysis, Visual Overlay, Aim Training & Telemetry",
            icon = Icons.Default.Dashboard,
            accent = primary,
            onClick = onOpenGamePanel
        )

        MenuRowButton(
            title = "SETTINGS",
            subtitle = "Overlay permissions, auto-launch behavior, opacity & telemetry preferences",
            icon = Icons.Default.Settings,
            accent = secondary,
            onClick = onOpenSettings
        )

        MenuRowButton(
            title = "ABOUT",
            subtitle = "Fair-play policy, Android permissions & architecture details",
            icon = Icons.Default.Info,
            accent = AsxarColors.TextSecondary,
            onClick = onOpenAbout
        )

        MenuRowButton(
            title = "EXIT",
            subtitle = "Stop active overlay and close ASXAR_AZAM cleanly",
            icon = Icons.Default.ExitToApp,
            accent = AsxarColors.NeonCrimson,
            onClick = onExitApp
        )
    }

    if (showInstallDialog) {
        AlertDialog(
            onDismissRequest = { showInstallDialog = false },
            containerColor = AsxarColors.CardSurface,
            title = {
                Text(
                    text = "Brawl Stars Not Installed",
                    color = AsxarColors.TextPrimary
                )
            },
            text = {
                Text(
                    text = "Official package (com.supercell.brawlstars) was not detected on this device. Would you like to open Google Play to install it?",
                    color = AsxarColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showInstallDialog = false
                        BrawlStarsLauncher.openPlayStoreListing(context)
                    }
                ) {
                    Text("Open Play Store", color = primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showInstallDialog = false }) {
                    Text("Cancel", color = AsxarColors.TextSecondary)
                }
            }
        )
    }

    if (launchErrorMsg != null) {
        AlertDialog(
            onDismissRequest = { launchErrorMsg = null },
            containerColor = AsxarColors.CardSurface,
            title = { Text("Launch Error", color = AsxarColors.NeonCrimson) },
            text = { Text(launchErrorMsg ?: "", color = AsxarColors.TextSecondary) },
            confirmButton = {
                TextButton(onClick = { launchErrorMsg = null }) {
                    Text("OK", color = primary)
                }
            }
        )
    }
}

@Composable
private fun StatusTextItem(
    label: String,
    value: String,
    valueColor: Color
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
            color = AsxarColors.TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = valueColor
        )
    }
}

@Composable
private fun MenuRowButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    AsxarCard(
        borderColor = accent.copy(alpha = 0.28f),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    ),
                    color = AsxarColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }
    }
}
