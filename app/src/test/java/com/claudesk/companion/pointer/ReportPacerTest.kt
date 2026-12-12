package com.claudesk.companion.pointer

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReportPacerTest {
    @Test
    fun `nothing is due before one interval, then one per interval at most`() {
        val p = ReportPacer(10)
        p.start(0)
        assertFalse(p.due(9))
        assertTrue(p.due(10))
        p.sent(10)
        assertFalse(p.due(19))
        assertTrue(p.due(20))
    }

    @Test
    fun `a stall gives at most one catch-up report, not a burst`() {
        val p = ReportPacer(10)
        p.start(0)
        p.sent(100) // the first report comes late
        assertTrue(p.due(105)) // one catch-up
        p.sent(105)
        assertFalse(p.due(109), "a burst after the stall")
        assertTrue(p.due(110))
    }
}
