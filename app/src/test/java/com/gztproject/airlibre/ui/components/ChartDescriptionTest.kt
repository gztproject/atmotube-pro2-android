package com.gztproject.airlibre.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class ChartDescriptionTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val hour = 3_600_000L
    private val start = 1_700_000_000_000L // Tuesday 14 November 2023, 22:13:20 UTC
    private val times = LongArray(4) { start + it * hour }
    private val nan = Float.NaN

    private fun describe(
        title: String,
        period: String,
        lines: List<Pair<String, FloatArray>>,
        unit: String,
        span: Long = 24 * hour,
    ) = chartDescription(title, period, times, lines, unit, 0, Locale.US, ChartWords.English) { chartMoment(it, span, Locale.US, "HH:mm", ChartWords.English, utc) }

    @Test
    fun oneLineSaysWhenItPeakedAndWhenItWasLowest() {
        assertEquals(
            "CO₂ chart, last 24 hours. Highest 1,540 ppm at 00:13, lowest 420 ppm at 01:13.",
            describe("CO₂", "last 24 hours", listOf("CO₂" to floatArrayOf(600f, nan, 1540f, 420f)), "ppm"),
        )
    }

    @Test
    fun aChartWithoutReadingsSaysSo() {
        assertEquals(
            "CO₂ chart, last 24 hours. No data.",
            describe("CO₂", "last 24 hours", listOf("CO₂" to floatArrayOf(nan, nan, nan, nan)), "ppm"),
        )
        assertEquals("CO₂ chart, last hour. No data.", chartDescription("CO₂", "last hour", LongArray(0), emptyList(), "ppm", 0, Locale.US, ChartWords.English) { "" })
    }

    @Test
    fun readingsThatLookTheSameAreSteady() {
        // 420.2 and 420.4 are both shown as 420.
        assertEquals(
            "CO₂ chart, last 24 hours. Steady at 420 ppm.",
            describe("CO₂", "last 24 hours", listOf("CO₂" to floatArrayOf(420.2f, nan, 420.4f, nan)), "ppm"),
        )
    }

    @Test
    fun severalLinesNameEachPeakAndSkipEmptyLines() {
        val lines = listOf(
            "PM0.5" to floatArrayOf(10f, 40f, 1200f, 30f),
            "PM1" to floatArrayOf(3f, 3f, nan, 3f),
            "PM10" to floatArrayOf(nan, nan, nan, nan),
        )
        assertEquals(
            "Particle counts chart, last 7 days. PM0.5: highest 1,200 #/cm³ on Wednesday 15 November at 00:13. PM1: steady at 3 #/cm³.",
            describe("Particle counts", "last 7 days", lines, "#/cm³", span = 7 * 24 * hour),
        )
    }

    @Test
    fun momentsFollowTheClockSetting() {
        assertEquals("at 22:13", chartMoment(start, hour, Locale.US, "HH:mm", ChartWords.English, utc))
        assertEquals("at 10:13 PM", chartMoment(start, hour, Locale.US, "h:mm a", ChartWords.English, utc))
        // A chart of up to 26 hours names the time alone; a longer one adds the day.
        assertEquals("at 22:13", chartMoment(start, 26 * hour, Locale.US, "HH:mm", ChartWords.English, utc))
        assertEquals("on Tuesday 14 November at 10:13 PM", chartMoment(start, 27 * hour, Locale.US, "h:mm a", ChartWords.English, utc))
    }
}
