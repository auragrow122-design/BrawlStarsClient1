package com.asxar.azam

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class AsxarApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            val overlayChannel = NotificationChannel(
                OVERLAY_CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_channel_desc)
                setShowBadge(false)
            }

            val projectionChannel = NotificationChannel(
                PROJECTION_CHANNEL_ID,
                getString(R.string.projection_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.projection_channel_desc)
                setShowBadge(false)
            }

            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                getString(R.string.alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.alert_channel_desc)
                enableVibration(false)
            }

            manager.createNotificationChannel(overlayChannel)
            manager.createNotificationChannel(projectionChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    companion object {
        const val OVERLAY_CHANNEL_ID = "asxar_overlay_channel"
        const val PROJECTION_CHANNEL_ID = "asxar_projection_channel"
        const val ALERT_CHANNEL_ID = "asxar_alert_channel"
    }
}
