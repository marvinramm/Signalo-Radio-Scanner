package app.signalo.locator

import app.signalo.util.LinearFit
import app.signalo.util.RadioMath
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Direction to the source in 3D. Elevation: + above you, − below you. */
class Bearing3D(
    val azimuthDeg: Double,
    val elevationDeg: Double,
    val spreadDb: Double,
    val confidence: Double,
    /** ± degrees (about 68 %) for azimuth and elevation. */
    val azimuthUncDeg: Double = 180.0,
    val elevationUncDeg: Double = 90.0,
)

/**
 * 3D direction finding: the signal strength is collected per direction the phone points to
 * ([AZ] azimuth sectors × [EL] elevation bands). The estimate is the power-weighted mean direction.
 * Old samples fade out with [halfLifeMs] like in [DirectionFinder].
 *
 * Up/down is much rougher than left/right: the body only shadows horizontally, for elevation only the
 * antenna pattern of the phone itself helps (a few dB).
 */
class Finder3D(private val halfLifeMs: Double = 60_000.0) {
    companion object {
        const val AZ = 24
        const val EL = 6
        const val AZ_DEG = 360.0 / AZ
        const val EL_DEG = 180.0 / EL

        fun index(azDeg: Double, elDeg: Double): Int {
            val a = (RadioMath.norm360(azDeg) / AZ_DEG).toInt().coerceIn(0, AZ - 1)
            val e = ((elDeg.coerceIn(-90.0, 90.0) + 90) / EL_DEG).toInt().coerceIn(0, EL - 1)
            return e * AZ + a
        }

        fun centerAz(i: Int) = (i % AZ + 0.5) * AZ_DEG
        fun centerEl(i: Int) = (i / AZ + 0.5) * EL_DEG - 90
    }

    private val sums = DoubleArray(AZ * EL)
    private val weights = DoubleArray(AZ * EL)
    private var lastMs = 0L

    @Synchronized
    fun add(azDeg: Double, elDeg: Double, rssi: Double, nowMs: Long) {
        if (lastMs > 0 && nowMs > lastMs) {
            val f = 0.5.pow((nowMs - lastMs) / halfLifeMs)
            for (i in sums.indices) {
                sums[i] *= f
                weights[i] *= f
            }
        }
        lastMs = nowMs
        val i = index(azDeg, elDeg)
        sums[i] += rssi
        weights[i] += 1.0
    }

    @Synchronized
    fun reset() {
        sums.fill(0.0)
        weights.fill(0.0)
        lastMs = 0L
    }

    @Synchronized
    fun means(): List<Double?> = sums.indices.map { if (weights[it] > 0.15) sums[it] / weights[it] else null }

    @Synchronized
    fun weights(): List<Double> = weights.toList()

    /**
     * Fits RSSI(d) = A + g·d over all measured directions d (unit vectors): the signal is strongest when the
     * phone points along g. Robust re-weighting damps fades. With little up/down movement the vertical part
     * is held near zero by a small ridge term, so the elevation then simply reads "level".
     */
    fun estimate(): Bearing3D? {
        val m = means()
        val wAll = weights()
        val filled = m.indices.filter { m[it] != null }
        val bands = filled.map { it / AZ }.distinct().size
        if (filled.size < 8 || bands < 2) return null
        val rows = filled.map { i ->
            val az = Math.toRadians(centerAz(i))
            val el = Math.toRadians(centerEl(i))
            doubleArrayOf(1.0, cos(el) * sin(az), cos(el) * cos(az), sin(el))
        }
        val y = DoubleArray(filled.size) { m[filled[it]]!! }
        val w = DoubleArray(filled.size) { wAll[filled[it]].coerceAtMost(6.0) }
        val total = w.sum()
        val fit = LinearFit.fit(rows, y, w, doubleArrayOf(0.0, 1e-3, 1e-3, 0.02 * total)) ?: return null
        val (ge, gn, gu) = Triple(fit.coef[1], fit.coef[2], fit.coef[3])
        val gh = sqrt(ge * ge + gn * gn)
        val g = sqrt(gh * gh + gu * gu)
        if (g < 1e-9) return null
        val az = RadioMath.norm360(Math.toDegrees(atan2(ge, gn)))
        val el = Math.toDegrees(atan2(gu, gh))
        // Error propagation.
        val c = fit.cov
        val varAz = if (gh > 1e-9) (gn * gn * c[1][1] + ge * ge * c[2][2] - 2 * ge * gn * c[1][2]) / (gh * gh * gh * gh) else Double.POSITIVE_INFINITY
        val varEl = (gh * gh * c[3][3] + gu * gu * (ge * ge * c[1][1] + gn * gn * c[2][2]) / (gh * gh).coerceAtLeast(1e-9)) / (g * g * g * g)
        val azUnc = Math.toDegrees(sqrt(varAz.coerceAtLeast(0.0))).let { if (it.isNaN()) 180.0 else it.coerceAtMost(180.0) }
        val elUnc = Math.toDegrees(sqrt(varEl.coerceAtLeast(0.0))).let { if (it.isNaN()) 90.0 else it.coerceAtMost(90.0) }
        val confidence = (1 - maxOf(azUnc, elUnc) / 45.0).coerceIn(0.0, 1.0)
        return Bearing3D(az, el, 2 * g, confidence, azUnc, elUnc)
    }
}

