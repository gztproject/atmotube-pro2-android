package com.gztproject.airlibre.ota

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import com.gztproject.airlibre.R
import com.gztproject.airlibre.core.Firmware
import com.gztproject.airlibre.core.FirmwareImageInfo
import com.gztproject.airlibre.core.inspectFirmwareImage
import com.gztproject.airlibre.core.parseDeviceMac
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import no.nordicsemi.android.mcumgr.ble.McuMgrBleTransport
import no.nordicsemi.android.mcumgr.dfu.FirmwareUpgradeCallback
import no.nordicsemi.android.mcumgr.dfu.FirmwareUpgradeController
import no.nordicsemi.android.mcumgr.dfu.mcuboot.FirmwareUpgradeManager
import no.nordicsemi.android.mcumgr.exception.McuMgrException
import no.nordicsemi.android.mcumgr.managers.ImageManager
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** An update the vendor's server offers. */
data class OfferedFirmware(
    val version: String,
    val url: String,
    /** Release notes in English, when the server sends them. */
    val notes: String? = null,
    /** Seconds the server says the device needs to restart into the new firmware. */
    val switchSeconds: Int? = null,
)

/** Where the update screen is. */
sealed interface FirmwareStage {
    data object Idle : FirmwareStage
    data object Checking : FirmwareStage
    data object UpToDate : FirmwareStage
    data class Offered(val firmware: OfferedFirmware) : FirmwareStage
    data class Downloading(val version: String) : FirmwareStage

    /** An image is loaded and checked, waiting for the user to start. */
    data class Ready(val image: FirmwareImageInfo, @StringRes val source: Int, val notes: String? = null) : FirmwareStage
    data class Installing(val step: Step, val sentBytes: Int = 0, val totalBytes: Int = 0, val version: String) : FirmwareStage
    data class Done(val version: String) : FirmwareStage
    /** [message] is in the language the app had when the update failed. */
    data class Failed(val message: String) : FirmwareStage

    enum class Step(@StringRes val label: Int) {
        CONNECT(R.string.firmware_step_connect),
        VALIDATE(R.string.firmware_step_validate),
        UPLOAD(R.string.firmware_step_upload),
        TEST(R.string.firmware_step_test),
        RESET(R.string.firmware_step_reset),
        CONFIRM(R.string.firmware_step_confirm),
    }
}

/**
 * Parses the update server's reply when there is an update:
 * `{"status":0,"data":{"ver":"3.1.1","switch_time":80,"release_notes":{"en":"…"},"url":"https://…"}}`.
 * Anything else means there is none, as in the vendor's tool.
 */
fun parseOtaReply(body: String): OfferedFirmware? = runCatching {
    val json = JSONObject(body)
    if (json.optInt("status", -1) != 0) return@runCatching null
    val data = json.optJSONObject("data") ?: return@runCatching null
    val version = data.optString("ver").trim()
    val url = data.optString("url").trim()
    if (version.isEmpty() || !url.startsWith("https://")) return@runCatching null
    val notes = data.optJSONObject("release_notes")?.optString("en")?.trim()?.takeIf { it.isNotEmpty() }
    val switchSeconds = data.optInt("switch_time", 0).takeIf { it in 1..MAX_SWITCH_SECONDS }
    OfferedFirmware(version, url, notes, switchSeconds)
}.getOrNull()

fun otaCheckUrl(mac: String, firmware: String): String =
    "$OTA_ENDPOINT?mac=${URLEncoder.encode(mac, "UTF-8")}&fw=${URLEncoder.encode(firmware, "UTF-8")}"

const val OTA_HOST = "ota2.atmotube.com"
private const val OTA_ENDPOINT = "https://$OTA_HOST/api/v1-public/ota"
private const val MAX_SWITCH_SECONDS = 600

