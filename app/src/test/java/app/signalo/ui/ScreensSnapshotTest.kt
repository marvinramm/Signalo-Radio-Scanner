package app.signalo.ui

import app.signalo.locator.Direction
import app.signalo.locator.Pose
import app.signalo.locator.Hold
import app.signalo.locator.HoldStats
import app.signalo.locator.Finder3D
import app.signalo.ui.screens.Sphere3DCard
import app.signalo.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import app.signalo.ui.screens.HoldPhoneIllustration
import app.signalo.ui.screens.PrecisionCard
import app.signalo.ui.screens.OnboardingState
import app.signalo.ui.screens.OnboardingContent
import app.signalo.ui.screens.OnboardingActions
import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.signalo.locator.Bearing
import app.signalo.locator.GeoEstimate
import app.signalo.locator.LocatorControls
import app.signalo.locator.LocatorState
import app.signalo.locator.LocatorTarget
import app.signalo.locator.SourceKind
import app.signalo.model.BleDevice
import app.signalo.model.CellTower
import app.signalo.model.GnssFix
import app.signalo.model.RttMeasurement
import app.signalo.model.Satellite
import app.signalo.model.WifiConnection
import app.signalo.model.WifiNetwork
import app.signalo.parser.BleAdvertisementParser
import app.signalo.parser.DeviceClassifier
import app.signalo.parser.RawIe
import app.signalo.parser.WifiIeParser
import app.signalo.parser.WifiSecurity
import app.signalo.scan.OperatorInfo
import app.signalo.settings.AppSettings
import app.signalo.settings.Palette
import app.signalo.ui.screens.BleContent
import app.signalo.ui.screens.CellContent
import app.signalo.ui.screens.GnssContent
import app.signalo.ui.screens.LocatorView
import app.signalo.ui.screens.SettingsScreen
import app.signalo.ui.screens.WifiContent
import app.signalo.ui.theme.SignaloTheme
import app.signalo.util.RadioMath
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import kotlin.math.cos

