package app.signalo.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.signalo.AppContainer
import app.signalo.R
import app.signalo.locator.LocatorTarget
import app.signalo.locator.SourceKind
import app.signalo.model.BleDevice
import app.signalo.parser.BleNames
import app.signalo.scan.ScanProblem
import app.signalo.settings.Settings
import app.signalo.ui.Bad
import app.signalo.ui.Export
import app.signalo.ui.Good
import app.signalo.ui.InfoRow
import app.signalo.ui.KeepScanning
import app.signalo.ui.MessageCard
import app.signalo.ui.ProblemCard
import app.signalo.ui.ScreenHeader
import app.signalo.ui.SectionTitle
import app.signalo.ui.SignalBar
import app.signalo.ui.Sparkline
import app.signalo.ui.Tag
import app.signalo.ui.formatAge
import app.signalo.ui.rememberNow
import app.signalo.ui.signalColor
import app.signalo.util.RadioMath
import app.signalo.util.toHex
import kotlin.math.roundToInt

fun BleDevice.toTarget() = LocatorTarget(key, SourceKind.BLE, displayName, address, measuredPower = measuredPower)

@Composable
fun BleScreen(container: AppContainer, enabled: Boolean, onLocate: (LocatorTarget) -> Unit) {
    val scanner = container.ble
    KeepScanning(scanner, enabled)
    val devices by scanner.devices.collectAsStateWithLifecycle()
    val problem by scanner.problem.collectAsStateWithLifecycle()
    val classic by scanner.classicEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settings by Settings.state.collectAsStateWithLifecycle()
    BleContent(
        devices, if (enabled) problem else null, classic,
        onClassic = { scanner.setClassic(it) }, onClear = { scanner.clear() }, onExport = { exportBle(context, devices) },
        onLocate = onLocate,
        trackerWarning = settings.trackerWarning,
    )
}

