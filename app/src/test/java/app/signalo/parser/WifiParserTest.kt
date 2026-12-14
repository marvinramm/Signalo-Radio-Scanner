package app.signalo.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiParserTest {

    private fun hex(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun capabilitiesToSecurity() {
        assertEquals(SecurityLevel.WPA2, WifiSecurity.parse("[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]").level)
        assertEquals(SecurityLevel.TRANSITION, WifiSecurity.parse("[WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS]").level)
        assertEquals(SecurityLevel.WPA3, WifiSecurity.parse("[RSN-SAE-CCMP][ESS]").level)
        assertEquals(SecurityLevel.ENTERPRISE, WifiSecurity.parse("[WPA2-EAP/SHA1-CCMP][RSN-EAP/SHA1-CCMP][ESS]").level)
        assertEquals(SecurityLevel.OWE, WifiSecurity.parse("[RSN-OWE-CCMP][ESS]").level)
        assertEquals(SecurityLevel.WEP, WifiSecurity.parse("[WEP][ESS]").level)
        assertEquals(SecurityLevel.OPEN, WifiSecurity.parse("[ESS]").level)
        assertEquals(SecurityLevel.WPA, WifiSecurity.parse("[WPA-PSK-TKIP+CCMP][WPA2-PSK-TKIP+CCMP][ESS]").level)
        assertTrue(WifiSecurity.parse("[WPA2-PSK-CCMP][ESS][WPS]").wps)
        assertEquals(listOf("CCMP (AES)", "TKIP"), WifiSecurity.parse("[WPA2-PSK-CCMP+TKIP]").ciphers)
    }

    @Test
    fun rsnElementWpa3WithPmf() {
        // version 1, group CCMP, 1 pairwise CCMP, 1 AKM SAE, capabilities MFPR+MFPC (0xC0)
        val rsn = WifiIeParser.parseRsn(hex("0100 000FAC04 0100 000FAC04 0100 000FAC08 C000"), 0)
        assertNotNull(rsn)
        assertEquals("CCMP-128 (AES)", rsn!!.groupCipher)
        assertEquals(listOf("SAE (WPA3)"), rsn.akms)
        assertTrue(rsn.mfpRequired)
        assertTrue(rsn.mfpCapable)
    }

    @Test
    fun wpsAttributes() {
        fun tlv(t: Int, v: ByteArray) = byteArrayOf((t shr 8).toByte(), t.toByte(), 0, v.size.toByte()) + v
        val body = hex("0050F204") +
            tlv(0x104A, hex("10")) +
            tlv(0x1044, hex("02")) +
            tlv(0x1021, "AVM".toByteArray()) +
            tlv(0x1023, "FRITZ!Box".toByteArray()) +
            tlv(0x1057, hex("01")) +
            tlv(0x1049, hex("00372A 0001 20"))
        val info = WifiIeParser.parse(listOf(RawIe(221, 0, body)))
        val w = info.wps
        assertNotNull(w)
        assertEquals("configured", w!!.state)
        assertEquals("AVM", w.manufacturer)
        assertEquals("FRITZ!Box", w.modelName)
        assertEquals(true, w.apSetupLocked)
        assertEquals("2.0", w.version)
    }

    @Test
    fun bssLoadCountryRatesAndCapabilities() {
        val info = WifiIeParser.parse(
            listOf(
                RawIe(1, 0, hex("82 84 8B 96 0C 12 18 24")),
                RawIe(7, 0, hex("444520")),
                RawIe(11, 0, hex("0500 80 0000")),
                RawIe(45, 0, hex("EF01 1B FFFF0000 000000000000000000000000")),
                RawIe(127, 0, hex("0400080000")),
                RawIe(255, 35, hex("00")),
            ),
        )
        assertEquals("DE", info.country)
        assertEquals(5, info.bssLoad!!.stations)
        assertEquals(50.2, info.bssLoad!!.utilizationPercent, 0.1)
        assertTrue(1.0 in info.basicRates)
        assertFalse(6.0 in info.basicRates)
        assertEquals(2, info.htStreams)
        assertTrue(info.he)
        assertTrue(info.btm80211v)
    }
}
