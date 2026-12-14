package app.signalo.ui.screens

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
fun PrecisionCard(s: LocatorState, fresh: Boolean) {
    val t = s.target ?: return
    val sm = s.smoothed
    val b = s.bearing?.takeIf { it.confidence >= 0.15 }
    val h = s.heading
    val rel = if (b != null && h != null) RadioMath.norm180(b.bearingDeg - h) else null
    val here = fresh && isHere(s)
    val aligned = fresh && rel != null && abs(rel) < 15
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
                    abs(rel) < 15 -> stringResource(R.string.prec_ahead)
                    abs(rel) > 135 -> stringResource(R.string.prec_behind)
                    rel > 0 -> stringResource(R.string.prec_right)
                    else -> stringResource(R.string.prec_left)
                },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = fg,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            PrecisionGlyph(here, fresh, rel, fg, sm?.let { signalLevel(it, t.kind) } ?: 0.0)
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
                ).joinToString("  ·  "),
                style = MaterialTheme.typography.bodyMedium, color = sub,
            )
            s.bearing3d?.takeIf { it.confidence >= 0.2 && abs(it.elevationDeg) > 20 }?.let {
                Text(elevationText(it.elevationDeg), style = MaterialTheme.typography.titleSmall, color = fg)
            }
            s.holdAdvice?.takeIf { it.worthIt() }?.let {
                Text(
                    stringResource(R.string.hold_better, holdName(it.best), it.gainDb.roundToInt()),
                    style = MaterialTheme.typography.titleSmall, color = fg, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** The arrow, a check mark when arrived, or pulsing rings while the direction is still unknown. */
@Composable
private fun PrecisionGlyph(here: Boolean, fresh: Boolean, rel: Double?, color: Color, level: Double) {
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
            rel != null && fresh -> rotate(angle, center) { drawArrow(color) }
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
