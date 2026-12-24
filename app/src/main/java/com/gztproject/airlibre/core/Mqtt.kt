package com.gztproject.airlibre.core

import java.io.ByteArrayOutputStream

/**
 * The few MQTT 3.1.1 packets a publish-only client needs: CONNECT with a last will, PUBLISH at
 * QoS 0, PINGREQ and DISCONNECT. Small enough that the app carries no MQTT library.
 */
object Mqtt {
    const val KEEP_ALIVE_S = 60

    private fun remainingLength(length: Int): ByteArray {
        require(length in 0..268_435_455) { "MQTT packet too large" }
        val out = ByteArrayOutputStream(4)
        var rest = length
        do {
            var digit = rest % 128
            rest /= 128
            if (rest > 0) digit = digit or 0x80
            out.write(digit)
        } while (rest > 0)
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.field(bytes: ByteArray) {
        require(bytes.size <= 0xFFFF) { "MQTT field too long" }
        write(bytes.size shr 8)
        write(bytes.size and 0xFF)
        write(bytes)
    }

    private fun packet(header: Int, body: ByteArray): ByteArray =
        ByteArrayOutputStream(body.size + 5).apply {
            write(header)
            write(remainingLength(body.size))
            write(body)
        }.toByteArray()

    /** CONNECT with a clean session. The will is published retained when the link drops. */
    fun connect(clientId: String, user: String?, password: String?, willTopic: String, willMessage: String): ByteArray {
        val hasUser = !user.isNullOrEmpty()
        val hasPassword = hasUser && !password.isNullOrEmpty()
        // Clean session, will flag, will retain.
        var flags = 0x02 or 0x04 or 0x20
        if (hasUser) flags = flags or 0x80
        if (hasPassword) flags = flags or 0x40
        val body = ByteArrayOutputStream().apply {
            field("MQTT".toByteArray())
            write(4) // protocol level 3.1.1
            write(flags)
            write(KEEP_ALIVE_S shr 8)
            write(KEEP_ALIVE_S and 0xFF)
            field(clientId.toByteArray())
            field(willTopic.toByteArray())
            field(willMessage.toByteArray())
            if (hasUser) field(user!!.toByteArray())
            if (hasPassword) field(password!!.toByteArray())
        }
        return packet(0x10, body.toByteArray())
    }

    fun publish(topic: String, payload: String, retain: Boolean): ByteArray {
        val body = ByteArrayOutputStream().apply {
            field(topic.toByteArray())
            write(payload.toByteArray())
        }
        return packet(if (retain) 0x31 else 0x30, body.toByteArray())
    }

    val pingRequest: ByteArray get() = byteArrayOf(0xC0.toByte(), 0)
    val disconnect: ByteArray get() = byteArrayOf(0xE0.toByte(), 0)

    /** Why the broker refused, from the return code in its CONNACK; null when it accepted. */
    fun connackProblem(packet: ByteArray, phrases: Phrasebook): String? {
        if (packet.size < 4 || (packet[0].toInt() and 0xF0) != 0x20) return phrases.text(Phrase.MQTT_NOT_A_BROKER)
        return when (packet[3].toInt()) {
            0 -> null
            1 -> phrases.text(Phrase.MQTT_VERSION_REFUSED)
            2 -> phrases.text(Phrase.MQTT_CLIENT_NAME_REFUSED)
            3 -> phrases.text(Phrase.MQTT_UNAVAILABLE)
            4 -> phrases.text(Phrase.MQTT_WRONG_LOGIN)
            5 -> phrases.text(Phrase.MQTT_NOT_AUTHORISED)
            else -> phrases.text(Phrase.MQTT_REFUSED_CODE, packet[3].toInt())
        }
    }
}

/** How a metric appears in Home Assistant. */
private data class HaSensor(val metric: Metric, val deviceClass: String?, val unit: String?, val diagnostic: Boolean = false)

/**
 * Home Assistant over MQTT: discovery messages that create one sensor per reading under a single
 * device, and the topics the readings go to.
 */
object HomeAssistant {
    const val DEFAULT_PREFIX = "atmotube"
    const val DISCOVERY_PREFIX = "homeassistant"

