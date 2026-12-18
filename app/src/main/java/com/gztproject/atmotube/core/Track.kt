package com.gztproject.atmotube.core

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One minute of the device's path, with the air measured there. */
data class TrackPoint(val at: Long, val latitude: Double, val longitude: Double, val pm25: Double?, val co2: Double?)

/** A point of the path in metres east and south of the path's north-west corner. */
data class PlottedPoint(val east: Double, val south: Double, val point: TrackPoint)

data class TrackPlot(
    /** Stretches of the path with no long pause in them, each in time order. */
    val segments: List<List<PlottedPoint>>,
    val widthMeters: Double,
    val heightMeters: Double,
    /** Distance covered along the segments. */
    val lengthMeters: Double,
)

object Track {
    const val BUCKET_MS = 60_000L

    /** A longer pause between two positions is drawn as a break, not as a straight line. */
    const val MAX_GAP_MS = 5L * 60_000L

    /** A plot is never zoomed in further than this, so standing still is a dot, not noise. */
    const val MIN_EXTENT_M = 60.0
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val a = sin((p2 - p1) / 2).pow(2) + cos(p1) * cos(p2) * sin(Math.toRadians(lon2 - lon1) / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /**
     * Lays the path out flat, in metres, with east to the right and north up. Good for the few
     * kilometres a person covers; it is not a map projection for longer trips, where the edges
     * would stretch. Returns null when there is no position at all.
     */
    fun plot(points: List<TrackPoint>, maxGapMs: Long = MAX_GAP_MS): TrackPlot? {
        val valid = points.filter { it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 }.sortedBy { it.at }
        if (valid.isEmpty()) return null
        val north = valid.maxOf { it.latitude }
        val south = valid.minOf { it.latitude }
        val west = valid.minOf { it.longitude }
        val east = valid.maxOf { it.longitude }
        val metresPerDegreeLat = Math.toRadians(1.0) * EARTH_RADIUS_M
        val metresPerDegreeLon = metresPerDegreeLat * cos(Math.toRadians((north + south) / 2))

        val segments = mutableListOf<MutableList<PlottedPoint>>()
        var length = 0.0
        var previous: TrackPoint? = null
        for (point in valid) {
            val plotted = PlottedPoint((point.longitude - west) * metresPerDegreeLon, (north - point.latitude) * metresPerDegreeLat, point)
            val last = previous
            if (last == null || point.at - last.at > maxGapMs) {
                segments += mutableListOf(plotted)
            } else {
                segments.last() += plotted
                length += distanceMeters(last.latitude, last.longitude, point.latitude, point.longitude)
            }
            previous = point
        }
        return TrackPlot(segments, (east - west) * metresPerDegreeLon, (north - south) * metresPerDegreeLat, length)
    }

    fun distanceText(meters: Double, locale: Locale = Locale.getDefault()): String =
        if (meters < 1000) "${Math.round(meters / 10) * 10} m" else String.format(locale, "%.1f km", meters / 1000)

    /** The path as a GPX 1.1 track, readable by map apps. PM2.5 and CO2 go in each point's description. */
    fun gpx(points: List<TrackPoint>, name: String, maxGapMs: Long = MAX_GAP_MS): String {
        val time = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val plot = plot(points, maxGapMs)
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<gpx version=\"1.1\" creator=\"Atmotube Air\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
            append("  <trk>\n    <name>").append(xml(name)).append("</name>\n")
            plot?.segments?.forEach { segment ->
                append("    <trkseg>\n")
                for (plotted in segment) {
                    val p = plotted.point
                    append(String.format(Locale.US, "      <trkpt lat=\"%.6f\" lon=\"%.6f\">", p.latitude, p.longitude))
                    append("<time>").append(time.format(p.at)).append("</time>")
                    val air = listOfNotNull(
                        p.pm25?.let { String.format(Locale.US, "PM2.5 %.1f µg/m³", it) },
                        p.co2?.let { "CO2 ${Math.round(it)} ppm" },
                    )
                    if (air.isNotEmpty()) append("<desc>").append(xml(air.joinToString(", "))).append("</desc>")
                    append("</trkpt>\n")
                }
                append("    </trkseg>\n")
            }
            append("  </trk>\n</gpx>\n")
        }
    }

    private fun xml(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
