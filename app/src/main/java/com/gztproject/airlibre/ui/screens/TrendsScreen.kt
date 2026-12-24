package com.gztproject.airlibre.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.BandProfile
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.MetricGroup
import com.gztproject.airlibre.core.countSize
import com.gztproject.airlibre.core.maxChartGapMs
import com.gztproject.airlibre.core.metricLevel
import com.gztproject.airlibre.data.Stats
import com.gztproject.airlibre.data.StoreSummary
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.components.appClockPattern
import com.gztproject.airlibre.ui.components.appLocale
import com.gztproject.airlibre.ui.TimeRange
import com.gztproject.airlibre.ui.TrendData
import com.gztproject.airlibre.ui.components.ChartSeries
import com.gztproject.airlibre.ui.components.chartDescription
import com.gztproject.airlibre.ui.components.chartMoment
import com.gztproject.airlibre.ui.components.chartWords
import com.gztproject.airlibre.ui.components.formatDateTime
import com.gztproject.airlibre.ui.shortestRangeReaching
import com.gztproject.airlibre.ui.components.ScrollToTopOnReselect
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.StatText
import com.gztproject.airlibre.ui.components.TrendChart
import com.gztproject.airlibre.ui.components.bandsFor
import com.gztproject.airlibre.ui.components.icon
import com.gztproject.airlibre.ui.components.metricColor
import com.gztproject.airlibre.ui.components.phrase
import com.gztproject.airlibre.ui.theme.neutralTone
import kotlinx.coroutines.launch
import java.util.Locale

/** Metrics charted on their own, in display order. Particle counts share one chart. */
private val chartedMetrics = listOf(
    Metric.CO2, Metric.PM25, Metric.PM10, Metric.PM1, Metric.VOC, Metric.NOX, Metric.TVOC,
    Metric.TEMPERATURE, Metric.HUMIDITY, Metric.PRESSURE,
    Metric.PARTICLE_SIZE, Metric.BATTERY,
)

@Composable
fun TrendsScreen(vm: AppViewModel, contentPadding: PaddingValues, reselected: Int, onOpenMetric: (Metric) -> Unit) {
    val range by vm.range.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val stored by vm.storeSummary.collectAsStateWithLifecycle()
    val profile by vm.settings.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data = trend
    // Until the picked range has loaded, the charts on screen still belong to the one before.
    val loading = data == null || data.range != range
    val listState = rememberLazyListState()
    ScrollToTopOnReselect(reselected) { listState.animateScrollToItem(0) }

    LazyColumn(
        state = listState,
        // The list starts below the status bar, so that the range selector sticks there and not
        // under the clock. A sticky header ignores the list's own top padding.
        modifier = Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding()),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) {
                Text(stringResource(R.string.trends_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    scope.launch {
                        val result = vm.exportCsv(range)
                        if (result == null) {
                            Toast.makeText(context, R.string.trends_export_empty, Toast.LENGTH_SHORT).show()
                        } else {
                            shareCsv(context, result.first)
                        }
                    }
                }) { Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.trends_export)) }
            }
        }

        // Stays in reach while the charts scroll under it.
        stickyHeader(key = "range") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(top = 8.dp),
            ) {
                RangeSelector(range, vm::setRange)
                // The bar has its place whether it shows or not, so the charts do not jump.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }

        if (data != null && data.stats.isEmpty()) {
            // One message instead of a dozen charts that each say they are empty.
            item(key = "empty") {
                NoReadingsCard(data.range, stored, onShow = vm::setRange, modifier = Modifier.padding(top = 12.dp))
            }
        } else if (data != null) {
            val groups = chartedMetrics.groupBy { it.group }
            MetricGroup.entries.forEach { group ->
                val metrics = groups[group].orEmpty()
                if (metrics.isEmpty() && group != MetricGroup.PARTICLES) return@forEach
                item(key = "header-${group.name}") { SectionHeader(phrase(group.title)) }
                if (group == MetricGroup.PARTICLES) {
                    item(key = "counts") {
                        CountsCard(data, Modifier.padding(bottom = 12.dp)) { onOpenMetric(Metric.PM05_COUNT) }
                    }
                }
                items(metrics, key = { it.name }) { metric ->
                    MetricChartCard(
                        metric = metric,
                        data = data,
                        profile = profile,
                        modifier = Modifier.padding(bottom = 12.dp),
                        onClick = { onOpenMetric(metric) },
                    )
                }
            }
        }
    }
}

/** Shown when the period holds no reading at all. Offers the shortest period that has one. */
@Composable
private fun NoReadingsCard(range: TimeRange, stored: StoreSummary?, onShow: (TimeRange) -> Unit, modifier: Modifier = Modifier) {
    val locale = appLocale()
    val clock = appClockPattern()
    val newest = stored?.newest
    val reaching = shortestRangeReaching(newest, System.currentTimeMillis())?.takeIf { it.durationMs > range.durationMs }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.ShowChart,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(range.empty), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            val detail = when {
                stored == null -> null
                newest == null -> stringResource(R.string.trends_empty_hint)
                else -> stringResource(R.string.trends_newest, formatDateTime(newest, locale, clock))
            }
            if (detail != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (reaching != null) {
                Spacer(Modifier.height(16.dp))
                FilledTonalButton(onClick = { onShow(reaching) }) { Text(stringResource(reaching.show)) }
            }
        }
    }
}

