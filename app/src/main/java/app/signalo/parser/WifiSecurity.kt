package app.signalo.parser

enum class SecurityLevel { OPEN, WEP, WPA, WPA2, TRANSITION, WPA3, ENTERPRISE, OWE }

class SecurityInfo(
    val label: String,
    val level: SecurityLevel,
    val wps: Boolean,
    val ciphers: List<String>,
)

/** Interprets Android's ScanResult.capabilities string, e.g. "[WPA2-PSK-CCMP][RSN-SAE+PSK-CCMP][ESS][WPS]". */
object WifiSecurity {

    fun parse(capabilities: String): SecurityInfo {
        val c = capabilities.uppercase()
        val wps = "[WPS]" in c
        val ciphers = buildList {
            if ("CCMP-256" in c) add("CCMP-256")
            if ("GCMP-256" in c) add("GCMP-256")
            if ("GCMP-128" in c || Regex("GCMP(?!-256)").containsMatchIn(c)) add("GCMP-128")
            if (Regex("CCMP(?!-256)").containsMatchIn(c)) add("CCMP (AES)")
            if ("TKIP" in c) add("TKIP")
        }.distinct()
        val eap = "EAP" in c || "802.1X" in c || "IEEE8021X" in c
        val suiteB = "SUITE_B_192" in c || "SUITE-B-192" in c || "EAP_SUITE_B" in c
        val sae = "SAE" in c
        val psk = "PSK" in c
        val owe = "OWE" in c
        val wep = "WEP" in c
        val rsn = "RSN" in c || "WPA2" in c || "WPA3" in c
        val wpa1 = Regex("\\[WPA-").containsMatchIn(c)

        val (label, level) = when {
            owe && !psk && !sae -> "OWE (Enhanced Open)" to SecurityLevel.OWE
            eap && suiteB -> "WPA3-Enterprise 192-bit" to SecurityLevel.ENTERPRISE
            eap && rsn && wpa1 -> "WPA/WPA2-Enterprise" to SecurityLevel.ENTERPRISE
            eap && rsn -> "WPA2/WPA3-Enterprise" to SecurityLevel.ENTERPRISE
            eap -> "WPA-Enterprise" to SecurityLevel.ENTERPRISE
            sae && psk -> "WPA2/WPA3 transition" to SecurityLevel.TRANSITION
            sae -> "WPA3-Personal (SAE)" to SecurityLevel.WPA3
            psk && rsn && wpa1 -> "WPA/WPA2-Personal" to SecurityLevel.WPA
            psk && rsn -> "WPA2-Personal" to SecurityLevel.WPA2
            psk -> "WPA-Personal" to SecurityLevel.WPA
            wep -> "WEP" to SecurityLevel.WEP
            else -> "Open" to SecurityLevel.OPEN
        }
        return SecurityInfo(label, level, wps, ciphers)
    }
}
