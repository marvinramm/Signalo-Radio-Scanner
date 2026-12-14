package app.signalo.ui.screens

import app.signalo.locator.signalLevel
import android.content.Intent
import android.graphics.Paint
import android.location.Location
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.signalo.AppContainer
import app.signalo.R
import app.signalo.locator.GeoEstimate
import app.signalo.locator.LocatorControls
import app.signalo.locator.LocatorState
import app.signalo.locator.SourceKind
import app.signalo.settings.Settings
import app.signalo.ui.InfoRow
import app.signalo.ui.KeepScanning
import app.signalo.ui.MessageCard
import app.signalo.ui.ScreenHeader
import app.signalo.ui.SectionTitle
import app.signalo.ui.SignalBar
import app.signalo.ui.Sparkline
import app.signalo.ui.Tag
import app.signalo.ui.formatAge
import app.signalo.ui.rememberNow
import app.signalo.ui.signalColor
import app.signalo.ui.theme.Accent
import app.signalo.util.RadioMath
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun LocatorScreen(container: AppContainer, enabled: Boolean) {
    val state by container.locator.state.collectAsStateWithLifecycle()
    if (state.target == null) TargetPicker(container, enabled) else LocatorView(container.locator, state)
}

@Composable
private fun TargetPicker(container: AppContainer, enabled: Boolean) {
    KeepScanning(container.ble, enabled)
    KeepScanning(container.wifi, enabled)
    val ble by container.ble.devices.collectAsStateWithLifecycle()
    val wifi by container.wifi.networks.collectAsStateWithLifecycle()
    val hidden = stringResource(R.string.wifi_hidden)
    val bleTop = ble.sortedWith(compareByDescending<app.signalo.model.BleDevice> { it.classification.tracker != null }.thenByDescending { it.smoothedRssi }).take(12)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { ScreenHeader(stringResource(R.string.tab_locate), stringResource(R.string.locate_pick)) }
        item { MessageCard(stringResource(R.string.locate_intro)) }
        item { SectionTitle(stringResource(R.string.tab_bluetooth)) }
        items(bleTop) { d ->
            Card(onClick = { container.locator.setTarget(d.toTarget()) }, modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Bluetooth, null) },
                    headlineContent = { Text(d.displayName) },
                    supportingContent = { Text(d.address + (d.classification.tracker?.let { " · ${it.model}" } ?: "")) },
                    trailingContent = { Text("${d.smoothedRssi.roundToInt()} dBm", color = signalColor(d.smoothedRssi)) },
                )
            }
        }
        item { SectionTitle(stringResource(R.string.tab_wifi)) }
        items(wifi.take(12)) { n ->
            Card(onClick = { container.locator.setTarget(n.toTarget(hidden)) }, modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Wifi, null) },
                    headlineContent = { Text(n.ssid.ifEmpty { hidden }) },
                    supportingContent = { Text("${n.bssid} · ${stringResource(R.string.channel_n, n.channel)}") },
                    trailingContent = { Text("${n.smoothed.roundToInt()} dBm", color = signalColor(n.smoothed)) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocatorView(loc: LocatorControls, s: LocatorState) {
    val t = s.target ?: return
    val keepOn by Settings.state.collectAsStateWithLifecycle()
    val view = LocalView.current
    DisposableEffect(keepOn.keepScreenOn) {
        view.keepScreenOn = keepOn.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    val now = rememberNow(500)
    val fresh = now - s.lastSampleMs < 8_000
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ScreenHeader(t.label, t.subtitle) {
                IconButton(onClick = { loc.setTarget(null) }) { Icon(Icons.Filled.Close, stringResource(R.string.action_stop)) }
            }
        }
        item { PrecisionCard(s, fresh, loc) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val sm = s.smoothed
                    Text(
                        if (sm != null) "${sm.roundToInt()} dBm" else "–",
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                        color = if (fresh && sm != null) signalColor(if (t.kind == SourceKind.CELL) sm + 30 else sm) else MaterialTheme.colorScheme.outline,
                    )
                    Text(
                        when {
                            !fresh -> stringResource(R.string.locate_no_signal)
                            sm == null -> ""
                            signalLevel(sm, t.kind) >= 0.77 -> stringResource(R.string.prox_very_close)
                            signalLevel(sm, t.kind) >= 0.54 -> stringResource(R.string.prox_close)
                            signalLevel(sm, t.kind) >= 0.31 -> stringResource(R.string.prox_medium)
                            else -> stringResource(R.string.prox_far)
                        } + trend(s.history)?.let { "  ·  " + stringResource(it) }.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    sm?.let { SignalBar(it) }
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        s.distanceM?.let { Tag("≈ " + RadioMath.formatDistance(it), MaterialTheme.colorScheme.primary) }
                        s.peak?.let { Tag(stringResource(R.string.locate_peak, it.roundToInt()), MaterialTheme.colorScheme.secondary) }
                        Tag(stringResource(R.string.locate_samples, s.sampleCount), MaterialTheme.colorScheme.outline)
                        if (s.lastSampleMs > 0) Tag(formatAge(now - s.lastSampleMs), MaterialTheme.colorScheme.outline)
                    }
                    Sparkline(s.history, minV = (s.history.minOrNull()?.toFloat() ?: -100f) - 3f, maxV = (s.history.maxOrNull()?.toFloat() ?: -30f) + 3f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = s.sound, onClick = { loc.setSound(!s.sound) },
                            label = { Text(stringResource(R.string.locate_sound)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.VolumeUp, null, Modifier.size(18.dp)) },
                        )
                        FilterChip(
                            selected = s.vibration, onClick = { loc.setVibration(!s.vibration) },
                            label = { Text(stringResource(R.string.locate_vibration)) },
                            leadingIcon = { Icon(Icons.Outlined.Vibration, null, Modifier.size(18.dp)) },
                        )
                    }
                    if (s.vibration) {
                        Text(
                            stringResource(R.string.locate_vibration_hint), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        )
                    }
                    if (t.kind == SourceKind.WIFI) Text(stringResource(R.string.locate_wifi_hint), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { DirectionCard(loc, s) }
        item { Sphere3DCard(loc, s) }
        item { GeoCard(loc, s) }
    }
}

private fun trend(h: List<Double>): Int? {
    if (h.size < 12) return null
    val recent = h.takeLast(5).average()
    val before = h.dropLast(5).takeLast(7).average()
    return when {
        recent - before > 2.0 -> R.string.trend_warmer
        before - recent > 2.0 -> R.string.trend_colder
        else -> null
    }
}

@Composable
private fun DirectionCard(loc: LocatorControls, s: LocatorState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.dir_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.dir_howto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!s.compassAvailable) {
                Spacer(Modifier.height(8.dp))
                MessageCard(stringResource(R.string.dir_no_compass))
            } else {
                if (s.sweeping || s.bearing == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.hold_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    HoldPhoneIllustration()
                    Text(stringResource(R.string.hold_text), style = MaterialTheme.typography.bodySmall)
                }
                DirectionDial(s)
                DirectionText(s)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { loc.setSweeping(!s.sweeping) }, enabled = s.compassAvailable) {
                    Text(stringResource(if (s.sweeping) R.string.dir_stop else R.string.dir_start))
                }
                OutlinedButton(onClick = { loc.resetSweep() }) { Text(stringResource(R.string.action_reset)) }
            }
        }
    }
}

