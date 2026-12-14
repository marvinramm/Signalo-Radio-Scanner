package app.signalo.locator

import kotlin.math.asin
import app.signalo.settings.VibrationStrength
import kotlin.math.cos
import kotlin.math.PI
import app.signalo.settings.VibrationStyle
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
    // 3D
    val pose: Pose? = null,
    val scan3d: Boolean = false,
    val sphere: List<Double?> = emptyList(),
    val bearing3d: Bearing3D? = null,
    val holdAdvice: HoldAdvice? = null,
    /** Best current direction to the source, from the 2D and 3D measurements. Drives the precision view and haptics. */
    val direction: Direction? = null,
)

/**
 * Direction to the source for the precision view. [elevationDeg] is null while up/down isn't known well enough.
 * [uncertaintyDeg] is about the 68 % range (±) of the azimuth.
 */
data class Direction(val azimuthDeg: Double, val elevationDeg: Double?, val uncertaintyDeg: Double, val from3d: Boolean)

/**
 * Combines the 2D and 3D estimates. They come from the same packets, so they are not independent and averaging
 * them would overstate the accuracy: the azimuth comes from whichever is more certain, the elevation from 3D.
 */
fun fuseDirection(b2: Bearing?, b3: Bearing3D?, distanceM: Double? = null): Direction? {
    val use3d = b3 != null && (b2 == null || b3.azimuthUncDeg < b2.uncertaintyDeg)
    val az = when {
        use3d -> b3!!.azimuthDeg
        b2 != null -> b2.bearingDeg
        else -> return null
    }
    val unc = if (use3d) b3!!.azimuthUncDeg else b2!!.uncertaintyDeg
    if (unc > 60) return null
    val el = b3?.let { constrainElevation(it, distanceM) }?.takeIf { it.second < 25 }?.first
    return Direction(az, el, unc, use3d)
}

/** Phone height above the floor when held in front of you, and up to the ceiling, in metres. */
private const val FLOOR_BELOW_M = 1.2
private const val CEILING_ABOVE_M = 1.4

/** Distance estimates from signal strength are rough; the room limits allow for them being this much too large. */
private const val DISTANCE_SLACK = 1.3

/**
 * Up and down are known from gravity, so the floor and the ceiling are known directions. A source in the same room
 * can't be further below you than the floor allows at its distance (and not above the ceiling): at 3 m it is at most
 * about 30° below. That bounds the elevation, which the signal alone pins down only loosely. Applied only up to 5 m,
 * where the source is almost certainly in the same room; further away it may well be on another floor.
 */
fun roomLimits(distanceM: Double?): ClosedFloatingPointRange<Double>? {
    val d = distanceM?.takeIf { it in 0.1..5.0 } ?: return null
    val below = Math.toDegrees(asin((FLOOR_BELOW_M * DISTANCE_SLACK / d).coerceAtMost(1.0)))
    val above = Math.toDegrees(asin((CEILING_ABOVE_M * DISTANCE_SLACK / d).coerceAtMost(1.0)))
    return -below..above
}

/** The 3D elevation and its uncertainty, kept within [roomLimits]. */
fun constrainElevation(b: Bearing3D, distanceM: Double?): Pair<Double, Double> {
    val lim = roomLimits(distanceM) ?: return b.elevationDeg to b.elevationUncDeg
    val el = b.elevationDeg.coerceIn(lim)
    // The estimate can't be off by more than the allowed range.
    val unc = minOf(b.elevationUncDeg, (lim.endInclusive - lim.start) / 2)
    return el to unc
}

/** Angle within which the phone counts as pointing at the source: at least ±15°, wider when the estimate is uncertain. */
fun aimTolerance(d: Direction): Double = d.uncertaintyDeg.coerceIn(15.0, 30.0)

/**
 * Signal strength mapped to 0..1 for sound, vibration and the proximity label.
 * Cellular levels (RSRP) are about 30 dB lower than Bluetooth/Wi-Fi at a comparable "closeness".
 */
fun signalLevel(dbm: Double, kind: SourceKind?): Double {
    val v = if (kind == SourceKind.CELL) dbm + 30 else dbm
    return ((v + 100) / 65).coerceIn(0.0, 1.0)
}

/** Right at the source: very strong signal, or under half a metre by RTT / path loss estimate. */
fun isHere(st: LocatorState): Boolean {
    val sm = st.smoothed ?: return false
    val kind = st.target?.kind
    return signalLevel(sm, kind) >= 0.9 || (kind != SourceKind.CELL && (st.distanceM ?: 99.0) < 0.5)
}