@Composable
fun BleContent(
    devices: List<BleDevice>,
    problem: ScanProblem?,
    classic: Boolean,
    onClassic: (Boolean) -> Unit,
    onClear: () -> Unit,
    onExport: () -> Unit,
    onLocate: (LocatorTarget) -> Unit,
    initiallyExpanded: String? = null,
    trackerWarning: Boolean = true,
) {
    val now = rememberNow()
    var onlyTrackers by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }

    val shown = remember(devices, onlyTrackers, query) {
        devices.filter { d ->
            (!onlyTrackers || d.classification.tracker != null) &&
                (query.isBlank() || listOfNotNull(d.displayName, d.address, d.classification.vendor, d.classification.category)
                    .any { it.contains(query, ignoreCase = true) })
        }
    }
    val trackers = devices.count { it.classification.tracker != null }
    val separated = devices.filter { it.classification.tracker?.separated == true && now - it.lastSeen < 60_000 }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenHeader(
                stringResource(R.string.tab_bluetooth),
                stringResource(R.string.ble_summary, devices.size, trackers),
            ) {
                IconButton(onClick = onClear) { Icon(Icons.Filled.DeleteSweep, stringResource(R.string.action_clear)) }
                IconButton(onClick = onExport) { Icon(Icons.Filled.Share, stringResource(R.string.action_export)) }
            }
        }
        item { BleFilterRow(onlyTrackers, { onlyTrackers = it }, classic, onClassic) }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text(stringResource(R.string.ble_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
            )
        }
        problem?.let { item { ProblemCard(it) } }
        if (trackerWarning && separated.isNotEmpty()) {
            item { MessageCard(stringResource(R.string.ble_tracker_warning, separated.size), Bad, warning = true) }
        }
        items(shown, key = { it.address }) { d ->
            BleDeviceCard(
                d, now, expanded == d.address,
                onToggle = { expanded = if (expanded == d.address) null else d.address },
                onLocate = { onLocate(d.toTarget()) },
            )
        }
        if (shown.isEmpty()) {
            item {
                Text(
                    stringResource(if (devices.isEmpty()) R.string.scanning else R.string.no_match),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BleFilterRow(onlyTrackers: Boolean, setTrackers: (Boolean) -> Unit, classic: Boolean, setClassic: (Boolean) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = onlyTrackers, onClick = { setTrackers(!onlyTrackers) }, label = { Text(stringResource(R.string.ble_only_trackers)) })
        FilterChip(selected = classic, onClick = { setClassic(!classic) }, label = { Text(stringResource(R.string.ble_classic)) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BleDeviceCard(d: BleDevice, now: Long, expanded: Boolean, onToggle: () -> Unit, onLocate: () -> Unit) {
    val stale = now - d.lastSeen > 15_000
    val cs = MaterialTheme.colorScheme
    Card(onClick = onToggle, modifier = Modifier.fillMaxWidth().alpha(if (stale) 0.55f else 1f)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        d.address + (d.classification.vendor?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${d.smoothedRssi.roundToInt()} dBm", style = MaterialTheme.typography.titleMedium, color = signalColor(d.smoothedRssi))
                    Text("≈ " + RadioMath.formatDistance(d.distanceM), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(6.dp))
            SignalBar(d.smoothedRssi)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (d.name != null) Tag(d.classification.category, cs.primary)
                d.classification.tracker?.let { t ->
                    Tag(stringResource(R.string.tag_tracker), Bad)
                    when (t.separated) {
                        true -> Tag(stringResource(R.string.tag_separated), Bad)
                        false -> Tag(stringResource(R.string.tag_near_owner), Good)
                        null -> Unit
                    }
                }
                if (d.isLe) Tag("BLE", cs.secondary)
                if (d.isClassic) Tag("Classic", cs.tertiary)
                if (d.connectable == true) Tag(stringResource(R.string.tag_connectable), cs.secondary)
                Tag(formatAge(now - d.lastSeen), cs.outline)
            }
            AnimatedVisibility(expanded) {
                Column {
                    SelectionContainer { BleDetails(d, now) }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onLocate) {
                        Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_locate))
                    }
                }
            }
        }
    }
}

@Composable
private fun BleDetails(d: BleDevice, now: Long) {
    Column {
        val c = d.classification
        SectionTitle(stringResource(R.string.section_identification))
        InfoRow(stringResource(R.string.label_type), c.category)
        c.vendor?.let { InfoRow(stringResource(R.string.label_vendor), it) }
        c.tracker?.let { t ->
            InfoRow(stringResource(R.string.label_tracker), "${t.vendor} · ${t.model}")
            t.battery?.let { InfoRow(stringResource(R.string.label_battery), it) }
        }
        c.details.forEach { (k, v) -> InfoRow(k, v) }
        d.classicClass?.let { InfoRow(stringResource(R.string.label_device_class), it) }
        InfoRow(
            stringResource(R.string.label_mac),
            d.address + if (RadioMath.isLocallyAdministered(d.address)) " (${stringResource(R.string.mac_random)})" else "",
        )

        SectionTitle(stringResource(R.string.section_signal))
        InfoRow(stringResource(R.string.label_rssi_now), "${d.rssi} dBm")
        InfoRow(stringResource(R.string.label_rssi_smoothed), "%.1f dBm".format(d.smoothedRssi))
        d.txPower?.let { InfoRow(stringResource(R.string.label_tx_power), "$it dBm") }
        InfoRow(stringResource(R.string.label_distance), "≈ ${RadioMath.formatDistance(d.distanceM)} (${stringResource(R.string.rough)})")
        InfoRow(stringResource(R.string.label_packets), d.count.toString())
        d.intervalMs?.let { InfoRow(stringResource(R.string.label_interval), "%.0f ms".format(it)) }
        InfoRow(stringResource(R.string.label_first_seen), formatAge(now - d.firstSeen))
        Sparkline(d.history)

        d.adv?.let { a ->
            SectionTitle(stringResource(R.string.section_advertising))
            a.flags?.let { InfoRow("Flags", BleNames.flags(it)) }
            a.localName?.let { InfoRow(stringResource(R.string.label_name), it) }
            a.appearance?.let { InfoRow("Appearance", BleNames.appearance(it)) }
            if (a.serviceUuids16.isNotEmpty()) InfoRow("Services", a.serviceUuids16.joinToString("\n") { BleNames.service16Label(it) })
            if (a.serviceUuidsOther.isNotEmpty()) InfoRow("Services (UUID)", a.serviceUuidsOther.joinToString("\n"))
            a.manufacturerData.forEach { (id, data) -> InfoRow(BleNames.companyLabel(id), data.toHex()) }
            a.serviceData16.forEach { (id, data) -> InfoRow("Service data " + BleNames.service16Label(id), data.toHex()) }
            a.serviceDataOther.forEach { (id, data) -> InfoRow("Service data $id", data.toHex()) }
            a.uri?.let { InfoRow("URI", it) }
            d.raw?.let { raw ->
                val used = a.structures.sumOf { it.data.size + 2 }
                InfoRow(stringResource(R.string.label_raw), raw.copyOfRange(0, used.coerceAtMost(raw.size)).toHex())
            }
        }
    }
}

private fun exportBle(context: android.content.Context, devices: List<BleDevice>) {
    Export.shareCsv(
        context, "bluetooth",
        listOf("address", "name", "type", "vendor", "tracker", "separated", "rssi", "rssi_smoothed", "distance_m", "tx_power",
            "connectable", "classic", "packets", "first_seen", "last_seen", "manufacturer_data", "services", "raw"),
        devices.map { d ->
            listOf(
                d.address, d.name, d.classification.category, d.classification.vendor,
                d.classification.tracker?.model, d.classification.tracker?.separated, d.rssi, "%.1f".format(d.smoothedRssi),
                d.distanceM?.let { "%.1f".format(it) }, d.txPower, d.connectable, d.isClassic, d.count,
                java.time.Instant.ofEpochMilli(d.firstSeen), java.time.Instant.ofEpochMilli(d.lastSeen),
                d.adv?.manufacturerData?.entries?.joinToString(" | ") { "0x%04X:%s".format(it.key, it.value.toHex("")) },
                d.adv?.serviceUuids16?.joinToString(" ") { "0x%04X".format(it) },
                d.raw?.toHex(""),
            )
        },
    )
}
