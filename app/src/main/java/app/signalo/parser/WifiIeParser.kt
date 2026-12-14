package app.signalo.parser

import app.signalo.util.toHex
import app.signalo.util.toPrintable
import app.signalo.util.u16be
import app.signalo.util.u16le
import app.signalo.util.u8

/** An 802.11 information element as reported by Android (for extension elements id = 255 and [idExt] is set). */
class RawIe(val id: Int, val idExt: Int, val data: ByteArray)

class RsnInfo(
    val version: Int,
    val groupCipher: String,
    val pairwiseCiphers: List<String>,
    val akms: List<String>,
    /** Protected Management Frames: required / capable. */
    val mfpRequired: Boolean,
    val mfpCapable: Boolean,
    val groupMgmtCipher: String?,
)

class WpsInfo(
    val state: String?,
    val version: String?,
    val manufacturer: String?,
    val modelName: String?,
    val modelNumber: String?,
    val serialNumber: String?,
    val deviceName: String?,
    val apSetupLocked: Boolean?,
    val selectedRegistrar: Boolean?,
    val configMethods: String?,
    val passwordId: String?,
    val rfBands: String?,
)

class BssLoad(val stations: Int, val utilizationPercent: Double, val admissionCapacity: Int)

class WifiIeInfo(
    val rsn: RsnInfo?,
    val wpa1: RsnInfo?,
    val wps: WpsInfo?,
    val bssLoad: BssLoad?,
    val country: String?,
    val dtimPeriod: Int?,
    val beaconChannel: Int?,
    val rates: List<Double>,
    val basicRates: List<Double>,
    val ht: Boolean,
    val vht: Boolean,
    val he: Boolean,
    val eht: Boolean,
    val htStreams: Int?,
    val vhtStreams: Int?,
    val rrm80211k: Boolean,
    val btm80211v: Boolean,
    val ft80211r: Boolean,
    val interworking: Boolean,
    val hotspot20: Boolean,
    val mbo: Boolean,
    val oweTransition: Boolean,
    val saeH2e: Boolean,
    val multiLink: Boolean,
    val vendors: List<String>,
    val elementNames: List<String>,
)

/** Decodes 802.11 information elements (beacon / probe response) into readable details. */
object WifiIeParser {

