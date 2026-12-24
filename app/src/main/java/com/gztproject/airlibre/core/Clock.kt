package com.gztproject.airlibre.core

/**
 * Pattern for a time of day in the phone's clock setting: "14:05" on a 24-hour clock, "2:05 PM" on
 * a 12-hour one. The setting belongs to the phone, not to the language, so callers read it from
 * Android and pass it in.
 */
fun clockPattern(use24Hour: Boolean): String = if (use24Hour) "HH:mm" else "h:mm a"
