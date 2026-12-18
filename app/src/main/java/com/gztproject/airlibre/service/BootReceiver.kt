package com.gztproject.airlibre.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gztproject.airlibre.AirApp

/**
 * Brings the connection back after a reboot or an app update when the user left it connected.
 * Starting a connected-device foreground service from these broadcasts is allowed.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as AirApp
        val settings = app.settings
        if (settings.device.value == null || !settings.wantConnected.value) return
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && !settings.startOnBoot.value) return
        if (!app.controller.hasConnectPermission()) return
        ConnectionService.start(context)
    }
}
