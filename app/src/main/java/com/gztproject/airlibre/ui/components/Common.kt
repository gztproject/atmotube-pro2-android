package com.gztproject.airlibre.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.Co2
import androidx.compose.material.icons.outlined.Factory
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.ScatterPlot
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.gztproject.airlibre.R
import com.gztproject.airlibre.ResourcePhrasebook
import com.gztproject.airlibre.core.Phrase
import com.gztproject.airlibre.core.Phrasebook
import com.gztproject.airlibre.res
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.BandCuts
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.clockPattern
import com.gztproject.airlibre.core.levelRank
import com.gztproject.airlibre.core.maxChartGapMs
import com.gztproject.airlibre.service.LinkStatus
import com.gztproject.airlibre.ui.theme.container
import com.gztproject.airlibre.ui.theme.neutralTone
import com.gztproject.airlibre.ui.theme.swatch
import com.gztproject.airlibre.ui.theme.tone

fun Metric.icon(): ImageVector = when (this) {
    Metric.CO2 -> Icons.Outlined.Co2
    Metric.PM25 -> Icons.Outlined.Grain
    Metric.PM10 -> Icons.Outlined.ScatterPlot
    Metric.PM1 -> Icons.Outlined.BlurOn
    Metric.VOC, Metric.TVOC -> Icons.Outlined.Science
    Metric.NOX -> Icons.Outlined.Factory
    Metric.TEMPERATURE -> Icons.Outlined.Thermostat
    Metric.HUMIDITY -> Icons.Outlined.WaterDrop
    Metric.PRESSURE -> Icons.Outlined.Speed
    Metric.PM05_COUNT, Metric.PM1_COUNT, Metric.PM25_COUNT, Metric.PM10_COUNT -> Icons.Outlined.BubbleChart
    Metric.PARTICLE_SIZE -> Icons.Outlined.Straighten
    Metric.BATTERY -> Icons.Outlined.BatteryStd
}

/** Line color for a metric: its level color when it has one, otherwise its own hue. */
@Composable
fun metricColor(metric: Metric, level: AirLevel): Color =
    if (metric.pollutant != null && level != AirLevel.UNKNOWN) level.tone() else metric.neutralTone()

/** Chart bands for a pollutant's cutoffs. */
fun bandsFor(cuts: BandCuts?): List<ChartBand> {
    if (cuts == null) return emptyList()
    return listOf(
        ChartBand(cuts.goodBelow, AirLevel.GOOD.swatch()),
        ChartBand(cuts.fairBelow, AirLevel.FAIR.swatch()),
        ChartBand(cuts.moderateBelow, AirLevel.MODERATE.swatch()),
        ChartBand(cuts.poorBelow, AirLevel.POOR.swatch()),
        ChartBand(cuts.veryPoorBelow, AirLevel.VERY_POOR.swatch()),
        ChartBand(Double.MAX_VALUE, AirLevel.EXTREMELY_POOR.swatch()),
    )
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

@Composable
fun LevelChip(level: AirLevel, text: String, modifier: Modifier = Modifier) {
    val color = level.tone()
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (level == AirLevel.UNKNOWN) color else level.swatch()),
        )
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Colored pill with a dot that pulses while the link is being set up. */
@Composable
fun StatusPill(status: LinkStatus, modifier: Modifier = Modifier, trailing: String? = null) {
    val scheme = MaterialTheme.colorScheme
    val (color, label) = when (status) {
        LinkStatus.CONNECTED -> AirLevel.GOOD.tone() to R.string.link_connected
        LinkStatus.LISTENING -> AirLevel.GOOD.tone() to R.string.link_listening
        LinkStatus.UPDATING -> scheme.primary to R.string.link_updating
        LinkStatus.CONNECTING -> scheme.primary to R.string.link_connecting
        LinkStatus.WAITING -> scheme.tertiary to R.string.link_waiting
        LinkStatus.RECONNECTING -> AirLevel.MODERATE.tone() to R.string.link_reconnecting
        LinkStatus.BLUETOOTH_OFF -> scheme.error to R.string.link_bluetooth_off
        LinkStatus.NO_PERMISSION -> scheme.error to R.string.link_no_permission
        LinkStatus.DISCONNECTED -> scheme.outline to R.string.link_disconnected
        LinkStatus.NO_DEVICE -> scheme.outline to R.string.link_no_device
    }
    val text = stringResource(label)
    val busy = status == LinkStatus.UPDATING || status == LinkStatus.CONNECTING || status == LinkStatus.WAITING || status == LinkStatus.RECONNECTING
    val pulse = rememberInfiniteTransition(label = "pulse")
    val alpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (busy) 0.25f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulseAlpha",
    )
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = if (busy) alpha else 1f)),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (trailing != null) "$text · $trailing" else text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

/**
 * Tile for one metric: value, band, and the last hour as a sparkline. A [stale] tile shows a past
 * reading: it keeps the value and drops the level colors, which stand for the air right now.
 */
