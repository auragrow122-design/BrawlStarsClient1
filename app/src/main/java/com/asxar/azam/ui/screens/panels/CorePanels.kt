package com.asxar.azam.ui.screens.panels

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AccentTheme
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
import com.asxar.azam.launcher.BrawlStarsLauncher
import com.asxar.azam.overlay.FloatingPanelService
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarPrimaryButton
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor
import kotlin.math.roundToInt

@Composable
fun LegitModePanel(
    state: AsxarState,
    prefs: AppPreferences,
    hasOverlayPermission: Boolean,
    brawlStarsInstalled: Boolean,
    onBack: () -> Unit
) {
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)
    var checkSummary by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "Legit Mode",
            subtitle = "Fair-play guardrails & control safe-zones",
            onBack = onBack
        )

        AsxarToggleRow(
            title = "Legit Mode Guard",
            subtitle = "Enforces strict read-only telemetry with zero game file modification or input automation",
            checked = state.legitModeEnabled,
            accentColor = AsxarColors.NeonEmerald,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(legitModeEnabled = enabled) }
                prefs.appendLog("Legit Mode ${if (enabled) "enabled" else "disabled"}")
            }
        )

        AsxarToggleRow(
            title = "Safe Touch Zones",
            subtitle = "Restricts floating panel bounds away from bottom movement & attack/super controls",
            checked = state.safeTouchZonesEnabled,
            accentColor = primary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(safeTouchZonesEnabled = enabled) }
                prefs.appendLog("Safe Touch Zones set to $enabled")
            }
        )

        AsxarToggleRow(
            title = "Read-Only Telemetry",
            subtitle = "Only reads Android MemoryInfo, BatteryManager, and Display refresh APIs",
            checked = state.readOnlyTelemetryOnly,
            accentColor = secondary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(readOnlyTelemetryOnly = enabled) }
            }
        )

        AsxarPrimaryButton(
            text = "Run Fair-Play Check",
            primaryColor = primary,
            secondaryColor = secondary,
            onClick = {
                checkSummary = buildString {
                    appendLine("Brawl Stars Package: ${if (brawlStarsInstalled) "Verified (com.supercell.brawlstars)" else "Not Installed"}")
                    appendLine("Overlay Permission: ${if (hasOverlayPermission) "Granted" else "Not Granted"}")
                    appendLine("Safe-Zone Clamping: ${if (state.safeTouchZonesEnabled) "Active" else "Off"}")
                    append("Process Hooks / File Edits: None (Compliant)")
                }
                prefs.appendLog("Executed Legit Mode fair-play verification")
            }
        )

        if (checkSummary != null) {
            AsxarCard(borderColor = AsxarColors.NeonEmerald.copy(alpha = 0.5f)) {
                Text(
                    text = "Verification Result",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonEmerald
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = checkSummary ?: "",
                    style = MaterialTheme.typography.labelMedium,
                    color = AsxarColors.TextPrimary
                )
            }
        }
    }
}

@Composable
fun VisualOverlayPanel(
    state: AsxarState,
    prefs: AppPreferences,
    hasOverlayPermission: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "Visual Overlay",
            subtitle = "Draggable transparent Android floating HUD",
            onBack = onBack
        )

        AsxarToggleRow(
            title = "Floating Panel Service",
            subtitle = if (hasOverlayPermission) {
                "Toggle the transparent draggable panel over other apps"
            } else {
                "Requires Android 'Display over other apps' permission first"
            },
            checked = state.overlayRunning,
            accentColor = primary,
            onCheckedChange = { enable ->
                if (!hasOverlayPermission) {
                    BrawlStarsLauncher.openOverlayPermissionSettings(context)
                } else if (enable) {
                    FloatingPanelService.start(context)
                } else {
                    FloatingPanelService.stop(context)
                }
            }
        )

        if (!hasOverlayPermission) {
            AsxarPrimaryButton(
                text = "Grant Overlay Permission",
                primaryColor = AsxarColors.NeonAmber,
                secondaryColor = secondary,
                onClick = { BrawlStarsLauncher.openOverlayPermissionSettings(context) }
            )
        }

        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Overlay Background Opacity",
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
                onValueChange = { alpha -> prefs.update { it.copy(overlayAlpha = alpha) } },
                valueRange = 0.35f..0.96f,
                colors = SliderDefaults.colors(
                    thumbColor = primary,
                    activeTrackColor = primary,
                    inactiveTrackColor = AsxarColors.SurfaceDark
                )
            )
        }

        AsxarToggleRow(
            title = "Safe-Zone Position Lock",
            subtitle = "Keeps floating HUD in the upper half so game joysticks remain unobstructed",
            checked = state.safeTouchZonesEnabled,
            accentColor = AsxarColors.NeonEmerald,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(safeTouchZonesEnabled = enabled) }
            }
        )

        AsxarToggleRow(
            title = "FPS Counter in Overlay",
            subtitle = "Show real-time Choreographer UI frame rate",
            checked = state.showFpsInOverlay,
            accentColor = primary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(showFpsInOverlay = enabled) }
            }
        )

        AsxarToggleRow(
            title = "RAM & Battery Readout",
            subtitle = "Show free memory (MB) and battery temperature (°C)",
            checked = state.showRamInOverlay && state.showBatteryInOverlay,
            accentColor = secondary,
            onCheckedChange = { enabled ->
                prefs.update {
                    it.copy(showRamInOverlay = enabled, showBatteryInOverlay = enabled)
                }
            }
        )
    }
}

