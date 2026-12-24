package com.claudesk.companion.ui.keyboard

import com.claudesk.companion.hid.HidDescriptor
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.Usage
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The bridge's translation, Gboard call → what the Mac gets (arch → "KeyboardMode", design A). */
class ImeTranslatorTest {
    private val t = ImeTranslator()

    private fun down(
        code: Int,
        meta: Int = 0,
        repeat: Int = 0,
    ) = ImeCall.SendKeyEvent(ImeCall.ACTION_DOWN, code, "KEYCODE_$code", meta, repeat)

    private fun up(code: Int) = ImeCall.SendKeyEvent(ImeCall.ACTION_UP, code, "KEYCODE_$code", 0, 0)

    private fun keys(vararg usages: Int) = ImeAction.Keys(usages.map { HidItem.Key(it) })

    @Test
    fun `a commit types its text, accents and all`() {
        assertEquals(ImeAction.Type("é"), t.translate(ImeCall.CommitText("é", 1)))
        assertEquals(ImeAction.Type("hello world"), t.translate(ImeCall.CommitText("hello world", 1)))
    }

    @Test
    fun `an empty or null commit sends nothing`() {
        assertNull(t.translate(ImeCall.CommitText("", 1)))
        assertNull(t.translate(ImeCall.CommitText(null, 1)))
    }

    @Test
    fun `deleteSurroundingText is that many Backspaces, and forward Deletes for text after`() {
        assertEquals(keys(Usage.BACKSPACE, Usage.BACKSPACE, Usage.BACKSPACE), t.translate(ImeCall.DeleteSurroundingText(3, 0)))
        assertEquals(keys(Usage.BACKSPACE, Usage.DELETE_FORWARD), t.translate(ImeCall.DeleteSurroundingText(1, 1)))
        assertNull(t.translate(ImeCall.DeleteSurroundingText(0, 0)))
    }

    @Test
    fun `Backspace and Return key events are those keys, on key down only`() {
        assertEquals(keys(Usage.BACKSPACE), t.translate(down(67))) // KEYCODE_DEL
        assertNull(t.translate(up(67)))
        assertEquals(keys(Usage.ENTER), t.translate(down(66))) // KEYCODE_ENTER
        assertNull(t.translate(up(66)))
    }

    @Test
    fun `a held Backspace keeps deleting, one key per repeat`() {
        assertEquals(keys(Usage.BACKSPACE), t.translate(down(67, repeat = 5)))
    }

    @Test
    fun `Tab, Esc, forward Delete and arrows from a keyboard map to their keys`() {
        assertEquals(keys(Usage.TAB), t.translate(down(61)))
        assertEquals(keys(Usage.ESCAPE), t.translate(down(111)))
        assertEquals(keys(Usage.DELETE_FORWARD), t.translate(down(112)))
        assertEquals(keys(Usage.UP), t.translate(down(19)))
        assertEquals(keys(Usage.DOWN), t.translate(down(20)))
        assertEquals(keys(Usage.LEFT), t.translate(down(21)))
        assertEquals(keys(Usage.RIGHT), t.translate(down(22)))
    }

    @Test
    fun `Shift held on a mapped key is kept`() {
        assertEquals(ImeAction.Keys(listOf(HidItem.Key(Usage.TAB, HidDescriptor.MOD_SHIFT))), t.translate(down(61, meta = 0x1)))
    }

    @Test
    fun `Gboard's Shift events around a capital are dropped, the case is in the committed text`() {
        assertNull(t.translate(down(59))) // KEYCODE_SHIFT_LEFT
        assertNull(t.translate(up(59)))
        assertNull(t.translate(down(60))) // KEYCODE_SHIFT_RIGHT
    }

    @Test
    fun `an editor action is Return`() {
        assertEquals(keys(Usage.ENTER), t.translate(ImeCall.PerformEditorAction(1)))
    }

    @Test
    fun `composing text is sent only when committed`() {
        assertNull(t.translate(ImeCall.SetComposingText("he", 1)))
        assertNull(t.translate(ImeCall.SetComposingText("hel", 1)))
        assertEquals(ImeAction.Type("help"), t.translate(ImeCall.CommitText("help", 1)), "the commit replaces it")
        assertNull(t.translate(ImeCall.FinishComposingText), "nothing left to finish")
    }

