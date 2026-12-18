package com.gztproject.airlibre.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdvancedSettingsTest {
    @Test
    fun readingInterval() {
        assertEquals(ReadingInterval(60, IntervalMode.AVERAGE), parseReadingInterval("60 0"))
        assertEquals(ReadingInterval(1, IntervalMode.MAX), parseReadingInterval("\n1 3\n"))
        assertNull(parseReadingInterval("61 0"))
        assertNull(parseReadingInterval("0 0"))
        assertNull(parseReadingInterval("60 4"))
        assertNull(parseReadingInterval("err"))
        assertNull(parseReadingInterval("60"))
        assertEquals(ReadingInterval(60, IntervalMode.AVERAGE), parseReadingInterval("interval 60 0"))
        assertNull(parseReadingInterval("60 0 1"))
        assertArrayEquals(arrayOf("10", "1"), readingIntervalArgs(ReadingInterval(10, IntervalMode.MEDIAN)))
        assertArrayEquals(arrayOf("60", "0"), readingIntervalArgs(ReadingInterval(600, IntervalMode.AVERAGE)))
    }

    @Test
    fun buttonSetting() {
        assertEquals(ButtonSetting(ButtonMode.AQS, true), parseButtonSetting("1 1"))
        assertEquals(ButtonSetting(ButtonMode.PM, false), parseButtonSetting("5 0"))
        assertEquals(ButtonSetting(ButtonMode.TVOC, false), parseButtonSetting("3 0"))
        assertNull(parseButtonSetting("6 0"))
        assertNull(parseButtonSetting("1 2"))
        assertNull(parseButtonSetting("err"))
        assertArrayEquals(arrayOf("4", "1"), buttonSettingArgs(ButtonSetting(ButtonMode.NOX, true)))
    }

    @Test
    fun vocAndHistoryMode() {
        assertEquals(true, parseVocMode("1"))
        assertEquals(false, parseVocMode(" 0\n"))
        assertNull(parseVocMode("err"))
        assertArrayEquals(arrayOf("0"), vocModeArgs(false))
        assertEquals(HistoryMode.EXTENDED_PM_GPS, parseHistoryMode("3"))
        assertEquals(HistoryMode.DEFAULT, parseHistoryMode("0"))
        assertNull(parseHistoryMode("4"))
        assertNull(parseHistoryMode("ok"))
        assertEquals(HistoryMode.EXTENDED_PM, parseHistoryMode("history mode 1"))
        assertEquals(true, parseVocMode("voc mode 1"))
        assertEquals(BatteryHealth(12, 98), parseBatteryHealth("battery status 12 98"))
        assertArrayEquals(arrayOf("2"), historyModeArgs(HistoryMode.EXTENDED_GPS))
    }

    @Test
    fun batteryHealth() {
        assertEquals(BatteryHealth(12, 98), parseBatteryHealth("12 98"))
        assertEquals(BatteryHealth(0, 100), parseBatteryHealth("0 100 extra"))
        assertNull(parseBatteryHealth("12 101"))
        assertNull(parseBatteryHealth("-1 90"))
        assertNull(parseBatteryHealth("err"))
    }

    @Test
    fun serialIsTheFifthWord() {
        assertEquals("AP2X123456", parseSerial("a b c d AP2X123456 f"))
        assertNull(parseSerial("a b c d"))
        assertNull(parseSerial("err"))
    }
}
