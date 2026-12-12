package com.claudesk.companion.ui.keyboard

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImeCallTest {
    @Test
    fun `edit calls format with their arguments`() {
        assertEquals("commitText(len=1, 1)", ImeCall.CommitText("a", 1).logLine())
        assertEquals("setComposingText(len=3, 1)", ImeCall.SetComposingText("hel", 1).logLine())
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
            "session start inputType=0x91 imeOptions=0x3000001",
            ImeCall.SessionStart(0x91, 0x3000001).logLine(),
        )
        assertEquals("session end", ImeCall.SessionEnd.logLine())
        assertEquals("-> updateSelection(1, 1)", ImeCall.ReportedSelection(1).logLine())
    }

    @Test
    fun `other calls show args and an optional result`() {
        assertEquals("beginBatchEdit()", ImeCall.Other("beginBatchEdit").logLine())
        assertEquals(
            "getTextBeforeCursor(5, 0) -> len=0",
            ImeCall.Other("getTextBeforeCursor", listOf(5, 0), "").logLine(),
        )
        assertEquals(
            "getSelectedText(0) -> null",
            ImeCall.Other("getSelectedText", listOf(0), null).logLine(),
        )
    }

    @Test
    fun `typed text never appears in a log line or toString, only its length in code points`() {
        val secret = "hunter2 é😀"
        val calls =
            listOf(
                ImeCall.CommitText(secret, 1),
                ImeCall.SetComposingText(secret, 1),
                ImeCall.Other("commitCompletion", listOf(secret)),
                ImeCall.Other("getTextBeforeCursor", listOf(5, 0), secret),
            )
        for (c in calls) {
            for (out in listOf(c.logLine(), c.toString())) {
                assertFalse("hunter2" in out, out)
                assertFalse("é" in out || "😀" in out, out)
                assertTrue("len=10" in out, out)
            }
        }
    }

    @Test
    fun `lengths count code points, and null stays null`() {
        assertEquals("len=1", ImeCall.len("😀"))
        assertEquals("len=2", ImeCall.len("e\u0301"), "an e + combining accent is two code points")
        assertEquals("null", ImeCall.len(null))
        assertEquals("commitText(null, 1)", ImeCall.CommitText(null, 1).logLine())
    }

    @Test
    fun `a log line is one line whatever was committed`() {
        assertFalse('\n' in ImeCall.CommitText("a\nb", 1).logLine())
    }
}
