package app.signalo.locator

import app.signalo.util.CellMath
import app.signalo.util.RadioMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin

class LocatorMathTest {

    /** Simulated body shadow: strongest when facing the source, 12 dB weaker when facing away. */
    private fun shadowRssi(heading: Double, source: Double) =
        -60.0 - 6.0 * (1 - cos(Math.toRadians(heading - source)))

    @Test
    fun directionFinderFindsSource() {
        for (source in listOf(0.0, 75.0, 190.0, 350.0)) {
            val f = DirectionFinder()
            var h = 0.0
            while (h < 360) {
                f.add(h, shadowRssi(h, source) + if (h.toInt() % 20 == 0) 1.5 else -1.5)
                h += 3
            }
            val b = f.estimate()
            assertNotNull(b)
            assertTrue("source $source got ${b!!.bearingDeg}", abs(RadioMath.norm180(b.bearingDeg - source)) < 12)
            assertTrue(b.confidence > 0.5)
        }
    }

    @Test
    fun directionFinderNeedsCoverage() {
        val f = DirectionFinder()
        for (h in 0 until 60 step 5) f.add(h.toDouble(), -60.0)
        assertNull(f.estimate())
    }

    @Test
    fun positionEstimatorFindsTransmitter() {
        // Transmitter 40 m east, 30 m north of the start; walk a 60 m square grid around.
        val lat0 = 52.5
        val lon0 = 13.4
        val kx = cos(Math.toRadians(lat0)) * 111_320.0
        val ky = 110_540.0
        val tx = 40.0
        val ty = 30.0
        val est = PositionEstimator()
        for (x in 0..60 step 6) for (y in 0..60 step 6) {
            val d = hypot(x - tx, y - ty).coerceAtLeast(1.0)
            val rssi = -40.0 - 25.0 * log10(d) + sin(x * 1.0 + y) * 1.5
            est.add(GeoSample(lat0 + y / ky, lon0 + x / kx, rssi))
        }
        val e = est.estimate()!!
        assertEquals(GeoEstimate.Method.MODEL, e.method)
        val ex = (e.lon - lon0) * kx
        val ey = (e.lat - lat0) * ky
        assertTrue("got $ex/$ey", hypot(ex - tx, ey - ty) < 6.0)
    }

    @Test
    fun wifiChannels() {
        assertEquals(1, RadioMath.wifiChannel(2412))
        assertEquals(13, RadioMath.wifiChannel(2472))
        assertEquals(14, RadioMath.wifiChannel(2484))
        assertEquals(36, RadioMath.wifiChannel(5180))
        assertEquals(165, RadioMath.wifiChannel(5825))
        assertEquals(1, RadioMath.wifiChannel(5955))
        assertEquals(5180, RadioMath.wifiChannelFreq(RadioMath.WifiBand.GHZ_5, 36))
        assertTrue(RadioMath.isLocallyAdministered("DA:A1:19:00:00:01"))
        assertTrue(!RadioMath.isLocallyAdministered("00:1A:2B:00:00:01"))
    }

    @Test
    fun cellBands() {
        assertEquals(20, CellMath.lteBand(6300)!!.first)
        assertEquals(806.0, CellMath.lteBand(6300)!!.second, 0.01)
        assertEquals(3, CellMath.lteBand(1300)!!.first)
        assertEquals(3600.0, CellMath.nrFreq(640000)!!, 0.01)
        assertEquals("n78/n77", CellMath.nrBands(3600.0))
        assertEquals("GSM 900", CellMath.gsmFreq(10)!!.first)
    }

    @Test
    fun distanceModelIsMonotonic() {
        assertTrue(RadioMath.bleDistance(-50.0) < RadioMath.bleDistance(-70.0))
        assertEquals(1.0, RadioMath.bleDistance(-59.0, -59), 0.01)
        assertTrue(RadioMath.wifiDistance(-40.0, 2437) < RadioMath.wifiDistance(-80.0, 2437))
    }
}
