package com.gztproject.airlibre.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.ButtonMode
import com.gztproject.airlibre.core.ButtonSetting
import com.gztproject.airlibre.core.HistoryMode
import com.gztproject.airlibre.core.IntervalMode
import com.gztproject.airlibre.core.ReadingInterval
import com.gztproject.airlibre.service.LinkStatus
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.NoticeCard
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.ToggleRow
import com.gztproject.airlibre.ui.components.phrase

private val intervalChoices = listOf(1, 5, 10, 30, 60)

/**
 * Device settings the vendor's command-line tool exposes and the official app does not show.
 * Every value is read from the device; one it does not report is shown as unavailable.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdvancedScreen(vm: AppViewModel, onBack: () -> Unit) {
    val controller = vm.controller
    val status by controller.status.collectAsStateWithLifecycle()
    val state by controller.advanced.collectAsStateWithLifecycle()
    val firmware by controller.firmwareVersion.collectAsStateWithLifecycle()
    val connected = status == LinkStatus.CONNECTED
    val canEdit = connected && !state.busy
    val snackbar = remember { SnackbarHostState() }
    var confirmVocOff by remember { mutableStateOf(false) }
    var confirmClean by remember { mutableStateOf(false) }

    LaunchedEffect(connected) {
        if (connected && !state.loaded && !state.busy) controller.refreshAdvanced()
    }
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        controller.clearAdvancedMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.device_tool_advanced)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                },
                actions = {
                    IconButton(onClick = controller::refreshAdvanced, enabled = canEdit) {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.device_read_settings))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)),
        ) {
            if (!connected) {
                NoticeCard(
                    title = stringResource(R.string.not_connected_title),
                    text = stringResource(R.string.advanced_not_connected_text),
                    icon = Icons.Outlined.WarningAmber,
                    tone = MaterialTheme.colorScheme.error,
                )
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))

            SectionHeader(stringResource(R.string.advanced_about))
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.advanced_serial), state.serial ?: "—")
                    InfoRow(stringResource(R.string.device_firmware), firmware ?: "—")
                    InfoRow(stringResource(R.string.advanced_hardware), state.hardware ?: "—")
                    InfoRow(stringResource(R.string.advanced_battery_health), state.battery?.let { "${it.healthPercent} %" } ?: "—")
                    InfoRow(stringResource(R.string.advanced_charge_cycles), state.battery?.cycles?.toString() ?: "—")
                    if (state.battery == null && state.loaded) Unavailable(state.replies["battery status"])
                }
            }

            SectionHeader(stringResource(R.string.advanced_readings))
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption(stringResource(R.string.advanced_interval_text))
                    val interval = state.interval
                    if (interval == null && state.loaded) Unavailable(state.replies["interval"])
                    Label(stringResource(R.string.advanced_every))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (intervalChoices + listOfNotNull(interval?.seconds)).distinct().sorted().forEach { seconds ->
                            FilterChip(
                                selected = interval?.seconds == seconds,
                                onClick = { interval?.let { controller.setReadingInterval(it.copy(seconds = seconds)) } },
                                label = { Text(pluralStringResource(R.plurals.advanced_seconds, seconds, seconds)) },
                                enabled = canEdit && interval != null,
                            )
                        }
                    }
                    Label(stringResource(R.string.advanced_report_the))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IntervalMode.entries.forEach { mode ->
                            FilterChip(
                                selected = interval?.mode == mode,
                                onClick = { interval?.let { controller.setReadingInterval(ReadingInterval(it.seconds, mode)) } },
                                label = { Text(phrase(mode.label)) },
                                enabled = canEdit && interval != null,
                            )
                        }
                    }
                }
            }

            SectionHeader(stringResource(R.string.advanced_button))
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption(stringResource(R.string.advanced_button_text))
                    val button = state.button
                    if (button == null && state.loaded) Unavailable(state.replies["button mode"])
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ButtonMode.entries.forEach { mode ->
                            FilterChip(
                                selected = button?.mode == mode,
                                onClick = { button?.let { controller.setButton(it.copy(mode = mode)) } },
                                label = { Text(phrase(mode.label)) },
                                enabled = canEdit && button != null,
                            )
                        }
                    }
                    SwitchLine(
                        stringResource(R.string.advanced_button_pm),
                        checked = button?.startsPm == true,
                        enabled = canEdit && button != null,
                    ) { checked -> button?.let { controller.setButton(ButtonSetting(it.mode, checked)) } }
                }
            }

            SectionHeader(stringResource(R.string.advanced_voc))
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption(stringResource(R.string.advanced_voc_text))
                    if (state.vocOn == null && state.loaded) Unavailable(state.replies["voc mode"])
                    SwitchLine(stringResource(R.string.advanced_voc_on), checked = state.vocOn == true, enabled = canEdit && state.vocOn != null) { checked ->
                        if (checked) controller.setVocSensor(true) else confirmVocOff = true
                    }
                }
            }

            SectionHeader(stringResource(R.string.device_memory_header))
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption(stringResource(R.string.advanced_memory_text))
                    if (state.historyMode == null && state.loaded) Unavailable(state.replies["history mode"])
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HistoryMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.historyMode == mode,
                                onClick = { controller.setHistoryMode(mode) },
                                label = { Text(phrase(mode.label)) },
                                enabled = canEdit && state.historyMode != null,
                            )
                        }
                    }
                }
            }

            SectionHeader(stringResource(R.string.advanced_maintenance))
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption(stringResource(R.string.advanced_clean_text))
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { confirmClean = true }, enabled = canEdit) { Text(stringResource(R.string.advanced_clean)) }
                }
            }
            HorizontalDivider(Modifier.padding(top = 20.dp, bottom = 8.dp))
            Caption(stringResource(R.string.advanced_note))
        }
    }

    if (confirmVocOff) {
        AlertDialog(
            onDismissRequest = { confirmVocOff = false },
            title = { Text(stringResource(R.string.advanced_voc_off_title)) },
            text = { Text(stringResource(R.string.advanced_voc_off_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmVocOff = false
                    controller.setVocSensor(false)
                }) { Text(stringResource(R.string.advanced_switch_off)) }
            },
            dismissButton = { TextButton(onClick = { confirmVocOff = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (confirmClean) {
        AlertDialog(
            onDismissRequest = { confirmClean = false },
            title = { Text(stringResource(R.string.advanced_clean_title)) },
            text = { Text(stringResource(R.string.advanced_clean_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClean = false
                    controller.cleanPmSensor()
                }) { Text(stringResource(R.string.advanced_clean_action)) }
            },
            dismissButton = { TextButton(onClick = { confirmClean = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun Unavailable(reply: String?) {
    Text(
        if (reply.isNullOrEmpty()) stringResource(R.string.advanced_unavailable) else stringResource(R.string.advanced_bad_answer, reply),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun SwitchLine(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    ToggleRow(text, checked = checked, onChange = onChange, modifier = Modifier.padding(top = 4.dp), enabled = enabled)
}
