package com.claudesk.companion.ui.keyboard

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The bridge's stateless contract, without a device: every call reaches the sink, the getters
 * describe an empty editor (or one sentinel character), and the cursor is reported back at its fixed
 * place after each edit, once per outermost batch. Only paths that touch no Android class run here;
 * key events and extracted text are covered on the device (scripts/check-ime-bridge.sh, WP2 probe).
 */
class HidInputConnectionTest {
    private val calls = mutableListOf<ImeCall>()
    private val reported = mutableListOf<Int>()

    private fun connection(sentinel: Boolean = false) = HidInputConnection({ calls += it }, sentinel) { reported += it }

    @Test
    fun `an edit outside a batch reaches the sink and reports the cursor at 0`() {
        val ic = connection()
        assertTrue(ic.commitText("a", 1))
        assertEquals(listOf(ImeCall.CommitText("a", 1), ImeCall.ReportedSelection(0)), calls)
        assertEquals(listOf(0), reported)
    }

    @Test
    fun `edits inside nested batches report once, when the outermost batch ends`() {
        val ic = connection()
        ic.beginBatchEdit()
        ic.beginBatchEdit()
        ic.setComposingText("he", 1)
        ic.deleteSurroundingText(1, 0)
        assertTrue(ic.endBatchEdit(), "still inside the outer batch")
        assertEquals(emptyList(), reported)
        assertEquals(false, ic.endBatchEdit())
        assertEquals(listOf(0), reported)
        assertEquals(ImeCall.ReportedSelection(0), calls.last())
    }

    @Test
    fun `a batch with no edit reports nothing`() {
        val ic = connection()
        ic.beginBatchEdit()
        ic.getTextBeforeCursor(10, 0)
        ic.endBatchEdit()
        assertEquals(emptyList(), reported)
    }

    @Test
    fun `an unbalanced endBatchEdit does not go negative`() {
        val ic = connection()
        assertEquals(false, ic.endBatchEdit())
        ic.commitText("b", 1)
        assertEquals(listOf(0), reported, "the next edit still reports straight away")
    }

    @Test
    fun `getters describe an empty editor without the sentinel`() {
        val ic = connection()
        assertEquals("", ic.getTextBeforeCursor(600, 1))
        assertEquals("", ic.getTextAfterCursor(600, 1))
        assertNull(ic.getSelectedText(0))
        assertEquals(0, ic.getCursorCapsMode(0x2000))
        assertEquals(0, ic.cursor)
        assertEquals(ImeCall.Other("getTextBeforeCursor", listOf(600, 1), ""), calls.first())
    }

    @Test
    fun `with the sentinel the editor holds one character before the cursor`() {
        val ic = connection(sentinel = true)
        assertEquals(EditorFlags.SENTINEL, ic.getTextBeforeCursor(600, 1))
        assertEquals("", ic.getTextBeforeCursor(0, 0))
        assertEquals("", ic.getTextAfterCursor(600, 1))
        assertEquals(1, ic.cursor)
        ic.deleteSurroundingText(1, 0)
        assertEquals(listOf(1), reported, "after a delete the sentinel is still there")
        assertEquals(EditorFlags.SENTINEL, ic.getTextBeforeCursor(1, 0))
    }

    @Test
    fun `editor actions, composing and context-menu calls are consumed and logged`() {
        val ic = connection()
        assertTrue(ic.performEditorAction(1))
        assertTrue(ic.finishComposingText())
        assertTrue(ic.setComposingRegion(0, 0))
        assertTrue(ic.performContextMenuAction(android.R.id.paste))
        val kinds = calls.filterNot { it is ImeCall.ReportedSelection }
        assertEquals(ImeCall.PerformEditorAction(1), kinds[0])
        assertEquals(ImeCall.FinishComposingText, kinds[1])
        assertEquals(ImeCall.Other("setComposingRegion", listOf(0, 0)), kinds[2])
        assertEquals("performContextMenuAction", (kinds[3] as ImeCall.Other).method)
        assertEquals(4, reported.size)
    }

    @Test
    fun `closeConnection resets an open batch`() {
        val ic = connection()
        ic.beginBatchEdit()
        ic.commitText("x", 1)
        ic.closeConnection()
        ic.commitText("y", 1)
        assertEquals(listOf(0), reported, "y reports at once: the closed batch no longer holds reports back")
    }
}
