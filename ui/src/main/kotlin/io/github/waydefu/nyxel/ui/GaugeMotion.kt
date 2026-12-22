package io.github.waydefu.nyxel.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.round

/** What the gauge shows about all downloads together. */
data class GaugeInput(
    /** Mean progress of what is under way, 0..1. */
    val fraction: Float = 0f,
    val speedBps: Long = 0,
    /** Fetching data. */
    val downloading: Int = 0,
    /** Merging, converting, saving. */
    val finishing: Int = 0,
    /** Queued, waiting, paused. */
    val waiting: Int = 0,
    /** Finished so far; one more than last time makes the ring flash. */
    val finished: Int = 0,
)

/**
 * Pose of the 3D gauge (SPEC §9), as springs: a change of [GaugeInput] only moves targets, so it is smooth whenever it
 * comes. Every movement stands for something: the disc turns while data arrives, faster with more of it; the hoop tumbles
 * while files are merged or saved; the ring flashes when one is done. Otherwise it comes to rest and [step] returns false,
 * and then nothing needs drawing. One thread.
 */
class GaugeMotion {
    /** Lit blocks of the ring, 0..[BLOCKS]. */
    var lit = 0f; private set
    /** Turn of the disc in radians, 0..2π. */
    var spin = 0.9f; private set
    var power = 0f; private set
    /** Tilt of the hoop in radians; a multiple of π lies flat. */
    var tilt = 0f; private set
    var flash = 0f; private set
    var hold = 0f; private set
    /** A little sideways lean while work is going on. */
    var yaw = 0f; private set

    private var input = GaugeInput()
    private var spinSpeed = 0f
    private var tiltSpeed = 0f

    /** Work was going on and the gauge has not come to rest since: the count of finished ones can arrive a little later. */
    private var worked = false

    fun aim(next: GaugeInput) {
        if (worked && next.finished > input.finished) flash = 1f
        input = next
        if (busy) worked = true
    }

    private val busy get() = input.downloading + input.finishing > 0
    private val held get() = !busy && input.waiting > 0
    private val tumbling get() = input.finishing > 0 && input.downloading == 0
    private val litTarget get() = if (tumbling) BLOCKS.toFloat() else if (busy || held) input.fraction.coerceIn(0f, 1f) * BLOCKS else 0f
    private val powerTarget get() = if (tumbling || input.speedBps > 0) 1f else if (busy) 0.55f else if (held) 0.15f else 0f
    private val yawTarget get() = if (busy) -0.10f else 0f
    private val holdTarget get() = if (held) 1f else 0f

    /** Radians per second: 0 without data, then slowly up with the speed, so that 100 KB/s and 50 MB/s both read well. */
    private val spinTarget get() = when {
        tumbling -> 0.5f
        input.speedBps <= 0 -> 0f
        else -> (0.35f + 0.16f * ln(1f + input.speedBps / 100_000f)).coerceAtMost(1.5f)
    }

    /** Whether something quick is on, for which 30 frames a second look rough. */
    val quick get() = tumbling || flash > 0f || abs(tiltSpeed) > 0.01f

    /** Advances by [dt] seconds. False once everything rests on its target. */
    fun step(dt: Float): Boolean {
        val d = dt.coerceIn(0f, 0.1f)
        lit = glide(lit, litTarget, d, 5f)
        power = glide(power, powerTarget, d, 3f)
        hold = glide(hold, holdTarget, d, 5f)
        yaw = glide(yaw, yawTarget, d, 3f)
        flash = if (flash < 0.01f) 0f else flash * exp(-2.6f * d)
        spinSpeed = glide(spinSpeed, spinTarget, d, 1.6f)
        spin = (spin + spinSpeed * d) % TURN
        if (tumbling) {
            tiltSpeed = glide(tiltSpeed, 1.9f, d, 2.5f)
            tilt = (tilt + tiltSpeed * d) % TURN
        } else if (tilt != 0f || tiltSpeed != 0f) {
            // Swings on to the next flat position instead of turning back.
            val flat = flatAhead(tilt)
            tilt = glide(tilt, flat, d, 3f)
            tiltSpeed = 0f
            if (tilt == flat) tilt = 0f
        }
        if (settled && !busy) worked = false
        return !settled
    }

    /** Straight to the resting pose, for people who turned animations off. */
    fun snap() {
        lit = litTarget; power = powerTarget; hold = holdTarget; yaw = yawTarget
        // Tumbling is told by the hoop standing up, moving or not.
        tilt = if (tumbling) 1.0f else 0f
        flash = 0f; spinSpeed = 0f; tiltSpeed = 0f
        worked = busy
    }

    private val settled get() = lit == litTarget && power == powerTarget && hold == holdTarget && yaw == yawTarget &&
        flash == 0f && spinSpeed == 0f && spinTarget == 0f && !tumbling && tilt == 0f && tiltSpeed == 0f

    companion object {
        const val BLOCKS = 24
        private const val TURN = (2 * PI).toFloat()
        private const val HALF = PI.toFloat()

        /** Eases towards [to] at [rate] per second and lands on it exactly. */
        private fun glide(from: Float, to: Float, dt: Float, rate: Float): Float {
            val next = to + (from - to) * exp(-rate * dt)
            return if (abs(next - to) < 0.004f) to else next
        }

        private fun flatAhead(tilt: Float): Float {
            val halves = tilt / HALF
            return if (abs(halves - round(halves)) < 0.002f) round(halves) * HALF else (halves.toInt() + 1) * HALF
        }
    }
}
