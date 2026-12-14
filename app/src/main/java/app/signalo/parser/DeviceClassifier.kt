package app.signalo.parser

import app.signalo.util.toHex
import app.signalo.util.toPrintable
import app.signalo.util.u16be
import app.signalo.util.u32be
import app.signalo.util.u8

class TrackerInfo(
    val vendor: String,
    val model: String,
    /** true = away from its owner (the state used for anti-stalking alerts), false = near owner, null = unknown. */
    val separated: Boolean?,
    val battery: String? = null,
)

class Classification(
    val category: String,
    val vendor: String? = null,
    val tracker: TrackerInfo? = null,
    val details: List<Pair<String, String>> = emptyList(),
    /** Expected RSSI at 1 m if the device announces it (iBeacon, Eddystone). */
    val measuredPower: Int? = null,
) {
    companion object {
        val UNKNOWN = Classification("BLE device")
    }
}

/** Recognises well-known device types, beacons and item trackers from advertising data. */
object DeviceClassifier {

    fun classify(adv: BleAdvertisement?, name: String?): Classification {
        if (adv == null) return Classification.UNKNOWN
        val details = mutableListOf<Pair<String, String>>()

        // Apple: Find My, iBeacon, AirPods, Continuity
        adv.manufacturerData[AppleContinuity.COMPANY_ID]?.let { data ->
            val msgs = AppleContinuity.parse(data)
            msgs.forEach { details += "Apple message" to "${it.name}: ${it.payload.toHex()}" }
            msgs.firstNotNullOfOrNull { AppleContinuity.findMy(it) }?.let { fm ->
                details += "Find My status" to if (fm.separated) "separated from owner" else "near owner"
                details += "Find My device type" to "${fm.deviceType} (heuristic)"
                details += "Battery" to "${fm.battery} (heuristic)"
                fm.publicKeyPrefix?.let { details += "Public key (start)" to it }
                return Classification(
                    category = if (fm.deviceType == "AirTag") "AirTag" else "Find My: ${fm.deviceType}",
                    vendor = "Apple",
                    tracker = TrackerInfo("Apple", fm.deviceType, fm.separated, fm.battery),
                    details = details,
                )
            }
            msgs.firstNotNullOfOrNull { AppleContinuity.iBeacon(it) }?.let { b ->
                details += "iBeacon UUID" to b.uuid
                details += "Major / minor" to "${b.major} / ${b.minor}"
                details += "Measured power (1 m)" to "${b.measuredPower} dBm"
                return Classification("iBeacon", "Apple iBeacon format", null, details, b.measuredPower)
            }
            msgs.firstNotNullOfOrNull { AppleContinuity.pairingModel(it) }?.let { (_, model) ->
                details += "Model" to model
                return Classification(model, "Apple", details = details)
            }
            msgs.firstNotNullOfOrNull { AppleContinuity.nearbyActivity(it) }?.let { act ->
                details += "Activity (heuristic)" to act
                return Classification("Apple device (iPhone/iPad/Mac)", "Apple", details = details)
            }
            val label = msgs.firstOrNull()?.name?.let { "Apple $it" } ?: "Apple device"
            return Classification(label, "Apple", details = details)
        }

        // Samsung Galaxy SmartTag
        adv.serviceData16[0xFD5A]?.let { d ->
            details += "SmartTag data" to d.toHex()
            return Classification("Samsung SmartTag", "Samsung", TrackerInfo("Samsung", "Galaxy SmartTag", null), details)
        }
        if (adv.hasService16(0xFD5A)) {
            return Classification("Samsung SmartTag", "Samsung", TrackerInfo("Samsung", "Galaxy SmartTag", null))
        }

        // Tile
        if (adv.hasService16(0xFEED) || adv.hasService16(0xFEEC) || adv.hasService16(0xFD84)) {
            (adv.serviceData16[0xFEED] ?: adv.serviceData16[0xFEEC])?.let { details += "Tile data" to it.toHex() }
            return Classification("Tile tracker", "Tile", TrackerInfo("Tile", "Tile", null), details)
        }

        // Chipolo
        if (adv.hasService16(0xFE33)) {
            return Classification("Chipolo tracker", "Chipolo", TrackerInfo("Chipolo", "Chipolo", null))
        }

        // Eddystone and Google Find My Device network (Find Hub)
        adv.serviceData16[0xFEAA]?.let { d -> eddystone(d, details)?.let { return it } }

        // Apple Find My network accessory (third-party trackers, service 0xFD44)
        if (adv.hasService16(0xFD44)) {
            return Classification(
                "Find My accessory", "Apple Find My network",
                TrackerInfo("Find My network", "Third-party tracker", null),
            )
        }

        if (adv.hasService16(0xFE2C)) {
            adv.serviceData16[0xFE2C]?.let { if (it.size >= 3) details += "Fast Pair model ID" to it.copyOfRange(0, 3).toHex("") }
            return Classification("Google Fast Pair device", "Google", details = details)
        }

        if (adv.hasService16(0xFD6F)) {
            adv.serviceData16[0xFD6F]?.let { details += "Rolling proximity ID" to it.toHex() }
            return Classification("Exposure Notification (Corona app)", details = details)
        }

        adv.manufacturerData[0x0006]?.let { d ->
            details += "Microsoft data" to d.toHex()
            return when (d.firstOrNull()?.toInt()) {
                0x01 -> Classification("Windows device (CDP)", "Microsoft", details = details)
                0x03 -> Classification("Swift Pair device", "Microsoft", details = details)
                else -> Classification("Microsoft device", "Microsoft", details = details)
            }
        }

        // Generic: by announced appearance, then by manufacturer
        adv.appearance?.let { details += "Appearance" to BleNames.appearance(it) }
        val company = adv.manufacturerData.keys.firstOrNull()
        val vendor = company?.let { BleNames.company(it) }
        val serviceName = adv.serviceUuids16.firstNotNullOfOrNull { BleNames.service16(it) }
        val category = when {
            adv.appearance != null && adv.appearance shr 6 != 0 -> BleNames.appearance(adv.appearance).substringBefore(" (")
            vendor != null -> "$vendor device"
            serviceName != null -> serviceName
            name != null -> "BLE device"
            else -> "BLE device"
        }
        return Classification(category, vendor, details = details)
    }

