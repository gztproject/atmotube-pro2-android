package com.gztproject.airlibre.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FirmwareImageTest {
    private val hash = ByteArray(32) { (it + 1).toByte() }

    private fun image(protectedTlv: Boolean = false, withHash: Boolean = true, body: Int = 64): ByteArray {
        val buffer = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN)
        val protectedSize = if (protectedTlv) 4 + 4 + 2 else 0
        buffer.putInt(0x96f3b83d.toInt()).putInt(0).putShort(32).putShort(protectedSize.toShort())
            .putInt(body).putInt(0)
            .put(3).put(1).putShort(4).putInt(77)
            .putInt(0)
        repeat(body) { buffer.put(0x55) }
        if (protectedTlv) {
            buffer.putShort(0x6908).putShort(protectedSize.toShort()).putShort(0x60).putShort(2).putShort(0x1234)
        }
        val entries = (if (withHash) 4 + 32 else 0) + 4 + 8
        buffer.putShort(0x6907).putShort((4 + entries).toShort())
        if (withHash) buffer.putShort(0x10).putShort(32).put(hash)
        buffer.putShort(0x20).putShort(8).putLong(0)
        return buffer.array().copyOf(buffer.position())
    }

    @Test
    fun readsVersionAndHash() {
        val info = inspectFirmwareImage(image())!!
        assertEquals("3.1.4", info.version)
        assertEquals(77L, info.build)
        assertEquals(hash.joinToString("") { "%02x".format(it) }, info.hashHex)
        assertEquals(image().size, info.sizeBytes)
    }

    @Test
    fun skipsAProtectedTlvBlock() {
        assertEquals("3.1.4", inspectFirmwareImage(image(protectedTlv = true))!!.version)
    }

    @Test
    fun rejectsWhatIsNotAnImage() {
        assertNull(inspectFirmwareImage(ByteArray(0)))
        assertNull(inspectFirmwareImage(ByteArray(200)))
        assertNull(inspectFirmwareImage("PK not firmware, a zip archive maybe, long enough".toByteArray()))
        assertNull(inspectFirmwareImage(image(withHash = false)))
        // Cut off before the hash.
        assertNull(inspectFirmwareImage(image().copyOf(32 + 64 + 10)))
    }

    @Test
    fun comparesVersions() {
        assertTrue(compareFirmware("3.1.0", "3.0.17")!! > 0)
        assertTrue(compareFirmware("3.0.9", "3.0.17")!! < 0)
        assertEquals(0, compareFirmware("3.1.0", " 3.1.0-rc1"))
        assertNull(compareFirmware("3.1", "3.1.0"))
        assertNull(compareFirmware(null, "3.1.0"))
    }

    @Test
    fun macReply() {
        assertEquals("AA:BB:CC:DD:EE:0F", parseDeviceMac("aa:bb:cc:dd:ee:0f\n"))
        assertEquals("AABBCCDDEE0F", parseDeviceMac("aabbccddee0f"))
        assertNull(parseDeviceMac("err"))
        assertNull(parseDeviceMac("AA:BB:CC:DD:EE"))
        assertEquals("AA:BB:CC:DD:EE:0F", parseDeviceMac("mac AA:BB:CC:DD:EE:0F"))
        assertNull(parseDeviceMac("AA:BB:CC:DD:EE:0F:11"))
    }

    @Test
    fun batteryRule() {
        assertTrue(batteryAllowsUpdate(30, charging = false))
        assertFalse(batteryAllowsUpdate(29, charging = false))
        assertTrue(batteryAllowsUpdate(5, charging = true))
        assertFalse(batteryAllowsUpdate(null, charging = false))
    }
}
