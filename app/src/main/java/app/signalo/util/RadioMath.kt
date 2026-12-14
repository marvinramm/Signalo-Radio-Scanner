package app.signalo.util

import app.signalo.settings.Settings
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

object RadioMath {

    /** Wi-Fi channel number for a centre frequency in MHz, or -1. */
    fun wifiChannel(freqMhz: Int): Int = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
        freqMhz in 5160..5895 -> (freqMhz - 5000) / 5
        freqMhz == 5935 -> 2
        freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
        freqMhz in 58320..70200 -> (freqMhz - 56160) / 2160
        else -> -1
    }

    enum class WifiBand(val label: String) { GHZ_2_4("2.4 GHz"), GHZ_5("5 GHz"), GHZ_6("6 GHz"), GHZ_60("60 GHz") }

    fun wifiBand(freqMhz: Int): WifiBand = when {
        freqMhz < 3000 -> WifiBand.GHZ_2_4
        freqMhz < 5925 -> WifiBand.GHZ_5
        freqMhz < 7200 -> WifiBand.GHZ_6
        else -> WifiBand.GHZ_60
    }

    /** Centre frequency of a channel number in a band (inverse of [wifiChannel]). */
    fun wifiChannelFreq(band: WifiBand, channel: Int): Int = when (band) {
        WifiBand.GHZ_2_4 -> if (channel == 14) 2484 else 2407 + 5 * channel
        WifiBand.GHZ_5 -> 5000 + 5 * channel
        WifiBand.GHZ_6 -> if (channel == 2) 5935 else 5950 + 5 * channel
        WifiBand.GHZ_60 -> 56160 + 2160 * channel
    }

    /**
     * Rough Wi-Fi distance from the log-distance path loss model.
     * [txPowerDbm] is the typical EIRP of an access point, [n] the path loss exponent (2 = free space, ~3 indoors).
     */
    fun wifiDistance(
        rssi: Double,
        freqMhz: Int,
        txPowerDbm: Double = Settings.current.wifiTxPower.toDouble(),
        n: Double = Settings.current.wifiPathLoss,
    ): Double {
        val pl1m = 20 * log10(freqMhz.toDouble()) - 27.55
        return 10.0.pow((txPowerDbm - rssi - pl1m) / (10 * n)).coerceAtLeast(0.1)
    }

    /** Rough BLE distance. [measuredPowerAt1m] is the RSSI expected at 1 m (iBeacon "measured power"). */
    fun bleDistance(rssi: Double, measuredPowerAt1m: Int = Settings.current.bleRefPower, n: Double = Settings.current.blePathLoss): Double =
        10.0.pow((measuredPowerAt1m - rssi) / (10 * n)).coerceAtLeast(0.05)

    /** Free-space path loss in dB. */
    fun fspl(distanceM: Double, freqMhz: Double): Double = 20 * log10(distanceM) + 20 * log10(freqMhz) - 27.55

    /** True if the locally administered bit is set (typical for randomised / virtual MAC addresses). */
    fun isLocallyAdministered(mac: String): Boolean =
        mac.take(2).toIntOrNull(16)?.let { it and 0x02 != 0 } ?: false

    fun isMulticast(mac: String): Boolean = mac.take(2).toIntOrNull(16)?.let { it and 0x01 != 0 } ?: false

    /** Normalises an angle to [0, 360). */
    fun norm360(deg: Double): Double = ((deg % 360) + 360) % 360

    /** Normalises an angle to (-180, 180]. */
    fun norm180(deg: Double): Double {
        val d = norm360(deg)
        return if (d > 180) d - 360 else d
    }

    fun compassPoint(deg: Double): String {
        val names = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        return names[((norm360(deg) + 11.25) / 22.5).toInt() % 16]
    }

    fun dbmToMilliwatt(dbm: Double): Double = 10.0.pow(dbm / 10)

    fun formatDistance(m: Double?): String = when {
        m == null || m.isNaN() -> "–"
        Settings.current.imperial -> formatImperial(m)
        m < 1 -> "%.1f m".format(m)
        m < 100 -> "%.0f m".format(m)
        m < 1000 -> "%.0f m".format((m / 10).toInt() * 10.0)
        else -> "%.1f km".format(m / 1000)
    }

    private fun formatImperial(m: Double): String {
        val ft = m * 3.28084
        return when {
            ft < 10 -> "%.1f ft".format(ft)
            ft < 1000 -> "%.0f ft".format(ft)
            else -> "%.2f mi".format(m / 1609.344)
        }
    }

    fun absDb(v: Int) = abs(v)
}
