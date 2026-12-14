package app.signalo.util

import app.signalo.settings.Settings

/**
 * One-dimensional Kalman filter for RSSI values.
 * [q] = process noise (how fast the true signal may change), [r] = measurement noise (dB²).
 */
class RssiKalman(private val q: Double = 0.08, private val r: Double = 4.0) {
    private var x = Double.NaN
    private var p = 1.0

    val value: Double get() = x

    fun update(z: Double): Double {
        if (x.isNaN()) {
            x = z
            p = r
            return x
        }
        p += q * Settings.current.smoothing.qScale
        val k = p / (p + r)
        x += k * (z - x)
        p *= (1 - k)
        return x
    }

    fun reset() {
        x = Double.NaN
        p = 1.0
    }
}