    @Test
    fun `finishComposingText commits the composing text as it stands`() {
        t.translate(ImeCall.SetComposingText("ok", 1))
        assertEquals(ImeAction.Type("ok"), t.translate(ImeCall.FinishComposingText))
    }

    @Test
    fun `a new session forgets composing text from the last one`() {
        t.translate(ImeCall.SetComposingText("stale", 1))
        t.translate(ImeCall.SessionStart(0, 0))
        assertNull(t.translate(ImeCall.FinishComposingText))
    }

    @Test
    fun `corrections, completions and bookkeeping send nothing, so corrected text isn't typed twice`() {
        assertNull(t.translate(ImeCall.Other("commitCorrection", listOf(0))))
        assertNull(t.translate(ImeCall.Other("commitCompletion", listOf("word"))))
        assertNull(t.translate(ImeCall.Other("setSelection", listOf(0, 0))))
        assertNull(t.translate(ImeCall.Other("beginBatchEdit")))
        assertNull(t.translate(ImeCall.ReportedSelection(0)))
        assertNull(t.translate(ImeCall.SessionEnd))
    }

    // --- Plain-text field (M4 WP7): the call shapes M2 WP2 logged under config B (probes.md §M2 WP2) ---

    /** Translates [calls] in order and keeps what would reach the HID layer. */
    private fun run(vararg calls: ImeCall): List<ImeAction> = calls.mapNotNull { t.translate(it) }

    @Test
    fun `Gboard's auto-correct is Backspaces then the fixed word, typed once`() {
        val sent =
            run(
                ImeCall.CommitText("t", 1),
                ImeCall.CommitText("e", 1),
                ImeCall.CommitText("h", 1),
                ImeCall.Other("beginBatchEdit"),
                ImeCall.DeleteSurroundingText(3, 0),
                ImeCall.Other("commitCorrection", listOf(25)),
                ImeCall.CommitText("the ", 1),
                ImeCall.Other("endBatchEdit"),
            )
        assertEquals(
            listOf(
                ImeAction.Type("t"),
                ImeAction.Type("e"),
                ImeAction.Type("h"),
                keys(Usage.BACKSPACE, Usage.BACKSPACE, Usage.BACKSPACE),
                ImeAction.Type("the "),
            ),
            sent,
        )
    }

    @Test
    fun `a glide commits the word with its leading space`() {
        assertEquals(listOf(ImeAction.Type(" hello")), run(ImeCall.CommitText(" hello", 1)))
    }

    @Test
    fun `Gboard's stray finishComposingText with nothing composing sends nothing`() {
        assertEquals(emptyList(), run(ImeCall.SessionStart(EditorFlags.INPUT_TYPE, EditorFlags.IME_OPTIONS), ImeCall.FinishComposingText))
    }

    @Test
    fun `a clipboard paste after finishComposingText types the clip once`() {
        assertEquals(listOf(ImeAction.Type("clip")), run(ImeCall.FinishComposingText, ImeCall.CommitText("clip", 1)))
    }

    @Test
    fun `voice typing's growing partials stay on the phone, the final commit types once`() {
        val sent =
            run(
                ImeCall.SetComposingText("hel", 1),
                ImeCall.SetComposingText("hello wor", 1),
                ImeCall.SetComposingText("hello world", 1),
                ImeCall.CommitText("hello world", 1),
                ImeCall.FinishComposingText,
            )
        assertEquals(listOf(ImeAction.Type("hello world")), sent)
    }

    @Test
    fun `voice typing ended by finishComposingText types the words as they stand, once`() {
        assertEquals(
            listOf(ImeAction.Type("hi there")),
            run(
                ImeCall.SetComposingText("hi", 1),
                ImeCall.SetComposingText("hi there", 1),
                ImeCall.FinishComposingText,
                ImeCall.FinishComposingText,
            ),
        )
    }

    @Test
    fun `a session that ends mid-partial sends nothing`() {
        assertEquals(emptyList(), run(ImeCall.SetComposingText("half a sen", 1), ImeCall.SessionEnd, ImeCall.FinishComposingText))
    }

    @Test
    fun `a Type action's toString never shows the text`() {
        assertEquals("Type(len=6)", ImeAction.Type("secret").toString())
    }
}
