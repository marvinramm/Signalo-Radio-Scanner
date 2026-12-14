package app.signalo.parser

import app.signalo.util.toHex
import app.signalo.util.toPrintable
import app.signalo.util.u16le
import app.signalo.util.u32le
import app.signalo.util.u8

/** One AD structure of an advertisement: length byte, type byte, payload. */
class AdStructure(val type: Int, val data: ByteArray) {
    val typeName: String get() = BleNames.adType(type)
}

/** Decoded BLE advertising data (advertisement + scan response). */
class BleAdvertisement(
    val structures: List<AdStructure>,
    val flags: Int?,
    val localName: String?,
    val txPowerLevel: Int?,
    val serviceUuids16: List<Int>,
    val serviceUuidsOther: List<String>,
    val serviceData16: Map<Int, ByteArray>,
    val serviceDataOther: Map<String, ByteArray>,
    val manufacturerData: Map<Int, ByteArray>,
    val appearance: Int?,
    val uri: String?,
) {
    fun hasService16(uuid: Int): Boolean = uuid in serviceUuids16 || serviceData16.containsKey(uuid)
}

object BleAdvertisementParser {

    fun parse(bytes: ByteArray): BleAdvertisement {
        val structures = mutableListOf<AdStructure>()
        var i = 0
        while (i < bytes.size) {
            val len = bytes.u8(i)
            // Structure = length byte + [len] bytes (type + payload). Stop at padding or truncation.
            if (len == 0 || i + len > bytes.size - 1) break
            val type = bytes.u8(i + 1)
            structures += AdStructure(type, bytes.copyOfRange(i + 2, i + 1 + len))
            i += len + 1
        }

        var flags: Int? = null
        var name: String? = null
        var tx: Int? = null
        var appearance: Int? = null
        var uri: String? = null
        val uuids16 = mutableListOf<Int>()
        val uuidsOther = mutableListOf<String>()
        val sd16 = linkedMapOf<Int, ByteArray>()
        val sdOther = linkedMapOf<String, ByteArray>()
        val mfr = linkedMapOf<Int, ByteArray>()

        for (s in structures) {
            val d = s.data
            when (s.type) {
                0x01 -> if (d.isNotEmpty()) flags = d.u8(0)
                0x08 -> if (name == null) name = d.toPrintable()
                0x09 -> name = d.toPrintable()
                0x0A -> if (d.isNotEmpty()) tx = d[0].toInt()
                0x02, 0x03, 0x14 -> for (k in 0 until d.size / 2) uuids16 += d.u16le(k * 2)
                0x04, 0x05 -> for (k in 0 until d.size / 4) uuidsOther += "%08x".format(d.u32le(k * 4))
                0x06, 0x07, 0x15 -> for (k in 0 until d.size / 16) uuidsOther += uuid128(d.copyOfRange(k * 16, k * 16 + 16))
                0x16 -> if (d.size >= 2) sd16[d.u16le(0)] = d.copyOfRange(2, d.size)
                0x20 -> if (d.size >= 4) sdOther["%08x".format(d.u32le(0))] = d.copyOfRange(4, d.size)
                0x21 -> if (d.size >= 16) sdOther[uuid128(d.copyOfRange(0, 16))] = d.copyOfRange(16, d.size)
                0x19 -> if (d.size >= 2) appearance = d.u16le(0)
                0x24 -> if (d.isNotEmpty()) uri = uriScheme(d.u8(0)) + d.copyOfRange(1, d.size).toPrintable()
                0xFF -> if (d.size >= 2) mfr[d.u16le(0)] = d.copyOfRange(2, d.size)
            }
        }
        return BleAdvertisement(
            structures, flags, name?.ifBlank { null }, tx, uuids16.distinct(), uuidsOther.distinct(),
            sd16, sdOther, mfr, appearance, uri,
        )
    }

    /** 128-bit UUIDs are transmitted little-endian. */
    fun uuid128(le: ByteArray): String {
        val h = le.reversedArray().toHex("").lowercase()
        return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20)}"
    }

    private fun uriScheme(code: Int): String = when (code) {
        0x16 -> "http:"
        0x17 -> "https:"
        else -> ""
    }
}
