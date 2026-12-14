package app.signalo.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Colour themes. The first one matches the logo. */
enum class Palette(val primary: Long, val secondary: Long, val tertiary: Long) {
    SIGNALO(0xFF6D28D9, 0xFF4F46E5, 0xFFC026D3),
    OCEAN(0xFF0369A1, 0xFF0F766E, 0xFF6366F1),
    FOREST(0xFF15803D, 0xFF4D7C0F, 0xFF0E7490),
    SUNSET(0xFFEA580C, 0xFFDC2626, 0xFFCA8A04),
    ROSE(0xFFDB2777, 0xFF9333EA, 0xFFF43F5E),
    GRAPHITE(0xFF475569, 0xFF334155, 0xFF0EA5E9),
}

enum class TextSize(val scale: Float) { SMALL(0.9f), NORMAL(1f), LARGE(1.12f), HUGE(1.25f) }

enum class BleScanMode { LOW_LATENCY, BALANCED, LOW_POWER }

/**
 * Vibration while locating. PRECISION: crisp taps that speed up as you get closer, a firmer tap while facing
 * the source and a confirmation when you arrive (modelled on precision finding on iPhone).
 * WAVE: a continuous sine-shaped swell. PULSES: Geiger counter clicks.
 */
enum class VibrationStyle { PRECISION, WAVE, PULSES }

/** Strength of the haptic feedback while locating. */
enum class VibrationStrength(val scale: Double) { LOW(0.45), MEDIUM(0.75), HIGH(1.0) }

/** How strongly RSSI values are smoothed: multiplies the Kalman filter's process noise. */
enum class Smoothing(val qScale: Double) { LOW(4.0), MEDIUM(1.0), HIGH(0.25) }

enum class StartTab { BLUETOOTH, WIFI, CELL, GNSS, LOCATE }

data class AppSettings(
    // Appearance
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val palette: Palette = Palette.SIGNALO,
    val pureBlack: Boolean = false,
    val cornerRadius: Int = 20,
    val textSize: TextSize = TextSize.NORMAL,
    val navLabels: Boolean = true,
    val startTab: StartTab = StartTab.BLUETOOTH,
    // Bluetooth
    val bleScanMode: BleScanMode = BleScanMode.LOW_LATENCY,
    val bleClassicOnStart: Boolean = false,
    val bleMinRssi: Int = -110,
    val bleForgetMin: Int = 5,
    val trackerWarning: Boolean = true,
    val bleRefPower: Int = -59,
    val blePathLoss: Double = 2.5,
    // Wi-Fi
    val wifiFastOnStart: Boolean = false,
    val wifiMinRssi: Int = -110,
    val wifiForgetMin: Int = 3,
    val wifiTxPower: Int = 20,
    val wifiPathLoss: Double = 3.0,
    // Cellular
    val cellRefreshSec: Int = 3,
    // Locate
    val smoothing: Smoothing = Smoothing.MEDIUM,
    val geigerVolume: Int = 80,
    val vibrate: Boolean = true,
    val vibrationStrength: VibrationStrength = VibrationStrength.MEDIUM,
    val vibrationStyle: VibrationStyle = VibrationStyle.PRECISION,
    val vibratePeak: Boolean = true,
    val vibrateAim: Boolean = true,
    val keepScreenOn: Boolean = true,
    // General
    val imperial: Boolean = false,
    val csvComma: Boolean = false,
)

/**
 * App-wide settings, stored in SharedPreferences. [state] drives the UI; non-UI code reads [current],
 * so a change takes effect immediately everywhere. Without [init] (unit tests) the defaults apply.
 */
