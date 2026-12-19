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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import java.util.Locale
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
                title = { Text("Calibration") },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!connected) {
                NoticeCard(
                    title = "Device not connected",
                    text = "Calibration commands go to the device over Bluetooth. Connect it first.",
                    icon = Icons.Outlined.WarningAmber,
                    tone = MaterialTheme.colorScheme.error,
                )
            }

            SectionHeader("CO₂ sensor")
            Co2Section(
                connected = connected,
                busy = state.busy,
                readinessFor = { ref -> co2Readiness(samples, now, live.climateUnreliable, ref) },
                currentPpm = live.values()[Metric.CO2]?.roundToInt(),
                attempt = state.co2Attempt,
                now = now,
                onCalibrate = controller::calibrateCo2,
            )

            SectionHeader("Temperature and humidity") {
                IconButton(onClick = controller::readClimateOffsets, enabled = connected && !state.busy) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Read offsets from the device")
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
                "The CO₂ sensor drifts over months. A forced calibration tells it that the air it is in right " +
                    "now has a known CO₂ level, and it corrects every later reading by the difference.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Text("How to do it", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Steps(
                "Take the device outdoors into fresh air: a park, a balcony or an open field, away from roads, " +
                    "chimneys, exhausts and crowds. Avoid still, enclosed spots.",
                "Unplug it. Charging warms the device and skews the reading.",
                "Keep the phone within Bluetooth range and keep the device out of direct sun and wind gusts. " +
                    "Don't breathe towards it; stand a couple of metres away.",
                "Wait until the reading below has been steady for 5 minutes. A device brought from indoors " +
                    "usually needs 10 to 15 minutes in total.",
                "Leave the reference at 420 ppm for outdoor air, or enter the value from a trusted reference " +
                    "meter next to the device. Then tap Calibrate.",
            )
            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Now", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(currentPpm?.let { "$it ppm" } ?: "—", style = MaterialTheme.typography.headlineSmall)
                }
                if (done == null) Column(horizontalAlignment = Alignment.End) {
                    Text("Reference", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { reference = (reference - 5).coerceAtLeast(Calibration.CO2_MIN_PPM) },
                            enabled = reference > Calibration.CO2_MIN_PPM,
                        ) { Icon(Icons.Outlined.Remove, contentDescription = "Lower reference") }
                        Text("$reference ppm", style = MaterialTheme.typography.titleMedium)
                        IconButton(
                            onClick = { reference = (reference + 5).coerceAtMost(Calibration.CO2_MAX_PPM) },
                            enabled = reference < Calibration.CO2_MAX_PPM,
                        ) { Icon(Icons.Outlined.Add, contentDescription = "Raise reference") }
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
                ) { Text(if (busy) "Working…" else "Calibrate to $reference ppm") }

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
            title = { Text("Calibrate to $reference ppm?") },
            text = {
                Text(
                    buildString {
                        if (ready != null) {
                            append("The sensor reads ${ready.mean} ppm. ")
                            append("Every later reading shifts by about ${signed(reference - ready.mean)} ppm.")
                        }
                        if (ready?.farFromReference == true) {
                            append(
                                "\n\nThat is far from $reference ppm. If the device is indoors or near a CO₂ " +
                                    "source, calibrating now makes all later readings wrong. Only continue if " +
                                    "you trust the reference.",
                            )
                        }
                        append("\n\nYou can redo this at any time, but not undo it.")
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onCalibrate(reference, ready?.mean)
                }) { Text("Calibrate") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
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
            "Calibrated to ${result.ppm} ppm ${relativeTime(result.at, now)}",
            style = MaterialTheme.typography.titleSmall,
        )
    }
    Spacer(Modifier.height(6.dp))
    Text(
        buildString {
            append("The device accepted the calibration and it is finished. There is nothing more to wait for.")
            result.readBefore?.let {
                append(" The sensor read $it ppm before, so its readings moved by about ${signed(result.ppm - it)} ppm.")
            }
            append(" The reading can be missing for a moment while the sensor restarts.")
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = onAgain) { Text("Calibrate again") }
}

