package com.gztproject.airlibre.core

/**
 * PM and GPS settings from the PRO 2 shell, matching the official app.
 *
 * `pm status` is `state mode charging timer`.
 * `pm mode <mode> <charging>` stores the interval and whether PM runs while charging.
 * `gnss status` is `state mode timer`.
 * `gnss mode <mode>` and `gnss timer <minutes>` match Always on, Timer, and Always off.
 */
enum class PmSensorState(val code: Int) {
    OFF(0),
    ON(1),
}

enum class PmMode(val code: Int, val label: Phrase) {
    ON_DEMAND(0, Phrase.PM_MODE_ON_DEMAND),
    ALWAYS_ON(1, Phrase.PM_MODE_ALWAYS_ON),
    MIN_15(2, Phrase.PM_MODE_15_MINUTES),
    MIN_10(3, Phrase.PM_MODE_10_MINUTES),
    MIN_5(4, Phrase.PM_MODE_5_MINUTES),
}

enum class GnssSensorState(val code: Int) {
    OFF(0),
    ON(1),
}

enum class GnssMode(val code: Int, val label: Phrase) {
    ALWAYS_OFF(0, Phrase.GNSS_MODE_ALWAYS_OFF),
    TIMER(1, Phrase.GNSS_MODE_TIMER),
    ALWAYS_ON(2, Phrase.GNSS_MODE_ALWAYS_ON),
}

data class PmStatus(
    val state: PmSensorState,
    val mode: PmMode,
    val charging: Boolean,
    val timer: String,
)

data class GnssStatus(
    val state: GnssSensorState,
    val mode: GnssMode,
    val timerMinutes: Int,
)

val pmModeChoices: List<PmMode> = listOf(
    PmMode.ALWAYS_ON,
    PmMode.MIN_5,
    PmMode.MIN_10,
    PmMode.MIN_15,
    PmMode.ON_DEMAND,
)

val gnssModeChoices: List<GnssMode> = listOf(
    GnssMode.ALWAYS_ON,
    GnssMode.TIMER,
    GnssMode.ALWAYS_OFF,
)

/** Pulls `3.1.0` out of a shell reply such as `"version app 3.1.0"` or a reply with a leading newline. */
fun parseFirmwareVersion(output: String): String? =
    Regex("""(\d+\.\d+\.\d+)""").find(output)?.groupValues?.get(1)

fun parsePmStatus(raw: String): PmStatus? {
    val numbers = raw.trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
    if (numbers.size < 4) return null
    val state = numbers[numbers.size - 4]
    val mode = numbers[numbers.size - 3]
    val charging = numbers[numbers.size - 2]
    val timer = numbers[numbers.size - 1]
    val sensor = PmSensorState.entries.firstOrNull { it.code == state } ?: return null
    val interval = PmMode.entries.firstOrNull { it.code == mode } ?: return null
    if (charging != 0 && charging != 1) return null
    return PmStatus(sensor, interval, charging == 1, timer.toString())
}

fun parseGnssStatus(raw: String): GnssStatus? {
    val numbers = raw.trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
    if (numbers.size < 3) return null
    val state = numbers[numbers.size - 3]
    val mode = numbers[numbers.size - 2]
    val timer = numbers[numbers.size - 1]
    val sensor = GnssSensorState.entries.firstOrNull { it.code == state } ?: return null
    val gnssMode = GnssMode.entries.firstOrNull { it.code == mode } ?: return null
    return GnssStatus(sensor, gnssMode, timer)
}

fun pmModeArgs(mode: PmMode, charging: Boolean): Array<String> =
    arrayOf(mode.code.toString(), if (charging) "1" else "0")

fun gnssModeArg(mode: GnssMode): Array<String> = arrayOf(mode.code.toString())

fun gnssTimerArg(minutes: Int): Array<String> = arrayOf(minutes.coerceIn(1, 60).toString())

/** Editor value for the quiet-time control. A zero from the device means the usual 10 minutes. */
fun gnssTimerEditor(status: GnssStatus): Int =
    if (status.timerMinutes in 1..60) status.timerMinutes else 10

// ---- Advanced settings ------------------------------------------------------------------------
//
// These follow the vendor's command-line tool (config.py, device_config.py and test.py in
// atmotube-pro2-python). Each setter replies "ok" or "err".
//
// `interval` is `<seconds> <mode>`; `interval <1-60> <0-3>` sets both.
// `button mode` is `<mode> <pm>`; `button mode <0-5> <0|1>` sets both.
// `voc mode` is `0` or `1`. `history mode` is `0`..`3`.
// `battery status` is `<charge cycles> <health %>`. `pm clean` runs the fan cleaning.
// `identity` is a list of words, the serial number fifth.

