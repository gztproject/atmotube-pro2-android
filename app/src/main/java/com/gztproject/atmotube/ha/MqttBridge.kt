package com.gztproject.atmotube.ha

import com.gztproject.atmotube.core.HomeAssistant
import com.gztproject.atmotube.core.Metric
import com.gztproject.atmotube.core.Mqtt
import com.gztproject.atmotube.data.AppSettings
import com.gztproject.atmotube.data.MqttConfig
import com.gztproject.atmotube.data.SavedDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.coroutines.coroutineContext

data class BridgeState(
    val connected: Boolean = false,
    /** Why it is not connected, when it should be. */
    val problem: String? = null,
    val lastPublishedAt: Long = 0L,
)

/**
 * Sends the recorded readings to an MQTT broker, with Home Assistant discovery so the device and
 * its sensors appear there by themselves.
 *
 * It publishes only. Each recorded sample (one per half minute) becomes one small message per
 * reading; discovery and the online marker are retained, and a last will marks the sensors
 * unavailable when the phone drops off. It runs while the app's process is alive, which the
 * connection service keeps it for as long as a device is wanted.
 */
class MqttBridge(
    private val scope: CoroutineScope,
    private val settings: AppSettings,
    private val samples: Flow<Map<Metric, Double?>>,
    private val firmware: StateFlow<String?>,
) {
    private val _state = MutableStateFlow(BridgeState())
    val state: StateFlow<BridgeState> = _state.asStateFlow()

    private val outbox = Channel<Map<Metric, Double?>>(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun start() {
        scope.launch { samples.collect { outbox.trySend(it) } }
        scope.launch {
            combine(settings.mqtt, settings.device) { config, device -> config to device }
                .distinctUntilChanged()
                .collectLatest { (config, device) ->
                    if (!config.enabled || config.host.isBlank() || device == null) {
                        _state.value = BridgeState()
                        return@collectLatest
                    }
                    var wait = RETRY_FIRST_MS
                    while (coroutineContext.isActive) {
                        val startedAt = System.currentTimeMillis()
                        val problem = runCatching { session(config, device) }.exceptionOrNull()
                        if (!coroutineContext.isActive) break
                        _state.update { it.copy(connected = false, problem = describe(problem)) }
                        // A session that lasted a while was working; start the backoff over.
                        if (System.currentTimeMillis() - startedAt > RETRY_MAX_MS) wait = RETRY_FIRST_MS
                        delay(wait)
                        wait = (wait * 2).coerceAtMost(RETRY_MAX_MS)
                    }
                }
        }
    }

    /** One connection: runs until it breaks (throws) or the settings change (cancelled). */
    private suspend fun session(config: MqttConfig, device: SavedDevice) {
        val deviceId = HomeAssistant.deviceId(device.address)
        val availability = HomeAssistant.availabilityTopic(config.prefix, deviceId)
        val socket = withContext(Dispatchers.IO) { open(config) }
        try {
            val output = socket.getOutputStream()
            val input = socket.getInputStream()
            suspend fun send(packet: ByteArray) = runInterruptible(Dispatchers.IO) {
                output.write(packet)
                output.flush()
            }
            send(Mqtt.connect("atmotube-air-${deviceId.takeLast(12)}", config.user, config.password, availability, "offline"))
            val connack = runInterruptible(Dispatchers.IO) {
                ByteArray(4).also { reply ->
                    var read = 0
                    while (read < reply.size) {
                        val n = input.read(reply, read, reply.size - read)
                        if (n < 0) error("The server closed the connection")
                        read += n
                    }
                }
            }
            Mqtt.connackProblem(connack)?.let { error(it) }
            socket.soTimeout = 0

            HomeAssistant.discovery(config.prefix, deviceId, device.name, firmware.value).forEach { (topic, payload) ->
                send(Mqtt.publish(topic, payload, retain = true))
            }
            send(Mqtt.publish(availability, "online", retain = true))
            _state.value = BridgeState(connected = true)
            // Samples that queued up while there was no connection are old news.
            while (outbox.tryReceive().isSuccess) Unit

            // The broker's replies to pings have to be read, and a closed socket shows up here.
            val reader = scope.launch(Dispatchers.IO) {
                runCatching {
                    val sink = ByteArray(256)
                    while (input.read(sink) >= 0) Unit
                }
                runCatching { socket.close() }
            }
            try {
                var announcedFirmware = firmware.value
                while (true) {
                    val values = withTimeoutOrNull(PING_EVERY_MS) { outbox.receive() }
                    if (socket.isClosed) error("The connection to the broker dropped")
                    if (values == null) {
                        send(Mqtt.pingRequest)
                        continue
                    }
                    // The firmware version arrives a little after the device connects.
                    if (firmware.value != announcedFirmware) {
                        announcedFirmware = firmware.value
                        HomeAssistant.discovery(config.prefix, deviceId, device.name, announcedFirmware).forEach { (topic, payload) ->
                            send(Mqtt.publish(topic, payload, retain = true))
                        }
                    }
                    val messages = HomeAssistant.states(config.prefix, deviceId, values)
                    messages.forEach { (topic, payload) -> send(Mqtt.publish(topic, payload, retain = false)) }
                    if (messages.isNotEmpty()) _state.update { it.copy(lastPublishedAt = System.currentTimeMillis()) }
                }
            } finally {
                reader.cancel()
            }
        } finally {
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                // Leaving on purpose: say so, since a clean disconnect does not send the will.
                runCatching {
                    if (!socket.isClosed) {
                        socket.getOutputStream().apply {
                            write(Mqtt.publish(availability, "offline", retain = true))
                            write(Mqtt.disconnect)
                            flush()
                        }
                    }
                }
                runCatching { socket.close() }
            }
        }
    }

    private fun open(config: MqttConfig): Socket {
        val plain = Socket()
        plain.connect(InetSocketAddress(config.host.trim(), config.port), CONNECT_TIMEOUT_MS)
        plain.soTimeout = CONNECT_TIMEOUT_MS
        plain.tcpNoDelay = true
        if (!config.tls) return plain
        val secure = (SSLSocketFactory.getDefault() as SSLSocketFactory)
            .createSocket(plain, config.host.trim(), config.port, true) as SSLSocket
        // Check that the certificate is for this host; a raw socket does not do that by itself.
        secure.sslParameters = secure.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        secure.startHandshake()
        return secure
    }

    private fun describe(problem: Throwable?): String = when (problem) {
        null -> "The connection to the broker ended"
        is java.net.UnknownHostException -> "The broker's address was not found"
        is java.net.SocketTimeoutException -> "The broker did not answer in time"
        is java.net.ConnectException -> "Could not connect to the broker. Check the address, the port and that the phone is on the same network"
        is javax.net.ssl.SSLException -> "The secure connection failed (${problem.message})"
        else -> problem.message ?: problem.javaClass.simpleName
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val PING_EVERY_MS = Mqtt.KEEP_ALIVE_S * 1000L / 2
        private const val RETRY_FIRST_MS = 5_000L
        private const val RETRY_MAX_MS = 5L * 60L * 1000L
    }
}
