package com.gztproject.airlibre.core

/*
 * The history files an Atmotube PRO 2 keeps in its memory, decoded as laid out in "History file
 * format" of the public "Atmotube PRO 2 API specification" v1.5. A file is a run of records, each
 * closed by a CRC byte.
 */

/**
 * One history record.
 *
 * Temperature, humidity, pressure and battery are null when the device wrote its "no data" marker.
 * The fields after [statusFlags] are null when the record leaves their block out; inside a block
 * the "no data" and "warming up" markers are kept as they are in a live packet.
 */
data class HistoryMeasurement(
    /** Unix time in seconds. */
    val timestamp: Long,
    val temperature: Double?,
    val humidity: Int?,
    val pressure: Double?,
    val batteryLevel: Int?,
    /** Error and status bits, as in a live packet. */
    val statusFlags: Int,
    val vocIndex: Int? = null,
    val vocPpb: Int? = null,
    val noxIndex: Int? = null,
    val co2Ppm: Int? = null,
    val pm1: Double? = null,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val pm05Particles: Int? = null,
    val pm1Particles: Int? = null,
    val pm25Particles: Int? = null,
    val pm10Particles: Int? = null,
    val typicalParticleSize: Double? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** False when the CRC byte does not match the record, or the record is cut short. Such a record is not stored. */
    val crcValid: Boolean = true,
)

/** The optional blocks of a record: the bit that announces each one, and its length in bytes. */
private enum class Block(bit: Int, val size: Int) {
    VOC(0, 6),
    CO2(1, 2),
    PM(2, 6),
    PM_EXTENDED(3, 10),
    GPS(4, 8),
    GPS_EXTENDED(5, 10);

    private val mask = 1 shl bit

    fun isIn(blocks: Int): Boolean = blocks and mask != 0
}

/** History type and block bits. */
private const val HEADER_SIZE = 2

/** Timestamp, temperature, humidity, pressure, battery and flags. */
private const val CORE_SIZE = 14
private const val CRC_SIZE = 1

/**
 * Decodes a whole history file.
 *
 * Records follow each other without a separator, so each one's length comes from its block bits.
 * Each record carries its own CRC, over its own bytes. A last record that is cut off after its
 * header and core values is returned with [HistoryMeasurement.crcValid] false, so the file counts
 * as damaged; fewer bytes than that are ignored.
 */
fun parseHistory(file: ByteArray): List<HistoryMeasurement> {
    val records = ArrayList<HistoryMeasurement>()
    var start = 0
    while (file.size - start >= HEADER_SIZE + CORE_SIZE) {
        val blocks = file[start + 1].toInt() and 0xFF
        val length = HEADER_SIZE + CORE_SIZE + Block.entries.filter { it.isIn(blocks) }.sumOf { it.size } + CRC_SIZE
        val complete = file.size - start >= length
        records += decodeRecord(file, start, blocks, length, complete)
        if (!complete) break
        start += length
    }
    return records
}

private fun decodeRecord(file: ByteArray, start: Int, blocks: Int, length: Int, complete: Boolean): HistoryMeasurement {
    // The history type, the first byte, is 0 for the only layout there is so far; it is not checked.
    val fields = FieldReader(file, start + HEADER_SIZE)
    val core = HistoryMeasurement(
        timestamp = fields.u32(),
        temperature = fields.celsius(),
        humidity = fields.u8().takeIf { it != NO_DATA_U8 },
        pressure = fields.u32().takeIf { it != NO_DATA_U32 }?.let { it / 10.0 },
        batteryLevel = fields.u8().takeIf { it != NO_DATA_U8 },
        statusFlags = fields.u16(),
        crcValid = false,
    )
    if (!complete) return core

    var record = core
    // The blocks are written in this order, which is not the order of their bits.
    if (Block.VOC.isIn(blocks)) {
        record = record.copy(vocIndex = fields.u16(), vocPpb = fields.u16(), noxIndex = fields.u16())
    }
    if (Block.CO2.isIn(blocks)) {
        record = record.copy(co2Ppm = fields.u16())
    }
    if (Block.PM.isIn(blocks)) {
        record = record.copy(pm1 = fields.mass(), pm25 = fields.mass(), pm10 = fields.mass())
    }
    if (Block.GPS.isIn(blocks)) {
        record = record.copy(latitude = fields.degrees(), longitude = fields.degrees())
    }
    if (Block.PM_EXTENDED.isIn(blocks)) {
        record = record.copy(
            pm05Particles = fields.u16(),
            pm1Particles = fields.u16(),
            pm25Particles = fields.u16(),
            pm10Particles = fields.u16(),
            typicalParticleSize = fields.u16() / 10.0,
        )
    }
    // GPS_EXTENDED (signal strength, altitude, satellites, position error) is not kept.
    val crcAt = start + length - CRC_SIZE
    return record.copy(crcValid = crc8(file, start, crcAt) == (file[crcAt].toInt() and 0xFF))
}

private fun FieldReader.mass(): Double = AtmotubePmReading.decodeMass(u16())
