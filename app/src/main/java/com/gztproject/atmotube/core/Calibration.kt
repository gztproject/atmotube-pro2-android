package com.gztproject.atmotube.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Sensor calibration from the PRO 2 shell, as Atmotube's own setup tools use it.
 *
 * `calibration_co2 <ppm>` runs a forced recalibration of the CO2 sensor: the device takes the
 * air it is in right now as `<ppm>`. It answers `ok`, or `err` for a value it rejects.
 * `calibration` answers the stored offsets as `<temperature °C> <humidity %>`, and
 * `calibration <t> <h>` stores new ones (temperature −5…5 °C, humidity −10…10 %, whole numbers).
 */
object Calibration {
    /** Fresh outdoor air. The global background is a little above 420 ppm and rising. */
    const val CO2_OUTDOOR_PPM = 420
    const val CO2_MIN_PPM = 400
    const val CO2_MAX_PPM = 2_000

    const val TEMPERATURE_OFFSET_MAX = 5.0
    const val HUMIDITY_OFFSET_MAX = 10

    /** How long the reading must have been steady before calibrating. */
    const val STEADY_WINDOW_MS = 5 * 60_000L
    /** Largest spread, max − min, allowed across the window. */
    const val STEADY_SPREAD_PPM = 30
    /** Gaps longer than this restart the window: the device was off, out of range or heating. */
    const val MAX_SAMPLE_GAP_MS = 90_000L
    /** Outdoor air far from the reference looks like indoor air or a nearby source. */
    const val OUTDOOR_WARN_DELTA_PPM = 150
}

fun co2CalibrationArgs(ppm: Int): Array<String> =
    arrayOf(ppm.coerceIn(Calibration.CO2_MIN_PPM, Calibration.CO2_MAX_PPM).toString())

/**
 * True when the shell answered a setter with `ok`. Some replies come with the command echoed in
 * front or a stray character behind, so the last word is what counts.
 */
fun isShellOk(output: String): Boolean =
    output.split(Regex("[^A-Za-z0-9]+")).lastOrNull { it.isNotEmpty() }.equals("ok", ignoreCase = true)

data class ClimateOffsets(
    /** Added to the measured temperature, °C. */
    val temperature: Double,
    /** Added to the measured relative humidity, percentage points. */
    val humidity: Int,
)

fun parseClimateOffsets(raw: String): ClimateOffsets? {
    // The last two numbers, so a reply with the command echoed in front still reads.
    val parts = raw.trim().split(Regex("\\s+")).filter { it.toDoubleOrNull() != null }.takeLast(2)
    if (parts.size != 2) return null
    val t = parts[0].toDoubleOrNull() ?: return null
    val h = parts[1].toIntOrNull() ?: parts[1].toDoubleOrNull()?.roundToInt() ?: return null
    if (abs(t) > Calibration.TEMPERATURE_OFFSET_MAX || abs(h) > Calibration.HUMIDITY_OFFSET_MAX) return null
    return ClimateOffsets(t, h)
}

/** Arguments for `calibration <t> <h>`, clamped to what the device accepts. */
fun climateOffsetArgs(offsets: ClimateOffsets): Array<String> {
    val t = offsets.temperature.coerceIn(-Calibration.TEMPERATURE_OFFSET_MAX, Calibration.TEMPERATURE_OFFSET_MAX)
    val h = offsets.humidity.coerceIn(-Calibration.HUMIDITY_OFFSET_MAX, Calibration.HUMIDITY_OFFSET_MAX)
    return arrayOf(String.format(Locale.ROOT, "%.1f", t), h.toString())
}

/**
 * The offset that makes the device agree with a reference: what it should read minus what it
 * reads now, added to the offset already stored.
 */
fun offsetFromReference(current: Double, measured: Double, reference: Double): Double = current + (reference - measured)

/** One CO2 reading, for the steadiness check. */
data class Co2Sample(val at: Long, val ppm: Int)

sealed interface Co2Readiness {
    /** No usable reading: the sensor is off, heating, or nothing arrived yet. */
    data object NoReading : Co2Readiness

    /** The device is charging or just was; it runs warm and CO2 compensation is off. */
    data object Charging : Co2Readiness

    /** Steady so far; [remainingMs] more of it is needed. */
    data class Settling(val remainingMs: Long, val mean: Int, val spread: Int) : Co2Readiness

    /** The reading moves too much to calibrate. */
    data class Unsteady(val spread: Int, val mean: Int) : Co2Readiness

    /** Steady for the whole window. [farFromReference] means it does not look like clean air. */
    data class Ready(val mean: Int, val spread: Int, val farFromReference: Boolean) : Co2Readiness
}

/**
 * Whether the CO2 reading has settled enough to calibrate against [referencePpm].
 *
 * Only samples after the last gap longer than [Calibration.MAX_SAMPLE_GAP_MS] count, so the
 * window restarts when the link or the sensor drops out.
 */
fun co2Readiness(samples: List<Co2Sample>, now: Long, charging: Boolean, referencePpm: Int): Co2Readiness {
    if (charging) return Co2Readiness.Charging
    val recent = samples.filter { it.at <= now && now - it.at <= Calibration.STEADY_WINDOW_MS + Calibration.MAX_SAMPLE_GAP_MS }
        .sortedBy { it.at }
    if (recent.isEmpty() || now - recent.last().at > Calibration.MAX_SAMPLE_GAP_MS) return Co2Readiness.NoReading

    var start = 0
    for (i in 1 until recent.size) {
        if (recent[i].at - recent[i - 1].at > Calibration.MAX_SAMPLE_GAP_MS) start = i
    }
    val run = recent.subList(start, recent.size)
    val window = run.filter { now - it.at <= Calibration.STEADY_WINDOW_MS }.ifEmpty { listOf(run.last()) }
    val mean = window.map { it.ppm }.average().roundToInt()
    val spread = window.maxOf { it.ppm } - window.minOf { it.ppm }
    if (spread > Calibration.STEADY_SPREAD_PPM) return Co2Readiness.Unsteady(spread, mean)

    val covered = now - run.first().at
    if (covered < Calibration.STEADY_WINDOW_MS) {
        return Co2Readiness.Settling(Calibration.STEADY_WINDOW_MS - covered, mean, spread)
    }
    return Co2Readiness.Ready(mean, spread, abs(mean - referencePpm) > Calibration.OUTDOOR_WARN_DELTA_PPM)
}
