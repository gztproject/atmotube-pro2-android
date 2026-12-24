package com.gztproject.airlibre.core

private const val DAY_MS = 24L * 60L * 60L * 1000L

/**
 * Whether keeping readings for [newDays] instead of [currentDays] deletes any of them. A shorter
 * period is applied at once and cannot be undone, so the app asks first when this is true.
 *
 * [oldestMs] is the time of the oldest stored reading, or null when nothing is stored. While the
 * store has not been read yet ([storeKnown] false) a shorter period counts as deleting.
 */
fun shorterRetentionDeletes(
    newDays: Int,
    currentDays: Int,
    oldestMs: Long?,
    storeKnown: Boolean,
    nowMs: Long,
): Boolean {
    if (newDays >= currentDays) return false
    if (!storeKnown) return true
    return oldestMs != null && oldestMs < nowMs - newDays * DAY_MS
}
