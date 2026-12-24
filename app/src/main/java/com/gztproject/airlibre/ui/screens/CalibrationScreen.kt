package com.gztproject.airlibre.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.Calibration
import com.gztproject.airlibre.core.ClimateOffsets
import com.gztproject.airlibre.core.Co2Attempt
import com.gztproject.airlibre.core.Co2Readiness
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.co2Readiness
import com.gztproject.airlibre.core.co2ResultShown
import com.gztproject.airlibre.service.LinkStatus
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.NoticeCard
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.appLocale
import com.gztproject.airlibre.ui.components.relativeTime
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalibrationScreen(vm: AppViewModel, onBack: () -> Unit) {
    val controller = vm.controller
    val status by controller.status.collectAsStateWithLifecycle()
    val live by controller.live.collectAsStateWithLifecycle()
    val samples by controller.co2Samples.collectAsStateWithLifecycle()
    val state by controller.calibration.collectAsStateWithLifecycle()
    val connected = status == LinkStatus.CONNECTED
    val snackbar = remember { SnackbarHostState() }

    // Ticks so the countdown moves between packets.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    LaunchedEffect(connected) {
        if (connected && state.offsets == null && !state.busy) controller.readClimateOffsets()
    }
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        controller.clearCalibrationMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.calibration_title)) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!connected) {
                NoticeCard(
                    title = stringResource(R.string.calibration_not_connected_title),
                    text = stringResource(R.string.calibration_not_connected_text),
                    icon = Icons.Outlined.WarningAmber,
                    tone = MaterialTheme.colorScheme.error,
                )
            }

            SectionHeader(stringResource(R.string.calibration_co2_header))
            Co2Section(
                connected = connected,
                busy = state.busy,
                readinessFor = { ref -> co2Readiness(samples, now, live.climateUnreliable, ref) },
                currentPpm = live.values()[Metric.CO2]?.roundToInt(),
                attempt = state.co2Attempt,
                now = now,
                onCalibrate = controller::calibrateCo2,
            )

            SectionHeader(stringResource(R.string.calibration_climate_header)) {
                IconButton(onClick = controller::readClimateOffsets, enabled = connected && !state.busy) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.calibration_read_offsets))
                }
            }
            ClimateSection(
                connected = connected,
                busy = state.busy,
                stored = state.offsets,
                temperature = live.values()[Metric.TEMPERATURE],
                humidity = live.values()[Metric.HUMIDITY],
                charging = live.climateUnreliable,
                onSave = controller::setClimateOffsets,
            )
        }
    }
}

