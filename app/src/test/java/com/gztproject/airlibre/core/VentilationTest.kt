package com.gztproject.airlibre.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt
import kotlin.random.Random

class VentilationTest {
    private val minute = 60_000L

    /** One sample a minute of an ideal decay from [from] at [ach], starting at [start]. */
    private fun decay(from: Double, ach: Double, minutes: Int, start: Long = 0L, noise: Random? = null) =
        List(minutes + 1) { i ->
            val jitter = noise?.nextInt(-4, 5) ?: 0
            Co2Sample(start + i * minute, co2After(from, i.toDouble(), ach).roundToInt() + jitter)
        }

    @Test
    fun recoversTheAirChangeRateOfAnIdealDecay() {
        for (ach in listOf(0.5, 1.0, 2.0, 6.0)) {
            val events = findDecays(decay(1600.0, ach, 60))
            assertEquals("one decay at $ach", 1, events.size)
            assertEquals(ach, events[0].ach, ach * 0.03)
            assertTrue(events[0].r2 > 0.99)
        }
    }

    @Test
    fun toleratesSensorNoise() {
        val events = findDecays(decay(1400.0, 1.5, 90, noise = Random(7)))
        assertEquals(1, events.size)
        assertEquals(1.5, events[0].ach, 0.15)
    }

    @Test
    fun fitsOnlyTheFallAfterARise() {
        // The room fills for 40 minutes, then empties and airs out.
        val rise = List(40) { i -> Co2Sample(i * minute, 600 + i * 20) }
        val fall = decay(1400.0, 2.0, 60, start = 40 * minute)
        val events = findDecays(rise + fall)
        assertEquals(1, events.size)
        assertEquals(40 * minute, events[0].start)
        assertEquals(2.0, events[0].ach, 0.1)
    }

    @Test
    fun findsSeparateDecays() {
        val first = decay(1500.0, 1.0, 45)
        val refill = List(30) { i -> Co2Sample((46 + i) * minute, 900 + i * 25) }
        val second = decay(1650.0, 3.0, 45, start = 76 * minute)
        val events = findDecays(first + refill + second)
        assertEquals(2, events.size)
        assertEquals(1.0, events[0].ach, 0.08)
        assertEquals(3.0, events[1].ach, 0.2)
    }

    @Test
    fun ignoresWhatIsNotADecay() {
        // Flat air, a short dip, a small drop, and a step from carrying the device outdoors.
        assertTrue(findDecays(List(120) { Co2Sample(it * minute, 650 + it % 3) }).isEmpty())
        assertTrue(findDecays(decay(1500.0, 2.0, 5)).isEmpty())
        assertTrue(findDecays(decay(560.0, 1.0, 60)).isEmpty()) // starts too close to outdoor air
        val carriedOut = List(20) { Co2Sample(it * minute, 1500) } + List(40) { Co2Sample((20 + it) * minute, 430) }
        assertTrue(findDecays(carriedOut).isEmpty())
    }

    @Test
    fun aGapEndsADecay() {
        val before = decay(1500.0, 1.0, 6)
        val after = decay(1300.0, 1.0, 6, start = 30 * minute)
        assertTrue(findDecays(before + after).isEmpty()) // neither half is long enough alone
    }

    @Test
    fun timeToFreshAirFollowsTheDecayLaw() {
        // Excess halves every ln2/n hours: at 2 per hour that is about 20.8 minutes.
        assertEquals(20.79, DecayEvent(0, 0, 0.0, 0.0, 2.0, 1.0).halfLifeMinutes, 0.01)
        val minutes = minutesToReach(1400.0, 800.0, 2.0)!!
        assertEquals(800.0, co2After(1400.0, minutes, 2.0), 1e-6)
        assertNull(minutesToReach(700.0, 800.0, 2.0))
        assertNull(minutesToReach(1400.0, 800.0, 0.0))
    }

    @Test
    fun ratingsCoverTheRange() {
        assertEquals(VentilationRating.VERY_LOW, ventilationRating(0.2))
        assertEquals(VentilationRating.LOW, ventilationRating(0.5))
        assertEquals(VentilationRating.ADEQUATE, ventilationRating(1.0))
        assertEquals(VentilationRating.GOOD, ventilationRating(2.5))
        assertEquals(VentilationRating.HIGH, ventilationRating(8.0))
    }
}
