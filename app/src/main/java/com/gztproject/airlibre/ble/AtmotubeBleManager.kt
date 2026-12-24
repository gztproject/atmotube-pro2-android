package com.gztproject.airlibre.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.content.Context
import android.util.Log
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.AtmotubeGpsReading
import com.gztproject.airlibre.core.AtmotubePmReading
import com.gztproject.airlibre.core.AtmotubeReading
import com.gztproject.airlibre.core.checkFwNew
import com.gztproject.airlibre.core.parseFirmwareVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import no.nordicsemi.android.ble.BleManager
import no.nordicsemi.android.ble.ConnectionPriorityRequest
import no.nordicsemi.android.ble.observer.ConnectionObserver
import no.nordicsemi.android.mcumgr.McuMgrTransport
import no.nordicsemi.android.mcumgr.ble.McuMgrBleTransport
import no.nordicsemi.android.mcumgr.exception.McuMgrErrorException
import no.nordicsemi.android.mcumgr.managers.ShellManager
import java.util.UUID

/** Raw link state from the Nordic manager. The controller turns it into what the user sees. */
sealed interface LinkEvent {
    data object Idle : LinkEvent
    data object Connecting : LinkEvent
    data object Connected : LinkEvent
    data object Ready : LinkEvent
    data object Disconnecting : LinkEvent
    /** [reason] is a [ConnectionObserver] REASON_* constant. */
    data class Disconnected(val reason: Int) : LinkEvent
    data class FailedToConnect(val reason: Int) : LinkEvent
}

/**
 * [answered] is true when the device replied at all, also with an error. When it is false no reply
 * arrived, so a command that changes something may or may not have run.
 */
data class ShellResult(val ok: Boolean, val output: String, val answered: Boolean = ok)

data class LogLine(val time: Long, val text: String, val kind: Kind) {
    enum class Kind { COMMAND, RESPONSE, ERROR, INFO }
}

/**
 * GATT client for one Atmotube PRO 2.
 *
 * Packets go out on [SharedFlow]s instead of StateFlows. The proof of concept used StateFlows,
 * which drop a packet that equals the previous one, so steady readings were missing from
 * averages.
 */
