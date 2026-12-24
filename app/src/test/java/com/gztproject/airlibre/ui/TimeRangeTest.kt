package com.gztproject.airlibre.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeRangeTest {
    private val now = 1_700_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun theEmptyTrendsScreenOffersTheShortestRangeWithReadings() {
        assertEquals(TimeRange.H1, shortestRangeReaching(now - 30 * minute, now))
        assertEquals(TimeRange.H1, shortestRangeReaching(now - hour, now))
        assertEquals(TimeRange.H6, shortestRangeReaching(now - 3 * hour, now))
        assertEquals(TimeRange.D7, shortestRangeReaching(now - 3 * day, now))
        assertEquals(TimeRange.D30, shortestRangeReaching(now - 29 * day, now))
    }

    @Test
    fun noRangeIsOfferedWhenNothingIsStoredOrItIsTooOld() {
        assertNull(shortestRangeReaching(null, now))
        assertNull(shortestRangeReaching(now - 40 * day, now))
    }
}
