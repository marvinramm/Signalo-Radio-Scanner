package app.signalo.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.signalo.R
import app.signalo.locator.Finder3D
import app.signalo.locator.Hold
import app.signalo.locator.HoldAdvice
import app.signalo.locator.LocatorControls
import app.signalo.locator.LocatorState
import app.signalo.ui.signalColor
import app.signalo.ui.theme.Accent
import app.signalo.util.RadioMath
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun holdName(h: Hold): String = stringResource(
    when (h) {
        Hold.FLAT_PORTRAIT -> R.string.hold_flat_portrait
        Hold.FLAT_LANDSCAPE -> R.string.hold_flat_landscape
        Hold.UPRIGHT_PORTRAIT -> R.string.hold_upright_portrait
        Hold.UPRIGHT_LANDSCAPE -> R.string.hold_upright_landscape
    },
)

/** Only worth showing when switching makes a noticeable difference. */
fun HoldAdvice.worthIt(): Boolean = best != current && gainDb >= 3.0

@Composable
fun elevationText(el: Double): String = when {
    el > 20 -> stringResource(R.string.el_above, el.roundToInt())
    el < -20 -> stringResource(R.string.el_below, (-el).roundToInt())
    else -> stringResource(R.string.el_level)
}

/** 3D measuring: a sphere of measured directions around you, the estimated direction and the best way to hold the phone. */
@Composable
fun Sphere3DCard(loc: LocatorControls, s: LocatorState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.s3d_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.s3d_howto), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Sphere(s)
            Text(
                stringResource(R.string.s3d_drag), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val b = s.bearing3d
            if (b != null) {
                Text(
                    stringResource(
                        R.string.s3d_result, b.azimuthDeg.roundToInt(), RadioMath.compassPoint(b.azimuthDeg),
                        elevationText(b.elevationDeg), (b.confidence * 100).roundToInt(),
                    ),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                )
            } else if (s.scan3d) {
                val filled = s.sphere.count { it != null }
                Text(stringResource(R.string.s3d_progress, filled, Finder3D.AZ * Finder3D.EL), style = MaterialTheme.typography.bodyMedium)
            }
            s.pose?.let { Text(stringResource(R.string.hold_now, holdName(it.hold)), style = MaterialTheme.typography.bodySmall) }
            HoldAdviceText(s.holdAdvice)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { loc.setScan3d(!s.scan3d) }, enabled = s.compassAvailable) {
                    Text(stringResource(if (s.scan3d) R.string.s3d_stop else R.string.s3d_start))
                }
                OutlinedButton(onClick = { loc.resetSweep() }) { Text(stringResource(R.string.action_reset)) }
            }
        }
    }
}

