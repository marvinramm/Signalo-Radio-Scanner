package app.signalo.ui.screens

import kotlin.math.sqrt
import kotlin.math.cos
import app.signalo.locator.aimTolerance
import app.signalo.locator.LocatorControls
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.signalo.R
import app.signalo.locator.LocatorState
import app.signalo.locator.SourceKind
import app.signalo.locator.isHere
import app.signalo.locator.signalLevel
import app.signalo.ui.theme.Accent
import app.signalo.util.RadioMath
import kotlin.math.abs
import kotlin.math.roundToInt

private val Found = Color(0xFF16A34A)

/**
 * Large "precision finding" view: one big arrow to the source, the distance in large type,
 * and the card turns green while the phone points at the source or the source is right here.
 */
@Composable
fun PrecisionCard(s: LocatorState, fresh: Boolean, loc: LocatorControls? = null) {
    val t = s.target ?: return
    val sm = s.smoothed
    val d = s.direction
    val h = s.heading
    val rel = if (d != null && h != null) RadioMath.norm180(d.azimuthDeg - h) else null
    val el = d?.elevationDeg
    val here = fresh && isHere(s)
    val aligned = fresh && rel != null && abs(rel) < aimTolerance(d!!)
    val bg by animateColorAsState(
        if (here || aligned) Found else MaterialTheme.colorScheme.surfaceContainerHigh, tween(350), label = "bg",
    )
    val fg = if (here || aligned) Color.White else MaterialTheme.colorScheme.onSurface
    val sub = if (here || aligned) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = bg)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when {
                    !fresh -> stringResource(R.string.locate_no_signal)
                    here -> stringResource(R.string.prec_here)
                    rel == null -> stringResource(if (s.compassAvailable) R.string.prec_turn else R.string.prec_move)
                    el != null && el > 50 -> stringResource(R.string.prec_above)
                    el != null && el < -50 -> stringResource(R.string.prec_below)
                    aligned -> stringResource(R.string.prec_ahead)
                    abs(rel) > 135 -> stringResource(R.string.prec_behind)
                    rel > 0 -> stringResource(R.string.prec_right)
                    else -> stringResource(R.string.prec_left)
                },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = fg,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            PrecisionGlyph(here, fresh, rel, el, d?.uncertaintyDeg, fg, sm?.let { signalLevel(it, t.kind) } ?: 0.0)
            Spacer(Modifier.height(4.dp))
            val dist = s.distanceM
            Text(
                when {
                    dist != null && t.kind != SourceKind.CELL -> RadioMath.formatDistance(dist)
                    dist != null -> "≈ " + RadioMath.formatDistance(dist)
                    sm != null -> "${sm.roundToInt()} dBm"
                    else -> "–"
                },
                fontSize = 56.sp, fontWeight = FontWeight.Bold, color = fg,
            )
            Text(
                listOfNotNull(
                    if (dist != null && sm != null) "${sm.roundToInt()} dBm" else null,
                    rel?.let { stringResource(R.string.prec_degrees, abs(it).roundToInt()) },
                    d?.let { "±${it.uncertaintyDeg.roundToInt()}°" },
                ).joinToString("  ·  "),
                style = MaterialTheme.typography.bodyMedium, color = sub,
            )
            el?.takeIf { abs(it) > 20 }?.let {
                Text(elevationText(it), style = MaterialTheme.typography.titleSmall, color = fg)
            }
            // Each further turn averages more packets: the error shrinks by about √2.
            d?.uncertaintyDeg?.takeIf { it > 12 && fresh && !here }?.let { u ->
                Text(
                    stringResource(R.string.prec_more_turn, u.roundToInt(), (u / sqrt(2.0)).roundToInt()),
                    style = MaterialTheme.typography.bodySmall, color = sub, textAlign = TextAlign.Center,
                )
            }
            s.holdAdvice?.takeIf { it.worthIt() }?.let {
                Text(
                    stringResource(R.string.hold_better, holdName(it.best), it.gainDb.roundToInt()),
                    style = MaterialTheme.typography.titleSmall, color = fg, textAlign = TextAlign.Center,
                )
            }
            if (loc != null && s.compassAvailable) {
                Spacer(Modifier.height(6.dp))
                FilterChip(
                    selected = s.scan3d, onClick = { loc.setScan3d(!s.scan3d) },
                    label = { Text(stringResource(if (s.scan3d) R.string.prec_3d_on else R.string.prec_3d_off)) },
                    leadingIcon = { Icon(Icons.Filled.ViewInAr, null, Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(labelColor = fg, iconColor = fg),
                )
            }
        }
    }
}

