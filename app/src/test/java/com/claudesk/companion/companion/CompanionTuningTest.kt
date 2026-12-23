package com.claudesk.companion.companion

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** The operator's M4 WP3 verify-human decision (2026-12-16, "send is good"), so a change to it is deliberate. */
class CompanionTuningTest {
    @Test
    fun `swipe-to-send threshold is the approved 100 dp`() {
        assertEquals(100, CompanionTuning.DEFAULT_SEND_SWIPE_DP)
    }

    @Test
    fun `the scroll strip is 2 and a half times the trackpad's scroll speed (M5 WP7, operator)`() {
        assertEquals(2.5f, com.claudesk.companion.pointer.ScrollMapper.DP_PER_NOTCH / CompanionTuning.SCROLL_DP_PER_LINE)
    }
}
