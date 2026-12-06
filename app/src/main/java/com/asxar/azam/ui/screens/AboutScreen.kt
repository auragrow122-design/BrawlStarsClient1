package com.asxar.azam.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.BuildConfig
import com.asxar.azam.data.AsxarState
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor

@Composable
fun AboutScreen(
    state: AsxarState,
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
            title = "About Brawl Stars Client",
            subtitle = "Version ${BuildConfig.VERSION_NAME} · ${BuildConfig.APPLICATION_ID}",
            onBack = onBack
        )

        AsxarCard(borderColor = primary.copy(alpha = 0.4f)) {
            Text(
                text = "Real Brawl Stars Companion Features",
                style = MaterialTheme.typography.titleMedium,
                color = primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Brawl Stars Client launches official Brawl Stars (com.supercell.brawlstars) via standard Android Intents, renders a live WindowManager HUD overlay (FPS, Refresh Hz, RAM, Battery/Temp), runs on-device MediaProjection Screen Detection, and applies official Android 120Hz/Performance display APIs.",
                style = MaterialTheme.typography.bodyMedium,
                color = AsxarColors.TextSecondary
            )
        }

        AsxarCard(borderColor = secondary.copy(alpha = 0.4f)) {
            Text(
                text = "Training Mode & Fair-Play Policy",
                style = MaterialTheme.typography.titleMedium,
                color = secondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Auto Aim, Trigger Bot, Auto Dodge, ESP, and Aim Settings operate strictly inside the built-in Training Mode simulation arena. This app never modifies Brawl Stars files, never reads/writes game memory, and never automates inputs in live Supercell matches.",
                style = MaterialTheme.typography.bodyMedium,
                color = AsxarColors.TextSecondary
            )
        }

        AsxarCard {
            Text(
                text = "Android Permissions Used",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            PermissionLine(
                name = "SYSTEM_ALERT_WINDOW",
                desc = "Renders the transparent floating HUD and touch-passthrough Enemy Highlight overlay."
            )
            PermissionLine(
                name = "FOREGROUND_SERVICE_MEDIA_PROJECTION",
                desc = "Runs real-time on-device MediaProjection screen detection when started by the user."
            )
            PermissionLine(
                name = "POST_NOTIFICATIONS",
                desc = "Displays active capture status and Detection Alert notifications on Android 13+."
            )
            PermissionLine(
                name = "FOREGROUND_SERVICE_SPECIAL_USE",
                desc = "Keeps the active floating HUD service stable while Brawl Stars is in focus."
            )
            PermissionLine(
                name = "Package Query (com.supercell.brawlstars)",
                desc = "Checks installation status and launches official Brawl Stars via Android Intent."
            )
        }
    }
}

@Composable
private fun PermissionLine(name: String, desc: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            color = AsxarColors.NeonBlue
        )
        Text(
            text = desc,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = AsxarColors.TextSecondary
        )
    }
}
