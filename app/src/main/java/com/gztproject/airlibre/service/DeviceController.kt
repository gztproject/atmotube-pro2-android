package com.gztproject.airlibre.service

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.annotation.StringRes
import com.gztproject.airlibre.R
import com.gztproject.airlibre.ResourcePhrasebook
import com.gztproject.airlibre.ble.AtmotubeBleManager
import com.gztproject.airlibre.ble.HistoryProgress
import com.gztproject.airlibre.ble.HistoryResult
import com.gztproject.airlibre.ble.HistorySync
import com.gztproject.airlibre.ble.LinkEvent
import com.gztproject.airlibre.ble.LogLine
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.BandCuts
import com.gztproject.airlibre.core.BatteryHealth
import com.gztproject.airlibre.core.ButtonSetting
import com.gztproject.airlibre.core.ClimateOffsets
import com.gztproject.airlibre.core.Co2Attempt
import com.gztproject.airlibre.core.Co2Sample
import com.gztproject.airlibre.core.climateOffsetArgs
import com.gztproject.airlibre.core.co2Attempt
import com.gztproject.airlibre.core.co2CalibrationArgs
import com.gztproject.airlibre.core.isShellOk
import com.gztproject.airlibre.core.parseAdvertisement
import com.gztproject.airlibre.core.parseClimateOffsets
import com.gztproject.airlibre.core.GnssMode
import com.gztproject.airlibre.core.GnssStatus
import com.gztproject.airlibre.core.HistoryMode
import com.gztproject.airlibre.core.HourlyPm
import com.gztproject.airlibre.core.LiveSnapshot
import com.gztproject.airlibre.core.Metric
import com.gztproject.airlibre.core.PassiveMode
import com.gztproject.airlibre.core.PmMode
import com.gztproject.airlibre.core.PmStatus
import com.gztproject.airlibre.core.PmTracker
import com.gztproject.airlibre.core.ReadingInterval
import com.gztproject.airlibre.core.buttonSettingArgs
import com.gztproject.airlibre.core.historyModeArgs
import com.gztproject.airlibre.core.parseBatteryHealth
import com.gztproject.airlibre.core.parseButtonSetting
import com.gztproject.airlibre.core.parseHistoryMode
import com.gztproject.airlibre.core.parseReadingInterval
import com.gztproject.airlibre.core.parseSerial
import com.gztproject.airlibre.core.parseVocMode
import com.gztproject.airlibre.core.readingIntervalArgs
import com.gztproject.airlibre.core.vocModeArgs
import com.gztproject.airlibre.core.Pollutant
import com.gztproject.airlibre.core.alertLevel
import com.gztproject.airlibre.core.crossingAlerts
import com.gztproject.airlibre.core.defaultCuts
import com.gztproject.airlibre.core.deviceClockNeedsSet
import com.gztproject.airlibre.core.deviceTimeArgs
import com.gztproject.airlibre.core.parseDeviceTime
import com.gztproject.airlibre.core.encodeWidgetLines
import com.gztproject.airlibre.core.gnssModeArg
import com.gztproject.airlibre.core.gpsHasFix
import com.gztproject.airlibre.core.gnssTimerArg
import com.gztproject.airlibre.core.gnssTimerEditor
import com.gztproject.airlibre.core.parseGnssStatus
import com.gztproject.airlibre.core.parsePmStatus
import com.gztproject.airlibre.core.pmIsLive
import com.gztproject.airlibre.core.pmModeArgs
import com.gztproject.airlibre.core.pmValues
import com.gztproject.airlibre.core.pollutantSnapshots
import com.gztproject.airlibre.core.readingIsCurrent
import com.gztproject.airlibre.core.readingValues
import com.gztproject.airlibre.core.recoveredAlerts
import com.gztproject.airlibre.core.widgetLines
import com.gztproject.airlibre.data.AppSettings
import com.gztproject.airlibre.data.SampleRow
import com.gztproject.airlibre.data.SampleSource
import com.gztproject.airlibre.data.SampleStore
import com.gztproject.airlibre.ota.FirmwareUpdater
import com.gztproject.airlibre.widget.AirWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import no.nordicsemi.android.ble.observer.ConnectionObserver
import no.nordicsemi.android.support.v18.scanner.BluetoothLeScannerCompat
import no.nordicsemi.android.support.v18.scanner.ScanCallback
import no.nordicsemi.android.support.v18.scanner.ScanFilter
import no.nordicsemi.android.support.v18.scanner.ScanResult
import no.nordicsemi.android.support.v18.scanner.ScanSettings

/** What the user sees about the link. */
enum class LinkStatus {
    NO_DEVICE,
    DISCONNECTED,
    BLUETOOTH_OFF,
    NO_PERMISSION,
    CONNECTING,
    /** Waiting in the background for the device to come in range. */
    WAITING,
    /** The link dropped; Android restores it as soon as the device is reachable. */
    RECONNECTING,
    CONNECTED,
    /** No connection: the readings come from what the device broadcasts. */
    LISTENING,
    /** The normal link is closed while new firmware is installed. */
    UPDATING,
}

data class HistoryState(
    val syncing: Boolean = false,
    val progress: HistoryProgress? = null,
    val lastResult: HistoryResult? = null,
    val pending: Boolean = false,
)

data class DeviceConfigState(
    val busy: Boolean = false,
    val pm: PmStatus? = null,
    val gnss: GnssStatus? = null,
    val message: String? = null,
)

/**
 * Advanced settings screen state. A value stays null when the device did not answer the command
 * that reads it, which is how firmware without that command shows up.
 */
data class AdvancedState(
    val busy: Boolean = false,
    /** True once every value has been asked for in this session. */
    val loaded: Boolean = false,
    val interval: ReadingInterval? = null,
    val button: ButtonSetting? = null,
    val vocOn: Boolean? = null,
    val historyMode: HistoryMode? = null,
    val battery: BatteryHealth? = null,
    val serial: String? = null,
    val hardware: String? = null,
    /** What the device said to each read command, by command, to show when a value is missing. */
    val replies: Map<String, String> = emptyMap(),
    val message: String? = null,
)

/** Calibration screen state. [message] is the outcome of the last command, for a snackbar. */
data class CalibrationState(
    val busy: Boolean = false,
    val offsets: ClimateOffsets? = null,
    val message: String? = null,
    /** The last CO2 calibration sent in this session and how the device answered it. */
    val co2Attempt: Co2Attempt? = null,
)

