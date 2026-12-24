package com.gztproject.airlibre.ui

import android.annotation.SuppressLint
import android.app.Application
import androidx.annotation.StringRes
import com.gztproject.airlibre.R
import android.bluetooth.BluetoothDevice
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gztproject.airlibre.AirApp
import com.gztproject.airlibre.core.Co2Sample
import com.gztproject.airlibre.core.DayExposure
import com.gztproject.airlibre.core.DecayEvent
import com.gztproject.airlibre.core.ExposureGuides
import com.gztproject.airlibre.core.ExposureSummary
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.Track
import com.gztproject.airlibre.core.TrackPoint
import com.gztproject.airlibre.core.dailyExposure
import com.gztproject.airlibre.core.findDecays
import com.gztproject.airlibre.core.startOfDay
import com.gztproject.airlibre.core.summarizeExposure
import com.gztproject.airlibre.data.SeriesSet
import com.gztproject.airlibre.data.Stats
import com.gztproject.airlibre.data.StoreSummary
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import no.nordicsemi.android.support.v18.scanner.BluetoothLeScannerCompat
import no.nordicsemi.android.support.v18.scanner.ScanCallback
import no.nordicsemi.android.support.v18.scanner.ScanResult
import no.nordicsemi.android.support.v18.scanner.ScanSettings
import java.io.File

/**
 * [label] is the short name on the button. [period] names the range for a chart's spoken
 * description: "last 24 hours". [empty] and [show] are the range in the two sentences of the empty
 * Trends screen, whole, because the range's words take another form inside each in many languages.
 */
enum class TimeRange(
    @StringRes val label: Int,
    @StringRes val period: Int,
    @StringRes val empty: Int,
    @StringRes val show: Int,
    val durationMs: Long,
    val bucketMs: Long,
) {
    H1(R.string.range_1h, R.string.range_period_1h, R.string.trends_empty_1h, R.string.trends_show_1h, HOUR, 30_000L),
    H6(R.string.range_6h, R.string.range_period_6h, R.string.trends_empty_6h, R.string.trends_show_6h, 6 * HOUR, 2 * MINUTE),
    H24(R.string.range_24h, R.string.range_period_24h, R.string.trends_empty_24h, R.string.trends_show_24h, 24 * HOUR, 5 * MINUTE),
    D7(R.string.range_7d, R.string.range_period_7d, R.string.trends_empty_7d, R.string.trends_show_7d, 7 * DAY, 30 * MINUTE),
    D30(R.string.range_30d, R.string.range_period_30d, R.string.trends_empty_30d, R.string.trends_show_30d, 30 * DAY, 2 * HOUR),
}

/** The shortest range that reaches back to a reading taken at [newestMs], or null when none does. */
fun shortestRangeReaching(newestMs: Long?, nowMs: Long): TimeRange? =
    newestMs?.let { newest -> TimeRange.entries.firstOrNull { nowMs - it.durationMs <= newest } }

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

data class TrendData(
    val range: TimeRange,
    val series: SeriesSet,
    val stats: Map<Metric, Stats>,
    val loading: Boolean = false,
)

/**
 * [label] is the name on the button and [inLast] the window inside a sentence: "in the last 24
 * hours". [english] goes into the name of the exported GPX track, which stays English.
 */
enum class ExposureWindow(@StringRes val label: Int, @StringRes val inLast: Int, val english: String, val durationMs: Long) {
    H24(R.string.window_24h, R.string.window_in_last_24h, "24 hours", DAY),
    D7(R.string.window_7d, R.string.window_in_last_7d, "7 days", 7 * DAY),
    D30(R.string.window_30d, R.string.window_in_last_30d, "30 days", 30 * DAY),
}

data class InsightsData(
    val window: ExposureWindow,
    val computedAt: Long,
    val exposure: ExposureSummary,
    /** One entry per local day, oldest first. */
    val days: List<DayExposure>,
    /** CO2 decays of the last two days, newest first. */
    val decays: List<DecayEvent>,
    val latestCo2: Co2Sample?,
    /** Where the device was in the window, one point a minute. */
    val track: List<TrackPoint>,
)

