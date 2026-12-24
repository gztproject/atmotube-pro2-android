package com.gztproject.airlibre.service

import com.gztproject.airlibre.MainActivity
import com.gztproject.airlibre.R
import com.gztproject.airlibre.ResourcePhrasebook
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.Pollutant
import com.gztproject.airlibre.core.alertTitle
import com.gztproject.airlibre.core.metric

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class AirAlerts(private val context: Context) {
    fun notify(pollutant: Pollutant, level: AirLevel, valueText: String) {
        if (!canPost()) return
        ensureChannel()
        val open = PendingIntent.getActivity(
            context,
            // One request code per pollutant. With a shared one Android treats the intents as the
            // same, and the newest alert's metric would replace the one in every other alert.
            REQUEST_OPEN + pollutant.ordinal,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                // A tap lands on the chart of what the alert is about.
                putExtra(MainActivity.EXTRA_OPEN_METRIC, pollutant.metric().name)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle(alertTitle(pollutant, level, ResourcePhrasebook(context.resources)))
            .setContentText("$valueText ${pollutant.unit}")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId(pollutant), notification)
        } catch (_: SecurityException) {
            // Notification permission was revoked between the check and the call.
        }
    }

    fun cancel(pollutant: Pollutant) {
        NotificationManagerCompat.from(context).cancel(notificationId(pollutant))
    }

    fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_alerts_description)
        }
        manager.createNotificationChannel(channel)
    }

    private fun notificationId(pollutant: Pollutant): Int = NOTIFICATION_BASE + pollutant.ordinal

    companion object {
        private const val CHANNEL_ID = "air_alerts"
        private const val NOTIFICATION_BASE = 4100
        private const val REQUEST_OPEN = 7
    }
}
