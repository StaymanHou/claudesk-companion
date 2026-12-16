package com.claudesk.companion.companion

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The operator's M4 WP3 Phase 2 verify-human decisions (2026-12-16), so a change to them is deliberate:
 * - swipe-to-send at 100 dp ("send is good");
 * - the scroll strip off until M5 ("the jump is terrible … can we just disable the scroll?");
 * - when it returns, flush with the padding ("remove the margin").
 * Backlog SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5 carries the strip's return.
 */
class CompanionTuningTest {
    @Test
    fun `swipe-to-send threshold is the approved 100 dp`() {
        assertEquals(100, CompanionTuning.DEFAULT_SEND_SWIPE_DP)
    }

    @Test
    fun `the scroll strip stays off until M5, and comes back flush`() {
        assertFalse(CompanionTuning.SCROLL_STRIP)
        assertEquals(0, CompanionTuning.DEFAULT_STRIP_INSET_DP)
    }
}
