package com.gztproject.airlibre.core

import java.util.Locale

enum class MetricGroup(val title: Phrase) {
    POLLUTANTS(Phrase.GROUP_AIR_QUALITY),
    CLIMATE(Phrase.GROUP_CLIMATE),
    PARTICLES(Phrase.GROUP_PARTICLES),
    DEVICE(Phrase.GROUP_DEVICE),
}

/**
 * Every value the PRO 2 reports that can be shown, stored and charted.
 *
 * [column] is the column in the local sample database, so it must stay stable once released.
 * [pollutant] links the metric to its editable bands; metrics without one have no air-quality
 * level and are drawn in a neutral color.
 */
enum class Metric(
    val column: String,
    val label: Phrase,
    val unit: String,
    val decimals: Int,
    val group: MetricGroup,
    val pollutant: Pollutant? = null,
    val description: Phrase,
) {
    CO2("co2", Phrase.METRIC_CO2, "ppm", 0, MetricGroup.POLLUTANTS, Pollutant.CO2, Phrase.ABOUT_CO2),
    PM25("pm25", Phrase.METRIC_PM25, "µg/m³", 1, MetricGroup.POLLUTANTS, Pollutant.PM25, Phrase.ABOUT_PM25),
    PM10("pm10", Phrase.METRIC_PM10, "µg/m³", 1, MetricGroup.POLLUTANTS, Pollutant.PM10, Phrase.ABOUT_PM10),
    PM1("pm1", Phrase.METRIC_PM1, "µg/m³", 1, MetricGroup.POLLUTANTS, Pollutant.PM1, Phrase.ABOUT_PM1),
    VOC("voc", Phrase.METRIC_VOC, "index", 0, MetricGroup.POLLUTANTS, Pollutant.VOC, Phrase.ABOUT_VOC),
    TVOC("voc_ppb", Phrase.METRIC_TVOC, "ppb", 0, MetricGroup.POLLUTANTS, null, Phrase.ABOUT_TVOC),
    NOX("nox", Phrase.METRIC_NOX, "index", 0, MetricGroup.POLLUTANTS, Pollutant.NOX, Phrase.ABOUT_NOX),
    TEMPERATURE("temp", Phrase.METRIC_TEMPERATURE, "°C", 1, MetricGroup.CLIMATE, null, Phrase.ABOUT_TEMPERATURE),
    HUMIDITY("hum", Phrase.METRIC_HUMIDITY, "%", 0, MetricGroup.CLIMATE, null, Phrase.ABOUT_HUMIDITY),
    PRESSURE("press", Phrase.METRIC_PRESSURE, "hPa", 1, MetricGroup.CLIMATE, null, Phrase.ABOUT_PRESSURE),
    PM05_COUNT("n05", Phrase.METRIC_PM05_COUNT, "#/cm³", 0, MetricGroup.PARTICLES, null, Phrase.ABOUT_PM05_COUNT),
    PM1_COUNT("n1", Phrase.METRIC_PM1_COUNT, "#/cm³", 0, MetricGroup.PARTICLES, null, Phrase.ABOUT_PM1_COUNT),
    PM25_COUNT("n25", Phrase.METRIC_PM25_COUNT, "#/cm³", 0, MetricGroup.PARTICLES, null, Phrase.ABOUT_PM25_COUNT),
    PM10_COUNT("n10", Phrase.METRIC_PM10_COUNT, "#/cm³", 0, MetricGroup.PARTICLES, null, Phrase.ABOUT_PM10_COUNT),
    PARTICLE_SIZE("psize", Phrase.METRIC_PARTICLE_SIZE, "µm", 1, MetricGroup.PARTICLES, null, Phrase.ABOUT_PARTICLE_SIZE),
    BATTERY("battery", Phrase.METRIC_BATTERY, "%", 0, MetricGroup.DEVICE, null, Phrase.ABOUT_BATTERY),
    ;

    fun format(value: Double, locale: Locale = Locale.getDefault()): String =
        if (decimals == 0) {
            java.text.NumberFormat.getIntegerInstance(locale).format(Math.round(value))
        } else {
            String.format(locale, "%.${decimals}f", value)
        }

    fun formatWithUnit(value: Double, locale: Locale = Locale.getDefault()): String =
        "${format(value, locale)} $unit"

    companion object {
        val particleCounts = listOf(PM05_COUNT, PM1_COUNT, PM25_COUNT, PM10_COUNT)
        fun byColumn(column: String): Metric? = entries.firstOrNull { it.column == column }
    }
}

/**
 * Longest pause between two readings that charts still draw a line across, or 0 for the chart's
 * own limit. The particle sensor rests for up to 15 minutes between measurements, so its readings
 * are joined over 40 minutes: one missed measurement does not break the line, an outage does.
 */
val Metric.maxChartGapMs: Long
    get() = when (this) {
        Metric.PM1, Metric.PM25, Metric.PM10, Metric.PARTICLE_SIZE,
        Metric.PM05_COUNT, Metric.PM1_COUNT, Metric.PM25_COUNT, Metric.PM10_COUNT -> 40 * 60_000L
        else -> 0L
    }

