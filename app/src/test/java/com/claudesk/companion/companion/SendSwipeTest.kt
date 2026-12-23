package com.claudesk.companion.companion

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Swipe-to-send's one-gesture state machine (threshold 100 px, touch slop 10 px; +y is down). */
class SendSwipeTest {
    private fun swipe() = SendSwipe(thresholdPx = 100f, slopPx = 10f)

    @Test
    fun `no movement past slop is a tap, however long the finger rests`() {
        val s = swipe()
        s.move(3f, -4f)
        s.move(-2f, 5f)
        assertEquals(SendSwipe.End.Tap, s.release())
    }

    @Test
    fun `up past the threshold and released there sends`() {
        val s = swipe()
        s.move(0f, -50f)
        s.move(4f, -120f)
        assertEquals(SendSwipe.End.Send, s.release())
    }

    @Test
    fun `up, but released short of the threshold, sends nothing`() {
        val s = swipe()
        s.move(0f, -99f)
        assertEquals(SendSwipe.End.Short, s.release())
    }

    @Test
    fun `past the threshold then back down before release sends nothing`() {
        val s = swipe()
        s.move(0f, -130f)
        s.move(0f, -60f)
        assertEquals(SendSwipe.End.Short, s.release())
    }

    @Test
    fun `sideways or downward is never a send`() {
        val s = swipe()
        s.move(200f, 0f)
        assertEquals(SendSwipe.End.Short, s.release())
        val t = swipe()
        t.move(0f, 300f)
        assertEquals(SendSwipe.End.Short, t.release())
    }

    @Test
    fun `the threshold tick fires once per gesture`() {
        val s = swipe()
        assertFalse(s.move(0f, -60f))
        assertTrue(s.move(0f, -100f))
        assertFalse(s.move(0f, -140f))
        s.move(0f, -40f)
        assertFalse(s.move(0f, -150f), "crossing again doesn't tick again")
    }

    @Test
    fun `the fill follows upward travel, clamped to 0 to 1, and arms at the threshold`() {
        val s = swipe()
        s.move(0f, 30f)
        assertEquals(0f, s.fill)
        s.move(0f, -25f)
        assertEquals(0.25f, s.fill)
        assertFalse(s.armed)
        s.move(0f, -400f)
        assertEquals(1f, s.fill)
        assertTrue(s.armed)
    }

    @Test
    fun `a finger that rested becomes a hold once, and nothing after it is a tap or a swipe (M5 WP8)`() {
        val s = swipe()
        s.move(4f, -3f)
        assertTrue(s.hold())
        assertFalse(s.hold(), "once")
        assertFalse(s.move(0f, -200f), "no tick")
        assertEquals(0f, s.fill)
        assertFalse(s.armed)
        assertEquals(SendSwipe.End.Held, s.release())
    }

    @Test
    fun `a finger already on its way is never a hold`() {
        val s = swipe()
        s.move(0f, -60f)
        assertFalse(s.hold())
        s.move(0f, -120f)
        assertEquals(SendSwipe.End.Send, s.release(), "a slow swipe still sends")
    }
}