/** Recommendation: holding the phone like [best] gives [gainDb] more signal than [current]. */
class HoldAdvice(val best: Hold, val current: Hold, val gainDb: Double, val offsets: Map<Hold, Double>)

/**
 * Compares how the phone is held. Signals are collected per hold and per facing direction (30° sectors),
 * so a difference between two holds is only counted where both were measured facing the same way.
 * The result is the typical gain of each hold relative to the average, i.e. the antenna and hand effect
 * of this particular phone, which can be 5–10 dB.
 */
class HoldStats(private val halfLifeMs: Double = 120_000.0) {
    private val bins = 12
    private val sums = Array(Hold.entries.size) { DoubleArray(bins) }
    private val weights = Array(Hold.entries.size) { DoubleArray(bins) }
    private var lastMs = 0L

    @Synchronized
    fun add(hold: Hold, facingDeg: Double, rssi: Double, nowMs: Long) {
        if (lastMs > 0 && nowMs > lastMs) {
            val f = 0.5.pow((nowMs - lastMs) / halfLifeMs)
            for (h in sums.indices) for (b in 0 until bins) {
                sums[h][b] *= f
                weights[h][b] *= f
            }
        }
        lastMs = nowMs
        val b = (RadioMath.norm360(facingDeg) / (360.0 / bins)).toInt().coerceIn(0, bins - 1)
        sums[hold.ordinal][b] += rssi
        weights[hold.ordinal][b] += 1.0
    }

    @Synchronized
    fun reset() {
        sums.forEach { it.fill(0.0) }
        weights.forEach { it.fill(0.0) }
        lastMs = 0L
    }

    private fun meansLocked() = Array(sums.size) { h -> DoubleArray(bins) { b -> if (weights[h][b] >= 2.0) sums[h][b] / weights[h][b] else Double.NaN } }

    /** Mean difference a − b in dB over the sectors where both holds were measured, or null. */
    @Synchronized
    fun difference(a: Hold, b: Hold): Double? {
        val mean = meansLocked()
        val d = (0 until bins).mapNotNull { s ->
            val x = mean[a.ordinal][s]
            val y = mean[b.ordinal][s]
            if (x.isNaN() || y.isNaN()) null else x - y
        }
        return if (d.isEmpty()) null else d.average()
    }

    /** How each measured hold compares with the others on average, in dB (for ranking). Needs a few samples per hold. */
    @Synchronized
    fun offsets(): Map<Hold, Double> {
        val mean = meansLocked()
        val res = mutableMapOf<Hold, Double>()
        // Pairwise differences in shared sectors, then each hold's average difference to all others.
        for (h in sums.indices) {
            var total = 0.0
            var n = 0
            for (o in sums.indices) {
                if (o == h) continue
                for (b in 0 until bins) {
                    val a = mean[h][b]
                    val c = mean[o][b]
                    if (!a.isNaN() && !c.isNaN()) {
                        total += a - c
                        n++
                    }
                }
            }
            if (n > 0) res[Hold.entries[h]] = total / n
        }
        return res
    }

    fun advice(current: Hold): HoldAdvice? {
        val off = offsets()
        if (off.size < 2) return null
        if (current !in off) return null
        val best = off.maxBy { it.value }.key
        val gain = if (best == current) 0.0 else difference(best, current) ?: return null
        return HoldAdvice(best, current, gain, off)
    }
}
