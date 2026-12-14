package app.signalo.locator

import app.signalo.util.RadioMath
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

class Bearing(
    /** Direction to the source, degrees clockwise from north. */
    val bearingDeg: Double,
    /** Difference between strongest and weakest direction in dB. Larger = clearer result. */
    val spreadDb: Double,
    /** 0..1, combines spread, coverage and how concentrated the strong directions are. */
    val confidence: Double,
    val coverageDeg: Double,
)

/**
 * Body-shadow direction finding: the user turns slowly around their own axis holding the phone in front of the body.
 * The body blocks the signal from behind (≈ 5–15 dB at 2.4 GHz), so the strongest direction points to the source.
 * Samples are collected in [binCount] heading sectors; the bearing is the power-weighted circular mean.
 */
class DirectionFinder(val binCount: Int = 36) {
    private val sums = DoubleArray(binCount)
    private val counts = IntArray(binCount)
    private val sectorDeg = 360.0 / binCount

    @Synchronized
    fun add(headingDeg: Double, rssi: Double) {
        val b = bin(headingDeg)
        sums[b] += rssi
        counts[b]++
    }

    @Synchronized
    fun reset() {
        sums.fill(0.0)
        counts.fill(0)
    }

    fun bin(headingDeg: Double): Int = (RadioMath.norm360(headingDeg) / sectorDeg).toInt().coerceIn(0, binCount - 1)

    @Synchronized
    fun binMeans(): List<Double?> = (0 until binCount).map { if (counts[it] > 0) sums[it] / counts[it] else null }

    val coverageDeg: Double @Synchronized get() = counts.count { it > 0 } * sectorDeg

    /** Returns null until at least a third of the circle has been covered. */
    fun estimate(): Bearing? {
        val means = binMeans()
        val filled = means.indices.filter { means[it] != null }
        if (filled.size < binCount / 3) return null
        // Light smoothing over neighbouring sectors reduces the influence of single outliers.
        val smoothed = filled.associateWith { i ->
            val neighbours = listOf(i - 1, i, i + 1).mapNotNull { means[(it + binCount) % binCount] }
            neighbours.average()
        }
        val max = smoothed.values.max()
        val min = smoothed.values.min()
        var sx = 0.0
        var sy = 0.0
        var sw = 0.0
        for ((i, m) in smoothed) {
            // Weight by linear power relative to the strongest sector, sharpened so weak sectors barely count.
            val w = 10.0.pow((m - max) / 5.0)
            val a = Math.toRadians((i + 0.5) * sectorDeg)
            sx += w * cos(a)
            sy += w * sin(a)
            sw += w
        }
        val bearing = RadioMath.norm360(Math.toDegrees(atan2(sy, sx)))
        val concentration = if (sw > 0) hypot(sx, sy) / sw else 0.0
        val spread = max - min
        val coverage = filled.size * sectorDeg
        val confidence = ((spread / 10.0).coerceIn(0.0, 1.0) * (coverage / 360.0) * concentration).coerceIn(0.0, 1.0)
        return Bearing(bearing, spread, confidence, coverage)
    }
}
