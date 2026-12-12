package com.claudesk.companion.ui.keyboard

/**
 * One call the soft keyboard made on our [HidInputConnection] (or a session boundary), as plain
 * data, so the formatting is pure and JVM-testable. [ImeTranslator] turns the edit calls into keys.
 *
 * The edit calls a keyboard bridge must act on have their own types. Everything else (getters,
 * cursor and batch bookkeeping) is an [Other] carrying its method name and arguments.
 *
 * **Never the text** (SURFACE-2026-12-09-M2-WP4-TYPED-TEXT-IN-LOGCAT): what the operator types goes to the
 * Mac, passwords included, so [logLine] and `toString` show only call kinds and lengths
 * (`commitText(len=1, 1)`), in every build.
 */
sealed interface ImeCall {
    /** One logcat line (without the `IME ` prefix). Never contains a raw newline. */
    fun logLine(): String

    data class SessionStart(
        val inputType: Int,
        val imeOptions: Int,
    ) : ImeCall {
        override fun logLine() = "session start inputType=${hex(inputType)} imeOptions=${hex(imeOptions)}"
    }

    data object SessionEnd : ImeCall {
        override fun logLine() = "session end"
    }

    data class CommitText(
        val text: CharSequence?,
        val newCursorPosition: Int,
    ) : ImeCall {
        override fun logLine() = "commitText(${len(text)}, $newCursorPosition)"

        override fun toString() = logLine()
    }

    data class SetComposingText(
        val text: CharSequence?,
        val newCursorPosition: Int,
    ) : ImeCall {
        override fun logLine() = "setComposingText(${len(text)}, $newCursorPosition)"

        override fun toString() = logLine()
    }

    data object FinishComposingText : ImeCall {
        override fun logLine() = "finishComposingText()"
    }

    data class DeleteSurroundingText(
        val beforeLength: Int,
        val afterLength: Int,
        val inCodePoints: Boolean = false,
    ) : ImeCall {
        override fun logLine() =
            (if (inCodePoints) "deleteSurroundingTextInCodePoints" else "deleteSurroundingText") +
                "($beforeLength, $afterLength)"
    }

    /** A key event; [keyName] is `KeyEvent.keyCodeToString(keyCode)`, resolved on the Android side. */
    data class SendKeyEvent(
        val action: Int,
        val keyCode: Int,
        val keyName: String,
        val metaState: Int,
        val repeatCount: Int,
    ) : ImeCall {
        override fun logLine(): String {
            val act =
                when (action) {
                    ACTION_DOWN -> "DOWN"
                    ACTION_UP -> "UP"
                    else -> "action=$action"
                }
            val meta = if (metaState != 0) " meta=${hex(metaState)}" else ""
            val repeat = if (repeatCount != 0) " repeat=$repeatCount" else ""
            return "sendKeyEvent($act $keyName($keyCode)$meta$repeat)"
        }
    }

    data class PerformEditorAction(
        val editorAction: Int,
    ) : ImeCall {
        override fun logLine() = "performEditorAction(${hex(editorAction)})"
    }

    /** Any other call. [args] are formatted with [arg] (text as its length); [result] is what we answered, if anything. */
    data class Other(
        val method: String,
        val args: List<Any?> = emptyList(),
        val result: Any? = NO_RESULT,
    ) : ImeCall {
        override fun logLine(): String {
            val call = "$method(${args.joinToString(", ") { arg(it) }})"
            return if (result === NO_RESULT) call else "$call -> ${arg(result)}"
        }

        override fun toString() = logLine()
    }

    /** A selection report we sent back to the keyboard (`InputMethodManager.updateSelection`). */
    data class ReportedSelection(
        val selection: Int,
    ) : ImeCall {
        override fun logLine() = "-> updateSelection($selection, $selection)"
    }

    companion object {
        /** `KeyEvent.ACTION_DOWN` / `ACTION_UP`, copied so this file needs no Android class. */
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1

        /** Marks an [Other] that returned nothing worth logging (a void method). */
        val NO_RESULT = Any()

        fun hex(v: Int): String = "0x" + Integer.toHexString(v)

        fun arg(v: Any?): String =
            when (v) {
                null -> "null"
                is CharSequence -> len(v)
                else -> v.toString()
            }

        /** Text as its length in code points (`len=3`), never its content: an emoji is 1. */
        fun len(text: CharSequence?): String = if (text == null) "null" else "len=${Character.codePointCount(text, 0, text.length)}"
    }
}
