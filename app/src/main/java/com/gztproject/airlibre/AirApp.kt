package com.gztproject.airlibre

import android.app.Application
import com.gztproject.airlibre.data.AppSettings
import com.gztproject.airlibre.data.SampleStore
import com.gztproject.airlibre.ha.MqttBridge
import com.gztproject.airlibre.service.ConnectionService
import com.gztproject.airlibre.service.DeviceController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the app-wide objects. The link outlives every screen. */
class AirApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings: AppSettings by lazy { AppSettings(this) }
    val store: SampleStore by lazy { SampleStore(this) }
    val controller: DeviceController by lazy { DeviceController(this, appScope, settings, store) }
    val bridge: MqttBridge by lazy { MqttBridge(appScope, settings, controller.recorded, controller.firmwareVersion) }

    override fun onCreate() {
        super.onCreate()
        ConnectionService.ensureChannel(this)
        controller.start()
        bridge.start()
    }

    /** Called when a screen opens: resumes a wanted connection if the service is not running. */
    fun resumeIfWanted() {
        if (settings.device.value != null && settings.wantConnected.value && controller.hasConnectPermission()) {
            ConnectionService.start(this)
        }
    }
}
