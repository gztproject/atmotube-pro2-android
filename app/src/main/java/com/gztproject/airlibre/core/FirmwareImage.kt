package com.gztproject.airlibre.core

/** What an MCUboot firmware image says about itself. */
data class FirmwareImageInfo(
    val version: String,
    val build: Long,
    val sizeBytes: Int,
    /** SHA-256 of the image, as the device lists it. */
    val hashHex: String,
)

object Firmware {
    /** Largest file read as an image. The device's own slot is far smaller. */
    const val MAX_IMAGE_BYTES = 8 * 1024 * 1024

    /** Below this the device may not last through an update, unless it is charging. */
    const val MIN_BATTERY_PERCENT = 30
}

private const val IMAGE_MAGIC = 0x96f3b83dL
private const val TLV_INFO_MAGIC = 0x6907
private const val TLV_PROTECTED_INFO_MAGIC = 0x6908
private const val TLV_SHA256 = 0x10
private const val HEADER_MIN = 32

/**
 * Reads the header and hash of an MCUboot image, or returns null when [data] is not one.
 *
 * Header, little endian: magic u32, load address u32, header size u16, protected TLV size u16,
 * image size u32, flags u32, then the version as major u8, minor u8, revision u16, build u32.
 * The TLV area follows the image: an info header (magic u16, total length u16) and entries of
 * type u16, length u16, value.
 */
fun inspectFirmwareImage(data: ByteArray): FirmwareImageInfo? {
    if (data.size < HEADER_MIN) return null
    fun u8(o: Int): Int = data[o].toInt() and 0xFF
    fun u16(o: Int): Int = (u8(o + 1) shl 8) or u8(o)
    fun u32(o: Int): Long = (u16(o + 2).toLong() shl 16) or u16(o).toLong()

    if (u32(0) != IMAGE_MAGIC) return null
    val headerSize = u16(8)
    val imageSize = u32(12)
    if (headerSize < HEADER_MIN || imageSize <= 0L) return null
    val version = "${u8(20)}.${u8(21)}.${u16(22)}"
    val build = u32(24)

    var offset = headerSize + imageSize
    var hash: String? = null
    // A protected TLV block, when present, comes first; the plain one holds the hash.
    while (offset + 4 <= data.size) {
        val at = offset.toInt()
        val magic = u16(at)
        val total = u16(at + 2)
        if ((magic != TLV_INFO_MAGIC && magic != TLV_PROTECTED_INFO_MAGIC) || total < 4 || offset + total > data.size) break
        var entry = at + 4
        val end = at + total
        while (entry + 4 <= end) {
            val type = u16(entry)
            val length = u16(entry + 2)
            if (entry + 4 + length > end) break
            if (type == TLV_SHA256 && length == 32) {
                hash = data.copyOfRange(entry + 4, entry + 36).joinToString("") { "%02x".format(it) }
            }
            entry += 4 + length
        }
        offset += total
    }
    return FirmwareImageInfo(version, build, data.size, hash ?: return null)
}

/** `3.1.0` as numbers, or null. Anything after a dash or plus is ignored. */
fun firmwareVersionParts(version: String?): Triple<Int, Int, Int>? {
    val parts = version?.trim()?.substringBefore("-")?.substringBefore("+")?.split(".") ?: return null
    if (parts.size < 3) return null
    val major = parts[0].toIntOrNull() ?: return null
    val minor = parts[1].toIntOrNull() ?: return null
    val patch = parts[2].toIntOrNull() ?: return null
    return Triple(major, minor, patch)
}

/** Positive when [a] is newer than [b], negative when older, 0 when equal, null when unreadable. */
fun compareFirmware(a: String?, b: String?): Int? {
    val x = firmwareVersionParts(a) ?: return null
    val y = firmwareVersionParts(b) ?: return null
    return compareValuesBy(x, y, { it.first }, { it.second }, { it.third })
}

private val MAC_WITH_SEPARATORS = Regex("""(?<![0-9A-F:-])([0-9A-F]{2}[:-]){5}[0-9A-F]{2}(?![0-9A-F:-])""")
private val MAC_PLAIN = Regex("""(?<![0-9A-F])[0-9A-F]{12}(?![0-9A-F])""")

/**
 * The address in the device's reply to `mac`, upper case and otherwise as the device wrote it,
 * which is how the vendor's tool passes it to the update server. Null when there is none.
 */
fun parseDeviceMac(raw: String): String? {
    val text = raw.uppercase()
    return (MAC_WITH_SEPARATORS.find(text) ?: MAC_PLAIN.find(text))?.value
}

/** True when the device has enough charge to be updated. */
fun batteryAllowsUpdate(percent: Int?, charging: Boolean): Boolean =
    charging || (percent != null && percent in Firmware.MIN_BATTERY_PERCENT..100)
