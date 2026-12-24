package com.gztproject.airlibre.core

import java.util.Locale

/**
 * Consumer reading of a live Atmotube sample.
 *
 * PM2.5 and PM10 default to the EU European Air Quality Index hourly bands. PM1 uses that
 * PM2.5 scale. CO2 uses indoor bands in ppm. VOC and NOx use the Sensirion index.
 * Every cutoff is editable. The headline is the worst reading that has a value.
 */
enum class AirLevel {
    UNKNOWN,
    GOOD,
    FAIR,
    MODERATE,
    POOR,
    VERY_POOR,
    EXTREMELY_POOR,
}

data class MetricReadout(
    val label: String,
    val value: String,
    val unit: String,
    val level: AirLevel,
    val caption: String,
)

/**
 * [worst] is the pollutant that sets [level], the first of them when several share it. It is null
 * when no pollutant has a value, and when every one is Good, since none stands out then.
 */
data class AirSummary(
    val title: String,
    val detail: String,
    val level: AirLevel,
    val worst: Pollutant? = null,
)

data class ClimateReadout(
    val temperature: String,
    val humidity: String,
    val pressure: String,
    val note: String?,
)

data class PollutantSnapshot(
    val level: AirLevel,
    val valueText: String?,
    /** The reading, or null while the sensor is off, heating or missing. */
    val value: Double?,
)

const val BANDS_NOTE =
    "Bands are editable. Defaults: PM2.5 and PM10 use the EU EAQI hourly scale, PM1 uses the PM2.5 scale, CO2 uses indoor bands (800, 1,000, 1,500, 2,000, 5,000 ppm), and VOC and NOx use the Sensirion index. Temperature is °C and pressure is hPa."

private const val FLAG_CO2_ERROR = 1 shl 3
private const val FLAG_MOTION = 1 shl 12
private const val FLAG_PM_ENABLED = 1 shl 13
private const val FLAG_CHARGING = 1 shl 14
private const val FLAG_RECENTLY_CHARGED = 1 shl 15

private enum class Kind { MISSING, OFF, HEATING, VALUE }

private data class Interpreted(
    val kind: Kind,
    val level: AirLevel = AirLevel.UNKNOWN,
    val number: Double? = null,
)

fun levelLabel(level: AirLevel): Phrase = when (level) {
    AirLevel.UNKNOWN -> Phrase.LEVEL_UNKNOWN
    AirLevel.GOOD -> Phrase.LEVEL_GOOD
    AirLevel.FAIR -> Phrase.LEVEL_FAIR
    AirLevel.MODERATE -> Phrase.LEVEL_MODERATE
    AirLevel.POOR -> Phrase.LEVEL_POOR
    AirLevel.VERY_POOR -> Phrase.LEVEL_VERY_POOR
    AirLevel.EXTREMELY_POOR -> Phrase.LEVEL_EXTREMELY_POOR
}

fun co2Metric(
    ppm: Int,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    cuts: BandCuts = defaultCuts(Pollutant.CO2),
): MetricReadout = bandMetric("CO2", "ppm", interpretPollutant(Pollutant.CO2, ppm.toDouble(), cuts), phrases, locale, decimals = null)

fun pm25Metric(
    micrograms: Double,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    cuts: BandCuts = defaultCuts(Pollutant.PM25),
): MetricReadout = bandMetric("PM2.5", "µg/m³", interpretPollutant(Pollutant.PM25, micrograms, cuts), phrases, locale, decimals = 1)

fun pm10Metric(
    micrograms: Double,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    cuts: BandCuts = defaultCuts(Pollutant.PM10),
): MetricReadout = bandMetric("PM10", "µg/m³", interpretPollutant(Pollutant.PM10, micrograms, cuts), phrases, locale, decimals = 1)

fun pm1Metric(
    micrograms: Double,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    cuts: BandCuts = defaultCuts(Pollutant.PM1),
): MetricReadout = bandMetric("PM1", "µg/m³", interpretPollutant(Pollutant.PM1, micrograms, cuts), phrases, locale, decimals = 1)

