package app.signalo.scan

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import app.signalo.model.CellTower
import app.signalo.settings.Settings
import app.signalo.util.CellMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class OperatorInfo(val network: String?, val sim: String?, val country: String?)

/** Serving and neighbour cells (GSM, UMTS, LTE, 5G NR) from the modem, refreshed every 3 s. */
@SuppressLint("MissingPermission")
class CellScanner(context: Context, private val scope: CoroutineScope) : RefCountedScanner() {

    private val appContext = context.applicationContext
    private val tm: TelephonyManager? = appContext.getSystemService(TelephonyManager::class.java)
    private val histories = HashMap<String, ArrayDeque<Int>>()

    private val _cells = MutableStateFlow<List<CellTower>>(emptyList())
    val cells: StateFlow<List<CellTower>> = _cells

    private val _operator = MutableStateFlow<OperatorInfo?>(null)
    val operator: StateFlow<OperatorInfo?> = _operator

    private var job: Job? = null

    override fun onStart() {
        if (tm == null) {
            _problem.value = ScanProblem.NO_HARDWARE
            return
        }
        setRunning(true)
        job = scope.launch {
            while (isActive) {
                refresh()
                delay(Settings.current.cellRefreshSec * 1000L)
            }
        }
    }

    override fun onStop() {
        job?.cancel()
        job = null
    }

