package com.gztproject.airlibre.ui.components

import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.maxChartGapMs
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartRunsTest {
    private val minute = 60_000L

    /** One row per [bucketMs] like the database returns, with a value only where [measured] says so. */
    private fun rows(totalMs: Long, bucketMs: Long, measured: (Long) -> Boolean): Pair<LongArray, FloatArray> {
        val times = LongArray((totalMs / bucketMs).toInt()) { it * bucketMs }
        return times to FloatArray(times.size) { if (measured(times[it])) 5f else Float.NaN }
    }

    @Test
    fun particleReadingsEveryFifteenMinutesFormOneLine() {
        val pmGap = Metric.PM25.maxChartGapMs
        // 1 h chart: 30 s rows from the other sensors, PM for one minute in fifteen.
        val (t1, v1) = rows(60 * minute, 30_000L) { it % (15 * minute) < minute }
        assertEquals(1, chartRuns(t1, v1, pmGap).size)
        // The limit other sensors use leaves separate points, which is what the chart showed before.
        assertEquals(4, chartRuns(t1, v1, 90_000L).size)
        // 24 h chart: 5 min rows.
        val (t24, v24) = rows(24 * 60 * minute, 5 * minute) { it % (15 * minute) == 0L }
        assertEquals(1, chartRuns(t24, v24, pmGap).size)
    }

    @Test
    fun outagesStillBreakTheLine() {
        val pmGap = Metric.PM25.maxChartGapMs
        // One missed measurement is bridged, two hours without data are not.
        val missedOne = longArrayOf(0, 15, 45, 60).map { it * minute }.toLongArray()
        assertEquals(1, chartRuns(missedOne, FloatArray(4) { 5f }, pmGap).size)
        val outage = longArrayOf(0, 15, 135, 150).map { it * minute }.toLongArray()
        assertEquals(listOf(listOf(0, 1), listOf(2, 3)), chartRuns(outage, FloatArray(4) { 5f }, pmGap))
        // Sensors that always run keep the chart's own limit.
        assertEquals(0L, Metric.CO2.maxChartGapMs)
    }

    @Test
    fun emptySeriesHasNoLines() {
        assertEquals(0, chartRuns(longArrayOf(0, 1), floatArrayOf(Float.NaN, Float.NaN), minute).size)
        assertEquals(0, chartRuns(LongArray(0), FloatArray(0), minute).size)
    }
}
