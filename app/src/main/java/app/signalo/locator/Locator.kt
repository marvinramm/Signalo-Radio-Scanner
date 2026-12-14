package app.signalo.locator

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import app.signalo.model.GnssFix
import app.signalo.scan.BleScanner
import app.signalo.scan.CellScanner
import app.signalo.scan.GnssScanner
import app.signalo.scan.RefCountedScanner
import app.signalo.scan.Sample
import app.signalo.scan.WifiScanner
import app.signalo.settings.Settings
import app.signalo.util.RadioMath
import app.signalo.util.RssiKalman
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class SourceKind { BLE, WIFI, CELL }

class LocatorTarget(
    val key: String,
    val kind: SourceKind,
    val label: String,
    val subtitle: String,
    val freqMhz: Int? = null,
    val measuredPower: Int? = null,
)

data class LocatorState(
    val target: LocatorTarget? = null,
    val lastRssi: Int? = null,
    val smoothed: Double? = null,
    val peak: Double? = null,
    val lastSampleMs: Long = 0,
    val sampleCount: Int = 0,
    val history: List<Double> = emptyList(),
    val distanceM: Double? = null,
    val heading: Float? = null,
    val compassAvailable: Boolean = true,
    val sweeping: Boolean = false,
    val bins: List<Double?> = emptyList(),
    val bearing: Bearing? = null,
    val sound: Boolean = false,
    val vibration: Boolean = false,
    val geoRecording: Boolean = false,
    val geoSamples: Int = 0,
    val geoEstimate: GeoEstimate? = null,
    val myLocation: GnssFix? = null,
)

/** What the locate screen can do with the locator. */
interface LocatorControls {
    fun setTarget(t: LocatorTarget?)
    fun setSweeping(on: Boolean)
    fun resetSweep()
    fun setSound(on: Boolean)
    fun setVibration(on: Boolean)
    fun setGeoRecording(on: Boolean)
    fun resetGeo()
}

/**
 * Tracks one signal source: smoothed signal strength, distance estimate, Geiger-counter sound,
 * body-shadow direction finding and a position estimate from walking around.
 */
