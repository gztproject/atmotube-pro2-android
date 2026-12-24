package com.gztproject.airlibre.core

/**
 * What an Atmotube PRO 2 broadcasts about itself without a connection.
 *
 * Firmware 3.1.0 and up put the current readings in the manufacturer data of the scan response
 * (API specification v1.5). The values use the same encodings as the live packets, so they are
 * handed on as [reading] and [pm] and take the same path as a connected device's data.
 */
data class AtmotubeAdvert(
    val firmware: String,
    val reading: AtmotubeReading,
    /** Mass only: the broadcast carries no particle counts or particle size. */
    val pm: AtmotubePmReading,
)

/** Listening without a connection, and how often. */
object PassiveMode {
    /** Bytes of manufacturer data after the two-byte company id. */
    const val PAYLOAD_SIZE = 27

    /** First firmware that broadcasts readings. */
    val MIN_FIRMWARE = Triple(3, 1, 0)

    /** Seconds between looks; 0 keeps the scan running. */
    val PERIODS_S = listOf(0, 60, 300)
    const val DEFAULT_PERIOD_S = 60

    fun periodLabel(seconds: Int, phrases: Phrasebook): String = when {
        seconds <= 0 -> phrases.text(Phrase.PASSIVE_CONTINUOUSLY)
        seconds < 120 -> phrases.text(Phrase.PASSIVE_EVERY_MINUTE)
        else -> phrases.count(CountPhrase.PASSIVE_EVERY_MINUTES, seconds / 60)
    }

    /** Readings this recent count as live, given the listening period. */
    fun freshMs(periodSeconds: Int): Long = periodSeconds.coerceAtLeast(0) * 1000L + 45_000L
}

private const val MISSING_U16 = 0xFFFF
private const val MISSING_SIZE = 0xFFFF / 10.0

/**
 * Decodes the scan response manufacturer data (without the company id), or returns null when
 * [payload] is not the Atmotube layout.
 *
 * Layout, little endian: battery u8, flags u16, firmware major/minor/patch u8, temperature i16
 * (0.01 °C), humidity u8, pressure u32 (0.1 mbar), VOC index, VOC ppb, NOx index, CO2, PM1,
 * PM2.5, PM10 (u16 each).
 */
fun parseAdvertisement(payload: ByteArray, deviceMac: String): AtmotubeAdvert? {
    if (payload.size != PassiveMode.PAYLOAD_SIZE) return null
    fun u8(offset: Int): Int = payload[offset].toInt() and 0xFF
    fun u16(offset: Int): Int = (u8(offset + 1) shl 8) or u8(offset)

    val battery = u8(0)
    val flags = u16(1)
    val major = u8(3)
    val minor = u8(4)
    val patch = u8(5)
    // An unset block of flash reads as all ones or all zeros; neither is a firmware version.
    if (major == 0xFF || (major == 0 && minor == 0 && patch == 0)) return null

    val temperatureRaw = u16(6)
    val humidityRaw = u8(8)
    val pressureRaw = (u8(12).toLong() shl 24) or (u8(11).toLong() shl 16) or (u8(10).toLong() shl 8) or u8(9).toLong()

    val reading = AtmotubeReading(
        deviceMac = deviceMac,
        temperature = if (temperatureRaw == 0x7FFF) null else temperatureRaw.toShort() / 100.0,
        humidity = if (humidityRaw == 0xFF) AtmotubeReading.NO_HUMIDITY else humidityRaw,
        pressure = pressureRaw / 10.0,
        vocIndex = u16(13),
        vocPpb = u16(15),
        noxIndex = u16(17),
        co2Ppm = u16(19),
        batteryLevel = battery,
        errorFlags = flags,
    )
    val pm = AtmotubePmReading(
        pm1 = AtmotubePmReading.decodeMass(u16(21)),
        pm25 = AtmotubePmReading.decodeMass(u16(23)),
        pm10 = AtmotubePmReading.decodeMass(u16(25)),
        pm05Particles = MISSING_U16,
        pm1Particles = MISSING_U16,
        pm25Particles = MISSING_U16,
        pm10Particles = MISSING_U16,
        typicalParticleSize = MISSING_SIZE,
    )
    return AtmotubeAdvert("$major.$minor.$patch", reading, pm)
}
