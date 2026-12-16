package com.claudesk.companion.companion

import com.claudesk.companion.hid.HidItem
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PointerHomingTest {
    private val items = PointerHoming.items()
    private val pointers = items.filterIsInstance<HidItem.Pointer>()

    @Test
    fun `homing pins the pointer top-left from anywhere on an 8K display, with no acceleration at all`() {
        val home = PointerHoming.home().filterIsInstance<HidItem.Pointer>()
        assertTrue(home.all { it.dx == -127 && it.dy == -127 })
        assertTrue(home.sumOf { -it.dx } >= 7680 && home.sumOf { -it.dy } >= 4320)
    }

    @Test
    fun `homing comes first, then a settle, then the nudge`() {
        assertEquals(PointerHoming.home(), items.take(PointerHoming.HOME_REPORTS))
        assertEquals(HidItem.Wait(PointerHoming.SETTLE_MS), items[PointerHoming.HOME_REPORTS])
    }

    @Test
    fun `the nudge sums exactly to the target, in small paced steps, and nothing presses a button or scrolls`() {
        val nudge = items.drop(PointerHoming.HOME_REPORTS + 1)
        val moves = nudge.filterIsInstance<HidItem.Pointer>()
        assertEquals(PointerHoming.TARGET_X, moves.sumOf { it.dx })
        assertEquals(PointerHoming.TARGET_Y, moves.sumOf { it.dy })
        assertTrue(moves.all { abs(it.dx) <= PointerHoming.STEP && abs(it.dy) <= PointerHoming.STEP })
        assertEquals(moves.size, nudge.count { it == HidItem.Wait(PointerHoming.STEP_WAIT_MS) }, "a pause after every step")
        assertTrue(pointers.all { it.buttons == 0 && it.wheel == 0 && it.pan == 0 })
    }

    @Test
    fun `the target keeps a 0_5x to 2_5x acceleration error inside the left half of 1920x1080`() {
        for (gain in listOf(0.5f, 2.5f)) {
            assertTrue(PointerHoming.TARGET_X * gain in 150f..920f, "x at ${gain}x")
            assertTrue(PointerHoming.TARGET_Y * gain in 150f..900f, "y at ${gain}x")
        }
    }

    @ParameterizedTest
    @CsvSource("0,0", "1,0", "7,13", "-30,12", "360,350")
    fun `any nudge sums exactly`(
        x: Int,
        y: Int,
    ) {
        val moves = PointerHoming.nudge(x, y).filterIsInstance<HidItem.Pointer>()
        assertEquals(x, moves.sumOf { it.dx })
        assertEquals(y, moves.sumOf { it.dy })
    }
}