/**
 * Renders every tab with sample data on the JVM, in English and German. Without `-Pscreenshots` it only checks
 * that each screen composes; with it, the PNGs are written to docs/screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreensSnapshotTest {

    @get:Rule val compose = createComposeRule()

    private var language by mutableStateOf("en")
    private var night by mutableStateOf(false)
    private var tab by mutableStateOf(Tab.BLE)
    private var settingsOpen by mutableStateOf(false)
    private var appSettings by mutableStateOf(AppSettings())
    private var onboarding by mutableStateOf(false)
    private var holdDemo by mutableStateOf(false)
    private var sphereDemo by mutableStateOf(false)

    /** Sample 3D data: a source east of you and about 30° up, landscape receives 6 dB better. */
    private val sphereData = Finder3D().apply {
        for (el in -60..75 step 15) for (az in 0 until 360 step 15) {
            if (el < -30 && az > 200) continue
            val c = cos(Math.toRadians(el.toDouble())) * cos(Math.toRadians(30.0)) * cos(Math.toRadians(az - 80.0)) +
                kotlin.math.sin(Math.toRadians(el.toDouble())) * kotlin.math.sin(Math.toRadians(30.0))
            add(az.toDouble(), el.toDouble(), -72 + 11 * c, 1_000L + (el + 90) * 40 + az)
        }
    }
    private val holdData = HoldStats().apply {
        for (az in 0 until 360 step 30) repeat(3) {
            add(Hold.FLAT_PORTRAIT, az.toDouble(), -70.0 + 8 * cos(Math.toRadians(az - 80.0)), 1_000L)
            add(Hold.FLAT_LANDSCAPE, az.toDouble(), -64.0 + 8 * cos(Math.toRadians(az - 80.0)), 1_000L)
        }
    }
    private var heading by mutableStateOf(32f)

    // Rendering takes real time, so "now" is read on every use to keep the sample data fresh.
    private val now: Long get() = System.currentTimeMillis()
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun hex(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun history(base: Int, n: Int = 40) = List(n) { base + ((it * 7) % 9) - 4 }

    private fun ble(address: String, name: String?, rssi: Int, advHex: String, count: Int, mp: Int = -59): BleDevice {
        val raw = hex(advHex)
        val adv = BleAdvertisementParser.parse(raw)
        val c = DeviceClassifier.classify(adv, name)
        return BleDevice(
            address, name, rssi, rssi.toDouble(), adv.txPowerLevel, true, isLe = true, isClassic = false, classicClass = null,
            adv = adv, raw = raw, classification = c, firstSeen = now - 300_000, lastSeen = now - 400, count = count,
            intervalMs = 1000.0 + count % 500, history = history(rssi), distanceM = RadioMath.bleDistance(rssi.toDouble(), c.measuredPower ?: mp),
        )
    }

    private val bleDevices: List<BleDevice> get() = run {
        listOf(
            ble("5A:1C:93:7E:02:B4", null, -58, "1EFF4C00 1219 10" + "3C".repeat(22) + "01 00", 412),
            ble("C8:2E:41:9D:77:10", null, -64, "1AFF4C00 0215 E2C56DB5DFFB48D2B060D0F5A71096E0 0001 0002 C5", 288),
            ble("E4:5F:01:A2:C3:88", null, -71, "05165AFD0102", 197),
            ble("D1:4B:66:20:9A:3F", null, -77, "0303EDFE", 133),
            ble("FA:10:27:8C:5E:61", null, -82, "0A16AAFE 10 EC 03 616263 00", 96),
            ble("70:B3:D5:12:34:56", "Smart Scale", -86, "020106 03030F18", 51),
        )
    }

    private val rsnSae = hex("0100 000FAC04 0100 000FAC04 0200 000FAC02 000FAC08 8000")

    private fun wps(manufacturer: String, model: String): ByteArray {
        fun tlv(t: Int, v: ByteArray) = byteArrayOf((t shr 8).toByte(), t.toByte(), 0, v.size.toByte()) + v
        return hex("0050F204") + tlv(0x104A, hex("10")) + tlv(0x1044, hex("02")) +
            tlv(0x1021, manufacturer.toByteArray()) + tlv(0x1023, model.toByteArray()) + tlv(0x1057, hex("01")) +
            tlv(0x1049, hex("00372A 0001 20"))
    }

    private fun wifi(
        bssid: String, ssid: String, level: Int, freq: Int, width: Int, caps: String, standard: String?, ies: List<RawIe>,
        rtt: Boolean = false, connected: Boolean = false,
    ) = WifiNetwork(
        bssid, ssid, level, level.toDouble(), freq, RadioMath.wifiChannel(freq), RadioMath.wifiBand(freq), width, freq, 0,
        caps, WifiSecurity.parse(caps), standard, WifiIeParser.parse(ies), rtt, false, null, null,
        now - 600_000, now - 2_000, 20, connected, history(level),
    )

    private val wifiNetworks: List<WifiNetwork> get() = run {
        val common = listOf(
            RawIe(1, 0, hex("82 84 8B 96 0C 12 18 24")),
            RawIe(7, 0, hex("444520")),
            RawIe(45, 0, hex("EF01 1B FFFF0000 000000000000000000000000")),
            RawIe(127, 0, hex("0400080000")),
            RawIe(255, 35, hex("00")),
        )
        listOf(
            wifi(
                "3C:A6:2F:5B:11:E0", "FRITZ!Box 7590 KQ", -48, 2437, 20, "[RSN-PSK+SAE-CCMP][ESS][WPS]", "Wi-Fi 6",
                common + listOf(RawIe(48, 0, rsnSae), RawIe(11, 0, hex("0700 52 0000")), RawIe(221, 0, wps("AVM", "FRITZ!Box 7590"))),
                rtt = true, connected = true,
            ),
            wifi(
                "B0:4E:26:A1:9C:02", "Vodafone-8C14", -63, 2412, 20, "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS][WPS]", "Wi-Fi 5",
                common + RawIe(221, 0, wps("Vodafone", "Station")),
            ),
            wifi("C2:4E:26:A1:9C:03", "Vodafone Homespot", -66, 2412, 20, "[ESS]", "Wi-Fi 5", common),
            wifi(
                "00:1A:1E:44:2C:91", "eduroam", -74, 2462, 20, "[WPA2-EAP/SHA1-CCMP][RSN-EAP/SHA1-CCMP][ESS]", "Wi-Fi 6",
                common + RawIe(11, 0, hex("1900 C8 0000")),
            ),
            wifi("DA:A1:19:7F:3B:20", "DIRECT-4F-HP OfficeJet", -79, 2437, 20, "[RSN-PSK-CCMP][ESS]", "Wi-Fi 4", common.take(2)),
            wifi("A2:30:7E:C1:88:D4", "", -85, 2462, 20, "[RSN-PSK-CCMP][ESS]", "Wi-Fi 6", common),
        )
    }

    private val connection get() = WifiConnection("FRITZ!Box 7590 KQ", "3C:A6:2F:5B:11:E0", -48, 573, 573, 864, 2437, "192.168.178.34", "Wi-Fi 6")

    private val cells = listOf(
        CellTower(
            "lte1", "LTE", true, "LTE B3 · 1815 MHz", "Telekom.de", -89, 3, 312.5,
            listOf(
                "Cell ID (ECI)" to "26372611", "eNodeB / sector" to "103018 / 3", "PCI" to "247", "TAC" to "40212",
                "EARFCN" to "1300", "Band / downlink" to "B3 / 1815.0 MHz", "Bandwidth" to "20 MHz", "MCC / MNC" to "262 / 01",
                "RSRP" to "-89 dBm", "RSRQ" to "-9 dB", "RS-SNR" to "14 dB", "Timing advance" to "4 (≈ 313 m)",
            ),
            history(-89),
        ),
        CellTower(
            "nr1", "NR", true, "5G NR (NSA)", null, -94, 3, null,
            listOf("SS-RSRP" to "-94 dBm", "SS-RSRQ" to "-11 dB", "SS-SINR" to "9 dB"), history(-94),
        ),
        CellTower(
            "lte2", "LTE", false, "LTE B20 · 806 MHz", null, -101, 2, null,
            listOf("PCI" to "112", "EARFCN" to "6300", "Band / downlink" to "B20 / 806.0 MHz", "RSRP" to "-101 dBm", "RSRQ" to "-13 dB"),
            history(-101),
        ),
        CellTower(
            "lte3", "LTE", false, "LTE B7 · 2655 MHz", null, -108, 1, null,
            listOf("PCI" to "381", "EARFCN" to "3100", "Band / downlink" to "B7 / 2655.0 MHz", "RSRP" to "-108 dBm"),
            history(-108),
        ),
    )

    private val satellites = buildList {
        val systems = listOf("GPS" to 9, "Galileo" to 7, "GLONASS" to 6, "BeiDou" to 8)
        var seed = 3
        systems.forEach { (sys, n) ->
            repeat(n) { i ->
                seed = (seed * 37 + 11) % 97
                val cn0 = 18f + seed % 30
                add(
                    Satellite(
                        sys, 2 + i * 3 + seed % 3, cn0, (10 + seed % 75).toFloat(), ((seed * 41 + i * 53) % 360).toFloat(),
                        usedInFix = cn0 > 28, hasAlmanac = true, hasEphemeris = cn0 > 24,
                        band = if (i % 3 == 0 && sys != "GLONASS") (if (sys == "Galileo") "E5a" else "L5") else (if (sys == "BeiDou") "B1" else "L1"),
                    ),
                )
            }
        }
    }.sortedByDescending { it.cn0 }

    private val fix get() = GnssFix(52.51628, 13.37770, 41.0, 3.8f, 1.2f, 84f, "gps", now - 800)

    private val locatorState get() = LocatorState(
        target = LocatorTarget("ble:5A:1C:93:7E:02:B4", SourceKind.BLE, "AirTag", "5A:1C:93:7E:02:B4 · Apple", measuredPower = -59),
        lastRssi = -61, smoothed = -60.4, peak = -55.0, lastSampleMs = now - 500, sampleCount = 418,
        history = List(80) { -72.0 + it * 0.15 + ((it * 5) % 7 - 3) },
        distanceM = 1.6, heading = heading, compassAvailable = true, sweeping = false,
        bins = List(36) { i -> -64.0 + 9 * cos(Math.toRadians(i * 10.0 - 70)) },
        bearing = Bearing(70.0, 17.5, 0.82, 360.0, 11.0), sound = true, vibration = true,
        geoRecording = true, geoSamples = 164,
        geoEstimate = GeoEstimate(52.51641, 13.37802, 6.5, GeoEstimate.Method.MODEL, 34.0, 164),
        myLocation = fix,
        pose = Pose(heading, heading, 95f, 28f, Hold.FLAT_PORTRAIT),
        scan3d = true,
        sphere = sphereData.means(),
        bearing3d = sphereData.estimate(),
        holdAdvice = holdData.advice(Hold.FLAT_PORTRAIT),
        direction = Direction(70.0, 31.0, 9.0, from3d = true),
    )

    private val noControls = object : LocatorControls {
        override fun setTarget(t: LocatorTarget?) {}
        override fun setSweeping(on: Boolean) {}
        override fun resetSweep() {}
        override fun setSound(on: Boolean) {}
        override fun setVibration(on: Boolean) {}
        override fun setGeoRecording(on: Boolean) {}
        override fun resetGeo() {}
    }

    @Composable
    private fun Screen(t: Tab) {
        when (t) {
            Tab.BLE -> BleContent(bleDevices, null, false, {}, {}, {}, {}, initiallyExpanded = bleDevices.first().address)
            Tab.WIFI -> WifiContent(
                wifiNetworks, connection, null, fast = false, throttled = true, lastScan = now - 4_000,
                onFast = {}, onScan = {}, onExport = {}, rttSupported = true,
                measureRtt = { Result.success(RttMeasurement(3.2, 0.4, -48, 5, 5)) }, onLocate = {},
                initiallyExpanded = wifiNetworks.first().bssid,
            )
            Tab.CELL -> CellContent(cells, OperatorInfo("Telekom.de", "Telekom", "DE"), null) {}
            Tab.GNSS -> GnssContent(satellites, fix, null, "Broadcom BCM4776x")
            Tab.LOCATE -> LocatorView(noControls, locatorState)
        }
    }

    @Test
    fun allScreens() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val base = LocalContext.current
            val current = LocalConfiguration.current
            val config = remember(language, night) {
                Configuration(current).apply {
                    setLocale(Locale.forLanguageTag(language))
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                }
            }
            val context = remember(config) { base.createConfigurationContext(config) }
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides config,
                LocalResources provides context.resources,
            ) {
                SignaloTheme(appSettings) {
                    if (sphereDemo) {
                        Surface { Column(Modifier.padding(12.dp)) { Sphere3DCard(noControls, locatorState) } }
                    } else if (holdDemo) {
                        Surface {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                PrecisionCard(locatorState.copy(bearing = null, sweeping = true), fresh = true)
                                Text(stringResource(R.string.hold_title), style = MaterialTheme.typography.titleMedium)
                                HoldPhoneIllustration()
                                Text(stringResource(R.string.hold_text))
                            }
                        }
                    } else if (onboarding) {
                        Surface {
                            OnboardingContent(
                                OnboardingState(
                                    listOf(android.Manifest.permission.NEARBY_WIFI_DEVICES), locationOn = true, bluetoothOn = false,
                                    wifiThrottle = true, rttSupported = true,
                                ),
                                OnboardingActions(),
                            )
                        }
                    } else if (settingsOpen) {
                        Surface { SettingsScreen(appSettings, { appSettings = it(appSettings) }, {}, {}) }
                    } else {
                        CompositionLocalProvider(LocalOpenSettings provides {}) {
                            SignaloFrame(tab, { tab = it }) { Screen(tab) }
                        }
                    }
                }
            }
        }
        for (l in listOf("en", "de")) {
            Tab.entries.forEach { shoot("${it.name.lowercase()}-$l", l, it) }
        }
        for (l in listOf("fr", "es", "it", "nl")) shoot("locate-$l", l, Tab.LOCATE)
        shoot("wifi-fr", "fr", Tab.WIFI)
        heading = 66f // facing the source: the precision card turns green
        shoot("locate-aligned", "en", Tab.LOCATE)
        shoot("locate-aligned-de", "de", Tab.LOCATE)
        heading = 32f
        shoot("locate-dark", "en", Tab.LOCATE, dark = true)
        shoot("wifi-dark", "de", Tab.WIFI, dark = true)

        appSettings = AppSettings(palette = Palette.OCEAN, pureBlack = true, cornerRadius = 28)
        shoot("ble-ocean-black", "en", Tab.BLE, dark = true)
        appSettings = AppSettings(palette = Palette.SUNSET, cornerRadius = 8)
        shoot("gnss-sunset", "en", Tab.GNSS)
        appSettings = AppSettings()
        settingsOpen = true
        shoot("settings-en", "en", null)
        shoot("settings-de", "de", null)
        shoot("settings-dark", "en", null, dark = true)
        settingsOpen = false
        onboarding = true
        shoot("onboarding-en", "en", null)
        shoot("onboarding-de", "de", null)
        onboarding = false
        holdDemo = true
        shoot("locate-turning", "en", null)
        holdDemo = false
        sphereDemo = true
        shoot("locate-3d", "en", null)
        shoot("locate-3d-de", "de", null)
    }

    private fun shoot(name: String, language: String, t: Tab?, dark: Boolean = false) {
        this.language = language
        if (t != null) tab = t
        night = dark
        repeat(3) {
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }
        if (t != null && t != Tab.LOCATE) {
            val title = context.createConfigurationContext(
                Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
            ).getString(t.label)
            compose.onAllNodesWithText(title).assertCountEquals(2) // header + navigation label
        }
        val dir = System.getProperty("signalo.screenshotDir") ?: "build/screenshots"
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }
}
