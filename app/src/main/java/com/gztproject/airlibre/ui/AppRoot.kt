package com.gztproject.airlibre.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.ui.screens.AdvancedScreen
import com.gztproject.airlibre.ui.screens.BridgeScreen
import com.gztproject.airlibre.ui.screens.CalibrationScreen
import com.gztproject.airlibre.ui.screens.ConsoleScreen
import com.gztproject.airlibre.ui.screens.DeviceScreen
import com.gztproject.airlibre.ui.screens.FirmwareScreen
import com.gztproject.airlibre.ui.screens.InsightsScreen
import com.gztproject.airlibre.ui.screens.MetricDetailScreen
import com.gztproject.airlibre.ui.screens.NowScreen
import com.gztproject.airlibre.ui.screens.ScanScreen
import com.gztproject.airlibre.ui.screens.SettingsScreen
import com.gztproject.airlibre.ui.screens.TrendsScreen

private enum class Tab(@StringRes val label: Int, val icon: ImageVector, val selectedIcon: ImageVector) {
    NOW(R.string.tab_now, Icons.Outlined.Air, Icons.Filled.Air),
    TRENDS(R.string.tab_trends, Icons.AutoMirrored.Outlined.ShowChart, Icons.AutoMirrored.Filled.ShowChart),
    INSIGHTS(R.string.tab_insights, Icons.Outlined.Insights, Icons.Filled.Insights),
    DEVICE(R.string.tab_device, Icons.Outlined.Bluetooth, Icons.Filled.Bluetooth),
    SETTINGS(R.string.tab_settings, Icons.Outlined.Settings, Icons.Filled.Settings),
}

/** Screens drawn over the tabs. Stored as a string so it survives rotation and process death. */
private object Overlay {
    const val CONSOLE = "console"
    const val CALIBRATION = "calibration"
    const val ADVANCED = "advanced"
    const val FIRMWARE = "firmware"
    const val BRIDGE = "bridge"
    const val SCAN = "scan"
    const val DETAIL_PREFIX = "detail:"
}

@Composable
fun AppRoot(
    vm: AppViewModel,
    hasPermissions: Boolean,
    notificationsAllowed: Boolean,
    openMetric: Metric?,
    onMetricOpened: () -> Unit,
    onRequestPermissions: () -> Unit,
    onRequestNotifications: () -> Unit,
    onEnableBluetooth: () -> Unit,
) {
    val device by vm.settings.device.collectAsStateWithLifecycle()
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    // Counts taps on the tab that is already showing; its screen answers by scrolling to the top.
    var reselected by remember { mutableIntStateOf(0) }
    var overlay by rememberSaveable { mutableStateOf<String?>(null) }
    val tab = Tab.entries[tabIndex]
    val tabStates = rememberSaveableStateHolder()

    // An alert notification was tapped: show that metric's detail screen, once.
    LaunchedEffect(openMetric) {
        if (openMetric != null) {
            overlay = Overlay.DETAIL_PREFIX + openMetric.name
            onMetricOpened()
        }
    }

    if (device == null && overlay != Overlay.SCAN) {
        ScanScreen(
            vm = vm,
            hasPermissions = hasPermissions,
            onRequestPermissions = onRequestPermissions,
            onEnableBluetooth = onEnableBluetooth,
            onClose = null,
            onPicked = {
                tabIndex = Tab.NOW.ordinal
                overlay = null
            },
        )
        return
    }

    BackHandler(enabled = overlay != null || tab != Tab.NOW) {
        if (overlay != null) overlay = null else tabIndex = Tab.NOW.ordinal
    }

    val openMetric: (Metric) -> Unit = { overlay = Overlay.DETAIL_PREFIX + it.name }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { item ->
                        val selected = item == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = { if (selected) reselected++ else tabIndex = item.ordinal },
                            icon = { Icon(if (selected) item.selectedIcon else item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.label)) },
                        )
                    }
                }
            },
        ) { padding ->
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "tabs",
            ) { current ->
                tabStates.SaveableStateProvider(current.name) {
                    when (current) {
                        Tab.NOW -> NowScreen(
                            vm = vm,
                            contentPadding = padding,
                            reselected = reselected,
                            onOpenMetric = openMetric,
                            onRequestPermissions = onRequestPermissions,
                            onEnableBluetooth = onEnableBluetooth,
                        )
                        Tab.TRENDS -> TrendsScreen(vm = vm, contentPadding = padding, reselected = reselected, onOpenMetric = openMetric)
                        Tab.INSIGHTS -> InsightsScreen(vm = vm, contentPadding = padding, reselected = reselected)
                        Tab.DEVICE -> DeviceScreen(
                            vm = vm,
                            contentPadding = padding,
                            reselected = reselected,
                            onRequestPermissions = onRequestPermissions,
                            onEnableBluetooth = onEnableBluetooth,
                            onFindDevice = { overlay = Overlay.SCAN },
                            onOpenConsole = { overlay = Overlay.CONSOLE },
                            onOpenCalibration = { overlay = Overlay.CALIBRATION },
                            onOpenAdvanced = { overlay = Overlay.ADVANCED },
                            onOpenFirmware = { overlay = Overlay.FIRMWARE },
                        )
                        Tab.SETTINGS -> SettingsScreen(
                            vm = vm,
                            contentPadding = padding,
                            reselected = reselected,
                            notificationsAllowed = notificationsAllowed,
                            onRequestNotifications = onRequestNotifications,
                            onOpenBridge = { overlay = Overlay.BRIDGE },
                        )
                    }
                }
            }
        }

        // AnimatedContent keeps the outgoing overlay on screen while it slides out.
        AnimatedContent(
            targetState = overlay,
            transitionSpec = {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut()) using null
            },
            label = "overlay",
        ) { key ->
            when {
                key == null -> Unit
                key == Overlay.CONSOLE -> ConsoleScreen(vm = vm, onBack = { overlay = null })
                key == Overlay.CALIBRATION -> CalibrationScreen(vm = vm, onBack = { overlay = null })
                key == Overlay.ADVANCED -> AdvancedScreen(vm = vm, onBack = { overlay = null })
                key == Overlay.FIRMWARE -> FirmwareScreen(vm = vm, onBack = { overlay = null })
                key == Overlay.BRIDGE -> BridgeScreen(vm = vm, onBack = { overlay = null })
                key == Overlay.SCAN -> ScanScreen(
                    vm = vm,
                    hasPermissions = hasPermissions,
                    onRequestPermissions = onRequestPermissions,
                    onEnableBluetooth = onEnableBluetooth,
                    onClose = { overlay = null },
                    onPicked = {
                        overlay = null
                        tabIndex = Tab.NOW.ordinal
                    },
                )
                key.startsWith(Overlay.DETAIL_PREFIX) -> {
                    val metric = runCatching { Metric.valueOf(key.removePrefix(Overlay.DETAIL_PREFIX)) }.getOrNull()
                    if (metric != null) MetricDetailScreen(vm = vm, metric = metric, onBack = { overlay = null })
                }
            }
        }
    }
}