/**
 * Updates the device's firmware over Bluetooth.
 *
 * The image comes from the vendor's update server or from a file the user picks. It is installed
 * with MCUboot's test-then-confirm sequence, the one the vendor's own tool follows: upload, mark
 * the image to be tried once, restart, and only when the device comes back running it make it
 * permanent. An image that does not start is dropped by the bootloader on the next restart.
 *
 * The app's normal connection is closed for the duration ([pauseLink]) so this transport is the
 * only one talking to the device, and reopened afterwards ([resumeLink]).
 */
class FirmwareUpdater(
    private val context: Context,
    private val scope: CoroutineScope,
    private val shell: suspend (command: String) -> String?,
    private val currentFirmware: () -> String?,
    private val pauseLink: () -> BluetoothDevice?,
    private val resumeLink: () -> Unit,
    private val log: (String) -> Unit,
) {
    private val _stage = MutableStateFlow<FirmwareStage>(FirmwareStage.Idle)
    val stage: StateFlow<FirmwareStage> = _stage.asStateFlow()

    private var image: ByteArray? = null
    private var switchSeconds = DEFAULT_SWITCH_SECONDS
    private var job: Job? = null
    private var manager: FirmwareUpgradeManager? = null
    private var transport: McuMgrBleTransport? = null

    val installing: Boolean get() = _stage.value is FirmwareStage.Installing

    /** Asks the vendor's server whether there is a newer firmware. Sends the MAC and the version. */
    fun checkOnline() {
        if (busy()) return
        _stage.value = FirmwareStage.Checking
        job = scope.launch {
            val firmware = currentFirmware()
            val mac = shell("mac")?.let(::parseDeviceMac)
            if (firmware == null || mac == null) {
                _stage.value = FirmwareStage.Failed(text(R.string.firmware_error_no_address))
                return@launch
            }
            val reply = runCatching { withContext(Dispatchers.IO) { httpGet(otaCheckUrl(mac, firmware), MAX_REPLY_BYTES) } }
            _stage.value = reply.fold(
                onSuccess = { bytes -> parseOtaReply(String(bytes, Charsets.UTF_8))?.let { FirmwareStage.Offered(it) } ?: FirmwareStage.UpToDate },
                onFailure = { FirmwareStage.Failed(text(R.string.firmware_error_server, it.message ?: it.javaClass.simpleName)) },
            )
        }
    }

    fun download(offer: OfferedFirmware) {
        if (busy()) return
        _stage.value = FirmwareStage.Downloading(offer.version)
        job = scope.launch {
            val bytes = runCatching { withContext(Dispatchers.IO) { httpGet(offer.url, Firmware.MAX_IMAGE_BYTES) } }
            bytes.fold(
                onSuccess = { accept(it, R.string.firmware_source_download, offer.notes, offer.switchSeconds) },
                onFailure = { _stage.value = FirmwareStage.Failed(text(R.string.firmware_error_download, it.message ?: it.javaClass.simpleName)) },
            )
        }
    }

    fun loadFile(uri: Uri) {
        if (busy()) return
        job = scope.launch {
            val bytes = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { readLimited(it, Firmware.MAX_IMAGE_BYTES) }
                        ?: error(text(R.string.firmware_error_open))
                }
            }
            bytes.fold(
                onSuccess = { accept(it, R.string.firmware_source_file) },
                onFailure = { _stage.value = FirmwareStage.Failed(text(R.string.firmware_error_file, it.message ?: it.javaClass.simpleName)) },
            )
        }
    }

    private fun accept(bytes: ByteArray, @StringRes source: Int, notes: String? = null, switch: Int? = null) {
        val info = inspectFirmwareImage(bytes)
        if (info == null) {
            image = null
            _stage.value = FirmwareStage.Failed(text(R.string.firmware_error_not_image))
            return
        }
        image = bytes
        switchSeconds = switch ?: DEFAULT_SWITCH_SECONDS
        _stage.value = FirmwareStage.Ready(info, source, notes)
    }

    /** Installs the loaded image. The caller has checked the battery and asked the user. */
    fun install() {
        val ready = _stage.value as? FirmwareStage.Ready ?: return
        val bytes = image ?: return
        val version = ready.image.version
        val device = pauseLink()
        if (device == null) {
            _stage.value = FirmwareStage.Failed(text(R.string.firmware_error_no_bluetooth))
            resumeLink()
            return
        }
        _stage.value = FirmwareStage.Installing(FirmwareStage.Step.CONNECT, version = version)
        log(text(R.string.firmware_log_started, version))
        job = scope.launch {
            // Let the normal connection close first, so this is the only link to the device.
            delay(LINK_CLOSE_WAIT_MS)
            val link = McuMgrBleTransport(context, device).apply { setInitialMtu(PREFERRED_MTU) }
            transport = link
            val upgrade = FirmwareUpgradeManager(link, Callback(version, ready.image.hashHex))
            manager = upgrade
            upgrade.setMode(FirmwareUpgradeManager.Mode.TEST_AND_CONFIRM)
            val settings = FirmwareUpgradeManager.Settings.Builder()
                .setEstimatedSwapTime(switchSeconds * 1000)
                .setEraseAppSettings(false)
                .build()
            try {
                upgrade.start(bytes, settings)
            } catch (e: McuMgrException) {
                finish(FirmwareStage.Failed(text(R.string.firmware_error_refused, e.message.toString())))
            }
        }
    }

    /** Stops an upload. Nothing has changed on the device until the upload completes. */
    fun cancelUpload() {
        val stage = _stage.value as? FirmwareStage.Installing ?: return
        if (stage.step == FirmwareStage.Step.UPLOAD || stage.step == FirmwareStage.Step.VALIDATE) manager?.cancel()
    }

    /** Back to the start, forgetting a loaded image or a result. Not during an install. */
    fun reset() {
        if (installing) return
        job?.cancel()
        image = null
        _stage.value = FirmwareStage.Idle
    }

    private fun busy(): Boolean = when (_stage.value) {
        FirmwareStage.Checking, is FirmwareStage.Downloading, is FirmwareStage.Installing -> true
        else -> false
    }

    private fun finish(result: FirmwareStage) {
        manager = null
        transport?.let { link -> runCatching { link.release() } }
        transport = null
        image = null
        _stage.value = result
        log(
            when (result) {
                is FirmwareStage.Done -> text(R.string.firmware_done_title, result.version)
                is FirmwareStage.Failed -> text(R.string.firmware_log_failed, result.message)
                else -> text(R.string.firmware_log_stopped)
            },
        )
        // Give this transport time to let go of the device before the normal link comes back;
        // reconnecting at once left the first session after an update without a working shell.
        scope.launch {
            delay(RELEASE_WAIT_MS)
            resumeLink()
        }
    }

    private inner class Callback(private val version: String, private val hashHex: String) :
        FirmwareUpgradeCallback<FirmwareUpgradeManager.State> {
        override fun onUpgradeStarted(controller: FirmwareUpgradeController) = Unit

        override fun onStateChanged(prevState: FirmwareUpgradeManager.State, newState: FirmwareUpgradeManager.State) {
            val step = stepOf(newState) ?: return
            log(text(R.string.firmware_log_step, text(step.label)))
            _stage.value = FirmwareStage.Installing(step, version = version)
        }

        override fun onUploadProgressChanged(bytesSent: Int, imageSize: Int, timestamp: Long) {
            _stage.value = FirmwareStage.Installing(FirmwareStage.Step.UPLOAD, bytesSent, imageSize, version)
        }

        override fun onUpgradeCompleted() = finish(FirmwareStage.Done(version))

        override fun onUpgradeCanceled(state: FirmwareUpgradeManager.State) =
            finish(FirmwareStage.Failed(text(R.string.firmware_error_stopped)))

        override fun onUpgradeFailed(state: FirmwareUpgradeManager.State, error: McuMgrException) {
            val reason = error.message ?: error.javaClass.simpleName
            val afterRestart = state == FirmwareUpgradeManager.State.RESET || state == FirmwareUpgradeManager.State.CONFIRM
            if (!afterRestart) {
                finish(FirmwareStage.Failed(text(failedWhile(stepOf(state)), reason)))
                return
            }
            // The device may have started the new firmware and only the last step was missed.
            // Without that step the bootloader goes back to the old firmware on the next restart.
            log(text(R.string.firmware_log_last_step_failed, reason))
            scope.launch { finish(confirmLate(version, hashHex, reason)) }
        }
    }

    private suspend fun confirmLate(version: String, hashHex: String, reason: String): FirmwareStage {
        val link = transport ?: return FirmwareStage.Failed(text(R.string.firmware_error_unfinished, reason))
        repeat(LATE_CONFIRM_TRIES) { attempt ->
            delay(LATE_CONFIRM_WAIT_MS)
            val outcome = runCatching {
                runInterruptible(Dispatchers.IO) {
                    val images = ImageManager(link)
                    val slot = images.list().images?.firstOrNull { it.hash?.toHex() == hashHex }
                    when {
                        slot == null || !slot.active -> false
                        slot.confirmed -> true
                        else -> {
                            images.confirm(slot.hash)
                            true
                        }
                    }
                }
            }
            when (outcome.getOrNull()) {
                true -> return FirmwareStage.Done(version)
                false -> return FirmwareStage.Failed(text(R.string.firmware_error_old_kept, reason))
                null -> log(text(R.string.firmware_log_not_reachable, attempt + 1))
            }
        }
        return FirmwareStage.Failed(text(R.string.firmware_error_unreachable, reason))
    }

    /** The whole sentence for a step that failed before the restart; null is before the first step. */
    @StringRes
    private fun failedWhile(step: FirmwareStage.Step?): Int = when (step) {
        null -> R.string.firmware_error_while_starting
        FirmwareStage.Step.CONNECT -> R.string.firmware_error_while_connect
        FirmwareStage.Step.VALIDATE -> R.string.firmware_error_while_validate
        FirmwareStage.Step.UPLOAD -> R.string.firmware_error_while_upload
        FirmwareStage.Step.TEST -> R.string.firmware_error_while_test
        FirmwareStage.Step.RESET -> R.string.firmware_error_while_reset
        FirmwareStage.Step.CONFIRM -> R.string.firmware_error_while_confirm
    }

    private fun text(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    private fun stepOf(state: FirmwareUpgradeManager.State): FirmwareStage.Step? = when (state) {
        FirmwareUpgradeManager.State.VALIDATE -> FirmwareStage.Step.VALIDATE
        FirmwareUpgradeManager.State.UPLOAD -> FirmwareStage.Step.UPLOAD
        FirmwareUpgradeManager.State.TEST -> FirmwareStage.Step.TEST
        FirmwareUpgradeManager.State.RESET -> FirmwareStage.Step.RESET
        FirmwareUpgradeManager.State.CONFIRM -> FirmwareStage.Step.CONFIRM
        FirmwareUpgradeManager.State.NONE -> null
    }

    private fun httpGet(url: String, limit: Int): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = HTTP_TIMEOUT_MS
            connection.readTimeout = HTTP_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "AirLibre")
            connection.setRequestProperty("Accept", "*/*")
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code")
            // A redirect to plain http would carry the firmware unprotected.
            if (connection.url.protocol != "https") error(text(R.string.firmware_error_not_secure))
            return connection.inputStream.use { readLimited(it, limit) }
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > limit) error(text(R.string.firmware_error_too_large, limit / 1024))
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    companion object {
        private const val PREFERRED_MTU = 498
        private const val HTTP_TIMEOUT_MS = 15_000
        private const val MAX_REPLY_BYTES = 64 * 1024
        private const val LINK_CLOSE_WAIT_MS = 2_500L
        private const val RELEASE_WAIT_MS = 3_000L
        /** What the update server gave for firmware 3.1.1; the vendor's tool waits a minute. */
        private const val DEFAULT_SWITCH_SECONDS = 80
        private const val LATE_CONFIRM_TRIES = 4
        private const val LATE_CONFIRM_WAIT_MS = 20_000L
    }
}
