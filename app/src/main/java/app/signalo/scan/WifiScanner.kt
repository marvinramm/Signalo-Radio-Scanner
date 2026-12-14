package app.signalo.scan

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.net.wifi.rtt.RangingRequest
import android.net.wifi.rtt.RangingResult
import android.net.wifi.rtt.RangingResultCallback
import android.net.wifi.rtt.WifiRttManager
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import app.signalo.model.RttMeasurement
import app.signalo.model.WifiConnection
import app.signalo.model.WifiNetwork
import app.signalo.parser.RawIe
import app.signalo.parser.WifiIeInfo
import app.signalo.parser.WifiIeParser
import app.signalo.parser.WifiSecurity
import app.signalo.settings.Settings
import app.signalo.util.RadioMath
import app.signalo.util.RssiKalman
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Wi-Fi scan with decoded information elements. Android allows apps 4 scans per 2 minutes in the foreground,
 * so the normal interval is 30 s; "fast" mode (every 4 s) needs scan throttling turned off in the developer options.
 */
@SuppressLint("MissingPermission")
class WifiScanner(context: Context, private val scope: CoroutineScope) : RefCountedScanner() {

    private val appContext = context.applicationContext
    private val wifi: WifiManager? = appContext.getSystemService(WifiManager::class.java)
    private val entries = ConcurrentHashMap<String, Entry>()

    private val _networks = MutableStateFlow<List<WifiNetwork>>(emptyList())
    val networks: StateFlow<List<WifiNetwork>> = _networks

    private val _connection = MutableStateFlow<WifiConnection?>(null)
    val connection: StateFlow<WifiConnection?> = _connection

    private val _fast = MutableStateFlow(false)
    val fastMode: StateFlow<Boolean> = _fast

    private val _throttled = MutableStateFlow(false)
    val throttled: StateFlow<Boolean> = _throttled

    private val _lastScan = MutableStateFlow(0L)
    val lastScan: StateFlow<Long> = _lastScan

    /** Live distance from RTT ranging of the tracked access point: bssid, metres, time. */
    private val _trackedRtt = MutableStateFlow<Triple<String, Double, Long>?>(null)
    val trackedRtt: StateFlow<Triple<String, Double, Long>?> = _trackedRtt
    private var trackJob: Job? = null

