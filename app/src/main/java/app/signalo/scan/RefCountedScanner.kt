package app.signalo.scan

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** One signal strength measurement of a source, identified by [key] (e.g. "ble:AA:BB:…"). */
class Sample(val key: String, val rssi: Int, val timeMs: Long)

/** Problems a scanner can report; the UI turns them into translated text. */
enum class ScanProblem { NO_HARDWARE, BLUETOOTH_OFF, WIFI_OFF, PERMISSION, SCAN_FAILED, LOCATION_OFF }

/**
 * A scanner runs while at least one user (a visible screen or the locator) holds it.
 */
abstract class RefCountedScanner {
    private var users = 0

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    protected val _problem = MutableStateFlow<ScanProblem?>(null)
    val problem: StateFlow<ScanProblem?> = _problem

    protected val _samples = MutableSharedFlow<Sample>(extraBufferCapacity = 512, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val samples: SharedFlow<Sample> = _samples

    @Synchronized
    fun acquire() {
        users++
        if (users == 1) {
            _problem.value = null
            try {
                onStart()
            } catch (_: SecurityException) {
                _problem.value = ScanProblem.PERMISSION
            }
        }
    }

    @Synchronized
    fun release() {
        if (users == 0) return
        users--
        if (users == 0) {
            try {
                onStop()
            } catch (_: Exception) {
            }
            _running.value = false
        }
    }

    protected fun setRunning(value: Boolean) {
        _running.value = value
    }

    protected abstract fun onStart()
    protected abstract fun onStop()
}
