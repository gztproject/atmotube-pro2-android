package com.gztproject.atmotube.ota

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