class Locator(
    context: Context,
    private val scope: CoroutineScope,
    private val ble: BleScanner,
    private val wifi: WifiScanner,
    private val cell: CellScanner,
    private val gnss: GnssScanner,
    private val compass: Compass,
) : LocatorControls {
    private val _state = MutableStateFlow(LocatorState(compassAvailable = compass.available))
    val state: StateFlow<LocatorState> = _state

    private var sampleJob: Job? = null
    private var headingJob: Job? = null
    private var soundJob: Job? = null
    private var geoJob: Job? = null
    private var acquired: RefCountedScanner? = null
    private var compassHeld = false
    private var gnssHeld = false
    private var wifiWasFast = false
    private val kalman = RssiKalman(q = 0.6, r = 5.0)
    private val finder = DirectionFinder()
    private val estimator = PositionEstimator()
    private var lastGeoAdd = 0L
    private var lastGeoCompute = 0L
    private var declinationSet = false
    private var tone: ToneGenerator? = null
    private var toneVolume = -1
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

    private fun vibrate(effect: VibrationEffect) {
        try {
            vibrator?.vibrate(effect)
        } catch (_: SecurityException) {
        }
    }

    private fun amp(x: Double): Int = (x * Settings.current.vibrationStrength.scale * 255).toInt().coerceIn(1, 255)

    /** One Geiger counter click at signal level [f] (0..1): a beep and/or a pulse that gets longer and stronger. */
    private fun click(f: Double, sound: Boolean, vibration: Boolean) {
        val s = Settings.current
        if (sound) {
            if (s.geigerVolume != toneVolume) {
                tone?.release()
                tone = if (s.geigerVolume > 0) {
                    try { ToneGenerator(AudioManager.STREAM_MUSIC, s.geigerVolume) } catch (_: RuntimeException) { null }
                } else {
                    null
                }
                toneVolume = s.geigerVolume
            }
            tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 30)
        }
        if (vibration) vibrate(VibrationEffect.createOneShot((15 + 30 * f).toLong(), amp(0.25 + 0.75 * f)))
    }

    /** Two strong pulses: the best signal so far was just exceeded. */
    private fun peakPulse() = vibrate(
        VibrationEffect.createWaveform(longArrayOf(0, 45, 70, 45), intArrayOf(0, amp(1.0), 0, amp(1.0)), -1),
    )

    /** Three short ticks: the phone points at the measured direction of the source. */
    private fun aimTicks() = vibrate(
        VibrationEffect.createWaveform(longArrayOf(0, 12, 45, 12, 45, 12), intArrayOf(0, amp(0.8), 0, amp(0.8), 0, amp(0.8)), -1),
    )

    override fun setTarget(t: LocatorTarget?) {
        sampleJob?.cancel()
        headingJob?.cancel()
        acquired?.release()
        acquired = null
        if (compassHeld) {
            compass.release()
            compassHeld = false
        }
        if (_state.value.target?.kind == SourceKind.WIFI) wifi.setFast(wifiWasFast)
        setGeoRecording(false)
        soundJob?.cancel()
        soundJob = null
        kalman.reset()
        finder.reset()
        estimator.reset()
        _state.value = LocatorState(target = t, compassAvailable = compass.available, vibration = t != null && Settings.current.vibrate)
        if (t == null) {
            restartFeedback()
            return
        }

        val src = when (t.kind) {
            SourceKind.BLE -> ble
            SourceKind.WIFI -> wifi
            SourceKind.CELL -> cell
        }
        src.acquire()
        acquired = src
        if (t.kind == SourceKind.WIFI) {
            // Wi-Fi needs frequent scans for live tracking (only effective with scan throttling turned off).
            wifiWasFast = wifi.fastMode.value
            wifi.setFast(true)
        }
        compass.acquire()
        compassHeld = true
        sampleJob = scope.launch { src.samples.filter { it.key == t.key }.collect { onSample(it) } }
        headingJob = scope.launch { compass.azimuth.collect { az -> _state.update { it.copy(heading = az) } } }
        restartFeedback()
    }

    override fun setSweeping(on: Boolean) {
        if (on) finder.reset()
        _state.update { it.copy(sweeping = on, bins = if (on) finder.binMeans() else it.bins, bearing = if (on) null else it.bearing) }
    }

    override fun resetSweep() {
        finder.reset()
        _state.update { it.copy(bins = finder.binMeans(), bearing = null) }
    }

    override fun setSound(on: Boolean) {
        _state.update { it.copy(sound = on) }
        restartFeedback()
    }

    override fun setVibration(on: Boolean) {
        _state.update { it.copy(vibration = on) }
        restartFeedback()
    }

    /** Geiger counter loop for sound and/or vibration: the stronger the signal, the faster the clicks. */
    private fun restartFeedback() {
        soundJob?.cancel()
        soundJob = null
        val st0 = _state.value
        if (!st0.sound) {
            tone?.release()
            tone = null
            toneVolume = -1
        }
        if (st0.target == null || (!st0.sound && !st0.vibration)) return
        soundJob = scope.launch {
            var lastPeak = _state.value.peak
            var lastPeakPulse = 0L
            var lastAim = 0L
            while (isActive) {
                val st = _state.value
                val sm = st.smoothed
                val now = System.currentTimeMillis()
                val fresh = now - st.lastSampleMs < 4_000
                if (!fresh || sm == null) {
                    delay(400)
                    continue
                }
                val s = Settings.current
                val peak = st.peak
                if (st.vibration && s.vibratePeak && peak != null && lastPeak != null && peak > lastPeak + 0.5 &&
                    now - lastPeakPulse > 1_500
                ) {
                    peakPulse()
                    lastPeakPulse = now
                    lastPeak = peak
                    delay(250)
                    continue
                }
                if (peak != null && (lastPeak == null || peak > lastPeak)) lastPeak = peak
                val b = st.bearing
                val h = st.heading
                if (st.vibration && s.vibrateAim && !st.sweeping && b != null && h != null &&
                    abs(RadioMath.norm180(b.bearingDeg - h)) < 15 && now - lastAim > 1_200
                ) {
                    aimTicks()
                    lastAim = now
                    delay(250)
                    continue
                }
                val f = ((sm + 100) / 65).coerceIn(0.0, 1.0)
                click(f, st.sound, st.vibration)
                delay((1200 - 1110 * f).toLong())
            }
        }
    }

    override fun setGeoRecording(on: Boolean) {
        if (on == gnssHeld) {
            _state.update { it.copy(geoRecording = on) }
            return
        }
        if (on) {
            gnss.acquire()
            gnssHeld = true
            geoJob = scope.launch {
                gnss.fix.collect { f ->
                    if (f != null && !declinationSet) {
                        compass.setLocation(f.lat, f.lon, f.altitude ?: 0.0)
                        declinationSet = true
                    }
                    _state.update { it.copy(myLocation = f) }
                }
            }
        } else {
            geoJob?.cancel()
            gnss.release()
            gnssHeld = false
        }
        _state.update { it.copy(geoRecording = on) }
    }

    override fun resetGeo() {
        estimator.reset()
        _state.update { it.copy(geoSamples = 0, geoEstimate = null) }
    }

    private fun onSample(s: Sample) {
        val sm = kalman.update(s.rssi.toDouble())
        val st = _state.value
        val t = st.target ?: return
        if (st.sweeping) st.heading?.let { finder.add(it.toDouble(), s.rssi.toDouble()) }
        val dist = when (t.kind) {
            SourceKind.BLE -> RadioMath.bleDistance(sm, t.measuredPower ?: -59)
            SourceKind.WIFI -> t.freqMhz?.let { RadioMath.wifiDistance(sm, it) }
            SourceKind.CELL -> null
        }
        var geoCount = st.geoSamples
        if (st.geoRecording) {
            val fix = gnss.fix.value
            val now = System.currentTimeMillis()
            if (fix != null && now - fix.receivedMs < 5_000 && fix.accuracy < 25f && now - lastGeoAdd > 700) {
                estimator.add(GeoSample(fix.lat, fix.lon, sm))
                lastGeoAdd = now
                geoCount = estimator.size
                if (now - lastGeoCompute > 2_000) {
                    lastGeoCompute = now
                    scope.launch(Dispatchers.Default) {
                        val est = estimator.estimate()
                        _state.update { it.copy(geoEstimate = est) }
                    }
                }
            }
        }
        _state.update {
            it.copy(
                lastRssi = s.rssi,
                smoothed = sm,
                peak = maxOf(it.peak ?: sm, sm),
                lastSampleMs = s.timeMs,
                sampleCount = it.sampleCount + 1,
                history = (it.history + sm).takeLast(150),
                distanceM = dist,
                bins = if (it.sweeping) finder.binMeans() else it.bins,
                bearing = if (it.sweeping) finder.estimate() ?: it.bearing else it.bearing,
                geoSamples = geoCount,
            )
        }
    }
}
