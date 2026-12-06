package com.asxar.azam.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
import com.asxar.azam.launcher.BrawlStarsLauncher
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarPrimaryButton
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    state: AsxarState,
    prefs: AppPreferences,
    hasOverlayPermission: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "Settings",
            subtitle = "Permissions, overlay behavior & preferences",
            onBack = onBack
        )

        // Android Permissions Card
        AsxarCard(
            borderColor = if (hasOverlayPermission) AsxarColors.NeonEmerald.copy(alpha = 0.4f) else AsxarColors.NeonAmber.copy(alpha = 0.6f)
        ) {
            Text(
                text = "Display Over Other Apps Permission",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (hasOverlayPermission) {
                    "Permission granted. ASXAR_AZAM can render its floating panel over Brawl Stars."
                } else {
                    "Required so the floating panel remains visible when Brawl Stars opens."
                },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            AsxarPrimaryButton(
                text = if (hasOverlayPermission) "Manage Overlay Permission" else "Grant Overlay Permission",
                primaryColor = primary,
                secondaryColor = secondary,
                onClick = { BrawlStarsLauncher.openOverlayPermissionSettings(context) }
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
            AsxarCard(borderColor = AsxarColors.NeonAmber.copy(alpha = 0.5f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Foreground Service Notification",
                            style = MaterialTheme.typography.titleMedium,
                            color = AsxarColors.TextPrimary
                        )
                        Text(
                            text = "Allow low-priority notification to keep the overlay alive on Android 13+.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = AsxarColors.TextSecondary
                        )
                    }
                    TextButton(
                        onClick = {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    ) {
                        Text("Allow", color = primary)
                    }
                }
            }
        }

        AsxarToggleRow(
            title = "Auto-Open Floating Panel",
            subtitle = "Start the floating overlay automatically when tapping PLAY BRAWL STARS",
            checked = state.autoLaunchOverlayWithGame,
            accentColor = primary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(autoLaunchOverlayWithGame = enabled) }
                prefs.appendLog("Auto-launch overlay set to $enabled")
            }
        )

        AsxarToggleRow(
            title = "Start Panel Collapsed",
            subtitle = "Begin as a compact 44dp neon orb instead of the expanded telemetry card",
            checked = state.overlayStartCollapsed,
            accentColor = secondary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(overlayStartCollapsed = enabled) }
            }
        )

        AsxarToggleRow(
            title = "Show FPS in Overlay",
            subtitle = "Display live Choreographer frame rate telemetry",
            checked = state.showFpsInOverlay,
            accentColor = primary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(showFpsInOverlay = enabled) }
            }
        )

        AsxarToggleRow(
            title = "Show RAM & Battery",
            subtitle = "Display available memory (MB) and battery temperature (°C)",
            checked = state.showRamInOverlay && state.showBatteryInOverlay,
            accentColor = secondary,
            onCheckedChange = { enabled ->
                prefs.update {
                    it.copy(showRamInOverlay = enabled, showBatteryInOverlay = enabled)
                }
            }
        )

        // Visual Recognition Sensitivity (MediaProjection)
        AsxarCard(borderColor = secondary.copy(alpha = 0.45f)) {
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
                    color = secondary
                )
            }
            Slider(
                value = state.visionSensitivity,
                onValueChange = { sens ->
                    prefs.update { it.copy(visionSensitivity = sens) }
                },
                valueRange = 0.2f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = secondary,
                    activeTrackColor = secondary,
                    inactiveTrackColor = AsxarColors.SurfaceDark
                )
            )
            Text(
                text = "Controls MediaProjection color-cluster sensitivity for Enemy Detection & Enemy Highlight.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }

        AsxarToggleRow(
            title = "Enemy Detection (MediaProjection)",
            subtitle = "Analyze screen frames for enemy-like visual targets",
            checked = state.enemyDetectionEnabled,
            accentColor = secondary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(enemyDetectionEnabled = enabled) }
            }
        )

        AsxarToggleRow(
            title = "Enemy Highlight Layer",
            subtitle = "Render Red & Blue target brackets on a touch-passthrough overlay layer",
            checked = state.enemyHighlightEnabled,
            accentColor = primary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(enemyHighlightEnabled = enabled) }
            }
        )

        AsxarToggleRow(
            title = "Detection Alert",
            subtitle = "Show visual & system alerts when suspected enemy objects appear",
            checked = state.detectionAlertEnabled,
            accentColor = AsxarColors.NeonCrimson,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(detectionAlertEnabled = enabled) }
            }
        )

        // Overlay Transparency Slider
        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Floating Panel Opacity",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "${(state.overlayAlpha * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = primary
                )
            }
            Slider(
                value = state.overlayAlpha,
                onValueChange = { alpha ->
                    prefs.update { it.copy(overlayAlpha = alpha) }
                },
                valueRange = 0.35f..0.96f,
                colors = SliderDefaults.colors(
                    thumbColor = primary,
                    activeTrackColor = primary,
                    inactiveTrackColor = AsxarColors.SurfaceDark
                )
            )
        }

        AsxarCard(
            borderColor = AsxarColors.NeonCrimson.copy(alpha = 0.35f),
            onClick = { prefs.resetAll() }
        ) {
            Text(
                text = "Reset All Preferences",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.NeonCrimson
            )
            Text(
                text = "Restore all toggles, visual themes, and counters to factory defaults",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }
    }
}