/**
 * Owns the Atmotube link for the whole app process.
 *
 * The proof of concept kept the link in an activity ViewModel, so it died with the activity, and
 * Android freezes or kills an app with no foreground work once the screen is off. Here the link
 * lives in this app-wide object and [ConnectionService] keeps the process in the foreground
 * while a device is wanted. Processing, recording, alerts and the widget run here too, so they
 * keep working with no screen open.
 *
 * Reconnecting costs very little power:
 *  - After a link loss the Nordic manager keeps the connection open with autoConnect, and the
 *    phone's Bluetooth controller restores it with hardware filtering when the device returns.
 *  - When there is no open connection, [AtmotubeBleManager.connectWhenInRange] hands the device
 *    to the same background auto-connect.
 *  - As a fallback, a short low-power scan filtered to the device's address runs every few
 *    minutes. If it sees the device advertising while auto-connect is still waiting, the app
 *    connects directly. This covers phones whose Bluetooth stack forgot the address type.
 *
 * In listen-only mode there is no connection at all. A scan filtered to the device's address
 * reads the values it broadcasts (firmware 3.1.0 and up) and feeds them down the same path as
 * a connected device's packets. Device settings, history sync and calibration need a connection.
 */
class DeviceController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: AppSettings,
    val store: SampleStore,
) {
    val ble = AtmotubeBleManager(context, scope)
    private val historySync = HistorySync(context, ble, store)
    private val alerts = AirAlerts(context)
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

    private val _status = MutableStateFlow(LinkStatus.NO_DEVICE)
    val status: StateFlow<LinkStatus> = _status.asStateFlow()

    private val _live = MutableStateFlow(LiveSnapshot())
    val live: StateFlow<LiveSnapshot> = _live.asStateFlow()

    /** Whether the newest reading still stands for the air right now, see [readingIsCurrent]. */
    fun readingsCurrent(now: Long = System.currentTimeMillis()): Boolean = readingIsCurrent(
        connected = _status.value == LinkStatus.CONNECTED,
        listening = _status.value == LinkStatus.LISTENING,
        updatedAt = _live.value.updatedAt,
        now = now,
    )

    private val _hourlyPm = MutableStateFlow<HourlyPm?>(null)
    val hourlyPm: StateFlow<HourlyPm?> = _hourlyPm.asStateFlow()

    private val _history = MutableStateFlow(HistoryState())
    val history: StateFlow<HistoryState> = _history.asStateFlow()

    private val _config = MutableStateFlow(DeviceConfigState())
    val config: StateFlow<DeviceConfigState> = _config.asStateFlow()

    private val _pmMeasuring = MutableStateFlow(false)
    val pmMeasuring: StateFlow<Boolean> = _pmMeasuring.asStateFlow()

    private val _bluetoothOn = MutableStateFlow(adapter?.isEnabled == true)
    val bluetoothOn: StateFlow<Boolean> = _bluetoothOn.asStateFlow()

    /** Last connection problem worth showing, cleared once connected. */
    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem.asStateFlow()

    private val _calibration = MutableStateFlow(CalibrationState())
    val calibration: StateFlow<CalibrationState> = _calibration.asStateFlow()

    private val _recorded = MutableSharedFlow<Map<Metric, Double?>>(extraBufferCapacity = 4)
    /** Each live sample as it is stored, one per recording interval, for the Home Assistant bridge. */
    val recorded: SharedFlow<Map<Metric, Double?>> = _recorded.asSharedFlow()

    private val _advanced = MutableStateFlow(AdvancedState())
    val advanced: StateFlow<AdvancedState> = _advanced.asStateFlow()

    /** Recent usable CO2 readings, for the calibration steadiness check. */
    private val _co2Samples = MutableStateFlow<List<Co2Sample>>(emptyList())
    val co2Samples: StateFlow<List<Co2Sample>> = _co2Samples.asStateFlow()

    private val _connectedSince = MutableStateFlow<Long?>(null)
    val connectedSince: StateFlow<Long?> = _connectedSince.asStateFlow()

    val firmwareVersion get() = ble.firmwareVersion
    val log get() = ble.log

    private enum class Phase { OFF, DIRECT, WAITING, LINKED, LINK_LOST, LISTENING }

    private var phase = Phase.OFF
    private var pendingUserDevice: BluetoothDevice? = null
    private var reconnectJob: Job? = null
    private var fallbackScanJob: Job? = null
    private var backoffStep = 0
    private var directStartedAt = 0L
    private var started = false

    private var pmTracker = PmTracker.decode(settings.pmHold)
    /** Alert levels after hysteresis, see [alertLevel]. The screens show the plain level. */
    private var previousLevels: Map<Pollutant, AirLevel> = emptyMap()
    private var previousCuts: Map<Pollutant, BandCuts> = emptyMap()
    private var previousAlertEnabled: Map<Pollutant, Boolean> = emptyMap()
    private var lastWidgetEncoded: String? = null
    private var lastWidgetAt = 0L
    /** What the widget's status line says now: live or not. Null until it is first drawn. */
    private var widgetCurrent: Boolean? = null
    private val recorder = Recorder()
    private var historyJob: Job? = null
    private var lastPruneAt = 0L
    private var pmMeasureJob: Job? = null
    private var updating = false

    /** Firmware updates. The updater closes the normal link while it installs. */
    val firmware = FirmwareUpdater(
        context = context,
        scope = scope,
        shell = { command -> ble.execShell(command, quiet = true).takeIf { it.ok }?.output },
        currentFirmware = { ble.firmwareVersion.value },
        pauseLink = {
            updating = true
            evaluate()
            settings.device.value?.address?.let { remoteDevice(it) }
        },
        resumeLink = {
            updating = false
            clockCheckedAt = 0L
            evaluate()
        },
        log = { ble.addLog(it) },
    )

    /** Starts watching Bluetooth and settings. Safe to call more than once. */
    fun start() {
        if (started) return
        started = true
        registerBluetoothReceiver()

        scope.launch { ble.link.collect { onLink(it) } }
        scope.launch { ble.dataPackets.collect { onData(it) } }
        scope.launch { ble.pmPackets.collect { onPm(it) } }
        scope.launch {
            ble.gpsPackets.collect { gps ->
                // A position with a fix is stored with the sample, for the exposure map.
                if (gpsHasFix(gps)) recorder.position(gps.latitude, gps.longitude)
                _live.update { it.copy(gps = gps, updatedAt = System.currentTimeMillis()) }
            }
        }
        scope.launch {
            ble.historyReady.collect {
                _history.update { it.copy(pending = true) }
                if (settings.autoSyncHistory.value) syncHistory(auto = true)
            }
        }
        scope.launch {
            combine(settings.device, settings.wantConnected, settings.autoReconnect, _bluetoothOn, settings.passiveMode) { d, w, a, b, p ->
                listOf(d, w, a, b, p)
            }
                .distinctUntilChanged()
                .collect { evaluate() }
        }
        scope.launch {
            combine(settings.profile, settings.widgetPollutants) { _, _ -> }.collect {
                lastWidgetEncoded = null
                afterSnapshotChange(force = true)
            }
        }
        // Recording, the hourly PM average and a watchdog that restarts a stalled connection.
        scope.launch {
            while (isActive) {
                delay(RECORD_INTERVAL_MS)
                recorder.flush()?.let {
                    store.insert(listOf(it))
                    _recorded.tryEmit(it.values)
                }
                refreshHourlyPm()
                watchdog()
                refreshWidgetFreshness()
                // The service keeps this process alive for weeks, so prune here, not only at start.
                if (System.currentTimeMillis() - lastPruneAt > DAY_MS) pruneOldSamples()
            }
        }
        // A lost link is no longer live on the widget, without waiting for the next reading.
        scope.launch { _status.collect { refreshWidgetFreshness() } }
        // Shortening the retention applies right away.
        scope.launch { settings.retentionDays.drop(1).collect { pruneOldSamples() } }
        // A new listening period starts with the next look.
        scope.launch {
            settings.passivePeriodS.drop(1).collect {
                if (phase == Phase.LISTENING) settings.device.value?.address?.let { startListening(it) }
            }
        }
    }

    // ---- User actions -------------------------------------------------------------------------

    /** Connects to a device picked from the scan list and remembers it. */
    fun connectTo(device: BluetoothDevice, name: String) {
        if (updating) return
        val switching = settings.device.value?.address?.let { it != device.address } == true
        if (switching) resetForNewDevice()
        restartWith(device)
        settings.saveDevice(device.address, name)
        if (settings.wantConnected.value) evaluate() else settings.setWantConnected(true)
        ConnectionService.start(context)
    }

    /** Connects to the saved device again. */
    fun reconnect() {
        if (updating) return
        val address = settings.device.value?.address ?: return
        // A tap means the user is waiting, so try a direct connection first.
        restartWith(remoteDevice(address))
        if (settings.wantConnected.value) evaluate() else settings.setWantConnected(true)
        ConnectionService.start(context)
    }

    /** Drops any attempt in progress so the next [evaluate] starts a direct one with [device]. */
    private fun restartWith(device: BluetoothDevice?) {
        reconnectJob?.cancel()
        stopFallbackScan()
        stopListening()
        if (phase != Phase.OFF) {
            val linked = phase != Phase.LISTENING
            phase = Phase.OFF
            if (linked) ble.disconnectNow()
        }
        pendingUserDevice = device
        backoffStep = 0
        _problem.value = null
    }

    /** True while new firmware is being installed; the link is not the user's to change then. */
    val updatingFirmware: Boolean get() = updating

    fun disconnect() {
        if (updating) return
        settings.setWantConnected(false)
    }

    fun forget() {
        if (updating) return
        settings.setWantConnected(false)
        resetForNewDevice()
        settings.forgetDevice()
    }

    fun clearProblem() {
        _problem.value = null
    }

    fun permissionsChanged() = evaluate()

    fun syncHistory(auto: Boolean = false) {
        if (historyJob?.isActive == true || _status.value != LinkStatus.CONNECTED) return
        historyJob = scope.launch {
            if (auto) delay(3_000)
            _history.update { it.copy(syncing = true, progress = null) }
            // New records are stamped with the device clock, so fix it before reading more.
            syncDeviceClock()
            val result = historySync.sync { p -> _history.update { it.copy(progress = p) } }
            if (result !is HistoryResult.Failed) settings.setLastHistorySync(System.currentTimeMillis())
            _history.update {
                it.copy(syncing = false, progress = null, lastResult = result, pending = it.pending && result is HistoryResult.Failed)
            }
        }
    }

    fun refreshDeviceConfig() {
        if (_status.value != LinkStatus.CONNECTED || _config.value.busy) return
        _config.update { it.copy(busy = true, message = null) }
        scope.launch {
            val pm = ble.execShell("pm", arrayOf("status"))
            val gnss = ble.execShell("gnss", arrayOf("status"))
            _config.update { current ->
                val pmStatus = if (pm.ok) parsePmStatus(pm.output) else current.pm
                val gnssStatus = if (gnss.ok) parseGnssStatus(gnss.output) else current.gnss
                current.copy(
                    busy = false,
                    pm = pmStatus,
                    gnss = gnssStatus,
                    message = when {
                        !pm.ok -> pm.output
                        pmStatus == null -> text(R.string.controller_pm_settings_unread)
                        !gnss.ok -> gnss.output
                        gnssStatus == null -> text(R.string.controller_gps_settings_unread)
                        else -> null
                    },
                )
            }
        }
    }

    fun setPmMode(mode: PmMode, whileCharging: Boolean) = runConfig {
        ble.execShell("pm", arrayOf("mode") + pmModeArgs(mode, whileCharging)).let { it.ok to it.output }
    }

    fun setGnssMode(mode: GnssMode) = runConfig {
        val result = ble.execShell("gnss", arrayOf("mode") + gnssModeArg(mode))
        if (result.ok && mode == GnssMode.TIMER) {
            val minutes = _config.value.gnss?.let { gnssTimerEditor(it) } ?: 10
            ble.execShell("gnss", arrayOf("timer") + gnssTimerArg(minutes)).let { it.ok to it.output }
        } else {
            result.ok to result.output
        }
    }

    fun setGnssTimer(minutes: Int) = runConfig {
        ble.execShell("gnss", arrayOf("timer") + gnssTimerArg(minutes)).let { it.ok to it.output }
    }

    /** Runs the PM sensor for one measurement when it is in interval or on-demand mode. */
    fun measurePmNow() {
        if (_status.value != LinkStatus.CONNECTED || _pmMeasuring.value) return
        _pmMeasuring.value = true
        pmMeasureJob = scope.launch {
            val result = ble.execShell("pm", arrayOf("keepalive", "30"))
            if (!result.ok) {
                _pmMeasuring.value = false
                _problem.value = text(R.string.controller_pm_start_failed)
                return@launch
            }
            delay(35_000)
            _pmMeasuring.value = false
        }
    }

    // ---- Calibration --------------------------------------------------------------------------

    fun readClimateOffsets() = runCalibration {
        val result = ble.execShell("calibration")
        val offsets = if (result.ok) parseClimateOffsets(result.output) else null
        _calibration.update { if (offsets != null) it.copy(offsets = offsets) else it }
        when {
            !result.ok -> result.output
            offsets == null -> text(R.string.controller_offsets_unread, result.output.trim())
            else -> null
        }
    }

    fun setClimateOffsets(offsets: ClimateOffsets) = runCalibration {
        val result = ble.execShell("calibration", climateOffsetArgs(offsets))
        if (result.ok && isShellOk(result.output)) {
            val read = ble.execShell("calibration", quiet = true)
            val stored = if (read.ok) parseClimateOffsets(read.output) else null
            _calibration.update { it.copy(offsets = stored ?: offsets) }
            text(R.string.controller_offsets_saved)
        } else {
            text(R.string.controller_offsets_refused, result.output.trim())
        }
    }

    /**
     * Forced recalibration: the device takes the air it is in now as [ppm]. [readBefore] is the
     * steady reading the sensor had going in, kept to show how far the readings moved.
     */
    fun calibrateCo2(ppm: Int, readBefore: Int? = null) = runCalibration {
        val args = co2CalibrationArgs(ppm)
        val result = ble.execShell("calibration_co2", args)
        val attempt = co2Attempt(System.currentTimeMillis(), args[0].toInt(), readBefore, result.answered, result.ok, result.output)
        // The steady window starts over whatever the answer: after a correction the earlier
        // readings no longer count, and the sensor was seen restarting after a refused attempt.
        _co2Samples.value = emptyList()
        _calibration.update { it.copy(co2Attempt = attempt) }
        when (attempt) {
            is Co2Attempt.Accepted -> text(R.string.controller_co2_calibrated, attempt.ppm)
            is Co2Attempt.Refused -> text(R.string.controller_calibration_refused, attempt.reply)
            is Co2Attempt.Unanswered -> text(R.string.controller_no_answer, attempt.error)
        }
    }

    fun clearCalibrationMessage() = _calibration.update { it.copy(message = null) }

    private fun runCalibration(block: suspend () -> String?) {
        if (_status.value != LinkStatus.CONNECTED || _calibration.value.busy) return
        _calibration.update { it.copy(busy = true, message = null) }
        scope.launch {
            val message = block()
            _calibration.update { it.copy(busy = false, message = message) }
        }
    }

    // ---- Advanced settings --------------------------------------------------------------------

    fun refreshAdvanced() = runAdvanced {
        val replies = LinkedHashMap<String, String>()
        suspend fun read(command: String, vararg args: String): String? {
            val result = ble.execShell(command, arrayOf(*args), quiet = true)
            replies[(listOf(command) + args).joinToString(" ")] = result.output.trim().take(80)
            return result.output.takeIf { result.ok }
        }
        val interval = read("interval")?.let(::parseReadingInterval)
        val button = read("button", "mode")?.let(::parseButtonSetting)
        val voc = read("voc", "mode")?.let(::parseVocMode)
        val history = read("history", "mode")?.let(::parseHistoryMode)
        val battery = read("battery", "status")?.let(::parseBatteryHealth)
        val serial = read("identity")?.let(::parseSerial)
        val hardware = read("version", "hw")?.trim()?.takeIf { it.isNotEmpty() && it.length <= 40 && it != "err" }
        _advanced.update {
            it.copy(
                loaded = true,
                interval = interval,
                button = button,
                vocOn = voc,
                historyMode = history,
                battery = battery,
                serial = serial,
                hardware = hardware,
                replies = replies,
            )
        }
        null
    }

    fun setReadingInterval(value: ReadingInterval) = runAdvanced {
        val saved = sendSetting("interval", readingIntervalArgs(value))
        val stored = ble.execShell("interval", quiet = true).takeIf { it.ok }?.output?.let(::parseReadingInterval)
        if (stored != null) _advanced.update { it.copy(interval = stored) }
        saved ?: text(R.string.controller_interval_saved)
    }

    fun setButton(value: ButtonSetting) = runAdvanced {
        val saved = sendSetting("button", arrayOf("mode") + buttonSettingArgs(value))
        val stored = ble.execShell("button", arrayOf("mode"), quiet = true).takeIf { it.ok }?.output?.let(::parseButtonSetting)
        if (stored != null) _advanced.update { it.copy(button = stored) }
        saved ?: text(R.string.controller_button_saved)
    }

    fun setVocSensor(on: Boolean) = runAdvanced {
        val saved = sendSetting("voc", arrayOf("mode") + vocModeArgs(on))
        val stored = ble.execShell("voc", arrayOf("mode"), quiet = true).takeIf { it.ok }?.output?.let(::parseVocMode)
        if (stored != null) _advanced.update { it.copy(vocOn = stored) }
        saved ?: text(if (on) R.string.controller_voc_on else R.string.controller_voc_off)
    }

    fun setHistoryMode(value: HistoryMode) = runAdvanced {
        val saved = sendSetting("history", arrayOf("mode") + historyModeArgs(value))
        val stored = ble.execShell("history", arrayOf("mode"), quiet = true).takeIf { it.ok }?.output?.let(::parseHistoryMode)
        if (stored != null) _advanced.update { it.copy(historyMode = stored) }
        saved ?: text(R.string.controller_memory_saved)
    }

    fun cleanPmSensor() = runAdvanced {
        sendSetting("pm", arrayOf("clean")) ?: text(R.string.controller_cleaning_started)
    }

    fun clearAdvancedMessage() = _advanced.update { it.copy(message = null) }

    /** Sends a setter and returns null when the device said ok, else what to tell the user. */
    private suspend fun sendSetting(command: String, args: Array<String>): String? {
        val result = ble.execShell(command, args)
        return when {
            !result.ok -> result.output
            isShellOk(result.output) -> null
            else -> text(R.string.controller_change_refused, result.output.trim())
        }
    }

    private fun runAdvanced(block: suspend () -> String?) {
        if (_status.value != LinkStatus.CONNECTED || _advanced.value.busy) return
        _advanced.update { it.copy(busy = true, message = null) }
        scope.launch {
            val message = block()
            _advanced.update { it.copy(busy = false, message = message) }
        }
    }

    // ---- Connection state machine -------------------------------------------------------------

    private fun evaluate() {
        val device = settings.device.value
        when {
            device == null -> goIdle(LinkStatus.NO_DEVICE)
            updating -> goIdle(LinkStatus.UPDATING)
            !settings.wantConnected.value -> goIdle(LinkStatus.DISCONNECTED)
            adapter == null || !_bluetoothOn.value -> goIdle(LinkStatus.BLUETOOTH_OFF, disconnect = false)
            settings.passiveMode.value -> when {
                !hasScanPermission() -> goIdle(LinkStatus.NO_PERMISSION)
                phase == Phase.LISTENING -> publishStatus()
                else -> startListening(device.address)
            }
            !hasConnectPermission() -> goIdle(LinkStatus.NO_PERMISSION)
            else -> when (phase) {
                Phase.OFF -> startConnecting(device.address)
                Phase.LISTENING -> {
                    stopListening()
                    phase = Phase.OFF
                    recorderFlushAsync()
                    startConnecting(device.address)
                }
                Phase.DIRECT, Phase.WAITING, Phase.LINKED, Phase.LINK_LOST -> publishStatus()
            }
        }
    }

    private fun goIdle(status: LinkStatus, disconnect: Boolean = true) {
        reconnectJob?.cancel()
        stopFallbackScan()
        stopListening()
        val wasActive = phase != Phase.OFF
        val wasLinked = wasActive && phase != Phase.LISTENING
        phase = Phase.OFF
        pendingUserDevice = null
        if (disconnect && wasLinked) ble.disconnectNow()
        if (wasActive) recorderFlushAsync()
        _connectedSince.value = null
        _pmMeasuring.value = false
        _config.value = DeviceConfigState()
        _status.value = status
    }

    @SuppressLint("MissingPermission")
    private fun startConnecting(address: String) {
        reconnectJob?.cancel()
        val picked = pendingUserDevice?.takeIf { it.address == address }
        pendingUserDevice = null
        if (picked != null) {
            phase = Phase.DIRECT
            directStartedAt = System.currentTimeMillis()
            ble.connectNow(picked, reconnectOnLinkLoss = settings.autoReconnect.value)
        } else {
            val device = remoteDevice(address) ?: return goIdle(LinkStatus.BLUETOOTH_OFF, disconnect = false)
            phase = Phase.WAITING
            ble.connectWhenInRange(device)
            // Look once right away (the app may have just opened next to the device), then rarely.
            startFallbackScan(address, firstDelayMs = if (backoffStep == 0) 0L else FALLBACK_FIRST_DELAY_MS)
        }
        publishStatus()
    }

    private fun onLink(event: LinkEvent) {
        when (event) {
            LinkEvent.Idle -> Unit
            LinkEvent.Connecting, LinkEvent.Connected -> {
                if (phase == Phase.OFF || phase == Phase.LISTENING) return
                if (phase == Phase.WAITING) stopFallbackScan()
                publishStatus(connecting = true)
            }
            LinkEvent.Ready -> {
                if (phase == Phase.OFF || phase == Phase.LISTENING) {
                    // A connection the user no longer wants (disconnect raced the link coming up).
                    ble.disconnectNow()
                    return
                }
                phase = Phase.LINKED
                backoffStep = 0
                stopFallbackScan()
                _problem.value = null
                _connectedSince.value = System.currentTimeMillis()
                publishStatus()
                clockCheckedAt = 0L // a new link may follow a reset or a flat battery
                scope.launch { syncDeviceClock() }
                refreshDeviceConfig()
                val lastSync = settings.lastHistorySync.value
                if (settings.autoSyncHistory.value && System.currentTimeMillis() - lastSync > AUTO_SYNC_AFTER_MS) {
                    scope.launch {
                        delay(8_000) // let the firmware read and config refresh go first
                        syncHistory()
                    }
                }
            }
            LinkEvent.Disconnecting -> Unit
            is LinkEvent.Disconnected -> onDisconnected(event.reason)
            is LinkEvent.FailedToConnect -> onFailed(event.reason)
        }
    }

    private fun onDisconnected(reason: Int) {
        _connectedSince.value = null
        historyJob?.cancel()
        _history.update { it.copy(syncing = false, progress = null) }
        _pmMeasuring.value = false
        recorderFlushAsync()
        // REASON_SUCCESS only follows a disconnect this app asked for: the user's, or cancelling a
        // background wait to connect directly. Either way the next step is already in motion.
        if (reason == ConnectionObserver.REASON_SUCCESS || phase == Phase.OFF || phase == Phase.LISTENING) return

        // With auto-connect on, the Nordic manager keeps the connection open after a link loss
        // or a disconnect from the device side, and Android reconnects when it can.
        val autoReconnect = settings.autoReconnect.value
        val linkKeptOpen = autoReconnect &&
            (reason == ConnectionObserver.REASON_LINK_LOSS || reason == ConnectionObserver.REASON_TERMINATE_PEER_USER)
        when {
            linkKeptOpen -> {
                phase = Phase.LINK_LOST
                _problem.value = null
                startFallbackScan(settings.device.value?.address ?: return, firstDelayMs = FALLBACK_AFTER_LINK_LOSS_MS)
                publishStatus()
            }
            autoReconnect -> scheduleReconnect()
            else -> {
                _problem.value = text(R.string.controller_connection_lost)
                settings.setWantConnected(false)
            }
        }
    }

    private fun onFailed(reason: Int) {
        if (phase == Phase.OFF || phase == Phase.LISTENING) return
        if (reason == ConnectionObserver.REASON_NOT_SUPPORTED) {
            _problem.value = text(R.string.controller_not_atmotube)
            settings.setWantConnected(false)
            return
        }
        if (settings.autoReconnect.value) {
            scheduleReconnect()
        } else {
            _problem.value = text(R.string.controller_unreachable)
            settings.setWantConnected(false)
        }
    }

    /** Hands the device to background auto-connect after a short, growing pause. */
    private fun scheduleReconnect() {
        phase = Phase.WAITING
        publishStatus()
        reconnectJob?.cancel()
        val wait = BACKOFF_MS[backoffStep.coerceAtMost(BACKOFF_MS.lastIndex)]
        backoffStep++
        reconnectJob = scope.launch {
            delay(wait)
            if (phase != Phase.WAITING) return@launch
            val address = settings.device.value?.address ?: return@launch
            phase = Phase.OFF
            evaluate()
            if (phase == Phase.OFF) startConnecting(address)
        }
    }

    private fun watchdog() {
        if (updating) return
        if (!settings.wantConnected.value || settings.device.value == null || !_bluetoothOn.value) return
        val link = ble.link.value
        val idleLink = link is LinkEvent.Idle || link is LinkEvent.Disconnected || link is LinkEvent.FailedToConnect
        // A phase that expects activity but a manager that has none means a callback was missed.
        val directStalled = phase == Phase.DIRECT && idleLink && reconnectJob?.isActive != true &&
            System.currentTimeMillis() - directStartedAt > DIRECT_STALL_MS
        if (phase == Phase.OFF || directStalled) {
            phase = Phase.OFF
            evaluate()
        }
    }

    private fun publishStatus(connecting: Boolean = false) {
        _status.value = when (phase) {
            Phase.OFF -> _status.value
            Phase.LINKED -> if (ble.isReady) LinkStatus.CONNECTED else LinkStatus.CONNECTING
            Phase.DIRECT -> LinkStatus.CONNECTING
            Phase.WAITING -> if (connecting) LinkStatus.CONNECTING else LinkStatus.WAITING
            Phase.LINK_LOST -> if (connecting) LinkStatus.CONNECTING else LinkStatus.RECONNECTING
            Phase.LISTENING -> LinkStatus.LISTENING
        }
    }

    // ---- Listening without a connection ------------------------------------------------------

    private var listenJob: Job? = null
    private var listenScanning = false
    private var heardAt = 0L
    private var advertHandledAt = 0L

    private val _lastHeardAt = MutableStateFlow(0L)
    /** When the device's broadcast was last received in listen-only mode, or 0. */
    val lastHeardAt: StateFlow<Long> = _lastHeardAt.asStateFlow()

    private val listenCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = onAdvert(result)
        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { onAdvert(it) }
        override fun onScanFailed(errorCode: Int) {
            listenScanning = false
            ble.addLog(text(R.string.controller_log_listen_scan_failed, errorCode), LogLine.Kind.ERROR)
        }
    }

    /**
     * Drops any connection and reads the device's broadcasts instead.
     *
     * With a period, each look scans until the device is heard, then the radio rests until the
     * next one. Without, the scan stays on; Android turns a scan that runs past half an hour into
     * a passive one that reports nothing, so it is restarted before that.
     */
    private fun startListening(address: String) {
        reconnectJob?.cancel()
        stopFallbackScan()
        stopListening()
        if (phase != Phase.OFF && phase != Phase.LISTENING) {
            ble.disconnectNow()
            recorderFlushAsync()
        }
        historyJob?.cancel()
        pendingUserDevice = null
        phase = Phase.LISTENING
        backoffStep = 0
        _connectedSince.value = null
        _pmMeasuring.value = false
        _config.value = DeviceConfigState()
        _history.update { it.copy(syncing = false, progress = null) }
        _problem.value = null
        publishStatus()
        ble.addLog(text(R.string.controller_log_listening))

        val periodMs = settings.passivePeriodS.value * 1000L
        listenJob = scope.launch {
            while (isActive && phase == Phase.LISTENING) {
                val startedAt = System.currentTimeMillis()
                heardAt = 0L
                startListenScan(address, continuous = periodMs <= 0L)
                val limit = if (periodMs <= 0L) LISTEN_RESTART_MS else LISTEN_WINDOW_MS
                while (isActive && listenScanning && System.currentTimeMillis() - startedAt < limit) {
                    if (periodMs > 0L && heardAt >= startedAt) break
                    delay(500)
                }
                stopListenScan()
                // Android refuses an app that starts more than five scans in thirty seconds.
                val rest = (periodMs - (System.currentTimeMillis() - startedAt)).coerceAtLeast(LISTEN_MIN_REST_MS)
                delay(rest)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startListenScan(address: String, continuous: Boolean) {
        if (listenScanning || !hasScanPermission()) return
        val scanSettings = ScanSettings.Builder()
            // A short look can afford a wider scan window; a scan that never stops cannot.
            .setScanMode(if (continuous) ScanSettings.SCAN_MODE_LOW_POWER else ScanSettings.SCAN_MODE_BALANCED)
            .setReportDelay(0)
            .build()
        val filters = listOf(ScanFilter.Builder().setDeviceAddress(address).build())
        runCatching {
            BluetoothLeScannerCompat.getScanner().startScan(filters, scanSettings, listenCallback)
            listenScanning = true
        }.onFailure { ble.addLog(text(R.string.controller_log_listen_start_failed, it.message.toString()), LogLine.Kind.ERROR) }
    }

    @SuppressLint("MissingPermission")
    private fun stopListenScan() {
        if (!listenScanning) return
        listenScanning = false
        runCatching { BluetoothLeScannerCompat.getScanner().stopScan(listenCallback) }
    }

    private fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        stopListenScan()
    }

    private fun onAdvert(result: ScanResult) {
        if (phase != Phase.LISTENING) return
        if (result.device.address != settings.device.value?.address) return
        val manufacturerData = result.scanRecord?.manufacturerSpecificData ?: return
        val now = System.currentTimeMillis()
        if (now - advertHandledAt < ADVERT_MIN_INTERVAL_MS) return
        for (i in 0 until manufacturerData.size()) {
            val advert = parseAdvertisement(manufacturerData.valueAt(i) ?: continue, result.device.address) ?: continue
            advertHandledAt = now
            heardAt = now
            _lastHeardAt.value = now
            ble.noteFirmware(advert.firmware)
            onData(advert.reading)
            onPm(advert.pm)
            return
        }
    }

    // ---- Fallback scan -----------------------------------------------------------------------

    private val fallbackCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = onFallbackHit(result.device)
        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.firstOrNull()?.let { onFallbackHit(it.device) }
        }
    }
    private var fallbackScanning = false

    private fun startFallbackScan(address: String, firstDelayMs: Long = FALLBACK_FIRST_DELAY_MS) {
        stopFallbackScan()
        if (!hasScanPermission()) return
        fallbackScanJob = scope.launch {
            delay(firstDelayMs)
            var round = 0
            while (isActive && (phase == Phase.WAITING || phase == Phase.LINK_LOST)) {
                scanOnce(address)
                delay(FALLBACK_SCAN_MS)
                stopScanQuietly()
                round++
                delay(if (round < 3) FALLBACK_PERIOD_FIRST_MS else FALLBACK_PERIOD_MS)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun scanOnce(address: String) {
        if (fallbackScanning || !hasScanPermission()) return
        val settingsLowPower = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .setReportDelay(0)
            .build()
        val filters = listOf(ScanFilter.Builder().setDeviceAddress(address).build())
        runCatching {
            BluetoothLeScannerCompat.getScanner().startScan(filters, settingsLowPower, fallbackCallback)
            fallbackScanning = true
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScanQuietly() {
        if (!fallbackScanning) return
        fallbackScanning = false
        runCatching { BluetoothLeScannerCompat.getScanner().stopScan(fallbackCallback) }
    }

    private fun stopFallbackScan() {
        fallbackScanJob?.cancel()
        fallbackScanJob = null
        stopScanQuietly()
    }

    private fun onFallbackHit(device: BluetoothDevice) {
        if (phase != Phase.WAITING && phase != Phase.LINK_LOST) return
        val link = ble.link.value
        if (link == LinkEvent.Connecting || link == LinkEvent.Connected || link == LinkEvent.Ready) return
        stopFallbackScan()
        // The device is advertising, so background auto-connect should have caught it. Connect
        // directly with the device object from the scan, which carries the right address type.
        ble.addLog(text(R.string.controller_log_seen_nearby))
        ble.disconnectNow()
        phase = Phase.DIRECT
        directStartedAt = System.currentTimeMillis()
        ble.connectNow(device, reconnectOnLinkLoss = settings.autoReconnect.value)
        publishStatus()
    }

    // ---- Device clock -------------------------------------------------------------------------

    private var clockCheckedAt = 0L

    /**
     * Sets the device clock from the phone when it is off by more than half a minute. The device
     * stamps history with it; the vendor tools set it the same way after a firmware update.
     */
    private suspend fun syncDeviceClock() {
        val now = System.currentTimeMillis()
        if (now - clockCheckedAt < CLOCK_CHECK_INTERVAL_MS) return
        val read = ble.execShell("time", quiet = true)
        val deviceSeconds = if (read.ok) parseDeviceTime(read.output) else null
        if (!read.ok) return // not connected or shell not up yet; try again next time
        clockCheckedAt = now
        val phoneNow = System.currentTimeMillis()
        if (!deviceClockNeedsSet(deviceSeconds, phoneNow)) return
        val set = ble.execShell("time", deviceTimeArgs(phoneNow), quiet = true)
        if (set.ok && set.output.trim().equals("ok", ignoreCase = true)) {
            val drift = deviceSeconds?.let { text(R.string.controller_log_clock_drift, it - phoneNow / 1000) }
                ?: text(R.string.controller_log_clock_unreadable)
            ble.addLog(text(R.string.controller_log_clock_set, drift))
        } else {
            clockCheckedAt = 0L
            ble.addLog(text(R.string.controller_log_clock_failed, set.output.trim()), LogLine.Kind.ERROR)
        }
    }

    // ---- Packets ------------------------------------------------------------------------------

    private fun onData(reading: com.gztproject.airlibre.core.AtmotubeReading) {
        val now = System.currentTimeMillis()
        recorder.add(now, readingValues(reading, keepClimateWhileCharging = false), reading.errorFlags)
        val co2 = readingValues(reading, keepClimateWhileCharging = true)[Metric.CO2]
        if (co2 != null) {
            _co2Samples.update { samples ->
                (samples + Co2Sample(now, co2.toInt())).filter { now - it.at <= CO2_SAMPLE_KEEP_MS }
            }
        }
        _live.update { it.copy(reading = reading, updatedAt = now) }
        afterSnapshotChange()
    }

    private fun onPm(pm: com.gztproject.airlibre.core.AtmotubePmReading) {
        val now = System.currentTimeMillis()
        val next = pmTracker.accept(pm)
        if (next.held != pmTracker.held) settings.pmHold = next.encode()
        pmTracker = next
        if (pmIsLive(pm)) {
            _pmMeasuring.value = false
            pmMeasureJob?.cancel()
            recorder.add(now, pmValues(pm), null)
        }
        val view = pmTracker.display(pm)
        _live.update { it.copy(pm = view.reading, pmHeld = view.held, updatedAt = now) }
        afterSnapshotChange()
    }

    private fun afterSnapshotChange(force: Boolean = false) {
        val snapshot = _live.value
        if (!snapshot.hasData) return
        val profile = settings.profile.value

        val snapshots = pollutantSnapshots(snapshot.reading, snapshot.pm, profile.cuts)
        val previousForAlerts = Pollutant.entries.associateWith { pollutant ->
            val nowEnabled = profile.alerts[pollutant]?.enabled == true
            val wasEnabled = previousAlertEnabled[pollutant] == true
            if (nowEnabled && !wasEnabled) AirLevel.UNKNOWN else previousLevels[pollutant] ?: AirLevel.UNKNOWN
        }
        val current = Pollutant.entries.associateWith { pollutant ->
            val cuts = profile.cuts[pollutant] ?: defaultCuts(pollutant)
            // Edited limits start fresh, so a level held from the old ones does not linger.
            val held = if (cuts == previousCuts[pollutant]) previousForAlerts.getValue(pollutant) else AirLevel.UNKNOWN
            alertLevel(pollutant, held, snapshots[pollutant]?.value, cuts)
        }
        crossingAlerts(previousForAlerts, current, profile.alerts).forEach { pollutant ->
            val text = snapshots[pollutant]?.valueText ?: return@forEach
            alerts.notify(pollutant, current.getValue(pollutant), text)
        }
        recoveredAlerts(previousLevels, current, profile.alerts).forEach { alerts.cancel(it) }
        previousLevels = current
        previousCuts = profile.cuts
        previousAlertEnabled = profile.alerts.mapValues { it.value.enabled }

        val now = System.currentTimeMillis()
        val lines = widgetLines(
            settings.widgetPollutants.value,
            snapshot.reading,
            snapshot.pm,
            profile.cuts,
            _hourlyPm.value,
            ResourcePhrasebook(context.resources),
            pmHeld = snapshot.pmHeld,
        )
        val encoded = encodeWidgetLines(lines)
        val changed = encoded != lastWidgetEncoded
        if (force || (changed && now - lastWidgetAt > WIDGET_MIN_INTERVAL_MS) || now - lastWidgetAt > WIDGET_REFRESH_MS) {
            lastWidgetEncoded = encoded
            lastWidgetAt = now
            val current = readingsCurrent(now)
            widgetCurrent = current
            // The time shown is the reading's own: a settings change draws old readings again too.
            AirWidgetProvider.publish(context, lines, snapshot.updatedAt.takeIf { it > 0L } ?: now, current)
        }
    }

    /** The widget's lines are kept as text, so a change of language needs them written again. */
    fun languageChanged() {
        if (_live.value.hasData) afterSnapshotChange(force = true) else AirWidgetProvider.refresh(context, readingsCurrent())
    }

    private fun text(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    /**
     * Draws the widget again when its status line stops or starts being true. The widget is
     * otherwise drawn only when a reading arrives, so without this it would keep saying "Live"
     * after the link drops or the device goes quiet.
     */
    private fun refreshWidgetFreshness() {
        val current = readingsCurrent()
        if (current == widgetCurrent) return
        widgetCurrent = current
        AirWidgetProvider.refresh(context, current)
    }

    private suspend fun refreshHourlyPm() {
        val (avg, coverage) = store.hourlyPm(System.currentTimeMillis())
        _hourlyPm.value = if (avg != null && coverage >= HOURLY_MIN_COVERAGE) {
            HourlyPm(
                pm1 = avg.pm1.takeIf { it < 6000 },
                pm25 = avg.pm25,
                pm10 = avg.pm10.takeIf { it < 6000 },
            )
        } else {
            null
        }
    }

    private suspend fun pruneOldSamples() {
        val now = System.currentTimeMillis()
        lastPruneAt = now
        store.prune(now - settings.retentionDays.value * DAY_MS)
    }

    private fun recorderFlushAsync() {
        val row = recorder.flush() ?: return
        scope.launch { store.insert(listOf(row)) }
    }

    private fun resetForNewDevice() {
        pmTracker = PmTracker()
        settings.pmHold = null
        _live.value = LiveSnapshot()
        _hourlyPm.value = null
        _history.value = HistoryState()
        _calibration.value = CalibrationState()
        _advanced.value = AdvancedState()
        _co2Samples.value = emptyList()
        previousLevels = emptyMap()
        Pollutant.entries.forEach { alerts.cancel(it) }
    }

    private fun runConfig(block: suspend () -> Pair<Boolean, String>) {
        if (_status.value != LinkStatus.CONNECTED || _config.value.busy) return
        _config.update { it.copy(busy = true, message = null) }
        scope.launch {
            val (ok, output) = block()
            _config.update { it.copy(busy = false, message = if (ok) null else output) }
            if (ok) refreshDeviceConfig()
        }
    }

    // ---- Platform helpers ---------------------------------------------------------------------

    private fun registerBluetoothReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                when (state) {
                    BluetoothAdapter.STATE_ON -> {
                        phase = Phase.OFF
                        backoffStep = 0
                        _bluetoothOn.value = true
                    }
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                        // The stack closes every connection; start over when it comes back.
                        phase = Phase.OFF
                        _bluetoothOn.value = false
                        evaluate()
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun remoteDevice(address: String): BluetoothDevice? =
        runCatching { adapter?.getRemoteDevice(address) }.getOrNull()

    fun hasConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || granted(Manifest.permission.BLUETOOTH_CONNECT)

    fun hasScanPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            granted(Manifest.permission.BLUETOOTH_SCAN)
        } else {
            granted(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Averages packets into one stored row per [RECORD_INTERVAL_MS]. */
    private class Recorder {
        private val sums = HashMap<Metric, Double>()
        private val counts = HashMap<Metric, Int>()
        private var lastAt = 0L
        private var flags: Int? = null
        private var latitude: Double? = null
        private var longitude: Double? = null

        /** The newest position; it goes into the next row and is not carried further. */
        @Synchronized
        fun position(lat: Double, lon: Double) {
            latitude = lat
            longitude = lon
        }

        @Synchronized
        fun add(at: Long, values: Map<Metric, Double?>, newFlags: Int?) {
            for ((metric, value) in values) {
                if (value == null || !value.isFinite()) continue
                sums[metric] = (sums[metric] ?: 0.0) + value
                counts[metric] = (counts[metric] ?: 0) + 1
            }
            lastAt = at
            if (newFlags != null) flags = newFlags
        }

        @Synchronized
        fun flush(): SampleRow? {
            if (counts.isEmpty()) return null
            val values = counts.mapValues { (metric, count) -> sums.getValue(metric) / count }
            val row = SampleRow(lastAt, SampleSource.LIVE, values, flags, latitude, longitude)
            sums.clear()
            counts.clear()
            latitude = null
            longitude = null
            return row
        }
    }

    companion object {
        const val RECORD_INTERVAL_MS = 30_000L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val AUTO_SYNC_AFTER_MS = 15L * 60L * 1000L
        private const val WIDGET_MIN_INTERVAL_MS = 30_000L
        private const val CO2_SAMPLE_KEEP_MS = 10L * 60L * 1000L
        private const val CLOCK_CHECK_INTERVAL_MS = 10L * 60L * 1000L
        private const val WIDGET_REFRESH_MS = 5L * 60L * 1000L
        private const val HOURLY_MIN_COVERAGE = 0.75
        private val BACKOFF_MS = longArrayOf(2_000, 5_000, 15_000, 30_000, 60_000)
        private const val FALLBACK_FIRST_DELAY_MS = 20_000L
        private const val FALLBACK_AFTER_LINK_LOSS_MS = 2L * 60L * 1000L
        private const val FALLBACK_SCAN_MS = 15_000L
        private const val FALLBACK_PERIOD_FIRST_MS = 60_000L
        private const val FALLBACK_PERIOD_MS = 5L * 60L * 1000L
        private const val DIRECT_STALL_MS = 90_000L
        private const val LISTEN_WINDOW_MS = 20_000L
        private const val LISTEN_RESTART_MS = 25L * 60L * 1000L
        private const val LISTEN_MIN_REST_MS = 7_000L
        private const val ADVERT_MIN_INTERVAL_MS = 2_000L
    }
}
