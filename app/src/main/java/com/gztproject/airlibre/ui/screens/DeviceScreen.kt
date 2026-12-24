package com.gztproject.airlibre.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.ble.HistoryResult
import com.gztproject.airlibre.core.GnssMode
import com.gztproject.airlibre.core.PassiveMode
import com.gztproject.airlibre.core.batteryLabel
import com.gztproject.airlibre.core.gnssModeChoices
import com.gztproject.airlibre.core.gnssTimerEditor
import com.gztproject.airlibre.core.pmModeChoices
import com.gztproject.airlibre.service.LinkStatus
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.NoticeCard
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.StatusPill
import com.gztproject.airlibre.ui.components.ScrollToTopOnReselect
import com.gztproject.airlibre.ui.components.ToggleRow
import com.gztproject.airlibre.ui.components.appClockPattern
import com.gztproject.airlibre.ui.components.appLocale
import com.gztproject.airlibre.ui.components.formatDateTime
import com.gztproject.airlibre.ui.components.relativeTime
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun DeviceScreen(
    vm: AppViewModel,
    contentPadding: PaddingValues,
    reselected: Int,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onFindDevice: () -> Unit,
    onOpenConsole: () -> Unit,
    onOpenCalibration: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenFirmware: () -> Unit,
) {
    val controller = vm.controller
    val device by vm.settings.device.collectAsStateWithLifecycle()
    val status by controller.status.collectAsStateWithLifecycle()
    val live by controller.live.collectAsStateWithLifecycle()
    val firmware by controller.firmwareVersion.collectAsStateWithLifecycle()
    val connectedSince by controller.connectedSince.collectAsStateWithLifecycle()
    val problem by controller.problem.collectAsStateWithLifecycle()
    val history by controller.history.collectAsStateWithLifecycle()
    val lastSync by vm.settings.lastHistorySync.collectAsStateWithLifecycle()
    val summary by vm.storeSummary.collectAsStateWithLifecycle()
    val config by controller.config.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmForget by remember { mutableStateOf(false) }
    val connected = status == LinkStatus.CONNECTED
    val passive by vm.settings.passiveMode.collectAsStateWithLifecycle()
    val passivePeriod by vm.settings.passivePeriodS.collectAsStateWithLifecycle()
    val lastHeard by controller.lastHeardAt.collectAsStateWithLifecycle()
    val locale = appLocale()
    val clock = appClockPattern()

    LaunchedEffect(connected) {
        if (connected && config.pm == null && !config.busy) controller.refreshDeviceConfig()
    }

    val scroll = rememberScrollState()
    ScrollToTopOnReselect(reselected) { scroll.animateScrollTo(0) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
    ) {
        Text("Device", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))

        problem?.let { text ->
            NoticeCard(
                title = "Connection",
                text = text,
                icon = Icons.Outlined.ErrorOutline,
                tone = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 12.dp),
                action = { TextButton(onClick = controller::clearProblem) { Text("Dismiss") } },
            )
        }

        // ---- Device card ----
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Air, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(device?.name ?: "No device", style = MaterialTheme.typography.titleLarge)
                        Text(
                            device?.address ?: "Pick your Atmotube to start",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                StatusPill(status)
                Spacer(Modifier.height(14.dp))
                InfoRow("Firmware", firmware ?: if (connected) "Reading…" else "—")
                if (passive) InfoRow("Last broadcast", if (lastHeard > 0) relativeTime(lastHeard) else "Nothing heard yet")
                InfoRow(
                    "Battery",
                    live.reading?.let { batteryLabel(it.batteryLevel, it.errorFlags) } ?: "—",
                )
                InfoRow(
                    "Connected",
                    connectedSince?.takeIf { connected }?.let { "since " + SimpleDateFormat(clock, locale).format(Date(it)) } ?: "—",
                )
                InfoRow("Last reading", if (live.updatedAt > 0) relativeTime(live.updatedAt) else "—")
                Spacer(Modifier.height(16.dp))
                // Wraps: "Stop listening", "Switch" and "Forget" do not fit one line on a narrow phone.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        device == null -> Button(onClick = onFindDevice) { Text("Find device") }
                        status == LinkStatus.UPDATING -> Button(onClick = onOpenFirmware) { Text("Show update") }
                        // Nothing can connect without Bluetooth or the permission, so the button fixes that first.
                        status == LinkStatus.BLUETOOTH_OFF -> Button(onClick = onEnableBluetooth) { Text("Turn on Bluetooth") }
                        status == LinkStatus.NO_PERMISSION -> Button(onClick = onRequestPermissions) { Text("Allow Bluetooth") }
                        status == LinkStatus.DISCONNECTED -> Button(onClick = controller::reconnect) { Text("Connect") }
                        else -> FilledTonalButton(onClick = controller::disconnect) {
                            Text(if (status == LinkStatus.LISTENING) "Stop listening" else "Disconnect")
                        }
                    }
                    if (device != null) {
                        OutlinedButton(onClick = onFindDevice) {
                            Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Switch")
                        }
                        TextButton(onClick = { confirmForget = true }) { Text("Forget") }
                    }
                }
            }
        }

        // ---- Link mode ----
        if (device != null) {
            SectionHeader("How the phone gets readings")
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !passive, onClick = { vm.settings.setPassiveMode(false) }, label = { Text("Connected") })
                        FilterChip(selected = passive, onClick = { vm.settings.setPassiveMode(true) }, label = { Text("Listen only") })
                    }
                    Text(
                        if (passive) {
                            "No connection is held. The phone picks up the readings the Atmotube broadcasts. " +
                                "Needs firmware 3.1.0 or newer. " +
                                "No particle counts, no GPS, and device settings, memory sync and calibration need Connected."
                        } else {
                            "A Bluetooth connection is held. Readings arrive every second, with particle counts and GPS, " +
                                "and device settings, memory sync and calibration work."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (passive) {
                        Spacer(Modifier.height(12.dp))
                        Text("Listen", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PassiveMode.PERIODS_S.forEach { seconds ->
                                FilterChip(
                                    selected = passivePeriod == seconds,
                                    onClick = { vm.settings.setPassivePeriodS(seconds) },
                                    label = { Text(PassiveMode.periodLabel(seconds)) },
                                )
                            }
                        }
                        Text(
                            "Listening less often uses less of the phone's battery. Every 5 minutes is too coarse for the " +
                                "ventilation meter. While the phone sleeps deeply, looks can come later than set.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }

        // ---- Device memory ----
        SectionHeader("Device memory")
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "The Atmotube keeps recording while the phone is away. Syncing copies those readings into the charts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                InfoRow("Last sync", if (lastSync > 0) relativeTime(lastSync) else "Never")
                val resultText = when (val r = history.lastResult) {
                    is HistoryResult.Done -> "${r.records} readings from ${r.files} file${if (r.files == 1) "" else "s"}" +
                        if (r.rejected > 0) " (${r.rejected} damaged skipped" + (if (r.kept > 0) ", raw data kept)" else ")") else ""
                    HistoryResult.NothingNew -> "Nothing new on the device"
                    is HistoryResult.Failed -> "Failed: ${r.message}"
                    null -> null
                }
                resultText?.let { InfoRow("Result", it) }
                if (history.syncing) {
                    val p = history.progress
                    Spacer(Modifier.height(10.dp))
                    if (p != null && p.totalBytes > 0) {
                        LinearProgressIndicator(
                            progress = { (p.bytes.toFloat() / p.totalBytes).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "File ${p.file} of ${p.files}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(onClick = { controller.syncHistory() }, enabled = connected && !history.syncing) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (history.syncing) "Syncing…" else "Sync now")
                }
            }
        }

        // ---- Stored data ----
        SectionHeader("Stored on this phone")
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                val s = summary
                InfoRow("Readings", s?.rows?.let { String.format(locale, "%,d", it) } ?: "—")
                InfoRow("From device memory", s?.fromDevice?.let { String.format(locale, "%,d", it) } ?: "—")
                InfoRow(
                    "Oldest",
                    s?.oldest?.let { formatDateTime(it, locale, clock) } ?: "—",
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = {
                    scope.launch {
                        val result = vm.exportCsv(null)
                        if (result == null) {
                            Toast.makeText(context, "Nothing stored yet", Toast.LENGTH_SHORT).show()
                        } else {
                            shareCsv(context, result.first)
                        }
                    }
                }, enabled = (s?.rows ?: 0) > 0) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Export all as CSV")
                }
            }
        }

        // ---- Sensors ----
        SectionHeader("Sensors") {
            IconButton(onClick = controller::refreshDeviceConfig, enabled = connected && !config.busy) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Read settings from the device")
            }
        }
        SensorSettings(vm, connected)

        // ---- Tools ----
        SectionHeader("Tools")
        SettingsCard {
            ListItem(
                headlineContent = { Text("Calibration") },
                supportingContent = { Text("Recalibrate CO₂ in fresh air, set temperature and humidity offsets") },
                leadingContent = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable(onClick = onOpenCalibration),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Advanced settings") },
                supportingContent = { Text("Reading interval, button, VOC sensor, memory detail, battery health, fan cleaning") },
                leadingContent = { Icon(Icons.Outlined.Memory, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable(onClick = onOpenAdvanced),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Firmware update") },
                supportingContent = { Text("Check for a newer firmware or install one from a file") },
                leadingContent = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable(onClick = onOpenFirmware),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("Shell console") },
                supportingContent = { Text("Send commands to the device and read the link log") },
                leadingContent = { Icon(Icons.Outlined.Terminal, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable(onClick = onOpenConsole),
            )
        }
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("Forget ${device?.name ?: "device"}?") },
            text = { Text("The app disconnects and stops reconnecting. Readings already stored on this phone stay.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    controller.forget()
                }) { Text("Forget") }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SensorSettings(vm: AppViewModel, connected: Boolean) {
    val controller = vm.controller
    val config by controller.config.collectAsStateWithLifecycle()
    val pmMeasuring by controller.pmMeasuring.collectAsStateWithLifecycle()
    val passive by vm.settings.passiveMode.collectAsStateWithLifecycle()

    SettingsCard {
        Column(Modifier.padding(16.dp)) {
            if (!connected) {
                Text(
                    if (passive) {
                        "Sensor settings need a connection. Switch to Connected above to change them."
                    } else {
                        "Connect to the device to change how often its sensors run."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            if (config.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 12.dp))
            config.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }

            Text("Particle sensor", style = MaterialTheme.typography.titleSmall)
            Text(
                "Running it less often saves the device's battery. PM values hold between measurements.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            val pm = config.pm
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pmModeChoices.forEach { mode ->
                    FilterChip(
                        selected = pm?.mode == mode,
                        onClick = { controller.setPmMode(mode, pm?.charging ?: false) },
                        label = { Text(mode.label) },
                        enabled = !config.busy && pm != null,
                    )
                }
            }
            ToggleRow(
                "Keep running while charging",
                checked = pm?.charging == true,
                onChange = { checked -> pm?.let { controller.setPmMode(it.mode, checked) } },
                modifier = Modifier.padding(top = 4.dp),
                enabled = !config.busy && pm != null,
            )
            OutlinedButton(onClick = controller::measurePmNow, enabled = !pmMeasuring, modifier = Modifier.padding(top = 4.dp)) {
                Text(if (pmMeasuring) "Measuring…" else "Measure particles now")
            }

            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            Text("Location (GNSS)", style = MaterialTheme.typography.titleSmall)
            Text(
                "Tags readings with a position. Always on drains the device battery quickly.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            val gnss = config.gnss
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                gnssModeChoices.forEach { mode ->
                    FilterChip(
                        selected = gnss?.mode == mode,
                        onClick = { controller.setGnssMode(mode) },
                        label = { Text(mode.label) },
                        enabled = !config.busy && gnss != null,
                    )
                }
            }
            if (gnss?.mode == GnssMode.TIMER) {
                var minutes by remember(gnss) { mutableIntStateOf(gnssTimerEditor(gnss)) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Fix every", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    // Fewer minutes between fixes means a fix more often.
                    IconButton(onClick = { minutes = (minutes - 1).coerceAtLeast(1) }) {
                        Icon(Icons.Outlined.Remove, contentDescription = "More often")
                    }
                    Text("$minutes min", style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { minutes = (minutes + 1).coerceAtMost(60) }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Less often")
                    }
                    TextButton(onClick = { controller.setGnssTimer(minutes) }, enabled = minutes != gnssTimerEditor(gnss) && !config.busy) {
                        Text("Apply")
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier.fillMaxWidth(),
    ) { content() }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