    private fun eddystone(d: ByteArray, details: MutableList<Pair<String, String>>): Classification? {
        if (d.isEmpty()) return null
        when (d.u8(0)) {
            0x40, 0x41 -> {
                val utp = d.u8(0) == 0x41
                details += "Frame" to if (utp) "Find My Device network, unwanted-tracking mode" else "Find My Device network"
                if (d.size > 1) details += "Ephemeral ID" to d.copyOfRange(1, minOf(d.size, 21)).toHex("")
                return Classification(
                    "Google Find My tracker", "Google Find My Device network",
                    // 0x41 is sent while the tracker is away from its owner.
                    TrackerInfo("Google network", "Find My Device tracker", if (utp) true else null),
                    details,
                )
            }
            0x00 -> {
                if (d.size >= 18) {
                    details += "Namespace" to d.copyOfRange(2, 12).toHex("")
                    details += "Instance" to d.copyOfRange(12, 18).toHex("")
                }
                val tx = if (d.size >= 2) d[1].toInt() else null
                tx?.let { details += "TX power (0 m)" to "$it dBm" }
                return Classification("Eddystone-UID beacon", "Eddystone", null, details, tx?.minus(41))
            }
            0x10 -> {
                val tx = if (d.size >= 2) d[1].toInt() else null
                if (d.size >= 3) details += "URL" to eddystoneUrl(d)
                return Classification("Eddystone-URL beacon", "Eddystone", null, details, tx?.minus(41))
            }
            0x20 -> {
                if (d.size >= 14) {
                    details += "Battery" to "${d.u16be(2)} mV"
                    val temp = d[4].toInt() + d.u8(5) / 256.0
                    details += "Temperature" to "%.1f °C".format(temp)
                    details += "Advertisements sent" to d.u32be(6).toString()
                    details += "Uptime" to "%.0f s".format(d.u32be(10) / 10.0)
                }
                return Classification("Eddystone-TLM beacon", "Eddystone", details = details)
            }
            0x30 -> {
                if (d.size >= 10) details += "Ephemeral ID" to d.copyOfRange(2, 10).toHex("")
                return Classification("Eddystone-EID beacon", "Eddystone", details = details)
            }
        }
        return null
    }

    private fun eddystoneUrl(d: ByteArray): String {
        val scheme = when (d.u8(2)) {
            0 -> "http://www."
            1 -> "https://www."
            2 -> "http://"
            3 -> "https://"
            else -> ""
        }
        val sb = StringBuilder(scheme)
        val ext = arrayOf(".com/", ".org/", ".edu/", ".net/", ".info/", ".biz/", ".gov/", ".com", ".org", ".edu", ".net", ".info", ".biz", ".gov")
        for (i in 3 until d.size) {
            val c = d.u8(i)
            if (c < ext.size) sb.append(ext[c]) else sb.append(c.toChar())
        }
        return sb.toString()
    }

    /** Readable label for a manufacturer data block. */
    fun manufacturerLabel(company: Int, data: ByteArray): String = "${BleNames.companyLabel(company)}: ${data.toHex()}"

    fun printable(data: ByteArray) = data.toPrintable()
}
