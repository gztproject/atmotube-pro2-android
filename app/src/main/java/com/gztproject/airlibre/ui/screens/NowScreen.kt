package com.gztproject.airlibre.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.LISTEN_QUIET_MS
import com.gztproject.airlibre.core.LiveSnapshot
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.PassiveMode
import com.gztproject.airlibre.core.SensorState
import com.gztproject.airlibre.core.errorLabels
import com.gztproject.airlibre.core.gpsHasFix
import com.gztproject.airlibre.core.metricCaption
import com.gztproject.airlibre.core.metricLevel
import com.gztproject.airlibre.core.pmCardFootnote
import com.gztproject.airlibre.core.metric
import com.gztproject.airlibre.core.pollutantValues
import com.gztproject.airlibre.core.readingIsCurrent
import com.gztproject.airlibre.core.sensorState
import com.gztproject.airlibre.core.statusLabels
import com.gztproject.airlibre.core.summarize
import com.gztproject.airlibre.core.levelLabel
import com.gztproject.airlibre.data.SeriesSet
import com.gztproject.airlibre.service.LinkStatus
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.appLocale
import com.gztproject.airlibre.ui.components.AirGauge
import com.gztproject.airlibre.ui.components.LevelChip
import com.gztproject.airlibre.ui.components.MetricTile
import com.gztproject.airlibre.ui.components.NoticeCard
import com.gztproject.airlibre.ui.components.ScrollToTopOnReselect
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.StatusPill
import com.gztproject.airlibre.ui.components.relativeTime
import com.gztproject.airlibre.ui.theme.container
import com.gztproject.airlibre.ui.theme.neutralTone
import com.gztproject.airlibre.ui.theme.tone
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun NowScreen(
    vm: AppViewModel,
    contentPadding: PaddingValues,
    reselected: Int,
    onOpenMetric: (Metric) -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
) {
    val status by vm.controller.status.collectAsStateWithLifecycle()
    val live by vm.controller.live.collectAsStateWithLifecycle()
    val hourly by vm.controller.hourlyPm.collectAsStateWithLifecycle()
    val profile by vm.settings.profile.collectAsStateWithLifecycle()
    val device by vm.settings.device.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val problem by vm.controller.problem.collectAsStateWithLifecycle()
    val measuring by vm.controller.pmMeasuring.collectAsStateWithLifecycle()
    val history by vm.controller.history.collectAsStateWithLifecycle()

    // Re-render "updated … ago" every few seconds.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            now = System.currentTimeMillis()
        }
    }

    val locale = appLocale()
    val values = live.values()
    val cuts = profile.cuts
    val connected = status == LinkStatus.CONNECTED
    val listening = status == LinkStatus.LISTENING
    val passivePeriod by vm.settings.passivePeriodS.collectAsStateWithLifecycle()
    val freshMs = if (listening) PassiveMode.freshMs(passivePeriod) else 30_000L
    val summary = summarize(pollutantValues(live.reading, live.pm), locale, cuts)
    // Readings left on screen after the link dropped or the device went quiet are shown as past ones.
    val stale = live.hasData && !readingIsCurrent(connected, listening, live.updatedAt, now)
    val listState = rememberLazyListState()
    ScrollToTopOnReselect(reselected) { listState.animateScrollToItem(0) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        device?.name ?: "Atmotube",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    val battery = values[Metric.BATTERY]?.let { "${it.toInt()}%" + if (live.charging) " ⚡" else "" }
                    StatusPill(status, trailing = if (connected || listening) battery else null)
                }
            }
        }

        item {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (status) {
                    LinkStatus.BLUETOOTH_OFF -> NoticeCard(
                        "Bluetooth is off",
                        "Turn it on and the app reconnects by itself.",
                        icon = Icons.Outlined.BluetoothDisabled,
                        tone = MaterialTheme.colorScheme.error,
                    ) { FilledTonalButton(onClick = onEnableBluetooth) { Text("Turn on Bluetooth") } }
                    LinkStatus.NO_PERMISSION -> NoticeCard(
                        "Bluetooth permission needed",
                        "The app needs permission to connect to nearby devices.",
                        icon = Icons.Outlined.Warning,
                        tone = MaterialTheme.colorScheme.error,
                    ) { FilledTonalButton(onClick = onRequestPermissions) { Text("Allow") } }
                    LinkStatus.WAITING, LinkStatus.RECONNECTING -> NoticeCard(
                        if (status == LinkStatus.RECONNECTING) "Connection lost" else "Looking for your Atmotube",
                        "The phone reconnects by itself as soon as the device is in range. This uses almost no battery.",
                        icon = Icons.AutoMirrored.Outlined.BluetoothSearching,
                    ) { TextButton(onClick = { vm.controller.reconnect() }) { Text("Try now") } }
                    LinkStatus.DISCONNECTED -> NoticeCard(
                        "Disconnected",
                        problem ?: "Readings below are the last ones received.",
                        icon = Icons.Outlined.BluetoothDisabled,
                    ) { FilledTonalButton(onClick = { vm.controller.reconnect() }) { Text("Connect") } }
                    LinkStatus.LISTENING -> if (now - live.updatedAt > LISTEN_QUIET_MS) {
                        NoticeCard(
                            if (live.updatedAt == 0L) "Nothing heard yet" else "The device has gone quiet",
                            "Listen-only mode reads what the Atmotube broadcasts. It needs firmware 3.1.0 or newer, " +
                                "and the device may stop broadcasting while another phone or app is connected to it.",
                            icon = Icons.AutoMirrored.Outlined.BluetoothSearching,
                        ) { TextButton(onClick = { vm.settings.setPassiveMode(false) }) { Text("Connect instead") } }
                    }
                    else -> Unit
                }
                if (history.syncing) {
                    val p = history.progress
                    Column(Modifier.padding(horizontal = 4.dp)) {
                        Text(
                            "Syncing history from the device" + (p?.let { " · file ${it.file} of ${it.files}" } ?: ""),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        if (p != null && p.totalBytes > 0) {
                            LinearProgressIndicator(progress = { p.bytes.toFloat() / p.totalBytes }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        item {
            HeroCard(
                level = summary.level,
                title = summary.title,
                detail = summary.detail,
                live = live,
                now = now,
                connected = connected || listening,
                freshMs = freshMs,
                stale = stale,
                // A tap opens the pollutant that sets the level.
                worst = summary.worst?.metric(),
                onOpenMetric = onOpenMetric,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        item { SectionHeader("Air quality") }
        tileRows(
            listOf(Metric.CO2, Metric.PM25, Metric.PM10, Metric.PM1, Metric.VOC, Metric.NOX),
        ) { metric, modifier ->
            val value = values[metric]
            val state = sensorState(metric, live)
            val level = metricLevel(metric, value, cuts)
            val pmMetric = metric == Metric.PM1 || metric == Metric.PM25 || metric == Metric.PM10
            val footnote = when {
                pmMetric && live.pm != null -> {
                    val raw = when (metric) {
                        Metric.PM1 -> live.pm!!.pm1
                        Metric.PM10 -> live.pm!!.pm10
                        else -> live.pm!!.pm25
                    }
                    val hour = when (metric) {
                        Metric.PM1 -> hourly?.pm1
                        Metric.PM10 -> hourly?.pm10
                        else -> hourly?.pm25
                    }
                    pmCardFootnote(raw, hour, locale, live.pmHeld, canMeasure = false)
                }
                metric == Metric.VOC -> values[Metric.TVOC]?.let { "TVOC ${Metric.TVOC.formatWithUnit(it, locale)}" }
                else -> null
            }
            MetricTile(
                metric = metric,
                value = value?.let { metric.format(it, locale) } ?: stateText(state),
                unit = if (value != null) metric.unit else "",
                caption = if (value != null) metricCaption(metric, value, cuts) else stateCaption(state),
                level = level,
                footnote = footnote,
                spark = sparkFor(recent, metric),
                stale = stale,
                modifier = modifier,
                onClick = { onOpenMetric(metric) },
            )
        }

        item {
            SectionHeader("Climate")
        }
        tileRows(listOf(Metric.TEMPERATURE, Metric.HUMIDITY, Metric.PRESSURE, Metric.TVOC)) { metric, modifier ->
            val value = values[metric]
            val level = metricLevel(metric, value, cuts)
            MetricTile(
                metric = metric,
                value = value?.let { metric.format(it, locale) } ?: "—",
                unit = if (value != null) metric.unit else "",
                caption = metricCaption(metric, value, cuts).takeIf { value != null || live.hasData }.orEmpty(),
                level = level,
                footnote = if (live.climateUnreliable && (metric == Metric.TEMPERATURE || metric == Metric.HUMIDITY)) {
                    if (live.charging) "Unreliable while charging" else "May read high after charging"
                } else {
                    null
                },
                spark = sparkFor(recent, metric),
                stale = stale,
                modifier = modifier,
                onClick = { onOpenMetric(metric) },
            )
        }

        item {
            SectionHeader("Particles") {
                if (connected) {
                    FilledTonalButton(onClick = { vm.controller.measurePmNow() }, enabled = !measuring) {
                        if (measuring) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (measuring) "Measuring" else "Measure now")
                    }
                }
            }
            ParticleCard(live, onOpenMetric)
        }

        val gps = live.gps
        if (gps != null && gpsHasFix(gps)) {
            item {
                SectionHeader("Location")
                LocationCard(gps.latitude, gps.longitude, gps.altitude.toInt(), gps.satellitesFixed, gps.satellitesInView, gps.accuracy)
            }
        }

        val flags = live.flags
        val labels = statusLabels(flags)
        val errors = errorLabels(flags)
        if (labels.isNotEmpty() || errors.isNotEmpty()) {
            item {
                SectionHeader("Device status")
                StatusChips(labels, errors)
            }
        }
    }
}

@Composable
private fun HeroCard(
    level: AirLevel,
    title: String,
    detail: String,
    live: LiveSnapshot,
    now: Long,
    connected: Boolean,
    freshMs: Long,
    stale: Boolean,
    worst: Metric?,
    onOpenMetric: (Metric) -> Unit,
    modifier: Modifier = Modifier,
) {
    // A past reading keeps its level in words and loses the level color.
    val past = stale && level != AirLevel.UNKNOWN
    val container by animateColorAsState((if (past) AirLevel.UNKNOWN else level).container(), label = "hero")
    val shape = MaterialTheme.shapes.extraLarge
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (worst != null) {
                    Modifier
                        .clip(shape)
                        .clickable(onClickLabel = "Show ${worst.label}") { onOpenMetric(worst) }
                } else {
                    Modifier
                },
            ),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(container, MaterialTheme.colorScheme.surfaceContainerLow))),
        ) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                AirGauge(level, stale = past) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (level == AirLevel.UNKNOWN) "—" else levelLabel(level),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = (if (past) AirLevel.UNKNOWN else level).tone(),
                        )
                        Text("air", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            level == AirLevel.UNKNOWN -> title
                            past -> "Air quality was ${levelLabel(level).lowercase()}"
                            else -> "Air quality is ${levelLabel(level).lowercase()}"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    // The detail speaks in the present ("CO₂ is 1,520 ppm"), so a past reading leaves it out.
                    if (!past) {
                        Spacer(Modifier.height(6.dp))
                        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    val updated = when {
                        live.updatedAt == 0L -> if (connected) "Waiting for the first reading" else "No readings yet"
                        connected && now - live.updatedAt < freshMs -> "Live"
                        else -> "Updated ${relativeTime(live.updatedAt, now)}"
                    }
                    LevelChip(if (connected && updated == "Live") AirLevel.GOOD else AirLevel.UNKNOWN, updated)
                }
            }
        }
    }
}

