package com.gztproject.airlibre

import android.app.Application
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.gztproject.airlibre.data.AppSettings
import com.gztproject.airlibre.data.SampleStore
import com.gztproject.airlibre.ha.MqttBridge
import com.gztproject.airlibre.service.ConnectionService
import com.gztproject.airlibre.service.DeviceController
import com.gztproject.airlibre.widget.AirWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the app-wide objects. The link outlives every screen. */
class AirApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings: AppSettings by lazy { AppSettings(this) }
    val store: SampleStore by lazy { SampleStore(this) }
    val controller: DeviceController by lazy { DeviceController(this, appScope, settings, store) }
    val bridge: MqttBridge by lazy { MqttBridge(appScope, settings, controller.recorded, controller.firmwareVersion, resources) }

    private var languages: LocaleList? = null

    override fun onCreate() {
        super.onCreate()
        languages = resources.configuration.locales
        ConnectionService.ensureChannel(this)
        controller.start()
        bridge.start()
    }

    /**
     * On Android 10 and 11 the widget's level colors are fixed when it is drawn, so a switch between
     * light and dark needs a new drawing. Newer versions pick the color themselves.
     *
     * A change of language needs more: the notification channel's name and the widget's lines were
     * written in the old one.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.locales != languages) {
            languages = newConfig.locales
            ConnectionService.ensureChannel(this)
            controller.languageChanged()
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            AirWidgetProvider.refresh(this, controller.readingsCurrent())
        }
    }

    /** Called when a screen opens: resumes a wanted connection if the service is not running. */
    fun resumeIfWanted() {
        if (settings.device.value != null && settings.wantConnected.value && controller.hasConnectPermission()) {
            ConnectionService.start(this)
        }
    }
}
