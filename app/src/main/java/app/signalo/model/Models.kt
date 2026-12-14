package app.signalo.model

import app.signalo.parser.BleAdvertisement
import app.signalo.parser.Classification
import app.signalo.parser.SecurityInfo
import app.signalo.parser.WifiIeInfo
import app.signalo.settings.Settings
import app.signalo.util.RadioMath

class BleDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val smoothedRssi: Double,
    val txPower: Int?,
    val connectable: Boolean?,
    val isLe: Boolean,
    val isClassic: Boolean,
    val classicClass: String?,
    val adv: BleAdvertisement?,
    val raw: ByteArray?,
    val classification: Classification,
    val firstSeen: Long,
    val lastSeen: Long,
    val count: Int,
    val intervalMs: Double?,
    val history: List<Int>,
    val distanceM: Double?,
) {
    val key: String get() = "ble:$address"
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: classification.category
    val measuredPower: Int get() = classification.measuredPower ?: txPower?.let { it - 41 } ?: Settings.current.bleRefPower
}

class WifiNetwork(
    val bssid: String,
    val ssid: String,
    val level: Int,
    val smoothed: Double,
    val frequency: Int,
    val channel: Int,
    val band: RadioMath.WifiBand,
    val channelWidthMhz: Int,
    val centerFreq0: Int,
    val centerFreq1: Int,
    val capabilities: String,
    val security: SecurityInfo,
    val standard: String?,
    val ie: WifiIeInfo?,
    val rttCapable: Boolean,
    val passpoint: Boolean,
    val operatorName: String?,
    val venueName: String?,
    val firstSeen: Long,
    val lastSeen: Long,
    val count: Int,
    val connected: Boolean,
    val history: List<Int>,
) {
    val key: String get() = "wifi:$bssid"
    val hidden: Boolean get() = ssid.isEmpty()
    val distanceM: Double get() = RadioMath.wifiDistance(smoothed, frequency)
    val macRandomized: Boolean get() = RadioMath.isLocallyAdministered(bssid)
    val vendorHint: String?
        get() = ie?.wps?.let { w -> listOfNotNull(w.manufacturer, w.modelName ?: w.deviceName).joinToString(" ").ifBlank { null } }
}

class WifiConnection(
    val ssid: String?,
    val bssid: String?,
    val rssi: Int,
    val linkMbps: Int,
    val txMbps: Int?,
    val rxMbps: Int?,
    val frequency: Int,
    val ip: String?,
    val standard: String?,
)

class RttMeasurement(val distanceM: Double, val stdDevM: Double, val rssi: Int, val attempted: Int, val successful: Int)

class CellTower(
    val key: String,
    val tech: String,
    val registered: Boolean,
    val title: String,
    val operator: String?,
    val dbm: Int?,
    val level: Int,
    val distanceM: Double?,
    val fields: List<Pair<String, String>>,
    val history: List<Int>,
)

class Satellite(
    val constellation: String,
    val svid: Int,
    val cn0: Float,
    val elevation: Float,
    val azimuth: Float,
    val usedInFix: Boolean,
    val hasAlmanac: Boolean,
    val hasEphemeris: Boolean,
    val band: String?,
)

class GnssFix(
    val lat: Double,
    val lon: Double,
    val altitude: Double?,
    val accuracy: Float,
    val speed: Float?,
    val bearing: Float?,
    val provider: String,
    val receivedMs: Long,
)
