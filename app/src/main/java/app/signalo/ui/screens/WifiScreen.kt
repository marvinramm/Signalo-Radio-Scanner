package app.signalo.ui.screens

import android.graphics.Paint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.signalo.AppContainer
import app.signalo.R
import app.signalo.locator.LocatorTarget
import app.signalo.locator.SourceKind
import app.signalo.model.RttMeasurement
import app.signalo.model.WifiConnection
import app.signalo.model.WifiNetwork
import app.signalo.parser.SecurityLevel
import app.signalo.scan.ScanProblem
import app.signalo.ui.Bad
import app.signalo.ui.Export
import app.signalo.ui.Fair
import app.signalo.ui.Good
import app.signalo.ui.Info
import app.signalo.ui.InfoRow
import app.signalo.ui.KeepScanning
import app.signalo.ui.MessageCard
import app.signalo.ui.Ok
import app.signalo.ui.ProblemCard
import app.signalo.ui.ScreenHeader
import app.signalo.ui.SectionTitle
import app.signalo.ui.SignalBar
import app.signalo.ui.Sparkline
import app.signalo.ui.Tag
import app.signalo.ui.Weak
import app.signalo.ui.formatAge
import app.signalo.ui.rememberNow
import app.signalo.ui.signalColor
import app.signalo.util.RadioMath
import app.signalo.util.RadioMath.WifiBand
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

fun WifiNetwork.toTarget(hiddenLabel: String) =
    LocatorTarget(key, SourceKind.WIFI, ssid.ifEmpty { hiddenLabel }, bssid, freqMhz = frequency)

fun securityColor(level: SecurityLevel): Color = when (level) {
    SecurityLevel.OPEN, SecurityLevel.WEP -> Bad
    SecurityLevel.WPA -> Weak
    SecurityLevel.WPA2 -> Ok
    SecurityLevel.TRANSITION, SecurityLevel.WPA3 -> Good
    SecurityLevel.ENTERPRISE -> Info
    SecurityLevel.OWE -> Color(0xFF00897B)
}

private val PALETTE = listOf(
    Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFF059669), Color(0xFFD97706), Color(0xFFDC2626),
    Color(0xFFDB2777), Color(0xFF0891B2), Color(0xFF65A30D), Color(0xFF9333EA), Color(0xFFEA580C),
)

