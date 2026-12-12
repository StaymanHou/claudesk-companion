package com.claudesk.companion.ui.keyboard

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** The type area tells the truth about where typing goes (SURFACE-2026-12-11-M2-WP4-TYPE-HERE-LABEL-MISLEADS). */
class TypeAreaLabelTest {
    @Test
    fun `unfocused, it invites typing whatever the link`() {
        assertEquals(TYPE_HERE, typeAreaLabel(focused = false, ready = true, dryRun = false))
        assertEquals(TYPE_HERE, typeAreaLabel(focused = false, ready = false, dryRun = false))
    }

    @Test
    fun `focused with the link ready, typing goes to the Mac`() {
        assertEquals("Typing goes to the Mac", typeAreaLabel(focused = true, ready = true, dryRun = false))
    }

    @Test
    fun `focused with the link not ready, it says nothing is sent`() {
        assertEquals("Not connected — nothing is sent", typeAreaLabel(focused = true, ready = false, dryRun = false))
    }

    @Test
    fun `a dry run says so even when the link is ready`() {
        assertEquals("Dry run — nothing is sent", typeAreaLabel(focused = true, ready = true, dryRun = true))
    }

    @Test
    fun `the row and Launch Claudesk work only with the link ready, or in a dry run`() {
        assertEquals(true, controlsEnabled(ready = true, dryRun = false))
        assertEquals(false, controlsEnabled(ready = false, dryRun = false))
        assertEquals(true, controlsEnabled(ready = false, dryRun = true))
    }
}
