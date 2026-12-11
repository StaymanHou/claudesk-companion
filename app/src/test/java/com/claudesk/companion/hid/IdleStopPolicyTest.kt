package com.claudesk.companion.hid

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IdleStopPolicyTest {
    private var t = 0L
    private var limit = 600_000L
    private val p = IdleStopPolicy(limitMs = { limit }, now = { t })

    @Test
    fun `no stop while the UI is visible`() {
        t = 10_000_000
        assertFalse(p.shouldStop())
    }

    @Test
    fun `the countdown starts when the UI goes and stops at the limit`() {
        assertEquals(600_000, p.onUiGone())
        t = 599_999
        assertFalse(p.shouldStop())
        t = 600_000
        assertTrue(p.shouldStop())
    }

    @Test
    fun `coming back cancels the countdown`() {
        p.onUiGone()
        t = 300_000
        p.onUiBack()
        t = 900_000
        assertFalse(p.shouldStop())
    }

    @Test
    fun `a second gone without a return keeps the first time`() {
        p.onUiGone()
        t = 200_000
        assertEquals(400_000, p.onUiGone())
        t = 600_000
        assertTrue(p.shouldStop())
    }

    @Test
    fun `a new countdown after a return starts fresh`() {
        p.onUiGone()
        t = 500_000
        p.onUiBack()
        assertEquals(600_000, p.onUiGone())
        t = 1_000_000
        assertFalse(p.shouldStop())
    }

    @Test
    fun `the limit is read live, so a short debug override applies`() {
        p.onUiGone()
        limit = 20_000
        t = 20_000
        assertTrue(p.shouldStop())
    }
}