    fun parse(ies: List<RawIe>): WifiIeInfo {
        var rsn: RsnInfo? = null
        var wpa1: RsnInfo? = null
        var wps: WpsInfo? = null
        var bssLoad: BssLoad? = null
        var country: String? = null
        var dtim: Int? = null
        var channel: Int? = null
        val rates = mutableListOf<Double>()
        val basic = mutableListOf<Double>()
        var ht = false
        var vht = false
        var he = false
        var eht = false
        var htStreams: Int? = null
        var vhtStreams: Int? = null
        var k = false
        var v = false
        var r = false
        var interworking = false
        var hs20 = false
        var mbo = false
        var oweTrans = false
        var h2e = false
        var mlo = false
        val vendors = linkedSetOf<String>()
        val names = mutableListOf<String>()

        for (ie in ies) {
            val d = ie.data
            names += elementName(ie.id, ie.idExt)
            try {
                when (ie.id) {
                    1, 50 -> for (b in d) {
                        val raw = b.toInt() and 0xFF
                        val value = raw and 0x7F
                        when (value) {
                            123 -> h2e = true // BSS membership selector "SAE hash-to-element only"
                            126, 127, 122, 121 -> Unit // HT/VHT/HE/EHT PHY membership selectors
                            else -> {
                                val mbps = value * 0.5
                                rates += mbps
                                if (raw and 0x80 != 0) basic += mbps
                            }
                        }
                    }
                    3 -> if (d.isNotEmpty()) channel = d.u8(0)
                    5 -> if (d.size >= 2) dtim = d.u8(1)
                    7 -> if (d.size >= 2) country = String(byteArrayOf(d[0], d[1]), Charsets.US_ASCII)
                    11 -> if (d.size >= 5) bssLoad = BssLoad(d.u16le(0), d.u8(2) * 100.0 / 255.0, d.u16le(3))
                    45 -> {
                        ht = true
                        if (d.size >= 7) htStreams = (3..6).count { d.u8(it) != 0 }.takeIf { it > 0 }
                    }
                    48 -> rsn = parseRsn(d, 0)
                    54 -> r = true
                    70 -> k = true
                    107 -> interworking = true
                    127 -> if (d.size >= 3 && d.u8(2) and 0x08 != 0) v = true
                    191 -> {
                        vht = true
                        if (d.size >= 6) {
                            val map = d.u16le(4)
                            vhtStreams = (0 until 8).count { ((map shr (it * 2)) and 0x3) != 3 }.takeIf { it > 0 }
                        }
                    }
                    221 -> if (d.size >= 4) {
                        val oui = d.copyOfRange(0, 3).toHex("")
                        val type = d.u8(3)
                        vendors += vendorName(oui)
                        when {
                            oui == "0050F2" && type == 1 -> wpa1 = parseRsn(d, 4)
                            oui == "0050F2" && type == 4 -> wps = parseWps(d, 4)
                            oui == "506F9A" && type == 0x10 -> hs20 = true
                            oui == "506F9A" && type == 0x16 -> mbo = true
                            oui == "506F9A" && type == 0x1C -> oweTrans = true
                        }
                    }
                    255 -> when (ie.idExt) {
                        35 -> he = true
                        108 -> eht = true
                        107 -> mlo = true
                    }
                }
            } catch (_: IndexOutOfBoundsException) {
                // Malformed element from a misbehaving access point: skip it.
            }
        }
        return WifiIeInfo(
            rsn, wpa1, wps, bssLoad, country, dtim, channel, rates.distinct().sorted(), basic.distinct().sorted(),
            ht, vht, he, eht, htStreams, vhtStreams, k, v, r, interworking, hs20, mbo, oweTrans, h2e, mlo,
            vendors.toList(), names,
        )
    }

    /** RSN element (id 48) or the legacy WPA vendor element (body after OUI + type). */
    fun parseRsn(d: ByteArray, offset: Int): RsnInfo? {
        var p = offset
        if (d.size < p + 2) return null
        val version = d.u16le(p)
        p += 2
        var group = "CCMP-128 (default)"
        val pairwise = mutableListOf<String>()
        val akms = mutableListOf<String>()
        var caps: Int? = null
        var groupMgmt: String? = null
        if (d.size >= p + 4) {
            group = cipherName(d, p)
            p += 4
        }
        if (d.size >= p + 2) {
            val n = d.u16le(p)
            p += 2
            repeat(n) { if (d.size >= p + 4) { pairwise += cipherName(d, p); p += 4 } }
        }
        if (d.size >= p + 2) {
            val n = d.u16le(p)
            p += 2
            repeat(n) { if (d.size >= p + 4) { akms += akmName(d, p); p += 4 } }
        }
        if (d.size >= p + 2) {
            caps = d.u16le(p)
            p += 2
        }
        if (d.size >= p + 2) {
            val pmkids = d.u16le(p)
            p += 2 + pmkids * 16
        }
        if (d.size >= p + 4) groupMgmt = cipherName(d, p)
        return RsnInfo(
            version, group, pairwise, akms,
            mfpRequired = caps != null && caps and 0x40 != 0,
            mfpCapable = caps != null && caps and 0x80 != 0,
            groupMgmtCipher = groupMgmt,
        )
    }

    private fun suite(d: ByteArray, p: Int): Pair<String, Int> = d.copyOfRange(p, p + 3).toHex("") to d.u8(p + 3)

