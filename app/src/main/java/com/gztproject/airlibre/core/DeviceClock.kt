package com.gztproject.airlibre.core

import kotlin.math.abs

/**
 * The PRO 2 clock, from the shell: `time` answers Unix seconds (UTC), `time <seconds>` sets it
 * and answers `ok`. The device stamps its history records with this clock, so a clock that was
 * never set, or was reset by a flat battery, makes its stored readings land in 1970.
 */
object DeviceClock {
    /** Drift tolerated before the clock is set again. */
    const val MAX_DRIFT_S = 30L
}

fun parseDeviceTime(raw: String): Long? =
    raw.trim().split(Regex("\\s+")).lastOrNull()?.takeIf { it.matches(Regex("\\d{1,12}")) }?.toLongOrNull()

/** True when the device clock is unknown or further than [DeviceClock.MAX_DRIFT_S] from the phone's. */
fun deviceClockNeedsSet(deviceSeconds: Long?, phoneMillis: Long): Boolean =
    deviceSeconds == null || abs(deviceSeconds - phoneMillis / 1000) > DeviceClock.MAX_DRIFT_S

fun deviceTimeArgs(phoneMillis: Long): Array<String> = arrayOf((phoneMillis / 1000).toString())

/**
 * File name for a raw history file kept on the phone because some of its records were rejected.
 * [remote] is the device path, such as `/lfs/h_new/123`.
 */
fun keptHistoryFileName(remote: String, nowMillis: Long): String {
    val base = remote.trim('/').replace(Regex("[^A-Za-z0-9._-]+"), "_").ifEmpty { "history" }
    return "${nowMillis}_$base.bin"
}