class AtmotubeBleManager(
    context: Context,
    private val scope: CoroutineScope,
) : BleManager(context) {

    private var dataCharacteristic: BluetoothGattCharacteristic? = null
    private var pmCharacteristic: BluetoothGattCharacteristic? = null
    private var gpsCharacteristic: BluetoothGattCharacteristic? = null
    private var historyCharacteristic: BluetoothGattCharacteristic? = null

    private val _link = MutableStateFlow<LinkEvent>(LinkEvent.Idle)
    val link: StateFlow<LinkEvent> = _link.asStateFlow()

    private val _data = packets<AtmotubeReading>()
    val dataPackets: SharedFlow<AtmotubeReading> = _data.asSharedFlow()

    private val _pm = packets<AtmotubePmReading>()
    val pmPackets: SharedFlow<AtmotubePmReading> = _pm.asSharedFlow()

    private val _gps = packets<AtmotubeGpsReading>()
    val gpsPackets: SharedFlow<AtmotubeGpsReading> = _gps.asSharedFlow()

    /** Emits when the device says new history is waiting. */
    private val _historyReady = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val historyReady: SharedFlow<Unit> = _historyReady.asSharedFlow()

    private val _firmwareVersion = MutableStateFlow<String?>(null)
    val firmwareVersion: StateFlow<String?> = _firmwareVersion.asStateFlow()

    /** Null until the firmware version is known. Shown for information; PM decoding no longer needs it. */
    private val _isNewPmFormat = MutableStateFlow<Boolean?>(null)
    val isNewPmFormat: StateFlow<Boolean?> = _isNewPmFormat.asStateFlow()

    private val _log = MutableStateFlow<List<LogLine>>(emptyList())
    val log: StateFlow<List<LogLine>> = _log.asStateFlow()

    @Volatile private var transport: McuMgrBleTransport? = null
    private val shellLock = Mutex()
    private var firmwareJob: Job? = null

    init {
        connectionObserver = object : ConnectionObserver {
            override fun onDeviceConnecting(device: BluetoothDevice) {
                _link.value = LinkEvent.Connecting
            }

            override fun onDeviceConnected(device: BluetoothDevice) {
                _link.value = LinkEvent.Connected
            }

            override fun onDeviceFailedToConnect(device: BluetoothDevice, reason: Int) {
                _link.value = LinkEvent.FailedToConnect(reason)
            }

            override fun onDeviceReady(device: BluetoothDevice) {
                _link.value = LinkEvent.Ready
                fetchFirmwareVersion()
            }

            override fun onDeviceDisconnecting(device: BluetoothDevice) {
                _link.value = LinkEvent.Disconnecting
            }

            override fun onDeviceDisconnected(device: BluetoothDevice, reason: Int) {
                releaseTransport()
                _link.value = LinkEvent.Disconnected(reason)
            }
        }
    }

    override fun getMinLogPriority(): Int = Log.WARN

    override fun log(priority: Int, message: String) {
        if (priority >= Log.WARN) Log.println(priority, TAG, message)
    }

    override fun isRequiredServiceSupported(gatt: BluetoothGatt): Boolean {
        val service = gatt.getService(DATA_SERVICE_UUID) ?: return false
        dataCharacteristic = service.getCharacteristic(DATA_CHAR_UUID)
        pmCharacteristic = service.getCharacteristic(PM_CHAR_UUID)
        gpsCharacteristic = service.getCharacteristic(GPS_CHAR_UUID)
        historyCharacteristic = service.getCharacteristic(HISTORY_CHAR_UUID)
        return dataCharacteristic != null
    }

    override fun initialize() {
        requestMtu(PREFERRED_MTU).enqueue()

        setNotificationCallback(dataCharacteristic).with { device, data ->
            val reading = data.value?.let { AtmotubeReading.parse(it, device.address) } ?: return@with
            _data.tryEmit(reading)
        }
        enableNotifications(dataCharacteristic).enqueue()

        pmCharacteristic?.let { characteristic ->
            setNotificationCallback(characteristic).with { _, data ->
                val pm = data.value?.let { AtmotubeReading.parsePm(it) } ?: return@with
                _pm.tryEmit(pm)
            }
            enableNotifications(characteristic).enqueue()
        }

        gpsCharacteristic?.let { characteristic ->
            setNotificationCallback(characteristic).with { _, data ->
                val gps = data.value?.let { AtmotubeGpsReading.fromBytes(it) } ?: return@with
                _gps.tryEmit(gps)
            }
            enableNotifications(characteristic).enqueue()
        }

        historyCharacteristic?.let { characteristic ->
            setNotificationCallback(characteristic).with { _, _ -> _historyReady.tryEmit(Unit) }
            enableNotifications(characteristic).enqueue()
        }

        // The sensors notify every few seconds, so a long connection interval saves battery on
        // both ends. History downloads raise it again with [setFastLink].
        requestConnectionPriority(ConnectionPriorityRequest.CONNECTION_PRIORITY_LOW_POWER).enqueue()

        bluetoothDevice?.let { device ->
            releaseTransport()
            transport = McuMgrBleTransport(context, device).apply { setInitialMtu(PREFERRED_MTU) }
        }
    }

    override fun onServicesInvalidated() {
        dataCharacteristic = null
        pmCharacteristic = null
        gpsCharacteristic = null
        historyCharacteristic = null
        releaseTransport()
    }

    /**
     * Connects to a device the user picked or that was just seen advertising. The first attempt is
     * direct and quick. With [reconnectOnLinkLoss], Android keeps the device on its auto-connect
     * list afterwards and restores the link by itself when it comes back in range.
     */
    fun connectNow(device: BluetoothDevice, reconnectOnLinkLoss: Boolean) {
        resetSessionState()
        connect(device)
            .useAutoConnect(reconnectOnLinkLoss)
            .retry(RETRY_COUNT, RETRY_DELAY_MS)
            .timeout(DIRECT_CONNECT_TIMEOUT_MS)
            .enqueue()
    }

    /**
     * Waits for the device in the background. Android's Bluetooth controller watches for it
     * with hardware filtering and connects when it appears, so the app does no scanning and the
     * phone uses next to no power while it waits. There is no timeout.
     */
    fun connectWhenInRange(device: BluetoothDevice) {
        resetSessionState()
        connect(device)
            .useAutoConnect(true, false)
            .enqueue()
    }

    fun disconnectNow() {
        disconnect().enqueue()
    }

    fun transport(): McuMgrTransport? = transport

    /** Raises the link speed for a history download, or returns it to low power. */
    fun setFastLink(fast: Boolean) {
        if (!isReady) return
        val priority = if (fast) {
            ConnectionPriorityRequest.CONNECTION_PRIORITY_HIGH
        } else {
            ConnectionPriorityRequest.CONNECTION_PRIORITY_LOW_POWER
        }
        requestConnectionPriority(priority).enqueue()
    }

    fun sendShellCommand(command: String) {
        val parts = command.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return
        scope.launch { execShell(parts[0], parts.drop(1).toTypedArray()) }
    }

    /** Runs one shell command. Commands run one at a time; a blocked call can be cancelled. */
    suspend fun execShell(command: String, args: Array<String> = emptyArray(), quiet: Boolean = false): ShellResult {
        val current = transport ?: return ShellResult(false, context.getString(R.string.ble_not_connected))
        return shellLock.withLock {
            val shown = (listOf(command) + args).joinToString(" ")
            if (!quiet) addLog(shown, LogLine.Kind.COMMAND)
            try {
                val response = runInterruptible(Dispatchers.IO) {
                    ShellManager(current).exec(command, args, SHELL_TIMEOUT_MS)
                }
                if (response.ret == 0) {
                    if (!quiet) addLog(response.o?.trim().orEmpty().ifEmpty { context.getString(R.string.ble_log_ok) }, LogLine.Kind.RESPONSE)
                    ShellResult(true, response.o.orEmpty())
                } else {
                    addLog(context.getString(R.string.ble_log_error, shown, response.ret), LogLine.Kind.ERROR)
                    ShellResult(false, context.getString(R.string.ble_error_code, response.ret), answered = true)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                addLog("$shown: ${e.message ?: e.javaClass.simpleName}", LogLine.Kind.ERROR)
                ShellResult(false, e.message ?: context.getString(R.string.ble_command_failed), answered = e is McuMgrErrorException)
            }
        }
    }

    fun addLog(text: String, kind: LogLine.Kind = LogLine.Kind.INFO) {
        _log.update { (listOf(LogLine(System.currentTimeMillis(), text, kind)) + it).take(MAX_LOG) }
    }

    fun clearLog() {
        _log.value = emptyList()
    }

    /** Reads the firmware version, retrying while the shell transport comes up. */
    private fun fetchFirmwareVersion() {
        firmwareJob?.cancel()
        firmwareJob = scope.launch {
            for (attempt in 0 until FIRMWARE_READ_TRIES) {
                if (!isReady) return@launch
                val result = execShell("version", arrayOf("app"), quiet = true)
                val fw = if (result.ok) parseFirmwareVersion(result.output) else null
                if (fw != null) {
                    _firmwareVersion.value = fw
                    _isNewPmFormat.value = checkFwNew(PM_NEW_FORMAT_FW.first, PM_NEW_FORMAT_FW.second, PM_NEW_FORMAT_FW.third, fw)
                    addLog(context.getString(R.string.ble_log_firmware, fw))
                    return@launch
                }
                delay((2_000L * (attempt + 1)).coerceAtMost(8_000L))
            }
            addLog(context.getString(R.string.ble_log_no_firmware_version), LogLine.Kind.ERROR)
        }
    }

    /** Firmware version learned from the device's broadcast, when there is no connection to ask. */
    fun noteFirmware(fw: String) {
        if (_firmwareVersion.value == fw) return
        _firmwareVersion.value = fw
        _isNewPmFormat.value = checkFwNew(PM_NEW_FORMAT_FW.first, PM_NEW_FORMAT_FW.second, PM_NEW_FORMAT_FW.third, fw)
    }

    private fun resetSessionState() {
        _firmwareVersion.value = null
        _isNewPmFormat.value = null
    }

    private fun releaseTransport() {
        firmwareJob?.cancel()
        val old = transport ?: return
        transport = null
        runCatching {
            old.release()
            old.close()
        }
    }

    private fun <T> packets() = MutableSharedFlow<T>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    companion object {
        private const val TAG = "AtmotubeBle"
        val DATA_SERVICE_UUID: UUID = UUID.fromString("BDA3C091-E5E0-4DAC-8170-7FCEF187A1D0")
        val DATA_CHAR_UUID: UUID = UUID.fromString("BDA3C092-E5E0-4DAC-8170-7FCEF187A1D0")
        val PM_CHAR_UUID: UUID = UUID.fromString("BDA3C093-E5E0-4DAC-8170-7FCEF187A1D0")
        val GPS_CHAR_UUID: UUID = UUID.fromString("BDA3C094-E5E0-4DAC-8170-7FCEF187A1D0")
        val HISTORY_CHAR_UUID: UUID = UUID.fromString("BDA3C095-E5E0-4DAC-8170-7FCEF187A1D0")

        // Both this connection and the McuMgr shell/history transport negotiate their own MTU on
        // one physical link, so they ask for the same value. 498 is two full Data Length
        // Extension packets of payload.
        private const val PREFERRED_MTU = 498
        private val PM_NEW_FORMAT_FW = Triple(3, 0, 17)

        /** About a minute in all: the shell can be slow to answer right after the device restarts. */
        private const val FIRMWARE_READ_TRIES = 10
        private const val RETRY_COUNT = 2
        private const val RETRY_DELAY_MS = 300
        private const val DIRECT_CONNECT_TIMEOUT_MS = 20_000L
        private const val SHELL_TIMEOUT_MS = 10_000L
        private const val MAX_LOG = 200
    }
}
