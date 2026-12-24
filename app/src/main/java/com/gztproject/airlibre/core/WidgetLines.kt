package com.gztproject.airlibre.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class WidgetLine(
    val label: String,
    val value: String,
    val detail: String,
    val level: AirLevel,
)

fun defaultWidgetPollutants(): Set<Pollutant> = setOf(Pollutant.PM25, Pollutant.CO2)

fun decodeWidgetSelection(stored: String?): Set<Pollutant> {
    if (stored == null) return defaultWidgetPollutants()
    if (stored.isBlank()) return emptySet()
    return stored.split(",").mapNotNull { runCatching { Pollutant.valueOf(it.trim()) }.getOrNull() }.toSet()
}

fun encodeWidgetSelection(selected: Set<Pollutant>): String =
    Pollutant.entries.filter { it in selected }.joinToString(",") { it.name }

fun widgetLines(
    selected: Set<Pollutant>,
    reading: AtmotubeReading?,
    pm: AtmotubePmReading?,
    cuts: Map<Pollutant, BandCuts>,
    hourly: HourlyPm?,
    phrases: Phrasebook,
    pmHeld: Boolean = false,
    locale: Locale = Locale.getDefault(),
): List<WidgetLine> {
    if (selected.isEmpty()) {
        return listOf(WidgetLine(phrases.text(Phrase.WIDGET_NONE_LABEL), "—", phrases.text(Phrase.WIDGET_NONE_DETAIL), AirLevel.UNKNOWN))
    }
    return Pollutant.entries.filter { it in selected }.map { pollutant ->
        val metric = widgetMetric(pollutant, reading, pm, cuts, phrases, locale)
        val hourValue = hourlyValue(pollutant, hourly)
        val pmPollutant = pollutant == Pollutant.PM1 || pollutant == Pollutant.PM25 || pollutant == Pollutant.PM10
        val detail = when {
            metric.level == AirLevel.UNKNOWN -> metric.caption
            pmHeld && pmPollutant -> "${metric.caption} · ${phrases.text(Phrase.WIDGET_LAST_READ_AFTER)}"
            hourValue != null -> "${metric.caption} · ${phrases.text(Phrase.PM_THIS_HOUR_AFTER, formatPm(hourValue, phrases, locale))}"
            pmPollutant -> "${metric.caption} · ${phrases.text(Phrase.WIDGET_LIVE_AFTER)}"
            else -> metric.caption
        }
        val shown = if (metric.unit.isEmpty()) metric.value else "${metric.value} ${metric.unit}"
        WidgetLine(metric.label, shown, detail, metric.level)
    }
}

fun encodeWidgetLines(lines: List<WidgetLine>): String =
    lines.joinToString("\n") { line ->
        listOf(line.label, line.value, line.detail, line.level.name).joinToString("\t")
    }

fun decodeWidgetLines(text: String?): List<WidgetLine> {
    if (text.isNullOrBlank()) return emptyList()
    return text.lines().mapNotNull { line ->
        val parts = line.split("\t")
        if (parts.size != 4) return@mapNotNull null
        val level = runCatching { AirLevel.valueOf(parts[3]) }.getOrNull() ?: return@mapNotNull null
        WidgetLine(parts[0], parts[1], parts[2], level)
    }
}

/**
 * The widget's status line. [current] says whether the reading still stands for the air right now
 * (see [readingIsCurrent]); the widget cannot tell by itself, since it is only drawn when the app
 * draws it. A reading from another day is shown with its date.
 */
fun widgetFreshness(
    updatedAtMillis: Long?,
    nowMillis: Long,
    current: Boolean,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    zone: TimeZone = TimeZone.getDefault(),
    use24Hour: Boolean = true,
): String {
    if (updatedAtMillis == null) return phrases.text(Phrase.WIDGET_CONNECT)
    if (current) return phrases.text(Phrase.PM_LIVE)
    val day = SimpleDateFormat("yyyyMMdd", Locale.ROOT).apply { timeZone = zone }
    val sameDay = day.format(Date(updatedAtMillis)) == day.format(Date(nowMillis))
    val clock = clockPattern(use24Hour)
    val format = SimpleDateFormat(if (sameDay) clock else "${phrases.text(Phrase.DATE_DAY_MONTH)}, $clock", locale)
    format.timeZone = zone
    return phrases.text(Phrase.WIDGET_UPDATED, format.format(Date(updatedAtMillis)))
}

fun AirLevel.widgetColor(): Int = when (this) {
    AirLevel.GOOD -> 0xFF0B6E66.toInt()
    AirLevel.FAIR -> 0xFF0E6B52.toInt()
    AirLevel.MODERATE -> 0xFF8A6A00.toInt()
    AirLevel.POOR -> 0xFFC4382D.toInt()
    AirLevel.VERY_POOR -> 0xFF960032.toInt()
    AirLevel.EXTREMELY_POOR -> 0xFF7D2181.toInt()
    AirLevel.UNKNOWN -> 0xFF5E594F.toInt()
}

private fun hourlyValue(pollutant: Pollutant, hourly: HourlyPm?): Double? = when (pollutant) {
    Pollutant.PM1 -> hourly?.pm1
    Pollutant.PM25 -> hourly?.pm25
    Pollutant.PM10 -> hourly?.pm10
    else -> null
}

private fun widgetMetric(
    pollutant: Pollutant,
    reading: AtmotubeReading?,
    pm: AtmotubePmReading?,
    cuts: Map<Pollutant, BandCuts>,
    phrases: Phrasebook,
    locale: Locale,
): MetricReadout {
    val band = cuts[pollutant] ?: defaultCuts(pollutant)
    val waiting = MetricReadout(pollutant.label, "—", "", AirLevel.UNKNOWN, phrases.text(Phrase.CAPTION_WAITING))
    return when (pollutant) {
        Pollutant.CO2 -> reading?.let { co2Metric(it.co2Ppm, phrases, locale, band) } ?: waiting
        Pollutant.PM1 -> pm?.let { pm1Metric(it.pm1, phrases, locale, band) } ?: waiting
        Pollutant.PM25 -> pm?.let { pm25Metric(it.pm25, phrases, locale, band) } ?: waiting
        Pollutant.PM10 -> pm?.let { pm10Metric(it.pm10, phrases, locale, band) } ?: waiting
        Pollutant.VOC -> reading?.let { vocMetric(it.vocIndex, it.vocPpb, phrases, locale, band) } ?: waiting
        Pollutant.NOX -> reading?.let { noxMetric(it.noxIndex, phrases, locale, band) } ?: waiting
    }
}