@Composable
fun RangeSelector(range: TimeRange, onSelect: (TimeRange) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        TimeRange.entries.forEachIndexed { index, option ->
            // Announced as "Last 24 hours", not as the letters on the button.
            val spoken = stringResource(option.period).replaceFirstChar { it.uppercase() }
            SegmentedButton(
                selected = option == range,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, TimeRange.entries.size),
                icon = {},
                label = { Text(stringResource(option.label), Modifier.semantics { contentDescription = spoken }) },
            )
        }
    }
}

@Composable
fun MetricChartCard(
    metric: Metric,
    data: TrendData,
    profile: BandProfile,
    modifier: Modifier = Modifier,
    chartHeight: Int = 150,
    onClick: (() -> Unit)? = null,
) {
    val stats = data.stats[metric]
    val values = data.series[metric]
    val latest = values.lastOrNull { !it.isNaN() }?.toDouble()
    val cuts = metric.pollutant?.let { profile.cuts[it] }
    val level = metricLevel(metric, latest ?: stats?.avg, profile.cuts)
    val color = metricColor(metric, level)
    val locale = appLocale()
    val clock = appClockPattern()
    val label = phrase(metric.label)
    val period = stringResource(data.range.period)
    val words = chartWords()
    val described = remember(data, metric, locale, clock, label, period, words) {
        chartDescription(label, period, data.series.timestamps, listOf(label to values), metric.unit, metric.decimals, locale, words) {
            chartMoment(it, data.series.to - data.series.from, locale, clock, words)
        }
    }
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp)) {
            ChartHeader(metric, latest?.let { metric.format(it, locale) }, color)
            Spacer(Modifier.height(8.dp))
            TrendChart(
                timestamps = data.series.timestamps,
                series = listOf(ChartSeries(values, color, label, metric.maxChartGapMs)),
                from = data.series.from,
                to = data.series.to,
                bucketMs = data.series.bucketMs,
                decimals = metric.decimals,
                unit = metric.unit,
                zeroBased = metric.zeroBased(),
                bands = bandsFor(cuts),
                description = described,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(chartHeight.dp),
            )
            StatsRow(metric, stats, locale)
        }
    }
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colors) { content() }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colors) { content() }
    }
}

@Composable
fun CountsCard(data: TrendData, modifier: Modifier = Modifier, chartHeight: Int = 170, onClick: (() -> Unit)? = null) {
    val series = Metric.particleCounts.map { m -> ChartSeries(data.series[m], m.neutralTone(), m.countSize(), m.maxChartGapMs) }
    val locale = appLocale()
    val clock = appClockPattern()
    val title = stringResource(R.string.particle_counts)
    val period = stringResource(data.range.period)
    val words = chartWords()
    val described = remember(data, locale, clock, title, period, words) {
        chartDescription(title, period, data.series.timestamps, series.map { it.label to it.values }, "#/cm³", 0, locale, words) {
            chartMoment(it, data.series.to - data.series.from, locale, clock, words)
        }
    }
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp)) {
            ChartHeader(Metric.PM05_COUNT, null, Metric.PM05_COUNT.neutralTone(), title = title)
            Spacer(Modifier.height(8.dp))
            TrendChart(
                timestamps = data.series.timestamps,
                series = series,
                from = data.series.from,
                to = data.series.to,
                bucketMs = data.series.bucketMs,
                decimals = 0,
                unit = "#/cm³",
                zeroBased = true,
                description = described,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(chartHeight.dp),
            )
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                series.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(s.color),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("≥ ${s.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colors) { body() }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colors) { body() }
    }
}

@Composable
private fun ChartHeader(
    metric: Metric,
    latest: String?,
    color: androidx.compose.ui.graphics.Color,
    title: String = phrase(metric.label),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(metric.icon(), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        if (latest != null) {
            Text(latest, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(4.dp))
            Text(metric.unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun StatsRow(metric: Metric, stats: Stats?, locale: Locale) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        StatText(stringResource(R.string.stat_min), stats?.let { metric.format(it.min, locale) } ?: "—")
        StatText(stringResource(R.string.stat_average), stats?.let { metric.format(it.avg, locale) } ?: "—")
        StatText(stringResource(R.string.stat_max), stats?.let { metric.format(it.max, locale) } ?: "—")
        StatText(stringResource(R.string.stat_samples), stats?.count?.let { String.format(locale, "%,d", it) } ?: "0")
    }
}

/** Charts for these start at zero; the rest zoom to their range. */
fun Metric.zeroBased(): Boolean = when (this) {
    Metric.PM1, Metric.PM25, Metric.PM10, Metric.TVOC, Metric.NOX,
    Metric.PM05_COUNT, Metric.PM1_COUNT, Metric.PM25_COUNT, Metric.PM10_COUNT -> true
    else -> false
}

fun shareCsv(context: android.content.Context, uri: android.net.Uri) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.trends_export_title)))
}
