package com.claudesk.companion.ui

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ModeTest {
    @Test
    fun `milestone 4 has Keyboard and mouse, then Companion, and Keyboard and mouse is the default`() {
        assertEquals(listOf(Mode.KeyboardMouse, Mode.Companion), Mode.entries)
        assertEquals(Mode.KeyboardMouse, Mode.DEFAULT)
    }

    @Test
    fun `a saved mode restores by name`() {
        assertEquals(Mode.KeyboardMouse, Mode.fromName("KeyboardMouse"))
        assertEquals(Mode.Companion, Mode.fromName("Companion"))
    }

    @Test
    fun `an unknown or missing saved mode falls back to the default`() {
        assertEquals(Mode.DEFAULT, Mode.fromName("Session"))
        assertEquals(Mode.DEFAULT, Mode.fromName(null))
    }

    @Test
    fun `the switcher labels are the ones the UI shows`() {
        assertEquals("Keyboard & mouse", Mode.KeyboardMouse.label)
        assertEquals("Companion", Mode.Companion.label)
    }
}
