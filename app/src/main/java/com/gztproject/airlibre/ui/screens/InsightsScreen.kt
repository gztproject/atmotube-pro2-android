package com.gztproject.airlibre.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.BandCuts
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.PlottedPoint
import com.gztproject.airlibre.core.Pollutant
import com.gztproject.airlibre.core.Track
import com.gztproject.airlibre.core.TrackPoint
import com.gztproject.airlibre.core.metricLevel
import com.gztproject.airlibre.core.Co2Exposure
import com.gztproject.airlibre.core.Co2Sample
import com.gztproject.airlibre.core.DayExposure
import com.gztproject.airlibre.core.DecayEvent
import com.gztproject.airlibre.core.ExposureGuides
import com.gztproject.airlibre.core.PmExposure
import com.gztproject.airlibre.core.Ventilation
import com.gztproject.airlibre.core.minutesToReach
import com.gztproject.airlibre.ui.AppViewModel
import com.gztproject.airlibre.ui.ExposureWindow
import com.gztproject.airlibre.ui.InsightsData
import com.gztproject.airlibre.ui.components.LevelChip
import com.gztproject.airlibre.ui.components.SectionHeader
import com.gztproject.airlibre.ui.components.ScrollToTopOnReselect
import com.gztproject.airlibre.ui.components.appClockPattern
import com.gztproject.airlibre.ui.components.appLocale
import com.gztproject.airlibre.ui.theme.swatch
import com.gztproject.airlibre.ui.theme.tone
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Exposure over time and how well rooms ventilate, worked out from the stored readings. */
@Composable
fun InsightsScreen(vm: AppViewModel, contentPadding: PaddingValues, reselected: Int) {
    val window by vm.exposureWindow.collectAsStateWithLifecycle()
    val data by vm.insights.collectAsStateWithLifecycle()
    val profile by vm.settings.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = appLocale()
    val scroll = rememberScrollState()
    ScrollToTopOnReselect(reselected) { scroll.animateScrollTo(0) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        Text("Insights", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp))
        Text(
            "What you were exposed to while carrying the device, and how well rooms air out.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 12.dp),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ExposureWindow.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == window,
                    onClick = { vm.setExposureWindow(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, ExposureWindow.entries.size),
                    icon = {},
                    label = { Text(option.label) },
                )
            }
        }

        val insights = data
        if (insights == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
            return@Column
        }

        SectionHeader("Particles")
        ParticleCard(insights, locale)
        Spacer(Modifier.height(12.dp))
        DailyCard(insights.days, locale)

        SectionHeader("Stale air")
        Co2Card(insights.exposure.co2, insights.window, locale)

        SectionHeader("Ventilation")
        VentilationCard(insights.decays, insights.latestCo2, insights.computedAt, locale)

        SectionHeader("Where you were")
        TrackCard(insights.track, insights.window, profile.cuts, locale) {
            scope.launch {
                val uri = try {
                    vm.exportGpx(insights.window)
                } catch (_: IOException) {
                    Toast.makeText(context, "Could not write the GPX file", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (uri == null) {
                    // The card is drawn from positions read earlier; by now the period may hold none.
                    Toast.makeText(context, "No positions in this period", Toast.LENGTH_SHORT).show()
                } else {
                    shareGpx(context, uri)
                }
            }
        }

        SectionHeader("How this is worked out")
        MethodCard()
    }
}

private fun shareGpx(context: Context, uri: Uri) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/gpx+xml"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share the path"))
}

/**
 * The path of the window, drawn flat with north up and coloured by the PM2.5 measured along it.
 * There is no street map under it: the app has no map data. The GPX export opens in a map app.
 */
