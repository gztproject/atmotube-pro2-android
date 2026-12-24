package com.gztproject.airlibre.core

private const val FLAG_CHARGING = 1 shl 14
private const val FLAG_RECENTLY_CHARGED = 1 shl 15

/** What the dashboard shows: the latest packets, with PM held between interval reads. */
data class LiveSnapshot(
    val reading: AtmotubeReading? = null,
    /** PM shown on screen: the live packet, or the average of the last burst when [pmHeld]. */
    val pm: AtmotubePmReading? = null,
    val pmHeld: Boolean = false,
    val gps: AtmotubeGpsReading? = null,
    /** Wall-clock time of the newest packet, or 0 when nothing arrived yet. */
    val updatedAt: Long = 0L,
) {
    val flags: Int get() = reading?.errorFlags ?: 0
    val charging: Boolean get() = flags and FLAG_CHARGING != 0
    val climateUnreliable: Boolean get() = chargingSkewsClimate(flags)
    val hasData: Boolean get() = reading != null || pm != null

    fun values(): Map<Metric, Double?> = readingValues(reading, keepClimateWhileCharging = true) + pmValues(pm)
}

/** A connection reports at least once a minute; longer silence means the reading is no longer current. */
const val CONNECTED_QUIET_MS = 3L * 60L * 1000L

/** In listen-only mode, how long without a broadcast before the reading is no longer current. */
const val LISTEN_QUIET_MS = 10L * 60L * 1000L

/**
 * Whether the reading taken at [updatedAt] still stands for the air right now: the phone is
 * connected or listening, and the reading is recent. Anything else is shown as a past value, on
 * the screens and on the widget.
 */
fun readingIsCurrent(connected: Boolean, listening: Boolean, updatedAt: Long, now: Long): Boolean {
    if (updatedAt <= 0L) return false
    val age = now - updatedAt
    return when {
        connected -> age <= CONNECTED_QUIET_MS
        listening -> age <= LISTEN_QUIET_MS
        else -> false
    }
}

/** Temperature and humidity read high while the device charges and for a while after. */
fun chargingSkewsClimate(flags: Int): Boolean = flags and (FLAG_CHARGING or FLAG_RECENTLY_CHARGED) != 0

/** Usable numbers from a data packet. Off, heating and "not ready" sentinels become null. */
fun readingValues(reading: AtmotubeReading?, keepClimateWhileCharging: Boolean): Map<Metric, Double?> {
    if (reading == null) {
        return mapOf(
            Metric.CO2 to null, Metric.VOC to null, Metric.TVOC to null, Metric.NOX to null,
            Metric.TEMPERATURE to null, Metric.HUMIDITY to null, Metric.PRESSURE to null, Metric.BATTERY to null,
        )
    }
    val climateOk = keepClimateWhileCharging || !chargingSkewsClimate(reading.errorFlags)
    return mapOf(
        Metric.CO2 to usableIndex(reading.co2Ppm),
        Metric.VOC to usableIndex(reading.vocIndex),
        Metric.TVOC to usableCount(reading.vocPpb)?.toDouble(),
        Metric.NOX to usableIndex(reading.noxIndex),
        Metric.TEMPERATURE to reading.temperature
            ?.takeIf { climateOk && it in -40.0..85.0 },
        Metric.HUMIDITY to reading.humidity.toDouble().takeIf { climateOk && it in 0.0..100.0 },
        Metric.PRESSURE to reading.pressure.takeIf { it in 300.0..1200.0 },
        Metric.BATTERY to reading.batteryLevel.toDouble().takeIf { it in 0.0..100.0 },
    )
}

/** Usable numbers from a PM packet. */
fun pmValues(pm: AtmotubePmReading?): Map<Metric, Double?> = mapOf(
    Metric.PM1 to pm?.pm1?.let { usablePm(it) },
    Metric.PM25 to pm?.pm25?.let { usablePm(it) },
    Metric.PM10 to pm?.pm10?.let { usablePm(it) },
    Metric.PM05_COUNT to pm?.pm05Particles?.let { usableCount(it) }?.toDouble(),
    Metric.PM1_COUNT to pm?.pm1Particles?.let { usableCount(it) }?.toDouble(),
    Metric.PM25_COUNT to pm?.pm25Particles?.let { usableCount(it) }?.toDouble(),
    Metric.PM10_COUNT to pm?.pm10Particles?.let { usableCount(it) }?.toDouble(),
    Metric.PARTICLE_SIZE to pm?.typicalParticleSize?.let { usablePm(it) }?.takeIf { it < 100.0 },
)

/** Sensor state of a pollutant for display: a value, or why there is none. */
enum class SensorState { VALUE, OFF, HEATING, MISSING }

fun sensorState(metric: Metric, snapshot: LiveSnapshot): SensorState {
    val values = snapshot.values()
    if (values[metric] != null) return SensorState.VALUE
    val raw: Double? = when (metric) {
        Metric.CO2 -> snapshot.reading?.co2Ppm?.toDouble()
        Metric.VOC, Metric.TVOC -> snapshot.reading?.vocIndex?.toDouble()
        Metric.NOX -> snapshot.reading?.noxIndex?.toDouble()
        Metric.PM1 -> snapshot.pm?.pm1
        Metric.PM25 -> snapshot.pm?.pm25
        Metric.PM10 -> snapshot.pm?.pm10
        else -> null
    }
    return when {
        raw == null -> SensorState.MISSING
        raw in AtmotubeReading.heatingValues -> SensorState.HEATING
        raw in AtmotubeReading.offValues -> SensorState.OFF
        else -> SensorState.MISSING
    }
}

private fun usableIndex(value: Int): Double? =
    if (value <= 0 || value == 0xFFFF || value == 0xFFFE || value == 0x7FFF || value == 0x7FFE) null else value.toDouble()

private fun usableCount(value: Int): Int? =
    if (value < 0 || value == 0xFFFF || value == 0xFFFE || value == 0x7FFF || value == 0x7FFE) null else value

/** PM averaged over the last hour, shown next to the live value once the hour is mostly covered. */
data class HourlyPm(
    val pm1: Double?,
    val pm25: Double?,
    val pm10: Double?,
)