@Composable
private fun DirectionText(s: LocatorState) {
    Column {
        val b = s.bearing
        val h = s.heading
        if (b != null) {
            Text(
                stringResource(R.string.dir_result, b.bearingDeg.roundToInt(), RadioMath.compassPoint(b.bearingDeg), (b.confidence * 100).roundToInt(), b.spreadDb.roundToInt()),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (h != null) {
                val rel = RadioMath.norm180(b.bearingDeg - h)
                Text(
                    when {
                        abs(rel) < 15 -> stringResource(R.string.dir_ahead)
                        rel > 0 -> stringResource(R.string.dir_turn_right, rel.roundToInt())
                        else -> stringResource(R.string.dir_turn_left, (-rel).roundToInt())
                    },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
            }
        } else if (s.sweeping) {
            val covered = s.bins.count { it != null } * 10
            Text(stringResource(R.string.dir_progress, covered), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun DirectionDial(s: LocatorState) {
    val cs = MaterialTheme.colorScheme
    val textColor = cs.onSurfaceVariant.toArgb()
    val heading = s.heading ?: 0f
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).padding(20.dp)) {
        val c = center
        val r = size.minDimension / 2
        drawCircle(cs.outlineVariant, r, c, style = Stroke(1.5.dp.toPx()))
        drawCircle(cs.outlineVariant, r * 0.5f, c, style = Stroke(1.dp.toPx()))
        // Sectors: length shows the mean signal strength measured while facing that direction.
        val values = s.bins.filterNotNull()
        if (values.isNotEmpty()) {
            val mn = values.min()
            val span = (values.max() - mn).coerceAtLeast(1.0)
            s.bins.forEachIndexed { i, v ->
                if (v == null) return@forEachIndexed
                val frac = (((v - mn) / span) * 0.75 + 0.25).toFloat()
                drawArc(
                    color = signalColor(v).copy(alpha = 0.75f),
                    startAngle = i * 10f - heading - 90f,
                    sweepAngle = 9f,
                    useCenter = true,
                    topLeft = Offset(c.x - r * frac, c.y - r * frac),
                    size = Size(2 * r * frac, 2 * r * frac),
                )
            }
        }
        // Compass labels, rotated with the world (the top of the dial is where the phone points).
        val paint = Paint().apply { color = textColor; textSize = 13.sp.toPx(); textAlign = Paint.Align.CENTER; isAntiAlias = true; isFakeBoldText = true }
        listOf("N" to 0.0, "E" to 90.0, "S" to 180.0, "W" to 270.0).forEach { (label, deg) ->
            val a = Math.toRadians(deg - heading)
            val p = Offset(c.x + (r + 12.dp.toPx()) * sin(a).toFloat(), c.y - (r + 12.dp.toPx()) * cos(a).toFloat())
            drawContext.canvas.nativeCanvas.drawText(label, p.x, p.y + 5.dp.toPx(), paint)
        }
        // Estimated direction to the source.
        s.bearing?.let { b ->
            rotate((b.bearingDeg - heading).toFloat(), c) {
                drawLine(cs.primary, c, Offset(c.x, c.y - r * 0.92f), 6.dp.toPx(), StrokeCap.Round)
                val head = Path().apply {
                    moveTo(c.x, c.y - r)
                    lineTo(c.x - 12.dp.toPx(), c.y - r + 22.dp.toPx())
                    lineTo(c.x + 12.dp.toPx(), c.y - r + 22.dp.toPx())
                    close()
                }
                drawPath(head, cs.primary)
            }
        }
        // Phone heading marker (always at the top).
        val marker = Path().apply {
            moveTo(c.x, c.y - r - 2.dp.toPx())
            lineTo(c.x - 7.dp.toPx(), c.y - r - 14.dp.toPx())
            lineTo(c.x + 7.dp.toPx(), c.y - r - 14.dp.toPx())
            close()
        }
        drawPath(marker, cs.onSurface)
        drawCircle(Accent, 6.dp.toPx(), c)
    }
}

@Composable
private fun GeoCard(loc: LocatorControls, s: LocatorState) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.geo_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.geo_howto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { loc.setGeoRecording(!s.geoRecording) }) {
                    Text(stringResource(if (s.geoRecording) R.string.geo_stop else R.string.geo_start))
                }
                OutlinedButton(onClick = { loc.resetGeo() }) { Text(stringResource(R.string.action_reset)) }
            }
            s.myLocation?.let { InfoRow(stringResource(R.string.label_my_position), "%.6f, %.6f (± %.0f m)".format(it.lat, it.lon, it.accuracy)) }
            if (s.geoRecording || s.geoSamples > 0) InfoRow(stringResource(R.string.geo_points), s.geoSamples.toString())
            val e: GeoEstimate? = s.geoEstimate
            if (e != null) {
                SectionTitle(stringResource(R.string.geo_estimate))
                InfoRow(stringResource(R.string.label_coordinates), "%.6f, %.6f".format(e.lat, e.lon))
                InfoRow(stringResource(R.string.label_accuracy), "± " + RadioMath.formatDistance(e.radiusM))
                InfoRow(
                    stringResource(R.string.geo_method),
                    stringResource(if (e.method == GeoEstimate.Method.MODEL) R.string.geo_method_model else R.string.geo_method_centroid),
                )
                InfoRow(stringResource(R.string.geo_walked), RadioMath.formatDistance(e.walkExtentM))
                s.myLocation?.let { me ->
                    val res = FloatArray(2)
                    Location.distanceBetween(me.lat, me.lon, e.lat, e.lon, res)
                    InfoRow(
                        stringResource(R.string.geo_from_here),
                        "${RadioMath.formatDistance(res[0].toDouble())} · ${RadioMath.norm360(res[1].toDouble()).roundToInt()}° ${RadioMath.compassPoint(res[1].toDouble())}",
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    val label = Uri.encode(s.target?.label ?: "Signal")
                    val uri = "geo:${e.lat},${e.lon}?q=${e.lat},${e.lon}($label)".toUri()
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: android.content.ActivityNotFoundException) {
                    }
                }) {
                    Icon(Icons.Filled.Map, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.geo_open_map))
                }
            } else if (s.geoRecording) {
                Text(stringResource(R.string.geo_need_more), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