object Settings {
    private val _state = MutableStateFlow(AppSettings())
    val state: StateFlow<AppSettings> = _state
    val current: AppSettings get() = _state.value

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs = p
        _state.value = load(p)
        flags = context.getSharedPreferences("flags", Context.MODE_PRIVATE)
        _onboardingDone.value = flags?.getBoolean("onboardingDone", false) ?: true
    }

    private var flags: SharedPreferences? = null

    /** The first-start introduction has been completed. Kept apart from the settings so a reset doesn't show it again. Tests: true. */
    private val _onboardingDone = MutableStateFlow(true)
    val onboardingDone: StateFlow<Boolean> = _onboardingDone

    fun setOnboardingDone(done: Boolean) {
        flags?.edit { putBoolean("onboardingDone", done) }
        _onboardingDone.value = done
    }

    fun update(change: (AppSettings) -> AppSettings) {
        val n = change(_state.value)
        _state.value = n
        prefs?.edit { save(this, n) }
    }

    fun reset() {
        prefs?.edit { clear() }
        _state.value = AppSettings()
    }

    private inline fun <reified E : Enum<E>> SharedPreferences.enum(key: String, def: E): E =
        getString(key, null)?.let { s -> enumValues<E>().firstOrNull { it.name == s } } ?: def

    private fun SharedPreferences.double(key: String, def: Double): Double =
        getString(key, null)?.toDoubleOrNull() ?: def

    private fun load(p: SharedPreferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = p.enum("themeMode", d.themeMode),
            dynamicColor = p.getBoolean("dynamicColor", d.dynamicColor),
            palette = p.enum("palette", d.palette),
            pureBlack = p.getBoolean("pureBlack", d.pureBlack),
            cornerRadius = p.getInt("cornerRadius", d.cornerRadius),
            textSize = p.enum("textSize", d.textSize),
            navLabels = p.getBoolean("navLabels", d.navLabels),
            startTab = p.enum("startTab", d.startTab),
            bleScanMode = p.enum("bleScanMode", d.bleScanMode),
            bleClassicOnStart = p.getBoolean("bleClassicOnStart", d.bleClassicOnStart),
            bleMinRssi = p.getInt("bleMinRssi", d.bleMinRssi),
            bleForgetMin = p.getInt("bleForgetMin", d.bleForgetMin),
            trackerWarning = p.getBoolean("trackerWarning", d.trackerWarning),
            bleRefPower = p.getInt("bleRefPower", d.bleRefPower),
            blePathLoss = p.double("blePathLoss", d.blePathLoss),
            wifiFastOnStart = p.getBoolean("wifiFastOnStart", d.wifiFastOnStart),
            wifiMinRssi = p.getInt("wifiMinRssi", d.wifiMinRssi),
            wifiForgetMin = p.getInt("wifiForgetMin", d.wifiForgetMin),
            wifiTxPower = p.getInt("wifiTxPower", d.wifiTxPower),
            wifiPathLoss = p.double("wifiPathLoss", d.wifiPathLoss),
            cellRefreshSec = p.getInt("cellRefreshSec", d.cellRefreshSec),
            smoothing = p.enum("smoothing", d.smoothing),
            geigerVolume = p.getInt("geigerVolume", d.geigerVolume),
            vibrate = p.getBoolean("vibrate", d.vibrate),
            vibrationStrength = p.enum("vibrationStrength", d.vibrationStrength),
            vibrationStyle = p.enum("vibrationStyle", d.vibrationStyle),
            vibratePeak = p.getBoolean("vibratePeak", d.vibratePeak),
            vibrateAim = p.getBoolean("vibrateAim", d.vibrateAim),
            keepScreenOn = p.getBoolean("keepScreenOn", d.keepScreenOn),
            imperial = p.getBoolean("imperial", d.imperial),
            csvComma = p.getBoolean("csvComma", d.csvComma),
        )
    }

    private fun save(e: SharedPreferences.Editor, s: AppSettings) {
        e.putString("themeMode", s.themeMode.name)
        e.putBoolean("dynamicColor", s.dynamicColor)
        e.putString("palette", s.palette.name)
        e.putBoolean("pureBlack", s.pureBlack)
        e.putInt("cornerRadius", s.cornerRadius)
        e.putString("textSize", s.textSize.name)
        e.putBoolean("navLabels", s.navLabels)
        e.putString("startTab", s.startTab.name)
        e.putString("bleScanMode", s.bleScanMode.name)
        e.putBoolean("bleClassicOnStart", s.bleClassicOnStart)
        e.putInt("bleMinRssi", s.bleMinRssi)
        e.putInt("bleForgetMin", s.bleForgetMin)
        e.putBoolean("trackerWarning", s.trackerWarning)
        e.putInt("bleRefPower", s.bleRefPower)
        e.putString("blePathLoss", s.blePathLoss.toString())
        e.putBoolean("wifiFastOnStart", s.wifiFastOnStart)
        e.putInt("wifiMinRssi", s.wifiMinRssi)
        e.putInt("wifiForgetMin", s.wifiForgetMin)
        e.putInt("wifiTxPower", s.wifiTxPower)
        e.putString("wifiPathLoss", s.wifiPathLoss.toString())
        e.putInt("cellRefreshSec", s.cellRefreshSec)
        e.putString("smoothing", s.smoothing.name)
        e.putInt("geigerVolume", s.geigerVolume)
        e.putBoolean("vibrate", s.vibrate)
        e.putString("vibrationStrength", s.vibrationStrength.name)
        e.putString("vibrationStyle", s.vibrationStyle.name)
        e.putBoolean("vibratePeak", s.vibratePeak)
        e.putBoolean("vibrateAim", s.vibrateAim)
        e.putBoolean("keepScreenOn", s.keepScreenOn)
        e.putBoolean("imperial", s.imperial)
        e.putBoolean("csvComma", s.csvComma)
    }
}
