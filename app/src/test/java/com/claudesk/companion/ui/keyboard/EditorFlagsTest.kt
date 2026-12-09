package com.claudesk.companion.ui.keyboard

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Pins the exact bits (android.text.InputType / EditorInfo values, written out so a change in what
 * we ask the keyboard for is a deliberate test edit).
 */
class EditorFlagsTest {
    @Test
    fun `input type is text, visible password, no suggestions and nothing else`() {
        // TYPE_CLASS_TEXT 0x1 | TYPE_TEXT_VARIATION_VISIBLE_PASSWORD 0x90 | TYPE_TEXT_FLAG_NO_SUGGESTIONS 0x80000
        assertEquals(0x80091, EditorFlags.INPUT_TYPE)
        val capsAutoCorrectMultiLine = 0x1000 or 0x2000 or 0x4000 or 0x8000 or 0x20000
        assertEquals(0, EditorFlags.INPUT_TYPE and capsAutoCorrectMultiLine)
    }

    @Test
    fun `the probe variant only drops the visible-password variation`() {
        assertEquals(0x80001, EditorFlags.INPUT_TYPE_NO_PASSWORD_VARIATION)
        assertEquals(EditorFlags.INPUT_TYPE, EditorFlags.inputType(visiblePassword = true))
        assertEquals(EditorFlags.INPUT_TYPE_NO_PASSWORD_VARIATION, EditorFlags.inputType(visiblePassword = false))
    }

    @Test
    fun `ime options are no action, no personalised learning, no extract UI`() {
        // IME_ACTION_NONE 0x1 | IME_FLAG_NO_EXTRACT_UI 0x10000000 | IME_FLAG_NO_PERSONALIZED_LEARNING 0x1000000
        assertEquals(0x11000001, EditorFlags.IME_OPTIONS)
    }

    @Test
    fun `the sentinel is one character`() {
        assertEquals(1, EditorFlags.SENTINEL.length)
    }
}
