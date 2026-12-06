package com.asxar.azam.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.overlay.FloatingPanelService

sealed class LaunchOutcome {
    data object Launched : LaunchOutcome()
    data object NotInstalled : LaunchOutcome()
    data class Error(val message: String) : LaunchOutcome()
}

object BrawlStarsLauncher {

    const val BRAWL_STARS_PACKAGE = "com.supercell.brawlstars"

    fun isBrawlStarsInstalled(context: Context): Boolean {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    BRAWL_STARS_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(BRAWL_STARS_PACKAGE, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun hasOverlayPermission(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun openOverlayPermissionSettings(context: Context): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchBrawlStars(context: Context): LaunchOutcome {
        val prefs = AppPreferences.getInstance(context)
        val launchIntent = context.packageManager.getLaunchIntentForPackage(BRAWL_STARS_PACKAGE)
            ?: return LaunchOutcome.NotInstalled.also {
                prefs.appendLog("Brawl Stars launch attempted: package not installed")
            }

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            // Start floating panel before switching to Brawl Stars if user enabled it
            val state = prefs.state.value
            if (state.autoLaunchOverlayWithGame && hasOverlayPermission(context)) {
                FloatingPanelService.start(context)
            }

            context.startActivity(launchIntent)
            prefs.update { it.copy(gameLaunchCount = it.gameLaunchCount + 1) }
            prefs.appendLog("Launched official Brawl Stars via Android Intent")
            LaunchOutcome.Launched
        } catch (e: ActivityNotFoundException) {
            prefs.appendLog("Brawl Stars activity not found: ${e.message}")
            LaunchOutcome.NotInstalled
        } catch (e: SecurityException) {
            prefs.appendLog("Security error launching Brawl Stars: ${e.message}")
            LaunchOutcome.Error("Permission denied while launching Brawl Stars.")
        } catch (e: Exception) {
            prefs.appendLog("Launch failed: ${e.message}")
            LaunchOutcome.Error(e.localizedMessage ?: "Failed to launch Brawl Stars.")
        }
    }

    fun openPlayStoreListing(context: Context): Boolean {
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=$BRAWL_STARS_PACKAGE")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(marketIntent)
            true
        } catch (_: ActivityNotFoundException) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$BRAWL_STARS_PACKAGE")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(webIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
