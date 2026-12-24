package com.gztproject.airlibre.core

import java.util.Locale

enum class MetricGroup(val title: String) {
    POLLUTANTS("Air quality"),
    CLIMATE("Climate"),
    PARTICLES("Particles"),
    DEVICE("Device"),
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
    val label: String,
    val unit: String,
    val decimals: Int,
    val group: MetricGroup,
    val pollutant: Pollutant? = null,
    val description: String,
) {
    CO2(
        "co2", "CO₂", "ppm", 0, MetricGroup.POLLUTANTS, Pollutant.CO2,
        "Carbon dioxide from breathing and combustion. Indoors it is the best sign of how well a room is ventilated.",
    ),
    PM25(
        "pm25", "PM2.5", "µg/m³", 1, MetricGroup.POLLUTANTS, Pollutant.PM25,
        "Fine particles up to 2.5 µm: smoke, traffic, cooking. Small enough to reach deep into the lungs.",
    ),
    PM10(
        "pm10", "PM10", "µg/m³", 1, MetricGroup.POLLUTANTS, Pollutant.PM10,
        "Coarse particles up to 10 µm: dust, pollen, mould spores.",
    ),
    PM1(
        "pm1", "PM1", "µg/m³", 1, MetricGroup.POLLUTANTS, Pollutant.PM1,
        "Ultrafine particles up to 1 µm, mostly from combustion.",
    ),
    VOC(
        "voc", "VOC", "index", 0, MetricGroup.POLLUTANTS, Pollutant.VOC,
        "Sensirion VOC index. 100 is the typical level of the last 24 hours; higher means more volatile organic compounds than usual.",
    ),
    TVOC(
        "voc_ppb", "TVOC", "ppb", 0, MetricGroup.POLLUTANTS, null,
        "Total volatile organic compounds, estimated in parts per billion.",
    ),
    NOX(
        "nox", "NOx", "index", 0, MetricGroup.POLLUTANTS, Pollutant.NOX,
        "Sensirion NOx index. 1 is clean air; it rises with nitrogen oxides from gas stoves and traffic.",
    ),
    TEMPERATURE(
        "temp", "Temperature", "°C", 1, MetricGroup.CLIMATE, null,
        "Air temperature at the device. It reads high while the device charges.",
    ),
    HUMIDITY(
        "hum", "Humidity", "%", 0, MetricGroup.CLIMATE, null,
        "Relative humidity. 40–60 % is comfortable; below 30 % feels dry, above 60 % helps mould grow.",
    ),
    PRESSURE(
        "press", "Pressure", "hPa", 1, MetricGroup.CLIMATE, null,
        "Barometric pressure. Falling pressure often comes before bad weather.",
    ),
    PM05_COUNT(
        "n05", "PM0.5 count", "#/cm³", 0, MetricGroup.PARTICLES, null,
        "Number of particles of 0.5 µm and larger in each cubic centimetre.",
    ),
    PM1_COUNT(
        "n1", "PM1 count", "#/cm³", 0, MetricGroup.PARTICLES, null,
        "Number of particles of 1 µm and larger in each cubic centimetre.",
    ),
    PM25_COUNT(
        "n25", "PM2.5 count", "#/cm³", 0, MetricGroup.PARTICLES, null,
        "Number of particles of 2.5 µm and larger in each cubic centimetre.",
    ),
    PM10_COUNT(
        "n10", "PM10 count", "#/cm³", 0, MetricGroup.PARTICLES, null,
        "Number of particles of 10 µm and larger in each cubic centimetre.",
    ),
    PARTICLE_SIZE(
        "psize", "Typical size", "µm", 1, MetricGroup.PARTICLES, null,
        "Typical diameter of the particles the sensor counted.",
    ),
    BATTERY(
        "battery", "Battery", "%", 0, MetricGroup.DEVICE, null,
        "Battery charge of the Atmotube.",
    ),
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

/** The metric that charts this pollutant. */
fun Pollutant.metric(): Metric = Metric.entries.first { it.pollutant == this }

/** The metric called [name], as carried in a notification's intent, or null when there is none. */
fun metricNamed(name: String?): Metric? = Metric.entries.firstOrNull { it.name == name }

/** Title of an alert notification: "CO₂ is poor". The level is part of a sentence, so it is not capitalized. */
fun alertTitle(pollutant: Pollutant, level: AirLevel): String =
    "${pollutant.metric().label} is ${levelLabel(level).lowercase()}"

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

/** Short word under a value: the band name for pollutants, a comfort word for climate. */
fun metricCaption(metric: Metric, value: Double?, cuts: Map<Pollutant, BandCuts>): String {
    if (value == null || !value.isFinite()) return "No reading"
    if (metric.pollutant != null) return levelLabel(metricLevel(metric, value, cuts))
    return when (metric) {
        Metric.HUMIDITY -> when {
            value < 30 -> "Dry"
            value > 60 -> "Humid"
            else -> "Comfortable"
        }
        Metric.TEMPERATURE -> when {
            value < 18 -> "Cool"
            value > 25 -> "Warm"
            else -> "Comfortable"
        }
        Metric.PRESSURE -> when {
            value < 1000 -> "Low"
            value > 1025 -> "High"
            else -> "Normal"
        }
        else -> ""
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
