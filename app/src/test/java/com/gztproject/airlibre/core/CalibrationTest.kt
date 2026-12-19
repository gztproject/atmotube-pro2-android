package com.gztproject.airlibre.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class CalibrationTest {
    private val minute = 60_000L

    /** One sample every [stepMs] from [from] to [to], inclusive, with values from [ppm]. */
    private fun samples(from: Long, to: Long, stepMs: Long = 10_000L, ppm: (Long) -> Int = { 425 }): List<Co2Sample> =
        (from..to step stepMs).map { Co2Sample(it, ppm(it)) }

    @Test
    fun co2ArgsAreClampedToTheAcceptedRange() {
        assertArrayEquals(arrayOf("420"), co2CalibrationArgs(420))
        assertArrayEquals(arrayOf("400"), co2CalibrationArgs(-1))
        assertArrayEquals(arrayOf("2000"), co2CalibrationArgs(6_000))
    }

    @Test
    fun shellOkIsTrimmedAndCaseInsensitive() {
        assertTrue(isShellOk("ok"))
        assertTrue(isShellOk(" OK\n"))
        assertFalse(isShellOk("err"))
        assertFalse(isShellOk(""))
        assertTrue(isShellOk("time ok"))
        assertTrue(isShellOk("ok\u0000"))
        assertFalse(isShellOk("ok err"))
    }

    @Test
    fun anAttemptIsAcceptedOnlyOnAnOkReply() {
        assertEquals(Co2Attempt.Accepted(5L, 420, 612), co2Attempt(5L, 420, 612, answered = true, ok = true, output = "calibration_co2 ok\n"))
        // An answer that is not ok is a refusal, with or without an error code.
        assertEquals(Co2Attempt.Refused(5L, 420, "calibration_co2 err"), co2Attempt(5L, 420, 612, true, true, " calibration_co2 err\n"))
        assertEquals(Co2Attempt.Refused(5L, 420, "Error 3"), co2Attempt(5L, 420, 612, answered = true, ok = false, output = "Error 3"))
        assertEquals(Co2Attempt.Refused(5L, 420, ""), co2Attempt(5L, 420, null, true, true, ""))
        // No answer leaves it open whether the device calibrated.
        assertEquals(Co2Attempt.Unanswered(5L, 420, "Timeout"), co2Attempt(5L, 420, 612, answered = false, ok = false, output = "Timeout"))
    }

    @Test
    fun anAcceptedCalibrationShowsAsDoneWhileTheSteadyWindowRestarts() {
        val accepted = Co2Attempt.Accepted(at = 10 * minute, ppm = 420, readBefore = 612)
        assertTrue(co2ResultShown(accepted, 10 * minute))
        // The steady window starts over after a calibration; the result outlasts it.
        assertTrue(co2ResultShown(accepted, 10 * minute + Calibration.STEADY_WINDOW_MS + Calibration.MAX_SAMPLE_GAP_MS))
        assertFalse(co2ResultShown(accepted, 10 * minute + Calibration.CO2_RESULT_SHOWN_MS))
        assertFalse(co2ResultShown(Co2Attempt.Refused(10 * minute, 420, "err"), 10 * minute))
        assertFalse(co2ResultShown(Co2Attempt.Unanswered(10 * minute, 420, "Timeout"), 10 * minute))
        assertFalse(co2ResultShown(null, 10 * minute))
    }

    @Test
    fun parsesOffsetsInTheVendorFormat() {
        assertEquals(ClimateOffsets(1.0, 2), parseClimateOffsets("1.0 2"))
        assertEquals(ClimateOffsets(-0.5, -3), parseClimateOffsets(" -0.5 -3\n"))
        assertEquals(ClimateOffsets(0.0, 0), parseClimateOffsets("0 0"))
        assertNull(parseClimateOffsets("err"))
        assertNull(parseClimateOffsets("1.0"))
        assertNull(parseClimateOffsets("9.0 2"))
        assertNull(parseClimateOffsets("1.0 20"))
    }

    @Test
    fun offsetArgsUseADotAndAreClamped() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            assertArrayEquals(arrayOf("1.5", "-2"), climateOffsetArgs(ClimateOffsets(1.5, -2)))
            assertArrayEquals(arrayOf("-5.0", "10"), climateOffsetArgs(ClimateOffsets(-7.3, 15)))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun offsetFromReferenceAddsTheDifference() {
        assertEquals(-1.2, offsetFromReference(current = 0.0, measured = 23.4, reference = 22.2), 1e-9)
        assertEquals(-0.7, offsetFromReference(current = 0.5, measured = 23.4, reference = 22.2), 1e-9)
    }

    @Test
    fun readyAfterFiveSteadyMinutes() {
        val now = 10 * minute
        val result = co2Readiness(samples(now - 6 * minute, now) { 420 + (it / 10_000L % 3).toInt() }, now, false, 420)
        assertTrue(result is Co2Readiness.Ready)
        result as Co2Readiness.Ready
        assertEquals(421, result.mean)
        assertFalse(result.farFromReference)
    }

    @Test
    fun settlingCountsDownUntilTheWindowIsCovered() {
        val now = 10 * minute
        val result = co2Readiness(samples(now - 2 * minute, now), now, false, 420)
        assertTrue(result is Co2Readiness.Settling)
        assertEquals(3 * minute, (result as Co2Readiness.Settling).remainingMs)
    }

    @Test
    fun aMovingReadingIsUnsteady() {
        val now = 10 * minute
        val rising = samples(now - 6 * minute, now) { 420 + ((it - (now - 6 * minute)) / 5_000L).toInt() }
        assertTrue(co2Readiness(rising, now, false, 420) is Co2Readiness.Unsteady)
    }

    @Test
    fun aGapRestartsTheWindow() {
        val now = 10 * minute
        val before = samples(now - 8 * minute, now - 4 * minute)
        val after = samples(now - 2 * minute, now)
        assertTrue(co2Readiness(before + after, now, false, 420) is Co2Readiness.Settling)
    }

    @Test
    fun noRecentReadingOrChargingBlocks() {
        val now = 10 * minute
        assertEquals(Co2Readiness.NoReading, co2Readiness(emptyList(), now, false, 420))
        assertEquals(Co2Readiness.NoReading, co2Readiness(samples(now - 8 * minute, now - 3 * minute), now, false, 420))
        assertEquals(Co2Readiness.Charging, co2Readiness(samples(now - 6 * minute, now), now, true, 420))
    }

    @Test
    fun indoorAirIsFlaggedAgainstAnOutdoorReference() {
        val now = 10 * minute
        val indoor = samples(now - 6 * minute, now) { 800 }
        val result = co2Readiness(indoor, now, false, 420) as Co2Readiness.Ready
        assertTrue(result.farFromReference)
        assertFalse((co2Readiness(indoor, now, false, 790) as Co2Readiness.Ready).farFromReference)
    }
}
