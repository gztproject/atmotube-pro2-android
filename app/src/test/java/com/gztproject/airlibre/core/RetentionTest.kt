package com.gztproject.airlibre.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetentionTest {
    private val day = 24L * 60L * 60L * 1000L
    private val now = 1_700_000_000_000L

    @Test
    fun aShorterPeriodAsksOnlyWhenItDeletesReadings() {
        // 100 days of history, cut to 30: the older 70 days go.
        assertTrue(shorterRetentionDeletes(30, 180, oldestMs = now - 100 * day, storeKnown = true, nowMs = now))
        // Ten days of history fit in 30.
        assertFalse(shorterRetentionDeletes(30, 180, oldestMs = now - 10 * day, storeKnown = true, nowMs = now))
        // Nothing stored, nothing to lose.
        assertFalse(shorterRetentionDeletes(30, 180, oldestMs = null, storeKnown = true, nowMs = now))
    }

    @Test
    fun aShorterPeriodAsksWhileTheStoreIsNotReadYet() {
        assertTrue(shorterRetentionDeletes(30, 180, oldestMs = null, storeKnown = false, nowMs = now))
    }

    @Test
    fun aLongerOrEqualPeriodNeverAsks() {
        assertFalse(shorterRetentionDeletes(365, 180, oldestMs = now - 170 * day, storeKnown = true, nowMs = now))
        assertFalse(shorterRetentionDeletes(180, 180, oldestMs = now - 170 * day, storeKnown = false, nowMs = now))
    }
}
