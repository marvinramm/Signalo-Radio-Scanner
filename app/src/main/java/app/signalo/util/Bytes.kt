package app.signalo.util

fun ByteArray.toHex(separator: String = " "): String =
    joinToString(separator) { "%02X".format(it.toInt() and 0xFF) }

fun ByteArray.u8(i: Int): Int = this[i].toInt() and 0xFF

fun ByteArray.u16le(i: Int): Int = u8(i) or (u8(i + 1) shl 8)

fun ByteArray.u16be(i: Int): Int = (u8(i) shl 8) or u8(i + 1)

fun ByteArray.u32le(i: Int): Long =
    (u8(i).toLong()) or (u8(i + 1).toLong() shl 8) or (u8(i + 2).toLong() shl 16) or (u8(i + 3).toLong() shl 24)

fun ByteArray.u32be(i: Int): Long =
    (u8(i).toLong() shl 24) or (u8(i + 1).toLong() shl 16) or (u8(i + 2).toLong() shl 8) or u8(i + 3).toLong()

/** Printable ASCII/UTF-8 text without control characters and trailing zero bytes. */
fun ByteArray.toPrintable(): String =
    String(this, Charsets.UTF_8).trimEnd('\u0000').filter { it >= ' ' || it == '\t' }.trim()

/** Formats a 16-byte big-endian UUID. */
fun ByteArray.toUuidString(offset: Int = 0): String {
    val h = copyOfRange(offset, offset + 16).toHex("").lowercase()
    return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20)}"
}