/** The arrow, a check mark when arrived, or pulsing rings while the direction is still unknown. */
@Composable
private fun PrecisionGlyph(here: Boolean, fresh: Boolean, rel: Double?, el: Double?, uncDeg: Double?, color: Color, level: Double) {
    // Unwrap the angle so the arrow takes the short way round instead of spinning from 179° to -179°.
    val unwrapped = remember { FloatArray(1) }
    if (rel != null) unwrapped[0] += RadioMath.norm180(rel - unwrapped[0]).toFloat()
    val angle by animateFloatAsState(unwrapped[0], spring(dampingRatio = 0.8f, stiffness = 120f), label = "arrow")
    val pulse = rememberInfiniteTransition(label = "pulse")
    val phase by pulse.animateFloat(
        0f, 1f, infiniteRepeatable(tween((1600 - 1100 * level).toInt().coerceAtLeast(400), easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Canvas(Modifier.fillMaxWidth(0.62f).aspectRatio(1f)) {
        when {
            here -> drawCheck(color)
            rel != null && fresh -> {
                // Uncertainty as a faint fan behind the arrow.
                if (uncDeg != null) {
                    val r = size.minDimension * 0.5f
                    rotate(angle, center) {
                        drawArc(
                            color.copy(alpha = 0.14f), -90f - uncDeg.toFloat(), 2 * uncDeg.toFloat(), true,
                            Offset(center.x - r, center.y - r), Size(2 * r, 2 * r),
                        )
                    }
                }
                // Up/down: the arrow tilts away (shorter) and a chevron shows the way.
                val tilt = el?.let { cos(Math.toRadians(it.coerceIn(-70.0, 70.0))).toFloat() } ?: 1f
                rotate(angle, center) { scale(1f, tilt, center) { drawArrow(color) } }
                if (el != null) drawElevation(color, el)
            }
            else -> drawRings(color, phase, fresh)
        }
    }
}

private fun DrawScope.drawArrow(color: Color) {
    val w = size.minDimension
    val c = center
    val p = Path().apply {
        moveTo(c.x, c.y - w * 0.44f)
        lineTo(c.x + w * 0.30f, c.y - w * 0.08f)
        lineTo(c.x + w * 0.11f, c.y - w * 0.08f)
        lineTo(c.x + w * 0.11f, c.y + w * 0.40f)
        lineTo(c.x - w * 0.11f, c.y + w * 0.40f)
        lineTo(c.x - w * 0.11f, c.y - w * 0.08f)
        lineTo(c.x - w * 0.30f, c.y - w * 0.08f)
        close()
    }
    drawPath(p, color)
    drawPath(p, color, style = Stroke(w * 0.05f, join = StrokeJoin.Round))
}

/** Elevation scale at the right edge, like a spirit level: middle = level with you, top = straight up. */
private fun DrawScope.drawElevation(color: Color, el: Double) {
    val w = size.minDimension
    val x = size.width - w * 0.02f
    val top = size.height * 0.1f
    val bottom = size.height * 0.9f
    val mid = (top + bottom) / 2
    drawLine(color.copy(alpha = 0.3f), Offset(x, top), Offset(x, bottom), w * 0.015f, StrokeCap.Round)
    drawLine(color.copy(alpha = 0.5f), Offset(x - w * 0.03f, mid), Offset(x + w * 0.03f, mid), w * 0.012f, StrokeCap.Round)
    val y = mid - (el.coerceIn(-90.0, 90.0) / 90.0).toFloat() * (mid - top)
    drawCircle(color, w * 0.035f, Offset(x, y))
}

private fun DrawScope.drawCheck(color: Color) {
    val w = size.minDimension
    drawCircle(color.copy(alpha = 0.18f), w * 0.46f)
    val p = Path().apply {
        moveTo(center.x - w * 0.20f, center.y + w * 0.01f)
        lineTo(center.x - w * 0.05f, center.y + w * 0.16f)
        lineTo(center.x + w * 0.22f, center.y - w * 0.14f)
    }
    drawPath(p, color, style = Stroke(w * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawRings(color: Color, phase: Float, fresh: Boolean) {
    val r = size.minDimension / 2
    if (fresh) {
        for (k in 0 until 3) {
            val f = (phase + k / 3f) % 1f
            drawCircle(color.copy(alpha = (1f - f) * 0.5f), r * (0.25f + 0.75f * f), style = Stroke(3.dp.toPx()))
        }
    } else {
        drawCircle(color.copy(alpha = 0.25f), r * 0.9f, style = Stroke(3.dp.toPx()))
    }
    drawCircle(Accent, r * 0.1f)
}

/**
 * Top view of a person holding the phone flat in front of the chest and turning on the spot.
 * The figure rotates slowly; the body shields the signal from behind.
 */
@Composable
fun HoldPhoneIllustration(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val turn = rememberInfiniteTransition(label = "turn")
    val deg by turn.animateFloat(0f, 360f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "deg")
    Canvas(modifier.fillMaxWidth().height(150.dp)) {
        val c = center
        val u = size.height / 10f
        // Circular "turn" arrow around the person.
        val ring = u * 4.2f
        drawArc(
            cs.primary.copy(alpha = 0.6f), startAngle = 200f, sweepAngle = 300f, useCenter = false,
            topLeft = Offset(c.x - ring, c.y - ring), size = Size(2 * ring, 2 * ring),
            style = Stroke(u * 0.28f, cap = StrokeCap.Round),
        )
        val tip = Offset(c.x + ring * kotlin.math.cos(Math.toRadians(140.0)).toFloat(), c.y + ring * kotlin.math.sin(Math.toRadians(140.0)).toFloat())
        rotate(-40f, tip) { // along the circle's tangent at the end of the arc
            val head = Path().apply {
                moveTo(tip.x, tip.y - u * 0.7f)
                lineTo(tip.x - u * 0.55f, tip.y + u * 0.35f)
                lineTo(tip.x + u * 0.55f, tip.y + u * 0.35f)
                close()
            }
            drawPath(head, cs.primary.copy(alpha = 0.6f))
        }
        rotate(deg, c) {
            // Waves in front of the phone.
            for (k in 1..3) {
                val rr = u * (1.2f + 0.8f * k)
                drawArc(
                    cs.tertiary.copy(alpha = 0.9f - 0.25f * k), 240f, 60f, false,
                    Offset(c.x - rr, c.y - u * 2.6f - rr), Size(2 * rr, 2 * rr), style = Stroke(u * 0.18f, cap = StrokeCap.Round),
                )
            }
            // Shoulders and head (seen from above).
            drawOval(cs.secondaryContainer, Offset(c.x - u * 2.4f, c.y - u * 0.9f), Size(u * 4.8f, u * 1.9f))
            drawCircle(cs.secondary, u * 0.95f, Offset(c.x, c.y - u * 0.1f))
            // Arms forward to the phone.
            val arm = cs.secondary.copy(alpha = 0.55f)
            drawLine(arm, Offset(c.x - u * 2.0f, c.y - u * 0.3f), Offset(c.x - u * 0.45f, c.y - u * 1.8f), u * 0.42f, StrokeCap.Round)
            drawLine(arm, Offset(c.x + u * 2.0f, c.y - u * 0.3f), Offset(c.x + u * 0.45f, c.y - u * 1.8f), u * 0.42f, StrokeCap.Round)
            // The phone, flat, top pointing away from the body.
            drawRoundRect(cs.onSurface, Offset(c.x - u * 0.55f, c.y - u * 3.5f), Size(u * 1.1f, u * 1.9f), CornerRadius(u * 0.2f))
            drawCircle(Accent, u * 0.16f, Offset(c.x, c.y - u * 3.25f))
        }
    }
}
