package com.claudesk.companion.pointer

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScrollMapperTest {
    private val notch = ScrollMapper.DP_PER_NOTCH

    @Test
    fun `dragging up is a positive wheel, right is a positive pan`() {
        val m = ScrollMapper()
        assertNull(m.drag(0L, 0f, -notch * 3)) // the first move starts the pacer
        assertEquals(ScrollMapper.Scroll(wheel = 3, pan = 0), m.drag(20_000_000L, 0f, 0f))
        assertEquals(ScrollMapper.Scroll(wheel = 0, pan = 2), m.drag(40_000_000L, notch * 2, 0f))
        assertEquals(ScrollMapper.Scroll(wheel = -1, pan = 0), m.drag(60_000_000L, 0f, notch))
    }

    @Test
    fun `small moves add up to a notch`() {
        val m = ScrollMapper()
        var wheel = 0
        var t = 0L
        repeat(32) {
            m.drag(t, 0f, -notch / 8)?.let { wheel += it.wheel }
            t += 8_333_333L
        }
        assertEquals(4, wheel)
    }

    @Test
    fun `paced like the pointer`() {
        val m = ScrollMapper()
        var reports = 0
        var t = 0L
        repeat(121) {
            if (m.drag(t, 0f, -notch) != null) reports++
            t += 8_333_333L // 120 Hz touch events, a notch each
        }
        assertEquals(true, reports in 95..101, "$reports reports")
    }
}