/** How the readings inside one interval become the reported value. */
enum class IntervalMode(val code: Int, val label: Phrase) {
    AVERAGE(0, Phrase.INTERVAL_MODE_AVERAGE),
    MEDIAN(1, Phrase.INTERVAL_MODE_MEDIAN),
    MIN(2, Phrase.INTERVAL_MODE_LOWEST),
    MAX(3, Phrase.INTERVAL_MODE_HIGHEST),
}

data class ReadingInterval(val seconds: Int, val mode: IntervalMode)

/** What a press of the device button shows on its light. */
enum class ButtonMode(val code: Int, val label: Phrase) {
    OFF(0, Phrase.BUTTON_MODE_OFF),
    AQS(1, Phrase.BUTTON_MODE_SCORE),
    CO2(2, Phrase.METRIC_CO2),
    TVOC(3, Phrase.METRIC_TVOC),
    NOX(4, Phrase.METRIC_NOX),
    PM(5, Phrase.BUTTON_MODE_PARTICLES),
}

data class ButtonSetting(val mode: ButtonMode, val startsPm: Boolean)

/** What the device stores in each record of its memory. */
enum class HistoryMode(val code: Int, val label: Phrase) {
    DEFAULT(0, Phrase.HISTORY_MODE_STANDARD),
    EXTENDED_PM(1, Phrase.HISTORY_MODE_PARTICLES),
    EXTENDED_GPS(2, Phrase.HISTORY_MODE_GPS),
    EXTENDED_PM_GPS(3, Phrase.HISTORY_MODE_BOTH),
}

data class BatteryHealth(val cycles: Int, val healthPercent: Int)

const val INTERVAL_MIN_S = 1
const val INTERVAL_MAX_S = 60

private fun words(raw: String): List<String> = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

/**
 * The reply's words when there are exactly [count] of them and all are whole numbers, after any
 * echoed command words in front. Null otherwise.
 */
private fun lastNumbers(raw: String, count: Int): List<String>? =
    words(raw).dropWhile { it.toIntOrNull() == null }.takeIf { it.size == count && it.all { w -> w.toIntOrNull() != null } }

fun parseReadingInterval(raw: String): ReadingInterval? {
    val parts = lastNumbers(raw, 2) ?: return null
    val seconds = parts[0].toIntOrNull()?.takeIf { it in INTERVAL_MIN_S..INTERVAL_MAX_S } ?: return null
    val mode = IntervalMode.entries.firstOrNull { it.code == parts[1].toIntOrNull() } ?: return null
    return ReadingInterval(seconds, mode)
}

fun readingIntervalArgs(interval: ReadingInterval): Array<String> =
    arrayOf(interval.seconds.coerceIn(INTERVAL_MIN_S, INTERVAL_MAX_S).toString(), interval.mode.code.toString())

fun parseButtonSetting(raw: String): ButtonSetting? {
    val parts = lastNumbers(raw, 2) ?: return null
    val mode = ButtonMode.entries.firstOrNull { it.code == parts[0].toIntOrNull() } ?: return null
    val pm = parts[1].toIntOrNull()?.takeIf { it == 0 || it == 1 } ?: return null
    return ButtonSetting(mode, pm == 1)
}

fun buttonSettingArgs(setting: ButtonSetting): Array<String> =
    arrayOf(setting.mode.code.toString(), if (setting.startsPm) "1" else "0")

/** True when the VOC and NOx sensor runs, false when it is switched off, null when unreadable. */
fun parseVocMode(raw: String): Boolean? = when (words(raw).lastOrNull()) {
    "0" -> false
    "1" -> true
    else -> null
}

fun vocModeArgs(on: Boolean): Array<String> = arrayOf(if (on) "1" else "0")

fun parseHistoryMode(raw: String): HistoryMode? {
    val parts = lastNumbers(raw, 1) ?: return null
    return HistoryMode.entries.firstOrNull { it.code == parts[0].toIntOrNull() }
}

fun historyModeArgs(mode: HistoryMode): Array<String> = arrayOf(mode.code.toString())

fun parseBatteryHealth(raw: String): BatteryHealth? {
    val parts = words(raw).dropWhile { it.toIntOrNull() == null }
    if (parts.size < 2) return null
    val cycles = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val health = parts[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
    return BatteryHealth(cycles, health)
}

/** Serial number from `identity`, the fifth word as in the vendor's tool. */
fun parseSerial(raw: String): String? {
    val parts = words(raw)
    return parts.getOrNull(4)?.takeIf { parts.size >= 5 && it.length in 4..40 && it != "err" }
}
