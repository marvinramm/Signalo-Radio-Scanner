package app.signalo.locator

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

class GeoSample(val lat: Double, val lon: Double, val rssi: Double)

class GeoEstimate(
    val lat: Double,
    val lon: Double,
    /** Rough uncertainty radius in metres. */
    val radiusM: Double,
    val method: Method,
    /** Size of the area walked so far in metres. */
    val walkExtentM: Double,
    val samples: Int,
) {
    enum class Method { CENTROID, MODEL }
}

/**
 * Estimates where a transmitter is from signal strengths measured at different GPS positions ("walk-around" mode).
 *
 * With a small walk area it returns the power-weighted centroid (where the signal was strongest). Once the user
 * has covered more than ~15 m it fits the log-distance path loss model rssi = A − 10·n·log10(d) on a grid
 * and returns the position with the smallest error.
 */
class PositionEstimator(private val maxSamples: Int = 800, private val pathLossExponent: Double = 2.5) {

    private val samples = ArrayList<GeoSample>()

    val size: Int @Synchronized get() = samples.size

    @Synchronized
    fun add(s: GeoSample) {
        samples += s
        if (samples.size > maxSamples) samples.removeAt(0)
    }

    @Synchronized
    fun reset() = samples.clear()

    fun estimate(): GeoEstimate? {
        val s = synchronized(this) { samples.toList() }
        if (s.size < 5) return null
        val lat0 = s[0].lat
        val lon0 = s[0].lon
        val kx = cos(Math.toRadians(lat0)) * 111_320.0
        val ky = 110_540.0
        val xs = DoubleArray(s.size) { (s[it].lon - lon0) * kx }
        val ys = DoubleArray(s.size) { (s[it].lat - lat0) * ky }
        val rs = DoubleArray(s.size) { s[it].rssi }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()
        val extent = hypot(maxX - minX, maxY - minY)

        fun toGeo(x: Double, y: Double) = (lat0 + y / ky) to (lon0 + x / kx)

        // Weighted centroid
        val maxR = rs.max()
        var sw = 0.0
        var cx = 0.0
        var cy = 0.0
        for (i in rs.indices) {
            val w = 10.0.pow((rs[i] - maxR) / 10.0)
            sw += w
            cx += w * xs[i]
            cy += w * ys[i]
        }
        cx /= sw
        cy /= sw
        if (extent < 15.0) {
            val (la, lo) = toGeo(cx, cy)
            return GeoEstimate(la, lo, max(extent, 10.0) + 10.0, GeoEstimate.Method.CENTROID, extent, s.size)
        }

        // Grid search with the path loss model.
        val margin = max(30.0, extent * 0.6)
        val steps = 60
        val x0 = minX - margin
        val y0 = minY - margin
        val dx = (maxX - minX + 2 * margin) / steps
        val dy = (maxY - minY + 2 * margin) / steps
        val n = pathLossExponent
        val ld = DoubleArray(s.size)
        val costs = Array(steps + 1) { DoubleArray(steps + 1) }
        var best = Double.MAX_VALUE
        var bi = 0
        var bj = 0
        for (i in 0..steps) for (j in 0..steps) {
            val x = x0 + i * dx
            val y = y0 + j * dy
            var sumA = 0.0
            for (k in rs.indices) {
                val d = max(1.0, hypot(x - xs[k], y - ys[k]))
                ld[k] = 10 * n * log10(d)
                sumA += rs[k] + ld[k]
            }
            val a = sumA / rs.size
            var cost = 0.0
            for (k in rs.indices) {
                val e = rs[k] - (a - ld[k])
                cost += e * e
            }
            cost /= rs.size
            costs[i][j] = cost
            if (cost < best) {
                best = cost
                bi = i
                bj = j
            }
        }
        val bx = x0 + bi * dx
        val by = y0 + bj * dy
        // Uncertainty: RMS distance of all grid points whose error is within 20 % of the best one.
        var acc = 0.0
        var cnt = 0
        for (i in 0..steps) for (j in 0..steps) {
            if (costs[i][j] <= best * 1.2 + 1.0) {
                val d = hypot(x0 + i * dx - bx, y0 + j * dy - by)
                acc += d * d
                cnt++
            }
        }
        val radius = max(sqrt(acc / max(cnt, 1)), max(dx, dy))
        val (la, lo) = toGeo(bx, by)
        return GeoEstimate(la, lo, radius, GeoEstimate.Method.MODEL, extent, s.size)
    }
}
