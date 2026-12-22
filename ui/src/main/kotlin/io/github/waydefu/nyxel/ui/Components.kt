package io.github.waydefu.nyxel.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** SPEC §9: touch targets are at least 44 dp; Android asks for 48. */
val MinTouch = 48.dp

/** SPEC §9: field names in Chinese with the English in italics, e.g. 「字幕 *Subtitle*」. */
@Composable
fun BilingualText(
    zh: String,
    en: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = Color.Unspecified,
) = Text(
    buildAnnotatedString {
        append(zh)
        append(' ')
        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = NyxelColors.TextMuted)) { append(en) }
    },
    style = style,
    color = color,
    modifier = modifier,
)

/** The gold (by default) four-point star of SPEC §9. Decorative. */
@Composable
fun FourPointStar(modifier: Modifier = Modifier, color: Color = NyxelColors.Star) = Canvas(modifier) {
    val r = size.minDimension / 2
    val k = r * 0.25f
    val path = Path().apply {
        moveTo(center.x, center.y - r)
        lineTo(center.x + k, center.y - k); lineTo(center.x + r, center.y); lineTo(center.x + k, center.y + k)
        lineTo(center.x, center.y + r); lineTo(center.x - k, center.y + k); lineTo(center.x - r, center.y)
        lineTo(center.x - k, center.y - k)
        close()
    }
    drawPath(path, color)
}

/** The one main action of a screen: white on the main gradient, the only place SPEC §9 allows white text. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) =
    PillButton(onClick, modifier.background(NyxelColors.MainGradient, CircleShape), enabled, busy, Color.White) { Text(text, color = Color.White) }

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) =
    PillButton(onClick, modifier.border(1.dp, NyxelColors.PanelBorder, CircleShape), enabled, busy, NyxelColors.Text) { Text(text, color = NyxelColors.Text) }

@Composable
private fun PillButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    busy: Boolean,
    tint: Color,
    label: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.alpha(if (enabled || busy) 1f else 0.5f).then(modifier).clip(CircleShape)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .heightIn(min = MinTouch).padding(PaddingValues(horizontal = 24.dp, vertical = 10.dp)),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = tint, strokeWidth = 2.dp)
        label()
    }
}

/**
 * Gradient ring of SPEC §9. [fraction] null means "busy, no idea how far": a short arc turns. Decorative: the text next to
 * it says the same.
 */
@Composable
fun ProgressRing(fraction: Float?, modifier: Modifier = Modifier, paused: Boolean = false, stroke: Dp = 5.dp) {
    // Progress arrives twice a second; gliding between the steps reads as movement instead of jumps.
    val shown by animateFloatAsState(fraction ?: 0f, tween(500, easing = LinearEasing), label = "ring")
    val turn = if (fraction == null) {
        rememberInfiniteTransition(label = "ring").animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "turn")
    } else {
        null
    }
    Box(
        modifier.drawWithCache {
            val line = Stroke(stroke.toPx(), cap = StrokeCap.Round)
            val topLeft = Offset(line.width / 2, line.width / 2)
            val arc = Size(size.width - line.width, size.height - line.width)
            val sweep = Brush.sweepGradient(NyxelColors.Ring + NyxelColors.Ring.first(), Offset(size.width / 2, size.height / 2))
            onDrawBehind {
                drawArc(NyxelColors.PanelBorder, 0f, 360f, false, topLeft, arc, style = line)
                val degrees = if (turn != null) 80f else 360f * shown
                // Sweep gradients start at 3 o'clock; turned back so that the arc starts at 12.
                if (degrees > 0f) rotate(-90f + (turn?.value ?: 0f)) {
                    if (paused) drawArc(NyxelColors.Paused, 0f, degrees, false, topLeft, arc, style = line)
                    else drawArc(sweep, 0f, degrees, false, topLeft, arc, style = line)
                }
            }
        },
    )
}

/** A grey box where something is about to appear, breathing slowly so that it does not look like the final state. */
@Composable
fun Placeholder(modifier: Modifier = Modifier, corner: Dp = 4.dp) {
    val alpha = rememberInfiniteTransition(label = "placeholder")
        .animateFloat(0.45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    val shape = RoundedCornerShape(corner)
    Box(
        modifier.clip(shape).drawWithCache {
            onDrawBehind { drawRect(NyxelColors.PanelBorder, alpha = alpha.value * 0.6f) }
        },
    )
}