@Composable
private fun Co2Section(
    connected: Boolean,
    busy: Boolean,
    readinessFor: (Int) -> Co2Readiness,
    currentPpm: Int?,
    attempt: Co2Attempt?,
    now: Long,
    onCalibrate: (ppm: Int, readBefore: Int?) -> Unit,
) {
    var reference by rememberSaveable { mutableIntStateOf(Calibration.CO2_OUTDOOR_PPM) }
    var confirm by remember { mutableStateOf(false) }
    val check = readinessFor(reference)
    // An accepted calibration shows as done until the user asks for another one. Without this the
    // steady window, which starts over after a calibration, reads as a countdown still running.
    var followedUp by rememberSaveable { mutableStateOf<Long?>(null) }
    val done = (attempt as? Co2Attempt.Accepted)?.takeIf { it.at != followedUp && co2ResultShown(it, now) }

    SettingsCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.calibration_co2_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.calibration_how), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Steps(
                stringResource(R.string.calibration_co2_step_1),
                stringResource(R.string.calibration_co2_step_2),
                stringResource(R.string.calibration_co2_step_3),
                stringResource(R.string.calibration_co2_step_4),
                stringResource(R.string.calibration_co2_step_5),
            )
            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.calibration_now), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(currentPpm?.let { "$it ppm" } ?: "—", style = MaterialTheme.typography.headlineSmall)
                }
                if (done == null) Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.calibration_reference), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { reference = (reference - 5).coerceAtLeast(Calibration.CO2_MIN_PPM) },
                            enabled = reference > Calibration.CO2_MIN_PPM,
                        ) { Icon(Icons.Outlined.Remove, contentDescription = stringResource(R.string.calibration_lower_reference)) }
                        Text("$reference ppm", style = MaterialTheme.typography.titleMedium)
                        IconButton(
                            onClick = { reference = (reference + 5).coerceAtMost(Calibration.CO2_MAX_PPM) },
                            enabled = reference < Calibration.CO2_MAX_PPM,
                        ) { Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.calibration_raise_reference)) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (done != null) {
                CalibratedNote(done, now, onAgain = { followedUp = done.at })
            } else {
                ReadinessLine(check)
                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = { confirm = true },
                    enabled = connected && !busy && check is Co2Readiness.Ready,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (busy) stringResource(R.string.working) else stringResource(R.string.calibration_calibrate_to, reference)) }

                if (attempt != null) {
                    Spacer(Modifier.height(8.dp))
                    AttemptLine(attempt, now)
                }
            }
        }
    }

    if (confirm) {
        val ready = check as? Co2Readiness.Ready
        AlertDialog(
            onDismissRequest = { confirm = false },
            icon = if (ready?.farFromReference == true) {
                { Icon(Icons.Outlined.WarningAmber, contentDescription = null) }
            } else {
                null
            },
            title = { Text(stringResource(R.string.calibration_confirm_title, reference)) },
            text = {
                val shift = ready?.let { stringResource(R.string.calibration_confirm_shift, it.mean, signed(reference - it.mean)) }
                val far = if (ready?.farFromReference == true) stringResource(R.string.calibration_confirm_far, reference) else null
                val noUndo = stringResource(R.string.calibration_confirm_no_undo)
                Text(
                    buildString {
                        if (shift != null) append(shift)
                        if (far != null) append("\n\n").append(far)
                        append("\n\n").append(noUndo)
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onCalibrate(reference, ready?.mean)
                }) { Text(stringResource(R.string.calibration_calibrate)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** The result of a calibration the device accepted: it is finished, and there is nothing to wait for. */
@Composable
private fun CalibratedNote(result: Co2Attempt.Accepted, now: Long, onAgain: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.calibration_done_title, result.ppm, relativeTime(result.at, now)),
            style = MaterialTheme.typography.titleSmall,
        )
    }
    Spacer(Modifier.height(6.dp))
    val moved = result.readBefore?.let { stringResource(R.string.calibration_done_moved, it, signed(result.ppm - it)) }
    Text(
        listOfNotNull(
            stringResource(R.string.calibration_done_text),
            moved,
            stringResource(R.string.calibration_done_restart),
        ).joinToString(" "),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = onAgain) { Text(stringResource(R.string.calibration_again)) }
}

/** The last attempt, under the Calibrate button. A failed one stays here with the device's own answer. */
@Composable
private fun AttemptLine(attempt: Co2Attempt, now: Long) {
    val time = relativeTime(attempt.at, now)
    val text = when (attempt) {
        is Co2Attempt.Accepted -> stringResource(R.string.calibration_attempt_accepted, attempt.ppm, time)
        is Co2Attempt.Refused -> {
            val answer = if (attempt.reply.isEmpty()) {
                stringResource(R.string.calibration_empty_answer)
            } else {
                stringResource(R.string.calibration_quoted, attempt.reply)
            }
            stringResource(R.string.calibration_attempt_refused, time, attempt.ppm, answer)
        }
        is Co2Attempt.Unanswered -> {
            val reason = attempt.error.ifEmpty { stringResource(R.string.calibration_no_reason) }
            stringResource(R.string.calibration_attempt_unanswered, time, reason, attempt.ppm)
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (attempt is Co2Attempt.Accepted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun ReadinessLine(readiness: Co2Readiness) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (readiness) {
        Co2Readiness.NoReading -> Text(
            stringResource(R.string.calibration_waiting_reading),
            style = MaterialTheme.typography.bodyMedium, color = muted,
        )
        Co2Readiness.Charging -> Text(
            stringResource(R.string.calibration_charging),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
        )
        is Co2Readiness.Unsteady -> Text(
            stringResource(R.string.calibration_unsteady, readiness.spread, Calibration.STEADY_SPREAD_PPM),
            style = MaterialTheme.typography.bodyMedium, color = muted,
        )
        is Co2Readiness.Settling -> {
            val total = Calibration.STEADY_WINDOW_MS.toFloat()
            LinearProgressIndicator(
                progress = { 1f - readiness.remainingMs / total },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            val seconds = (readiness.remainingMs / 1000).toInt()
            Text(
                stringResource(R.string.calibration_settling, readiness.spread / 2, seconds / 60, seconds % 60),
                style = MaterialTheme.typography.bodyMedium, color = muted,
            )
        }
        is Co2Readiness.Ready -> Text(
            if (readiness.farFromReference) {
                stringResource(R.string.calibration_ready_far, readiness.mean)
            } else {
                stringResource(R.string.calibration_ready, readiness.mean)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (readiness.farFromReference) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ClimateSection(
    connected: Boolean,
    busy: Boolean,
    stored: ClimateOffsets?,
    temperature: Double?,
    humidity: Double?,
    charging: Boolean,
    onSave: (ClimateOffsets) -> Unit,
) {
    val locale = appLocale()
    var t by remember(stored) { mutableDoubleStateOf(stored?.temperature ?: 0.0) }
    var h by remember(stored) { mutableIntStateOf(stored?.humidity ?: 0) }
    val changed = stored != null && (abs(t - stored.temperature) > 0.01 || h != stored.humidity)

    SettingsCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.calibration_offsets_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.calibration_how), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Steps(
                stringResource(R.string.calibration_climate_step_1),
                stringResource(R.string.calibration_climate_step_2),
                stringResource(R.string.calibration_climate_step_3),
            )
            if (charging) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.calibration_climate_charging),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            if (stored == null) {
                Text(
                    if (connected) {
                        stringResource(R.string.calibration_reading_offsets)
                    } else {
                        stringResource(R.string.calibration_connect_for_offsets)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }

            val previewT = temperature?.let { it + (t - stored.temperature) }
            val previewH = humidity?.let { (it + (h - stored.humidity)).coerceIn(0.0, 100.0) }
            OffsetRow(
                label = stringResource(R.string.calibration_temperature_offset),
                value = String.format(locale, "%+.1f °C", t),
                preview = if (temperature != null && previewT != null) {
                    stringResource(R.string.calibration_temperature_preview, temperature, previewT)
                } else {
                    null
                },
                canLower = t > -Calibration.TEMPERATURE_OFFSET_MAX + 0.01,
                canRaise = t < Calibration.TEMPERATURE_OFFSET_MAX - 0.01,
                onLower = { t = ((t - 0.1) * 10).roundToInt() / 10.0 },
                onRaise = { t = ((t + 0.1) * 10).roundToInt() / 10.0 },
            )
            Spacer(Modifier.height(8.dp))
            OffsetRow(
                label = stringResource(R.string.calibration_humidity_offset),
                value = String.format(locale, "%+d %%", h),
                preview = if (humidity != null && previewH != null) {
                    stringResource(R.string.calibration_humidity_preview, humidity, previewH)
                } else {
                    null
                },
                canLower = h > -Calibration.HUMIDITY_OFFSET_MAX,
                canRaise = h < Calibration.HUMIDITY_OFFSET_MAX,
                onLower = { h -= 1 },
                onRaise = { h += 1 },
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { t = 0.0; h = 0 },
                    enabled = !busy && (abs(t) > 0.01 || h != 0),
                ) { Text(stringResource(R.string.calibration_zero)) }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { onSave(ClimateOffsets(t, h)) },
                    enabled = connected && !busy && changed,
                ) { Text(stringResource(R.string.action_save)) }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.calibration_stored, stored.temperature, stored.humidity),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OffsetRow(
    label: String,
    value: String,
    preview: String?,
    canLower: Boolean,
    canRaise: Boolean,
    onLower: () -> Unit,
    onRaise: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (preview != null) {
                Text(preview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onLower, enabled = canLower) { Icon(Icons.Outlined.Remove, contentDescription = stringResource(R.string.calibration_lower, label)) }
        Text(value, style = MaterialTheme.typography.titleSmall)
        IconButton(onClick = onRaise, enabled = canRaise) { Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.calibration_raise, label)) }
    }
}

@Composable
private fun Steps(vararg steps: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        steps.forEachIndexed { i, step ->
            Row {
                Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(20.dp))
                Text(step, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun signed(value: Int): String = if (value >= 0) "+$value" else value.toString()
