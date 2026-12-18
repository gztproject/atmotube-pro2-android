package com.gztproject.airlibre.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceClockTest {
    private val phone = 1_766_000_000_000L // ms

    @Test
    fun parsesUnixSeconds() {
        assertEquals(1_766_000_000L, parseDeviceTime(" 1766000000\n"))
        assertEquals(12L, parseDeviceTime("12"))
        assertNull(parseDeviceTime("err"))
        assertNull(parseDeviceTime("-1"))
        assertNull(parseDeviceTime(""))
        assertEquals(1_766_000_000L, parseDeviceTime("time 1766000000"))
    }

    @Test
    fun setsOnlyWhenOffOrUnknown() {
        assertFalse(deviceClockNeedsSet(1_766_000_000L, phone))
        assertFalse(deviceClockNeedsSet(1_766_000_030L, phone))
        assertTrue(deviceClockNeedsSet(1_766_000_031L, phone))
        assertTrue(deviceClockNeedsSet(1_765_999_900L, phone))
        assertTrue(deviceClockNeedsSet(86_400L, phone)) // reset to 1970
        assertTrue(deviceClockNeedsSet(null, phone))
    }

    @Test
    fun setArgumentIsWholeSeconds() {
        assertArrayEquals(arrayOf("1766000000"), deviceTimeArgs(phone + 999))
    }

    @Test
    fun keptFileNamesAreSafe() {
        assertEquals("1700_lfs_h_new_123.bin", keptHistoryFileName("/lfs/h_new/123", 1700))
        assertEquals("1700_a_b_c.bin", keptHistoryFileName("a b/c", 1700))
        assertEquals("1700_history.bin", keptHistoryFileName("/", 1700))
    }
}
