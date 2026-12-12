package com.claudesk.companion.pointer

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Two-finger scroll (spec revision R4) and the operator's decision P2.verify-human.3 = A. */
class TwoFingerScrollTest {
    private fun at(vararg f: Pair<Long, Vec2>) = mapOf(*f)

    @Test
    fun `the midpoint's movement scrolls`() {
        val s = TwoFingerScroll(at(1L to Vec2(0f, 100f), 2L to Vec2(40f, 100f)))
        assertEquals(Vec2(0f, -30f), s.event(at(1L to Vec2(0f, 70f), 2L to Vec2(40f, 70f))))
        assertEquals(Vec2(10f, 0f), s.event(at(1L to Vec2(10f, 70f), 2L to Vec2(50f, 70f))))
        assertFalse(s.ended)
    }

    @Test
    fun `a third finger landing re-anchors without a jump`() {
        val s = TwoFingerScroll(at(1L to Vec2(0f, 0f), 2L to Vec2(40f, 0f)))
        assertNull(s.event(at(1L to Vec2(0f, 0f), 2L to Vec2(40f, 0f), 3L to Vec2(200f, 300f))))
        assertEquals(Vec2(0f, 5f), s.event(at(1L to Vec2(0f, 5f), 2L to Vec2(40f, 5f), 3L to Vec2(200f, 305f))))
    }

    @Test
    fun `a finger swap in one event re-anchors (no jump)`() {
        val s = TwoFingerScroll(at(1L to Vec2(0f, 0f), 2L to Vec2(40f, 0f)))
        assertNull(s.event(at(1L to Vec2(0f, 0f), 3L to Vec2(300f, 500f)))) // 2 lifted, 3 landed: same count
        assertEquals(Vec2(0f, -10f), s.event(at(1L to Vec2(0f, -10f), 3L to Vec2(300f, 490f))))
    }

    @Test
    fun `decision A - down to one finger ends the scroll for the rest of the touch`() {
        val s = TwoFingerScroll(at(1L to Vec2(0f, 0f), 2L to Vec2(40f, 0f)))
        assertNull(s.event(at(1L to Vec2(0f, 20f))))
        assertTrue(s.ended)
        assertNull(s.event(at(1L to Vec2(0f, 80f)))) // the finger left behind does nothing
        assertNull(s.event(at(1L to Vec2(0f, 90f), 4L to Vec2(40f, 90f)))) // even if a second lands again
    }
}
