package app.signalo.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BleParserTest {

    private fun hex(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun parsesFlagsNameServicesAndPadding() {
        // flags 0x06 | complete name "Tag" | 16-bit UUID 0x180F | zero padding
        val adv = BleAdvertisementParser.parse(hex("020106 0409546167 03030F18 000000"))
        assertEquals(0x06, adv.flags)
        assertEquals("Tag", adv.localName)
        assertEquals(listOf(0x180F), adv.serviceUuids16)
        assertEquals(3, adv.structures.size)
    }

    @Test
    fun stopsAtTruncatedStructure() {
        val adv = BleAdvertisementParser.parse(hex("020106 09FF4C00"))
        assertEquals(1, adv.structures.size)
    }

    @Test
    fun airTagSeparatedFromOwner() {
        // Apple 0x004C, type 0x12 length 0x19 (25 bytes): status 0x10 → device type 1 = AirTag, battery full
        val payload = "10" + "AA".repeat(22) + "01" + "00"
        val data = "1EFF4C00" + "1219" + payload
        val adv = BleAdvertisementParser.parse(hex(data))
        val c = DeviceClassifier.classify(adv, null)
        assertEquals("AirTag", c.category)
        assertNotNull(c.tracker)
        assertEquals(true, c.tracker!!.separated)
        assertEquals("full", c.tracker!!.battery)
    }

    @Test
    fun findMyNearOwner() {
        // short Find My message (length 2) = near its owner; status 0x50 → AirTag, battery medium
        val adv = BleAdvertisementParser.parse(hex("07FF4C00 1202 5000"))
        val c = DeviceClassifier.classify(adv, null)
        assertEquals(false, c.tracker?.separated)
        assertEquals("medium", c.tracker?.battery)
    }

    @Test
    fun iBeacon() {
        val uuid = "E2C56DB5DFFB48D2B060D0F5A71096E0"
        val adv = BleAdvertisementParser.parse(hex("1AFF4C00 0215 $uuid 0001 0002 C5"))
        val c = DeviceClassifier.classify(adv, null)
        assertEquals("iBeacon", c.category)
        assertEquals(-59, c.measuredPower)
        assertNull(c.tracker)
        assertTrue(c.details.any { it.second == "e2c56db5-dffb-48d2-b060-d0f5a71096e0" })
    }

    @Test
    fun samsungSmartTagAndTile() {
        assertEquals("Samsung SmartTag", DeviceClassifier.classify(BleAdvertisementParser.parse(hex("05165AFD0102")), null).category)
        val tile = DeviceClassifier.classify(BleAdvertisementParser.parse(hex("0303EDFE")), null)
        assertNotNull(tile.tracker)
    }

    @Test
    fun googleFindMyUnwantedTrackingMode() {
        val adv = BleAdvertisementParser.parse(hex("0616AAFE41" + "0102"))
        val c = DeviceClassifier.classify(adv, null)
        assertEquals(true, c.tracker?.separated)
    }

    @Test
    fun eddystoneUrl() {
        // frame 0x10, tx -20, https:// "abc" .com/
        val adv = BleAdvertisementParser.parse(hex("0A16AAFE 10 EC 03 616263 00"))
        val c = DeviceClassifier.classify(adv, null)
        assertEquals("Eddystone-URL beacon", c.category)
        assertTrue(c.details.any { it.second == "https://abc.com/" })
    }

    @Test
    fun uuid128IsLittleEndian() {
        val le = hex("FB349B5F80000080001000000F180000")
        assertEquals("0000180f-0000-1000-8000-00805f9b34fb", BleAdvertisementParser.uuid128(le))
    }

    @Test
    fun unknownDeviceIsNotTracker() {
        val c = DeviceClassifier.classify(BleAdvertisementParser.parse(hex("020106")), null)
        assertFalse(c.tracker != null)
    }
}
