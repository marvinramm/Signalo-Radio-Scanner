package app.signalo.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import app.signalo.R
import app.signalo.scan.RefCountedScanner
import app.signalo.scan.ScanProblem
import app.signalo.settings.Settings
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Good = Color(0xFF2E7D32)
val Ok = Color(0xFF7CB342)
val Fair = Color(0xFFF9A825)
val Weak = Color(0xFFEF6C00)
val Bad = Color(0xFFC62828)
val Info = Color(0xFF1565C0)

fun signalColor(rssi: Double): Color = when {
    rssi >= -55 -> Good
    rssi >= -67 -> Ok
    rssi >= -75 -> Fair
    rssi >= -85 -> Weak
    else -> Bad
}

/** Keeps [scanner] running while the screen is visible (started) and [enabled]. */
@Composable
fun KeepScanning(scanner: RefCountedScanner, enabled: Boolean) {
    LifecycleStartEffect(scanner, enabled) {
        if (enabled) scanner.acquire()
        onStopOrDispose { if (enabled) scanner.release() }
    }
}

/** Current time, updated every [periodMs], for "seen 5 s ago" labels. */
@Composable
fun rememberNow(periodMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (true) {
            delay(periodMs)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
fun SignalBar(rssi: Double, modifier: Modifier = Modifier) {
    val f = ((rssi + 100) / 70).coerceIn(0.02, 1.0).toFloat()
    Box(
        modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(signalColor(rssi)))
    }
}

@Composable
fun Sparkline(values: List<Number>, modifier: Modifier = Modifier, minV: Float = -100f, maxV: Float = -30f) {
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(56.dp)) {
        // Grid every 20 dB, only where it falls inside the visible range.
        for (db in listOf(-130f, -110f, -90f, -70f, -50f)) {
            if (db <= minV || db >= maxV) continue
            val y = size.height * (1 - ((db - minV) / (maxV - minV)))
            drawLine(grid, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1f)
        }
        if (values.size < 2) return@Canvas
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * size.width / (values.size - 1)
            val y = size.height * (1 - ((v.toFloat() - minV) / (maxV - minV)).coerceIn(0f, 1f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx()))
    }
}

@Composable
fun Tag(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
        Text(
            text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            label, Modifier.weight(0.42f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, Modifier.weight(0.58f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

@Composable
fun MessageCard(
    text: String,
    color: Color = Info,
    warning: Boolean = false,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f)), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (warning) Icons.Filled.Warning else Icons.Filled.Info, null, tint = color, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun ProblemCard(problem: ScanProblem?) {
    val text = when (problem) {
        null -> return
        ScanProblem.NO_HARDWARE -> stringResource(R.string.problem_no_hardware)
        ScanProblem.BLUETOOTH_OFF -> stringResource(R.string.problem_bluetooth_off)
        ScanProblem.WIFI_OFF -> stringResource(R.string.problem_wifi_off)
        ScanProblem.PERMISSION -> stringResource(R.string.problem_permission)
        ScanProblem.SCAN_FAILED -> stringResource(R.string.problem_scan_failed)
        ScanProblem.LOCATION_OFF -> stringResource(R.string.problem_location_off)
    }
    MessageCard(text, Bad, warning = true)
}

/** Opens the settings screen; provided by the app root, null in previews and tests without it. */
val LocalOpenSettings = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun SettingsButton() {
    LocalOpenSettings.current?.let { open ->
        IconButton(onClick = open) { Icon(Icons.Outlined.Settings, stringResource(R.string.action_settings)) }
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String, actions: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
        SettingsButton()
    }
}

/** "5 s", "3 min", "2 h" */
fun formatAge(ms: Long): String = when {
    ms < 0 -> "0 s"
    ms < 60_000 -> "${ms / 1000} s"
    ms < 3_600_000 -> "${ms / 60_000} min"
    else -> "${ms / 3_600_000} h"
}

object Export {
    /** Writes a semicolon-separated CSV (opens directly in Excel/LibreOffice) and opens the share sheet. */
    fun shareCsv(context: Context, name: String, header: List<String>, rows: List<List<Any?>>) {
        val sep = if (Settings.current.csvComma) "," else ";"
        val dir = File(context.cacheDir, "export").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "signalo_${name}_$ts.csv")
        file.writeText(
            buildString {
                append('\uFEFF')
                appendLine(header.joinToString(sep))
                rows.forEach { r -> appendLine(r.joinToString(sep) { esc(it, sep) }) }
            },
        )
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
    }

    private fun esc(v: Any?, sep: String): String {
        val s = v?.toString() ?: return ""
        return if (s.any { it == sep[0] || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
}
