package com.claudesk.companion.ui.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * The `EditorInfo` flags the keyboard bridge reports (arch → "KeyboardMode: the soft-keyboard
 * bridge"). They ask the soft keyboard for key-like behaviour: plain text, no suggestions, no
 * auto-correct, no auto-capitalisation (the Android half of M1's `hello` → `Hello`), nothing
 * learned from what's typed, and no fullscreen extract UI.
 *
 * Pure: the `InputType` / `EditorInfo` constants are compile-time constants, so the values are
 * unit-testable on the JVM.
 */
object EditorFlags {
    /** Text, visible-password variation, no suggestions. No `CAP_*`, no `AUTO_CORRECT`, no `MULTI_LINE`. */
    const val INPUT_TYPE: Int =
        InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

    /**
     * No editor action (Enter is a plain Return, not Done/Go/Send), nothing learned, no extract UI.
     * Under this Gboard sends Enter as a `KEYCODE_ENTER` key event (WP2).
     */
    const val IME_OPTIONS: Int =
        EditorInfo.IME_ACTION_NONE or
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI
}
