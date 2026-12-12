package com.claudesk.companion.pointer

import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OneEuroFilterTest {
    private val dt = 1f / 120f

    @Test
    fun `the first value passes through, a constant stays put`() {
        val f = OneEuroFilter()
        assertEquals(5f, f.filter(5f, dt))
        repeat(100) { assertEquals(5f, f.filter(5f, dt), 1e-4f) }
    }

    @Test
    fun `slow jitter is smoothed`() {
        val f = OneEuroFilter()
        f.reset(0f)
        var raw = 0f
        var out = 0f
        var last = 0f
        var prevRaw = 0f
        repeat(240) { i ->
            val x = if (i % 2 == 0) 0.6f else -0.6f // ±0.6 dp sensor noise on a resting finger
            raw += abs(x - prevRaw)
            prevRaw = x
            val y = f.filter(x, dt)
            out += abs(y - last)
            last = y
        }
        assertTrue(out < raw * 0.35f, "jitter path $out vs raw $raw")
    }

    @Test
    fun `a fast move has little lag, and a stop settles within tens of ms`() {
        val f = OneEuroFilter()
        f.reset(0f)
        var x = 0f
        var y = 0f
        repeat(30) {
            // 0.25 s at 1000 dp/s
            x += 1000f * dt
            y = f.filter(x, dt)
        }
        assertTrue(x - y < 25f, "lag ${x - y} dp at 1000 dp/s")
        repeat(10) { y = f.filter(x, dt) } // 83 ms after the stop
        assertTrue(x - y < 1f, "still ${x - y} dp behind 83 ms after the stop")
    }

    @Test
    fun `a slow smooth move is followed`() {
        val f = OneEuroFilter()
        f.reset(0f)
        var y = 0f
        var x = 0f
        repeat(240) { i ->
            x = 20f * sin(i * dt * 2f) // a gentle sweep
            y = f.filter(x, dt)
        }
        assertTrue(abs(x - y) < 3f, "off by ${abs(x - y)} dp")
    }
}
