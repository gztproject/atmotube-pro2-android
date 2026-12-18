package com.gztproject.atmotube.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.atmotube.core.ButtonMode
import com.gztproject.atmotube.core.ButtonSetting
import com.gztproject.atmotube.core.HistoryMode
import com.gztproject.atmotube.core.IntervalMode
import com.gztproject.atmotube.core.ReadingInterval
import com.gztproject.atmotube.service.LinkStatus
import com.gztproject.atmotube.ui.AppViewModel
import com.gztproject.atmotube.ui.components.NoticeCard
import com.gztproject.atmotube.ui.components.SectionHeader

private val intervalChoices = listOf(1, 5, 10, 30, 60)
private const val UNAVAILABLE = "This firmware did not answer the command for this setting."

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
                title = { Text("Advanced settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = controller::refreshAdvanced, enabled = canEdit) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Read settings from the device")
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
                    title = "Device not connected",
                    text = "These settings are read from and stored on the device. Connect it first; listen-only mode is not enough.",
                    icon = Icons.Outlined.WarningAmber,
                    tone = MaterialTheme.colorScheme.error,
                )
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))

            SectionHeader("About this device")
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Serial number", state.serial ?: "—")
                    InfoRow("Firmware", firmware ?: "—")
                    InfoRow("Hardware", state.hardware ?: "—")
                    InfoRow("Battery health", state.battery?.let { "${it.healthPercent} %" } ?: "—")
                    InfoRow("Charge cycles", state.battery?.cycles?.toString() ?: "—")
                    if (state.battery == null && state.loaded) Unavailable(state.replies["battery status"])
                }
            }

            SectionHeader("Readings")
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption(
                        "How often the device reports a value, and how the measurements taken in between are combined into it.",
                    )
                    val interval = state.interval
                    if (interval == null && state.loaded) Unavailable(state.replies["interval"])
                    Label("Every")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (intervalChoices + listOfNotNull(interval?.seconds)).distinct().sorted().forEach { seconds ->
                            FilterChip(
                                selected = interval?.seconds == seconds,
                                onClick = { interval?.let { controller.setReadingInterval(it.copy(seconds = seconds)) } },
                                label = { Text(if (seconds == 1) "1 second" else "$seconds seconds") },
                                enabled = canEdit && interval != null,
                            )
                        }
                    }
                    Label("Report the")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IntervalMode.entries.forEach { mode ->
                            FilterChip(
                                selected = interval?.mode == mode,
                                onClick = { interval?.let { controller.setReadingInterval(ReadingInterval(it.seconds, mode)) } },
                                label = { Text(mode.label) },
                                enabled = canEdit && interval != null,
                            )
                        }
                    }
                }
            }

            SectionHeader("Button")
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption("What the light shows when you press the button on the device.")
                    val button = state.button
                    if (button == null && state.loaded) Unavailable(state.replies["button mode"])
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ButtonMode.entries.forEach { mode ->
                            FilterChip(
                                selected = button?.mode == mode,
                                onClick = { button?.let { controller.setButton(it.copy(mode = mode)) } },
                                label = { Text(mode.label) },
                                enabled = canEdit && button != null,
                            )
                        }
                    }
                    SwitchLine(
                        "A press also runs the particle sensor",
                        checked = button?.startsPm == true,
                        enabled = canEdit && button != null,
                    ) { checked -> button?.let { controller.setButton(ButtonSetting(it.mode, checked)) } }
                }
            }

            SectionHeader("VOC sensor")
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption(
                        "The gas sensor behind the VOC index, TVOC and NOx. Switching it off saves the device's " +
                            "battery; those three readings stop until it is on again.",
                    )
                    if (state.vocOn == null && state.loaded) Unavailable(state.replies["voc mode"])
                    SwitchLine("VOC sensor on", checked = state.vocOn == true, enabled = canEdit && state.vocOn != null) { checked ->
                        if (checked) controller.setVocSensor(true) else confirmVocOff = true
                    }
                }
            }

            SectionHeader("Device memory")
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption(
                        "What each record in the device's memory holds. Particle counts add the number of particles " +
                            "per size and their typical size; GPS details add altitude, satellites and accuracy.",
                    )
                    if (state.historyMode == null && state.loaded) Unavailable(state.replies["history mode"])
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HistoryMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.historyMode == mode,
                                onClick = { controller.setHistoryMode(mode) },
                                label = { Text(mode.label) },
                                enabled = canEdit && state.historyMode != null,
                            )
                        }
                    }
                }
            }

            SectionHeader("Maintenance")
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    Caption("Runs the particle sensor's fan cleaning cycle.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { confirmClean = true }, enabled = canEdit) { Text("Clean particle sensor") }
                }
            }
            HorizontalDivider(Modifier.padding(top = 20.dp, bottom = 8.dp))
            Caption(
                "These commands come from Atmotube's own command-line tool. They have not been checked against " +
                    "every firmware version; if one misbehaves, the shell console shows the device's raw replies.",
            )
        }
    }

    if (confirmVocOff) {
        AlertDialog(
            onDismissRequest = { confirmVocOff = false },
            title = { Text("Switch the VOC sensor off?") },
            text = { Text("VOC index, TVOC and NOx stop until you switch it back on, and VOC alerts stop with them. The sensor may need a while to settle after it is switched back on.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmVocOff = false
                    controller.setVocSensor(false)
                }) { Text("Switch off") }
            },
            dismissButton = { TextButton(onClick = { confirmVocOff = false }) { Text("Cancel") } },
        )
    }
    if (confirmClean) {
        AlertDialog(
            onDismissRequest = { confirmClean = false },
            title = { Text("Clean the particle sensor?") },
            text = { Text("The fan runs its cleaning cycle now. Keep the device's air openings clear.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClean = false
                    controller.cleanPmSensor()
                }) { Text("Clean") }
            },
            dismissButton = { TextButton(onClick = { confirmClean = false }) { Text("Cancel") } },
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
        if (reply.isNullOrEmpty()) UNAVAILABLE else "The app could not read the device's answer: \"$reply\"",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun SwitchLine(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