fun vocMetric(
    index: Int,
    ppb: Int,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    cuts: BandCuts = defaultCuts(Pollutant.VOC),
): MetricReadout {
    val indexReading = interpretPollutant(Pollutant.VOC, index.toDouble(), cuts)
    val ppbText = optionalGrouped(ppb, locale)?.let { "$it ppb" }
    return when (indexReading.kind) {
        Kind.OFF -> MetricReadout("VOC", phrases.text(Phrase.VALUE_OFF), "", AirLevel.UNKNOWN, phrases.text(Phrase.CAPTION_SENSOR_OFF))
        Kind.HEATING -> MetricReadout("VOC", phrases.text(Phrase.VALUE_HEATING), "", AirLevel.UNKNOWN, phrases.text(Phrase.CAPTION_WARMING_UP))
        Kind.MISSING -> MetricReadout("VOC", "—", "", AirLevel.UNKNOWN, ppbText ?: phrases.text(Phrase.CAPTION_NO_READING))
        Kind.VALUE -> MetricReadout(
            label = "VOC",
            value = formatGrouped(indexReading.number!!.toInt(), locale),
            unit = "index",
            level = indexReading.level,
            caption = listOfNotNull(phrases.text(levelLabel(indexReading.level)), ppbText).joinToString(" · "),
        )
    }
}

fun noxMetric(
    index: Int,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    cuts: BandCuts = defaultCuts(Pollutant.NOX),
): MetricReadout = bandMetric("NOx", "index", interpretPollutant(Pollutant.NOX, index.toDouble(), cuts), phrases, locale, decimals = null)

fun pollutantValues(reading: AtmotubeReading?, pm: AtmotubePmReading?): Map<Pollutant, Double?> = mapOf(
    Pollutant.CO2 to reading?.co2Ppm?.toDouble(),
    Pollutant.PM1 to pm?.pm1,
    Pollutant.PM25 to pm?.pm25,
    Pollutant.PM10 to pm?.pm10,
    Pollutant.VOC to reading?.vocIndex?.toDouble(),
    Pollutant.NOX to reading?.noxIndex?.toDouble(),
)

fun pollutantSnapshots(
    reading: AtmotubeReading?,
    pm: AtmotubePmReading?,
    cuts: Map<Pollutant, BandCuts>,
    locale: Locale = Locale.getDefault(),
): Map<Pollutant, PollutantSnapshot> {
    val values = pollutantValues(reading, pm)
    return Pollutant.entries.associateWith { pollutant ->
        val raw = values[pollutant]
        val interpreted = if (raw == null) {
            Interpreted(Kind.MISSING)
        } else {
            interpretPollutant(pollutant, raw, cuts[pollutant] ?: defaultCuts(pollutant))
        }
        PollutantSnapshot(
            level = interpreted.level,
            valueText = interpreted.number?.let { formatPollutantNumber(pollutant, it, locale) },
            value = interpreted.number,
        )
    }
}

fun summarize(
    values: Map<Pollutant, Double?>,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    cuts: Map<Pollutant, BandCuts> = Pollutant.entries.associateWith { defaultCuts(it) },
): AirSummary {
    val interpreted = Pollutant.entries.associateWith { pollutant ->
        val raw = values[pollutant]
        if (raw == null) {
            Interpreted(Kind.MISSING)
        } else {
            interpretPollutant(pollutant, raw, cuts[pollutant] ?: defaultCuts(pollutant))
        }
    }
    val valued = Pollutant.entries.mapNotNull { pollutant ->
        val reading = interpreted.getValue(pollutant)
        if (reading.kind == Kind.VALUE) pollutant to reading else null
    }
    if (valued.isEmpty()) {
        val warming = interpreted.values.any { it.kind == Kind.HEATING }
        val off = interpreted.values.any { it.kind == Kind.OFF }
        return AirSummary(
            title = phrases.text(if (warming) Phrase.SUMMARY_WARMING_TITLE else Phrase.SUMMARY_WAITING_TITLE),
            detail = phrases.text(
                when {
                    warming -> Phrase.SUMMARY_WARMING_DETAIL
                    off -> Phrase.SUMMARY_OFF_DETAIL
                    else -> Phrase.SUMMARY_WAITING_DETAIL
                },
            ),
            level = AirLevel.UNKNOWN,
        )
    }

    val worstRank = valued.maxOf { levelRank(it.second.level) }
    val worst = valued.filter { levelRank(it.second.level) == worstRank }
    val level = worst.first().second.level
    val detail = when {
        level == AirLevel.GOOD && worst.size == valued.size -> phrases.text(Phrase.SUMMARY_ALL_GOOD)
        worst.size == 1 -> {
            val (pollutant, reading) = worst.single()
            phrases.text(Phrase.SUMMARY_ONE, pollutant.label, formatPollutantNumber(pollutant, reading.number!!, locale), pollutant.unit)
        }
        // Symbols, numbers and units only, so the same in every language.
        else -> worst.joinToString(" · ") { (pollutant, reading) ->
            "${pollutant.label} ${formatPollutantNumber(pollutant, reading.number!!, locale)} ${pollutant.unit}"
        } + "."
    }
    return AirSummary(phrases.text(levelLabel(level)), detail, level, worst = worst.first().first.takeIf { level != AirLevel.GOOD })
}

