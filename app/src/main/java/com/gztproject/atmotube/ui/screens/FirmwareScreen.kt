package com.gztproject.atmotube.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.atmotube.core.Firmware
import com.gztproject.atmotube.core.batteryAllowsUpdate
import com.gztproject.atmotube.core.compareFirmware
import com.gztproject.atmotube.ota.FirmwareStage
import com.gztproject.atmotube.ota.OTA_HOST
import com.gztproject.atmotube.service.LinkStatus
import com.gztproject.atmotube.ui.AppViewModel
import com.gztproject.atmotube.ui.components.NoticeCard
import com.gztproject.atmotube.ui.components.SectionHeader
import com.gztproject.atmotube.ui.components.StatusPill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirmwareScreen(vm: AppViewModel, onBack: () -> Unit) {
    val controller = vm.controller
    val updater = controller.firmware
    val status by controller.status.collectAsStateWithLifecycle()
    val live by controller.live.collectAsStateWithLifecycle()
    val installed by controller.firmwareVersion.collectAsStateWithLifecycle()
    val stage by updater.stage.collectAsStateWithLifecycle()
    val connected = status == LinkStatus.CONNECTED
    val battery = live.reading?.batteryLevel?.takeIf { it in 0..100 }
    val batteryOk = batteryAllowsUpdate(battery, live.charging)
    var askOnline by remember { mutableStateOf(false) }
    var askInstall by remember { mutableStateOf(false) }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) updater.loadFile(uri)
    }

    // An update takes minutes; keep the screen from sleeping while this page shows it.
    val view = LocalView.current
    val installing = stage is FirmwareStage.Installing
    DisposableEffect(installing) {
        view.keepScreenOn = installing
        onDispose { view.keepScreenOn = false }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Firmware update") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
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
            SettingsCard {
                Column(Modifier.padding(16.dp)) {
                    StatusPill(status)
                    Spacer(Modifier.height(10.dp))
                    InfoRow("Installed firmware", installed ?: "—")
                    InfoRow("Battery", battery?.let { "$it %" + if (live.charging) ", charging" else "" } ?: "—")
                }
            }

            when (val s = stage) {
                FirmwareStage.Idle, FirmwareStage.UpToDate, is FirmwareStage.Done, is FirmwareStage.Failed -> {
                    when (s) {
                        FirmwareStage.UpToDate -> NoticeCard(
                            "No newer firmware",
                            "Atmotube's server has nothing newer than ${installed ?: "what is installed"}.",
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        is FirmwareStage.Done -> NoticeCard(
                            "Firmware ${s.version} installed",
                            "The device restarted with the new firmware and kept it. The app is reconnecting.",
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        is FirmwareStage.Failed -> NoticeCard(
                            "Update not done",
                            s.message,
                            icon = Icons.Outlined.ErrorOutline,
                            tone = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        else -> Unit
                    }
                    SectionHeader("Get a firmware")
                    SettingsCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Caption(
                                "Ask Atmotube's update server for a newer firmware, or pick a firmware file (.bin) you already have. " +
                                    "Asking the server needs the device connected.",
                            )
                            Button(onClick = { askOnline = true }, enabled = connected && installed != null, modifier = Modifier.fillMaxWidth()) {
                                Text("Check for an update")
                            }
                            OutlinedButton(onClick = { pickFile.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Install from a file")
                            }
                        }
                    }
                }

                FirmwareStage.Checking -> Working("Asking Atmotube's update server")

                is FirmwareStage.Offered -> {
                    SectionHeader("Update available")
                    SettingsCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            InfoRow("Offered", s.firmware.version)
                            InfoRow("Installed", installed ?: "—")
                            s.firmware.notes?.let { Caption(it) }
                            Button(onClick = { updater.download(s.firmware) }, modifier = Modifier.fillMaxWidth()) { Text("Download") }
                            TextButton(onClick = updater::reset) { Text("Not now") }
                        }
                    }
                }

                is FirmwareStage.Downloading -> Working("Downloading firmware ${s.version}")

                is FirmwareStage.Ready -> {
                    SectionHeader("Ready to install")
                    SettingsCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            InfoRow("Firmware", s.image.version)
                            InfoRow("Installed", installed ?: "—")
                            InfoRow("Size", "${s.image.sizeBytes / 1024} KB")
                            InfoRow("Source", s.source)
                            s.notes?.let { Caption(it) }
                            val order = compareFirmware(s.image.version, installed)
                            when {
                                order == null -> Warning("The app could not compare this with the installed version.")
                                order == 0 -> Warning("This is the version that is already installed.")
                                order < 0 -> Warning("This is older than the installed version. The device may refuse it or behave differently afterwards.")
                            }
                            if (!connected) Warning("Connect the device before installing.")
                            if (connected && !batteryOk) {
                                Warning("Charge the device to ${Firmware.MIN_BATTERY_PERCENT} % or plug it in before installing.")
                            }
                            Button(
                                onClick = { askInstall = true },
                                enabled = connected && batteryOk,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Install ${s.image.version}") }
                            TextButton(onClick = updater::reset) { Text("Cancel") }
                        }
                    }
                }

                is FirmwareStage.Installing -> {
                    SectionHeader("Installing ${s.version}")
                    SettingsCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            FirmwareStage.Step.entries.forEach { step ->
                                val state = when {
                                    step.ordinal < s.step.ordinal -> "✓ "
                                    step == s.step -> "● "
                                    else -> "○ "
                                }
                                Text(
                                    state + step.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (step == s.step) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (s.step == FirmwareStage.Step.UPLOAD && s.totalBytes > 0) {
                                LinearProgressIndicator(
                                    progress = { (s.sentBytes.toFloat() / s.totalBytes).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Caption("${s.sentBytes / 1024} of ${s.totalBytes / 1024} KB")
                            } else {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            Caption(
                                "Keep the phone next to the device and leave the app open. After the restart the app waits " +
                                    "a minute or two before it checks the device.",
                            )
                            if (s.step == FirmwareStage.Step.UPLOAD || s.step == FirmwareStage.Step.VALIDATE) {
                                TextButton(onClick = updater::cancelUpload) { Text("Stop") }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Caption(
                "The firmware is installed the way Atmotube's own tool does it: the device tries the new firmware once " +
                    "and it is kept only after the device has started with it. Atmotube's tool does this over USB; " +
                    "this app does it over Bluetooth.",
            )
        }
    }

    if (askOnline) {
        AlertDialog(
            onDismissRequest = { askOnline = false },
            title = { Text("Contact Atmotube's server?") },
            text = {
                Text(
                    "The app asks $OTA_HOST whether there is a newer firmware. The request carries the device's " +
                        "MAC address and its firmware version, so Atmotube can see that this device is in use and " +
                        "from which internet address. Nothing else is sent, and the app uses the internet for nothing else.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askOnline = false
                    updater.checkOnline()
                }) { Text("Ask the server") }
            },
            dismissButton = { TextButton(onClick = { askOnline = false }) { Text("Cancel") } },
        )
    }
    if (askInstall) {
        val ready = stage as? FirmwareStage.Ready
        AlertDialog(
            onDismissRequest = { askInstall = false },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null) },
            title = { Text("Install firmware ${ready?.image?.version.orEmpty()}?") },
            text = {
                Text(
                    "This takes several minutes. Keep the phone next to the device, leave the app open and do not " +
                        "switch the device off. Sync the device's memory first if you want its stored readings: " +
                        "an update may clear them.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askInstall = false
                    updater.install()
                }) { Text("Install") }
            },
            dismissButton = { TextButton(onClick = { askInstall = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Working(text: String) {
    SettingsCard(Modifier.padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Warning(text: String) {
    Row {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}
