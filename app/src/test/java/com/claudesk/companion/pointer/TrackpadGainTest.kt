package com.claudesk.companion.pointer

import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrackpadGainTest {
    private val g = TrackpadGain()

    @Test
    fun `slow moves are 1x, fast moves up to the boost, monotonic between`() {
        assertEquals(1f, g.gainAt(0f))
        assertEquals(1f, g.gainAt(TrackpadGain.SLOW_DP_PER_SEC))
        assertEquals(TrackpadGain.MAX_BOOST, g.gainAt(TrackpadGain.FAST_DP_PER_SEC))
        assertEquals(TrackpadGain.MAX_BOOST, g.gainAt(5_000f))
        var prev = 0f
        var v = 0f
        while (v < 1_200f) {
            val x = g.gainAt(v)
            assertTrue(x >= prev, "gain fell at $v dp/s")
            prev = x
            v += 5f
        }
    }

    @Test
    fun `counts follow the finger's direction, scaled by countsPerDp and speed`() {
        val slow = g.counts(Vec2(3f, -4f), 0.5f) // 10 dp/s: gain 1
        assertEquals(3f * TrackpadGain.COUNTS_PER_DP, slow.x, 1e-4f)
        assertEquals(-4f * TrackpadGain.COUNTS_PER_DP, slow.y, 1e-4f)
        val fast = TrackpadGain(speed = 2f).counts(Vec2(3f, -4f), 0.5f)
        assertTrue(abs(fast.x - slow.x * 2f) < 1e-4f)
    }

    @Test
    fun `no time, no motion`() {
        assertEquals(Vec2.ZERO, g.counts(Vec2(10f, 0f), 0f))
    }
}
