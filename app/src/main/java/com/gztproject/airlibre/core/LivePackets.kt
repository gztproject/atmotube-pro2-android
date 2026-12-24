package com.gztproject.airlibre.core

/*
 * The packets an Atmotube PRO 2 notifies over Bluetooth, decoded as laid out in the public
 * "Atmotube PRO 2 API specification" v1.5: "Atmotube BLE services", "Packed PM Value Encoding"
 * and "No data values and heating states".
 */

/** A u16 field holding this has no measurement: the sensor is off or missing. */
internal const val NO_DATA_U16 = 0xFFFF

/** A u16 field holding this comes from a sensor that is still warming up. */
internal const val HEATING_U16 = 0xFFFE
internal const val NO_DATA_U8 = 0xFF
internal const val NO_DATA_U32 = 0xFFFFFFFFL

/** Temperature has its own marker, 0x7FFF. The value just below it is not a temperature either. */
private const val LOWEST_TEMPERATURE_MARKER = 0x7FFE

/** PM mass with this bit set counts whole µg/m³; without it, tenths. */
private const val PM_WHOLE_UNITS_BIT = 0x8000
private const val PM_MAGNITUDE_MASK = 0x7FFF

/** Temperature in °C from hundredths, or null for the "no data" marker. */
internal fun FieldReader.celsius(): Double? = i16().takeIf { it < LOWEST_TEMPERATURE_MARKER }?.let { it / 100.0 }

/** Latitude or longitude in degrees. The specification leaves the unit out; the device counts millionths of a degree. */
internal fun FieldReader.degrees(): Double = i32() / 1e6

/** The "common sensors data" packet. The gas fields keep the device's number, markers included. */
data class AtmotubeReading(
    val deviceMac: String,
    /** °C, or null when the device has none. */
    val temperature: Double?,
    /** Percent, or [NO_HUMIDITY]. */
    val humidity: Int,
    /** mbar, or [NO_PRESSURE]. */
    val pressure: Double,
    val vocIndex: Int,
    val vocPpb: Int,
    val noxIndex: Int,
    val co2Ppm: Int,
    /** Percent, or 255 when unknown. */
    val batteryLevel: Int,
    /** Error bits 0 to 10 and status bits 11 to 15 in one word. */
    val errorFlags: Int,
) {
    companion object {
        /** Shortest packet accepted: every field up to the battery byte. The flags may be missing. */
        const val DATA_PACKET_MIN_SIZE = 16

        const val NO_HUMIDITY = -1
        const val NO_PRESSURE = NO_DATA_U32 / 10.0

        /** Decodes a data notification, or returns null for a packet too short to hold the fields. */
        fun parse(data: ByteArray, deviceMac: String): AtmotubeReading? {
            if (data.size < DATA_PACKET_MIN_SIZE) return null
            val fields = FieldReader(data)
            return AtmotubeReading(
                deviceMac = deviceMac,
                temperature = fields.celsius(),
                humidity = fields.u8().let { if (it == NO_DATA_U8) NO_HUMIDITY else it },
                pressure = fields.u32() / 10.0,
                vocIndex = fields.u16(),
                vocPpb = fields.u16(),
                noxIndex = fields.u16(),
                co2Ppm = fields.u16(),
                batteryLevel = fields.u8(),
                errorFlags = if (fields.remaining >= 2) fields.u16() else 0,
            )
        }

        /**
         * Every number a "sensor off" marker can arrive as: the u16 itself, a tenth of it (particle
         * size, PM mass), and the lower 15 bits, which earlier versions of this app produced for PM.
         */
        val offValues: Set<Double> = markerForms(NO_DATA_U16)

        /** The same for the "warming up" marker. */
        val heatingValues: Set<Double> = markerForms(HEATING_U16)

        private fun markerForms(marker: Int): Set<Double> =
            setOf(marker.toDouble(), marker / 10.0, (marker and PM_MAGNITUDE_MASK).toDouble())
    }
}

/** The "PM sensor data" packet: mass in µg/m³, particles per cm³, typical size in µm. */
data class AtmotubePmReading(
    val pm1: Double,
    val pm25: Double,
    val pm10: Double,
    val pm05Particles: Int,
    val pm1Particles: Int,
    val pm25Particles: Int,
    val pm10Particles: Int,
    val typicalParticleSize: Double,
) {
    companion object {
        const val PACKET_SIZE = 16

        /**
         * Decodes a PM notification. A short packet carries no reading and gives null; reading it
         * as zeros would look like clean air and pull averages down.
         */
        fun parse(data: ByteArray): AtmotubePmReading? {
            if (data.size < PACKET_SIZE) return null
            val fields = FieldReader(data)
            return AtmotubePmReading(
                pm1 = decodeMass(fields.u16()),
                pm25 = decodeMass(fields.u16()),
                pm10 = decodeMass(fields.u16()),
                pm05Particles = fields.u16(),
                pm1Particles = fields.u16(),
                pm25Particles = fields.u16(),
                pm10Particles = fields.u16(),
                typicalParticleSize = fields.u16() / 10.0,
            )
        }

        /**
         * Decodes one PM mass value in µg/m³.
         *
         * The markers come first, then bit 15 picks whole units or tenths. Firmware before 3.0.17
         * only sends tenths and never sets the bit for a real reading, so the bit alone decides
         * and the result does not depend on knowing the firmware version. Waiting for that version
         * once turned the first packets of a session into spikes of 3,000 µg/m³ and more.
         */
        fun decodeMass(raw: Int): Double = when {
            raw == NO_DATA_U16 || raw == HEATING_U16 -> raw / 10.0
            raw and PM_WHOLE_UNITS_BIT != 0 -> (raw and PM_MAGNITUDE_MASK).toDouble()
            else -> raw / 10.0
        }
    }
}

/** The "GPS data" packet. */
data class AtmotubeGpsReading(
    val latitude: Double,
    val longitude: Double,
    /** Metres above sea level. */
    val altitude: Int,
    val satellitesFixed: Int,
    val satellitesInView: Int,
    /** Position error in metres. */
    val accuracy: Int,
) {
    companion object {
        const val PACKET_SIZE = 18

        /** Decodes a GPS notification, or returns null for a packet too short to hold the fields. */
        fun parse(data: ByteArray): AtmotubeGpsReading? {
            if (data.size < PACKET_SIZE) return null
            val fields = FieldReader(data)
            val latitude = fields.degrees()
            val longitude = fields.degrees()
            fields.skip(SIGNAL_BYTES)
            return AtmotubeGpsReading(
                latitude = latitude,
                longitude = longitude,
                altitude = fields.i16(),
                satellitesFixed = fields.u8(),
                satellitesInView = fields.u8(),
                accuracy = fields.u16(),
            )
        }

        /** Four signal-strength bytes the app does not show. */
        private const val SIGNAL_BYTES = 4
    }
}
