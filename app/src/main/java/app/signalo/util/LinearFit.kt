package app.signalo.util

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Weighted linear least squares with optional ridge terms and robust re-weighting.
 * Fits y ≈ Σ c_j · x_j. Returns the coefficients and their covariance.
 */
object LinearFit {

    class Result(val coef: DoubleArray, val cov: Array<DoubleArray>, val sigma: Double, val residuals: DoubleArray)

    /**
     * @param rows design matrix, one row per observation
     * @param y observations
     * @param w weight of each observation (e.g. number of samples behind a mean)
     * @param ridge extra value added to the diagonal per coefficient (0 = none)
     * @param robustIterations re-weighting rounds that damp outliers (Huber, 1.5 σ)
     */
    fun fit(rows: List<DoubleArray>, y: DoubleArray, w: DoubleArray, ridge: DoubleArray, robustIterations: Int = 2): Result? {
        val n = rows.size
        val p = ridge.size
        if (n <= p) return null
        var ww = w.copyOf()
        var res: Result? = null
        repeat(robustIterations + 1) { iter ->
            val r = solve(rows, y, ww, ridge) ?: return res
            res = r
            if (iter < robustIterations && r.sigma > 1e-9) {
                ww = DoubleArray(n) { i ->
                    val k = abs(r.residuals[i]) * sqrt(w[i]) / (1.5 * r.sigma)
                    w[i] * if (k <= 1) 1.0 else 1.0 / k
                }
            }
        }
        return res
    }

    private fun solve(rows: List<DoubleArray>, y: DoubleArray, w: DoubleArray, ridge: DoubleArray): Result? {
        val p = ridge.size
        val a = Array(p) { DoubleArray(p) }
        val b = DoubleArray(p)
        for (i in rows.indices) {
            val x = rows[i]
            for (j in 0 until p) {
                b[j] += w[i] * x[j] * y[i]
                for (k in 0 until p) a[j][k] += w[i] * x[j] * x[k]
            }
        }
        for (j in 0 until p) a[j][j] += ridge[j]
        val inv = invert(a) ?: return null
        val coef = DoubleArray(p) { j -> (0 until p).sumOf { k -> inv[j][k] * b[k] } }
        val residuals = DoubleArray(rows.size) { i -> y[i] - (0 until p).sumOf { j -> coef[j] * rows[i][j] } }
        // Variance of one sample: the weighted residuals of the means scale with 1/weight.
        val dof = (rows.size - p).coerceAtLeast(1)
        val s2 = rows.indices.sumOf { w[it] * residuals[it] * residuals[it] } / dof
        val cov = Array(p) { j -> DoubleArray(p) { k -> inv[j][k] * s2 } }
        return Result(coef, cov, sqrt(s2), residuals)
    }

    /** Gauss-Jordan inverse of a small symmetric matrix; null when singular. */
    fun invert(m: Array<DoubleArray>): Array<DoubleArray>? {
        val n = m.size
        val a = Array(n) { i -> DoubleArray(2 * n) { j -> if (j < n) m[i][j] else if (j - n == i) 1.0 else 0.0 } }
        for (c in 0 until n) {
            val piv = (c until n).maxBy { abs(a[it][c]) }
            if (abs(a[piv][c]) < 1e-12) return null
            val tmp = a[c]; a[c] = a[piv]; a[piv] = tmp
            val d = a[c][c]
            for (j in 0 until 2 * n) a[c][j] /= d
            for (r in 0 until n) if (r != c) {
                val f = a[r][c]
                if (f != 0.0) for (j in 0 until 2 * n) a[r][j] -= f * a[c][j]
            }
        }
        return Array(n) { i -> DoubleArray(n) { j -> a[i][j + n] } }
    }
}