@Composable
private fun TrackCard(
    points: List<TrackPoint>,
    window: ExposureWindow,
    cuts: Map<Pollutant, BandCuts>,
    locale: Locale,
    onShare: () -> Unit,
) {
    SettingsCard {
        Column(Modifier.padding(16.dp)) {
            val plot = remember(points) { Track.plot(points) }
            if (plot == null) {
                EmptyText(
                    "No positions in the last ${window.label}. The device needs its location sensor on (Device, Sensors, Location) " +
                        "and a view of the sky; positions are stored while it is connected, and with memory sync.",
                )
                return@Column
            }
            val unknown = MaterialTheme.colorScheme.outline
            val marker = MaterialTheme.colorScheme.onSurface
            Canvas(Modifier.fillMaxWidth().height(240.dp)) {
                val pad = 14.dp.toPx()
                val spanEast = maxOf(plot.widthMeters, Track.MIN_EXTENT_M)
                val spanSouth = maxOf(plot.heightMeters, Track.MIN_EXTENT_M)
                val scale = minOf((size.width - 2 * pad) / spanEast, (size.height - 2 * pad) / spanSouth).toFloat()
                // Centre the path, including the slack added for a path smaller than the minimum.
                val left = (size.width - (plot.widthMeters * scale).toFloat()) / 2f
                val top = (size.height - (plot.heightMeters * scale).toFloat()) / 2f
                fun at(p: PlottedPoint) = Offset(left + (p.east * scale).toFloat(), top + (p.south * scale).toFloat())
                fun colour(p: PlottedPoint) =
                    p.point.pm25?.let { metricLevel(Metric.PM25, it, cuts).swatch() } ?: unknown
                val stroke = 5.dp.toPx()
                for (segment in plot.segments) {
                    if (segment.size == 1) drawCircle(colour(segment[0]), stroke * 0.8f, at(segment[0]))
                    for (i in 1 until segment.size) {
                        drawLine(colour(segment[i]), at(segment[i - 1]), at(segment[i]), strokeWidth = stroke, cap = StrokeCap.Round)
                    }
                }
                val first = plot.segments.first().first()
                val last = plot.segments.last().last()
                drawCircle(marker, stroke * 1.1f, at(first), style = Stroke(width = 2.dp.toPx()))
                drawCircle(marker, stroke * 0.9f, at(last))
            }
            Spacer(Modifier.height(8.dp))
            val extent = maxOf(plot.widthMeters, plot.heightMeters, Track.MIN_EXTENT_M)
            Text(
                "${Track.distanceText(plot.lengthMeters, locale)} travelled · the picture spans about ${Track.distanceText(extent, locale)} · north is up",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Coloured by PM2.5 with your level bands; grey where there was no particle reading. Ring: start. Dot: end. " +
                    "A gap means the device reported no position for over ${Track.MAX_GAP_MS / 60_000} minutes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            OutlinedButton(onClick = onShare, modifier = Modifier.padding(top = 8.dp)) { Text("Share as GPX for a map app") }
        }
    }
}

@Composable
private fun ParticleCard(data: InsightsData, locale: Locale) {
    val pm25 = data.exposure.pm25
    val pm10 = data.exposure.pm10
    SettingsCard {
        Column(Modifier.padding(16.dp)) {
            if (pm25 == null) {
                EmptyText(
                    "No particle readings in the last ${data.window.label}. Keep the particle sensor on " +
                        "(Device, Sensors) and the device with you.",
                )
                return@Column
            }
            // A day or less is held against the 24-hour guideline, longer spans against the annual one.
            val shortTerm = data.window == ExposureWindow.H24
            val guideline = if (shortTerm) ExposureGuides.WHO_PM25_24H else ExposureGuides.WHO_PM25_ANNUAL
            val guidelineName = if (shortTerm) "WHO 24-hour guideline" else "WHO annual guideline"
            val ratio = pm25.mean / guideline
            val level = when {
                ratio <= 0.5 -> AirLevel.GOOD
                ratio <= 1.0 -> AirLevel.FAIR
                ratio <= 2.0 -> AirLevel.MODERATE
                ratio <= 4.0 -> AirLevel.POOR
                else -> AirLevel.VERY_POOR
            }

            Text("Average PM2.5", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(String.format(locale, "%.1f", pm25.mean), style = MaterialTheme.typography.displaySmall)
                Text(
                    " µg/m³",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Spacer(Modifier.weight(1f))
                LevelChip(
                    level,
                    if (ratio <= 1.0) String.format(locale, "%.0f %% of guideline", ratio * 100) else String.format(locale, "%.1f× guideline", ratio),
                    Modifier.padding(bottom = 8.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (ratio / 2.0).toFloat().coerceIn(0f, 1f) },
                color = level.swatch(),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                String.format(locale, "%s: %.0f µg/m³ (middle of the bar)", guidelineName, guideline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            InfoRow("Highest 15 minutes", String.format(locale, "%.0f µg/m³", pm25.peak))
            if (pm10 != null) {
                val pm10Guide = if (shortTerm) ExposureGuides.WHO_PM10_24H else ExposureGuides.WHO_PM10_ANNUAL
                InfoRow("Average PM10", String.format(locale, "%.1f µg/m³ (guideline %.0f)", pm10.mean, pm10Guide))
            }
            InfoRow("Inhaled PM2.5, estimate", doseText(pm25, locale))
            InfoRow(
                "Per 24 hours measured",
                String.format(
                    locale, "≈ %.0f µg (at the WHO level: %.0f)",
                    pm25.doseUg * DAY_MS / pm25.coveredMs, ExposureGuides.PM25_DAY_REFERENCE_DOSE_UG,
                ),
            )
            Text(
                coverageText(pm25.coveredMs, data.window),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private fun doseText(pm: PmExposure, locale: Locale): String =
    if (pm.doseUg >= 1000) String.format(locale, "≈ %.1f mg", pm.doseUg / 1000) else String.format(locale, "≈ %.0f µg", pm.doseUg)

private fun coverageText(coveredMs: Long, window: ExposureWindow): String {
    val share = coveredMs.toDouble() / window.durationMs
    val base = "From ${durationText(coveredMs)} of readings in the last ${window.label}."
    return if (share < 0.25) "$base That is a small part of the time, so read these as a sample." else base
}

@Composable
private fun DailyCard(days: List<DayExposure>, locale: Locale) {
    val measured = days.filter { it.pm25Reliable }
    val over = measured.count { it.pm25OverGuideline }
    SettingsCard {
        Column(Modifier.padding(16.dp)) {
            Text("PM2.5 by day, last ${days.size} days", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(12.dp))
            DailyBars(days, Modifier.fillMaxWidth().height(96.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                val format = SimpleDateFormat("d MMM", locale)
                Text(
                    format.format(Date(days.first().dayStart)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text("Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    measured.isEmpty() -> "No day has 6 hours of particle readings yet. Faded bars are days with less."
                    over == 0 -> "None of the ${measured.size} measured days was above the WHO 24-hour guideline of 15 µg/m³."
                    else -> "$over of the ${measured.size} measured days ${if (over == 1) "was" else "were"} above the WHO " +
                        "24-hour guideline of 15 µg/m³ (dashed line). WHO allows for 3 to 4 such days a year."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DailyBars(days: List<DayExposure>, modifier: Modifier = Modifier) {
    val good = AirLevel.FAIR.swatch()
    val bad = AirLevel.POOR.swatch()
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val guideline = ExposureGuides.WHO_PM25_24H
    val top = maxOf(guideline * 1.6, days.maxOfOrNull { it.pm25Mean ?: 0.0 } ?: 0.0)
    Canvas(modifier) {
        val slot = size.width / days.size
        val barWidth = slot * 0.64f
        val radius = CornerRadius(barWidth / 4, barWidth / 4)
        days.forEachIndexed { i, day ->
            val left = i * slot + (slot - barWidth) / 2
            val mean = day.pm25Mean
            if (mean == null) {
                drawRoundRect(track, Offset(left, size.height - 3.dp.toPx()), Size(barWidth, 3.dp.toPx()), radius)
            } else {
                val height = (mean / top * size.height).toFloat().coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    color = (if (mean > guideline) bad else good).copy(alpha = if (day.pm25Reliable) 1f else 0.35f),
                    topLeft = Offset(left, size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = radius,
                )
            }
        }
        val y = size.height - (guideline / top * size.height).toFloat()
        drawLine(
            color = line,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
        )
    }
}

@Composable
private fun Co2Card(co2: Co2Exposure?, window: ExposureWindow, locale: Locale) {
    SettingsCard {
        Column(Modifier.padding(16.dp)) {
            if (co2 == null) {
                EmptyText("No CO₂ readings in the last ${window.label}.")
                return@Column
            }
            val share = co2.elevatedMs.toDouble() / co2.coveredMs
            val level = when {
                co2.highMs > 0 && co2.highMs.toDouble() / co2.coveredMs > 0.05 -> AirLevel.POOR
                share > 0.25 -> AirLevel.MODERATE
                share > 0.05 -> AirLevel.FAIR
                else -> AirLevel.GOOD
            }
            Text(
                "Time above 1,000 ppm CO₂",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(durationText(co2.elevatedMs), style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.weight(1f))
                LevelChip(level, String.format(locale, "%.0f %% of the time", share * 100), Modifier.padding(bottom = 8.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            InfoRow("Above 2,000 ppm", durationText(co2.highMs))
            InfoRow("Average", String.format(locale, "%,.0f ppm", co2.mean))
            InfoRow("Highest 15 minutes", String.format(locale, "%,.0f ppm", co2.peak))
            Text(
                "From ${durationText(co2.coveredMs)} of readings. Above 1,000 ppm a room needs airing; " +
                    "above 2,000 ppm the air is unacceptable for staying in.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun VentilationCard(decays: List<DecayEvent>, latest: Co2Sample?, now: Long, locale: Locale) {
    SettingsCard {
        Column(Modifier.padding(16.dp)) {
            val newest = decays.firstOrNull()
            // A decay whose last point is the newest reading is still going on.
            val running = newest?.takeIf { latest != null && now - it.end < 4 * 60_000L && it.end >= latest.at - 60_000L }
            if (running != null && latest != null) {
                Text("Airing out now", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(String.format(locale, "%.1f", running.ach), style = MaterialTheme.typography.displaySmall)
                    Text(
                        " air changes per hour",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                val minutes = minutesToReach(latest.ppm.toDouble(), Ventilation.FRESH_PPM, running.ach)
                Text(
                    if (minutes == null) {
                        "CO₂ is at ${latest.ppm} ppm, already below ${Ventilation.FRESH_PPM.roundToInt()} ppm."
                    } else {
                        "At this rate ${latest.ppm} ppm reaches ${Ventilation.FRESH_PPM.roundToInt()} ppm in about " +
                            "${durationText((minutes * 60_000).toLong())}."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
            }

            if (decays.isEmpty()) {
                Text("No measurement yet", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                EmptyText(
                    "To measure a room, leave the device in it when everyone leaves, or open the windows. " +
                        "Once CO₂ has fallen steadily for 10 minutes, the room's air change rate shows up here.",
                )
            } else {
                Text("Measured in the last 2 days", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                val clock = appClockPattern()
                val time = SimpleDateFormat("EEE $clock", locale)
                val endTime = SimpleDateFormat(clock, locale)
                decays.take(6).forEachIndexed { index, event ->
                    if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${time.format(Date(event.start))} to ${endTime.format(Date(event.end))}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                String.format(
                                    locale, "%,.0f → %,.0f ppm · halves every %s",
                                    event.startPpm, event.endPpm, durationText((event.halfLifeMinutes * 60_000).toLong()),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(String.format(locale, "%.1f / h", event.ach), style = MaterialTheme.typography.titleMedium)
                            Text(
                                event.rating.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = ratingLevel(event).tone(),
                            )
                        }
                    }
                }
            }
            Text(
                "Air changes per hour say how often the room's air is replaced. The figure holds for an empty " +
                    "room; with people still in it, the real rate is higher than shown.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

private fun ratingLevel(event: DecayEvent): AirLevel = when (event.rating) {
    com.gztproject.airlibre.core.VentilationRating.VERY_LOW -> AirLevel.POOR
    com.gztproject.airlibre.core.VentilationRating.LOW -> AirLevel.MODERATE
    com.gztproject.airlibre.core.VentilationRating.ADEQUATE -> AirLevel.FAIR
    com.gztproject.airlibre.core.VentilationRating.GOOD -> AirLevel.GOOD
    com.gztproject.airlibre.core.VentilationRating.HIGH -> AirLevel.GOOD
}

@Composable
private fun MethodCard() {
    SettingsCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MethodText(
                "Particles",
                "The average is over the time the device measured, in 15-minute steps, and is compared with the " +
                    "WHO 2021 air quality guidelines: 15 µg/m³ over 24 hours and 5 µg/m³ over a year for PM2.5, " +
                    "45 and 15 for PM10.",
            )
            MethodText(
                "Inhaled amount",
                "Concentration × breathing rate × time. Breathing is taken as 0.5 m³ per hour at rest and " +
                    "1.5 m³ per hour while the device reports motion, rounded from the US EPA Exposure Factors " +
                    "Handbook. It is an estimate for comparing days and places, not a medical figure.",
            )
            MethodText(
                "Stale air",
                "CO₂ at indoor levels is a sign of ventilation, not a pollutant, so it is counted as time above " +
                    "1,000 and 2,000 ppm, the guide values of the German Environment Agency.",
            )
            MethodText(
                "Ventilation",
                "When a room empties, the CO₂ above outdoor air (420 ppm) falls exponentially. The rate of that " +
                    "fall is the air change rate: the tracer-gas decay method of ASTM E741.",
            )
            MethodText(
                "VOC and NOx",
                "These indexes are relative to the sensor's own recent baseline and have no unit, so no " +
                    "cumulative figure is shown for them.",
            )
        }
    }
}

@Composable
private fun MethodText(title: String, text: String) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private const val DAY_MS = 24L * 60L * 60L * 1000L

/** "45 min", "3 h 15 min", "2 d 4 h". */
internal fun durationText(ms: Long): String {
    val minutes = (ms / 60_000.0).roundToInt()
    return when {
        minutes < 1 -> "0 min"
        minutes < 60 -> "$minutes min"
        minutes < 24 * 60 -> if (minutes % 60 == 0) "${minutes / 60} h" else "${minutes / 60} h ${minutes % 60} min"
        else -> {
            val hours = (minutes / 60.0).roundToInt()
            if (hours % 24 == 0) "${hours / 24} d" else "${hours / 24} d ${hours % 24} h"
        }
    }
}