data class FoundDevice(
    val device: BluetoothDevice,
    val name: String,
    val rssi: Int,
    val seenAt: Long,
    val isAtmotube: Boolean,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val air = app as AirApp
    val controller = air.controller
    val settings = air.settings
    val bridge = air.bridge
    private val store = air.store

    // ---- Trends ----------------------------------------------------------------------------

    // One range for the Trends tab and the metric detail screen: a chart opened from Trends shows
    // the period it was tapped in, and a period picked on either screen holds on the other.
    private val _range = MutableStateFlow(TimeRange.H24)
    val range: StateFlow<TimeRange> = _range.asStateFlow()

    val trend: StateFlow<TrendData?> = combine(_range, store.version) { r, _ -> r }
        .debounce(200)
        .mapLatest { r -> query(r) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Last hour in one-minute buckets for the dashboard sparklines. */
    val recent: StateFlow<SeriesSet?> = store.version
        .debounce(200)
        .mapLatest {
            val now = System.currentTimeMillis()
            store.series(now - HOUR, now + MINUTE, MINUTE)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // ---- Insights --------------------------------------------------------------------------

    private val _exposureWindow = MutableStateFlow(ExposureWindow.H24)
    val exposureWindow: StateFlow<ExposureWindow> = _exposureWindow.asStateFlow()

    val insights: StateFlow<InsightsData?> = combine(_exposureWindow, store.version) { w, _ -> w }
        .debounce(300)
        .mapLatest { window ->
            val now = System.currentTimeMillis()
            val bucket = ExposureGuides.BUCKET_MS
            val zone = java.util.TimeZone.getDefault()
            val dayFrom = startOfDay(now, zone) - (INSIGHT_DAYS - 1) * DAY - 2 * HOUR // room for a daylight-saving day
            val from = minOf(now - window.durationMs, dayFrom)
            val buckets = store.exposureBuckets(from, now + MINUTE, bucket)
            val co2 = store.co2Samples(now - 2 * DAY, now + MINUTE, MINUTE)
            InsightsData(
                window = window,
                computedAt = now,
                exposure = summarizeExposure(buckets.filter { it.start >= now - window.durationMs }, bucket, window.durationMs),
                days = dailyExposure(buckets, bucket, now, INSIGHT_DAYS, zone),
                decays = findDecays(co2).asReversed(),
                latestCo2 = co2.lastOrNull(),
                track = store.track(now - window.durationMs, now + MINUTE, Track.BUCKET_MS),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setExposureWindow(window: ExposureWindow) {
        _exposureWindow.value = window
    }

    val storeSummary: StateFlow<StoreSummary?> = store.version
        .debounce(500)
        .mapLatest { store.summary() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setRange(range: TimeRange) {
        _range.value = range
    }

    private suspend fun query(range: TimeRange): TrendData {
        val now = System.currentTimeMillis()
        val from = now - range.durationMs
        val to = now + range.bucketMs
        return TrendData(range, store.series(from, to, range.bucketMs), store.stats(from, to))
    }

    // ---- Export and data -------------------------------------------------------------------

    /** Writes the stored readings of [range] (or everything) to a shareable CSV file. */
    suspend fun exportCsv(range: TimeRange?): Pair<Uri, Int>? {
        val context = getApplication<Application>()
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val now = System.currentTimeMillis()
        val from = range?.let { now - it.durationMs } ?: 0L
        val file = File(dir, "atmotube_${java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(now)}.csv")
        val rows = file.bufferedWriter().use { store.exportCsv(from, now + MINUTE, it) }
        if (rows == 0) return null
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return uri to rows
    }

    /** Writes the path of [window] to a shareable GPX file, or returns null when there is none. */
    suspend fun exportGpx(window: ExposureWindow): Uri? {
        val context = getApplication<Application>()
        val now = System.currentTimeMillis()
        val points = store.track(now - window.durationMs, now + MINUTE, Track.BUCKET_MS)
        if (points.isEmpty()) return null
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "atmotube_${java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(now)}.gpx")
        withContext(kotlinx.coroutines.Dispatchers.IO) { file.writeText(Track.gpx(points, "Atmotube, last ${window.english}")) }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun clearData() {
        viewModelScope.launch { store.clear() }
    }

    // ---- Scanning --------------------------------------------------------------------------

    private val _found = MutableStateFlow<List<FoundDevice>>(emptyList())
    val found: StateFlow<List<FoundDevice>> = _found.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError.asStateFlow()

    private var scanTimeout: Job? = null

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName
                ?: runCatching { result.device.name }.getOrNull()
                ?: ""
            val isAtmotube = name.contains("atmo", ignoreCase = true)
            val entry = FoundDevice(result.device, name.ifBlank { getApplication<Application>().getString(R.string.scan_unnamed_device) }, result.rssi, System.currentTimeMillis(), isAtmotube)
            _found.update { list ->
                val index = list.indexOfFirst { it.device.address == result.device.address }
                val next = if (index >= 0) list.toMutableList().also { it[index] = entry } else list + entry
                next.sortedWith(compareByDescending<FoundDevice> { it.isAtmotube }.thenByDescending { it.rssi })
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _scanning.value = false
            _scanError.value = getApplication<Application>().getString(R.string.scan_failed, errorCode)
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (_scanning.value || !controller.hasScanPermission() || !controller.bluetoothOn.value) return
        _found.value = emptyList()
        _scanError.value = null
        val scanSettings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0)
            .build()
        runCatching {
            BluetoothLeScannerCompat.getScanner().startScan(null, scanSettings, scanCallback)
            _scanning.value = true
        }.onFailure { _scanError.value = it.message }
        scanTimeout?.cancel()
        scanTimeout = viewModelScope.launch {
            delay(SCAN_DURATION_MS)
            stopScan()
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanTimeout?.cancel()
        if (!_scanning.value) return
        _scanning.value = false
        runCatching { BluetoothLeScannerCompat.getScanner().stopScan(scanCallback) }
    }

    fun connect(device: FoundDevice) {
        stopScan()
        controller.connectTo(device.device, device.name)
    }

    override fun onCleared() {
        stopScan()
    }

    companion object {
        private const val SCAN_DURATION_MS = 30_000L
        const val INSIGHT_DAYS = 14
    }
}