@Composable
private fun ParticleCard(live: LiveSnapshot, onOpenMetric: (Metric) -> Unit) {
    val values = live.values()
    val locale = appLocale()
    val counts = Metric.particleCounts.map { it to values[it] }
    val maxCount = counts.mapNotNull { it.second }.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
        onClick = { onOpenMetric(Metric.PM05_COUNT) },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (counts.all { it.second == null }) {
                Text(
                    if (live.pmHeld) "Counts arrive with the next PM reading." else "No particle counts yet. The PM sensor may be off between interval reads.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            counts.forEach { (metric, value) ->
                val tone = metric.neutralTone()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        metric.label.removeSuffix(" count").let { "≥ $it" },
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.width(72.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)),
                    ) {
                        val fraction = ((value ?: 0.0) / maxCount).toFloat().coerceIn(0f, 1f)
                        Box(
                            Modifier
                                .fillMaxWidth(fraction)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(tone),
                        )
                    }
                    Text(
                        value?.let { metric.format(it, locale) } ?: "—",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .width(64.dp)
                            .padding(start = 8.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "particles per cm³",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                val size = values[Metric.PARTICLE_SIZE]
                Text(
                    "Typical size " + (size?.let { Metric.PARTICLE_SIZE.formatWithUnit(it, locale) } ?: "—"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(live.pmHeld) {
                Text(
                    "Showing the average of the last PM reading. The sensor is resting between interval reads.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LocationCard(lat: Double, lon: Double, altitude: Int, fixed: Int, inView: Int, accuracy: Int) {
    val context = LocalContext.current
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(String.format(Locale.US, "%.5f, %.5f", lat, lon), style = MaterialTheme.typography.titleSmall)
                Text(
                    "Altitude $altitude m · $fixed of $inView satellites · accuracy $accuracy",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = {
                val uri = String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(Atmotube)", lat, lon, lat, lon).toUri()
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }) { Text("Map") }
        }
    }
}

/** Device states as labels. They do nothing when tapped, so they are not drawn as chips, which are buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusChips(labels: List<String>, errors: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEach { StatusLabel(it, error = false) }
        errors.forEach { StatusLabel(it, error = true) }
    }
}

@Composable
private fun StatusLabel(text: String, error: Boolean) {
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .border(1.dp, if (error) color.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (error) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** Lays out tiles two per row inside a LazyColumn. */
private fun androidx.compose.foundation.lazy.LazyListScope.tileRows(
    metrics: List<Metric>,
    tile: @Composable (Metric, Modifier) -> Unit,
) {
    metrics.chunked(2).forEach { pair ->
        item(key = "tiles-" + pair.joinToString { it.name }) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { metric -> tile(metric, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun sparkFor(recent: SeriesSet?, metric: Metric): Triple<LongArray, FloatArray, LongRange>? {
    if (recent == null || !recent.has(metric)) return null
    return Triple(recent.timestamps, recent[metric], recent.from..recent.to)
}

private fun stateText(state: SensorState): String = when (state) {
    SensorState.OFF -> "Off"
    SensorState.HEATING -> "Warming"
    else -> "—"
}

private fun stateCaption(state: SensorState): String = when (state) {
    SensorState.OFF -> "Sensor resting"
    SensorState.HEATING -> "Warming up"
    else -> "No reading"
}

