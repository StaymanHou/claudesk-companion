package com.claudesk.companion.hid

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UiPresenceTest {
    private val p = UiPresence()

    @Test
    fun `start then stop reports visible then gone`() {
        assertEquals(true, p.onStart())
        assertEquals(false, p.onStop())
        assertFalse(p.visible)
    }

    @Test
    fun `a relaunch whose new onStart comes before the old onStop stays visible`() {
        p.onStart() // old activity
        assertNull(p.onStart()) // new activity, clear-task relaunch
        assertNull(p.onStop()) // old activity stops afterwards
        assertTrue(p.visible)
    }

    @Test
    fun `an unmatched stop is ignored`() {
        assertNull(p.onStop())
        assertFalse(p.visible)
        assertEquals(true, p.onStart())
    }
}
