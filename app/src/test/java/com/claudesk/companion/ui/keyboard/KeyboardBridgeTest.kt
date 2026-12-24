package com.claudesk.companion.ui.keyboard

import com.claudesk.companion.DebugHooks
import com.claudesk.companion.hid.HidDescriptor.MOD_ALT
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.HidLink
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.hid.Usage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * The Keyboard & mouse screen's typing path end to end, minus Compose and the radio: Gboard's calls on
 * [HidInputConnection] → [HidImeSink] → [ImeTranslator] → [HidHub] → the link (a fake standing in for
 * `HidService`). On the phone the same path is driven by `scripts/check-ime-bridge.sh` (dry run).
 */
class KeyboardBridgeTest {
    private class FakeLink : HidLink {
        val sent = mutableListOf<HidItem>()

        override fun enqueue(items: List<HidItem>): Int {
            sent += items
            return items.size
        }

        override fun stopByUser() = Unit

        override fun openPairingWindow(seconds: Int) = Unit

        override fun forgetMac() = Unit

        override fun reconnect() = Unit

        override fun onUiVisibility(visible: Boolean) = Unit

        override fun onPairedMacOverridden() = Unit
    }

    private val link = FakeLink()
    private val logged = mutableListOf<String>()
    private val shown = mutableListOf<String>()
    private val ic = HidInputConnection(HidImeSink(log = { logged += it }, onLogged = { shown += it })) {}

    @BeforeEach
    fun attach() {
        HidHub.log = { logged += it }
        DebugHooks.dryRun = false
        HidHub.setNotice(null)
        HidHub.attach(link)
    }

    @AfterEach
    fun detach() {
        HidHub.detach(link)
        DebugHooks.dryRun = false
        HidHub.setStateIfNoService(HidState.Unregistered)
        HidHub.setNotice(null)
    }

    private fun key(
        usage: Int,
        mods: Int = 0,
    ) = HidItem.Key(usage, mods)

    @Test
    fun `typed letters reach the link as keys, in order`() {
        ic.commitText("h", 1)
        ic.commitText("i", 1)
        assertEquals(listOf<HidItem>(key(Usage.letter('h')), key(Usage.letter('i'))), link.sent)
    }

    @Test
    fun `an accented letter is typed as its Option sequence`() {
        ic.commitText("é", 1)
        assertEquals(listOf<HidItem>(key(Usage.letter('e'), MOD_ALT), key(Usage.letter('e'))), link.sent)
    }

    @Test
    fun `a delete from the keyboard is Backspaces on the Mac`() {
        ic.deleteSurroundingText(2, 0)
        assertEquals(List<HidItem>(2) { key(Usage.BACKSPACE) }, link.sent)
    }

    @Test
    fun `an editor action is Return`() {
        ic.performEditorAction(1)
        assertEquals(listOf<HidItem>(key(Usage.ENTER)), link.sent)
    }

    @Test
    fun `a paste with an emoji types the rest and names the emoji on the strip`() {
        ic.commitText("a🙂b", 1)
        assertEquals(listOf<HidItem>(key(Usage.letter('a')), key(Usage.letter('b'))), link.sent)
        assertEquals("Not sent: 🙂", HidHub.notice.value?.text)
    }

    @Test
    fun `batch bookkeeping and corrections type nothing`() {
        ic.beginBatchEdit()
        ic.commitCorrection(null)
        ic.setSelection(0, 0)
        ic.endBatchEdit()
        assertEquals(emptyList(), link.sent)
    }

    // M4 WP7: the plain-text field gives Gboard its mic and auto-correct; both reach the Mac through the same path.

    @Test
    fun `Gboard voice typing types only the finished words, once`() {
        ic.setComposingText("h", 1)
        ic.setComposingText("hi yo", 1)
        ic.setComposingText("hi you", 1)
        assertEquals(emptyList(), link.sent, "partials stay on the phone")
        ic.commitText("hi you", 1)
        ic.finishComposingText()
        val expected: List<HidItem> = "hi you".map { if (it == ' ') key(Usage.SPACE) else key(Usage.letter(it)) }
        assertEquals(expected, link.sent)
    }

