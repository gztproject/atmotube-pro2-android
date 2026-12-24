package com.gztproject.airlibre.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AdvertisementTest {
    private fun payload(
        battery: Int = 87,
        flags: Int = 0,
        fw: Triple<Int, Int, Int> = Triple(3, 1, 0),
        temperature: Int = 2345,
        humidity: Int = 45,
        pressure: Long = 10132,
        vocIndex: Int = 100,
        vocPpb: Int = 250,
        noxIndex: Int = 1,
        co2: Int = 650,
        pm1: Int = 0x8000 or 12,
        pm25: Int = 155,
        pm10: Int = 0x8000 or 20,
    ): ByteArray = ByteBuffer.allocate(27).order(ByteOrder.LITTLE_ENDIAN)
        .put(battery.toByte()).putShort(flags.toShort())
        .put(fw.first.toByte()).put(fw.second.toByte()).put(fw.third.toByte())
        .putShort(temperature.toShort()).put(humidity.toByte()).putInt(pressure.toInt())
        .putShort(vocIndex.toShort()).putShort(vocPpb.toShort()).putShort(noxIndex.toShort()).putShort(co2.toShort())
        .putShort(pm1.toShort()).putShort(pm25.toShort()).putShort(pm10.toShort())
        .array()

    @Test
    fun decodesEveryField() {
        val advert = parseAdvertisement(payload(), "AA:BB")!!
        assertEquals("3.1.0", advert.firmware)
        val values = readingValues(advert.reading, keepClimateWhileCharging = true) + pmValues(advert.pm)
        assertEquals(23.45, values[Metric.TEMPERATURE]!!, 1e-9)
        assertEquals(45.0, values[Metric.HUMIDITY]!!, 1e-9)
        assertEquals(1013.2, values[Metric.PRESSURE]!!, 1e-9)
        assertEquals(100.0, values[Metric.VOC]!!, 1e-9)
        assertEquals(250.0, values[Metric.TVOC]!!, 1e-9)
        assertEquals(1.0, values[Metric.NOX]!!, 1e-9)
        assertEquals(650.0, values[Metric.CO2]!!, 1e-9)
        assertEquals(87.0, values[Metric.BATTERY]!!, 1e-9)
        assertEquals(12.0, values[Metric.PM1]!!, 1e-9)
        assertEquals(15.5, values[Metric.PM25]!!, 1e-9)
        assertEquals(20.0, values[Metric.PM10]!!, 1e-9)
        assertEquals("AA:BB", advert.reading.deviceMac)
    }

    @Test
    fun broadcastHasNoParticleCountsOrSize() {
        val values = pmValues(parseAdvertisement(payload(), "x")!!.pm)
        assertNull(values[Metric.PM05_COUNT])
        assertNull(values[Metric.PM10_COUNT])
        assertNull(values[Metric.PARTICLE_SIZE])
    }

    @Test
    fun negativeTemperature() {
        val advert = parseAdvertisement(payload(temperature = -550), "x")!!
        assertEquals(-5.5, advert.reading.temperature!!, 1e-9)
    }

    @Test
    fun missingValuesBecomeNull() {
        val advert = parseAdvertisement(
            payload(temperature = 0x7FFF, humidity = 0xFF, pressure = 0xFFFFFFFFL, co2 = 0xFFFE, vocIndex = 0xFFFF, pm1 = 0xFFFF, pm25 = 0xFFFF, pm10 = 0xFFFE),
            "x",
        )!!
        val values = readingValues(advert.reading, keepClimateWhileCharging = true) + pmValues(advert.pm)
        for (metric in listOf(Metric.TEMPERATURE, Metric.HUMIDITY, Metric.PRESSURE, Metric.CO2, Metric.VOC, Metric.PM1, Metric.PM25, Metric.PM10)) {
            assertNull(metric.name, values[metric])
        }
        assertFalse(pmIsLive(advert.pm))
    }

    @Test
    fun pmSensorOnIsLive() {
        assertTrue(pmIsLive(parseAdvertisement(payload(), "x")!!.pm))
    }

    @Test
    fun flagsCarryThrough() {
        val advert = parseAdvertisement(payload(flags = (1 shl 14) or (1 shl 3)), "x")!!
        assertEquals((1 shl 14) or (1 shl 3), advert.reading.errorFlags)
        // Climate readings are not recorded while charging, as with a connected device.
        assertNull(readingValues(advert.reading, keepClimateWhileCharging = false)[Metric.TEMPERATURE])
    }

    @Test
    fun rejectsOtherPayloads() {
        assertNull(parseAdvertisement(ByteArray(26), "x"))
        assertNull(parseAdvertisement(ByteArray(28), "x"))
        assertNull(parseAdvertisement(ByteArray(27), "x"))
        assertNull(parseAdvertisement(ByteArray(27) { 0xFF.toByte() }, "x"))
        assertNotNull(parseAdvertisement(payload(fw = Triple(3, 2, 4)), "x"))
    }

    @Test
    fun freshnessFollowsThePeriod() {
        assertEquals(45_000L, PassiveMode.freshMs(0))
        assertEquals(105_000L, PassiveMode.freshMs(60))
        assertEquals("Every 5 minutes", PassiveMode.periodLabel(300, EnglishPhrasebook))
    }
}