@Composable
fun HoldAdviceText(a: HoldAdvice?) {
    if (a == null) return
    val text = if (a.worthIt()) {
        stringResource(R.string.hold_better, holdName(a.best), a.gainDb.roundToInt())
    } else if (a.best == a.current) {
        stringResource(R.string.hold_best_now)
    } else {
        return
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Sphere(s: LocatorState) {
    val cs = MaterialTheme.colorScheme
    // View: yaw follows where you face until you drag; pitch = how far we look down onto the sphere.
    var dragYaw by remember { mutableFloatStateOf(Float.NaN) }
    var pitch by remember { mutableFloatStateOf(25f) }
    val yaw = if (dragYaw.isNaN()) s.pose?.facingDeg ?: 0f else dragYaw
    val labelColor = cs.onSurfaceVariant.toArgb()
    val currentYaw by rememberUpdatedState(yaw)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).padding(8.dp).pointerInput(Unit) {
            detectDragGestures { change, d ->
                change.consume()
                dragYaw = currentYaw - d.x * 0.4f
                pitch = (pitch + d.y * 0.4f).coerceIn(-10f, 89f)
            }
        },
    ) {
        val c = center
        val r = size.minDimension / 2 * 0.86f
        val psi = Math.toRadians(yaw.toDouble())
        val phi = Math.toRadians(pitch.toDouble())

        /** World direction (azimuth, elevation) → screen point and depth (> 0 = front half). */
        fun project(azDeg: Double, elDeg: Double, radius: Float = r): Pair<Offset, Double> {
            val az = Math.toRadians(azDeg)
            val el = Math.toRadians(elDeg)
            val e = cos(el) * sin(az)
            val n = cos(el) * cos(az)
            val u = sin(el)
            val right = e * cos(psi) - n * sin(psi)
            val fwd = e * sin(psi) + n * cos(psi)
            val sy = u * cos(phi) + fwd * sin(phi)
            val depth = -fwd * cos(phi) + u * sin(phi)
            return Offset(c.x + (right * radius).toFloat(), c.y - (sy * radius).toFloat()) to depth
        }

        drawCircle(cs.outlineVariant, r, c, style = Stroke(1.5.dp.toPx()))
        // Horizon and two meridians as dotted rings.
        for (az in 0 until 360 step 6) {
            val (p, d) = project(az.toDouble(), 0.0)
            drawCircle(cs.outline.copy(alpha = if (d > 0) 0.7f else 0.25f), 1.4.dp.toPx(), p)
        }
        for (merid in listOf(yaw.toDouble(), yaw + 90.0)) {
            for (el in -84..84 step 6) {
                val (p, d) = project(merid, el.toDouble())
                drawCircle(cs.outline.copy(alpha = if (d > 0) 0.4f else 0.15f), 1.dp.toPx(), p)
                val (q, d2) = project(merid + 180, el.toDouble())
                drawCircle(cs.outline.copy(alpha = if (d2 > 0) 0.4f else 0.15f), 1.dp.toPx(), q)
            }
        }
        // Measured directions, back half first.
        val values = s.sphere.filterNotNull()
        val pts = s.sphere.indices.mapNotNull { i ->
            val v = s.sphere[i] ?: return@mapNotNull null
            val (p, d) = project(Finder3D.centerAz(i), Finder3D.centerEl(i))
            Triple(p, d, v) to cos(Math.toRadians(Finder3D.centerEl(i))).toFloat()
        }.sortedBy { it.first.second }
        if (values.isNotEmpty()) {
            val mn = values.min()
            val span = (values.max() - mn).coerceAtLeast(1.0)
            for ((pt, area) in pts) {
                val (p, d, v) = pt
                val frac = ((v - mn) / span).toFloat()
                val alpha = if (d > 0) 0.95f else 0.35f
                // Smaller dots towards the poles, where the sectors are closer together.
                val size = (4 + 8 * frac) * (0.35f + 0.65f * area) * (0.8f + 0.2f * d.toFloat())
                drawCircle(signalColor(v).copy(alpha = alpha), size.dp.toPx(), p)
            }
        }
        // Compass letters on the horizon.
        val paint = Paint().apply { color = labelColor; textSize = 12.sp.toPx(); textAlign = Paint.Align.CENTER; isAntiAlias = true; isFakeBoldText = true }
        listOf("N" to 0.0, "E" to 90.0, "S" to 180.0, "W" to 270.0).forEach { (label, deg) ->
            val (p, d) = project(deg, 0.0, r * 1.1f)
            paint.alpha = if (d > 0) 255 else 90
            drawContext.canvas.nativeCanvas.drawText(label, p.x, p.y + 4.dp.toPx(), paint)
        }
        // You in the middle.
        drawCircle(cs.secondary, 6.dp.toPx(), c)
        // Where the phone points right now.
        s.pose?.let { p ->
            val (q, d) = project(p.aimAzDeg.toDouble(), p.aimElDeg.toDouble())
            drawLine(cs.onSurface.copy(alpha = 0.5f), c, q, 1.5.dp.toPx())
            drawCircle(cs.onSurface.copy(alpha = if (d > 0) 1f else 0.4f), 7.dp.toPx(), q, style = Stroke(2.dp.toPx()))
        }
        // Estimated direction of the source.
        s.bearing3d?.let { b ->
            val (q, _) = project(b.azimuthDeg, b.elevationDeg, r * 1.02f)
            drawLine(Accent, c, q, 5.dp.toPx(), StrokeCap.Round)
            val dir = (q - c)
            val len = dir.getDistance()
            if (len > 1f) {
                val ux = dir.x / len
                val uy = dir.y / len
                val head = Path().apply {
                    moveTo(q.x + ux * 10.dp.toPx(), q.y + uy * 10.dp.toPx())
                    lineTo(q.x - uy * 8.dp.toPx(), q.y + ux * 8.dp.toPx())
                    lineTo(q.x + uy * 8.dp.toPx(), q.y - ux * 8.dp.toPx())
                    close()
                }
                drawPath(head, Accent)
            }
            drawCircle(Color.Black.copy(alpha = 0.25f), 3.dp.toPx(), q)
        }
    }
}
