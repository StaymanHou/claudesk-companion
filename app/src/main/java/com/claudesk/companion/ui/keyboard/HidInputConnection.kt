package com.claudesk.companion.ui.keyboard

import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo

/** Receives every call the soft keyboard makes on the bridge ([HidImeSink] types them on the Mac). */
fun interface ImeCallSink {
    fun onCall(call: ImeCall)
}

/**
 * The soft keyboard's editor, with **no local text**: the Mac's focused field is the document
 * (arch → "KeyboardMode: the soft-keyboard bridge"). Every call goes to [sink]. The getters answer
 * as an empty editor: Gboard sends `KEYCODE_DEL` for Backspace even then (WP2), so no placeholder text
 * is needed.
 *
 * After each edit (outside a batch, or when the outermost batch ends) the cursor is reported back
 * through [reportSelection] at 0 with no composing region, so the keyboard never builds up a model
 * of text that isn't here.
 *
 * Key events and editor actions are consumed (logged, answered `true`) and never dispatched to the
 * view. The connection is not thread-safe: Android calls it on the main thread (`getHandler` = null).
 */
class HidInputConnection(
    private val sink: ImeCallSink,
    private val reportSelection: (Int) -> Unit,
) : InputConnection {
    private var batchDepth = 0
    private var editedInBatch = false

    /** The cursor position the getters and selection reports describe: always 0, the editor is empty. */
    val cursor: Int = 0

    private fun edit(call: ImeCall): Boolean {
        sink.onCall(call)
        if (batchDepth > 0) editedInBatch = true else report()
        return true
    }

    private fun report() {
        sink.onCall(ImeCall.ReportedSelection(cursor))
        reportSelection(cursor)
    }

    private fun <T> answer(
        method: String,
        args: List<Any?>,
        result: T,
    ): T {
        sink.onCall(ImeCall.Other(method, args, result))
        return result
    }

    private fun note(
        method: String,
        vararg args: Any?,
    ): Boolean {
        sink.onCall(ImeCall.Other(method, args.toList()))
        return true
    }

    // ---- edits [HidImeSink] turns into keys on the Mac: commit, composing, delete, key events, editor action ----

    override fun commitText(
        text: CharSequence?,
        newCursorPosition: Int,
    ) = edit(ImeCall.CommitText(text, newCursorPosition))

    override fun setComposingText(
        text: CharSequence?,
        newCursorPosition: Int,
    ) = edit(ImeCall.SetComposingText(text, newCursorPosition))

    override fun finishComposingText() = edit(ImeCall.FinishComposingText)

    override fun deleteSurroundingText(
        beforeLength: Int,
        afterLength: Int,
    ) = edit(ImeCall.DeleteSurroundingText(beforeLength, afterLength))

    override fun deleteSurroundingTextInCodePoints(
        beforeLength: Int,
        afterLength: Int,
    ) = edit(ImeCall.DeleteSurroundingText(beforeLength, afterLength, inCodePoints = true))

    override fun sendKeyEvent(event: KeyEvent): Boolean =
        edit(
            ImeCall.SendKeyEvent(
                action = event.action,
                keyCode = event.keyCode,
                keyName = KeyEvent.keyCodeToString(event.keyCode),
                metaState = event.metaState,
                repeatCount = event.repeatCount,
            ),
        )

    override fun performEditorAction(editorAction: Int) = edit(ImeCall.PerformEditorAction(editorAction))

    // ---- edits consumed and logged, never typed: corrections are informational (the corrected text
    // arrives through commitText), and completions, content, selection, composing regions and context-menu
    // actions have nothing to act on in an editor with no text ----

    override fun commitCompletion(text: CompletionInfo?) = edit(ImeCall.Other("commitCompletion", listOf(text?.text)))

    override fun commitCorrection(correctionInfo: CorrectionInfo?) = edit(ImeCall.Other("commitCorrection", listOf(correctionInfo?.offset)))

    override fun commitContent(
        inputContentInfo: InputContentInfo,
        flags: Int,
        opts: Bundle?,
    ) = edit(ImeCall.Other("commitContent", listOf(flags)))

    override fun setComposingRegion(
        start: Int,
        end: Int,
    ) = edit(ImeCall.Other("setComposingRegion", listOf(start, end)))

    override fun setSelection(
        start: Int,
        end: Int,
    ) = edit(ImeCall.Other("setSelection", listOf(start, end)))

    override fun performContextMenuAction(id: Int) = edit(ImeCall.Other("performContextMenuAction", listOf(id)))

    // ---- getters: an empty editor ----

    override fun getTextBeforeCursor(
        n: Int,
        flags: Int,
    ): CharSequence = answer("getTextBeforeCursor", listOf(n, flags), "")

    override fun getTextAfterCursor(
        n: Int,
        flags: Int,
    ): CharSequence = answer("getTextAfterCursor", listOf(n, flags), "")

    override fun getSelectedText(flags: Int): CharSequence? = answer("getSelectedText", listOf(flags), null)

    override fun getCursorCapsMode(reqModes: Int): Int = answer("getCursorCapsMode", listOf(reqModes), 0)

    override fun getExtractedText(
        request: ExtractedTextRequest?,
        flags: Int,
    ): ExtractedText {
        val et =
            ExtractedText().apply {
                text = ""
                startOffset = 0
                selectionStart = cursor
                selectionEnd = cursor
                partialStartOffset = -1
                partialEndOffset = -1
            }
        sink.onCall(ImeCall.Other("getExtractedText", listOf(flags), "empty sel=$cursor"))
        return et
    }

    // ---- batch and meta bookkeeping ----

    override fun beginBatchEdit(): Boolean {
        batchDepth++
        return note("beginBatchEdit")
    }

    override fun endBatchEdit(): Boolean {
        note("endBatchEdit")
        if (batchDepth > 0) batchDepth--
        if (batchDepth == 0 && editedInBatch) {
            editedInBatch = false
            report()
        }
        return batchDepth > 0
    }

    override fun clearMetaKeyStates(states: Int) = note("clearMetaKeyStates", states)

    override fun reportFullscreenMode(enabled: Boolean) = note("reportFullscreenMode", enabled)

    override fun performPrivateCommand(
        action: String?,
        data: Bundle?,
    ) = note("performPrivateCommand", action)

    override fun requestCursorUpdates(cursorUpdateMode: Int) = answer("requestCursorUpdates", listOf(cursorUpdateMode), false)

    override fun getHandler(): Handler? = null

    override fun closeConnection() {
        sink.onCall(ImeCall.Other("closeConnection"))
        batchDepth = 0
        editedInBatch = false
    }
}