    /** Seconds without a new value before Home Assistant shows a sensor as unavailable. */
    const val EXPIRE_AFTER_S = 1800

    private val sensors = listOf(
        HaSensor(Metric.CO2, "carbon_dioxide", "ppm"),
        HaSensor(Metric.PM1, "pm1", "µg/m³"),
        HaSensor(Metric.PM25, "pm25", "µg/m³"),
        HaSensor(Metric.PM10, "pm10", "µg/m³"),
        HaSensor(Metric.VOC, null, null),
        HaSensor(Metric.TVOC, "volatile_organic_compounds_parts", "ppb"),
        HaSensor(Metric.NOX, null, null),
        HaSensor(Metric.TEMPERATURE, "temperature", "°C"),
        HaSensor(Metric.HUMIDITY, "humidity", "%"),
        HaSensor(Metric.PRESSURE, "atmospheric_pressure", "hPa"),
        HaSensor(Metric.BATTERY, "battery", "%", diagnostic = true),
    )

    val metrics: List<Metric> get() = sensors.map { it.metric }

    /** `atmotube_aabbccddeeff` from a Bluetooth address. */
    fun deviceId(address: String): String = "atmotube_" + address.lowercase().filter { it.isLetterOrDigit() }

    /** A prefix with only characters that are safe in a topic, or the default. */
    fun cleanPrefix(prefix: String): String =
        prefix.trim().trim('/').filter { it.isLetterOrDigit() || it == '_' || it == '-' || it == '/' }.ifEmpty { DEFAULT_PREFIX }

    fun availabilityTopic(prefix: String, deviceId: String): String = "${cleanPrefix(prefix)}/$deviceId/status"

    fun stateTopic(prefix: String, deviceId: String, metric: Metric): String = "${cleanPrefix(prefix)}/$deviceId/${metric.column}"

    /** Topic and retained payload for every sensor's discovery message. */
    fun discovery(prefix: String, deviceId: String, deviceName: String, firmware: String?): List<Pair<String, String>> =
        sensors.map { sensor ->
            val metric = sensor.metric
            val fields = buildList {
                add("\"name\":${json(metric.label.english)}")
                add("\"unique_id\":${json("${deviceId}_${metric.column}")}")
                add("\"state_topic\":${json(stateTopic(prefix, deviceId, metric))}")
                add("\"availability_topic\":${json(availabilityTopic(prefix, deviceId))}")
                add("\"state_class\":\"measurement\"")
                add("\"expire_after\":$EXPIRE_AFTER_S")
                add("\"suggested_display_precision\":${metric.decimals}")
                sensor.deviceClass?.let { add("\"device_class\":${json(it)}") }
                sensor.unit?.let { add("\"unit_of_measurement\":${json(it)}") }
                if (sensor.diagnostic) add("\"entity_category\":\"diagnostic\"")
                val device = buildList {
                    add("\"identifiers\":[${json(deviceId)}]")
                    add("\"name\":${json(deviceName)}")
                    add("\"manufacturer\":\"Atmotube\"")
                    add("\"model\":\"PRO 2\"")
                    firmware?.let { add("\"sw_version\":${json(it)}") }
                }
                add("\"device\":{${device.joinToString(",")}}")
            }
            "$DISCOVERY_PREFIX/sensor/$deviceId/${metric.column}/config" to "{${fields.joinToString(",")}}"
        }

    /** Topic and payload for each reading that has a value. */
    fun states(prefix: String, deviceId: String, values: Map<Metric, Double?>): List<Pair<String, String>> =
        sensors.mapNotNull { sensor ->
            val value = values[sensor.metric]?.takeIf { it.isFinite() } ?: return@mapNotNull null
            stateTopic(prefix, deviceId, sensor.metric) to formatNumber(value, sensor.metric.decimals)
        }

    private fun formatNumber(value: Double, decimals: Int): String =
        if (decimals == 0) Math.round(value).toString() else String.format(java.util.Locale.ROOT, "%.${decimals}f", value)

    private fun json(text: String): String = buildString {
        append('"')
        for (c in text) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c < ' ' -> append(String.format("\\u%04x", c.code))
                else -> append(c)
            }
        }
        append('"')
    }
}
