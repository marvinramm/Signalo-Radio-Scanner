package app.signalo.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import app.signalo.model.BleDevice
import app.signalo.parser.BleAdvertisement
import app.signalo.parser.BleAdvertisementParser
import app.signalo.parser.BleNames
import app.signalo.parser.Classification
import app.signalo.parser.DeviceClassifier
import app.signalo.settings.BleScanMode
import app.signalo.settings.Settings
import app.signalo.util.RadioMath
import app.signalo.util.RssiKalman
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** Bluetooth Low Energy scan (all advertisements, no filter) plus optional Bluetooth Classic discovery. */
@SuppressLint("MissingPermission")
class BleScanner(context: Context, private val scope: CoroutineScope) : RefCountedScanner() {

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? = appContext.getSystemService(BluetoothManager::class.java)?.adapter
    private val entries = ConcurrentHashMap<String, Entry>()

    private val _devices = MutableStateFlow<List<BleDevice>>(emptyList())
    val devices: StateFlow<List<BleDevice>> = _devices

    private val _classic = MutableStateFlow(false)
    val classicEnabled: StateFlow<Boolean> = _classic

    private var loopJob: Job? = null
    private var publishJob: Job? = null
    private var leScanning = false
    private var receiverRegistered = false

    val isBluetoothEnabled: Boolean get() = try { adapter?.isEnabled == true } catch (_: SecurityException) { false }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = handleLe(result)
        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { handleLe(it) }
        override fun onScanFailed(errorCode: Int) {
            leScanning = false
            _problem.value = ScanProblem.SCAN_FAILED
            setRunning(false)
        }
    }

    private val classicReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val dev = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    if (rssi == Short.MIN_VALUE.toInt()) return
                    val cls = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
                    val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME) ?: safeName(dev)
                    handleClassic(dev.address, rssi, name, cls)
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED ->
                    if (_classic.value && loopJob?.isActive == true) startDiscovery()
            }
        }
    }

    override fun onStart() {
        if (adapter == null) {
            _problem.value = ScanProblem.NO_HARDWARE
            return
        }
        // Android stops unfiltered scans after 30 minutes, so the scan is restarted every 20 minutes.
        loopJob = scope.launch {
            while (isActive) {
                val ok = startLe()
                val mode = Settings.current.bleScanMode
                // Restart early when the scan mode setting changes.
                withTimeoutOrNull(if (ok) 20 * 60_000L else 4_000L) {
                    Settings.state.first { it.bleScanMode != mode }
                }
                stopLe()
            }
        }
        publishJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                publish()
                delay(500)
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(appContext, classicReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true
        if (_classic.value) startDiscovery()
    }

    override fun onStop() {
        loopJob?.cancel()
        publishJob?.cancel()
        loopJob = null
        stopLe()
        cancelDiscovery()
        if (receiverRegistered) {
            try { appContext.unregisterReceiver(classicReceiver) } catch (_: IllegalArgumentException) {}
            receiverRegistered = false
        }
    }

    fun setClassic(enabled: Boolean) {
        _classic.value = enabled
        if (loopJob?.isActive == true) {
            if (enabled) startDiscovery() else cancelDiscovery()
        }
    }

    fun clear() {
        entries.clear()
        _devices.value = emptyList()
    }

    private fun startLe(): Boolean {
        val a = adapter ?: return false
        if (!isBluetoothEnabled) {
            _problem.value = ScanProblem.BLUETOOTH_OFF
            setRunning(false)
            return false
        }
        val scanner = a.bluetoothLeScanner ?: return false
        val extended = try { a.isLeExtendedAdvertisingSupported } catch (_: Exception) { false }
        val settings = ScanSettings.Builder()
            .setScanMode(
                when (Settings.current.bleScanMode) {
                    BleScanMode.LOW_LATENCY -> ScanSettings.SCAN_MODE_LOW_LATENCY
                    BleScanMode.BALANCED -> ScanSettings.SCAN_MODE_BALANCED
                    BleScanMode.LOW_POWER -> ScanSettings.SCAN_MODE_LOW_POWER
                },
            )
            .setReportDelay(0)
            .apply {
                if (extended) {
                    setLegacy(false)
                    setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
                }
            }
            .build()
        return try {
            scanner.startScan(null, settings, callback)
            leScanning = true
            _problem.value = null
            setRunning(true)
            true
        } catch (_: SecurityException) {
            _problem.value = ScanProblem.PERMISSION
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    private fun stopLe() {
        if (!leScanning) return
        try { adapter?.bluetoothLeScanner?.stopScan(callback) } catch (_: Exception) {}
        leScanning = false
    }

    private fun startDiscovery() {
        try {
            adapter?.let { if (it.isEnabled && !it.isDiscovering) it.startDiscovery() }
        } catch (_: SecurityException) {
        }
    }

    private fun cancelDiscovery() {
        try { adapter?.cancelDiscovery() } catch (_: SecurityException) {}
    }

    private fun safeName(d: BluetoothDevice): String? = try { d.name } catch (_: SecurityException) { null }

    private fun handleLe(r: ScanResult) {
        val now = System.currentTimeMillis()
        val addr = r.device.address
        val rec = r.scanRecord
        val e = entries.getOrPut(addr) { Entry(addr, now) }
        synchronized(e) {
            e.onSample(r.rssi, now)
            e.le = true
            val bytes = rec?.bytes
            if (bytes != null && (e.raw == null || !bytes.contentEquals(e.raw))) {
                e.raw = bytes
                e.adv = BleAdvertisementParser.parse(bytes)
                e.dirty = true
            }
            val newName = rec?.deviceName ?: e.adv?.localName ?: e.name ?: safeName(r.device)
            if (newName != e.name) {
                e.name = newName
                e.dirty = true
            }
            if (r.txPower != ScanResult.TX_POWER_NOT_PRESENT) e.txPower = r.txPower
            else e.adv?.txPowerLevel?.let { e.txPower = it }
            e.connectable = r.isConnectable
            if (e.dirty) {
                e.classification = DeviceClassifier.classify(e.adv, e.name)
                e.dirty = false
            }
        }
        _samples.tryEmit(Sample("ble:$addr", r.rssi, now))
    }

    private fun handleClassic(addr: String, rssi: Int, name: String?, cls: BluetoothClass?) {
        val now = System.currentTimeMillis()
        val e = entries.getOrPut(addr) { Entry(addr, now) }
        synchronized(e) {
            e.onSample(rssi, now)
            e.classic = true
            if (name != null) e.name = name
            cls?.let { e.classicClass = BleNames.classicMajor(it.majorDeviceClass) + " (0x%04X)".format(it.deviceClass) }
            if (e.adv == null) e.classification = Classification(e.classicClass?.substringBefore(" (") ?: "Bluetooth Classic")
        }
        _samples.tryEmit(Sample("ble:$addr", rssi, now))
    }

    private fun publish() {
        val now = System.currentTimeMillis()
        val s = Settings.current
        entries.entries.removeIf { now - it.value.lastSeen > s.bleForgetMin * 60_000L }
        _devices.value = entries.values
            .map { e -> synchronized(e) { e.snapshot() } }
            .filter { it.smoothedRssi >= s.bleMinRssi }
            .sortedByDescending { if (now - it.lastSeen > 30_000) -200.0 + it.smoothedRssi / 1000 else it.smoothedRssi }
    }

    private class Entry(val address: String, val firstSeen: Long) {
        var lastSeen = firstSeen
        var count = 0
        var rssi = 0
        val kalman = RssiKalman()
        val history = ArrayDeque<Int>()
        var raw: ByteArray? = null
        var adv: BleAdvertisement? = null
        var classification: Classification = Classification.UNKNOWN
        var dirty = true
        var name: String? = null
        var txPower: Int? = null
        var connectable: Boolean? = null
        var le = false
        var classic = false
        var classicClass: String? = null
        var intervalMs: Double? = null

        fun onSample(r: Int, now: Long) {
            if (count > 0) {
                val dt = (now - lastSeen).toDouble()
                if (dt in 1.0..10_000.0) intervalMs = intervalMs?.let { it * 0.9 + dt * 0.1 } ?: dt
            }
            count++
            rssi = r
            lastSeen = now
            kalman.update(r.toDouble())
            history.addLast(r)
            while (history.size > 80) history.removeFirst()
        }

        fun snapshot(): BleDevice {
            val sm = kalman.value.takeUnless { it.isNaN() } ?: rssi.toDouble()
            val mp = classification.measuredPower ?: txPower?.let { it - 41 } ?: -59
            return BleDevice(
                address, name, rssi, sm, txPower, connectable, le, classic, classicClass, adv, raw,
                classification, firstSeen, lastSeen, count, intervalMs, history.toList(),
                RadioMath.bleDistance(sm, mp),
            )
        }
    }
}
