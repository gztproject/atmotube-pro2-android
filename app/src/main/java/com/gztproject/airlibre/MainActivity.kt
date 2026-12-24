package com.gztproject.airlibre

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.metricNamed
import com.gztproject.airlibre.data.ThemeMode
import com.gztproject.airlibre.ui.AppRoot
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.theme.AirLibreTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val app get() = application as AirApp

    /** Bumped whenever permissions may have changed, so the screens read them again. */
    private var permissionTick by mutableIntStateOf(0)

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionsMayHaveChanged()
        if (!hasLinkPermissions()) askedLinkPermissionsAndDenied = true
    }

    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionsMayHaveChanged()
    }

    private val enableBluetoothLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        permissionsMayHaveChanged()
    }

    private var askedLinkPermissionsAndDenied = false

    /** The metric an alert notification asked for, until the screens have opened it. */
    private var metricToOpen by mutableStateOf<Metric?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        askedLinkPermissionsAndDenied = savedInstanceState?.getBoolean(STATE_DENIED) ?: false
        // A restored activity still holds the intent it was first started with; that tap is spent.
        if (savedInstanceState == null) takeMetricToOpen(intent)

        setContent {
            val themeMode by app.settings.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by app.settings.dynamicColor.collectAsStateWithLifecycle()
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app theme, not only the system one.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                )
                onDispose {}
            }
            val tick = permissionTick
            val hasPermissions = remember(tick) { hasLinkPermissions() }
            val notificationsAllowed = remember(tick) { notificationsAllowed() }

            AirLibreTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
                AppRoot(
                    vm = vm,
                    hasPermissions = hasPermissions,
                    notificationsAllowed = notificationsAllowed,
                    openMetric = metricToOpen,
                    onMetricOpened = { metricToOpen = null },
                    onRequestPermissions = ::requestLinkPermissions,
                    onRequestNotifications = ::requestNotifications,
                    onEnableBluetooth = ::requestEnableBluetooth,
                )
            }
        }
    }

    /** A tap on an alert while the app is open arrives here, since the activity is single-top. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeMetricToOpen(intent)
    }

    private fun takeMetricToOpen(intent: Intent?) {
        // Coming back through the recent apps list replays the old intent. That is not a tap on the alert.
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        metricNamed(intent.getStringExtra(EXTRA_OPEN_METRIC))?.let { metricToOpen = it }
    }

    override fun onResume() {
        super.onResume()
        // The user may have changed permissions or Bluetooth in system settings.
        permissionsMayHaveChanged()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_DENIED, askedLinkPermissionsAndDenied)
    }

    private fun permissionsMayHaveChanged() {
        permissionTick++
        app.controller.permissionsChanged()
        app.resumeIfWanted()
    }

    private fun linkPermissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    private fun hasLinkPermissions(): Boolean = app.controller.hasScanPermission() && app.controller.hasConnectPermission()

    private fun notificationsAllowed(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun requestLinkPermissions() {
        val missing = linkPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        val blocked = askedLinkPermissionsAndDenied && missing.none { shouldShowRequestPermissionRationale(it) }
        if (blocked) {
            // Android no longer shows the dialog after repeated denials; send the user to settings.
            openAppSettings()
        } else if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            permissionsMayHaveChanged()
        }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) || !notificationAskedBefore()) {
            markNotificationAsked()
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppSettings()
        }
    }

    private fun requestEnableBluetooth() {
        if (!app.controller.hasConnectPermission()) {
            requestLinkPermissions()
            return
        }
        runCatching { enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
            .onFailure { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun notificationAskedBefore(): Boolean =
        getSharedPreferences(UI_PREFS, MODE_PRIVATE).getBoolean(KEY_NOTIFICATION_ASKED, false)

    private fun markNotificationAsked() {
        getSharedPreferences(UI_PREFS, MODE_PRIVATE).edit { putBoolean(KEY_NOTIFICATION_ASKED, true) }
    }

    companion object {
        /** Intent extra: the name of the [Metric] whose detail screen to show. */
        const val EXTRA_OPEN_METRIC = "com.gztproject.airlibre.OPEN_METRIC"
        private const val STATE_DENIED = "link_permissions_denied"
        private const val UI_PREFS = "ui"
        private const val KEY_NOTIFICATION_ASKED = "notification_asked"
    }
}
