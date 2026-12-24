package com.gztproject.airlibre.ui.screens

import com.gztproject.airlibre.ble.LogLine
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset

class ConsoleLogTest {
    private val start = 1_700_000_000_000L // 14 November 2023, 22:13:20 UTC

    @Test
    fun theSharedLogReadsOldestFirstWithDatesAndMarks() {
        // The controller keeps the log newest first; the screen and the shared text read downwards.
        val log = listOf(
            LogLine(start + 2 * 3_600_000L, "Write failed", LogLine.Kind.ERROR),
            LogLine(start + 2_000L, "1 2 1 0", LogLine.Kind.RESPONSE),
            LogLine(start + 1_000L, "pm status", LogLine.Kind.COMMAND),
            LogLine(start, "Connected", LogLine.Kind.INFO),
        )
        assertEquals(
            """
            2023-11-14 22:13:20   Connected
            2023-11-14 22:13:21 > pm status
            2023-11-14 22:13:22   1 2 1 0
            2023-11-15 00:13:20 ! Write failed
            """.trimIndent(),
            consoleLogText(log, ZoneOffset.UTC),
        )
    }

    @Test
    fun anEmptyLogSharesNothing() {
        assertEquals("", consoleLogText(emptyList(), ZoneOffset.UTC))
    }
}
