package app.signalo.scan

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.location.LocationManagerCompat
import app.signalo.model.GnssFix
import app.signalo.model.Satellite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/** Satellites (GPS, GLONASS, Galileo, BeiDou, QZSS, SBAS, NavIC) and the current position. */
@SuppressLint("MissingPermission")
class GnssScanner(context: Context) : RefCountedScanner() {

    private val appContext = context.applicationContext
    private val lm: LocationManager? = appContext.getSystemService(LocationManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    private val _satellites = MutableStateFlow<List<Satellite>>(emptyList())
    val satellites: StateFlow<List<Satellite>> = _satellites

    private val _fix = MutableStateFlow<GnssFix?>(null)
    val fix: StateFlow<GnssFix?> = _fix

    val hardware: String?
        get() = if (Build.VERSION.SDK_INT >= 28) {
            listOfNotNull(lm?.gnssHardwareModelName, lm?.gnssYearOfHardware?.takeIf { it > 0 }?.let { "($it)" })
                .joinToString(" ").ifBlank { null }
        } else {
            null
        }

    val isLocationEnabled: Boolean get() = lm?.let { LocationManagerCompat.isLocationEnabled(it) } ?: false

    private val statusCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            _satellites.value = (0 until status.satelliteCount).map { i ->
                val carrier = if (status.hasCarrierFrequencyHz(i)) status.getCarrierFrequencyHz(i) / 1e6 else null
                Satellite(
                    constellation = constellation(status.getConstellationType(i)),
                    svid = status.getSvid(i),
                    cn0 = status.getCn0DbHz(i),
                    elevation = status.getElevationDegrees(i),
                    azimuth = status.getAzimuthDegrees(i),
                    usedInFix = status.usedInFix(i),
                    hasAlmanac = status.hasAlmanacData(i),
                    hasEphemeris = status.hasEphemerisData(i),
                    band = carrier?.let { band(it.toDouble()) },
                )
            }
        }
    }

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onLocation(location)

        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    override fun onStart() {
        val m = lm ?: run {
            _problem.value = ScanProblem.NO_HARDWARE
            return
        }
        if (!isLocationEnabled) _problem.value = ScanProblem.LOCATION_OFF
        @Suppress("DEPRECATION")
        m.registerGnssStatusCallback(statusCallback, main)
        val providers = m.getProviders(true)
        if (LocationManager.GPS_PROVIDER in providers) {
            m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
        }
        if (LocationManager.NETWORK_PROVIDER in providers) {
            m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 0f, listener, Looper.getMainLooper())
        }
        if (_fix.value == null) {
            (m.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: m.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))
                ?.let { onLocation(it, received = it.time) }
        }
        setRunning(true)
    }

    override fun onStop() {
        lm?.unregisterGnssStatusCallback(statusCallback)
        lm?.removeUpdates(listener)
        _satellites.value = emptyList()
    }

    private fun onLocation(l: Location, received: Long = System.currentTimeMillis()) {
        val cur = _fix.value
        // Keep a recent, more accurate GPS fix instead of a coarse network position.
        if (cur != null && l.provider != LocationManager.GPS_PROVIDER && cur.provider == LocationManager.GPS_PROVIDER &&
            received - cur.receivedMs < 5_000 && cur.accuracy <= l.accuracy
        ) return
        _fix.value = GnssFix(
            l.latitude, l.longitude,
            if (l.hasAltitude()) l.altitude else null,
            if (l.hasAccuracy()) l.accuracy else 999f,
            if (l.hasSpeed()) l.speed else null,
            if (l.hasBearing()) l.bearing else null,
            l.provider ?: "?", received,
        )
    }

    companion object {
        fun constellation(type: Int): String = when (type) {
            GnssStatus.CONSTELLATION_GPS -> "GPS"
            GnssStatus.CONSTELLATION_SBAS -> "SBAS"
            GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
            GnssStatus.CONSTELLATION_QZSS -> "QZSS"
            GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"
            GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
            7 -> "NavIC"
            else -> "?"
        }

        fun band(mhz: Double): String = when {
            abs(mhz - 1575.42) < 1.5 -> "L1/E1/B1C"
            abs(mhz - 1176.45) < 1.5 -> "L5/E5a/B2a"
            abs(mhz - 1207.14) < 1.5 -> "E5b/B2I"
            abs(mhz - 1227.60) < 1.5 -> "L2"
            abs(mhz - 1278.75) < 1.5 -> "E6"
            abs(mhz - 1268.52) < 1.5 -> "B3I"
            abs(mhz - 1561.098) < 1.5 -> "B1I"
            mhz in 1597.0..1607.0 -> "G1"
            mhz in 1240.0..1250.0 -> "G2"
            else -> "%.2f MHz".format(mhz)
        }
    }
}