private fun colorFor(bssid: String) = PALETTE[abs(bssid.hashCode()) % PALETTE.size]

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WifiScreen(container: AppContainer, enabled: Boolean, onLocate: (LocatorTarget) -> Unit) {
    val scanner = container.wifi
    KeepScanning(scanner, enabled)
    val networks by scanner.networks.collectAsStateWithLifecycle()
    val connection by scanner.connection.collectAsStateWithLifecycle()
    val problem by scanner.problem.collectAsStateWithLifecycle()
    val fast by scanner.fastMode.collectAsStateWithLifecycle()
    val throttled by scanner.throttled.collectAsStateWithLifecycle()
    val lastScan by scanner.lastScan.collectAsStateWithLifecycle()
    val context = LocalContext.current
    WifiContent(
        networks, connection, if (enabled) problem else null, fast, throttled, lastScan,
        onFast = { scanner.setFast(it) }, onScan = { scanner.scanNow() }, onExport = { exportWifi(context, networks) },
        rttSupported = scanner.rttSupported, measureRtt = { scanner.measureRtt(it) }, onLocate = onLocate,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WifiContent(
    networks: List<WifiNetwork>,
    connection: WifiConnection?,
    problem: ScanProblem?,
    fast: Boolean,
    throttled: Boolean,
    lastScan: Long,
    onFast: (Boolean) -> Unit,
    onScan: () -> Unit,
    onExport: () -> Unit,
    rttSupported: Boolean,
    measureRtt: suspend (String) -> Result<RttMeasurement>,
    onLocate: (LocatorTarget) -> Unit,
    initiallyExpanded: String? = null,
) {
    val now = rememberNow()
    var band by rememberSaveable { mutableStateOf(WifiBand.GHZ_2_4) }
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val hiddenLabel = stringResource(R.string.wifi_hidden)

    val shown = remember(networks, query) {
        networks.filter { n ->
            query.isBlank() || listOfNotNull(n.ssid, n.bssid, n.security.label, n.vendorHint).any { it.contains(query, ignoreCase = true) }
        }
    }
    val bands = remember(networks) { networks.map { it.band }.toSet() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ScreenHeader(
                stringResource(R.string.tab_wifi),
                stringResource(R.string.wifi_summary, networks.size, networks.map { it.ssid }.filter { it.isNotEmpty() }.distinct().size) +
                    if (lastScan > 0) " · " + stringResource(R.string.updated_ago, formatAge(now - lastScan)) else "",
            ) {
                IconButton(onClick = onScan) { Icon(Icons.Filled.Refresh, stringResource(R.string.action_scan)) }
                IconButton(onClick = onExport) { Icon(Icons.Filled.Share, stringResource(R.string.action_export)) }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = fast, onClick = { onFast(!fast) }, label = { Text(stringResource(R.string.wifi_fast)) })
            }
        }
        problem?.let { item { ProblemCard(it) } }
        if (fast && throttled) item { MessageCard(stringResource(R.string.wifi_throttled), Fair) }
        connection?.let { c -> item { ConnectionCard(c) } }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WifiBand.entries.filter { it == WifiBand.GHZ_2_4 || it == WifiBand.GHZ_5 || it in bands }.forEach { b ->
                            FilterChip(selected = band == b, onClick = { band = b }, label = { Text(b.label) })
                        }
                    }
                    ChannelSpectrum(networks.filter { it.band == band && now - it.lastSeen < 60_000 }, band)
                }
            }
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text(stringResource(R.string.wifi_search)) }, leadingIcon = { Icon(Icons.Filled.Search, null) },
            )
        }
        items(shown, key = { it.bssid }) { n ->
            WifiCard(
                rttSupported, measureRtt, n, now, expanded == n.bssid,
                onToggle = { expanded = if (expanded == n.bssid) null else n.bssid },
                onLocate = { onLocate(n.toTarget(hiddenLabel)) },
            )
        }
        if (shown.isEmpty()) {
            item {
                Text(
                    stringResource(if (networks.isEmpty()) R.string.scanning else R.string.no_match),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp),
                )
            }
        }
    }
}

@Composable
private fun ConnectionCard(c: WifiConnection) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.wifi_connected_to, c.ssid ?: "?"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            SelectionContainer {
                Column {
                    c.bssid?.let { InfoRow("BSSID", it) }
                    InfoRow(stringResource(R.string.label_signal), "${c.rssi} dBm")
                    InfoRow(stringResource(R.string.label_link_speed), buildString {
                        append("${c.linkMbps} Mbit/s")
                        if (c.txMbps != null || c.rxMbps != null) append(" (↑ ${c.txMbps ?: "?"} / ↓ ${c.rxMbps ?: "?"})")
                    })
                    InfoRow(stringResource(R.string.label_frequency), "${c.frequency} MHz · ${stringResource(R.string.channel_n, RadioMath.wifiChannel(c.frequency))}")
                    c.standard?.let { InfoRow(stringResource(R.string.label_standard), it) }
                    c.ip?.let { InfoRow(stringResource(R.string.label_ip), it) }
                }
            }
        }
    }
}

