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
 * focus ends it. Changing [sentinel], [visiblePassword] or [restartKey] while focused restarts the
 * session (a fresh `EditorInfo`; bump [restartKey] to bring the keyboard back after the user hid it).
 * [visiblePassword] = false is the WP2 probe variant ([EditorFlags.INPUT_TYPE_NO_PASSWORD_VARIATION]).
 */
fun Modifier.hidTextInput(
    sink: ImeCallSink,
    sentinel: Boolean,
    restartKey: Int,
    visiblePassword: Boolean = true,
): Modifier = this.then(HidTextInputElement(sink, sentinel, restartKey, visiblePassword))

private data class HidTextInputElement(
    val sink: ImeCallSink,
    val sentinel: Boolean,
    val restartKey: Int,
    val visiblePassword: Boolean,
) : ModifierNodeElement<HidTextInputNode>() {
    override fun create() = HidTextInputNode(sink, sentinel, restartKey, visiblePassword)

    override fun update(node: HidTextInputNode) {
        val restart =
            node.sentinel != sentinel || node.restartKey != restartKey || node.visiblePassword != visiblePassword
        node.sink = sink
        node.sentinel = sentinel
        node.restartKey = restartKey
        node.visiblePassword = visiblePassword
        if (restart) node.restart()
    }
}

private class HidTextInputNode(
    var sink: ImeCallSink,
    var sentinel: Boolean,
    var restartKey: Int,
    var visiblePassword: Boolean,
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
        val sentinel = sentinel
        val inputType = EditorFlags.inputType(visiblePassword)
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
                                HidInputConnection(sink, sentinel) { sel -> imm.updateSelection(view, sel, sel, -1, -1) }
                            outAttrs.inputType = inputType
                            outAttrs.imeOptions = EditorFlags.IME_OPTIONS
                            outAttrs.initialSelStart = connection.cursor
                            outAttrs.initialSelEnd = connection.cursor
                            outAttrs.initialCapsMode = 0
                            outAttrs.setInitialSurroundingText(if (sentinel) EditorFlags.SENTINEL else "")
                            sink.onCall(ImeCall.SessionStart(outAttrs.inputType, outAttrs.imeOptions, sentinel))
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