    fun cipherName(d: ByteArray, p: Int): String {
        val (oui, type) = suite(d, p)
        if (oui != "000FAC" && oui != "0050F2") return "$oui:$type"
        return when (type) {
            0 -> "Use group cipher"
            1 -> "WEP-40"
            2 -> "TKIP"
            4 -> "CCMP-128 (AES)"
            5 -> "WEP-104"
            6 -> "BIP-CMAC-128"
            7 -> "Group traffic not allowed"
            8 -> "GCMP-128"
            9 -> "GCMP-256"
            10 -> "CCMP-256"
            11 -> "BIP-GMAC-128"
            12 -> "BIP-GMAC-256"
            13 -> "BIP-CMAC-256"
            else -> "Cipher $type"
        }
    }

    fun akmName(d: ByteArray, p: Int): String {
        val (oui, type) = suite(d, p)
        if (oui == "0050F2") return when (type) {
            1 -> "802.1X (EAP)"
            2 -> "PSK"
            else -> "WPA AKM $type"
        }
        if (oui == "506F9A") return if (type == 1) "OSEN (Hotspot 2.0)" else "WFA AKM $type"
        if (oui != "000FAC") return "$oui:$type"
        return when (type) {
            1 -> "802.1X (EAP)"
            2 -> "PSK"
            3 -> "FT 802.1X"
            4 -> "FT PSK"
            5 -> "802.1X SHA-256"
            6 -> "PSK SHA-256"
            7 -> "TDLS"
            8 -> "SAE (WPA3)"
            9 -> "FT SAE"
            11 -> "Suite B 802.1X SHA-256"
            12 -> "Suite B 192-bit"
            13 -> "FT 802.1X SHA-384"
            14 -> "FILS SHA-256"
            15 -> "FILS SHA-384"
            18 -> "OWE"
            19 -> "FT PSK SHA-384"
            20 -> "PSK SHA-384"
            22 -> "802.1X SHA-384"
            24 -> "SAE-EXT-KEY (WPA3, GDH)"
            25 -> "FT SAE-EXT-KEY"
            else -> "AKM $type"
        }
    }

    /** WPS attributes (big-endian TLVs) from the Microsoft WPS vendor element. */
    fun parseWps(d: ByteArray, offset: Int): WpsInfo {
        var state: String? = null
        var version: String? = null
        var version2: String? = null
        var manufacturer: String? = null
        var modelName: String? = null
        var modelNumber: String? = null
        var serial: String? = null
        var deviceName: String? = null
        var locked: Boolean? = null
        var registrar: Boolean? = null
        var methods: String? = null
        var passwordId: String? = null
        var bands: String? = null
        var p = offset
        while (p + 4 <= d.size) {
            val t = d.u16be(p)
            val l = d.u16be(p + 2)
            val end = p + 4 + l
            if (end > d.size) break
            val v = d.copyOfRange(p + 4, end)
            when (t) {
                0x104A -> if (v.isNotEmpty()) version = "${v.u8(0) shr 4}.${v.u8(0) and 0xF}"
                0x1044 -> if (v.isNotEmpty()) state = when (v.u8(0)) { 1 -> "not configured"; 2 -> "configured"; else -> "state ${v.u8(0)}" }
                0x1021 -> manufacturer = v.toPrintable()
                0x1023 -> modelName = v.toPrintable()
                0x1024 -> modelNumber = v.toPrintable()
                0x1042 -> serial = v.toPrintable()
                0x1011 -> deviceName = v.toPrintable()
                0x1057 -> if (v.isNotEmpty()) locked = v.u8(0) == 1
                0x1041 -> if (v.isNotEmpty()) registrar = v.u8(0) == 1
                0x1008, 0x1053 -> if (v.size >= 2) methods = configMethods(v.u16be(0))
                0x1012 -> if (v.size >= 2) passwordId = when (v.u16be(0)) {
                    0 -> "PIN (default)"
                    1 -> "user-specified"
                    2 -> "machine-specified"
                    3 -> "rekey"
                    4 -> "push button"
                    5 -> "registrar-specified"
                    else -> "0x%04X".format(v.u16be(0))
                }
                0x103C -> if (v.isNotEmpty()) bands = when (v.u8(0)) { 1 -> "2.4 GHz"; 2 -> "5 GHz"; 3 -> "2.4 + 5 GHz"; else -> "0x%02X".format(v.u8(0)) }
                0x1049 -> if (v.size >= 3 && v.copyOfRange(0, 3).toHex("") == "00372A") {
                    var q = 3
                    while (q + 2 <= v.size) {
                        val id = v.u8(q)
                        val len = v.u8(q + 1)
                        if (id == 0 && len >= 1 && q + 2 < v.size) version2 = "${v.u8(q + 2) shr 4}.${v.u8(q + 2) and 0xF}"
                        q += 2 + len
                    }
                }
            }
            p = end
        }
        return WpsInfo(
            state, version2 ?: version, manufacturer?.ifBlank { null }, modelName?.ifBlank { null },
            modelNumber?.ifBlank { null }, serial?.ifBlank { null }, deviceName?.ifBlank { null },
            locked, registrar, methods, passwordId, bands,
        )
    }

