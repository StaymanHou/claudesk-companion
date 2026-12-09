package com.claudesk.companion.ui

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ModeTest {
    @Test
    fun `milestone 2 has exactly one mode and it is the default`() {
        assertEquals(listOf(Mode.KeyboardMouse), Mode.entries)
        assertEquals(Mode.KeyboardMouse, Mode.DEFAULT)
    }

    @Test
    fun `a saved mode restores by name`() {
        assertEquals(Mode.KeyboardMouse, Mode.fromName("KeyboardMouse"))
    }

    @Test
    fun `an unknown or missing saved mode falls back to the default`() {
        assertEquals(Mode.DEFAULT, Mode.fromName("Session"))
        assertEquals(Mode.DEFAULT, Mode.fromName(null))
    }

    @Test
    fun `the switcher label is the one the UI shows`() {
        assertEquals("Keyboard & mouse", Mode.KeyboardMouse.label)
    }
}
