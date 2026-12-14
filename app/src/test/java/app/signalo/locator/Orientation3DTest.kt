package app.signalo.locator

import android.view.Surface
import app.signalo.util.RadioMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Orientation3DTest {
    private fun compass() = Compass(RuntimeEnvironment.getApplication())
    private fun v(e: Double, n: Double, u: Double) = doubleArrayOf(e, n, u)
    private fun angle(a: Float, b: Double) = abs(RadioMath.norm180(a - b))

    // Device axes in world coordinates (east, north, up); the user faces north in every case.

    @Test
    fun flatPortrait() {
        val p = compass().computePose(v(1.0, 0.0, 0.0), v(0.0, 1.0, 0.0), v(0.0, 0.0, 1.0), Surface.ROTATION_0)
        assertEquals(Hold.FLAT_PORTRAIT, p.hold)
        assertTrue(angle(p.facingDeg, 0.0) < 1)
        assertTrue(abs(p.aimElDeg) < 1)
    }

    @Test
    fun uprightPortraitDoesNotBreakTheCompass() {
        // Screen faces the user (south), top edge points to the sky.
        val p = compass().computePose(v(1.0, 0.0, 0.0), v(0.0, 0.0, 1.0), v(0.0, -1.0, 0.0), Surface.ROTATION_0)
        assertEquals(Hold.UPRIGHT_PORTRAIT, p.hold)
        assertTrue(angle(p.facingDeg, 0.0) < 1)
    }

    @Test
    fun uprightLandscapeWithoutAutoRotate() {
        // Turned 90° to the left: the right side points up, the top edge points west.
        val p = compass().computePose(v(0.0, 0.0, 1.0), v(-1.0, 0.0, 0.0), v(0.0, -1.0, 0.0), Surface.ROTATION_0)
        assertEquals(Hold.UPRIGHT_LANDSCAPE, p.hold)
        assertTrue("facing ${p.facingDeg}", angle(p.facingDeg, 0.0) < 1)
    }

    @Test
    fun flatLandscapeWithRotatedScreen() {
        val p = compass().computePose(v(0.0, 1.0, 0.0), v(-1.0, 0.0, 0.0), v(0.0, 0.0, 1.0), Surface.ROTATION_90)
        assertEquals(Hold.FLAT_LANDSCAPE, p.hold)
        assertTrue(angle(p.facingDeg, 0.0) < 1)
        assertTrue(angle(p.screenDeg, 0.0) < 1)
    }

    @Test
    fun tiltingTheTopEdgeUpRaisesTheAim() {
        val s = sqrt(0.5)
        val p = compass().computePose(v(1.0, 0.0, 0.0), v(0.0, s, s), v(0.0, -s, s), Surface.ROTATION_0)
        assertTrue(angle(p.facingDeg, 0.0) < 1)
        assertEquals(45.0, p.aimElDeg.toDouble(), 1.0)
    }

    @Test
    fun finder3dFindsAzimuthAndElevation() {
        val f = Finder3D()
        val srcAz = Math.toRadians(90.0)
        val srcEl = Math.toRadians(40.0)
        val src = doubleArrayOf(cos(srcEl) * sin(srcAz), cos(srcEl) * cos(srcAz), sin(srcEl))
        var t = 1_000L
        for (el in -75..75 step 15) for (az in 0 until 360 step 10) {
            val a = Math.toRadians(az.toDouble())
            val e = Math.toRadians(el.toDouble())
            val d = doubleArrayOf(cos(e) * sin(a), cos(e) * cos(a), sin(e))
            val c = (d[0] * src[0] + d[1] * src[1] + d[2] * src[2]).coerceIn(-1.0, 1.0)
            val rssi = -70 + 10 * cos(acos(c))
            f.add(az.toDouble(), el.toDouble(), rssi, t)
            t += 20
        }
        val b = f.estimate()
        assertNotNull(b)
        b!!
        assertTrue("az ${b.azimuthDeg}", abs(RadioMath.norm180(b.azimuthDeg - 90)) < 15)
        assertTrue("el ${b.elevationDeg}", b.elevationDeg in 15.0..60.0)
    }

    @Test
    fun holdStatsFindTheBetterHold() {
        val h = HoldStats()
        var t = 1_000L
        for (az in 0 until 360 step 30) repeat(4) {
            val base = -70 + 10 * cos(Math.toRadians(az - 45.0))
            h.add(Hold.FLAT_PORTRAIT, az.toDouble(), base, t)
            h.add(Hold.FLAT_LANDSCAPE, az.toDouble(), base + 6, t)
            t += 50
        }
        val a = h.advice(Hold.FLAT_PORTRAIT)!!
        assertEquals(Hold.FLAT_LANDSCAPE, a.best)
        assertEquals(6.0, a.gainDb, 0.5)
        assertEquals(0.0, h.advice(Hold.FLAT_LANDSCAPE)!!.gainDb, 1e-9)
    }
}