    @Test
    fun `Gboard's auto-correct reaches the Mac as Backspaces then the fixed word`() {
        "teh".forEach { ic.commitText(it.toString(), 1) }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(3, 0)
        ic.commitCorrection(null)
        ic.commitText("the ", 1)
        ic.endBatchEdit()
        val expected: List<HidItem> =
            "teh".map { key(Usage.letter(it)) } +
                List(3) { key(Usage.BACKSPACE) } +
                "the".map { key(Usage.letter(it)) } + key(Usage.SPACE)
        assertEquals(expected, link.sent)
    }

    @Test
    fun `the typed text appears in no log line and not in the debug screen's line`() {
        ic.commitText("hunter2", 1)
        for (line in logged + shown) assertFalse("hunter2" in line, line)
        assertEquals("commitText(len=7, 1)", shown.single())
    }

    @Test
    fun `in a dry run the keyboard's input never reaches the link`() {
        DebugHooks.dryRun = true
        ic.commitText("x", 1)
        assertEquals(emptyList(), link.sent)
        assertNull(HidHub.notice.value)
    }

    @Test
    fun `an armed command applies to the next Gboard key and then disarms`() {
        var mods = ModifierRowState().tap(StickyMod.Cmd)
        val c = HidInputConnection(HidImeSink(log = {}, mods = { mods }, setMods = { mods = it })) {}
        c.commitText("s", 1)
        c.commitText("s", 1)
        assertEquals(
            listOf<HidItem>(HidItem.Chord(com.claudesk.companion.hid.HidDescriptor.MOD_GUI, Usage.letter('s')), key(Usage.letter('s'))),
            link.sent,
        )
        assertEquals(0, mods.bits)
    }

    @Test
    fun `an armed command with an accented letter sends nothing and says why`() {
        var mods = ModifierRowState().tap(StickyMod.Cmd)
        val c = HidInputConnection(HidImeSink(log = {}, mods = { mods }, setMods = { mods = it })) {}
        c.commitText("é", 1)
        assertEquals(emptyList(), link.sent)
        assertEquals("⌘ + é can't be sent — nothing sent", HidHub.notice.value?.text)
        assertEquals(0, mods.bits)
    }

    @Test
    fun `a row key reaches the link as a key, or a chord with the armed modifiers, which then disarm`() {
        var mods = ModifierRowState()
        mods = KeyboardActions.pressRowKey(RowKey.Esc, mods)
        mods = KeyboardActions.pressRowKey(RowKey.Left, mods.tap(StickyMod.Cmd))
        assertEquals(
            listOf<HidItem>(key(Usage.ESCAPE), HidItem.Chord(com.claudesk.companion.hid.HidDescriptor.MOD_GUI, Usage.LEFT)),
            link.sent,
        )
        assertEquals(0, mods.bits)
    }

    @Test
    fun `a locked modifier stays on across row keys`() {
        var mods = ModifierRowState().longPress(StickyMod.Shift)
        mods = KeyboardActions.pressRowKey(RowKey.Tab, mods)
        mods = KeyboardActions.pressRowKey(RowKey.Tab, mods)
        assertEquals(List<HidItem>(2) { HidItem.Chord(com.claudesk.companion.hid.HidDescriptor.MOD_SHIFT, Usage.TAB) }, link.sent)
        assertEquals(ModState.Locked, mods.state(StickyMod.Shift))
    }

    @Test
    fun `Launch Claudesk reaches the link as its whole run, in order`() {
        KeyboardActions.launchClaudesk()
        assertEquals(LaunchClaudesk.items, link.sent)
    }

    @Test
    fun `row keys in a dry run never reach the link`() {
        DebugHooks.dryRun = true
        KeyboardActions.pressRowKey(RowKey.Return, ModifierRowState())
        KeyboardActions.launchClaudesk()
        assertEquals(emptyList(), link.sent)
    }
}
