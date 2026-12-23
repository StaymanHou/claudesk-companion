package com.claudesk.companion.companion

import com.claudesk.companion.hid.HidDescriptor.MOD_CTRL
import com.claudesk.companion.hid.HidDescriptor.MOD_GUI
import com.claudesk.companion.hid.HidDescriptor.MOD_SHIFT
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.KeyMapper
import com.claudesk.companion.hid.PointerSink
import com.claudesk.companion.hid.SendOutcome
import com.claudesk.companion.hid.TextResult
import com.claudesk.companion.hid.TypeResult
import com.claudesk.companion.hid.Usage
import com.claudesk.companion.link.Command

/**
 * [ClaudeskActions] as Claudesk's existing hotkeys over Bluetooth HID (arch → "`ClaudeskActions` /
 * `HidClaudeskActions`"). The key sequences are pure ([items] and friends, unit-tested); [send] hands them
 * to the one serialized HID queue ([HidHub.send]), so a chord can never interleave with other input.
 */
class HidClaudeskActions(
    private val send: (List<HidItem>) -> SendOutcome = { HidHub.send(it) },
    private val openSink: () -> PointerSink = { HidHub.openPointerSink() },
    private val textRun: (String, (TextResult) -> Unit) -> Unit = { t, r -> HidHub.sendTextRun(t, r) },
) : ClaudeskActions {
    override fun focusWorkspace(n: Int): Press = sendOrNot(workspace(n))

    override fun newWorkspace(): Press = sendOrNot(NEW_WORKSPACE)

    override fun focusPrompt(): Press = sendOrNot(FOCUS_PROMPT)

    override fun sendPrompt(): Press = sendOrNot(SEND_PROMPT)

    /** One `HidItem.TextRun` through [HidHub.sendTextRun]: refusal, untypable notice and drop handling are its. */
    override fun deliverText(
        text: String,
        onResult: (TextResult) -> Unit,
    ) = textRun(text, onResult)

    override fun showDocs(): Press = sendOrNot(SHOW_DOCS)

    override fun typeToken(token: Token): Press = sendOrNot(token(token))

    override fun arrow(dir: Arrow): Press = sendOrNot(arrowItems(dir))

    override fun enter(): Press = sendOrNot(ENTER)

    override fun escape(): Press = sendOrNot(ESCAPE)

    /** No HID key brings Claudesk forward: Focus Claudesk is a link call only (M5 WP6). */
    override fun focusClaudesk(): Press = Press.NotSent

    /** Commands and short replies are link calls only (M5 WP7). */
    override fun runCommand(command: Command): Press = Press.NotSent

    override fun phrase(phrase: Phrase): Press = Press.NotSent

    /** The shortcut row's chords ([ShortcutKeys]): the same queue as every other HID item. */
    fun shortcut(s: Shortcut): Press = sendOrNot(shortcutItems(s))

    override fun scrollSession(): ScrollSession = HidScroll()

    /**
     * Homing and nudge go to the queue as one batch (so a wheel report can't slip in between); the wheel
     * reports then go through a pointer sink, which logs one dry-run summary per gesture and refuses reports
     * while the link isn't ready.
     */
    private inner class HidScroll : ScrollSession {
        private var sink: PointerSink? = null

        override fun begin(): Press {
            val p = sendOrNot(PointerHoming.items())
            if (p.sent) sink = openSink()
            return p
        }

        override fun wheel(notches: Int) {
            if (notches != 0) sink?.send(HidItem.Pointer(wheel = notches))
        }

        override fun close() {
            sink?.close()
            sink = null
        }
    }

    private fun sendOrNot(items: List<HidItem>): Press {
        if (items.isEmpty()) return Press.NotSent
        return when (send(items)) {
            SendOutcome.Queued, SendOutcome.DryRun -> Press.Sent
            SendOutcome.Refused -> Press.Refused
            SendOutcome.NotRunning -> Press.NotSent
        }
    }

    companion object {
        /** ⌘⇧n for n in 1–9 (Claudesk's `workspaceSwitchChord`); empty for any other n (spec Assumed 5: not a clamp). */
        fun workspace(n: Int): List<HidItem> = if (n in 1..9) listOf(HidItem.Chord(MOD_GUI or MOD_SHIFT, digit(n))) else emptyList()

        /** ⌘⇧N: Claudesk's "New Workspace" (opens the project picker; M4 WP8). */
        val NEW_WORKSPACE: List<HidItem> = listOf(HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('n')))

        /** ⌘⇧O alone (M4 WP1: Claudesk ≥ v0.11.3 focuses the Prompt editor from every state). */
        val FOCUS_PROMPT: List<HidItem> = listOf(HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('o')))

        val SEND_PROMPT: List<HidItem> = listOf(HidItem.Chord(MOD_GUI, Usage.ENTER))

        /** ⌘⇧K: Claudesk's "Show the Docs panel" (`panelHost.ts` `panelForChord`; selects it, never toggles). */
        val SHOW_DOCS: List<HidItem> = listOf(HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('k')))
        val ENTER: List<HidItem> = listOf(HidItem.Key(Usage.ENTER))
        val ESCAPE: List<HidItem> = listOf(HidItem.Key(Usage.ESCAPE))

        /** The token's keys, through [KeyMapper] (so `A` is Shift+a, as typed on a US keyboard). */
        fun token(t: Token): List<HidItem> =
            when (val r = KeyMapper.type(t.text)) {
                is TypeResult.Typed -> r.keys
                is TypeResult.Untypable -> error("token ${t.name} is untypable") // all tokens are ASCII
            }

        fun arrowItems(dir: Arrow): List<HidItem> =
            listOf(
                HidItem.Key(
                    when (dir) {
                        Arrow.Up -> Usage.UP
                        Arrow.Down -> Usage.DOWN
                        Arrow.Left -> Usage.LEFT
                        Arrow.Right -> Usage.RIGHT
                    },
                ),
            )

        fun shortcutItems(s: Shortcut): List<HidItem> =
            listOf(
                when (s) {
                    Shortcut.CmdTab -> HidItem.Chord(MOD_GUI, Usage.TAB)
                    Shortcut.CmdSpace -> HidItem.Chord(MOD_GUI, Usage.SPACE)
                    Shortcut.MissionControl -> HidItem.Chord(MOD_CTRL, Usage.UP)
                    Shortcut.Copy -> HidItem.Chord(MOD_GUI, Usage.letter('c'))
                    Shortcut.Paste -> HidItem.Chord(MOD_GUI, Usage.letter('v'))
                    Shortcut.Undo -> HidItem.Chord(MOD_GUI, Usage.letter('z'))
                },
            )

        /** The keyboard usage of digit [n] (1–9): HID puts 1–9 at 0x1E–0x26. */
        private fun digit(n: Int): Int = DIGIT_1 + (n - 1)

        private const val DIGIT_1 = 0x1E
    }
}