fun climateReadout(
    temperature: Double?,
    humidity: Int,
    pressure: Double,
    flags: Int,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
): ClimateReadout {
    val charging = flags and FLAG_CHARGING != 0
    val recentlyCharged = flags and FLAG_RECENTLY_CHARGED != 0
    return ClimateReadout(
        temperature = formatMeasurement(temperature, phrases) { formatFixed(it, 2, locale) + "°C" },
        humidity = formatMeasurement(humidity.takeIf { it != AtmotubeReading.NO_HUMIDITY }?.toDouble(), phrases) { formatFixed(it, 0, locale) + "%" },
        pressure = formatMeasurement(pressure.takeIf { it != AtmotubeReading.NO_PRESSURE }, phrases) { formatFixed(it, 1, locale) },
        note = when {
            charging -> phrases.text(Phrase.CLIMATE_NOTE_CHARGING)
            recentlyCharged -> phrases.text(Phrase.CLIMATE_NOTE_RECENTLY_CHARGED)
            else -> null
        },
    )
}

fun statusLabels(flags: Int): List<Phrase> = buildList {
    if (flags and FLAG_CHARGING != 0) add(Phrase.STATUS_CHARGING)
    if (flags and FLAG_RECENTLY_CHARGED != 0) add(Phrase.STATUS_RECENTLY_CHARGED)
    if (flags and FLAG_MOTION != 0) add(Phrase.STATUS_MOTION)
    if (flags and FLAG_PM_ENABLED != 0) add(Phrase.STATUS_PM_ENABLED)
}

fun errorLabels(flags: Int): List<Phrase> {
    val errors = listOf(
        0 to Phrase.ERROR_PM_SENSOR,
        1 to Phrase.ERROR_CLOCK,
        3 to Phrase.ERROR_CO2,
        4 to Phrase.ERROR_VOC_NOX,
        5 to Phrase.ERROR_PRESSURE,
        6 to Phrase.ERROR_ACCELEROMETER,
        7 to Phrase.ERROR_CHARGER,
        8 to Phrase.ERROR_FLASH,
        9 to Phrase.ERROR_GPS,
        10 to Phrase.ERROR_EXTERNAL_MODULE,
    )
    return errors.mapNotNull { (bit, label) ->
        if (flags and (1 shl bit) != 0) label else null
    }
}

fun batteryLabel(level: Int, flags: Int, phrases: Phrasebook): String? {
    if (level !in 0..100) return null
    return if (flags and FLAG_CHARGING != 0) "$level% · ${phrases.text(Phrase.STATUS_CHARGING)}" else "$level%"
}

fun formatCo2(ppm: Int?, phrases: Phrasebook, locale: Locale = Locale.getDefault()): String {
    if (ppm == null) return "—"
    val reading = interpretPollutant(Pollutant.CO2, ppm.toDouble(), defaultCuts(Pollutant.CO2))
    return when (reading.kind) {
        Kind.VALUE -> formatGrouped(reading.number!!.toInt(), locale)
        Kind.OFF -> phrases.text(Phrase.VALUE_OFF)
        Kind.HEATING -> phrases.text(Phrase.VALUE_HEATING)
        Kind.MISSING -> "—"
    }
}

/** A real PM mass reading. Off, heating, and non-finite sentinels are skipped. */
fun usablePm(value: Double): Double? {
    if (!value.isFinite()) return null
    if (value in AtmotubeReading.offValues || value in AtmotubeReading.heatingValues) return null
    return value
}

/** Current PM stays on the card. The hour is a footnote once it has been collected. */
fun pmCardFootnote(
    current: Double,
    hourlyAverage: Double?,
    phrases: Phrasebook,
    locale: Locale = Locale.getDefault(),
    held: Boolean = false,
    canMeasure: Boolean = false,
): String? {
    if (usablePm(current) == null) return if (canMeasure) phrases.text(Phrase.PM_TAP_TO_MEASURE) else null
    val hour = hourlyAverage?.let { " · " + phrases.text(Phrase.PM_THIS_HOUR_AFTER, formatPm(it, phrases, locale)) }.orEmpty()
    return when {
        held && canMeasure -> phrases.text(Phrase.PM_LAST_READ_TAP) + hour
        held -> phrases.text(Phrase.PM_LAST_READ) + hour
        hourlyAverage != null -> phrases.text(Phrase.PM_THIS_HOUR, formatPm(hourlyAverage, phrases, locale))
        else -> phrases.text(Phrase.PM_LIVE)
    }
}

