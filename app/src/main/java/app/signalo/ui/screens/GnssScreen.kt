package app.signalo.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.signalo.AppContainer
import app.signalo.R
import app.signalo.model.GnssFix
import app.signalo.model.Satellite
import app.signalo.scan.ScanProblem
import app.signalo.ui.InfoRow
import app.signalo.ui.KeepScanning
import app.signalo.ui.ProblemCard
import app.signalo.ui.ScreenHeader
import app.signalo.ui.SectionTitle
import app.signalo.ui.Tag
import app.signalo.ui.formatAge
import app.signalo.ui.rememberNow
import kotlin.math.cos
import kotlin.math.sin

fun constellationColor(c: String): Color = when (c) {
    "GPS" -> Color(0xFF2563EB)
    "GLONASS" -> Color(0xFFDC2626)
    "Galileo" -> Color(0xFFD97706)
    "BeiDou" -> Color(0xFF059669)
    "QZSS" -> Color(0xFFDB2777)
    "SBAS" -> Color(0xFF6B7280)
    "NavIC" -> Color(0xFF7C3AED)
    else -> Color.Gray
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GnssScreen(container: AppContainer, enabled: Boolean) {
    val gnss = container.gnss
    KeepScanning(gnss, enabled)
    val sats by gnss.satellites.collectAsStateWithLifecycle()
    val fix by gnss.fix.collectAsStateWithLifecycle()
    val problem by gnss.problem.collectAsStateWithLifecycle()
    GnssContent(sats, fix, if (enabled) problem else null, gnss.hardware)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GnssContent(sats: List<Satellite>, fix: GnssFix?, problem: ScanProblem?, hardware: String?) {
    val now = rememberNow()
    val used = sats.count { it.usedInFix }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ScreenHeader(
                stringResource(R.string.tab_gnss),
                stringResource(R.string.gnss_summary, sats.size, used) + (hardware?.let { " · $it" } ?: ""),
            )
        }
        problem?.let { item { ProblemCard(it) } }
        item {
            Card(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Column(Modifier.padding(12.dp)) {
                        SectionTitle(stringResource(R.string.gnss_position))
                        val f = fix
                        if (f == null) {
                            Text(stringResource(R.string.gnss_waiting), style = MaterialTheme.typography.bodyMedium)
                        } else {
                            InfoRow(stringResource(R.string.label_coordinates), "%.6f, %.6f".format(f.lat, f.lon))
                            InfoRow(stringResource(R.string.label_accuracy), "± %.0f m".format(f.accuracy))
                            f.altitude?.let { InfoRow(stringResource(R.string.label_altitude), "%.0f m".format(it)) }
                            f.speed?.let { InfoRow(stringResource(R.string.label_speed), "%.1f km/h".format(it * 3.6)) }
                            f.bearing?.let { InfoRow(stringResource(R.string.label_course), "%.0f°".format(it)) }
                            InfoRow(stringResource(R.string.label_source), f.provider)
                            InfoRow(stringResource(R.string.label_age), formatAge(now - f.receivedMs))
                        }
                    }
                }
            }
        }
        if (sats.isNotEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        SectionTitle(stringResource(R.string.gnss_sky))
                        SkyPlot(sats)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            sats.groupBy { it.constellation }.forEach { (c, list) ->
                                Tag("$c ${list.count { it.usedInFix }}/${list.size}", constellationColor(c))
                            }
                        }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.gnss_satellites)) }
            items(sats.sortedByDescending { it.cn0 }) { s -> SatRow(s) }
        }
    }
}

@Composable
private fun SatRow(s: Satellite) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(s.constellation, Modifier.weight(0.22f), color = constellationColor(s.constellation), style = MaterialTheme.typography.bodySmall)
        Text("#${s.svid}", Modifier.weight(0.12f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        Text(s.band ?: "", Modifier.weight(0.2f), style = MaterialTheme.typography.bodySmall)
        Text("%.0f dB-Hz".format(s.cn0), Modifier.weight(0.2f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        Text("%.0f° / %.0f°".format(s.elevation, s.azimuth), Modifier.weight(0.2f), style = MaterialTheme.typography.bodySmall)
        Text(if (s.usedInFix) "✓" else "", Modifier.weight(0.06f), color = cs.primary)
    }
}

@Composable
private fun SkyPlot(sats: List<Satellite>) {
    val outline = MaterialTheme.colorScheme.outlineVariant
    val text = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).padding(16.dp)) {
        val r = size.minDimension / 2
        val c = center
        listOf(0f, 30f, 60f).forEach { e -> drawCircle(outline, r * (90 - e) / 90, c, style = Stroke(1.dp.toPx())) }
        drawLine(outline, Offset(c.x - r, c.y), Offset(c.x + r, c.y))
        drawLine(outline, Offset(c.x, c.y - r), Offset(c.x, c.y + r))
        val paint = Paint().apply { color = text; textSize = 12.sp.toPx(); textAlign = Paint.Align.CENTER; isAntiAlias = true }
        val nc = drawContext.canvas.nativeCanvas
        nc.drawText("N", c.x, c.y - r - 4.dp.toPx(), paint)
        nc.drawText("S", c.x, c.y + r + 14.dp.toPx(), paint)
        nc.drawText("E", c.x + r + 8.dp.toPx(), c.y + 4.dp.toPx(), paint)
        nc.drawText("W", c.x - r - 8.dp.toPx(), c.y + 4.dp.toPx(), paint)
        val small = Paint(paint).apply { textSize = 9.sp.toPx() }
        sats.filter { it.elevation >= 0 && (it.cn0 > 0 || it.hasEphemeris) }.forEach { s ->
            val d = r * (90 - s.elevation) / 90
            val a = Math.toRadians(s.azimuth.toDouble())
            val p = Offset(c.x + d * sin(a).toFloat(), c.y - d * cos(a).toFloat())
            val col = constellationColor(s.constellation)
            val radius = (4 + s.cn0 / 8).dp.toPx()
            if (s.usedInFix) drawCircle(col, radius, p) else drawCircle(col, radius, p, style = Stroke(2.dp.toPx()))
            nc.drawText(s.svid.toString(), p.x, p.y - radius - 2, small)
        }
    }
}
