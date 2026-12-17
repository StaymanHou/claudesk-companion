package com.claudesk.companion.ui.keyboard

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Pins the exact bits (android.text.InputType / EditorInfo values, written out so a change in what
 * we ask the keyboard for is a deliberate test edit).
 */
class EditorFlagsTest {
    @Test
    fun `input type is plain text with no suggestions and nothing else`() {
        // TYPE_CLASS_TEXT 0x1 | TYPE_TEXT_FLAG_NO_SUGGESTIONS 0x80000 (M4 WP7: no visible-password
        // variation, so Gboard shows its mic)
        assertEquals(0x80001, EditorFlags.INPUT_TYPE)
        val variation = 0xff0 // TYPE_MASK_VARIATION
        assertEquals(0, EditorFlags.INPUT_TYPE and variation, "no variation (visible password was 0x90)")
        val capsAutoCorrectMultiLine = 0x1000 or 0x2000 or 0x4000 or 0x8000 or 0x20000
        assertEquals(0, EditorFlags.INPUT_TYPE and capsAutoCorrectMultiLine)
    }

    @Test
    fun `ime options are no action, no personalised learning, no extract UI`() {
        // IME_ACTION_NONE 0x1 | IME_FLAG_NO_EXTRACT_UI 0x10000000 | IME_FLAG_NO_PERSONALIZED_LEARNING 0x1000000
        assertEquals(0x11000001, EditorFlags.IME_OPTIONS)
    }
}
