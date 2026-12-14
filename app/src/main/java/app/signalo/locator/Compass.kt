package app.signalo.locator

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Heading of the phone (0° = true north, clockwise) from the rotation vector sensor.
 * Works best with the phone held flat in front of the body.
 */
class Compass(context: Context) : SensorEventListener {

    private val sm: SensorManager? = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private var users = 0
    private var declination = 0f
    private var sx = Double.NaN
    private var sy = Double.NaN

    val available: Boolean get() = sensor != null

    private val _azimuth = MutableStateFlow<Float?>(null)
    val azimuth: StateFlow<Float?> = _azimuth

    private val rot = FloatArray(9)
    private val orientation = FloatArray(3)

    @Synchronized
    fun acquire() {
        if (users++ == 0 && sensor != null) sm?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    @Synchronized
    fun release() {
        if (users == 0) return
        if (--users == 0) {
            sm?.unregisterListener(this)
            _azimuth.value = null
            sx = Double.NaN
        }
    }

    /** Magnetic declination at the current position, so headings refer to true north (as maps do). */
    fun setLocation(lat: Double, lon: Double, alt: Double) {
        declination = GeomagneticField(lat.toFloat(), lon.toFloat(), alt.toFloat(), System.currentTimeMillis()).declination
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, event.values)
        SensorManager.getOrientation(rot, orientation)
        val az = Math.toDegrees(orientation[0].toDouble()) + declination
        val r = Math.toRadians(az)
        // Low-pass filter on the unit circle (avoids jumps at 0°/360°).
        if (sx.isNaN()) {
            sx = cos(r)
            sy = sin(r)
        } else {
            sx += 0.15 * (cos(r) - sx)
            sy += 0.15 * (sin(r) - sy)
        }
        val deg = (Math.toDegrees(atan2(sy, sx)) + 360) % 360
        _azimuth.value = deg.toFloat()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
