package com.claudesk.companion.ui.keyboard

import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.PlatformTextInputModifierNode
import androidx.compose.ui.platform.establishTextInputSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Makes the element a soft-keyboard target backed by [HidInputConnection] (design A of
 * arch → "KeyboardMode: the soft-keyboard bridge"). Put it **before** the element's `focusable()`:
 * while that focus target is focused, a text input session runs and the keyboard is shown; losing
 * focus ends it. Changing [restartKey] while focused restarts the session (a fresh `EditorInfo`; bump
 * it to bring the keyboard back after the user hid it).
 */
fun Modifier.hidTextInput(
    sink: ImeCallSink,
    restartKey: Int,
): Modifier = this.then(HidTextInputElement(sink, restartKey))

private data class HidTextInputElement(
    val sink: ImeCallSink,
    val restartKey: Int,
) : ModifierNodeElement<HidTextInputNode>() {
    override fun create() = HidTextInputNode(sink, restartKey)

    override fun update(node: HidTextInputNode) {
        val restart = node.restartKey != restartKey
        node.sink = sink
        node.restartKey = restartKey
        if (restart) node.restart()
    }
}

private class HidTextInputNode(
    var sink: ImeCallSink,
    var restartKey: Int,
) : Modifier.Node(),
    PlatformTextInputModifierNode,
    FocusEventModifierNode {
    private var focused = false
    private var session: Job? = null

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.isFocused == focused) return
        focused = focusState.isFocused
        if (focused) start() else stop()
    }

    fun restart() {
        if (!focused) return
        stop()
        start()
    }

    private fun start() {
        val sink = sink
        session =
            coroutineScope.launch {
                try {
                    establishTextInputSession {
                        val imm = view.context.getSystemService(InputMethodManager::class.java)
                        // Runs once startInputMethod below has restarted input for our request.
                        launch { imm.showSoftInput(view, 0) }
                        startInputMethod { outAttrs ->
                            // The framework may ask more than once per session (seen on the Pixel: twice,
                            // closing the first), so each call gets its own connection.
                            val connection =
                                HidInputConnection(sink) { sel -> imm.updateSelection(view, sel, sel, -1, -1) }
                            outAttrs.inputType = EditorFlags.inputType()
                            outAttrs.imeOptions = EditorFlags.imeOptions()
                            outAttrs.initialSelStart = connection.cursor
                            outAttrs.initialSelEnd = connection.cursor
                            outAttrs.initialCapsMode = 0
                            outAttrs.setInitialSurroundingText("")
                            sink.onCall(ImeCall.SessionStart(outAttrs.inputType, outAttrs.imeOptions))
                            connection
                        }
                    }
                } finally {
                    sink.onCall(ImeCall.SessionEnd)
                }
            }
    }

    private fun stop() {
        session?.cancel()
        session = null
    }

    override fun onDetach() {
        stop()
        focused = false
    }
}
