package com.claudesk.companion.pointer

import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Trackpad position control (spec revision R1–R2): the pointer follows the finger and stops when it stops. */
class PointerMotionTest {
    private val hz60 = 16_666_667L
    private val hz120 = 8_333_333L

    /** Drives one touch: [path] gives the finger's position (dp) for each frame index; returns every report. */
    private fun run(
        frameNanos: Long,
        frames: Int,
        motion: PointerMotion = PointerMotion(TrackpadGain()),
        path: (Int) -> Vec2,
    ): List<Pair<Int, Counts>> {
        val out = mutableListOf<Pair<Int, Counts>>()
        var t = 1_000_000_000L
        for (i in 0..frames) {
            motion.frame(t, path(i))?.let { out += i to it }
            t += frameNanos
        }
        return out
    }

    /** A finger moving right at [dpPerSec], starting past the slop, frame [i] at [hz] frames/s. */
    private fun sweep(
        dpPerSec: Float,
        hz: Float,
    ): (Int) -> Vec2 = { i -> Vec2(if (i == 0) 0f else 10f + dpPerSec * i / hz, 0f) }

    @Test
    fun `the pointer stops when the finger stops`() {
        // Move 0.5 s at 200 dp/s, then hold still for 0.5 s (120 Hz).
        val reports = run(hz120, 120) { i -> if (i == 0) Vec2.ZERO else Vec2(10f + 200f * minOf(i, 60) / 120f, 0f) }
        val afterStop = reports.filter { it.first > 60 + 8 } // more than ~67 ms after the finger stopped
        assertTrue(reports.any { it.first in 1..60 }, "nothing moved while the finger did")
        assertTrue(afterStop.isEmpty(), "still moving after the stop: $afterStop")
    }

    @Test
    fun `a resting finger and a tap move nothing (slop)`() {
        assertTrue(run(hz120, 120) { i -> Vec2(if (i % 2 == 0) 1f else -1f, 0.5f) }.isEmpty())
        assertTrue(run(hz120, 12) { Vec2.ZERO }.isEmpty())
    }

    @Test
    fun `crossing the slop doesn't jump`() {
        // Land, creep to just past the slop, then stop: what moved is the creep after the slop, not the slop itself.
        val reports = run(hz120, 60) { i -> Vec2(minOf(i * 0.25f, SLOP + 1f), 0f) }
        val total = reports.sumOf { it.second.dx }
        assertTrue(total <= (1f * TrackpadGain.COUNTS_PER_DP + 1).toInt(), "moved $total counts for 1 dp past the slop")
    }

    @Test
    fun `slow moves are 1x, fast flicks are boosted`() {
        val slow = run(hz120, 240, path = sweep(30f, 120f)).sumOf { it.second.dx } // 2 s at 30 dp/s = 60 dp
        val fast = run(hz120, 12, path = sweep(1500f, 120f)).sumOf { it.second.dx } // 0.1 s at 1500 dp/s = 150 dp
        val slowPerDp = slow / 60f
        val fastPerDp = fast / 150f
        assertTrue(abs(slowPerDp - TrackpadGain.COUNTS_PER_DP) < 0.3f, "slow: $slowPerDp counts/dp")
        assertTrue(fastPerDp > slowPerDp * 1.4f, "fast $fastPerDp vs slow $slowPerDp counts/dp")
    }

    @Test
    fun `at 60 Hz every frame of a move reports, at 120 Hz about 100 a second`() {
        val n60 = run(hz60, 60, path = sweep(300f, 60f)).size
        val n120 = run(hz120, 120, path = sweep(300f, 120f)).size
        assertTrue(n60 in 55..61, "$n60 reports at 60 Hz")
        assertTrue(n120 in 92..101, "$n120 reports at 120 Hz")
    }

    @Test
    fun `a slow creep still moves (the remainder carries)`() {
        val reports = run(hz120, 360, path = sweep(4f, 120f)) // 3 s at 4 dp/s: a fraction of a count per frame
        assertTrue(reports.isNotEmpty())
        assertEquals(12f * TrackpadGain.COUNTS_PER_DP, reports.sumOf { it.second.dx }.toFloat(), 3f)
        assertTrue(reports.none { it.second.isZero })
    }

    @Test
    fun `speed scales the motion`() {
        val base = run(hz120, 120, path = sweep(100f, 120f)).sumOf { it.second.dx }
        val fast = run(hz120, 120, PointerMotion(TrackpadGain(speed = 2f)), sweep(100f, 120f)).sumOf { it.second.dx }
        assertTrue(abs(fast - base * 2) <= 4, "base $base, ×2 speed $fast")
    }

    @Test
    fun `reports never pass the 8-bit range`() {
        val m = PointerMotion(TrackpadGain(speed = TrackpadGain.MAX_SPEED))
        m.frame(0L, Vec2.ZERO)
        m.frame(1L, Vec2(10f, 10f)) // past the slop
        val big = requireNotNull(m.frame(500_000_000L, Vec2(300f, -300f))) // a 0.5 s frame stall mid-swipe
        assertEquals(127, big.dx)
        assertEquals(-127, big.dy)
    }

    private companion object {
        const val SLOP = PointerMotion.SLOP_DP
    }
}
