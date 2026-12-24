package com.gztproject.airlibre.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.gztproject.airlibre.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** [maxGapMs] widens the pause the line is drawn across, for sensors that rest between readings. */
@Immutable
class ChartSeries(val values: FloatArray, val color: Color, val label: String, val maxGapMs: Long = 0L)

/** A band below [upTo] drawn in [color]. Bands are listed from low to high. */
@Immutable
data class ChartBand(val upTo: Double, val color: Color)

/**
 * Time series chart: smooth lines with a soft fill, gaps where data is missing, optional
 * air-quality bands behind the line, and tap or drag to read a value. [description] says in words
 * what the chart shows, for screen readers, which cannot reach the drawing or its tooltip.
 */
@Composable
fun TrendChart(
    timestamps: LongArray,
    series: List<ChartSeries>,
    from: Long,
    to: Long,
    bucketMs: Long,
    modifier: Modifier = Modifier,
    decimals: Int = 1,
    unit: String = "",
    zeroBased: Boolean = false,
    bands: List<ChartBand> = emptyList(),
    showAxes: Boolean = true,
    interactive: Boolean = true,
    description: String? = null,
) {
    val measurer = rememberTextMeasurer()
    val colors = MaterialTheme.colorScheme
    val labelStyle = TextStyle(color = colors.onSurfaceVariant, fontSize = 10.sp)
    val tooltipStyle = TextStyle(color = colors.inverseOnSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    var selectedX by remember(timestamps) { mutableStateOf<Float?>(null) }
    val locale = appLocale()
    val clock = appClockPattern()
    val noData = stringResource(R.string.chart_no_data_period)
    val dayMonth = stringResource(R.string.date_day_month)
    val weekdayDayMonth = stringResource(R.string.date_weekday_day_month)
    val described = if (description != null) Modifier.semantics { contentDescription = description } else Modifier

    val gesture = if (interactive && timestamps.isNotEmpty()) {
        Modifier
            .pointerInput(timestamps) {
                detectTapGestures { pos -> selectedX = if (selectedX != null) null else pos.x }
            }
            .pointerInput(timestamps) {
                detectHorizontalDragGestures(
                    onDragStart = { selectedX = it.x },
                    onDragEnd = { selectedX = null },
                    onDragCancel = { selectedX = null },
                ) { change, _ -> selectedX = change.position.x }
            }
    } else {
        Modifier
    }

    Canvas(modifier = modifier.then(described).then(gesture)) {
        val axisHeight = if (showAxes) 18.dp.toPx() else 0f
        val plotTop = if (showAxes) 8.dp.toPx() else 4.dp.toPx()
        val plot = Size(size.width, size.height - axisHeight - plotTop)
        if (plot.height <= 0f || to <= from) return@Canvas

        var lo = Float.POSITIVE_INFINITY
        var hi = Float.NEGATIVE_INFINITY
        for (s in series) for (v in s.values) if (!v.isNaN()) {
            lo = min(lo, v)
            hi = max(hi, v)
        }
        if (lo == Float.POSITIVE_INFINITY) {
            val text = measurer.measure(noData, labelStyle.copy(fontSize = 13.sp))
            drawText(text, topLeft = Offset((size.width - text.size.width) / 2f, (size.height - text.size.height) / 2f))
            return@Canvas
        }
        var spanY = hi - lo
        if (spanY < 1e-3f) spanY = max(abs(hi) * 0.1f, 1f)
        var yMin = if (zeroBased) min(0f, lo) else lo - spanY * 0.15f
        var yMax = hi + spanY * 0.15f
        val step = niceStep((yMax - yMin) / 3f)
        yMin = (floor(yMin / step) * step).let { if (zeroBased) max(it, min(0f, lo)) else it }
        yMax = ceil(yMax / step) * step

        fun x(t: Long): Float = ((t - from).toDouble() / (to - from) * plot.width).toFloat()
        fun y(v: Float): Float = plotTop + plot.height - (v - yMin) / (yMax - yMin) * plot.height

        // Bands behind everything.
        var bandLow = yMin.toDouble()
        for (band in bands) {
            val top = min(band.upTo, yMax.toDouble())
            if (top > bandLow) {
                drawRect(
                    color = band.color.copy(alpha = 0.10f),
                    topLeft = Offset(0f, y(top.toFloat())),
                    size = Size(plot.width, y(bandLow.toFloat()) - y(top.toFloat())),
                )
            }
            bandLow = max(bandLow, band.upTo)
            if (bandLow >= yMax) break
        }

        // Grid lines and value labels.
        if (showAxes) {
            var g = yMin + step
            while (g < yMax - step * 0.01f) {
                val gy = y(g)
                drawLine(
                    color = colors.outlineVariant.copy(alpha = 0.6f),
                    start = Offset(0f, gy),
                    end = Offset(plot.width, gy),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                )
                val label = measurer.measure(formatAxis(g, step), labelStyle)
                drawText(label, topLeft = Offset(2.dp.toPx(), gy - label.size.height - 1.dp.toPx()))
                g += step
            }
            drawTimeAxis(measurer, labelStyle, from, to, plot, plotTop, locale, clock, dayMonth)
        }

        val gapMs = max(bucketMs * 3, 90_000L)
        series.forEachIndexed { index, s ->
            drawSeries(timestamps, s, ::x, ::y, max(gapMs, s.maxGapMs), fill = index == 0 && series.size == 1, plotBottom = plotTop + plot.height)
        }

        // Selection.
        val sx = selectedX
        if (sx != null && timestamps.isNotEmpty()) {
            val idx = nearestIndex(timestamps, series, sx, ::x)
            if (idx >= 0) {
                val px = x(timestamps[idx])
                drawLine(colors.onSurface.copy(alpha = 0.35f), Offset(px, plotTop), Offset(px, plotTop + plot.height), 1.dp.toPx())
                val parts = mutableListOf<String>()
                series.forEach { s ->
                    val v = s.values.getOrNull(idx) ?: Float.NaN
                    if (!v.isNaN()) {
                        drawCircle(colors.surface, 6.dp.toPx(), Offset(px, y(v)))
                        drawCircle(s.color, 4.dp.toPx(), Offset(px, y(v)))
                        val prefix = if (series.size > 1) "${s.label} " else ""
                        parts += prefix + formatValue(v, decimals, locale) + if (unit.isNotEmpty()) " $unit" else ""
                    }
                }
                val time = formatTooltipTime(timestamps[idx], to - from, locale, clock, weekdayDayMonth)
                val text = measurer.measure(parts.joinToString("  ·  ") + "\n" + time, tooltipStyle)
                val pad = 8.dp.toPx()
                val w = text.size.width + pad * 2
                val h = text.size.height + pad * 2
                val left = (px - w / 2).coerceIn(0f, size.width - w)
                drawRoundRect(colors.inverseSurface, Offset(left, 0f), Size(w, h), CornerRadius(10.dp.toPx()))
                drawText(text, topLeft = Offset(left + pad, pad))
            }
        }
    }
}

/** Small line without axes for tiles. */
@Composable
fun Sparkline(
    timestamps: LongArray,
    values: FloatArray,
    from: Long,
    to: Long,
    color: Color,
    modifier: Modifier = Modifier,
    maxGapMs: Long = 0L,
) {
    Canvas(modifier = modifier) {
        if (to <= from || timestamps.isEmpty()) return@Canvas
        var lo = Float.POSITIVE_INFINITY
        var hi = Float.NEGATIVE_INFINITY
        for (v in values) if (!v.isNaN()) {
            lo = min(lo, v)
            hi = max(hi, v)
        }
        if (lo == Float.POSITIVE_INFINITY) return@Canvas
        val span = (hi - lo).let { if (it < 1e-3f) max(abs(hi) * 0.1f, 1f) else it }
        val yMin = lo - span * 0.2f
        val yMax = hi + span * 0.2f
        val inset = 3.dp.toPx()
        fun x(t: Long) = ((t - from).toDouble() / (to - from) * size.width).toFloat()
        fun y(v: Float) = inset + (size.height - inset * 2) * (1f - (v - yMin) / (yMax - yMin))
        drawSeries(timestamps, ChartSeries(values, color, ""), ::x, ::y, gapMs = max(5 * 60_000L, maxGapMs), fill = true, plotBottom = size.height, strokeDp = 2f)
        val last = values.indexOfLast { !it.isNaN() }
        if (last >= 0) drawCircle(color, 3.dp.toPx(), Offset(x(timestamps[last]), y(values[last])))
    }
}

/**
 * Groups the readings into lines: each group holds the indices of values that are at most [gapMs]
 * apart. Timestamps without a value are skipped, since other sensors report while this one rests.
 */
internal fun chartRuns(timestamps: LongArray, values: FloatArray, gapMs: Long): List<List<Int>> {
    val runs = mutableListOf<MutableList<Int>>()
    for (i in 0 until min(timestamps.size, values.size)) {
        if (values[i].isNaN()) continue
        val run = runs.lastOrNull()
        if (run != null && timestamps[i] - timestamps[run.last()] <= gapMs) run += i else runs += mutableListOf(i)
    }
    return runs
}

private fun DrawScope.drawSeries(
    timestamps: LongArray,
    series: ChartSeries,
    x: (Long) -> Float,
    y: (Float) -> Float,
    gapMs: Long,
    fill: Boolean,
    plotBottom: Float,
    strokeDp: Float = 2.5f,
) {
    val values = series.values
    val dotSpacing = 12.dp.toPx()
    for (run in chartRuns(timestamps, values, gapMs)) {
        val points = run.map { Offset(x(timestamps[it]), y(values[it])) }
        if (points.size == 1) {
            drawCircle(series.color, strokeDp.dp.toPx(), points[0])
            continue
        }
        val line = Path()
        line.moveTo(points[0].x, points[0].y)
        for ((a, b) in points.zipWithNext()) {
            val mid = (a.x + b.x) / 2f
            line.cubicTo(mid, a.y, mid, b.y, b.x, b.y)
        }
        if (fill) {
            val area = Path().apply {
                addPath(line)
                lineTo(points.last().x, plotBottom)
                lineTo(points.first().x, plotBottom)
                close()
            }
            drawPath(
                area,
                Brush.verticalGradient(
                    listOf(series.color.copy(alpha = 0.30f), series.color.copy(alpha = 0.02f)),
                    startY = 0f,
                    endY = plotBottom,
                ),
            )
        }
        drawPath(line, series.color, style = Stroke(width = strokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Mark the real readings where the line spans a pause, as long as the dots stay apart.
        if (series.maxGapMs > 0L) {
            points.forEachIndexed { i, p ->
                val before = points.getOrNull(i - 1)?.let { p.x - it.x } ?: 0f
                val after = points.getOrNull(i + 1)?.let { it.x - p.x } ?: 0f
                if (before >= dotSpacing || after >= dotSpacing) drawCircle(series.color, (strokeDp + 0.5f).dp.toPx(), p)
            }
        }
    }
}

private fun DrawScope.drawTimeAxis(
    measurer: TextMeasurer,
    style: TextStyle,
    from: Long,
    to: Long,
    plot: Size,
    plotTop: Float,
    locale: Locale,
    clock: String,
    dayMonth: String,
) {
    val span = to - from
    val pattern = when {
        span <= DAY_CHART_MS -> clock
        span <= 8 * 86_400_000L -> "EEE"
        else -> dayMonth
    }
    val format = SimpleDateFormat(pattern, locale)
    val ticks = 4
    for (k in 0..ticks) {
        val t = from + span * k / ticks
        val label = measurer.measure(format.format(Date(t)), style)
        val px = plot.width * k / ticks
        val left = (px - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
        drawText(label, topLeft = Offset(left, plotTop + plot.height + 4.dp.toPx()))
    }
}

private fun nearestIndex(timestamps: LongArray, series: List<ChartSeries>, px: Float, x: (Long) -> Float): Int {
    var best = -1
    var bestDist = Float.MAX_VALUE
    for (i in timestamps.indices) {
        if (series.none { !(it.values.getOrNull(i) ?: Float.NaN).isNaN() }) continue
        val d = abs(x(timestamps[i]) - px)
        if (d < bestDist) {
            bestDist = d
            best = i
        }
    }
    return best
}

private fun niceStep(raw: Float): Float {
    if (raw <= 0f || raw.isNaN()) return 1f
    val exp = floor(log10(raw.toDouble()))
    val base = 10.0.pow(exp)
    val f = raw / base
    val nice = when {
        f <= 1.0 -> 1.0
        f <= 2.0 -> 2.0
        f <= 2.5 -> 2.5
        f <= 5.0 -> 5.0
        else -> 10.0
    }
    return (nice * base).toFloat()
}

private fun formatAxis(value: Float, step: Float): String =
    if (step >= 1f) String.format(Locale.getDefault(), "%,.0f", value) else String.format(Locale.getDefault(), "%.1f", value)

fun formatValue(value: Float, decimals: Int, locale: Locale): String =
    if (decimals == 0) String.format(locale, "%,.0f", value) else String.format(locale, "%.${decimals}f", value)

private fun formatTooltipTime(t: Long, span: Long, locale: Locale, clock: String, weekdayDayMonth: String): String {
    val pattern = if (span <= DAY_CHART_MS) clock else "$weekdayDayMonth, $clock"
    return SimpleDateFormat(pattern, locale).format(Date(t))
}

/** Charts up to this long name a time of day alone; longer ones add the day. */
private const val DAY_CHART_MS = 26 * 3_600_000L

/**
 * The words [chartDescription] and [chartMoment] put around the numbers. The app reads them from
 * its string resources with [chartWords]; [English] is the same wording for the unit tests, and a
 * test compares the two.
 */
data class ChartWords(
    val description: String,
    val noData: String,
    val steady: String,
    val highest: String,
    val highestLowest: String,
    val momentTime: String,
    val momentDayTime: String,
    val dayPattern: String,
) {
    companion object {
        val English = ChartWords(
            description = "%1\$s chart, %2\$s. %3\$s",
            noData = "No data.",
            steady = "steady at %1\$s",
            highest = "highest %1\$s %2\$s",
            highestLowest = "highest %1\$s %2\$s, lowest %3\$s %4\$s",
            momentTime = "at %1\$s",
            momentDayTime = "on %1\$s at %2\$s",
            dayPattern = "EEEE d MMMM",
        )
    }
}

@Composable
fun chartWords(): ChartWords = ChartWords(
    description = stringResource(R.string.chart_description),
    noData = stringResource(R.string.chart_no_data),
    steady = stringResource(R.string.chart_steady),
    highest = stringResource(R.string.chart_highest),
    highestLowest = stringResource(R.string.chart_highest_lowest),
    momentTime = stringResource(R.string.chart_moment_time),
    momentDayTime = stringResource(R.string.chart_moment_day_time),
    dayPattern = stringResource(R.string.date_weekday_day_month_long),
)

/**
 * When a reading was taken, as a phrase for [chartDescription]: "at 21:40", or with the day spelled
 * out on charts longer than a day, since screen readers stumble over "Tue 22 Dec".
 */
internal fun chartMoment(
    t: Long,
    span: Long,
    locale: Locale,
    clock: String,
    words: ChartWords,
    zone: TimeZone = TimeZone.getDefault(),
): String {
    val time = SimpleDateFormat(clock, locale).apply { timeZone = zone }.format(Date(t))
    if (span <= DAY_CHART_MS) return String.format(locale, words.momentTime, time)
    val day = SimpleDateFormat(words.dayPattern, locale).apply { timeZone = zone }.format(Date(t))
    return String.format(locale, words.momentDayTime, day, time)
}

/**
 * What a chart shows, in words: what it charts and over which period, then where each line peaked
 * and where it was lowest. The statistics under the chart already give the numbers; the times are
 * what only the drawing showed. With several lines only the peaks are named, to keep it short to
 * listen to.
 */
internal fun chartDescription(
    title: String,
    period: String,
    timestamps: LongArray,
    lines: List<Pair<String, FloatArray>>,
    unit: String,
    decimals: Int,
    locale: Locale,
    words: ChartWords,
    moment: (Long) -> String,
): String {
    val several = lines.size > 1
    val parts = lines.mapNotNull { (label, values) ->
        var lo = -1
        var hi = -1
        for (i in 0 until min(timestamps.size, values.size)) {
            val v = values[i]
            if (v.isNaN()) continue
            if (lo < 0 || v < values[lo]) lo = i
            if (hi < 0 || v > values[hi]) hi = i
        }
        if (hi < 0) return@mapNotNull null
        fun amount(i: Int) = formatValue(values[i], decimals, locale) + if (unit.isNotEmpty()) " $unit" else ""
        val text = when {
            // Compared as shown: 420.2 and 420.4 are the same reading on a chart without decimals.
            amount(hi) == amount(lo) -> String.format(locale, words.steady, amount(hi))
            several -> String.format(locale, words.highest, amount(hi), moment(timestamps[hi]))
            else -> String.format(locale, words.highestLowest, amount(hi), moment(timestamps[hi]), amount(lo), moment(timestamps[lo]))
        }
        if (several) "$label: $text" else text.replaceFirstChar { it.uppercase(locale) }
    }
    return String.format(locale, words.description, title, period, if (parts.isEmpty()) words.noData else parts.joinToString(". ") + ".")
}
