package com.gztproject.atmotube.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.gztproject.atmotube.core.BandProfile
import com.gztproject.atmotube.core.HomeAssistant
import com.gztproject.atmotube.core.PassiveMode
import com.gztproject.atmotube.core.Pollutant
import com.gztproject.atmotube.core.decodeProfile
import com.gztproject.atmotube.core.decodeWidgetSelection
import com.gztproject.atmotube.core.encodeProfile
import com.gztproject.atmotube.core.encodeWidgetSelection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class SavedDevice(val address: String, val name: String)

/** Where readings are sent for Home Assistant. The password stays in the app's private storage. */
data class MqttConfig(
    val enabled: Boolean = false,
    val host: String = "",
    val port: Int = 1883,
    val tls: Boolean = false,
    val user: String = "",
    val password: String = "",
    val prefix: String = HomeAssistant.DEFAULT_PREFIX,
)

/** Preferences, exposed as flows so the service and the screens see the same values. */
class AppSettings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _device = MutableStateFlow(readDevice())
    val device: StateFlow<SavedDevice?> = _device.asStateFlow()

    /** The user wants to be connected: set by Connect, cleared by Disconnect or Forget. */
    private val _wantConnected = MutableStateFlow(prefs.getBoolean(KEY_WANT_CONNECTED, false))
    val wantConnected: StateFlow<Boolean> = _wantConnected.asStateFlow()

    private val _autoReconnect = MutableStateFlow(prefs.getBoolean(KEY_AUTO_RECONNECT, true))
    val autoReconnect: StateFlow<Boolean> = _autoReconnect.asStateFlow()

    /** Read the device's broadcasts instead of holding a connection. */
    private val _passiveMode = MutableStateFlow(prefs.getBoolean(KEY_PASSIVE, false))
    val passiveMode: StateFlow<Boolean> = _passiveMode.asStateFlow()

    private val _passivePeriodS = MutableStateFlow(prefs.getInt(KEY_PASSIVE_PERIOD, PassiveMode.DEFAULT_PERIOD_S))
    val passivePeriodS: StateFlow<Int> = _passivePeriodS.asStateFlow()

    private val _mqtt = MutableStateFlow(
        MqttConfig(
            enabled = prefs.getBoolean(KEY_MQTT_ENABLED, false),
            host = prefs.getString(KEY_MQTT_HOST, null).orEmpty(),
            port = prefs.getInt(KEY_MQTT_PORT, 1883),
            tls = prefs.getBoolean(KEY_MQTT_TLS, false),
            user = prefs.getString(KEY_MQTT_USER, null).orEmpty(),
            password = prefs.getString(KEY_MQTT_PASSWORD, null).orEmpty(),
            prefix = prefs.getString(KEY_MQTT_PREFIX, null) ?: HomeAssistant.DEFAULT_PREFIX,
        ),
    )
    val mqtt: StateFlow<MqttConfig> = _mqtt.asStateFlow()

    private val _startOnBoot = MutableStateFlow(prefs.getBoolean(KEY_START_ON_BOOT, true))
    val startOnBoot: StateFlow<Boolean> = _startOnBoot.asStateFlow()

    private val _autoSyncHistory = MutableStateFlow(prefs.getBoolean(KEY_AUTO_SYNC, true))
    val autoSyncHistory: StateFlow<Boolean> = _autoSyncHistory.asStateFlow()

    private val _profile = MutableStateFlow(decodeProfile(prefs.getString(KEY_BANDS, null)))
    val profile: StateFlow<BandProfile> = _profile.asStateFlow()

    private val _widgetPollutants = MutableStateFlow(decodeWidgetSelection(prefs.getString(KEY_WIDGET_POLLUTANTS, null)))
    val widgetPollutants: StateFlow<Set<Pollutant>> = _widgetPollutants.asStateFlow()

    private val _themeMode = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeMode.SYSTEM),
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _dynamicColor = MutableStateFlow(prefs.getBoolean(KEY_DYNAMIC_COLOR, false))
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    private val _retentionDays = MutableStateFlow(prefs.getInt(KEY_RETENTION_DAYS, 180))
    val retentionDays: StateFlow<Int> = _retentionDays.asStateFlow()

    private val _lastHistorySync = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L))
    val lastHistorySync: StateFlow<Long> = _lastHistorySync.asStateFlow()

    var pmHold: String?
        get() = prefs.getString(KEY_PM_HOLD, null)
        set(value) = prefs.edit { putString(KEY_PM_HOLD, value) }

    fun saveDevice(address: String, name: String) {
        prefs.edit { putString(KEY_ADDRESS, address).putString(KEY_NAME, name) }
        _device.value = SavedDevice(address, name)
    }

    fun forgetDevice() {
        prefs.edit { remove(KEY_ADDRESS).remove(KEY_NAME).putBoolean(KEY_WANT_CONNECTED, false).remove(KEY_PM_HOLD) }
        _device.value = null
        _wantConnected.value = false
    }

    fun setWantConnected(value: Boolean) = set(KEY_WANT_CONNECTED, value, _wantConnected)
    fun setAutoReconnect(value: Boolean) = set(KEY_AUTO_RECONNECT, value, _autoReconnect)
    fun setPassiveMode(value: Boolean) = set(KEY_PASSIVE, value, _passiveMode)

    fun setPassivePeriodS(value: Int) {
        prefs.edit { putInt(KEY_PASSIVE_PERIOD, value) }
        _passivePeriodS.value = value
    }

    fun setMqtt(value: MqttConfig) {
        prefs.edit {
            putBoolean(KEY_MQTT_ENABLED, value.enabled)
            putString(KEY_MQTT_HOST, value.host)
            putInt(KEY_MQTT_PORT, value.port)
            putBoolean(KEY_MQTT_TLS, value.tls)
            putString(KEY_MQTT_USER, value.user)
            putString(KEY_MQTT_PASSWORD, value.password)
            putString(KEY_MQTT_PREFIX, value.prefix)
        }
        _mqtt.value = value
    }

    fun setStartOnBoot(value: Boolean) = set(KEY_START_ON_BOOT, value, _startOnBoot)
    fun setAutoSyncHistory(value: Boolean) = set(KEY_AUTO_SYNC, value, _autoSyncHistory)
    fun setDynamicColor(value: Boolean) = set(KEY_DYNAMIC_COLOR, value, _dynamicColor)

    fun setProfile(value: BandProfile) {
        prefs.edit { putString(KEY_BANDS, encodeProfile(value)) }
        _profile.value = value
    }

    fun setWidgetPollutants(value: Set<Pollutant>) {
        prefs.edit { putString(KEY_WIDGET_POLLUTANTS, encodeWidgetSelection(value)) }
        _widgetPollutants.value = value
    }

    fun setThemeMode(value: ThemeMode) {
        prefs.edit { putString(KEY_THEME, value.name) }
        _themeMode.value = value
    }

    fun setRetentionDays(value: Int) {
        prefs.edit { putInt(KEY_RETENTION_DAYS, value) }
        _retentionDays.value = value
    }

    fun setLastHistorySync(value: Long) {
        prefs.edit { putLong(KEY_LAST_SYNC, value) }
        _lastHistorySync.value = value
    }

    private fun set(key: String, value: Boolean, flow: MutableStateFlow<Boolean>) {
        prefs.edit { putBoolean(key, value) }
        flow.value = value
    }

    private fun readDevice(): SavedDevice? {
        val address = prefs.getString(KEY_ADDRESS, null) ?: return null
        return SavedDevice(address, prefs.getString(KEY_NAME, null) ?: "Atmotube")
    }

    companion object {
        const val PREFS = "atmotube_air"
        const val KEY_WIDGET_LINES = "widget_lines"
        const val KEY_WIDGET_UPDATED = "widget_updated"
        private const val KEY_ADDRESS = "last_address"
        private const val KEY_NAME = "last_name"
        private const val KEY_WANT_CONNECTED = "want_connected"
        private const val KEY_AUTO_RECONNECT = "auto_reconnect"
        private const val KEY_PASSIVE = "passive_mode"
        private const val KEY_PASSIVE_PERIOD = "passive_period_s"
        private const val KEY_MQTT_ENABLED = "mqtt_enabled"
        private const val KEY_MQTT_HOST = "mqtt_host"
        private const val KEY_MQTT_PORT = "mqtt_port"
        private const val KEY_MQTT_TLS = "mqtt_tls"
        private const val KEY_MQTT_USER = "mqtt_user"
        private const val KEY_MQTT_PASSWORD = "mqtt_password"
        private const val KEY_MQTT_PREFIX = "mqtt_prefix"
        private const val KEY_START_ON_BOOT = "start_on_boot"
        private const val KEY_AUTO_SYNC = "auto_sync_history"
        private const val KEY_BANDS = "bands"
        private const val KEY_WIDGET_POLLUTANTS = "widget_pollutants"
        private const val KEY_THEME = "theme"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_RETENTION_DAYS = "retention_days"
        private const val KEY_LAST_SYNC = "last_history_sync"
        private const val KEY_PM_HOLD = "pm_hold"
    }
}
