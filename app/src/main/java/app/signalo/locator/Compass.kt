package app.signalo.locator

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** How the phone is held. Flat = screen facing up, upright = screen facing you. */
enum class Hold { FLAT_PORTRAIT, FLAT_LANDSCAPE, UPRIGHT_PORTRAIT, UPRIGHT_LANDSCAPE }

/**
 * Full orientation of the phone.
 * @param facingDeg direction away from the body (where the user faces), true north = 0°, for any way of holding the phone
 * @param screenDeg direction of "up" on the screen as drawn, used to rotate arrows on screen
 * @param aimAzDeg / aimElDeg where the leading edge of the phone points, including up/down (for 3D measuring)
 */
data class Pose(
    val facingDeg: Float,
    val screenDeg: Float,
    val aimAzDeg: Float,
    val aimElDeg: Float,
    val hold: Hold,
)

/**
 * Orientation of the phone from the rotation vector sensor.
 *
 * The facing direction is the horizontal part of (leading edge − screen normal). For a phone held flat that is the
 * leading edge, for a phone held upright the back of the phone, and in between both agree, so it stays stable
 * however the phone is tilted (unlike the classic azimuth, which breaks down when the phone is upright).
 * The leading edge is the top in portrait and a long side in landscape: taken from the screen rotation, or from
 * gravity when the screen doesn't rotate but the phone is clearly held sideways.
 */
class Compass(context: Context) : SensorEventListener {

    private val sm: SensorManager? = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val display: Display? = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    private var users = 0
    private var declination = 0f

    val available: Boolean get() = sensor != null

    private val _pose = MutableStateFlow<Pose?>(null)
    val pose: StateFlow<Pose?> = _pose

    /** Kept for callers that only need the on-screen heading. */
    val azimuth = _pose.map { it?.screenDeg }.distinctUntilChanged()

    private val rot = FloatArray(9)
    private val facing = Smoother()
    private val screen = Smoother()
    private val aim = Smoother()
    private var aimEl = Double.NaN
    /** Leading edge when the screen doesn't rotate: 0 = top (+y), +1 = right side (+x), -1 = left side (-x). */
    private var gravityEdge = 0

    @Synchronized
    fun acquire() {
        if (users++ == 0 && sensor != null) sm?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    @Synchronized
    fun release() {
        if (users == 0) return
        if (--users == 0) {
            sm?.unregisterListener(this)
            _pose.value = null
            facing.reset()
            screen.reset()
            aim.reset()
            aimEl = Double.NaN
        }
    }

    /** Magnetic declination at the current position, so headings refer to true north (as maps do). */
    fun setLocation(lat: Double, lon: Double, alt: Double) {
        declination = GeomagneticField(lat.toFloat(), lon.toFloat(), alt.toFloat(), System.currentTimeMillis()).declination
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, event.values)
        // Device axes in world coordinates (east, north, up).
        val x = doubleArrayOf(rot[0].toDouble(), rot[3].toDouble(), rot[6].toDouble())
        val y = doubleArrayOf(rot[1].toDouble(), rot[4].toDouble(), rot[7].toDouble())
        val z = doubleArrayOf(rot[2].toDouble(), rot[5].toDouble(), rot[8].toDouble())
        val p = computePose(x, y, z, displayRotation())
        _pose.value = p
    }

    private fun displayRotation(): Int = try { display?.rotation ?: Surface.ROTATION_0 } catch (_: Exception) { Surface.ROTATION_0 }

    /** Pure geometry, separated for tests. */
    internal fun computePose(x: DoubleArray, y: DoubleArray, z: DoubleArray, rotation: Int): Pose {
        val screenUp = when (rotation) {
            Surface.ROTATION_90 -> x
            Surface.ROTATION_180 -> neg(y)
            Surface.ROTATION_270 -> neg(x)
            else -> y
        }
        // Screen does not rotate (portrait): detect a sideways hold from gravity, with hysteresis.
        val edge = if (rotation == Surface.ROTATION_0) {
            val xu = x[2]
            val yu = y[2]
            when {
                abs(xu) > 0.5 && abs(xu) > abs(yu) + 0.2 -> gravityEdge = if (xu > 0) 1 else -1
                abs(yu) > abs(xu) + 0.2 && yu > 0.3 -> gravityEdge = 0
            }
            when (gravityEdge) {
                1 -> x
                -1 -> neg(x)
                else -> y
            }
        } else {
            screenUp
        }
        val landscape = if (rotation == Surface.ROTATION_0) gravityEdge != 0 else rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
        val upright = abs(z[2]) < 0.5
        val hold = when {
            upright && landscape -> Hold.UPRIGHT_LANDSCAPE
            upright -> Hold.UPRIGHT_PORTRAIT
            landscape -> Hold.FLAT_LANDSCAPE
            else -> Hold.FLAT_PORTRAIT
        }
        val f = facing.add(azimuthOf(edge[0] - z[0], edge[1] - z[1]))
        val s = screen.add(azimuthOf(screenUp[0] - z[0], screenUp[1] - z[1]))
        val a = aim.add(azimuthOf(edge[0], edge[1]))
        val el = Math.toDegrees(asin(edge[2].coerceIn(-1.0, 1.0)))
        aimEl = if (aimEl.isNaN()) el else aimEl + 0.2 * (el - aimEl)
        return Pose(f.toFloat(), s.toFloat(), a.toFloat(), aimEl.toFloat(), hold)
    }

    private fun neg(v: DoubleArray) = doubleArrayOf(-v[0], -v[1], -v[2])

    private fun azimuthOf(east: Double, north: Double): Double = Math.toDegrees(atan2(east, north)) + declination

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /** Low-pass filter on the unit circle (avoids jumps at 0°/360°). */
    private class Smoother {
        private var sx = Double.NaN
        private var sy = Double.NaN

        fun reset() {
            sx = Double.NaN
        }

        fun add(deg: Double): Double {
            val r = Math.toRadians(deg)
            if (sx.isNaN()) {
                sx = cos(r)
                sy = sin(r)
            } else {
                sx += 0.15 * (cos(r) - sx)
                sy += 0.15 * (sin(r) - sy)
            }
            return (Math.toDegrees(atan2(sy, sx)) + 360) % 360
        }
    }
}
