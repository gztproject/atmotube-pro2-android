package com.gztproject.airlibre.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ExposureTest {
    private val bucket = ExposureGuides.BUCKET_MS
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val utc = TimeZone.getTimeZone("UTC")

    private fun buckets(count: Int, start: Long = 0L, make: (Int) -> ExposureBucket.() -> ExposureBucket = { { this } }) =
        List(count) { i -> ExposureBucket(start + i * bucket, 10.0, 20.0, 600.0, 0.0).let(make(i)) }

    @Test
    fun meanIsOverCoveredTimeOnly() {
        // 6 hours at 10 and 6 hours at 30, with the rest of the day missing.
        val data = buckets(48) { i -> { copy(pm25 = if (i < 24) 10.0 else 30.0) } }
        val pm = summarizeExposure(data, bucket, day).pm25!!
        assertEquals(20.0, pm.mean, 1e-9)
        assertEquals(30.0, pm.peak, 1e-9)
        assertEquals(12 * hour, pm.coveredMs)
    }

    @Test
    fun doseIsConcentrationTimesBreathingTimesTime() {
        // 24 hours at the WHO level, at rest: 15 µg/m³ x 0.5 m³/h x 24 h = 180 µg.
        val atGuideline = buckets(96) { { copy(pm25 = 15.0) } }
        val pm = summarizeExposure(atGuideline, bucket, day).pm25!!
        assertEquals(180.0, pm.doseUg, 1e-6)
        assertEquals(ExposureGuides.PM25_DAY_REFERENCE_DOSE_UG, pm.doseUg, 1e-6)

        // Moving the whole time triples the breathing rate, and so the dose.
        val walking = atGuideline.map { it.copy(moving = 1.0) }
        assertEquals(540.0, summarizeExposure(walking, bucket, day).pm25!!.doseUg, 1e-6)
        assertEquals(1.0, breathingRate(0.5), 1e-9)
        assertEquals(0.5, breathingRate(null), 1e-9)
    }

    @Test
    fun bucketsWithoutPmDoNotCount() {
        val data = buckets(8) { i -> { if (i % 2 == 0) copy(pm25 = null, pm10 = null) else this } }
        val summary = summarizeExposure(data, bucket, day)
        assertEquals(hour, summary.pm25!!.coveredMs)
        assertEquals(2 * hour, summary.co2!!.coveredMs)
        assertNull(summarizeExposure(emptyList(), bucket, day).pm25)
        assertNull(summarizeExposure(emptyList(), bucket, day).co2)
    }

    @Test
    fun co2CountsTimeAboveTheGuideValues() {
        val data = buckets(12) { i ->
            { copy(co2 = when { i < 4 -> 700.0; i < 10 -> 1200.0; else -> 2400.0 }) }
        }
        val co2 = summarizeExposure(data, bucket, day).co2!!
        assertEquals(2 * hour, co2.elevatedMs) // 8 buckets at or above 1000
        assertEquals(hour / 2, co2.highMs)
        assertEquals(2400.0, co2.peak, 1e-9)
    }

    @Test
    fun daysAreSplitAtLocalMidnightAndNeedCoverage() {
        val now = 10 * day + 12 * hour
        // Yesterday: 8 hours at 25 µg/m³. Today: 1 hour at 40.
        val yesterday = buckets(32, start = 9 * day + 8 * hour) { { copy(pm25 = 25.0, co2 = 1100.0) } }
        val today = buckets(4, start = 10 * day + 9 * hour) { { copy(pm25 = 40.0) } }
        val days = dailyExposure(yesterday + today, bucket, now, 3, utc)
        assertEquals(3, days.size)
        assertEquals(8 * day, days[0].dayStart)
        assertNull(days[0].pm25Mean)
        assertEquals(25.0, days[1].pm25Mean!!, 1e-9)
        assertTrue(days[1].pm25OverGuideline)
        assertEquals(8 * hour, days[1].co2ElevatedMs)
        assertEquals(40.0, days[2].pm25Mean!!, 1e-9)
        assertFalse(days[2].pm25Reliable)
        assertFalse(days[2].pm25OverGuideline) // one hour does not stand for the day
    }

    @Test
    fun dayStartFollowsTheTimeZone() {
        val ljubljana = TimeZone.getTimeZone("Europe/Ljubljana")
        // 2026-12-18 08:00 UTC is 09:00 in Ljubljana; the day began at 23:00 UTC the day before.
        val t = 1_797_580_800_000L
        assertEquals(t - 9 * hour, startOfDay(t, ljubljana))
        assertEquals(t - 8 * hour, startOfDay(t, utc))
    }
}