/**
 * The particle size a count metric is about, as its line is named on a chart: "PM2.5". A symbol,
 * the same in every language. Empty for the other metrics.
 */
fun Metric.countSize(): String = when (this) {
    Metric.PM05_COUNT -> "PM0.5"
    Metric.PM1_COUNT -> "PM1"
    Metric.PM25_COUNT -> "PM2.5"
    Metric.PM10_COUNT -> "PM10"
    else -> ""
}

/**
 * The columns of the CSV export. Other programs read that file, so the names are English in every
 * language and must not change.
 */
fun csvHeader(): List<String> =
    listOf("timestamp", "time", "source") + Metric.entries.map { "${it.label.english} (${it.unit})" } + listOf("flags", "latitude", "longitude")

/** The metric that charts this pollutant. */
fun Pollutant.metric(): Metric = Metric.entries.first { it.pollutant == this }

/** The metric called [name], as carried in a notification's intent, or null when there is none. */
fun metricNamed(name: String?): Metric? = Metric.entries.firstOrNull { it.name == name }

/**
 * Title of an alert notification: "CO₂ is poor". One phrase per level, because the level's word
 * takes another form inside a sentence: lower case in English, another ending elsewhere.
 */
fun alertTitle(pollutant: Pollutant, level: AirLevel, phrases: Phrasebook): String {
    val sentence = when (level) {
        AirLevel.UNKNOWN -> Phrase.ALERT_TITLE_UNKNOWN
        AirLevel.GOOD -> Phrase.ALERT_TITLE_GOOD
        AirLevel.FAIR -> Phrase.ALERT_TITLE_FAIR
        AirLevel.MODERATE -> Phrase.ALERT_TITLE_MODERATE
        AirLevel.POOR -> Phrase.ALERT_TITLE_POOR
        AirLevel.VERY_POOR -> Phrase.ALERT_TITLE_VERY_POOR
        AirLevel.EXTREMELY_POOR -> Phrase.ALERT_TITLE_EXTREMELY_POOR
    }
    return phrases.text(sentence, phrases.text(pollutant.metric().label))
}

/**
 * Level for a metric's value: the editable bands for pollutants, a comfort reading for
 * temperature and humidity, and [AirLevel.UNKNOWN] for the rest.
 */
fun metricLevel(metric: Metric, value: Double?, cuts: Map<Pollutant, BandCuts>): AirLevel {
    if (value == null || !value.isFinite()) return AirLevel.UNKNOWN
    metric.pollutant?.let { pollutant ->
        return (cuts[pollutant] ?: defaultCuts(pollutant)).levelFor(value)
    }
    return when (metric) {
        Metric.HUMIDITY -> when {
            value in 30.0..60.0 -> AirLevel.GOOD
            value in 25.0..70.0 -> AirLevel.FAIR
            else -> AirLevel.MODERATE
        }
        Metric.TEMPERATURE -> when {
            value in 18.0..25.0 -> AirLevel.GOOD
            value in 16.0..28.0 -> AirLevel.FAIR
            else -> AirLevel.MODERATE
        }
        else -> AirLevel.UNKNOWN
    }
}

/**
 * Short word under a value: the band name for pollutants, a comfort word for climate. Null for a
 * metric that has no such word.
 */
fun metricCaption(metric: Metric, value: Double?, cuts: Map<Pollutant, BandCuts>): Phrase? {
    if (value == null || !value.isFinite()) return Phrase.CAPTION_NO_READING
    if (metric.pollutant != null) return levelLabel(metricLevel(metric, value, cuts))
    return when (metric) {
        Metric.HUMIDITY -> when {
            value < 30 -> Phrase.COMFORT_DRY
            value > 60 -> Phrase.COMFORT_HUMID
            else -> Phrase.COMFORT_COMFORTABLE
        }
        Metric.TEMPERATURE -> when {
            value < 18 -> Phrase.COMFORT_COOL
            value > 25 -> Phrase.COMFORT_WARM
            else -> Phrase.COMFORT_COMFORTABLE
        }
        Metric.PRESSURE -> when {
            value < 1000 -> Phrase.PRESSURE_LOW
            value > 1025 -> Phrase.PRESSURE_HIGH
            else -> Phrase.PRESSURE_NORMAL
        }
        else -> null
    }
}

/** Parses the file list from `history get`: `name,size;name,size;…`, new files first. */
fun parseHistoryFileList(output: String): List<String> =
    output.replace("history get", "")
        .trim()
        .split(";")
        .map { it.substringBefore(",").trim() }
        .filter { it.isNotEmpty() && (it.contains("h_new") || it.contains("h_active")) }
        .sortedBy { if (it.contains("h_new")) 0 else 1 }

/** Random static BLE addresses have the two top bits of the first octet set. */
fun isRandomStaticAddress(address: String): Boolean {
    val first = address.substringBefore(":").toIntOrNull(16) ?: return false
    return first and 0xC0 == 0xC0
}
