package com.gztproject.airlibre.ui.screens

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.Firmware
import com.gztproject.airlibre.core.batteryAllowsUpdate
import com.gztproject.airlibre.core.compareFirmware
import com.gztproject.airlibre.ota.FirmwareStage
import com.gztproject.airlibre.ota.OTA_HOST
import com.gztproject.airlibre.service.LinkStatus
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.NoticeCard
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.StatusPill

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
                title = { Text(stringResource(R.string.firmware_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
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
                    InfoRow(stringResource(R.string.firmware_installed_label), installed ?: "—")
                    InfoRow(
                        stringResource(R.string.metric_battery),
                        when {
                            battery == null -> "—"
                            live.charging -> stringResource(R.string.firmware_battery_charging, battery)
                            else -> stringResource(R.string.firmware_battery_level, battery)
                        },
                    )
                }
            }

            when (val s = stage) {
                FirmwareStage.Idle, FirmwareStage.UpToDate, is FirmwareStage.Done, is FirmwareStage.Failed -> {
                    when (s) {
                        FirmwareStage.UpToDate -> NoticeCard(
                            stringResource(R.string.firmware_none_newer_title),
                            stringResource(
                                R.string.firmware_none_newer_text,
                                installed ?: stringResource(R.string.firmware_what_is_installed),
                            ),
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        is FirmwareStage.Done -> NoticeCard(
                            stringResource(R.string.firmware_done_title, s.version),
                            stringResource(R.string.firmware_done_text),
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        is FirmwareStage.Failed -> NoticeCard(
                            stringResource(R.string.firmware_failed_title),
                            s.message,
                            icon = Icons.Outlined.ErrorOutline,
                            tone = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        else -> Unit
                    }
                    SectionHeader(stringResource(R.string.firmware_get_header))
                    SettingsCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Caption(stringResource(R.string.firmware_get_text))
                            Button(onClick = { askOnline = true }, enabled = connected && installed != null, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.firmware_check))
                            }
                            OutlinedButton(onClick = { pickFile.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.firmware_from_file))
                            }
                        }
                    }
                }

                FirmwareStage.Checking -> Working(stringResource(R.string.firmware_checking))

                is FirmwareStage.Offered -> {
                    SectionHeader(stringResource(R.string.firmware_available_header))
                    SettingsCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            InfoRow(stringResource(R.string.firmware_offered), s.firmware.version)
                            InfoRow(stringResource(R.string.firmware_installed), installed ?: "—")
                            s.firmware.notes?.let { Caption(it) }
                            Button(onClick = { updater.download(s.firmware) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.firmware_download)) }
                            TextButton(onClick = updater::reset) { Text(stringResource(R.string.firmware_not_now)) }
                        }
                    }
                }

                is FirmwareStage.Downloading -> Working(stringResource(R.string.firmware_downloading, s.version))

                is FirmwareStage.Ready -> {
                    SectionHeader(stringResource(R.string.firmware_ready_header))
                    SettingsCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            InfoRow(stringResource(R.string.firmware_firmware), s.image.version)
                            InfoRow(stringResource(R.string.firmware_installed), installed ?: "—")
                            InfoRow(stringResource(R.string.firmware_size), stringResource(R.string.firmware_size_value, s.image.sizeBytes / 1024))
                            InfoRow(stringResource(R.string.firmware_source), stringResource(s.source))
                            s.notes?.let { Caption(it) }
                            val order = compareFirmware(s.image.version, installed)
                            when {
                                order == null -> Warning(stringResource(R.string.firmware_cannot_compare))
                                order == 0 -> Warning(stringResource(R.string.firmware_same_version))
                                order < 0 -> Warning(stringResource(R.string.firmware_older_version))
                            }
                            if (!connected) Warning(stringResource(R.string.firmware_connect_first))
                            if (connected && !batteryOk) {
                                Warning(stringResource(R.string.firmware_charge_first, Firmware.MIN_BATTERY_PERCENT))
                            }
                            Button(
                                onClick = { askInstall = true },
                                enabled = connected && batteryOk,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.firmware_install_version, s.image.version)) }
                            TextButton(onClick = updater::reset) { Text(stringResource(R.string.action_cancel)) }
                        }
                    }
                }

                is FirmwareStage.Installing -> {
                    SectionHeader(stringResource(R.string.firmware_installing_header, s.version))
                    SettingsCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            FirmwareStage.Step.entries.forEach { step ->
                                val state = when {
                                    step.ordinal < s.step.ordinal -> "✓ "
                                    step == s.step -> "● "
                                    else -> "○ "
                                }
                                Text(
                                    state + stringResource(step.label),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (step == s.step) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (s.step == FirmwareStage.Step.UPLOAD && s.totalBytes > 0) {
                                LinearProgressIndicator(
                                    progress = { (s.sentBytes.toFloat() / s.totalBytes).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Caption(stringResource(R.string.firmware_upload_progress, s.sentBytes / 1024, s.totalBytes / 1024))
                            } else {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            Caption(stringResource(R.string.firmware_keep_close))
                            if (s.step == FirmwareStage.Step.UPLOAD || s.step == FirmwareStage.Step.VALIDATE) {
                                TextButton(onClick = updater::cancelUpload) { Text(stringResource(R.string.firmware_stop)) }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Caption(stringResource(R.string.firmware_how_note))
        }
    }

    if (askOnline) {
        AlertDialog(
            onDismissRequest = { askOnline = false },
            title = { Text(stringResource(R.string.firmware_ask_online_title)) },
            text = { Text(stringResource(R.string.firmware_ask_online_text, OTA_HOST)) },
            confirmButton = {
                TextButton(onClick = {
                    askOnline = false
                    updater.checkOnline()
                }) { Text(stringResource(R.string.firmware_ask_server)) }
            },
            dismissButton = { TextButton(onClick = { askOnline = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (askInstall) {
        val ready = stage as? FirmwareStage.Ready
        AlertDialog(
            onDismissRequest = { askInstall = false },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null) },
            title = { Text(stringResource(R.string.firmware_ask_install_title, ready?.image?.version.orEmpty())) },
            text = { Text(stringResource(R.string.firmware_ask_install_text)) },
            confirmButton = {
                TextButton(onClick = {
                    askInstall = false
                    updater.install()
                }) { Text(stringResource(R.string.firmware_install)) }
            },
            dismissButton = { TextButton(onClick = { askInstall = false }) { Text(stringResource(R.string.action_cancel)) } },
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
