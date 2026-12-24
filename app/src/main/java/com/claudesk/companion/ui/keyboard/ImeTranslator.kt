package com.claudesk.companion.ui.keyboard

import com.claudesk.companion.hid.HidDescriptor
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.Usage

/** What one soft-keyboard call asks the Mac for. */
sealed interface ImeAction {
    /** Text to type through `KeyMapper` (untypable characters are reported, not dropped). */
    data class Type(
        val text: String,
    ) : ImeAction {
        override fun toString() = "Type(${ImeCall.len(text)})" // never the text in a log or a test failure
    }

    /** Named keys (Backspace, Return, arrows …), in order. */
    data class Keys(
        val keys: List<HidItem.Key>,
    ) : ImeAction
}

/**
 * The bridge's translation (arch → "KeyboardMode: the soft-keyboard bridge", design A), pure:
 * - `commitText(t)` types t;
 * - composing text is sent only when it is committed (`commitText` replaces it, `finishComposingText`
 *   commits it as it stands), so Gboard's voice typing, whose partials arrive as `setComposingText`,
 *   types only its finished words (M4 WP7);
 * - Gboard's auto-correct (plain-text field since M4 WP7) arrives as `deleteSurroundingText(n, 0)` +
 *   `commitText(fixed)`: n Backspaces, then the fixed word; its `commitCorrection` sends nothing;
 * - `deleteSurroundingText(n, m)` is n Backspaces and m forward Deletes;
 * - a key *down* event for Backspace, Delete, Return, Tab, Esc or an arrow is that key (repeats
 *   included, so a held Backspace keeps deleting); modifier-only events (Shift around a capital) and
 *   key ups are dropped: the case is already in the committed text;
 * - an editor action is Return;
 * - everything else (corrections, completions, selection, batches, getters) sends nothing.
 *
 * One instance serves the screen: `SessionStart` and `SessionEnd` clear what was composing. Not thread-safe (the main thread drives it).
 */
class ImeTranslator {
    private var composing = ""

    fun translate(call: ImeCall): ImeAction? =
        when (call) {
            is ImeCall.CommitText -> {
                composing = ""
                type(call.text)
            }
            is ImeCall.SetComposingText -> {
                composing = call.text?.toString().orEmpty()
                null
            }
            ImeCall.FinishComposingText -> {
                val t = composing
                composing = ""
                type(t)
            }
            is ImeCall.DeleteSurroundingText ->
                keys(List(call.beforeLength.coerceAtLeast(0)) { BACKSPACE } + List(call.afterLength.coerceAtLeast(0)) { DELETE })
            is ImeCall.SendKeyEvent ->
                if (call.action == ImeCall.ACTION_DOWN) {
                    KEYS[call.keyCode]?.let { usage ->
                        val shift = if (call.metaState and META_SHIFT_ON != 0) HidDescriptor.MOD_SHIFT else 0
                        ImeAction.Keys(listOf(HidItem.Key(usage, shift)))
                    }
                } else {
                    null
                }
            is ImeCall.PerformEditorAction -> keys(listOf(HidItem.Key(Usage.ENTER)))
            is ImeCall.SessionStart, ImeCall.SessionEnd -> {
                composing = ""
                null
            }
            is ImeCall.Other, is ImeCall.ReportedSelection -> null
        }

    private fun type(text: CharSequence?): ImeAction? = text?.toString()?.takeIf { it.isNotEmpty() }?.let(ImeAction::Type)

    private fun keys(keys: List<HidItem.Key>): ImeAction? = keys.takeIf { it.isNotEmpty() }?.let(ImeAction::Keys)

    companion object {
        private val BACKSPACE = HidItem.Key(Usage.BACKSPACE)
        private val DELETE = HidItem.Key(Usage.DELETE_FORWARD)

        /** `KeyEvent.META_SHIFT_ON`, copied so this file needs no Android class. */
        private const val META_SHIFT_ON = 0x1

        /** Android key codes (`KeyEvent.KEYCODE_*`) the bridge acts on → HID usages. */
        private val KEYS: Map<Int, Int> =
            mapOf(
                67 to Usage.BACKSPACE, // KEYCODE_DEL
                112 to Usage.DELETE_FORWARD, // KEYCODE_FORWARD_DEL
                66 to Usage.ENTER, // KEYCODE_ENTER
                160 to Usage.ENTER, // KEYCODE_NUMPAD_ENTER
                61 to Usage.TAB, // KEYCODE_TAB
                111 to Usage.ESCAPE, // KEYCODE_ESCAPE
                19 to Usage.UP, // KEYCODE_DPAD_UP
                20 to Usage.DOWN, // KEYCODE_DPAD_DOWN
                21 to Usage.LEFT, // KEYCODE_DPAD_LEFT
                22 to Usage.RIGHT, // KEYCODE_DPAD_RIGHT
            )
    }
}
