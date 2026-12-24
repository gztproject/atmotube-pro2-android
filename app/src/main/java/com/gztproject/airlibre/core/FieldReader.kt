package com.gztproject.airlibre.core

/**
 * Walks a byte array front to back, reading the little-endian fields the Atmotube PRO 2 uses in
 * its packets and history files. The caller checks the length first; reading past the end throws.
 */
internal class FieldReader(private val bytes: ByteArray, start: Int = 0) {
    private var position = start

    val remaining: Int get() = bytes.size - position

    fun u8(): Int = bytes[position++].toInt() and 0xFF

    fun u16(): Int = u8() or (u8() shl 8)

    fun i16(): Int = u16().toShort().toInt()

    fun u32(): Long = u16().toLong() or (u16().toLong() shl 16)

    fun i32(): Int = u32().toInt()

    fun skip(count: Int) {
        position += count
    }
}

/**
 * CRC-8 with polynomial 0x31, most significant bit first, starting from zero, over
 * [bytes] from [from] up to but not including [until]. It closes every history record.
 */
internal fun crc8(bytes: ByteArray, from: Int = 0, until: Int = bytes.size): Int {
    var crc = 0
    for (index in from until until) {
        crc = crc xor (bytes[index].toInt() and 0xFF)
        repeat(8) {
            crc = if (crc and 0x80 != 0) (crc shl 1) xor 0x31 else crc shl 1
            crc = crc and 0xFF
        }
    }
    return crc
}
