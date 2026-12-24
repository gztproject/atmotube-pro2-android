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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.R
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
import com.gztproject.airlibre.ui.components.phrase
import com.gztproject.airlibre.ui.components.phrases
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
    val phrases = phrases()
    val nothingStored = stringResource(R.string.device_nothing_stored)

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
        Text(
            stringResource(R.string.device_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
        )

        problem?.let { text ->
            NoticeCard(
                title = stringResource(R.string.device_problem_title),
                text = text,
                icon = Icons.Outlined.ErrorOutline,
                tone = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 12.dp),
                action = { TextButton(onClick = controller::clearProblem) { Text(stringResource(R.string.action_dismiss)) } },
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
                        Text(device?.name ?: stringResource(R.string.device_none), style = MaterialTheme.typography.titleLarge)
                        Text(
                            device?.address ?: stringResource(R.string.device_pick),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                StatusPill(status)
                Spacer(Modifier.height(14.dp))
                InfoRow(
                    stringResource(R.string.device_firmware),
                    firmware ?: if (connected) stringResource(R.string.device_reading) else "—",
                )
                if (passive) {
                    InfoRow(
                        stringResource(R.string.device_last_broadcast),
                        if (lastHeard > 0) relativeTime(lastHeard) else stringResource(R.string.device_nothing_heard),
                    )
                }
                InfoRow(
                    stringResource(R.string.metric_battery),
                    live.reading?.let { batteryLabel(it.batteryLevel, it.errorFlags, phrases) } ?: "—",
                )
                InfoRow(
                    stringResource(R.string.device_connected),
                    connectedSince?.takeIf { connected }
                        ?.let { stringResource(R.string.device_connected_since, SimpleDateFormat(clock, locale).format(Date(it))) }
                        ?: "—",
                )
                InfoRow(stringResource(R.string.device_last_reading), if (live.updatedAt > 0) relativeTime(live.updatedAt) else "—")
                Spacer(Modifier.height(16.dp))
                // Wraps: "Stop listening", "Switch" and "Forget" do not fit one line on a narrow phone.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        device == null -> Button(onClick = onFindDevice) { Text(stringResource(R.string.device_find)) }
                        status == LinkStatus.UPDATING -> Button(onClick = onOpenFirmware) {
                            Text(stringResource(R.string.device_show_update))
                        }
                        // Nothing can connect without Bluetooth or the permission, so the button fixes that first.
                        status == LinkStatus.BLUETOOTH_OFF -> Button(onClick = onEnableBluetooth) {
                            Text(stringResource(R.string.action_turn_on_bluetooth))
                        }
                        status == LinkStatus.NO_PERMISSION -> Button(onClick = onRequestPermissions) {
                            Text(stringResource(R.string.device_allow_bluetooth))
                        }
                        status == LinkStatus.DISCONNECTED -> Button(onClick = controller::reconnect) {
                            Text(stringResource(R.string.action_connect))
                        }
                        else -> FilledTonalButton(onClick = controller::disconnect) {
                            Text(
                                stringResource(
                                    if (status == LinkStatus.LISTENING) R.string.device_stop_listening else R.string.action_disconnect,
                                ),
                            )
                        }
                    }
                    if (device != null) {
                        OutlinedButton(onClick = onFindDevice) {
                            Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.device_switch))
                        }
                        TextButton(onClick = { confirmForget = true }) { Text(stringResource(R.string.device_forget)) }
                    }
                }
            }
        }

        // ---- Link mode ----
        if (device != null) {
            SectionHeader(stringResource(R.string.device_link_header))
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !passive,
                            onClick = { vm.settings.setPassiveMode(false) },
                            label = { Text(stringResource(R.string.device_mode_connected)) },
                        )
                        FilterChip(
                            selected = passive,
                            onClick = { vm.settings.setPassiveMode(true) },
                            label = { Text(stringResource(R.string.device_mode_listen)) },
                        )
                    }
                    Text(
                        stringResource(if (passive) R.string.device_mode_listen_text else R.string.device_mode_connected_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (passive) {
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.device_listen), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PassiveMode.PERIODS_S.forEach { seconds ->
                                FilterChip(
                                    selected = passivePeriod == seconds,
                                    onClick = { vm.settings.setPassivePeriodS(seconds) },
                                    label = { Text(PassiveMode.periodLabel(seconds, phrases)) },
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.device_listen_text),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }

        // ---- Device memory ----
        SectionHeader(stringResource(R.string.device_memory_header))
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.device_memory_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                InfoRow(
                    stringResource(R.string.device_last_sync),
                    if (lastSync > 0) relativeTime(lastSync) else stringResource(R.string.device_never),
                )
                val resultText = when (val r = history.lastResult) {
                    is HistoryResult.Done -> pluralStringResource(R.plurals.device_sync_result, r.files, r.records, r.files) +
                        when {
                            r.rejected <= 0 -> ""
                            r.kept > 0 -> " " + stringResource(R.string.device_sync_damaged_kept, r.rejected)
                            else -> " " + stringResource(R.string.device_sync_damaged, r.rejected)
                        }
                    HistoryResult.NothingNew -> stringResource(R.string.device_sync_nothing)
                    is HistoryResult.Failed -> stringResource(R.string.device_sync_failed, r.message)
                    null -> null
                }
                resultText?.let { InfoRow(stringResource(R.string.device_sync_result_label), it) }
                if (history.syncing) {
                    val p = history.progress
                    Spacer(Modifier.height(10.dp))
                    if (p != null && p.totalBytes > 0) {
                        LinearProgressIndicator(
                            progress = { (p.bytes.toFloat() / p.totalBytes).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            stringResource(R.string.device_sync_file, p.file, p.files),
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
                    Text(stringResource(if (history.syncing) R.string.device_syncing else R.string.device_sync_now))
                }
            }
        }

        // ---- Stored data ----
        SectionHeader(stringResource(R.string.device_stored_header))
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                val s = summary
                InfoRow(stringResource(R.string.device_stored_readings), s?.rows?.let { String.format(locale, "%,d", it) } ?: "—")
                InfoRow(stringResource(R.string.device_stored_from_device), s?.fromDevice?.let { String.format(locale, "%,d", it) } ?: "—")
                InfoRow(
                    stringResource(R.string.device_stored_oldest),
                    s?.oldest?.let { formatDateTime(it, locale, clock) } ?: "—",
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = {
                    scope.launch {
                        val result = vm.exportCsv(null)
                        if (result == null) {
                            Toast.makeText(context, nothingStored, Toast.LENGTH_SHORT).show()
                        } else {
                            shareCsv(context, result.first)
                        }
                    }
                }, enabled = (s?.rows ?: 0) > 0) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.device_export_all))
                }
            }
        }

        // ---- Sensors ----
        SectionHeader(stringResource(R.string.device_sensors_header)) {
            IconButton(onClick = controller::refreshDeviceConfig, enabled = connected && !config.busy) {
                Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.device_read_settings))
            }
        }
        SensorSettings(vm, connected)

        // ---- Tools ----
        SectionHeader(stringResource(R.string.device_tools_header))
        SettingsCard {
            ListItem(
                headlineContent = { Text(stringResource(R.string.calibration_title)) },
                supportingContent = { Text(stringResource(R.string.device_tool_calibration_text)) },
                leadingContent = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable(onClick = onOpenCalibration),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.device_tool_advanced)) },
                supportingContent = { Text(stringResource(R.string.device_tool_advanced_text)) },
                leadingContent = { Icon(Icons.Outlined.Memory, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable(onClick = onOpenAdvanced),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.firmware_title)) },
                supportingContent = { Text(stringResource(R.string.device_tool_firmware_text)) },
                leadingContent = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.clickable(onClick = onOpenFirmware),
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.device_tool_console)) },
                supportingContent = { Text(stringResource(R.string.device_tool_console_text)) },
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
            title = {
                Text(
                    device?.name?.let { stringResource(R.string.device_forget_title, it) }
                        ?: stringResource(R.string.device_forget_title_unnamed),
                )
            },
            text = { Text(stringResource(R.string.device_forget_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    controller.forget()
                }) { Text(stringResource(R.string.device_forget)) }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.action_cancel)) } },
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
                    stringResource(if (passive) R.string.device_sensors_need_connection else R.string.device_sensors_connect),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            if (config.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 12.dp))
            config.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
            }

            Text(stringResource(R.string.device_pm_header), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.device_pm_text),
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
                        label = { Text(phrase(mode.label)) },
                        enabled = !config.busy && pm != null,
                    )
                }
            }
            ToggleRow(
                stringResource(R.string.device_pm_while_charging),
                checked = pm?.charging == true,
                onChange = { checked -> pm?.let { controller.setPmMode(it.mode, checked) } },
                modifier = Modifier.padding(top = 4.dp),
                enabled = !config.busy && pm != null,
            )
            OutlinedButton(onClick = controller::measurePmNow, enabled = !pmMeasuring, modifier = Modifier.padding(top = 4.dp)) {
                Text(stringResource(if (pmMeasuring) R.string.device_measuring else R.string.device_measure_particles))
            }

            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            Text(stringResource(R.string.device_gnss_header), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.device_gnss_text),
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
                        label = { Text(phrase(mode.label)) },
                        enabled = !config.busy && gnss != null,
                    )
                }
            }
            if (gnss?.mode == GnssMode.TIMER) {
                var minutes by remember(gnss) { mutableIntStateOf(gnssTimerEditor(gnss)) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        stringResource(R.string.device_gnss_fix_every),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    // Fewer minutes between fixes means a fix more often.
                    IconButton(onClick = { minutes = (minutes - 1).coerceAtLeast(1) }) {
                        Icon(Icons.Outlined.Remove, contentDescription = stringResource(R.string.device_more_often))
                    }
                    Text("$minutes min", style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { minutes = (minutes + 1).coerceAtMost(60) }) {
                        Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.device_less_often))
                    }
                    TextButton(onClick = { controller.setGnssTimer(minutes) }, enabled = minutes != gnssTimerEditor(gnss) && !config.busy) {
                        Text(stringResource(R.string.action_apply))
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