    private suspend fun refresh() {
        val t = tm ?: return
        _operator.value = OperatorInfo(
            t.networkOperatorName?.ifBlank { null }, t.simOperatorName?.ifBlank { null },
            t.networkCountryIso?.uppercase()?.ifBlank { null },
        )
        val infos: List<CellInfo> = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                withTimeoutOrNull(5_000) {
                    suspendCancellableCoroutine { cont ->
                        t.requestCellInfoUpdate(ContextCompat.getMainExecutor(appContext), object : TelephonyManager.CellInfoCallback() {
                            override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                                if (cont.isActive) cont.resume(cellInfo.toList())
                            }

                            override fun onError(errorCode: Int, detail: Throwable?) {
                                if (cont.isActive) cont.resume(t.allCellInfo ?: emptyList())
                            }
                        })
                    }
                } ?: t.allCellInfo ?: emptyList()
            } else {
                t.allCellInfo ?: emptyList()
            }
        } catch (_: SecurityException) {
            _problem.value = ScanProblem.PERMISSION
            return
        }
        _problem.value = null
        val towers = infos.mapNotNull { map(it) }.toMutableList()

        // 5G NSA: the NR carrier is usually only visible in the signal strength, not as its own cell.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && towers.none { it.tech == "NR" }) {
            try {
                t.signalStrength?.cellSignalStrengths?.filterIsInstance<CellSignalStrengthNr>()?.firstOrNull()?.let { s ->
                    val fields = mutableListOf<Pair<String, String>>()
                    s.ssRsrp.av()?.let { fields += "SS-RSRP" to "$it dBm" }
                    s.ssRsrq.av()?.let { fields += "SS-RSRQ" to "$it dB" }
                    s.ssSinr.av()?.let { fields += "SS-SINR" to "$it dB" }
                    s.csiRsrp.av()?.let { fields += "CSI-RSRP" to "$it dBm" }
                    towers += CellTower(
                        "cell:NR:nsa", "NR", true, "5G NR (NSA)", null, s.dbm.av(), s.level, null, fields,
                        history("cell:NR:nsa", s.dbm.av()),
                    )
                }
            } catch (_: SecurityException) {
            }
        }
        _cells.value = towers.sortedWith(compareByDescending<CellTower> { it.registered }.thenByDescending { it.dbm ?: -200 })
    }

    private fun Int.av(): Int? = takeIf { it != Int.MAX_VALUE && it != Int.MIN_VALUE }

    private fun Long.av(): Long? = takeIf { it != Long.MAX_VALUE && it != Long.MIN_VALUE }

    /** Records the level for the list's sparkline and hands it to the locator as a sample. */
    private fun history(key: String, dbm: Int?): List<Int> {
        val h = histories.getOrPut(key) { ArrayDeque() }
        if (dbm != null) {
            _samples.tryEmit(Sample(key, dbm, System.currentTimeMillis()))
            h.addLast(dbm)
            while (h.size > 60) h.removeFirst()
        }
        return h.toList()
    }

    @Suppress("DEPRECATION")
    private fun map(info: CellInfo): CellTower? {
        val f = mutableListOf<Pair<String, String>>()
        return when (info) {
            is CellInfoLte -> {
                val id: CellIdentityLte = info.cellIdentity
                val s = info.cellSignalStrength
                val earfcn = id.earfcn.av()
                val band = earfcn?.let { CellMath.lteBand(it) }
                val ci = id.ci.av()
                ci?.let {
                    f += "Cell ID (ECI)" to it.toString()
                    f += "eNodeB / sector" to "${it shr 8} / ${it and 0xFF}"
                }
                id.pci.av()?.let { f += "PCI" to it.toString() }
                id.tac.av()?.let { f += "TAC" to it.toString() }
                earfcn?.let { f += "EARFCN" to it.toString() }
                band?.let { f += "Band / downlink" to "B${it.first} / %.1f MHz".format(it.second) }
                if (Build.VERSION.SDK_INT >= 28) id.bandwidth.av()?.let { f += "Bandwidth" to "${it / 1000} MHz" }
                mccMnc(id)?.let { f += "MCC / MNC" to it }
                s.rsrp.av()?.let { f += "RSRP" to "$it dBm" }
                s.rsrq.av()?.let { f += "RSRQ" to "$it dB" }
                s.rssnr.av()?.let { f += "RS-SNR" to "$it dB" }
                if (Build.VERSION.SDK_INT >= 29) s.rssi.av()?.let { f += "RSSI" to "$it dBm" }
                s.cqi.av()?.let { f += "CQI" to it.toString() }
                val ta = s.timingAdvance.av()
                ta?.let { f += "Timing advance" to "$it (≈ %.0f m)".format(CellMath.lteTaDistance(it)) }
                val key = "cell:LTE:${id.pci.av()}:$earfcn"
                CellTower(
                    key, "LTE", info.isRegistered,
                    "LTE" + (band?.let { " B${it.first} · %.0f MHz".format(it.second) } ?: ""),
                    operatorName(id), s.dbm.av(), s.level, ta?.let { CellMath.lteTaDistance(it) }, f, history(key, s.dbm.av()),
                )
            }
            is CellInfoWcdma -> {
                val id = info.cellIdentity
                val s = info.cellSignalStrength
                id.cid.av()?.let { f += "Cell ID" to "$it (RNC ${it shr 16}, CID ${it and 0xFFFF})" }
                id.lac.av()?.let { f += "LAC" to it.toString() }
                id.psc.av()?.let { f += "PSC" to it.toString() }
                val uarfcn = id.uarfcn.av()
                uarfcn?.let { f += "UARFCN / downlink" to "$it / %.1f MHz".format(CellMath.umtsFreq(it)) }
                mccMnc(id)?.let { f += "MCC / MNC" to it }
                if (Build.VERSION.SDK_INT >= 30) s.ecNo.av()?.let { f += "Ec/No" to "$it dB" }
                val key = "cell:UMTS:${id.psc.av()}:$uarfcn"
                CellTower(
                    key, "UMTS", info.isRegistered, "UMTS (3G)" + (uarfcn?.let { " · %.0f MHz".format(CellMath.umtsFreq(it)) } ?: ""),
                    operatorName(id), s.dbm.av(), s.level, null, f, history(key, s.dbm.av()),
                )
            }
            is CellInfoGsm -> {
                val id = info.cellIdentity
                val s = info.cellSignalStrength
                id.cid.av()?.let { f += "Cell ID" to it.toString() }
                id.lac.av()?.let { f += "LAC" to it.toString() }
                val arfcn = id.arfcn.av()
                val g = arfcn?.let { CellMath.gsmFreq(it) }
                arfcn?.let { f += "ARFCN" to it.toString() }
                g?.let { f += "Band / downlink" to "${it.first} / %.1f MHz".format(it.second) }
                id.bsic.av()?.let { f += "BSIC" to it.toString() }
                mccMnc(id)?.let { f += "MCC / MNC" to it }
                val ta = s.timingAdvance.av()
                ta?.let { f += "Timing advance" to "$it (≈ %.0f m)".format(CellMath.gsmTaDistance(it)) }
                if (Build.VERSION.SDK_INT >= 29) s.bitErrorRate.av()?.let { f += "Bit error rate" to it.toString() }
                val key = "cell:GSM:${id.cid.av()}:$arfcn"
                CellTower(
                    key, "GSM", info.isRegistered, "GSM (2G)" + (g?.let { " · ${it.first}" } ?: ""),
                    operatorName(id), s.dbm.av(), s.level, ta?.let { CellMath.gsmTaDistance(it) }, f, history(key, s.dbm.av()),
                )
            }
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) mapNr(info, f) else null
        }
    }

    @androidx.annotation.RequiresApi(29)
    private fun mapNr(info: CellInfoNr, f: MutableList<Pair<String, String>>): CellTower {
        val id = info.cellIdentity as CellIdentityNr
        val s = info.cellSignalStrength as CellSignalStrengthNr
        id.nci.av()?.let { f += "NR cell ID (NCI)" to it.toString() }
        id.pci.av()?.let { f += "PCI" to it.toString() }
        id.tac.av()?.let { f += "TAC" to it.toString() }
        val arfcn = id.nrarfcn.av()
        val freq = arfcn?.let { CellMath.nrFreq(it) }
        arfcn?.let { f += "NR-ARFCN" to it.toString() }
        freq?.let { f += "Frequency / band" to "%.1f MHz / %s".format(it, CellMath.nrBands(it) ?: "?") }
        if (Build.VERSION.SDK_INT >= 30) id.bands.takeIf { it.isNotEmpty() }?.let { b -> f += "Bands (modem)" to b.joinToString { "n$it" } }
        mccMnc(id)?.let { f += "MCC / MNC" to it }
        s.ssRsrp.av()?.let { f += "SS-RSRP" to "$it dBm" }
        s.ssRsrq.av()?.let { f += "SS-RSRQ" to "$it dB" }
        s.ssSinr.av()?.let { f += "SS-SINR" to "$it dB" }
        s.csiRsrp.av()?.let { f += "CSI-RSRP" to "$it dBm" }
        var dist: Double? = null
        if (Build.VERSION.SDK_INT >= 34) s.timingAdvanceMicros.av()?.let {
            dist = CellMath.nrTaDistance(it)
            f += "Timing advance" to "$it µs (≈ %.0f m)".format(dist)
        }
        val key = "cell:NR:${id.pci.av()}:$arfcn"
        return CellTower(
            key, "NR", info.isRegistered,
            "5G NR" + (freq?.let { " · ${CellMath.nrBands(it) ?: ""} %.0f MHz".format(it) } ?: ""),
            operatorName(id), s.dbm.av(), s.level, dist, f, history(key, s.dbm.av()),
        )
    }

    /** Takes Any: CellIdentity only became the common superclass in API 28. */
    private fun mccMnc(id: Any): String? {
        if (Build.VERSION.SDK_INT < 28) return null
        val (mcc, mnc) = when (id) {
            is CellIdentityLte -> id.mccString to id.mncString
            is android.telephony.CellIdentityGsm -> id.mccString to id.mncString
            is android.telephony.CellIdentityWcdma -> id.mccString to id.mncString
            else -> if (Build.VERSION.SDK_INT >= 29 && id is CellIdentityNr) id.mccString to id.mncString else null to null
        }
        return if (mcc != null && mnc != null) "$mcc / $mnc" else null
    }

    private fun operatorName(id: Any): String? =
        if (Build.VERSION.SDK_INT >= 28 && id is android.telephony.CellIdentity) id.operatorAlphaLong?.toString()?.ifBlank { null } else null
}
