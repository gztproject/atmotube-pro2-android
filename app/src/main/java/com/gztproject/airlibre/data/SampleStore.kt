package com.gztproject.airlibre.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.gztproject.airlibre.core.HistoryMeasurement
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.TrackPoint
import com.gztproject.airlibre.core.chargingSkewsClimate
import com.gztproject.airlibre.core.pmValues
import com.gztproject.airlibre.core.AtmotubePmReading
import com.gztproject.airlibre.core.Co2Sample
import com.gztproject.airlibre.core.ExposureBucket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Where a stored sample came from. */
enum class SampleSource(val code: Int) { LIVE(0), DEVICE_HISTORY(1) }

/** One stored row: a timestamp and the value of each metric at that time. */
data class SampleRow(
    val timestamp: Long,
    val source: SampleSource,
    val values: Map<Metric, Double?>,
    val flags: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

/** Bucketed averages for a time range. Missing values are NaN. */
class SeriesSet(
    val from: Long,
    val to: Long,
    val bucketMs: Long,
    val timestamps: LongArray,
    private val columns: Map<Metric, FloatArray>,
) {
    operator fun get(metric: Metric): FloatArray = columns[metric] ?: FloatArray(timestamps.size) { Float.NaN }
    fun has(metric: Metric): Boolean = get(metric).any { !it.isNaN() }
    val isEmpty: Boolean get() = timestamps.isEmpty()

    companion object {
        fun empty(from: Long, to: Long, bucketMs: Long) = SeriesSet(from, to, bucketMs, LongArray(0), emptyMap())
    }
}

data class Stats(val min: Double, val avg: Double, val max: Double, val count: Int)

/**
 * Local store for every reading, live and downloaded from the device.
 *
 * Plain SQLite keeps the app free of annotation processing. Rows are keyed by (timestamp,
 * source), so syncing the same device history twice replaces rows instead of duplicating them.
 * [version] changes after every write, so screens can re-query.
 */
class SampleStore(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        val metricColumns = Metric.entries.joinToString(", ") { "${it.column} REAL" }
        db.execSQL(
            "CREATE TABLE $TABLE (ts INTEGER NOT NULL, src INTEGER NOT NULL, $metricColumns, " +
                "flags INTEGER, lat REAL, lon REAL, PRIMARY KEY (ts, src)) WITHOUT ROWID",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first schema. Later versions add columns here with ALTER TABLE.
    }

    suspend fun insert(rows: List<SampleRow>) {
        if (rows.isEmpty()) return
        withContext(Dispatchers.IO) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                val cv = ContentValues()
                for (row in rows) {
                    cv.clear()
                    cv.put("ts", row.timestamp)
                    cv.put("src", row.source.code)
                    for (metric in Metric.entries) {
                        val v = row.values[metric]
                        if (v == null || !v.isFinite()) cv.putNull(metric.column) else cv.put(metric.column, v)
                    }
                    if (row.flags == null) cv.putNull("flags") else cv.put("flags", row.flags)
                    if (row.latitude == null) cv.putNull("lat") else cv.put("lat", row.latitude)
                    if (row.longitude == null) cv.putNull("lon") else cv.put("lon", row.longitude)
                    db.insertWithOnConflict(TABLE, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        _version.update { it + 1 }
    }

    /** Averages of every metric in buckets of [bucketMs] between [from] and [to]. */
    suspend fun series(from: Long, to: Long, bucketMs: Long): SeriesSet = withContext(Dispatchers.IO) {
        val bucket = bucketMs.coerceAtLeast(1_000L)
        val averages = Metric.entries.joinToString(", ") { "AVG(${it.column})" }
        val sql = "SELECT (ts / $bucket) * $bucket AS b, $averages FROM $TABLE " +
            "WHERE ts >= ? AND ts < ? GROUP BY b ORDER BY b"
        readableDatabase.rawQuery(sql, arrayOf(from.toString(), to.toString())).use { c ->
            val n = c.count
            if (n == 0) return@withContext SeriesSet.empty(from, to, bucket)
            val times = LongArray(n)
            val columns = Metric.entries.associateWith { FloatArray(n) }
            var i = 0
            while (c.moveToNext()) {
                times[i] = c.getLong(0)
                Metric.entries.forEachIndexed { index, metric ->
                    columns.getValue(metric)[i] = if (c.isNull(index + 1)) Float.NaN else c.getDouble(index + 1).toFloat()
                }
                i++
            }
            SeriesSet(from, to, bucket, times, columns)
        }
    }

    /** Minimum, average and maximum of every metric between [from] and [to], from raw rows. */
    suspend fun stats(from: Long, to: Long): Map<Metric, Stats> = withContext(Dispatchers.IO) {
        val parts = Metric.entries.joinToString(", ") { m ->
            "MIN(${m.column}), AVG(${m.column}), MAX(${m.column}), COUNT(${m.column})"
        }
        readableDatabase.rawQuery(
            "SELECT $parts FROM $TABLE WHERE ts >= ? AND ts < ?",
            arrayOf(from.toString(), to.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return@withContext emptyMap()
            buildMap {
                Metric.entries.forEachIndexed { index, metric ->
                    val base = index * 4
                    val count = c.getInt(base + 3)
                    if (count > 0) put(metric, Stats(c.getDouble(base), c.getDouble(base + 1), c.getDouble(base + 2), count))
                }
            }
        }
    }

    /**
     * Average PM over the last hour and how much of that hour it covers (0..1).
     *
     * Coverage is the smaller of two measures: how far back the oldest sample reaches, and how
     * many quarter-hours of the hour have any sample. One old sample followed by a long gap
     * therefore does not count as a full hour.
     */
    suspend fun hourlyPm(now: Long): Pair<AtmotubePmReading?, Double> = withContext(Dispatchers.IO) {
        val from = now - HOUR_MS
        readableDatabase.rawQuery(
            "SELECT AVG(pm1), AVG(pm25), AVG(pm10), MIN(ts), COUNT(DISTINCT (ts - ?) / $QUARTER_MS) " +
                "FROM $TABLE WHERE ts >= ? AND pm25 IS NOT NULL",
            arrayOf(from.toString(), from.toString()),
        ).use { c ->
            if (!c.moveToFirst() || c.isNull(1)) return@withContext null to 0.0
            val oldest = c.getLong(3)
            val span = ((now - oldest).toDouble() / HOUR_MS).coerceIn(0.0, 1.0)
            val quarters = (c.getInt(4) / 4.0).coerceIn(0.0, 1.0)
            val coverage = minOf(span, quarters)
            AtmotubePmReading(
                pm1 = if (c.isNull(0)) 6553.5 else c.getDouble(0),
                pm25 = c.getDouble(1),
                pm10 = if (c.isNull(2)) 6553.5 else c.getDouble(2),
                pm05Particles = 0xFFFF,
                pm1Particles = 0xFFFF,
                pm25Particles = 0xFFFF,
                pm10Particles = 0xFFFF,
                typicalParticleSize = 6553.5,
            ) to coverage
        }
    }

    /**
     * Bucket means for the exposure figures, one entry per bucket that has any data. Live and
     * device-history rows of the same time fall into one bucket, so overlap is not counted twice.
     */
    suspend fun exposureBuckets(from: Long, to: Long, bucketMs: Long): List<ExposureBucket> = withContext(Dispatchers.IO) {
        val sql = "SELECT (ts / $bucketMs) * $bucketMs AS b, AVG(${Metric.PM25.column}), AVG(${Metric.PM10.column}), " +
            "AVG(${Metric.CO2.column}), AVG((flags >> $MOTION_BIT) & 1) FROM $TABLE " +
            "WHERE ts >= ? AND ts < ? GROUP BY b ORDER BY b"
        readableDatabase.rawQuery(sql, arrayOf(from.toString(), to.toString())).use { c ->
            buildList(c.count) {
                while (c.moveToNext()) {
                    add(
                        ExposureBucket(
                            start = c.getLong(0),
                            pm25 = if (c.isNull(1)) null else c.getDouble(1),
                            pm10 = if (c.isNull(2)) null else c.getDouble(2),
                            co2 = if (c.isNull(3)) null else c.getDouble(3),
                            moving = if (c.isNull(4)) null else c.getDouble(4),
                        ),
                    )
                }
            }
        }
    }

    /** CO2 bucket means in time order, for the ventilation estimate. */
    suspend fun co2Samples(from: Long, to: Long, bucketMs: Long): List<Co2Sample> = withContext(Dispatchers.IO) {
        val sql = "SELECT (ts / $bucketMs) * $bucketMs AS b, AVG(${Metric.CO2.column}) FROM $TABLE " +
            "WHERE ts >= ? AND ts < ? AND ${Metric.CO2.column} IS NOT NULL GROUP BY b ORDER BY b"
        readableDatabase.rawQuery(sql, arrayOf(from.toString(), to.toString())).use { c ->
            buildList(c.count) {
                while (c.moveToNext()) add(Co2Sample(c.getLong(0), Math.round(c.getDouble(1)).toInt()))
            }
        }
    }

    /** Where the device was, one point per bucket that has a position, in time order. */
    suspend fun track(from: Long, to: Long, bucketMs: Long): List<TrackPoint> = withContext(Dispatchers.IO) {
        val sql = "SELECT (ts / $bucketMs) * $bucketMs AS b, AVG(lat), AVG(lon), AVG(${Metric.PM25.column}), AVG(${Metric.CO2.column}) " +
            "FROM $TABLE WHERE ts >= ? AND ts < ? AND lat IS NOT NULL AND lon IS NOT NULL GROUP BY b ORDER BY b"
        readableDatabase.rawQuery(sql, arrayOf(from.toString(), to.toString())).use { c ->
            buildList(c.count) {
                while (c.moveToNext()) {
                    add(
                        TrackPoint(
                            at = c.getLong(0),
                            latitude = c.getDouble(1),
                            longitude = c.getDouble(2),
                            pm25 = if (c.isNull(3)) null else c.getDouble(3),
                            co2 = if (c.isNull(4)) null else c.getDouble(4),
                        ),
                    )
                }
            }
        }
    }

    suspend fun summary(): StoreSummary = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT COUNT(*), MIN(ts), MAX(ts), SUM(src = 1) FROM $TABLE",
            null,
        ).use { c ->
            if (!c.moveToFirst() || c.getInt(0) == 0) return@withContext StoreSummary(0, null, null, 0)
            StoreSummary(c.getInt(0), c.getLong(1), c.getLong(2), c.getInt(3))
        }
    }

    suspend fun prune(olderThan: Long) = withContext(Dispatchers.IO) {
        val deleted = writableDatabase.delete(TABLE, "ts < ?", arrayOf(olderThan.toString()))
        if (deleted > 0) _version.update { it + 1 }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        writableDatabase.delete(TABLE, null, null)
        _version.update { it + 1 }
    }

    /** Writes every row between [from] and [to] as CSV, oldest first. Returns the row count. */
    suspend fun exportCsv(from: Long, to: Long, out: Writer): Int = withContext(Dispatchers.IO) {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val header = listOf("timestamp", "time", "source") +
            Metric.entries.map { "${it.label} (${it.unit})" } + listOf("flags", "latitude", "longitude")
        out.append(header.joinToString(",") { csvField(it) }).append('\n')
        var rows = 0
        val columns = (listOf("ts", "src") + Metric.entries.map { it.column } + listOf("flags", "lat", "lon")).joinToString(", ")
        readableDatabase.rawQuery(
            "SELECT $columns FROM $TABLE WHERE ts >= ? AND ts < ? ORDER BY ts",
            arrayOf(from.toString(), to.toString()),
        ).use { c ->
            val line = StringBuilder()
            while (c.moveToNext()) {
                line.setLength(0)
                val ts = c.getLong(0)
                line.append(ts / 1000).append(',').append(format.format(Date(ts))).append(',')
                line.append(if (c.getInt(1) == SampleSource.DEVICE_HISTORY.code) "device" else "live")
                for (i in 2 until c.columnCount) {
                    line.append(',')
                    if (!c.isNull(i)) {
                        val metric = Metric.entries.getOrNull(i - 2)
                        when {
                            metric != null -> line.append(String.format(Locale.US, "%.${metric.decimals.coerceAtLeast(1)}f", c.getDouble(i)))
                            c.getColumnName(i) == "flags" -> line.append(c.getInt(i))
                            else -> line.append(String.format(Locale.US, "%.6f", c.getDouble(i)))
                        }
                    }
                }
                out.append(line).append('\n')
                rows++
            }
        }
        rows
    }

    companion object {
        private const val DB_NAME = "samples.db"
        private const val DB_VERSION = 1
        private const val TABLE = "samples"
        const val HOUR_MS = 60L * 60L * 1000L
        const val QUARTER_MS = 15L * 60L * 1000L
        private const val MOTION_BIT = 12

        private fun csvField(text: String): String =
            if (text.contains(',') || text.contains('"')) "\"" + text.replace("\"", "\"\"") + "\"" else text
    }
}

data class StoreSummary(val rows: Int, val oldest: Long?, val newest: Long?, val fromDevice: Int)

/** A history record as a stored row. As with live data, temperature and humidity are left out while charging. */
fun HistoryMeasurement.toRow(): SampleRow {
    val pm = if (pm25 != null || pm05Particles != null) {
        AtmotubePmReading(
            pm1 = pm1 ?: 6553.5,
            pm25 = pm25 ?: 6553.5,
            pm10 = pm10 ?: 6553.5,
            pm05Particles = pm05Particles ?: 0xFFFF,
            pm1Particles = pm1Particles ?: 0xFFFF,
            pm25Particles = pm25Particles ?: 0xFFFF,
            pm10Particles = pm10Particles ?: 0xFFFF,
            typicalParticleSize = typicalParticleSize ?: 6553.5,
        )
    } else {
        null
    }
    fun gas(v: Int?): Double? = v?.takeIf { it in 1..0x7FFD }?.toDouble()
    val climateOk = !chargingSkewsClimate(statusFlags)
    val values = buildMap<Metric, Double?> {
        put(Metric.CO2, gas(co2Ppm))
        put(Metric.VOC, gas(vocIndex))
        put(Metric.TVOC, vocPpb?.takeIf { it in 0..0x7FFD }?.toDouble())
        put(Metric.NOX, gas(noxIndex))
        put(Metric.TEMPERATURE, temperature?.takeIf { climateOk && it in -40.0..85.0 })
        put(Metric.HUMIDITY, humidity?.toDouble()?.takeIf { climateOk && it in 0.0..100.0 })
        put(Metric.PRESSURE, pressure?.takeIf { it in 300.0..1200.0 })
        put(Metric.BATTERY, batteryLevel?.toDouble()?.takeIf { it in 0.0..100.0 })
        putAll(pmValues(pm))
    }
    return SampleRow(
        timestamp = timestamp * 1000L,
        source = SampleSource.DEVICE_HISTORY,
        values = values,
        flags = statusFlags,
        latitude = latitude?.takeIf { it != 0.0 },
        longitude = longitude?.takeIf { it != 0.0 },
    )
}
