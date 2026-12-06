package com.asxar.azam.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AsxarState
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor

enum class GamePanelModule(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    LEGIT_MODE(
        route = "panel/legit",
        title = "Legit Mode",
        subtitle = "Safe-zone & fair-play guard",
        icon = Icons.Default.Shield
    ),
    AI_SCREEN_ANALYSIS(
        route = "panel/ai_screen",
        title = "AI Screen Analysis",
        subtitle = "Screenshot grid & zone audit",
        icon = Icons.Default.ColorLens
    ),
    VISUAL_OVERLAY(
        route = "panel/visual_overlay",
        title = "Visual Overlay",
        subtitle = "Floating panel controls",
        icon = Icons.Default.Layers
    ),
    AIM_TRAINING(
        route = "panel/aim_training",
        title = "Aim Training",
        subtitle = "Moving target reaction drill",
        icon = Icons.Default.CenterFocusStrong
    ),
    PLAYER_STATISTICS(
        route = "panel/stats",
        title = "Player Statistics",
        subtitle = "Drills, launches & win log",
        icon = Icons.Default.BarChart
    ),
    PERFORMANCE_MONITOR(
        route = "panel/performance",
        title = "Performance Monitor",
        subtitle = "Live FPS, RAM & battery",
        icon = Icons.Default.Memory
    ),
    CUSTOM_INTERFACE(
        route = "panel/custom_ui",
        title = "Custom Interface",
        subtitle = "Neon accent & glow tuning",
        icon = Icons.Default.Palette
    ),
    ADVANCED_SETTINGS(
        route = "panel/advanced",
        title = "Advanced Settings",
        subtitle = "Auto-collapse & event logs",
        icon = Icons.Default.Tune
    ),
    TRIGGER_BOT(
        route = "panel/trigger_bot",
        title = "Trigger Bot",
        subtitle = "Test simulator & sensitivity",
        icon = Icons.Default.CenterFocusStrong
    ),
    FORCE_120_FPS(
        route = "panel/force_120_fps",
        title = "FORCE 120 FPS",
        subtitle = "120Hz display & 60Hz experimental",
        icon = Icons.Default.Bolt
    ),
    SCREEN_DETECTION(
        route = "panel/screen_detection",
        title = "Screen Detection",
        subtitle = "MediaProjection & enemy highlight",
        icon = Icons.Default.Radar
    ),
    TRAINING_CLIENT(
        route = "panel/training_client",
        title = "Training Client",
        subtitle = "Auto Aim, Trigger, Dodge & ESP sim",
        icon = Icons.Default.CenterFocusStrong
    )
}

@Composable
fun GamePanelScreen(
    state: AsxarState,
    onBack: () -> Unit,
    onSelectModule: (GamePanelModule) -> Unit
) {
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        AsxarScreenHeader(
            title = "GAME PANEL",
            subtitle = "Select a companion module to configure or launch",
            onBack = onBack
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(GamePanelModule.entries) { module ->
                val accent = if (module.ordinal % 2 == 0) primary else secondary
                val badgeText = when (module) {
                    GamePanelModule.LEGIT_MODE -> if (state.legitModeEnabled) "ON" else "OFF"
                    GamePanelModule.VISUAL_OVERLAY -> if (state.overlayRunning) "ACTIVE" else "READY"
                    GamePanelModule.AIM_TRAINING -> if (state.bestAimReactionMs > 0) "${state.bestAimReactionMs}ms" else "DRILL"
                    GamePanelModule.PLAYER_STATISTICS -> "${state.loggedWins}W / ${state.loggedLosses}L"
                    GamePanelModule.TRIGGER_BOT -> if (state.triggerBotSimEnabled) "ACTIVE" else "SIM"
                    GamePanelModule.FORCE_120_FPS -> if (state.force120FpsEnabled) "ENABLE" else "OFF"
                    GamePanelModule.SCREEN_DETECTION -> if (state.screenDetectionRunning) "LIVE" else "READY"
                    GamePanelModule.TRAINING_CLIENT -> if (state.tcAutoAimEnabled || state.tcEspEnabled) "ACTIVE" else "SIM"
                    else -> "OPEN"
                }

                PanelTileCard(
                    module = module,
                    accent = accent,
                    statusLabel = badgeText,
                    cornerRadiusDp = state.cornerRadiusDp,
                    onClick = { onSelectModule(module) }
                )
            }
        }
    }
}

@Composable
private fun PanelTileCard(
    module: GamePanelModule,
    accent: Color,
    statusLabel: String,
    cornerRadiusDp: Int,
    onClick: () -> Unit
) {
    AsxarCard(
        borderColor = accent.copy(alpha = 0.38f),
        cornerRadius = cornerRadiusDp.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = module.icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium,
                color = accent
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = module.title,
            style = MaterialTheme.typography.titleMedium,
            color = AsxarColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = module.subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = AsxarColors.TextSecondary
        )
    }
}
