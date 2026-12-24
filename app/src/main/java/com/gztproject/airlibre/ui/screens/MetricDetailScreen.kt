package com.gztproject.airlibre.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.BandCuts
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.Phrase
import com.gztproject.airlibre.core.SensorState
import com.gztproject.airlibre.core.defaultNote
import com.gztproject.airlibre.core.levelLabel
import com.gztproject.airlibre.core.metricCaption
import com.gztproject.airlibre.core.metricLevel
import com.gztproject.airlibre.core.readingIsCurrent
import com.gztproject.airlibre.core.sensorState
import com.gztproject.airlibre.service.LinkStatus
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.appLocale
import com.gztproject.airlibre.ui.components.LevelChip
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.icon
import com.gztproject.airlibre.ui.components.metricColor
import com.gztproject.airlibre.ui.components.phrase
import com.gztproject.airlibre.ui.components.relativeTime
import com.gztproject.airlibre.ui.theme.swatch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetricDetailScreen(vm: AppViewModel, metric: Metric, onBack: () -> Unit) {
    val range by vm.range.collectAsStateWithLifecycle()
    val detail by vm.trend.collectAsStateWithLifecycle()
    val live by vm.controller.live.collectAsStateWithLifecycle()
    val status by vm.controller.status.collectAsStateWithLifecycle()
    val profile by vm.settings.profile.collectAsStateWithLifecycle()
    val locale = appLocale()
    val isCount = metric in Metric.particleCounts
    val title = if (isCount) stringResource(R.string.particle_counts) else phrase(metric.label)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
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
                .padding(horizontal = 16.dp)
                .navigationBarsPadding(),
        ) {
            // Current reading
            val value = live.values()[metric]
            val state = sensorState(metric, live)
            val level = metricLevel(metric, value, profile.cuts)
            // A reading left over from before the link dropped is a past one: no level color, no "Now".
            val stale = live.updatedAt > 0 && !readingIsCurrent(
                connected = status == LinkStatus.CONNECTED,
                listening = status == LinkStatus.LISTENING,
                updatedAt = live.updatedAt,
                now = System.currentTimeMillis(),
            )
            val color = if (stale) MaterialTheme.colorScheme.outline else metricColor(metric, level)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(metric.icon(), contentDescription = null, tint = color)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = when (state) {
                                SensorState.VALUE -> value?.let { metric.format(it, locale) } ?: "—"
                                SensorState.HEATING -> phrase(Phrase.CAPTION_WARMING_UP)
                                SensorState.OFF -> phrase(Phrase.CAPTION_SENSOR_OFF)
                                SensorState.MISSING -> "—"
                            },
                            style = if (state == SensorState.VALUE) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
                        )
                        if (state == SensorState.VALUE && value != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                metric.unit,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }
                    Text(
                        when {
                            live.updatedAt <= 0 -> stringResource(R.string.detail_no_live)
                            stale -> stringResource(R.string.detail_last_reading, relativeTime(live.updatedAt))
                            else -> stringResource(R.string.detail_now_updated, relativeTime(live.updatedAt))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state == SensorState.VALUE && value != null) {
                    val caption = metricCaption(metric, value, profile.cuts)
                    if (caption != null) LevelChip(if (stale) AirLevel.UNKNOWN else level, phrase(caption))
                }
            }

            Spacer(Modifier.height(8.dp))
            RangeSelector(range, vm::setRange)
            Spacer(Modifier.height(12.dp))

            val data = detail
            if (data == null || data.range != range) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
            }
            if (data != null) {
                if (isCount) {
                    CountsCard(data, chartHeight = 260)
                    Metric.particleCounts.forEach { m ->
                        Spacer(Modifier.height(12.dp))
                        MetricChartCard(m, data, profile, chartHeight = 120)
                    }
                } else {
                    MetricChartCard(metric, data, profile, chartHeight = 260)
                }
            }

            SectionHeader(stringResource(R.string.detail_about))
            Text(
                phrase(metric.description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val pollutant = metric.pollutant
            if (pollutant != null) {
                val cuts = profile.cuts[pollutant]
                if (cuts != null) {
                    SectionHeader(stringResource(R.string.detail_levels))
                    BandLegend(cuts, metric)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        phrase(defaultNote(pollutant)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun BandLegend(cuts: BandCuts, metric: Metric) {
    val locale = appLocale()
    val rows = listOf(
        AirLevel.GOOD to stringResource(R.string.band_below, metric.format(cuts.goodBelow, locale)),
        AirLevel.FAIR to "${metric.format(cuts.goodBelow, locale)} – ${metric.format(cuts.fairBelow, locale)}",
        AirLevel.MODERATE to "${metric.format(cuts.fairBelow, locale)} – ${metric.format(cuts.moderateBelow, locale)}",
        AirLevel.POOR to "${metric.format(cuts.moderateBelow, locale)} – ${metric.format(cuts.poorBelow, locale)}",
        AirLevel.VERY_POOR to "${metric.format(cuts.poorBelow, locale)} – ${metric.format(cuts.veryPoorBelow, locale)}",
        AirLevel.EXTREMELY_POOR to stringResource(R.string.band_and_above, metric.format(cuts.veryPoorBelow, locale)),
    )
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            rows.forEach { (level, range) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(level.swatch()),
                    )
                    Text(phrase(levelLabel(level)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        "$range ${metric.unit}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
