package io.github.waydefu.nyxel.ui

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/** Width to height of the gauge. */
const val GAUGE_ASPECT = 4f / 3f

/**
 * The brand's black hole as a 3D instrument (SPEC §9): the ring of blocks fills with the progress, the disc turns while data
 * arrives, the hoop tumbles while files are merged or saved. Decorative: the numbers next to it say the same.
 *
 * Drawn by one shader on the GPU, at most [SHARP] px per dp, and only while [GaugeMotion] says that something moves. If the
 * shader does not compile there is a plain [ProgressRing] in its place.
 */
@Composable
fun Gauge3d(input: GaugeInput, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val shaders = remember { GaugeShaders.load { resources.openRawResource(R.raw.gauge).bufferedReader().use { it.readText() } } }
    if (shaders == null) {
        val stage = if (input.downloading + input.finishing > 0) RingStage.DOWNLOADING else RingStage.WAITING
        Box(modifier.aspectRatio(GAUGE_ASPECT), Alignment.Center) {
            ProgressRing(stage, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true), input.fraction)
        }
        return
    }
    val motion = remember { GaugeMotion().apply { aim(input); snap() } }
    val frame = remember { mutableIntStateOf(0) }
    val current by rememberUpdatedState(input)
    val moving = remember { booleanArrayOf(false) }
    LaunchedEffect(motion) {
        var last = 0L
        snapshotFlow { current }.collectLatest { next ->
            motion.aim(next)
            moving[0] = true
            do {
                // Asked on every pass: people can turn animations off while a long merge is running.
                if (!ValueAnimator.areAnimatorsEnabled()) {
                    motion.snap()
                    moving[0] = false
                    frame.intValue++
                    break
                }
                val now = withFrameNanos { it }
                val since = (now - last) / 1e9f
                // The turning disc needs no more than 30 frames a second, whatever the display does.
                if (since < if (motion.quick) 0.012f else 0.028f) continue
                moving[0] = motion.step(if (last == 0L || since > 0.25f) 0.016f else since)
                last = now
                frame.intValue++
            } while (moving[0])
        }
    }
    val scale = (LocalDensity.current.density / SHARP).coerceAtLeast(1f)
    Box(modifier.aspectRatio(GAUGE_ASPECT)) {
        Spacer(
            Modifier
                // Its own layer, so that scrolling or a changed number next to it does not run the shader again; smaller than it is
                // shown on very dense screens, where nobody sees the difference and the GPU has a third of the work.
                .layout { measurable, constraints ->
                    val w = constraints.maxWidth
                    val h = constraints.maxHeight
                    val p = measurable.measure(Constraints.fixed((w / scale).roundToInt(), (h / scale).roundToInt()))
                    layout(w, h) {
                        p.placeWithLayer(0, 0) {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0f)
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                    }
                }
                .drawBehind {
                    frame.intValue // read here: a new frame only redraws
                    val shader = if (moving[0]) shaders.moving else shaders.still
                    shader.setFloatUniform("uRes", size.width, size.height)
                    shader.setFloatUniform("uLit", motion.lit)
                    shader.setFloatUniform("uSpin", motion.spin)
                    shader.setFloatUniform("uPower", motion.power)
                    shader.setFloatUniform("uTilt", motion.tilt)
                    shader.setFloatUniform("uFlash", motion.flash)
                    shader.setFloatUniform("uHold", motion.hold)
                    shader.setFloatUniform("uCam", 0.92f, motion.yaw)
                    drawRect(ShaderBrush(shader))
                },
        )
    }
}

/**
 * Two samples per pixel while it moves, four for the picture that stays. Android 13 refuses the version with four ("program is
 * too large": it counts every pass of every loop), so there both use two.
 */
private class GaugeShaders(val moving: RuntimeShader, val still: RuntimeShader) {
    companion object {
        fun load(source: () -> String): GaugeShaders? {
            val text = source()
            val moving = compile(text, 2) ?: return null
            return GaugeShaders(moving, compile(text, 4) ?: moving)
        }

        /** Null if it does not compile on this version of Android. */
        private fun compile(text: String, samples: Int): RuntimeShader? = try {
            RuntimeShader("const int SAMPLES = $samples;\n$text")
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

private const val SHARP = 2.25f
