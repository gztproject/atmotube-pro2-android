package com.gztproject.airlibre.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackTest {
    private fun point(minute: Int, lat: Double, lon: Double, pm: Double? = 10.0) =
        TrackPoint(minute * 60_000L, lat, lon, pm, 600.0)

    @Test
    fun distanceOfOneDegreeOfLatitude() {
        assertEquals(111_195.0, Track.distanceMeters(46.0, 14.5, 47.0, 14.5), 50.0)
        // A degree of longitude is shorter away from the equator.
        assertEquals(111_195.0 * Math.cos(Math.toRadians(46.0)), Track.distanceMeters(46.0, 14.0, 46.0, 15.0), 100.0)
    }

    @Test
    fun plotsEastRightAndNorthUp() {
        val plot = Track.plot(listOf(point(0, 46.050, 14.500), point(1, 46.051, 14.501)))!!
        val (first, second) = plot.segments.single()
        // The first point is south-west of the second: further left and further down.
        assertEquals(0.0, first.east, 1e-6)
        assertTrue(first.south > 100.0)
        assertEquals(0.0, second.south, 1e-6)
        assertEquals(77.2, second.east, 0.5)
        assertEquals(111.2, plot.heightMeters, 0.5)
        assertEquals(135.4, plot.lengthMeters, 1.0)
    }

    @Test
    fun aLongPauseBreaksThePath() {
        val plot = Track.plot(listOf(point(0, 46.0, 14.0), point(1, 46.001, 14.0), point(30, 46.2, 14.0), point(31, 46.201, 14.0)))!!
        assertEquals(2, plot.segments.size)
        // The 22 km between the two stretches was not travelled with the device reporting.
        assertEquals(222.4, plot.lengthMeters, 1.0)
    }

    @Test
    fun ordersByTimeAndDropsImpossiblePositions() {
        val plot = Track.plot(listOf(point(2, 46.002, 14.0), point(0, 46.0, 14.0), point(1, 91.0, 14.0)))!!
        assertEquals(listOf(0L, 120_000L), plot.segments.single().map { it.point.at })
        assertNull(Track.plot(emptyList()))
    }

    @Test
    fun gpxHasASegmentPerStretch() {
        val gpx = Track.gpx(listOf(point(0, 46.05, 14.5), point(1, 46.051, 14.501, pm = null), point(30, 46.2, 14.0)), "A & B")
        assertEquals(2, Regex("<trkseg>").findAll(gpx).count())
        assertTrue(gpx.contains("<name>A &amp; B</name>"))
        assertTrue(gpx.contains("<trkpt lat=\"46.050000\" lon=\"14.500000\"><time>1970-01-01T00:00:00Z</time><desc>PM2.5 10.0 µg/m³, CO2 600 ppm</desc></trkpt>"))
        assertTrue(gpx.contains("<desc>CO2 600 ppm</desc>"))
    }

    @Test
    fun distanceText() {
        assertEquals("140 m", Track.distanceText(135.4, java.util.Locale.US))
        assertEquals("2.3 km", Track.distanceText(2345.0, java.util.Locale.US))
    }
}
