package com.gztproject.atmotube.core

import java.util.Calendar
import java.util.TimeZone

/**
 * Personal exposure, the way exposure studies report it for a carried monitor.
 *
 * Particles: the time-weighted mean concentration, compared with the WHO 2021 air quality
 * guidelines, which are themselves averages over time (24 hours and a year). The inhaled dose
 * is concentration x breathing rate x time, with adult breathing rates rounded from the US EPA
 * Exposure Factors Handbook (2011, chapter 6): about 0.5 m3/h at rest or seated, and about
 * 1.5 m3/h while walking. The device's motion flag picks between the two, so the dose is an
 * estimate, not a measurement.
 *
 * CO2 is not a pollutant at indoor levels, so it is not summed. What counts is time spent in
 * poorly ventilated air: above 1000 ppm (hygienically elevated) and above 2000 ppm
 * (unacceptable), the guide values of the German Environment Agency (UBA, 2008).
 *
 * The VOC and NOx indexes are relative to the sensor's own recent baseline and have no unit,
 * so no cumulative figure is computed for them.
 */
object ExposureGuides {
    const val WHO_PM25_24H = 15.0
    const val WHO_PM25_ANNUAL = 5.0
    const val WHO_PM10_24H = 45.0
    const val WHO_PM10_ANNUAL = 15.0
    const val CO2_ELEVATED_PPM = 1000.0
    const val CO2_HIGH_PPM = 2000.0
    const val BREATHING_REST_M3_H = 0.5
    const val BREATHING_MOVING_M3_H = 1.5

    /** Buckets for exposure sums. PM in interval mode is read at most every 15 minutes. */
    const val BUCKET_MS = 15L * 60L * 1000L

    /** A day needs this much data before it is compared with the 24-hour guideline. */
    const val DAY_MIN_COVERED_MS = 6L * 60L * 60L * 1000L

    /** What a full day at the WHO 24-hour PM2.5 level adds up to at resting breathing, in µg. */
    val PM25_DAY_REFERENCE_DOSE_UG: Double get() = WHO_PM25_24H * BREATHING_REST_M3_H * 24.0
}

/** Mean values of one time bucket. [moving] is the share of samples with the motion flag, 0..1. */
data class ExposureBucket(
    val start: Long,
    val pm25: Double?,
    val pm10: Double?,
    val co2: Double?,
    val moving: Double?,
)

data class PmExposure(
    /** Time-weighted mean over the covered time, µg/m³. */
    val mean: Double,
    /** Highest bucket mean, µg/m³. */
    val peak: Double,
    val coveredMs: Long,
    /** Estimated inhaled mass over the covered time, µg. */
    val doseUg: Double,
)

data class Co2Exposure(
    val mean: Double,
    val peak: Double,
    val coveredMs: Long,
    val elevatedMs: Long,
    val highMs: Long,
)

data class ExposureSummary(
    val windowMs: Long,
    val pm25: PmExposure?,
    val pm10: PmExposure?,
    val co2: Co2Exposure?,
)

/** Breathing rate for a bucket, from the share of time the device was moving. */
fun breathingRate(moving: Double?): Double {
    val share = (moving ?: 0.0).coerceIn(0.0, 1.0)
    return ExposureGuides.BREATHING_REST_M3_H +
        share * (ExposureGuides.BREATHING_MOVING_M3_H - ExposureGuides.BREATHING_REST_M3_H)
}

private fun pmExposure(buckets: List<ExposureBucket>, bucketMs: Long, value: (ExposureBucket) -> Double?): PmExposure? {
    var sum = 0.0
    var peak = 0.0
    var dose = 0.0
    var count = 0
    val hours = bucketMs / 3_600_000.0
    for (bucket in buckets) {
        val v = value(bucket) ?: continue
        sum += v
        if (v > peak) peak = v
        dose += v * breathingRate(bucket.moving) * hours
        count++
    }
    if (count == 0) return null
    return PmExposure(sum / count, peak, count * bucketMs, dose)
}

/** Exposure over [buckets], which hold one entry per bucket that has any data. */
fun summarizeExposure(buckets: List<ExposureBucket>, bucketMs: Long, windowMs: Long): ExposureSummary {
    var co2Sum = 0.0
    var co2Peak = 0.0
    var co2Count = 0
    var elevated = 0
    var high = 0
    for (bucket in buckets) {
        val c = bucket.co2 ?: continue
        co2Sum += c
        if (c > co2Peak) co2Peak = c
        co2Count++
        if (c >= ExposureGuides.CO2_ELEVATED_PPM) elevated++
        if (c >= ExposureGuides.CO2_HIGH_PPM) high++
    }
    val co2 = if (co2Count == 0) {
        null
    } else {
        Co2Exposure(co2Sum / co2Count, co2Peak, co2Count * bucketMs, elevated * bucketMs, high * bucketMs)
    }
    return ExposureSummary(
        windowMs = windowMs,
        pm25 = pmExposure(buckets, bucketMs) { it.pm25 },
        pm10 = pmExposure(buckets, bucketMs) { it.pm10 },
        co2 = co2,
    )
}

data class DayExposure(
    /** Local midnight that starts the day. */
    val dayStart: Long,
    val pm25Mean: Double?,
    val pm25CoveredMs: Long,
    val co2ElevatedMs: Long,
) {
    /** Enough data to stand for the day. */
    val pm25Reliable: Boolean get() = pm25CoveredMs >= ExposureGuides.DAY_MIN_COVERED_MS
    val pm25OverGuideline: Boolean
        get() = pm25Reliable && pm25Mean != null && pm25Mean > ExposureGuides.WHO_PM25_24H
}

/** Start of the local day that contains [time]. */
fun startOfDay(time: Long, zone: TimeZone): Long = Calendar.getInstance(zone).run {
    timeInMillis = time
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    timeInMillis
}

/**
 * One entry per local day for the last [days] days up to [now], oldest first. Days with no
 * data are included with a null mean, so a chart keeps its time axis.
 */
fun dailyExposure(
    buckets: List<ExposureBucket>,
    bucketMs: Long,
    now: Long,
    days: Int,
    zone: TimeZone,
): List<DayExposure> {
    val calendar = Calendar.getInstance(zone)
    calendar.timeInMillis = startOfDay(now, zone)
    calendar.add(Calendar.DAY_OF_YEAR, -(days - 1))
    val starts = LongArray(days + 1)
    for (i in 0..days) {
        starts[i] = calendar.timeInMillis
        calendar.add(Calendar.DAY_OF_YEAR, 1) // calendar arithmetic keeps daylight-saving days right
    }
    val sums = DoubleArray(days)
    val counts = IntArray(days)
    val elevated = IntArray(days)
    for (bucket in buckets) {
        if (bucket.start < starts[0] || bucket.start >= starts[days]) continue
        var day = starts.indexOfLast { it <= bucket.start }
        if (day >= days) day = days - 1
        bucket.pm25?.let {
            sums[day] += it
            counts[day]++
        }
        if ((bucket.co2 ?: 0.0) >= ExposureGuides.CO2_ELEVATED_PPM) elevated[day]++
    }
    return List(days) { i ->
        DayExposure(
            dayStart = starts[i],
            pm25Mean = if (counts[i] > 0) sums[i] / counts[i] else null,
            pm25CoveredMs = counts[i] * bucketMs,
            co2ElevatedMs = elevated[i] * bucketMs,
        )
    }
}