@Composable
fun MetricTile(
    metric: Metric,
    value: String,
    unit: String,
    caption: String,
    level: AirLevel,
    modifier: Modifier = Modifier,
    footnote: String? = null,
    spark: Triple<LongArray, FloatArray, LongRange>? = null,
    stale: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val tone = if (stale) MaterialTheme.colorScheme.outline else metricColor(metric, level)
    val container by animateColorAsState(
        if (metric.pollutant != null && !stale) level.container() else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "tileContainer",
    )
    val shape = MaterialTheme.shapes.large
    Card(
        // Clipped first, so the ripple follows the rounded corners.
        modifier = modifier.then(
            if (onClick != null) Modifier.clip(shape).clickable(onClickLabel = stringResource(R.string.tile_show_chart), onClick = onClick) else Modifier,
        ),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(tone.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(metric.icon(), contentDescription = null, tint = tone, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    phrase(metric.label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    value,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (stale) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                if (unit.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        unit,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 5.dp),
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            if (caption.isNotEmpty()) LevelChip(if (stale) AirLevel.UNKNOWN else level, caption)
            if (footnote != null) {
                Text(
                    footnote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (spark != null) {
                Sparkline(
                    timestamps = spark.first,
                    values = spark.second,
                    from = spark.third.first,
                    to = spark.third.last,
                    color = tone,
                    maxGapMs = metric.maxChartGapMs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(top = 6.dp),
                )
            } else {
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/** Ring gauge for the overall air level. A [stale] gauge keeps its position and loses its color. */
@Composable
fun AirGauge(
    level: AirLevel,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp,
    stroke: Dp = 14.dp,
    stale: Boolean = false,
    content: @Composable () -> Unit,
) {
    val target = if (level == AirLevel.UNKNOWN) 0f else levelRank(level) / 6f
    val sweep by animateFloatAsState(target, tween(900), label = "gaugeSweep")
    val color by animateColorAsState((if (stale) AirLevel.UNKNOWN else level).swatch(), tween(600), label = "gaugeColor")
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val strokePx = stroke.toPx()
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(strokePx / 2, strokePx / 2)
            drawArc(track, 135f, 270f, false, topLeft, arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
            if (sweep > 0f) {
                drawArc(
                    Brush.sweepGradient(listOf(color.copy(alpha = 0.55f), color, color.copy(alpha = 0.55f))),
                    135f,
                    270f * sweep,
                    false,
                    topLeft,
                    arcSize,
                    style = Stroke(strokePx, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/** Card for a notice: Bluetooth off, permissions, errors. */
@Composable
fun NoticeCard(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Info,
    tone: Color = MaterialTheme.colorScheme.primary,
    action: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = tone.copy(alpha = 0.10f),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (action != null) {
                    Spacer(Modifier.height(8.dp))
                    action()
                }
            }
        }
    }
}

@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 56.dp) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(listOf(Color(0xFF1FB5A3), Color(0xFF0A5C66)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Air, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.58f))
    }
}

@Composable
fun StatText(label: String, value: String, modifier: Modifier = Modifier) {
    // Read as one item ("Min, 420") instead of two a screen reader has to step through.
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * A label with a switch. A tap anywhere on the row flips it, and a screen reader meets one item
 * ("Show all devices, switch, off") instead of a text and a separate switch.
 */
@Composable
fun ToggleRow(
    text: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            // The height a switch takes when it handles taps itself.
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = style, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * Runs [toTop] when the tab the screen belongs to is tapped while it is already showing. [signal]
 * counts those taps. The count a screen first appears with is not a tap on it, so coming back to a
 * tab keeps the place it was left at.
 */
@Composable
fun ScrollToTopOnReselect(signal: Int, toTop: suspend () -> Unit) {
    var seen by remember { mutableIntStateOf(signal) }
    LaunchedEffect(signal) {
        if (signal != seen) {
            seen = signal
            toTop()
        }
    }
}

@Composable
fun SpacedRow(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

/** How long ago [then] was, in the app's language: "5 min ago". */
@Composable
fun relativeTime(then: Long, now: Long = System.currentTimeMillis()): String = relativeTime(LocalResources.current, then, now)

/** The same for code that is not drawing a screen. */
fun relativeTime(resources: android.content.res.Resources, then: Long, now: Long = System.currentTimeMillis()): String {
    val diff = (now - then).coerceAtLeast(0)
    return when {
        diff < 10_000 -> resources.getString(R.string.time_just_now)
        diff < 60_000 -> resources.getString(R.string.time_seconds_ago, diff / 1000)
        diff < 3_600_000 -> resources.getString(R.string.time_minutes_ago, diff / 60_000)
        diff < 86_400_000 -> resources.getString(R.string.time_hours_ago, diff / 3_600_000)
        else -> resources.getString(R.string.time_days_ago, diff / 86_400_000)
    }
}

/**
 * The words for the text `core` composes, in the app's language. Pass it to the functions of
 * `core` that build a sentence. A new one is made when the language changes, so composables that
 * are handed it draw again.
 */
@Composable
fun phrases(): Phrasebook {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    return remember(resources, configuration) { ResourcePhrasebook(resources) }
}

/** One phrase of `core` in the app's language: a metric's name, a level, a mode. */
@Composable
@ReadOnlyComposable
fun phrase(phrase: Phrase): String = stringResource(phrase.res())

/** Time-of-day pattern in the phone's 12- or 24-hour setting. */
@Composable
@ReadOnlyComposable
fun appClockPattern(): String =
    clockPattern(android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current))

/** A date with a time of day, such as "24 Dec 2026, 14:05". [clock] comes from [appClockPattern]. */
fun formatDateTime(millis: Long, locale: java.util.Locale, clock: String): String {
    val date = java.util.Date(millis)
    return java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, locale).format(date) + ", " +
        java.text.SimpleDateFormat(clock, locale).format(date)
}

/** The app's current locale, read so composables update when the user changes language. */
@Composable
@ReadOnlyComposable
fun appLocale(): java.util.Locale =
    androidx.core.os.ConfigurationCompat.getLocales(androidx.compose.ui.platform.LocalConfiguration.current)[0]
        ?: java.util.Locale.ROOT
