package app.signalo.locator

import app.signalo.util.LinearFit
import app.signalo.util.RadioMath
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.sin

class Bearing(
    /** Direction to the source, degrees clockwise from north. */
    val bearingDeg: Double,
    /** Difference between strongest and weakest direction in dB. Larger = clearer result. */
    val spreadDb: Double,
    /** 0..1, combines spread, coverage and how concentrated the strong directions are. */
    val confidence: Double,
    val coverageDeg: Double,
    /** Roughly the 68 % range of the bearing in degrees (±). */
    val uncertaintyDeg: Double = 180.0,
)

/**
 * Body-shadow direction finding: the user turns slowly around their own axis holding the phone in front of the body.
 * The body blocks the signal from behind (≈ 5–15 dB at 2.4 GHz), so the strongest direction points to the source.
 * Samples are collected in [binCount] heading sectors; the bearing is the power-weighted circular mean.
 *
 * It runs continuously: older samples fade out with a half-life of [halfLifeMs], so the direction follows
 * the user as they walk, and a fresh turn on the spot quickly replaces an outdated estimate.
 */
class DirectionFinder(val binCount: Int = 36, private val halfLifeMs: Double = 45_000.0) {
    private val sums = DoubleArray(binCount)
    private val weights = DoubleArray(binCount)
    private val sectorDeg = 360.0 / binCount
    private var lastMs = 0L

    @Synchronized
    fun add(headingDeg: Double, rssi: Double, nowMs: Long = System.currentTimeMillis()) {
        if (lastMs > 0 && nowMs > lastMs) {
            val f = 0.5.pow((nowMs - lastMs) / halfLifeMs)
            for (i in 0 until binCount) {
                sums[i] *= f
                weights[i] *= f
            }
        }
        lastMs = nowMs
        val b = bin(headingDeg)
        sums[b] += rssi
        weights[b] += 1.0
    }

    @Synchronized
    fun reset() {
        sums.fill(0.0)
        weights.fill(0.0)
        lastMs = 0L
    }

    /** A sector counts as measured while it still has a meaningful (not yet faded) weight. */
    private fun filled(i: Int) = weights[i] > 0.15

    fun bin(headingDeg: Double): Int = (RadioMath.norm360(headingDeg) / sectorDeg).toInt().coerceIn(0, binCount - 1)

    @Synchronized
    fun binMeans(): List<Double?> = (0 until binCount).map { if (filled(it)) sums[it] / weights[it] else null }

    val coverageDeg: Double @Synchronized get() = (0 until binCount).count { filled(it) } * sectorDeg

    /** Weights of the sectors (number of samples, faded). */
    @Synchronized
    fun binWeights(): List<Double> = weights.toList()

    /**
     * Fits RSSI(θ) = A + a·cos θ + b·sin θ to all measured sectors (the body shadow is, to first order, a cosine
     * around the source). Unlike picking the strongest sectors, every measurement counts, single noisy sectors
     * barely move the result, and deep fades are damped by robust re-weighting. The spread of the residuals gives
     * an honest uncertainty. Returns null until at least a third of the circle has been covered.
     */
    fun estimate(): Bearing? {
        val means = binMeans()
        val w = binWeights()
        val filled = means.indices.filter { means[it] != null }
        if (filled.size < binCount / 3) return null
        val rows = filled.map { i ->
            val a = Math.toRadians((i + 0.5) * sectorDeg)
            doubleArrayOf(1.0, cos(a), sin(a))
        }
        val y = DoubleArray(filled.size) { means[filled[it]]!! }
        // Cap the weight so lingering in one direction doesn't drown out the others.
        val ww = DoubleArray(filled.size) { w[filled[it]].coerceAtMost(6.0) }
        val fit = LinearFit.fit(rows, y, ww, doubleArrayOf(0.0, 1e-3, 1e-3)) ?: return null
        val n = fit.coef[1] // north component (cos)
        val e = fit.coef[2] // east component (sin)
        val amp = hypot(n, e)
        val bearing = RadioMath.norm360(Math.toDegrees(atan2(e, n)))
        // Error propagation for θ = atan2(e, n).
        val vn = fit.cov[1][1]
        val ve = fit.cov[2][2]
        val cne = fit.cov[1][2]
        val varTheta = if (amp > 1e-9) (n * n * ve + e * e * vn - 2 * n * e * cne) / (amp * amp * amp * amp) else Double.POSITIVE_INFINITY
        val unc = Math.toDegrees(sqrt(varTheta.coerceAtLeast(0.0))).coerceAtMost(180.0).let { if (it.isNaN()) 180.0 else it }
        val coverage = filled.size * sectorDeg
        val confidence = (1 - unc / 45.0).coerceIn(0.0, 1.0)
        return Bearing(bearing, 2 * amp, confidence, coverage, unc)
    }
}
