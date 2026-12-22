package io.github.waydefu.nyxel.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** What a [ProgressRing] shows. Each has its own shape, so it can be told without colour and without motion (SPEC §9). */
enum class RingStage {
    /** Filled by the fraction. */
    DOWNLOADING,
    /** Busy, no idea how far: a short turning arc around three dots. */
    UNKNOWN,
    /** Not started: an empty ring in segments. */
    WAITING,
    /** Merging or converting: two halves closing up on each other, arrows pointing inwards. */
    PROCESSING,
    /** A full ring around an arrow into a tray. */
    SAVING,
    /** The reached fraction around a pause sign. */
    PAUSED,
}

private const val SEGMENTS = 8

/** Degrees between the two halves. The open end is where they stand when animations are off. */
private const val GAP_CLOSED = 12f
private const val GAP_OPEN = 44f

/**
 * The ring of SPEC §9. [fraction] counts for DOWNLOADING and PAUSED only. Decorative: the text next to it says the same.
 * Only UNKNOWN and PROCESSING move; with animations off Compose jumps to the target value and asks for no more frames.
 */
@Composable
fun ProgressRing(stage: RingStage, modifier: Modifier = Modifier, fraction: Float = 0f, stroke: Dp = 5.dp) {
    // Progress arrives twice a second; gliding between the steps reads as movement instead of jumps.
    val shown by animateFloatAsState(fraction, tween(500, easing = LinearEasing), label = "ring")
    val motion = when (stage) {
        RingStage.UNKNOWN -> rememberInfiniteTransition(label = "turn")
            .animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "turn")
        RingStage.PROCESSING -> rememberInfiniteTransition(label = "halves")
            .animateFloat(GAP_CLOSED, GAP_OPEN, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "halves")
        else -> null
    }
    Box(
        modifier.drawWithCache {
            val line = Stroke(stroke.toPx(), cap = StrokeCap.Round)
            val topLeft = Offset(line.width / 2, line.width / 2)
            val arc = Size(size.width - line.width, size.height - line.width)
            val still = stage == RingStage.WAITING || stage == RingStage.PAUSED
            val ink = if (still) SolidColor(NyxelColors.Paused)
            else Brush.sweepGradient(NyxelColors.Ring + NyxelColors.Ring.first(), Offset(size.width / 2, size.height / 2))
            val glyph = glyph(stage, size)
            val glyphLine = Stroke(size.minDimension / 16, cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                if (stage != RingStage.WAITING) drawArc(NyxelColors.PanelBorder, 0f, 360f, false, topLeft, arc, style = line)
                // Sweep gradients start at 3 o'clock; turned back so that everything starts at 12.
                rotate(-90f) {
                    when (stage) {
                        RingStage.DOWNLOADING, RingStage.PAUSED ->
                            if (shown > 0f) drawArc(ink, 0f, 360f * shown, false, topLeft, arc, style = line)
                        RingStage.UNKNOWN -> rotate(motion?.value ?: 0f) { drawArc(ink, 0f, 80f, false, topLeft, arc, style = line) }
                        RingStage.WAITING -> {
                            val step = 360f / SEGMENTS
                            for (i in 0 until SEGMENTS) drawArc(ink, step * i + step / 4, step / 2, false, topLeft, arc, style = line)
                        }
                        RingStage.PROCESSING -> {
                            val gap = motion?.value ?: GAP_OPEN
                            drawArc(ink, gap / 2, 180f - gap, false, topLeft, arc, style = line)
                            drawArc(ink, 180f + gap / 2, 180f - gap, false, topLeft, arc, style = line)
                        }
                        RingStage.SAVING -> drawArc(ink, 0f, 360f, false, topLeft, arc, style = line)
                    }
                }
                if (glyph != null) drawPath(glyph, NyxelColors.Text, style = glyphLine)
            }
        },
    )
}

/** The sign in the middle, as lines on a 48 × 48 grid around the centre. */
private fun glyph(stage: RingStage, size: Size): Path? {
    val u = size.minDimension / 48
    val path = Path()
    fun line(vararg xy: Float) {
        for (i in xy.indices step 2) {
            val x = size.width / 2 + xy[i] * u
            val y = size.height / 2 + xy[i + 1] * u
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
    }
    when (stage) {
        RingStage.DOWNLOADING, RingStage.WAITING -> return null
        // Next to no length: the round caps make them dots.
        RingStage.UNKNOWN -> for (x in listOf(-7f, 0f, 7f)) line(x, 0f, x + 0.1f, 0f)
        RingStage.PROCESSING -> {
            line(-10f, -6f, -4f, 0f, -10f, 6f)
            line(10f, -6f, 4f, 0f, 10f, 6f)
        }
        RingStage.SAVING -> {
            line(0f, -11f, 0f, 3f)
            line(-5f, -2f, 0f, 3f, 5f, -2f)
            line(-9f, 4f, -9f, 9f, 9f, 9f, 9f, 4f)
        }
        RingStage.PAUSED -> {
            line(-4f, -7f, -4f, 7f)
            line(4f, -7f, 4f, 7f)
        }
    }
    return path
}