    private fun configMethods(m: Int): String = buildList {
        if (m and 0x0004 != 0) add("label")
        if (m and 0x0008 != 0) add("display")
        if (m and 0x0010 != 0 || m and 0x0020 != 0 || m and 0x0040 != 0) add("NFC")
        if (m and 0x0080 != 0) add("push button")
        if (m and 0x0100 != 0) add("keypad")
        if (m and 0x0002 != 0) add("Ethernet")
        if (m and 0x0001 != 0) add("USB")
    }.joinToString(", ").ifEmpty { "0x%04X".format(m) }

    fun vendorName(oui: String): String = when (oui) {
        "0050F2" -> "Microsoft (WPA/WMM/WPS)"
        "506F9A" -> "Wi-Fi Alliance"
        "001018" -> "Broadcom"
        "00904C" -> "Broadcom (Epigram)"
        "00037F" -> "Qualcomm Atheros"
        "8CFDF0" -> "Qualcomm"
        "000CE7" -> "MediaTek"
        "000C43" -> "MediaTek (Ralink)"
        "0017F2" -> "Apple"
        "004096" -> "Cisco"
        "000B86" -> "Aruba"
        "00E04C" -> "Realtek"
        "001392" -> "Ruckus"
        "00A0C6" -> "Qualcomm"
        "00040E" -> "AVM (FRITZ!Box)"
        else -> "OUI ${oui.chunked(2).joinToString(":")}"
    }

    fun elementName(id: Int, idExt: Int): String = when (id) {
        0 -> "SSID"
        1 -> "Supported rates"
        3 -> "DS parameter set"
        5 -> "TIM"
        7 -> "Country"
        11 -> "BSS load"
        32 -> "Power constraint"
        35 -> "TPC report"
        42 -> "ERP"
        45 -> "HT capabilities (802.11n)"
        46 -> "QoS capability"
        48 -> "RSN"
        50 -> "Extended rates"
        51 -> "AP channel report"
        54 -> "Mobility domain (802.11r)"
        59 -> "Supported operating classes"
        61 -> "HT operation"
        70 -> "RM capabilities (802.11k)"
        74 -> "Overlapping BSS scan"
        107 -> "Interworking (802.11u)"
        108 -> "Advertisement protocol"
        111 -> "Roaming consortium"
        127 -> "Extended capabilities"
        191 -> "VHT capabilities (802.11ac)"
        192 -> "VHT operation"
        195 -> "Transmit power envelope"
        199 -> "Operating mode notification"
        201 -> "Reduced neighbor report"
        221 -> "Vendor specific"
        255 -> when (idExt) {
            35 -> "HE capabilities (802.11ax)"
            36 -> "HE operation"
            38 -> "MU EDCA"
            39 -> "Spatial reuse"
            59 -> "HE 6 GHz band capabilities"
            106 -> "EHT operation (802.11be)"
            107 -> "Multi-link (Wi-Fi 7 MLO)"
            108 -> "EHT capabilities (802.11be)"
            else -> "Extension $idExt"
        }
        else -> "Element $id"
    }
}