fun formatPm(micrograms: Double?, phrases: Phrasebook, locale: Locale = Locale.getDefault()): String {
    if (micrograms == null) return "—"
    val reading = interpretPollutant(Pollutant.PM25, micrograms, defaultCuts(Pollutant.PM25))
    return when (reading.kind) {
        Kind.VALUE -> formatFixed(reading.number!!, 1, locale)
        Kind.OFF -> phrases.text(Phrase.VALUE_OFF)
        Kind.HEATING -> phrases.text(Phrase.VALUE_HEATING)
        Kind.MISSING -> "—"
    }
}

fun formatTemperature(celsius: Double?, phrases: Phrasebook, locale: Locale = Locale.getDefault()): String =
    formatMeasurement(celsius, phrases) { formatFixed(it, 1, locale) + "°C" }

fun gpsHasFix(reading: AtmotubeGpsReading): Boolean =
    reading.satellitesFixed > 0 && (reading.latitude != 0.0 || reading.longitude != 0.0)

fun downsample(values: List<Float>, maxPoints: Int = 160): List<Float> {
    if (values.size <= maxPoints || maxPoints <= 0) return values
    val bucket = values.size.toFloat() / maxPoints
    return List(maxPoints) { index ->
        val start = (index * bucket).toInt()
        val end = (((index + 1) * bucket).toInt()).coerceAtMost(values.size).coerceAtLeast(start + 1)
        values.subList(start, end).average().toFloat()
    }
}

fun isCo2Error(flags: Int): Boolean = flags and FLAG_CO2_ERROR != 0

private fun bandMetric(
    label: String,
    unit: String,
    reading: Interpreted,
    phrases: Phrasebook,
    locale: Locale,
    decimals: Int?,
): MetricReadout = when (reading.kind) {
    Kind.OFF -> MetricReadout(label, phrases.text(Phrase.VALUE_OFF), "", AirLevel.UNKNOWN, phrases.text(Phrase.CAPTION_SENSOR_OFF))
    Kind.HEATING -> MetricReadout(label, phrases.text(Phrase.VALUE_HEATING), "", AirLevel.UNKNOWN, phrases.text(Phrase.CAPTION_WARMING_UP))
    Kind.MISSING -> MetricReadout(label, "—", "", AirLevel.UNKNOWN, phrases.text(Phrase.CAPTION_NO_READING))
    Kind.VALUE -> MetricReadout(
        label = label,
        value = formatShown(reading.number!!, decimals, locale),
        unit = unit,
        level = reading.level,
        caption = phrases.text(levelLabel(reading.level)),
    )
}

private fun interpretPollutant(pollutant: Pollutant, value: Double, cuts: BandCuts): Interpreted {
    sentinel(value)?.let { return it }
    if (pollutant == Pollutant.CO2 || pollutant == Pollutant.VOC || pollutant == Pollutant.NOX) {
        if (value <= 0.0) return Interpreted(Kind.MISSING)
    }
    return Interpreted(Kind.VALUE, cuts.levelFor(value), value)
}

private fun formatPollutantNumber(pollutant: Pollutant, number: Double, locale: Locale): String =
    when (pollutant) {
        Pollutant.PM1, Pollutant.PM25, Pollutant.PM10 -> formatFixed(number, 1, locale)
        Pollutant.CO2, Pollutant.VOC, Pollutant.NOX -> formatGrouped(number.toInt(), locale)
    }

private fun formatShown(number: Double, decimals: Int?, locale: Locale): String =
    if (decimals == null) formatGrouped(number.toInt(), locale) else formatFixed(number, decimals, locale)

private fun sentinel(value: Double): Interpreted? = when {
    value in AtmotubeReading.offValues -> Interpreted(Kind.OFF)
    value in AtmotubeReading.heatingValues -> Interpreted(Kind.HEATING)
    else -> null
}

private fun optionalGrouped(value: Int, locale: Locale): String? {
    val reading = sentinel(value.toDouble())
    if (reading != null || value < 0) return null
    return formatGrouped(value, locale)
}

private fun formatMeasurement(
    value: Double?,
    phrases: Phrasebook,
    render: (Double) -> String,
): String {
    if (value == null || value in AtmotubeReading.offValues) return "—"
    if (value in AtmotubeReading.heatingValues) return phrases.text(Phrase.VALUE_HEATING)
    return render(value)
}

private fun formatGrouped(value: Int, locale: Locale): String =
    java.text.NumberFormat.getIntegerInstance(locale).format(value)

private fun formatFixed(value: Double, decimals: Int, locale: Locale): String =
    String.format(locale, "%.${decimals}f", value)
