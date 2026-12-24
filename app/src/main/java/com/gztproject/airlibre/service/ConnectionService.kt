package com.gztproject.airlibre.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.gztproject.airlibre.AirApp
import com.gztproject.airlibre.MainActivity
import com.gztproject.airlibre.R
import com.gztproject.airlibre.ResourcePhrasebook
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.LiveSnapshot
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.pollutantValues
import com.gztproject.airlibre.core.summarize
import com.gztproject.airlibre.core.widgetColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Keeps the app in the foreground while a device is wanted, so Android neither freezes nor
 * kills the process when the screen goes off. The link itself lives in [DeviceController].
 * Its ongoing notification shows the current air and offers Disconnect.
 */
class ConnectionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var inForeground = false
    private var collecting = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    @OptIn(FlowPreview::class)
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as AirApp
        if (intent?.action == ACTION_DISCONNECT && !app.controller.updatingFirmware) {
            app.controller.disconnect()
            stopSelfSafely()
            return START_NOT_STICKY
        }
        if (!goForeground(buildNotification(app.controller.status.value, app.controller.live.value, app))) {
            stopSelfSafely()
            return START_NOT_STICKY
        }
        if (!collecting) {
            collecting = true
            scope.launch {
                app.settings.wantConnected.collect { wanted ->
                    if (!wanted || app.settings.device.value == null) stopSelfSafely()
                }
            }
            scope.launch {
                combine(app.controller.status, app.controller.live.sample(NOTIFY_INTERVAL_MS)) { status, live -> status to live }
                    .distinctUntilChanged()
                    .collect { (status, live) -> updateNotification(status, live, app) }
            }
        }
        // If Android kills the process anyway, bring the connection back when it restarts us.
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground(notification: Notification): Boolean = try {
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        inForeground = true
        true
    } catch (e: Exception) {
        // Missing Bluetooth permission, or a start from the background that Android refused.
        Log.w(TAG, "Could not start in the foreground", e)
        false
    }

    private fun updateNotification(status: LinkStatus, live: LiveSnapshot, app: AirApp) {
        if (!inForeground) return
        val notification = buildNotification(status, live, app)
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Without the notification permission the foreground notification just is not updated.
        }
    }

    private fun buildNotification(status: LinkStatus, live: LiveSnapshot, app: AirApp): Notification {
        val (title, text) = notificationText(status, live, app)
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnect = PendingIntent.getService(
            this,
            1,
            Intent(this, ConnectionService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val level = if ((status == LinkStatus.CONNECTED || status == LinkStatus.LISTENING) && live.hasData) {
            summarize(pollutantValues(live.reading, live.pm), ResourcePhrasebook(resources), cuts = app.settings.profile.value.cuts).level
        } else {
            AirLevel.UNKNOWN
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_air)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(level.widgetColor())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .addAction(0, getString(R.string.notification_disconnect), disconnect)
            .build()
    }

    private fun notificationText(status: LinkStatus, live: LiveSnapshot, app: AirApp): Pair<String, String> {
        val name = app.settings.device.value?.name ?: "Atmotube"
        return when (status) {
            LinkStatus.CONNECTED, LinkStatus.LISTENING -> {
                if (!live.hasData) {
                    return if (status == LinkStatus.LISTENING) {
                        name to getString(R.string.notification_listening)
                    } else {
                        getString(R.string.notification_connected_title, name) to getString(R.string.notification_first_reading)
                    }
                }
                val cuts = app.settings.profile.value.cuts
                val phrases = ResourcePhrasebook(resources)
                val summary = summarize(pollutantValues(live.reading, live.pm), phrases, cuts = cuts)
                val values = live.values()
                val parts = listOf(Metric.CO2, Metric.PM25, Metric.VOC, Metric.TEMPERATURE, Metric.HUMIDITY)
                    .mapNotNull { m -> values[m]?.let { "${phrases.text(m.label)} ${m.formatWithUnit(it)}" } }
                val battery = values[Metric.BATTERY]?.let { " · 🔋 ${it.toInt()}%" }.orEmpty()
                val title = when (summary.level) {
                    AirLevel.UNKNOWN -> name
                    AirLevel.GOOD -> getString(R.string.notification_level_good, name)
                    AirLevel.FAIR -> getString(R.string.notification_level_fair, name)
                    AirLevel.MODERATE -> getString(R.string.notification_level_moderate, name)
                    AirLevel.POOR -> getString(R.string.notification_level_poor, name)
                    AirLevel.VERY_POOR -> getString(R.string.notification_level_very_poor, name)
                    AirLevel.EXTREMELY_POOR -> getString(R.string.notification_level_extremely_poor, name)
                }
                title to (parts.joinToString(" · ") + battery)
            }
            LinkStatus.UPDATING -> name to getString(R.string.notification_updating)
            LinkStatus.CONNECTING -> name to getString(R.string.notification_connecting)
            LinkStatus.WAITING -> name to getString(R.string.notification_waiting)
            LinkStatus.RECONNECTING -> name to getString(R.string.notification_reconnecting)
            LinkStatus.BLUETOOTH_OFF -> name to getString(R.string.notification_bluetooth_off)
            LinkStatus.NO_PERMISSION -> name to getString(R.string.notification_no_permission)
            LinkStatus.DISCONNECTED, LinkStatus.NO_DEVICE -> name to getString(R.string.notification_disconnected)
        }
    }

    private fun stopSelfSafely() {
        inForeground = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val TAG = "ConnectionService"
        private const val CHANNEL_ID = "connection"
        private const val NOTIFICATION_ID = 17
        private const val NOTIFY_INTERVAL_MS = 15_000L
        private const val ACTION_DISCONNECT = "com.gztproject.airlibre.DISCONNECT"

        /** Starts the service when a device is wanted. Returns false when Android refuses. */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, ConnectionService::class.java))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not start the connection service", e)
            false
        }

        /** Creating a channel that exists only renames it, which is what a change of language needs. */
        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_connection_name), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.channel_connection_description)
                    setShowBadge(false)
                },
            )
        }
    }
}
