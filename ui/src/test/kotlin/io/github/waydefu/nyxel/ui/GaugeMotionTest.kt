package io.github.waydefu.nyxel.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GaugeMotionTest {
    private val loading = GaugeInput(fraction = 0.5f, speedBps = 3_000_000, downloading = 1)
    private val merging = GaugeInput(fraction = 1f, finishing = 1)

    /** Runs [seconds] at 60 frames a second; true while it still moves. */
    private fun GaugeMotion.run(seconds: Float): Boolean {
        var moving = true
        repeat((seconds * 60).toInt()) { moving = step(1f / 60) }
        return moving
    }

    @Test fun `with nothing to do it is at rest from the start`() = assertFalse(GaugeMotion().step(0.016f))

    @Test fun `the ring follows the progress and the disc turns while data arrives`() {
        val m = GaugeMotion().apply { aim(loading) }
        val before = m.spin
        assertTrue(m.run(4f))
        assertEquals(12f, m.lit)
        assertEquals(1f, m.power)
        assertTrue(m.spin != before)
        assertEquals(0f, m.tilt)
    }

    @Test fun `more data turns it faster, within bounds`() {
        fun turned(bps: Long) = GaugeMotion().run { aim(loading.copy(speedBps = bps)); run(8f); val a = spin; step(0.05f); (spin - a + 7f) % 6.2831855f }
        val slow = turned(100_000)
        val fast = turned(5_000_000)
        val absurd = turned(Long.MAX_VALUE)
        assertTrue(slow < fast && fast < absurd, "$slow $fast $absurd")
        assertTrue(absurd - 0.7168f < 0.08f)
    }

    @Test fun `it stops drawing when a download stalls, waits or ends`() {
        for (next in listOf(loading.copy(speedBps = 0), GaugeInput(waiting = 1), GaugeInput(finished = 1))) {
            val m = GaugeMotion().apply { aim(loading); run(2f); aim(next) }
            assertFalse(m.run(12f), "$next")
        }
    }

    @Test fun `merging tumbles the hoop, and afterwards it lies flat`() {
        val m = GaugeMotion().apply { aim(loading); run(1f); aim(merging) }
        assertTrue(m.run(3f))
        assertTrue(m.tilt > 0.5f)
        assertEquals(24f, m.lit)
        m.aim(GaugeInput(finished = 1))
        assertFalse(m.run(12f))
        assertEquals(0f, m.tilt)
        assertEquals(0f, m.lit)
    }

    @Test fun `another download under way keeps the hoop down`() {
        val m = GaugeMotion().apply { aim(loading.copy(finishing = 1)) }
        m.run(3f)
        assertEquals(0f, m.tilt)
    }

    @Test fun `it flashes for a finished download, not for the list being loaded`() {
        val m = GaugeMotion().apply { aim(GaugeInput(finished = 40)) }
        assertEquals(0f, m.flash)
        m.aim(merging.copy(finished = 40))
        m.aim(GaugeInput(finished = 41))
        assertEquals(1f, m.flash)
    }

    @Test fun `it flashes too when the count arrives after the work has left the list`() {
        val m = GaugeMotion().apply { aim(merging.copy(finished = 40)) }
        m.run(1f)
        m.aim(GaugeInput(finished = 40))
        m.step(0.03f)
        m.aim(GaugeInput(finished = 41))
        assertEquals(1f, m.flash)
        m.run(12f)
        m.aim(GaugeInput(finished = 42)) // at rest: not a download that ended here
        assertEquals(0f, m.flash)
    }

    @Test fun `without animations it shows the resting pose, and merging still looks different`() {
        val m = GaugeMotion().apply { aim(loading); snap() }
        assertEquals(12f, m.lit)
        m.aim(merging); m.snap()
        assertTrue(m.tilt > 0.5f)
        m.aim(GaugeInput(waiting = 2)); m.snap()
        assertEquals(1f, m.hold)
        assertEquals(0f, m.lit)
        assertFalse(m.step(0.016f))
    }

    @Test fun `a long stall between frames does not make it jump`() {
        val m = GaugeMotion().apply { aim(loading); run(3f) }
        val before = m.spin
        m.step(30f)
        assertTrue((m.spin - before + 6.2831855f) % 6.2831855f < 0.2f)
    }
}
