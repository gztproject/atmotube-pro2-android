package com.gztproject.airlibre.core

import com.gztproject.airlibre.data.toRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Packets and history records built field by field from the API specification v1.5. */
class PacketsTest {
    private fun bytes(size: Int, fill: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

    private fun ByteBuffer.u8(value: Int) = put(value.toByte())
    private fun ByteBuffer.u16(value: Int) = putShort(value.toShort())
    private fun ByteBuffer.u32(value: Long) = putInt(value.toInt())

    @Test
    fun dataPacketMarkersAreNotReadings() {
        val packet = bytes(18) {
            u16(0x7FFF); u8(0xFF); u32(0xFFFFFFFFL)
            u16(0xFFFF); u16(0xFFFE); u16(1); u16(0xFFFF)
            u8(0xFF); u16(1 shl 13)
        }
        val reading = AtmotubeReading.parse(packet, "AA:BB")!!
        assertNull(reading.temperature)
        assertEquals(AtmotubeReading.NO_HUMIDITY, reading.humidity)
        assertEquals(AtmotubeReading.NO_PRESSURE, reading.pressure, 0.0)
        assertEquals(1 shl 13, reading.errorFlags)
        val values = readingValues(reading, keepClimateWhileCharging = true)
        for (metric in listOf(Metric.TEMPERATURE, Metric.HUMIDITY, Metric.PRESSURE, Metric.VOC, Metric.TVOC, Metric.CO2, Metric.BATTERY)) {
            assertNull(metric.name, values[metric])
        }
        assertEquals(1.0, values[Metric.NOX]!!, 0.0)
        val shown = climateReadout(reading.temperature, reading.humidity, reading.pressure, reading.errorFlags, EnglishPhrasebook)
        assertEquals("—", shown.temperature)
        assertEquals("—", shown.humidity)
        assertEquals("—", shown.pressure)
    }

    @Test
    fun dataPacketWithoutFlagsHasNone() {
        val packet = bytes(16) { u16(-550); u8(40); u32(10132); u16(100); u16(250); u16(1); u16(650); u8(87) }
        val reading = AtmotubeReading.parse(packet, "AA:BB")!!
        assertEquals(-5.5, reading.temperature!!, 1e-9)
        assertEquals(1013.2, reading.pressure, 1e-9)
        assertEquals(87, reading.batteryLevel)
        assertEquals(0, reading.errorFlags)
        assertNull(AtmotubeReading.parse(packet.copyOf(15), "AA:BB"))
    }

    @Test
    fun pmPacket() {
        val packet = bytes(16) {
            u16(0x8000 or 12); u16(155); u16(0xFFFE)
            u16(900); u16(950); u16(960); u16(0xFFFF); u16(8)
        }
        val pm = AtmotubePmReading.parse(packet)!!
        assertEquals(12.0, pm.pm1, 0.0)
        assertEquals(15.5, pm.pm25, 1e-9)
        assertTrue(pm.pm10 in AtmotubeReading.heatingValues)
        assertEquals(900, pm.pm05Particles)
        assertEquals(0.8, pm.typicalParticleSize, 1e-9)
        val values = pmValues(pm)
        assertNull(values[Metric.PM10])
        assertNull(values[Metric.PM10_COUNT])
        assertEquals(960.0, values[Metric.PM25_COUNT]!!, 0.0)
        assertNull(AtmotubePmReading.parse(packet.copyOf(15)))
    }

    @Test
    fun gpsPacket() {
        val packet = bytes(18) {
            putInt(46_050_000); putInt(-14_500_000)
            u8(1); u8(2); u8(3); u8(4)
            u16(-12); u8(7); u8(12); u16(5)
        }
        val gps = AtmotubeGpsReading.parse(packet)!!
        assertEquals(46.05, gps.latitude, 1e-9)
        assertEquals(-14.5, gps.longitude, 1e-9)
        assertEquals(-12, gps.altitude)
        assertEquals(7, gps.satellitesFixed)
        assertEquals(12, gps.satellitesInView)
        assertEquals(5, gps.accuracy)
        assertTrue(gpsHasFix(gps))
        assertNull(AtmotubeGpsReading.parse(packet.copyOf(17)))
    }

    /** A history record with the given blocks, closed by its CRC. */
    private fun record(blocks: Int, timestamp: Long, flags: Int = 0, body: ByteBuffer.() -> Unit = {}): ByteArray {
        val optional = listOf(1 to 6, 2 to 2, 4 to 6, 8 to 10, 16 to 8, 32 to 10).filter { blocks and it.first != 0 }.sumOf { it.second }
        val content = bytes(16 + optional) {
            u8(0); u8(blocks)
            u32(timestamp); u16(2150); u8(45); u32(10132); u8(80); u16(flags)
            body()
        }
        return content + crc8(content).toByte()
    }

    @Test
    fun historyRecordWithEveryBlock() {
        val file = record(0x3F, 1_800_000_000L) {
            u16(100); u16(250); u16(1)
            u16(650)
            u16(0x8000 or 12); u16(155); u16(200)
            putInt(46_050_000); putInt(14_500_000)
            u16(900); u16(950); u16(960); u16(965); u16(8)
            put(ByteArray(10))
        }
        val parsed = parseHistory(file).single()
        assertTrue(parsed.crcValid)
        assertEquals(1_800_000_000L, parsed.timestamp)
        assertEquals(21.5, parsed.temperature!!, 1e-9)
        assertEquals(650, parsed.co2Ppm)
        assertEquals(15.5, parsed.pm25!!, 1e-9)
        assertEquals(46.05, parsed.latitude!!, 1e-9)
        assertEquals(965, parsed.pm10Particles)

        val row = parsed.toRow()
        assertEquals(1_800_000_000_000L, row.timestamp)
        assertEquals(12.0, row.values[Metric.PM1]!!, 0.0)
        assertEquals(250.0, row.values[Metric.TVOC]!!, 0.0)
        assertEquals(0.8, row.values[Metric.PARTICLE_SIZE]!!, 1e-9)
        assertEquals(14.5, row.longitude!!, 1e-9)
    }

    @Test
    fun everyHistoryRecordIsCheckedOnItsOwn() {
        val file = record(0x02, 1_800_000_000L) { u16(650) } +
            record(0x00, 1_800_000_060L) +
            record(0x02, 1_800_000_120L) { u16(700) }
        val parsed = parseHistory(file)
        assertEquals(listOf(true, true, true), parsed.map { it.crcValid })
        assertEquals(listOf(650, null, 700), parsed.map { it.co2Ppm })

        // Damage in the middle record does not spread to the one after it.
        val damaged = file.copyOf()
        damaged[19 + 6] = (damaged[19 + 6] + 1).toByte()
        assertEquals(listOf(true, false, true), parseHistory(damaged).map { it.crcValid })
    }

    @Test
    fun cutOffHistoryRecordCountsAsDamaged() {
        val first = record(0x00, 1_800_000_000L)
        val second = record(0x02, 1_800_000_060L) { u16(650) }
        // Header and core values are there, the rest is not: reported, and not valid.
        assertEquals(listOf(true, false), parseHistory(first + second.copyOf(17)).map { it.crcValid })
        // Less than that is ignored.
        assertEquals(listOf(true), parseHistory(first + second.copyOf(15)).map { it.crcValid })
        assertTrue(parseHistory(ByteArray(0)).isEmpty())
    }

    @Test
    fun historyLeavesClimateOutWhileCharging() {
        val charging = parseHistory(record(0x00, 1_800_000_000L, flags = 1 shl 14)).single().toRow()
        assertNull(charging.values[Metric.TEMPERATURE])
        assertNull(charging.values[Metric.HUMIDITY])
        assertEquals(1013.2, charging.values[Metric.PRESSURE]!!, 1e-9)

        val idle = parseHistory(record(0x00, 1_800_000_000L)).single().toRow()
        assertEquals(21.5, idle.values[Metric.TEMPERATURE]!!, 1e-9)
        assertEquals(45.0, idle.values[Metric.HUMIDITY]!!, 0.0)
        assertFalse(chargingSkewsClimate(idle.flags!!))
    }
}