/** The last attempt, under the Calibrate button. A failed one stays here with the device's own answer. */
@Composable
private fun AttemptLine(attempt: Co2Attempt, now: Long) {
    val time = relativeTime(attempt.at, now)
    val text = when (attempt) {
        is Co2Attempt.Accepted -> "Calibrated to ${attempt.ppm} ppm $time."
        is Co2Attempt.Refused -> {
            val answer = if (attempt.reply.isEmpty()) "an empty answer" else "“${attempt.reply}”"
            "Last attempt, $time: the device refused to calibrate to ${attempt.ppm} ppm (it gave $answer). " +
                "The CO₂ sensor may restart after an attempt, so wait for a steady reading and try again."
        }
        is Co2Attempt.Unanswered ->
            "Last attempt, $time: no answer from the device (${attempt.error.ifEmpty { "no reason given" }}). " +
                "It may have calibrated anyway. If the reading now sits near ${attempt.ppm} ppm it did; " +
                "if not, try again once the reading is steady."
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
            "Waiting for a CO₂ reading. The sensor may still be heating up.",
            style = MaterialTheme.typography.bodyMedium, color = muted,
        )
        Co2Readiness.Charging -> Text(
            "The device is charging or just was. Unplug it and give it a few minutes to cool.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
        )
        is Co2Readiness.Unsteady -> Text(
            "Still changing: ${readiness.spread} ppm spread over the last minutes (needs " +
                "${Calibration.STEADY_SPREAD_PPM} or less). Keep waiting and stay clear of the device.",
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
                String.format(
                    Locale.ROOT, "Steady so far (±%d ppm). You can calibrate in %d:%02d.",
                    readiness.spread / 2, seconds / 60, seconds % 60,
                ),
                style = MaterialTheme.typography.bodyMedium, color = muted,
            )
        }
        is Co2Readiness.Ready -> Text(
            if (readiness.farFromReference) {
                "Steady at ${readiness.mean} ppm, but that is far from the reference. Is the device really in fresh air?"
            } else {
                "Steady at ${readiness.mean} ppm. Ready to calibrate."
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
                "Offsets are added to what the sensor measures, so the device agrees with a thermometer or " +
                    "hygrometer you trust. They are stored on the device.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Text("How to do it", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Steps(
                "Put the device next to the reference instrument indoors, out of sun and drafts, away from " +
                    "your hands and body, with the device unplugged.",
                "Wait 30 minutes so both settle to the room.",
                "Change the offsets below until the device's \"With new offsets\" value matches the reference, then tap Save.",
            )
            if (charging) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "The device is charging or just was, so it reads warm. Calibrate after it cools down.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            if (stored == null) {
                Text(
                    if (connected) "Reading offsets from the device…" else "Connect the device to read its offsets.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }

            val previewT = temperature?.let { it + (t - stored.temperature) }
            val previewH = humidity?.let { (it + (h - stored.humidity)).coerceIn(0.0, 100.0) }
            OffsetRow(
                label = "Temperature offset",
                value = String.format(locale, "%+.1f °C", t),
                preview = previewT?.let { String.format(locale, "Now %.1f °C · with new offsets %.1f °C", temperature, it) },
                canLower = t > -Calibration.TEMPERATURE_OFFSET_MAX + 0.01,
                canRaise = t < Calibration.TEMPERATURE_OFFSET_MAX - 0.01,
                onLower = { t = ((t - 0.1) * 10).roundToInt() / 10.0 },
                onRaise = { t = ((t + 0.1) * 10).roundToInt() / 10.0 },
            )
            Spacer(Modifier.height(8.dp))
            OffsetRow(
                label = "Humidity offset",
                value = String.format(locale, "%+d %%", h),
                preview = previewH?.let { String.format(locale, "Now %.0f %% · with new offsets %.0f %%", humidity, it) },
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
                ) { Text("Zero") }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { onSave(ClimateOffsets(t, h)) },
                    enabled = connected && !busy && changed,
                ) { Text("Save") }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                String.format(locale, "Stored on the device: %+.1f °C, %+d %%", stored.temperature, stored.humidity),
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
        IconButton(onClick = onLower, enabled = canLower) { Icon(Icons.Outlined.Remove, contentDescription = "Lower $label") }
        Text(value, style = MaterialTheme.typography.titleSmall)
        IconButton(onClick = onRaise, enabled = canRaise) { Icon(Icons.Outlined.Add, contentDescription = "Raise $label") }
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
