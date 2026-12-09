package com.claudesk.companion.ui.keyboard

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ImeCallTest {
    @Test
    fun `edit calls format with their arguments`() {
        assertEquals("commitText(\"a\", 1)", ImeCall.CommitText("a", 1).logLine())
        assertEquals("setComposingText(\"hel\", 1)", ImeCall.SetComposingText("hel", 1).logLine())
        assertEquals("finishComposingText()", ImeCall.FinishComposingText.logLine())
        assertEquals("deleteSurroundingText(1, 0)", ImeCall.DeleteSurroundingText(1, 0).logLine())
        assertEquals(
            "deleteSurroundingTextInCodePoints(2, 0)",
            ImeCall.DeleteSurroundingText(2, 0, inCodePoints = true).logLine(),
        )
        assertEquals("performEditorAction(0x1)", ImeCall.PerformEditorAction(1).logLine())
    }

    @Test
    fun `key events show action, name, code and only non-default extras`() {
        assertEquals(
            "sendKeyEvent(DOWN KEYCODE_DEL(67))",
            ImeCall.SendKeyEvent(ImeCall.ACTION_DOWN, 67, "KEYCODE_DEL", 0, 0).logLine(),
        )
        assertEquals(
            "sendKeyEvent(UP KEYCODE_ENTER(66) meta=0x1 repeat=2)",
            ImeCall.SendKeyEvent(ImeCall.ACTION_UP, 66, "KEYCODE_ENTER", 1, 2).logLine(),
        )
        assertEquals(
            "sendKeyEvent(action=2 KEYCODE_A(29))",
            ImeCall.SendKeyEvent(2, 29, "KEYCODE_A", 0, 0).logLine(),
        )
    }

    @Test
    fun `session boundaries and selection reports`() {
        assertEquals(
            "session start inputType=0x91 imeOptions=0x3000001 sentinel=off",
            ImeCall.SessionStart(0x91, 0x3000001, sentinel = false).logLine(),
        )
        assertEquals("session end", ImeCall.SessionEnd.logLine())
        assertEquals("-> updateSelection(1, 1)", ImeCall.ReportedSelection(1).logLine())
    }

    @Test
    fun `other calls show args and an optional result`() {
        assertEquals("beginBatchEdit()", ImeCall.Other("beginBatchEdit").logLine())
        assertEquals(
            "getTextBeforeCursor(5, 0) -> \"\"",
            ImeCall.Other("getTextBeforeCursor", listOf(5, 0), "").logLine(),
        )
        assertEquals(
            "getSelectedText(0) -> null",
            ImeCall.Other("getSelectedText", listOf(0), null).logLine(),
        )
    }

    @Test
    fun `control characters are escaped so one call is one line`() {
        val line = ImeCall.CommitText("a\nb\tc\r\u0007\"\\", 1).logLine()
        assertEquals("commitText(\"a\\nb\\tc\\r\\u0007\\\"\\\\\", 1)", line)
        assertFalse(line.contains('\n'))
    }

    @Test
    fun `non-ASCII text carries its code points`() {
        assertEquals("\"é\" [U+00E9]", ImeCall.quote("é"))
        assertEquals("\"é\" [U+0065 U+0301]", ImeCall.quote("é"))
        assertEquals("\"😀\" [U+1F600]", ImeCall.quote("😀"))
        assertEquals("\"plain\"", ImeCall.quote("plain"))
        assertEquals("null", ImeCall.quote(null))
    }
}