    /**
     * Android's scan throttling (4 scans per 2 minutes in the foreground) is on. null = unknown (before Android 11).
     * It can only be turned off in the developer options.
     */
    val scanThrottleEnabled: Boolean?
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try { wifi?.isScanThrottleEnabled } catch (_: Exception) { null }
        } else {
            null
        }

    private val trigger = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null
    private var registered = false

    val rttSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_RTT)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            scope.launch(Dispatchers.Default) { process() }
        }
    }

    override fun onStart() {
        val w = wifi ?: run {
            _problem.value = ScanProblem.NO_HARDWARE
            return
        }
        ContextCompat.registerReceiver(
            appContext, receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), ContextCompat.RECEIVER_EXPORTED,
        )
        registered = true
        setRunning(true)
        job = scope.launch {
            // Android allows 4 own scans per 2 minutes while throttling is on. Spacing them 30 s apart keeps the
            // data at most 30 s old instead of using all 4 at once and then waiting almost 2 minutes.
            // In between, the cached results are read every few seconds: they also pick up scans that the
            // system or other apps triggered, which don't count against our budget.
            var lastScan = 0L
            var manual = false
            while (isActive) {
                @Suppress("DEPRECATION")
                val available = w.isWifiEnabled || w.isScanAlwaysAvailable
                _problem.value = if (available) null else ScanProblem.WIFI_OFF
                val now = SystemClock.elapsedRealtime()
                val throttle = scanThrottleEnabled ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                val minGap = when {
                    manual -> 0L
                    !throttle -> if (_fast.value) 3_000L else 30_000L
                    else -> 30_000L
                }
                if (lastScan == 0L || now - lastScan >= minGap) {
                    val ok = try {
                        @Suppress("DEPRECATION")
                        w.startScan()
                    } catch (_: SecurityException) {
                        _problem.value = ScanProblem.PERMISSION
                        false
                    }
                    if (ok) lastScan = now
                    _throttled.value = !ok
                }
                withContext(Dispatchers.Default) { process() }
                manual = withTimeoutOrNull(if (_fast.value) 3_000L else 10_000L) { trigger.receive() } != null
            }
        }
    }

    override fun onStop() {
        job?.cancel()
        job = null
        if (registered) {
            try { appContext.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) {}
            registered = false
        }
    }

    fun setFast(fast: Boolean) {
        _fast.value = fast
        trigger.trySend(Unit)
    }

    fun scanNow() {
        trigger.trySend(Unit)
    }

    /**
     * Fast measurements of one access point that are not limited by scan throttling:
     *  - the connected network's RSSI, read every second;
     *  - Wi-Fi RTT (802.11mc) ranging, about twice per second, which also gives a real distance.
     * Normal scans keep running in parallel.
     */
    fun startTracking(bssid: String) {
        stopTracking()
        val w = wifi ?: return
        trackJob = scope.launch {
            var rttFailures = 0
            while (isActive) {
                val conn = readConnection(w)
                if (conn?.bssid.equals(bssid, ignoreCase = true) && conn!!.rssi > -127) {
                    val now = System.currentTimeMillis()
                    entries[bssid]?.let { e -> synchronized(e) { e.onSample(conn.rssi, now) } }
                    _samples.tryEmit(Sample("wifi:$bssid", conn.rssi, now))
                }
                val sr = entries[bssid]?.result
                val rttOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && rttSupported && sr != null &&
                    sr.is80211mcResponder && rttFailures < 10
                if (rttOk) {
                    try {
                        val m = rangeOnce(sr!!)
                        val now = System.currentTimeMillis()
                        rttFailures = 0
                        _trackedRtt.value = Triple(bssid, m.distanceM, now)
                        _samples.tryEmit(Sample("wifi:$bssid", m.rssi, now))
                    } catch (_: Exception) {
                        rttFailures++
                    }
                    delay(450)
                } else {
                    delay(1000)
                }
            }
        }
    }

    fun stopTracking() {
        trackJob?.cancel()
        trackJob = null
        _trackedRtt.value = null
    }

    private fun process() {
        val w = wifi ?: return
        val results: List<ScanResult> = try {
            w.scanResults ?: emptyList()
        } catch (_: SecurityException) {
            _problem.value = ScanProblem.PERMISSION
            return
        }
        val now = System.currentTimeMillis()
        val bootMicros = SystemClock.elapsedRealtimeNanos() / 1000
        val conn = readConnection(w)
        _connection.value = conn
        for (sr in results) {
            val bssid = sr.BSSID ?: continue
            val e = entries.getOrPut(bssid) { Entry(bssid, now) }
            synchronized(e) {
                if (sr.timestamp != e.lastTimestamp) {
                    val seenAt = now - ((bootMicros - sr.timestamp) / 1000).coerceAtLeast(0)
                    e.lastTimestamp = sr.timestamp
                    e.onSample(sr.level, seenAt)
                    _samples.tryEmit(Sample("wifi:$bssid", sr.level, seenAt))
                }
                if (e.result == null || e.result?.capabilities != sr.capabilities || e.ie == null) {
                    e.ie = parseIes(sr)
                }
                e.result = sr
            }
        }
        val s = Settings.current
        entries.entries.removeIf { now - it.value.lastSeen > s.wifiForgetMin * 60_000L }
        _lastScan.value = now
        _networks.value = entries.values
            .mapNotNull { synchronized(it) { it.snapshot(conn?.bssid) } }
            .filter { it.connected || it.smoothed >= s.wifiMinRssi }
            .sortedByDescending { it.smoothed }
    }

    private fun parseIes(sr: ScanResult): WifiIeInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            WifiIeParser.parse(sr.informationElements.map { ie ->
                val bb = ie.bytes.duplicate()
                val arr = ByteArray(bb.remaining())
                bb.get(arr)
                RawIe(ie.id, ie.idExt, arr)
            })
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun readConnection(w: WifiManager): WifiConnection? {
        val info = try { w.connectionInfo } catch (_: SecurityException) { null } ?: return null
        if (info.networkId == -1 && (info.bssid == null || info.bssid == "02:00:00:00:00:00")) return null
        val ip = info.ipAddress.takeIf { it != 0 }?.let {
            "${it and 0xFF}.${(it shr 8) and 0xFF}.${(it shr 16) and 0xFF}.${(it shr 24) and 0xFF}"
        }
        return WifiConnection(
            ssid = info.ssid?.trim('"')?.takeIf { it != "<unknown ssid>" },
            bssid = info.bssid?.lowercase()?.takeIf { it != "02:00:00:00:00:00" },
            rssi = info.rssi,
            linkMbps = info.linkSpeed,
            txMbps = if (Build.VERSION.SDK_INT >= 29) info.txLinkSpeedMbps.takeIf { it > 0 } else null,
            rxMbps = if (Build.VERSION.SDK_INT >= 29) info.rxLinkSpeedMbps.takeIf { it > 0 } else null,
            frequency = info.frequency,
            ip = ip,
            standard = if (Build.VERSION.SDK_INT >= 30) standardName(info.wifiStandard) else null,
        )
    }

    /** Wi-Fi RTT (802.11mc fine timing measurement): distance to the access point with ~1–2 m accuracy. */
    suspend fun measureRtt(bssid: String, rounds: Int = 5): Result<RttMeasurement> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !rttSupported) {
            return Result.failure(UnsupportedOperationException("RTT"))
        }
        val sr = entries[bssid]?.result ?: return Result.failure(IllegalStateException("AP"))
        val ok = mutableListOf<RttMeasurement>()
        var lastError: Throwable? = null
        repeat(rounds) {
            try {
                ok += rangeOnce(sr)
            } catch (e: Exception) {
                lastError = e
            }
            delay(150)
        }
        if (ok.isEmpty()) return Result.failure(lastError ?: IllegalStateException("RTT"))
        return Result.success(
            RttMeasurement(
                distanceM = ok.map { it.distanceM }.average(),
                stdDevM = ok.map { it.stdDevM }.average(),
                rssi = ok.last().rssi,
                attempted = ok.sumOf { it.attempted },
                successful = ok.sumOf { it.successful },
            ),
        )
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private suspend fun rangeOnce(sr: ScanResult): RttMeasurement = suspendCancellableCoroutine { cont ->
        val mgr = appContext.getSystemService(WifiRttManager::class.java)
        if (mgr == null || !mgr.isAvailable) {
            cont.resumeWithException(IllegalStateException("RTT unavailable"))
            return@suspendCancellableCoroutine
        }
        val req = RangingRequest.Builder().addAccessPoint(sr).build()
        try {
            mgr.startRanging(req, ContextCompat.getMainExecutor(appContext), object : RangingResultCallback() {
                override fun onRangingFailure(code: Int) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("RTT error $code"))
                }

                override fun onRangingResults(results: MutableList<RangingResult>) {
                    val r = results.firstOrNull()
                    if (!cont.isActive) return
                    if (r == null || r.status != RangingResult.STATUS_SUCCESS) {
                        cont.resumeWithException(IllegalStateException("RTT status ${r?.status}"))
                    } else {
                        cont.resume(
                            RttMeasurement(
                                r.distanceMm / 1000.0, r.distanceStdDevMm / 1000.0, r.rssi,
                                r.numAttemptedMeasurements, r.numSuccessfulMeasurements,
                            ),
                        )
                    }
                }
            })
        } catch (e: SecurityException) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    }

    private class Entry(val bssid: String, val firstSeen: Long) {
        var lastSeen = firstSeen
        var lastTimestamp = -1L
        var count = 0
        val kalman = RssiKalman(q = 0.5, r = 4.0)
        val history = ArrayDeque<Int>()
        var result: ScanResult? = null
        var ie: WifiIeInfo? = null

        fun onSample(level: Int, at: Long) {
            count++
            lastSeen = maxOf(lastSeen, at)
            kalman.update(level.toDouble())
            history.addLast(level)
            while (history.size > 60) history.removeFirst()
        }

        @Suppress("DEPRECATION")
        fun snapshot(connectedBssid: String?): WifiNetwork? {
            val sr = result ?: return null
            val freq = sr.frequency
            val ieInfo = ie
            val standard = if (Build.VERSION.SDK_INT >= 30) standardName(sr.wifiStandard) else null
            return WifiNetwork(
                bssid = bssid,
                ssid = sr.SSID.orEmpty(),
                level = sr.level,
                smoothed = kalman.value.takeUnless { it.isNaN() } ?: sr.level.toDouble(),
                frequency = freq,
                channel = RadioMath.wifiChannel(freq),
                band = RadioMath.wifiBand(freq),
                channelWidthMhz = widthMhz(sr.channelWidth),
                centerFreq0 = sr.centerFreq0,
                centerFreq1 = sr.centerFreq1,
                capabilities = sr.capabilities.orEmpty(),
                security = WifiSecurity.parse(sr.capabilities.orEmpty()),
                standard = standard ?: ieInfo?.let { standardFromIe(it) },
                ie = ieInfo,
                rttCapable = sr.is80211mcResponder,
                passpoint = sr.isPasspointNetwork,
                operatorName = sr.operatorFriendlyName?.toString()?.ifBlank { null },
                venueName = sr.venueName?.toString()?.ifBlank { null },
                firstSeen = firstSeen,
                lastSeen = lastSeen,
                count = count,
                connected = connectedBssid != null && connectedBssid.equals(bssid, ignoreCase = true),
                history = history.toList(),
            )
        }
    }

    companion object {
        fun widthMhz(w: Int): Int = when (w) {
            ScanResult.CHANNEL_WIDTH_20MHZ -> 20
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ -> 160
            ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            5 -> 320
            else -> 20
        }

        fun standardName(s: Int): String? = when (s) {
            1 -> "802.11a/b/g"
            4 -> "Wi-Fi 4 (802.11n)"
            5 -> "Wi-Fi 5 (802.11ac)"
            6 -> "Wi-Fi 6 (802.11ax)"
            7 -> "WiGig (802.11ad)"
            8 -> "Wi-Fi 7 (802.11be)"
            else -> null
        }

        fun standardFromIe(ie: WifiIeInfo): String = when {
            ie.eht -> "Wi-Fi 7 (802.11be)"
            ie.he -> "Wi-Fi 6 (802.11ax)"
            ie.vht -> "Wi-Fi 5 (802.11ac)"
            ie.ht -> "Wi-Fi 4 (802.11n)"
            else -> "802.11a/b/g"
        }
    }
}
