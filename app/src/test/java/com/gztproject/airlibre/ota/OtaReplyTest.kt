package com.gztproject.airlibre.ota

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtaReplyTest {
    @Test
    fun updateOffered() {
        val offer = parseOtaReply("""{"status":0,"data":{"ver":"3.1.2","url":"https:\/\/files.example\/fw_3.1.2.bin"}}""")
        assertEquals(OfferedFirmware("3.1.2", "https://files.example/fw_3.1.2.bin"), offer)
    }

    @Test
    fun realReplyWithNotesAndSwitchTime() {
        // The server's reply for firmware 3.0.0 on 18 December 2026, release notes shortened.
        val offer = parseOtaReply(
            """{"status":0,"data":{"ver":"3.1.1","mandatory":false,"switch_time":80,"release_notes":{"de":"Verbessert","en":"Improved Bluetooth connection stability\nAddressed a connectivity issue affecting iOS"},"url":"https://ota2.atmotube.com/public/files/atmotube_pro_ota-3.1.1_1788531275475.bin"}}""",
        )!!
        assertEquals("3.1.1", offer.version)
        assertEquals(80, offer.switchSeconds)
        assertEquals("Improved Bluetooth connection stability\nAddressed a connectivity issue affecting iOS", offer.notes)
        assertEquals("https://ota2.atmotube.com/public/files/atmotube_pro_ota-3.1.1_1788531275475.bin", offer.url)
    }

    @Test
    fun anythingElseMeansNoUpdate() {
        assertNull(parseOtaReply("""{"status":1}"""))
        assertNull(parseOtaReply("""{"status":0,"data":{}}"""))
        assertNull(parseOtaReply("""{"status":0}"""))
        assertNull(parseOtaReply("not json"))
        assertNull(parseOtaReply(""))
    }

    @Test
    fun refusesAnInsecureDownload() {
        assertNull(parseOtaReply("""{"status":0,"data":{"ver":"3.1.2","url":"http://files.example/fw.bin"}}"""))
    }

    @Test
    fun checkAddressCarriesMacAndVersion() {
        assertEquals(
            "https://ota2.atmotube.com/api/v1-public/ota?mac=AA%3ABB%3ACC%3ADD%3AEE%3A0F&fw=3.0.17",
            otaCheckUrl("AA:BB:CC:DD:EE:0F", "3.0.17"),
        )
    }
}
