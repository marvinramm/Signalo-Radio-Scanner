package app.signalo.util

/** Frequency and band calculations for mobile networks (3GPP TS 36.101 / 38.104 / 25.101 / 45.005). */
object CellMath {

    private class LteBand(val band: Int, val fDlLow: Double, val nOffs: Int, val nEnd: Int)

    private val LTE = listOf(
        LteBand(1, 2110.0, 0, 599),
        LteBand(2, 1930.0, 600, 1199),
        LteBand(3, 1805.0, 1200, 1949),
        LteBand(4, 2110.0, 1950, 2399),
        LteBand(5, 869.0, 2400, 2649),
        LteBand(7, 2620.0, 2750, 3449),
        LteBand(8, 925.0, 3450, 3799),
        LteBand(12, 729.0, 5010, 5179),
        LteBand(13, 746.0, 5180, 5279),
        LteBand(14, 758.0, 5280, 5379),
        LteBand(17, 734.0, 5730, 5849),
        LteBand(18, 860.0, 5850, 5999),
        LteBand(19, 875.0, 6000, 6149),
        LteBand(20, 791.0, 6150, 6449),
        LteBand(25, 1930.0, 8040, 8689),
        LteBand(26, 859.0, 8690, 9039),
        LteBand(28, 758.0, 9210, 9659),
        LteBand(32, 1452.0, 9920, 10359),
        LteBand(38, 2570.0, 37750, 38249),
        LteBand(39, 1880.0, 38250, 38649),
        LteBand(40, 2300.0, 38650, 39649),
        LteBand(41, 2496.0, 39650, 41589),
        LteBand(42, 3400.0, 41590, 43589),
        LteBand(43, 3600.0, 43590, 45589),
        LteBand(66, 2110.0, 66436, 67335),
        LteBand(71, 617.0, 68586, 68935),
    )

    /** LTE band and downlink frequency (MHz) for an EARFCN. */
    fun lteBand(earfcn: Int): Pair<Int, Double>? =
        LTE.firstOrNull { earfcn in it.nOffs..it.nEnd }?.let { it.band to it.fDlLow + 0.1 * (earfcn - it.nOffs) }

    /** NR frequency (MHz) for an NR-ARFCN (global frequency raster). */
    fun nrFreq(arfcn: Int): Double? = when {
        arfcn < 0 -> null
        arfcn < 600_000 -> 0.005 * arfcn
        arfcn < 2_016_667 -> 3000.0 + 0.015 * (arfcn - 600_000)
        arfcn <= 3_279_165 -> 24250.08 + 0.06 * (arfcn - 2_016_667)
        else -> null
    }

    private val NR_BANDS = listOf(
        "n78" to 3300.0..3800.0, "n77" to 3300.0..4200.0, "n79" to 4400.0..5000.0,
        "n28" to 758.0..803.0, "n20" to 791.0..821.0, "n8" to 925.0..960.0, "n71" to 617.0..652.0,
        "n1" to 2110.0..2170.0, "n3" to 1805.0..1880.0, "n7" to 2620.0..2690.0, "n38" to 2570.0..2620.0,
        "n40" to 2300.0..2400.0, "n41" to 2496.0..2690.0,
        "n258" to 24250.0..27500.0, "n257" to 26500.0..29500.0, "n261" to 27500.0..28350.0, "n260" to 37000.0..40000.0,
    )

    /** Candidate NR bands for a downlink frequency, e.g. "n78/n77". */
    fun nrBands(freqMhz: Double): String? =
        NR_BANDS.filter { freqMhz in it.second }.joinToString("/") { it.first }.ifEmpty { null }

    /** GSM downlink frequency (MHz) for an ARFCN. */
    fun gsmFreq(arfcn: Int): Pair<String, Double>? = when (arfcn) {
        in 0..124 -> "GSM 900" to 935.0 + 0.2 * arfcn
        in 975..1023 -> "E-GSM 900" to 935.0 + 0.2 * (arfcn - 1024)
        in 512..885 -> "DCS 1800" to 1805.2 + 0.2 * (arfcn - 512)
        in 128..251 -> "GSM 850" to 869.2 + 0.2 * (arfcn - 128)
        else -> null
    }

    /** UMTS downlink frequency (MHz) for a UARFCN (general raster). */
    fun umtsFreq(uarfcn: Int): Double = uarfcn / 5.0

    /** One LTE timing advance step corresponds to ~78 m of distance. */
    fun lteTaDistance(ta: Int): Double = ta * 78.12

    /** One GSM timing advance step corresponds to ~550 m of distance. */
    fun gsmTaDistance(ta: Int): Double = ta * 553.5

    /** NR timing advance in microseconds (round trip) to distance in metres. */
    fun nrTaDistance(micros: Int): Double = micros * 149.9
}