/** What the locate screen can do with the locator. */
interface LocatorControls {
    fun setTarget(t: LocatorTarget?)
    fun setSweeping(on: Boolean)
    fun resetSweep()
    fun setSound(on: Boolean)
    fun setVibration(on: Boolean)
    fun setGeoRecording(on: Boolean)
    fun resetGeo()
    /** 3D measuring: aim the leading edge of the phone up, down and around. */
    fun setScan3d(on: Boolean) {}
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
    private val finder3d = Finder3D()
    private val holds = HoldStats()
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

    /**
     * Continuous vibration whose strength follows a sine wave: it swells and fades once per period.
     * The closer the source ([f] → 1), the shorter the period and the stronger the peak.
     */
    private fun sineWave(f: Double) {
        val periodMs = (1400 - 1150 * f).toLong()
        val steps = 16
        val peak = 0.3 + 0.7 * f
        val timings = LongArray(steps) { periodMs / steps }
        val amps = IntArray(steps) { i ->
            val x = 0.5 - 0.5 * cos(2 * PI * i / steps) // 0 → 1 → 0
            if (x < 0.04) 0 else amp(peak * x)
        }
        vibrate(VibrationEffect.createWaveform(timings, amps, 0))
    }

    private val canWave: Boolean get() = vibrator?.hasAmplitudeControl() == true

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
        if (_state.value.target?.kind == SourceKind.WIFI) {
            wifi.setFast(wifiWasFast)
            wifi.stopTracking()
        }
        setGeoRecording(false)
        soundJob?.cancel()
        soundJob = null
        kalman.reset()
        finder.reset()
        finder3d.reset()
        holds.reset()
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
            wifi.startTracking(t.key.removePrefix("wifi:"))
        }
        compass.acquire()
        compassHeld = true
        sampleJob = scope.launch { src.samples.filter { it.key == t.key }.collect { onSample(it) } }
        headingJob = scope.launch { compass.pose.collect { p -> _state.update { it.copy(heading = p?.screenDeg, pose = p) } } }
        restartFeedback()
    }

    override fun setSweeping(on: Boolean) {
        if (on) finder.reset()
        _state.update { it.copy(sweeping = on, bins = if (on) finder.binMeans() else it.bins, bearing = if (on) null else it.bearing) }
    }

    override fun resetSweep() {
        finder.reset()
        finder3d.reset()
        holds.reset()
        _state.update { it.copy(bins = finder.binMeans(), bearing = null, sphere = finder3d.means(), bearing3d = null, holdAdvice = null, direction = null) }
    }

    override fun setScan3d(on: Boolean) {
        if (on) finder3d.reset()
        _state.update { it.copy(scan3d = on, sphere = finder3d.means(), bearing3d = if (on) null else it.bearing3d) }
    }

    override fun setSound(on: Boolean) {
        _state.update { it.copy(sound = on) }
        restartFeedback()
    }

    override fun setVibration(on: Boolean) {
        _state.update { it.copy(vibration = on) }
        restartFeedback()
    }

    /** The phone points at the measured direction of the source (±15°). */
    private fun aligned(st: LocatorState): Boolean {
        val d = st.direction ?: return false
        val h = st.heading ?: return false
        return abs(RadioMath.norm180(d.azimuthDeg - h)) < aimTolerance(d)
    }

    /** One precision tap: a light tick, a firm click while facing the source, a heavy click right at it. */
    private fun precisionTap(aligned: Boolean, here: Boolean) {
        val strong = Settings.current.vibrationStrength != VibrationStrength.LOW
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val effect = when {
                here -> VibrationEffect.EFFECT_HEAVY_CLICK
                aligned -> if (strong) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
                else -> if (strong) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK
            }
            vibrate(VibrationEffect.createPredefined(effect))
        } else {
            vibrate(VibrationEffect.createOneShot(if (aligned || here) 30 else 12, amp(if (aligned || here) 1.0 else 0.6)))
        }
    }

    /** Arrived: a rising double confirmation. */
    private fun successPattern() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && vibrator?.areAllPrimitivesSupported(
                VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_THUD,
            ) == true
        ) {
            vibrate(
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.6f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.8f, 90)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1f, 110)
                    .compose(),
            )
        } else {
            vibrate(VibrationEffect.createWaveform(longArrayOf(0, 25, 90, 25, 110, 70), intArrayOf(0, amp(0.6), 0, amp(0.8), 0, amp(1.0)), -1))
        }
    }

    /** Feedback loop for sound and/or vibration: the stronger the signal, the faster the taps or waves. */
    private fun restartFeedback() {
        soundJob?.cancel()
        soundJob = null
        val st0 = _state.value
        vibrator?.cancel()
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
            var waveF = -1.0
            var arrived = false
            while (isActive) {
                val st = _state.value
                val sm = st.smoothed
                val now = System.currentTimeMillis()
                val fresh = now - st.lastSampleMs < 4_000
                if (!fresh || sm == null) {
                    if (waveF >= 0) {
                        vibrator?.cancel()
                        waveF = -1.0
                    }
                    delay(400)
                    continue
                }
                val s = Settings.current
                val f = signalLevel(sm, st.target?.kind)
                val isAligned = aligned(st)
                val here = isHere(st)
                val style = s.vibrationStyle.let { if (it == VibrationStyle.WAVE && !canWave) VibrationStyle.PRECISION else it }

                if (here && !arrived) {
                    arrived = true
                    if (st.vibration) successPattern()
                    waveF = -1.0
                    delay(700)
                    continue
                }
                if (!here && f < 0.8) arrived = false

                val peak = st.peak
                if (st.vibration && s.vibratePeak && peak != null && lastPeak != null && peak > lastPeak + 0.5 &&
                    now - lastPeakPulse > 1_500 && style != VibrationStyle.PRECISION
                ) {
                    peakPulse()
                    lastPeakPulse = now
                    lastPeak = peak
                    waveF = -1.0
                    delay(250)
                    continue
                }
                if (peak != null && (lastPeak == null || peak > lastPeak)) lastPeak = peak

                if (style == VibrationStyle.PRECISION) {
                    if (st.vibration) precisionTap(isAligned && s.vibrateAim, here)
                    if (st.sound) click(f, sound = true, vibration = false)
                    delay((1100 - 1000 * f).toLong().coerceAtLeast(90))
                    continue
                }

                if (st.vibration && s.vibrateAim && isAligned && !st.sweeping && now - lastAim > 1_200) {
                    aimTicks()
                    lastAim = now
                    waveF = -1.0
                    delay(250)
                    continue
                }
                val wave = st.vibration && style == VibrationStyle.WAVE
                if (wave && (waveF < 0 || abs(f - waveF) > 0.04)) {
                    sineWave(f)
                    waveF = f
                }
                val pulses = st.vibration && !wave
                if (st.sound || pulses) {
                    click(f, st.sound, pulses)
                    delay((1200 - 1110 * f).toLong())
                } else {
                    delay(300)
                }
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
        // Direction finding runs all the time; a guided turn ("sweeping") only starts it from scratch.
        // It uses the facing direction, which is right however the phone is held. Samples are corrected by the
        // measured gain of the current hold, so switching between portrait and landscape doesn't distort it.
        val pose = st.pose
        var holdAdvice = st.holdAdvice
        var sphere = st.sphere
        var bearing3d = st.bearing3d
        if (pose != null) {
            holds.add(pose.hold, pose.facingDeg.toDouble(), s.rssi.toDouble(), s.timeMs)
            holdAdvice = holds.advice(pose.hold)
            val correction = holdAdvice?.offsets?.get(pose.hold) ?: 0.0
            finder.add(pose.facingDeg.toDouble(), s.rssi - correction, s.timeMs)
            if (st.scan3d) {
                finder3d.add(pose.aimAzDeg.toDouble(), pose.aimElDeg.toDouble(), s.rssi - correction, s.timeMs)
                sphere = finder3d.means()
                bearing3d = finder3d.estimate()
            }
        }
        val bins = finder.binMeans()
        val bearing = finder.estimate()
        val sweepDone = st.sweeping && finder.coverageDeg >= 340
        val dist = when (t.kind) {
            SourceKind.BLE -> RadioMath.bleDistance(sm, t.measuredPower ?: Settings.current.bleRefPower)
            SourceKind.WIFI -> wifi.trackedRtt.value
                ?.takeIf { it.first.equals(t.key.removePrefix("wifi:"), ignoreCase = true) && System.currentTimeMillis() - it.third < 5_000 }
                ?.second
                ?: t.freqMhz?.let { RadioMath.wifiDistance(sm, it) }
            // Only the timing advance gives a usable distance for a cell; a path loss guess would be off by kilometres.
            SourceKind.CELL -> cell.cells.value.firstOrNull { it.key == t.key }?.distanceM
        }
        val direction = fuseDirection(bearing, bearing3d, if (t.kind == SourceKind.CELL) null else dist)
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
                bins = bins,
                bearing = bearing,
                sweeping = it.sweeping && !sweepDone,
                sphere = sphere,
                bearing3d = bearing3d,
                holdAdvice = holdAdvice,
                direction = direction,
                geoSamples = geoCount,
            )
        }
    }
}
