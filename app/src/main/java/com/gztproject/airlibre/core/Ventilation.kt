package com.gztproject.airlibre.core

import kotlin.math.exp
import kotlin.math.ln

/**
 * Air change rate of a room from the way CO2 falls once its sources are gone.
 *
 * This is the tracer-gas decay method (ASTM E741), with the CO2 people breathed out as the
 * tracer: in a well-mixed room with no one in it, the excess over outdoor air decays as
 * `C(t) - C_out = (C_0 - C_out) * exp(-n t)`, where `n` is the air change rate per hour (ACH).
 * A straight-line fit of `ln(C - C_out)` against time gives `-n` as its slope.
 *
 * It holds while the device stays in one room. If people are still in the room they keep
 * adding CO2, so the result is then a lower bound for the real air change rate.
 */
object Ventilation {
    /** Outdoor CO2 the decay heads towards. */
    const val OUTDOOR_PPM = 420.0

    /** A decay must last at least this long and fall by this much to be fitted. */
    const val MIN_DURATION_MS = 10L * 60L * 1000L
    const val MIN_DROP_PPM = 100.0

    /** It must start at least this far above outdoor air. */
    const val MIN_START_EXCESS_PPM = 150.0

    /** Points closer than this to outdoor air are left out: the logarithm amplifies their noise. */
    const val MIN_FIT_EXCESS_PPM = 40.0

    /** A rise of more than this above the lowest point so far ends the decay. */
    const val RISE_TOLERANCE_PPM = 15.0

    /** A gap longer than this ends the decay. */
    const val MAX_GAP_MS = 4L * 60L * 1000L

    const val MIN_POINTS = 8
    const val MIN_R2 = 0.9

    /** Faster than this is not a room airing out: the device was carried somewhere else. */
    const val MAX_PLAUSIBLE_ACH = 20.0

    /** The level a room is aired down to. */
    const val FRESH_PPM = 800.0
}

enum class VentilationRating(val label: Phrase) {
    VERY_LOW(Phrase.VENTILATION_VERY_LOW),
    LOW(Phrase.VENTILATION_LOW),
    ADEQUATE(Phrase.VENTILATION_ADEQUATE),
    GOOD(Phrase.VENTILATION_GOOD),
    HIGH(Phrase.VENTILATION_HIGH),
}

/** Rough classes of air change rate for lived-in rooms. */
fun ventilationRating(ach: Double): VentilationRating = when {
    ach < 0.3 -> VentilationRating.VERY_LOW
    ach < 0.7 -> VentilationRating.LOW
    ach < 1.5 -> VentilationRating.ADEQUATE
    ach < 4.0 -> VentilationRating.GOOD
    else -> VentilationRating.HIGH
}

data class DecayEvent(
    val start: Long,
    val end: Long,
    val startPpm: Double,
    val endPpm: Double,
    /** Air changes per hour. */
    val ach: Double,
    /** Goodness of the exponential fit, 0..1. */
    val r2: Double,
) {
    val rating: VentilationRating get() = ventilationRating(ach)

    /** Time for the excess CO2 to halve, in minutes. */
    val halfLifeMinutes: Double get() = ln(2.0) / ach * 60.0
}

/** Minutes until [fromPpm] falls to [toPpm] at [ach], or null when it is already there. */
fun minutesToReach(fromPpm: Double, toPpm: Double, ach: Double, outdoorPpm: Double = Ventilation.OUTDOOR_PPM): Double? {
    val from = fromPpm - outdoorPpm
    val to = toPpm - outdoorPpm
    if (ach <= 0.0 || from <= to || to <= 0.0) return null
    return ln(from / to) / ach * 60.0
}

/** CO2 after [minutes] of decay at [ach]. */
fun co2After(fromPpm: Double, minutes: Double, ach: Double, outdoorPpm: Double = Ventilation.OUTDOOR_PPM): Double =
    outdoorPpm + (fromPpm - outdoorPpm) * exp(-ach * minutes / 60.0)

/**
 * Finds the stretches in [samples] where CO2 fell steadily and fits each one.
 *
 * [samples] are in time order, ideally one per minute. Results are oldest first. A decay that
 * is still going on at the end of the data is included once it is long enough.
 */
fun findDecays(samples: List<Co2Sample>, outdoorPpm: Double = Ventilation.OUTDOOR_PPM): List<DecayEvent> {
    val events = mutableListOf<DecayEvent>()
    var runStart = 0
    var runMinIndex = 0

    // A run is fitted from its highest point to its lowest: what comes before the peak was
    // still rising, and what comes after the minimum is rising again.
    fun close() {
        var peak = runStart
        for (i in runStart..runMinIndex) if (samples[i].ppm >= samples[peak].ppm) peak = i
        if (runMinIndex > peak) fitDecay(samples, peak, runMinIndex, outdoorPpm)?.let(events::add)
    }

    for (i in samples.indices) {
        if (i == 0) continue
        val ppm = samples[i].ppm
        val gap = samples[i].at - samples[i - 1].at > Ventilation.MAX_GAP_MS
        val rising = ppm > samples[runMinIndex].ppm + Ventilation.RISE_TOLERANCE_PPM
        if (gap || rising) {
            close()
            runStart = i
            runMinIndex = i
        } else if (ppm < samples[runMinIndex].ppm) {
            runMinIndex = i
        }
    }
    if (samples.isNotEmpty()) close()
    return events
}

/** Least-squares fit of `ln(C - outdoor)` over `first..last`, or null when it is not a decay. */
private fun fitDecay(samples: List<Co2Sample>, first: Int, last: Int, outdoorPpm: Double): DecayEvent? {
    val start = samples[first]
    val end = samples[last]
    if (end.at - start.at < Ventilation.MIN_DURATION_MS) return null
    if (start.ppm - end.ppm < Ventilation.MIN_DROP_PPM) return null
    if (start.ppm - outdoorPpm < Ventilation.MIN_START_EXCESS_PPM) return null

    val xs = ArrayList<Double>()
    val ys = ArrayList<Double>()
    for (i in first..last) {
        val excess = samples[i].ppm - outdoorPpm
        if (excess < Ventilation.MIN_FIT_EXCESS_PPM) continue
        xs.add((samples[i].at - start.at) / 3_600_000.0)
        ys.add(ln(excess))
    }
    if (xs.size < Ventilation.MIN_POINTS) return null
    val n = xs.size
    val meanX = xs.sum() / n
    val meanY = ys.sum() / n
    var sxx = 0.0
    var sxy = 0.0
    var syy = 0.0
    for (i in 0 until n) {
        val dx = xs[i] - meanX
        val dy = ys[i] - meanY
        sxx += dx * dx
        sxy += dx * dy
        syy += dy * dy
    }
    if (sxx <= 0.0 || syy <= 0.0) return null
    val slope = sxy / sxx
    val r2 = (sxy * sxy) / (sxx * syy)
    val ach = -slope
    if (ach <= 0.0 || ach > Ventilation.MAX_PLAUSIBLE_ACH || r2 < Ventilation.MIN_R2) return null
    return DecayEvent(start.at, end.at, start.ppm.toDouble(), end.ppm.toDouble(), ach, r2)
}
