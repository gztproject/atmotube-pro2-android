package com.gztproject.airlibre.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MqttTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun publishPacket() {
        // The example in the MQTT 3.1.1 specification, without a packet id at QoS 0.
        assertArrayEquals(bytes(0x30, 5, 0, 3, 'a'.code, '/'.code, 'b'.code), Mqtt.publish("a/b", "", retain = false))
        assertArrayEquals(bytes(0x31, 7, 0, 1, 't'.code, '4'.code, '2'.code, '.'.code, '5'.code), Mqtt.publish("t", "42.5", retain = true))
    }

    @Test
    fun longPacketsUseTwoLengthBytes() {
        val packet = Mqtt.publish("t", "x".repeat(200), retain = false)
        // 3 bytes of topic field + 200 of payload = 203 = 0xCB 0x01 as a variable length.
        assertEquals(0xCB.toByte(), packet[1])
        assertEquals(1.toByte(), packet[2])
        assertEquals(3 + 203, packet.size)
    }

    @Test
    fun connectPacket() {
        val packet = Mqtt.connect("id", "user", "pw", "w", "off")
        assertEquals(0x10.toByte(), packet[0])
        assertEquals((packet.size - 2).toByte(), packet[1])
        assertArrayEquals(bytes(0, 4, 'M'.code, 'Q'.code, 'T'.code, 'T'.code, 4), packet.copyOfRange(2, 9))
        // Clean session, will, will retain, user name, password.
        assertEquals(0xE6.toByte(), packet[9])
        assertArrayEquals(bytes(0, 60), packet.copyOfRange(10, 12))
        val tail = String(packet.copyOfRange(12, packet.size), Charsets.ISO_8859_1)
        assertEquals("\u0000\u0002id\u0000\u0001w\u0000\u0003off\u0000\u0004user\u0000\u0002pw", tail)
    }

    @Test
    fun connectWithoutLoginSetsNoLoginFlags() {
        assertEquals(0x26.toByte(), Mqtt.connect("id", null, null, "w", "off")[9])
        // A password without a user name is not allowed by the protocol, so it is left out.
        assertEquals(0x26.toByte(), Mqtt.connect("id", "", "secret", "w", "off")[9])
    }

    @Test
    fun connack() {
        assertNull(Mqtt.connackProblem(bytes(0x20, 2, 0, 0), EnglishPhrasebook))
        assertEquals("Wrong user name or password", Mqtt.connackProblem(bytes(0x20, 2, 0, 4), EnglishPhrasebook))
        assertTrue(Mqtt.connackProblem(bytes(0x48, 0x54, 0x54, 0x50), EnglishPhrasebook)!!.contains("MQTT broker"))
    }

    @Test
    fun discoveryDescribesEachSensor() {
        val id = HomeAssistant.deviceId("AA:BB:CC:DD:EE:0F")
        assertEquals("atmotube_aabbccddee0f", id)
        val messages = HomeAssistant.discovery("atmotube", id, "Desk \"tube\"", "3.1.1").toMap()
        assertEquals(HomeAssistant.metrics.size, messages.size)
        val co2 = messages.getValue("homeassistant/sensor/atmotube_aabbccddee0f/co2/config")
        assertTrue(co2.contains("\"device_class\":\"carbon_dioxide\""))
        assertTrue(co2.contains("\"unit_of_measurement\":\"ppm\""))
        assertTrue(co2.contains("\"state_topic\":\"atmotube/atmotube_aabbccddee0f/co2\""))
        assertTrue(co2.contains("\"availability_topic\":\"atmotube/atmotube_aabbccddee0f/status\""))
        assertTrue(co2.contains("\"name\":\"Desk \\\"tube\\\"\""))
        assertTrue(co2.contains("\"sw_version\":\"3.1.1\""))
        val voc = messages.getValue("homeassistant/sensor/atmotube_aabbccddee0f/voc/config")
        assertFalse(voc.contains("device_class"))
        assertFalse(voc.contains("unit_of_measurement"))
    }

    @Test
    fun statesSkipMissingValues() {
        val states = HomeAssistant.states("home/air/", "dev", mapOf(Metric.CO2 to 650.4, Metric.PM25 to 15.46, Metric.TEMPERATURE to null)).toMap()
        assertEquals(mapOf("home/air/dev/co2" to "650", "home/air/dev/pm25" to "15.5"), states)
    }

    @Test
    fun prefixIsCleaned() {
        assertEquals("atmotube", HomeAssistant.cleanPrefix("  "))
        assertEquals("home/air", HomeAssistant.cleanPrefix("/home/air/"))
        assertEquals("ab", HomeAssistant.cleanPrefix("a#+ b"))
    }
}
