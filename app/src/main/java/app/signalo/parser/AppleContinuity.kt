package app.signalo.parser

import app.signalo.util.toHex
import app.signalo.util.toUuidString
import app.signalo.util.u16be
import app.signalo.util.u8

/** One message inside Apple's manufacturer data (company 0x004C): type, length, payload. */
class AppleMessage(val type: Int, val payload: ByteArray) {
    val name: String get() = AppleContinuity.typeName(type)
}

class FindMyInfo(
    /** true = "separated from owner" (long Offline Finding message), false = near its owner. */
    val separated: Boolean,
    val statusByte: Int,
    val deviceType: String,
    val battery: String,
    val publicKeyPrefix: String?,
)

class IBeacon(val uuid: String, val major: Int, val minor: Int, val measuredPower: Int)

/**
 * Apple Continuity protocol messages. Field meanings follow public research (furiousMAC/continuity,
 * OpenHaystack, AirGuard); Apple does not document them, so details are heuristic.
 */
object AppleContinuity {

    const val COMPANY_ID = 0x004C
    const val TYPE_IBEACON = 0x02
    const val TYPE_PROXIMITY_PAIRING = 0x07
    const val TYPE_NEARBY_INFO = 0x10
    const val TYPE_FIND_MY = 0x12

    fun typeName(type: Int): String = when (type) {
        0x02 -> "iBeacon"
        0x03 -> "AirPrint"
        0x05 -> "AirDrop"
        0x06 -> "HomeKit"
        0x07 -> "Proximity Pairing"
        0x08 -> "Hey Siri"
        0x09 -> "AirPlay Target"
        0x0A -> "AirPlay Source"
        0x0B -> "Magic Switch"
        0x0C -> "Handoff"
        0x0D -> "Tethering Target (Wi-Fi settings)"
        0x0E -> "Tethering Source (Instant Hotspot)"
        0x0F -> "Nearby Action"
        0x10 -> "Nearby Info"
        0x12 -> "Find My (Offline Finding)"
        else -> "Type 0x%02X".format(type)
    }

    fun parse(data: ByteArray): List<AppleMessage> {
        val out = mutableListOf<AppleMessage>()
        var i = 0
        while (i + 1 < data.size) {
            val t = data.u8(i)
            val l = data.u8(i + 1)
            val end = minOf(i + 2 + l, data.size)
            out += AppleMessage(t, data.copyOfRange(i + 2, end))
            i += 2 + l
        }
        return out
    }

    fun findMy(msg: AppleMessage): FindMyInfo? {
        if (msg.type != TYPE_FIND_MY || msg.payload.isEmpty()) return null
        val status = msg.payload.u8(0)
        val type = when ((status and 0x30) shr 4) {
            0 -> "Apple device"
            1 -> "AirTag"
            2 -> "Find My accessory (third party)"
            else -> "AirPods"
        }
        val battery = when ((status and 0xC0) shr 6) {
            0 -> "full"
            1 -> "medium"
            2 -> "low"
            else -> "critically low"
        }
        val separated = msg.payload.size >= 25
        val key = if (separated) msg.payload.copyOfRange(1, 7).toHex("") + "…" else null
        return FindMyInfo(separated, status, type, battery, key)
    }

    fun iBeacon(msg: AppleMessage): IBeacon? {
        val p = msg.payload
        if (msg.type != TYPE_IBEACON || p.size < 21) return null
        return IBeacon(p.toUuidString(0), p.u16be(16), p.u16be(18), p[20].toInt())
    }

    private val PAIRING_MODELS = mapOf(
        0x0220 to "AirPods", 0x0F20 to "AirPods (2nd gen)", 0x1320 to "AirPods (3rd gen)",
        0x0E20 to "AirPods Pro", 0x1420 to "AirPods Pro (2nd gen)", 0x2420 to "AirPods Pro (2nd gen, USB-C)",
        0x0A20 to "AirPods Max", 0x0320 to "Powerbeats3", 0x0B20 to "Powerbeats Pro", 0x0520 to "BeatsX",
        0x0620 to "Beats Solo3", 0x0920 to "Beats Studio3", 0x1020 to "Beats Flex", 0x1120 to "Beats Studio Buds",
        0x0C20 to "Beats Solo Pro",
    )

    /** Model of AirPods/Beats from a Proximity Pairing message. */
    fun pairingModel(msg: AppleMessage): Pair<Int, String>? {
        if (msg.type != TYPE_PROXIMITY_PAIRING || msg.payload.size < 3) return null
        val id = msg.payload.u16be(1)
        return id to (PAIRING_MODELS[id] ?: "Audio device 0x%04X".format(id))
    }

    /** Activity level of an iPhone/iPad/Mac from a Nearby Info message. */
    fun nearbyActivity(msg: AppleMessage): String? {
        if (msg.type != TYPE_NEARBY_INFO || msg.payload.isEmpty()) return null
        return when (msg.payload.u8(0) and 0x0F) {
            0x00 -> "unknown"
            0x01 -> "activity reporting off"
            0x03 -> "idle"
            0x05 -> "audio playing, screen off"
            0x07 -> "active (screen on)"
            0x09 -> "screen on, video playing"
            0x0A -> "watch on wrist, unlocked"
            0x0B -> "recent user interaction"
            0x0D -> "user is driving"
            0x0E -> "phone or FaceTime call"
            else -> "code 0x%X".format(msg.payload.u8(0) and 0x0F)
        }
    }
}
