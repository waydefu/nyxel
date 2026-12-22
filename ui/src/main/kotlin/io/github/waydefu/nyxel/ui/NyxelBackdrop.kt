package io.github.waydefu.nyxel.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** x and y as a share of the width, so the sky looks the same on every screen; then the radius in dp and the alpha. */
private val stars = listOf(
    Star(0.07f, 0.10f, 0.7f, 0.55f), Star(0.19f, 0.31f, 0.5f, 0.35f), Star(0.33f, 0.07f, 0.6f, 0.40f),
    Star(0.46f, 0.22f, 0.5f, 0.30f), Star(0.58f, 0.05f, 0.9f, 0.60f), Star(0.71f, 0.27f, 0.5f, 0.35f),
    Star(0.88f, 0.12f, 0.7f, 0.50f), Star(0.95f, 0.41f, 0.6f, 0.35f), Star(0.04f, 0.62f, 0.5f, 0.25f),
    Star(0.28f, 0.80f, 0.6f, 0.25f), Star(0.64f, 0.70f, 0.5f, 0.20f), Star(0.92f, 0.95f, 0.7f, 0.25f),
    Star(0.14f, 1.25f, 0.6f, 0.20f), Star(0.77f, 1.45f, 0.6f, 0.20f),
)
private val Silver = Color(0xFFCFC8E8)

private class Star(val x: Float, val y: Float, val radiusDp: Float, val alpha: Float)

/** SPEC §9 atmosphere: violet fog from the top, a few stars, and two hairline arcs like the rim of a dial. */
fun Modifier.nyxelBackdrop(): Modifier = drawWithCache {
    val w = size.width
    val fog = Brush.radialGradient(
        listOf(NyxelColors.Fog, NyxelColors.Fog.copy(alpha = 0f)), center = Offset(w / 2, 0f), radius = maxOf(w * 0.95f, 1f),
    )
    val hairline = Stroke(0.75.dp.toPx())
    onDrawBehind {
        drawRect(NyxelColors.Background)
        drawRect(fog)
        drawCircle(Silver.copy(alpha = 0.10f), radius = w * 0.55f, center = Offset(w * 0.86f, -w * 0.12f), style = hairline)
        drawCircle(Silver.copy(alpha = 0.06f), radius = w * 0.72f, center = Offset(w * 0.86f, -w * 0.12f), style = hairline)
        for (s in stars) drawCircle(Silver.copy(alpha = s.alpha), radius = s.radiusDp.dp.toPx(), center = Offset(s.x * w, s.y * w))
    }
}
