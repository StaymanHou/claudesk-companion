package com.claudesk.companion.pointer

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RemainderTest {
    @Test
    fun `sub-count steps add up to the right whole counts`() {
        val r = Remainder()
        var sentX = 0
        var sentY = 0
        repeat(100) {
            r.add(0.3f, -0.07f)
            val c = r.take()
            sentX += c.dx
            sentY += c.dy
        }
        assertEquals(30, sentX) // 100 × 0.3, never lost to rounding
        assertEquals(-7, sentY) // truncation toward zero for negatives too
    }

    @Test
    fun `each report stays within ±127 and the rest carries over`() {
        val r = Remainder()
        r.add(300f, -400f)
        assertEquals(Counts(127, -127), r.take())
        assertEquals(Counts(127, -127), r.take())
        assertEquals(Counts(46, -127), r.take())
        assertEquals(Counts(0, -19), r.take())
        assertTrue(r.isEmpty)
    }

    @Test
    fun `less than one count is empty and takes nothing`() {
        val r = Remainder()
        r.add(0.9f, -0.9f)
        assertTrue(r.isEmpty)
        assertEquals(Counts(0, 0), r.take())
    }
}