@Composable
private fun ChannelSpectrum(networks: List<WifiNetwork>, band: WifiBand) {
    val (fMin, fMax, ticks) = when (band) {
        WifiBand.GHZ_2_4 -> Triple(2400f, 2495f, listOf(1, 3, 5, 7, 9, 11, 13))
        WifiBand.GHZ_5 -> Triple(5150f, 5900f, listOf(36, 52, 64, 100, 116, 132, 149, 165))
        WifiBand.GHZ_6 -> Triple(5925f, 7125f, listOf(1, 37, 69, 101, 133, 165, 197, 229))
        WifiBand.GHZ_60 -> Triple(57000f, 71000f, listOf(1, 2, 3, 4, 5, 6))
    }
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(190.dp).padding(top = 8.dp)) {
        val w = size.width
        val bottom = size.height - 16.dp.toPx()
        fun x(f: Float) = (f - fMin) / (fMax - fMin) * w
        fun y(dbm: Float) = bottom * (1 - ((dbm + 100f) / 75f).coerceIn(0f, 1f))
        val paint = Paint().apply { color = textColor; textSize = 10.sp.toPx(); isAntiAlias = true }
        val center = Paint(paint).apply { textAlign = Paint.Align.CENTER }
        for (db in listOf(-90, -70, -50, -30)) {
            drawLine(grid, Offset(0f, y(db.toFloat())), Offset(w, y(db.toFloat())), 1f)
            drawContext.canvas.nativeCanvas.drawText("$db", 2f, y(db.toFloat()) - 3f, paint)
        }
        ticks.forEach { ch ->
            val f = RadioMath.wifiChannelFreq(band, ch).toFloat()
            drawContext.canvas.nativeCanvas.drawText("$ch", x(f), size.height - 2f, center)
        }
        networks.sortedBy { it.smoothed }.forEach { n ->
            val c = (if (n.channelWidthMhz > 20 && n.centerFreq0 > 0) n.centerFreq0 else n.frequency).toFloat()
            val half = if (band == WifiBand.GHZ_2_4 && n.channelWidthMhz == 20) 11f else n.channelWidthMhz / 2f
            val l = x(c - half)
            val r = x(c + half)
            val top = y(n.smoothed.toFloat())
            val path = Path().apply {
                moveTo(l, bottom)
                cubicTo(l + (r - l) * 0.12f, top, r - (r - l) * 0.12f, top, r, bottom)
            }
            val col = colorFor(n.bssid)
            drawPath(path, col.copy(alpha = 0.16f))
            drawPath(path, col, style = Stroke(1.5.dp.toPx()))
            if (n.smoothed > -88) {
                val label = Paint(center).apply { color = col.toArgb(); textSize = 10.sp.toPx() }
                val peak = bottom + (top - bottom) * 0.75f
                drawContext.canvas.nativeCanvas.drawText(n.ssid.ifEmpty { "‹${n.bssid.takeLast(5)}›" }.take(14), (l + r) / 2, peak - 4f, label)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WifiCard(
    rttSupported: Boolean,
    measureRtt: suspend (String) -> Result<RttMeasurement>,
    n: WifiNetwork, now: Long, expanded: Boolean, onToggle: () -> Unit, onLocate: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val stale = now - n.lastSeen > 45_000
    Card(onClick = onToggle, modifier = Modifier.fillMaxWidth().alpha(if (stale) 0.55f else 1f)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        n.ssid.ifEmpty { stringResource(R.string.wifi_hidden) }, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        n.bssid + (n.vendorHint?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${n.smoothed.roundToInt()} dBm", style = MaterialTheme.typography.titleMedium, color = signalColor(n.smoothed))
                    Text("≈ " + RadioMath.formatDistance(n.distanceM), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(6.dp))
            SignalBar(n.smoothed)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Tag(n.security.label, securityColor(n.security.level))
                Tag(stringResource(R.string.channel_n, n.channel), cs.primary)
                Tag(n.band.label, cs.secondary)
                Tag("${n.channelWidthMhz} MHz", cs.secondary)
                n.standard?.let { Tag(it.substringBefore(" ("), cs.tertiary) }
                if (n.connected) Tag(stringResource(R.string.tag_connected), Good)
                if (n.security.wps) Tag("WPS", Weak)
                if (n.rttCapable) Tag("RTT", Info)
                if (n.passpoint) Tag("Passpoint", Info)
                if (n.macRandomized) Tag(stringResource(R.string.mac_random), cs.outline)
            }
            AnimatedVisibility(expanded) {
                Column {
                    SelectionContainer { WifiDetails(n, now) }
                    Spacer(Modifier.height(8.dp))
                    WifiActions(rttSupported, measureRtt, n, onLocate)
                }
            }
        }
    }
}

@Composable
private fun WifiActions(
    rttSupported: Boolean,
    measureRtt: suspend (String) -> Result<RttMeasurement>,
    n: WifiNetwork,
    onLocate: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var rtt by remember(n.bssid) { mutableStateOf<String?>(null) }
    val measuring = stringResource(R.string.rtt_measuring)
    val failed = stringResource(R.string.rtt_failed)
    val rttFormat = stringResource(R.string.rtt_result)
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onLocate) {
                Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_locate))
            }
            if (n.rttCapable && rttSupported) {
                OutlinedButton(onClick = {
                    rtt = measuring
                    scope.launch {
                        rtt = measureRtt(n.bssid).fold(
                            { rttFormat.format(it.distanceM, it.stdDevM, it.successful, it.attempted) },
                            { "$failed (${it.message})" },
                        )
                    }
                }) {
                    Icon(Icons.Filled.Straighten, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_rtt))
                }
            }
        }
        rtt?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun WifiDetails(n: WifiNetwork, now: Long) {
    val yes = stringResource(R.string.yes)
    val no = stringResource(R.string.no)
    fun yn(b: Boolean) = if (b) yes else no
    Column {
        SectionTitle(stringResource(R.string.section_security))
        InfoRow(stringResource(R.string.label_security), n.security.label)
        if (n.security.ciphers.isNotEmpty()) InfoRow(stringResource(R.string.label_ciphers), n.security.ciphers.joinToString(", "))
        n.ie?.rsn?.let { r ->
            InfoRow("RSN", "v${r.version}")
            InfoRow(stringResource(R.string.label_group_cipher), r.groupCipher)
            InfoRow(stringResource(R.string.label_pairwise), r.pairwiseCiphers.joinToString(", ").ifEmpty { "–" })
            InfoRow(stringResource(R.string.label_akm), r.akms.joinToString(", ").ifEmpty { "–" })
            InfoRow(
                stringResource(R.string.label_pmf),
                when {
                    r.mfpRequired -> stringResource(R.string.pmf_required)
                    r.mfpCapable -> stringResource(R.string.pmf_optional)
                    else -> stringResource(R.string.pmf_off)
                },
            )
            r.groupMgmtCipher?.let { InfoRow(stringResource(R.string.label_mgmt_cipher), it) }
        }
        n.ie?.wpa1?.let { w -> InfoRow(stringResource(R.string.label_wpa1), "${w.groupCipher} / ${w.pairwiseCiphers.joinToString()} / ${w.akms.joinToString()}") }
        n.ie?.let { if (it.saeH2e) InfoRow("SAE", "Hash-to-Element (H2E)") }
        n.ie?.let { if (it.oweTransition) InfoRow("OWE", stringResource(R.string.owe_transition)) }
        InfoRow("Capabilities", n.capabilities)

        n.ie?.wps?.let { w ->
            SectionTitle("WPS")
            w.state?.let { InfoRow(stringResource(R.string.label_state), it) }
            w.version?.let { InfoRow(stringResource(R.string.label_version), it) }
            w.manufacturer?.let { InfoRow(stringResource(R.string.label_vendor), it) }
            w.modelName?.let { InfoRow(stringResource(R.string.label_model), it) }
            w.modelNumber?.let { InfoRow(stringResource(R.string.label_model_number), it) }
            w.serialNumber?.let { InfoRow(stringResource(R.string.label_serial), it) }
            w.deviceName?.let { InfoRow(stringResource(R.string.label_device_name), it) }
            w.configMethods?.let { InfoRow(stringResource(R.string.label_config_methods), it) }
            w.passwordId?.let { InfoRow(stringResource(R.string.label_password_id), it) }
            w.apSetupLocked?.let { InfoRow(stringResource(R.string.label_ap_locked), yn(it)) }
            w.selectedRegistrar?.let { InfoRow(stringResource(R.string.label_registrar), yn(it)) }
            w.rfBands?.let { InfoRow(stringResource(R.string.label_bands), it) }
        }

        SectionTitle(stringResource(R.string.section_radio))
        InfoRow(stringResource(R.string.label_frequency), "${n.frequency} MHz · ${stringResource(R.string.channel_n, n.channel)} · ${n.band.label}")
        InfoRow(stringResource(R.string.label_width), "${n.channelWidthMhz} MHz")
        if (n.centerFreq0 > 0) InfoRow(stringResource(R.string.label_center), "${n.centerFreq0} MHz" + if (n.centerFreq1 > 0) " + ${n.centerFreq1} MHz" else "")
        n.standard?.let { InfoRow(stringResource(R.string.label_standard), it) }
        n.ie?.let { ie ->
            val streams = ie.vhtStreams ?: ie.htStreams
            streams?.let { InfoRow("MIMO", "${it}×$it (${stringResource(R.string.spatial_streams)})") }
            if (ie.rates.isNotEmpty()) InfoRow(
                stringResource(R.string.label_rates),
                ie.rates.joinToString(" ") { r -> (if (r % 1.0 == 0.0) r.toInt().toString() else r.toString()) + if (r in ie.basicRates) "*" else "" } + " Mbit/s",
            )
            ie.country?.let { InfoRow(stringResource(R.string.label_country), it) }
            ie.dtimPeriod?.let { InfoRow("DTIM", it.toString()) }
            ie.bssLoad?.let { b ->
                InfoRow(stringResource(R.string.label_clients), b.stations.toString())
                InfoRow(stringResource(R.string.label_utilization), "%.0f %%".format(b.utilizationPercent))
            }
            InfoRow(stringResource(R.string.label_roaming), "802.11k ${yn(ie.rrm80211k)} · 802.11v ${yn(ie.btm80211v)} · 802.11r ${yn(ie.ft80211r)}")
            if (ie.interworking || ie.hotspot20) InfoRow("Hotspot 2.0 / 802.11u", "${yn(ie.hotspot20)} / ${yn(ie.interworking)}")
            if (ie.mbo) InfoRow("MBO / OCE", yes)
            if (ie.multiLink) InfoRow("Wi-Fi 7 MLO", yes)
        }
        InfoRow("802.11mc RTT", yn(n.rttCapable))
        n.operatorName?.let { InfoRow(stringResource(R.string.label_operator), it) }
        n.venueName?.let { InfoRow(stringResource(R.string.label_venue), it) }

        SectionTitle(stringResource(R.string.section_signal))
        InfoRow(stringResource(R.string.label_rssi_now), "${n.level} dBm")
        InfoRow(stringResource(R.string.label_rssi_smoothed), "%.1f dBm".format(n.smoothed))
        InfoRow(stringResource(R.string.label_distance), "≈ ${RadioMath.formatDistance(n.distanceM)} (${stringResource(R.string.rough)})")
        InfoRow(stringResource(R.string.label_mac), n.bssid + if (n.macRandomized) " (${stringResource(R.string.mac_random)})" else "")
        InfoRow(stringResource(R.string.label_first_seen), formatAge(now - n.firstSeen))
        InfoRow(stringResource(R.string.label_last_seen), formatAge(now - n.lastSeen))
        Sparkline(n.history)

        n.ie?.let { ie ->
            if (ie.vendors.isNotEmpty()) {
                SectionTitle(stringResource(R.string.section_vendor_elements))
                Text(ie.vendors.joinToString("\n"), style = MaterialTheme.typography.bodySmall)
            }
            SectionTitle(stringResource(R.string.section_elements))
            Text(ie.elementNames.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun exportWifi(context: android.content.Context, networks: List<WifiNetwork>) {
    Export.shareCsv(
        context, "wifi",
        listOf("ssid", "bssid", "rssi", "rssi_smoothed", "frequency", "channel", "band", "width", "standard", "security",
            "capabilities", "akm", "pairwise", "pmf", "wps", "wps_vendor", "wps_model", "clients", "utilization", "country",
            "rtt", "distance_m", "last_seen"),
        networks.map { n ->
            val r = n.ie?.rsn
            listOf(
                n.ssid, n.bssid, n.level, "%.1f".format(n.smoothed), n.frequency, n.channel, n.band.label, n.channelWidthMhz,
                n.standard, n.security.label, n.capabilities, r?.akms?.joinToString(" "), r?.pairwiseCiphers?.joinToString(" "),
                r?.let { if (it.mfpRequired) "required" else if (it.mfpCapable) "optional" else "off" }, n.security.wps,
                n.ie?.wps?.manufacturer, n.ie?.wps?.modelName, n.ie?.bssLoad?.stations,
                n.ie?.bssLoad?.let { "%.0f".format(it.utilizationPercent) }, n.ie?.country, n.rttCapable,
                "%.0f".format(n.distanceM), java.time.Instant.ofEpochMilli(n.lastSeen),
            )
        },
    )
}
