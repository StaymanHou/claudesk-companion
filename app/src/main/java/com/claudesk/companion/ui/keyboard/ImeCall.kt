package com.claudesk.companion.ui.keyboard

/**
 * One call the soft keyboard made on our [HidInputConnection] (or a session boundary), as plain
 * data, so the formatting is pure and JVM-testable. WP2 logs these to read what Gboard does per
 * keystroke; WP4 translates the edit calls into HID reports.
 *
 * The edit calls a keyboard bridge must act on have their own types. Everything else (getters,
 * cursor and batch bookkeeping) is an [Other] carrying its method name and arguments.
 */
sealed interface ImeCall {
    /** One logcat line (without the `IME ` prefix). Never contains a raw newline. */
    fun logLine(): String

    data class SessionStart(
        val inputType: Int,
        val imeOptions: Int,
        val sentinel: Boolean,
    ) : ImeCall {
        override fun logLine() = "session start inputType=${hex(inputType)} imeOptions=${hex(imeOptions)} sentinel=${onOff(sentinel)}"
    }

    data object SessionEnd : ImeCall {
        override fun logLine() = "session end"
    }

    data class CommitText(
        val text: CharSequence?,
        val newCursorPosition: Int,
    ) : ImeCall {
        override fun logLine() = "commitText(${quote(text)}, $newCursorPosition)"
    }

    data class SetComposingText(
        val text: CharSequence?,
        val newCursorPosition: Int,
    ) : ImeCall {
        override fun logLine() = "setComposingText(${quote(text)}, $newCursorPosition)"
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

    /** Any other call. [args] are formatted with [arg]; [result] is what we answered, if anything. */
    data class Other(
        val method: String,
        val args: List<Any?> = emptyList(),
        val result: Any? = NO_RESULT,
    ) : ImeCall {
        override fun logLine(): String {
            val call = "$method(${args.joinToString(", ") { arg(it) }})"
            return if (result === NO_RESULT) call else "$call -> ${arg(result)}"
        }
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

        private fun onOff(b: Boolean) = if (b) "on" else "off"

        fun arg(v: Any?): String =
            when (v) {
                null -> "null"
                is CharSequence -> quote(v)
                else -> v.toString()
            }

        /**
         * Quotes text for one log line: control characters, quotes and backslashes are escaped, so a
         * committed newline shows as `\n`. Text with non-ASCII gets its code points appended
         * (`"é" [U+00E9]`), so a precomposed é and an e + combining accent can be told apart.
         */
        fun quote(text: CharSequence?): String {
            if (text == null) return "null"
            val s = text.toString()
            val out = StringBuilder("\"")
            for (ch in s) {
                when {
                    ch == '"' -> out.append("\\\"")
                    ch == '\\' -> out.append("\\\\")
                    ch == '\n' -> out.append("\\n")
                    ch == '\r' -> out.append("\\r")
                    ch == '\t' -> out.append("\\t")
                    ch.code < 0x20 || ch.code == 0x7f -> out.append("\\u%04x".format(ch.code))
                    else -> out.append(ch)
                }
            }
            out.append('"')
            if (s.any { it.code > 0x7e }) {
                out.append(" [")
                out.append(s.codePoints().toArray().joinToString(" ") { "U+%04X".format(it) })
                out.append(']')
            }
            return out.toString()
        }
    }
}
