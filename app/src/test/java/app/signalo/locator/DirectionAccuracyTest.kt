package app.signalo.locator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import kotlin.math.asin
import app.signalo.util.RadioMath
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Monte Carlo check of the direction estimate under realistic conditions:
 * ±5 dB noise (Gaussian, σ = 4 dB), occasional deep fades, about one packet per second,
 * one turn of 20–30 s at uneven speed, body shadow of 6–10 dB.
 */
class DirectionAccuracyTest {

    private fun simulate(seed: Long, estimate: (List<Triple<Double, Double, Long>>) -> Double?): Double? {
        val rnd = Random(seed)
        val source = rnd.nextDouble() * 360
        val shadow = 6 + rnd.nextDouble() * 4
        val turnSec = 20 + rnd.nextDouble() * 10
        val samples = mutableListOf<Triple<Double, Double, Long>>()
        var t = 0.0
        val start = rnd.nextDouble() * 360
        while (t < turnSec) {
            // Uneven speed: phase wobbles around the linear turn.
            val phase = t / turnSec + 0.04 * sin(t * 0.9 + seed)
            val heading = RadioMath.norm360(start + 360 * phase)
            var rssi = -65 - shadow / 2 * (1 - cos(Math.toRadians(heading - source))) + rnd.nextGaussian() * 4
            if (rnd.nextDouble() < 0.05) rssi -= 8 + rnd.nextDouble() * 6 // fade
            samples += Triple(heading, rssi, (t * 1000).toLong() + 1_000)
            t += 0.7 + rnd.nextDouble() * 0.6
        }
        val got = estimate(samples) ?: return null
        return abs(RadioMath.norm180(got - source))
    }

    private fun stats(estimate: (List<Triple<Double, Double, Long>>) -> Double?): Pair<Double, Double> {
        val errors = (1..300L).mapNotNull { simulate(it, estimate) }.sorted()
        return errors[errors.size / 2] to errors[(errors.size * 0.9).toInt()]
    }

    @Test
    fun directionFinderIsAccurateWithNoise() {
        val (median, p90) = stats { s ->
            val f = DirectionFinder()
            s.forEach { (h, r, t) -> f.add(h, r, t) }
            f.estimate()?.bearingDeg
        }
        println("DirectionFinder: median error %.1f°, 90 %% %.1f°".format(median, p90))
        assertTrue("median $median", median < 15)
        assertTrue("p90 $p90", p90 < 35)
    }

    /** 3D: a 60 s scan aiming around and up/down, source 0–50° up. */
    @Test
    fun finder3dIsAccurateWithNoise() {
        val azErr = mutableListOf<Double>()
        val elErr = mutableListOf<Double>()
        for (seed in 1..200L) {
            val rnd = Random(seed)
            val srcAz = rnd.nextDouble() * 360
            val srcEl = rnd.nextDouble() * 50
            val gain = 4 + rnd.nextDouble() * 3 // half the up/down + body contrast in dB
            val f = Finder3D()
            var t = 0.0
            while (t < 60) {
                val az = RadioMath.norm360(t * 12 + 20 * sin(t))
                val el = 45 * sin(t * 0.45) + rnd.nextGaussian() * 5
                val c = cos(Math.toRadians(el)) * cos(Math.toRadians(srcEl)) * cos(Math.toRadians(az - srcAz)) +
                    sin(Math.toRadians(el)) * sin(Math.toRadians(srcEl))
                var rssi = -65 + gain * c + rnd.nextGaussian() * 4
                if (rnd.nextDouble() < 0.05) rssi -= 10
                f.add(az, el, rssi, (t * 1000).toLong() + 1_000)
                t += 0.7 + rnd.nextDouble() * 0.6
            }
            val b = f.estimate() ?: continue
            azErr += abs(RadioMath.norm180(b.azimuthDeg - srcAz))
            elErr += abs(b.elevationDeg - srcEl)
        }
        azErr.sort()
        elErr.sort()
        println("Finder3D: azimuth median %.1f°, elevation median %.1f° (n=%d)".format(azErr[azErr.size / 2], elErr[elErr.size / 2], azErr.size))
        assertTrue(azErr[azErr.size / 2] < 15)
        assertTrue(elErr[elErr.size / 2] < 20)
    }

    /**
     * Source somewhere in the room (floor to ceiling, 1.5–5 m away), a short, sloppy 3D scan. Knowing where the floor
     * is (gravity) plus the rough distance must make the elevation better, not worse.
     */
    @Test
    fun floorAndCeilingImproveElevation() {
        val raw = mutableListOf<Double>()
        val bounded = mutableListOf<Double>()
        for (seed in 1..300L) {
            val rnd = Random(seed)
            val d = 1.5 + rnd.nextDouble() * 3.5
            val height = -1.2 + rnd.nextDouble() * 2.6 // relative to the phone
            val srcEl = Math.toDegrees(asin((height / d).coerceIn(-1.0, 1.0)))
            val srcAz = rnd.nextDouble() * 360
            val f = Finder3D()
            var t = 0.0
            while (t < 30) {
                val az = RadioMath.norm360(t * 12)
                val el = 40 * sin(t * 0.6) + rnd.nextGaussian() * 8
                val c = cos(Math.toRadians(el)) * cos(Math.toRadians(srcEl)) * cos(Math.toRadians(az - srcAz)) +
                    sin(Math.toRadians(el)) * sin(Math.toRadians(srcEl))
                f.add(az, el, -65 + 4 * c + rnd.nextGaussian() * 4, (t * 1000).toLong() + 1_000)
                t += 0.7 + rnd.nextDouble() * 0.6
            }
            val b = f.estimate() ?: continue
            // Distance from signal strength: off by up to ±40 %.
            val dEst = d * (0.6 + rnd.nextDouble() * 0.8)
            raw += abs(b.elevationDeg - srcEl)
            bounded += abs(constrainElevation(b, dEst).first - srcEl)
        }
        raw.sort()
        bounded.sort()
        val mr = raw[raw.size / 2]
        val mb = bounded[bounded.size / 2]
        println("elevation median error: %.1f° alone, %.1f° with floor/ceiling; 90 %%: %.1f° / %.1f°".format(mr, mb, raw[raw.size * 9 / 10], bounded[bounded.size * 9 / 10]))
        assertTrue("$mb vs $mr", mb < mr)
        assertTrue(bounded.average() < raw.average())
    }

    @Test
    fun roomLimitsAreSensible() {
        assertNull(roomLimits(null))
        assertNull(roomLimits(8.0)) // may be on another floor
        val r = roomLimits(3.0)!!
        assertTrue(r.start in -35.0..-25.0 && r.endInclusive in 30.0..40.0)
        val near = roomLimits(1.0)!!
        assertEquals(-90.0, near.start, 0.01) // within arm's reach anything goes
    }

    @Test
    fun uncertaintyIsHonest() {
        // The reported uncertainty should cover the real error in most cases.
        var covered = 0
        var n = 0
        for (seed in 1..300L) {
            var unc = 0.0
            val err = simulate(seed) { s ->
                val f = DirectionFinder()
                s.forEach { (h, r, t) -> f.add(h, r, t) }
                f.estimate()?.also { unc = it.uncertaintyDeg }?.bearingDeg
            } ?: continue
            n++
            if (err <= unc) covered++
        }
        println("uncertainty covers the error in %d of %d runs".format(covered, n))
        assertTrue("$covered / $n", covered >= n * 0.6)
    }
}