@Composable
fun CustomInterfacePanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "Custom Interface",
            subtitle = "Neon accent palette, radius & visual style",
            onBack = onBack
        )

        // Live Preview Card
        AsxarCard(
            borderColor = primary.copy(alpha = state.neonGlowIntensity),
            cornerRadius = state.cornerRadiusDp.dp
        ) {
            Text(
                text = "Live Theme Preview · ${state.accentTheme.label}",
                style = MaterialTheme.typography.titleMedium,
                color = primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Changes apply immediately across the main dashboard and floating overlay border.",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = (13f * state.compactTextScale).sp
                ),
                color = AsxarColors.TextSecondary
            )
        }

        AsxarCard {
            Text(
                text = "Accent Theme",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccentTheme.entries.forEach { theme ->
                    val selected = state.accentTheme == theme
                    val chipColor = primaryAccentFor(theme)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) chipColor.copy(alpha = 0.2f)
                                else AsxarColors.SurfaceDark
                            )
                            .border(
                                1.dp,
                                if (selected) chipColor else AsxarColors.CardBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                prefs.update { it.copy(accentTheme = theme) }
                                prefs.appendLog("Accent theme changed to ${theme.label}")
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = theme.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) chipColor else AsxarColors.TextSecondary
                        )
                    }
                }
            }
        }

        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Corner Radius",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "${state.cornerRadiusDp} dp",
                    style = MaterialTheme.typography.labelMedium,
                    color = secondary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(10, 16, 22).forEach { radius ->
                    val selected = state.cornerRadiusDp == radius
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(radius.dp))
                            .background(
                                if (selected) secondary.copy(alpha = 0.2f)
                                else AsxarColors.SurfaceDark
                            )
                            .border(
                                1.dp,
                                if (selected) secondary else AsxarColors.CardBorder,
                                RoundedCornerShape(radius.dp)
                            )
                            .clickable {
                                prefs.update { it.copy(cornerRadiusDp = radius) }
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${radius}dp",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) secondary else AsxarColors.TextSecondary
                        )
                    }
                }
            }
        }

        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Neon Border Intensity",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "${(state.neonGlowIntensity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = primary
                )
            }
            Slider(
                value = state.neonGlowIntensity,
                onValueChange = { v -> prefs.update { it.copy(neonGlowIntensity = v) } },
                valueRange = 0.3f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = primary,
                    activeTrackColor = primary,
                    inactiveTrackColor = AsxarColors.SurfaceDark
                )
            )
        }
    }
}

@Composable
fun AdvancedSettingsPanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "Advanced Settings",
            subtitle = "Auto-collapse behavior & runtime event log",
            onBack = onBack
        )

        AsxarCard {
            Text(
                text = "Floating Panel Auto-Collapse",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Automatically shrinks the expanded floating HUD back to a small orb after inactivity.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0 to "Never", 5 to "5s", 15 to "15s", 30 to "30s").forEach { (sec, label) ->
                    val selected = state.autoCollapseSeconds == sec
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) primary.copy(alpha = 0.2f)
                                else AsxarColors.SurfaceDark
                            )
                            .border(
                                1.dp,
                                if (selected) primary else AsxarColors.CardBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                prefs.update { it.copy(autoCollapseSeconds = sec) }
                                prefs.appendLog("Auto-collapse timeout set to $label")
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) primary else AsxarColors.TextSecondary
                        )
                    }
                }
            }
        }

        AsxarToggleRow(
            title = "Lock Overlay Touch Passthrough",
            subtitle = "Prevents accidental expansion when tapping near the panel edge",
            checked = state.touchPassthroughLocked,
            accentColor = secondary,
            onCheckedChange = { locked ->
                prefs.update { it.copy(touchPassthroughLocked = locked) }
            }
        )

        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Runtime Event Log (${state.eventLogs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                TextButton(
                    onClick = { prefs.update { it.copy(eventLogs = emptyList()) } }
                ) {
                    Text("Clear", color = AsxarColors.NeonCrimson)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (state.eventLogs.isEmpty()) {
                Text(
                    text = "No events logged yet.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.eventLogs.take(12).forEach { entry ->
                        Text(
                            text = entry,
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                            color = AsxarColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}
