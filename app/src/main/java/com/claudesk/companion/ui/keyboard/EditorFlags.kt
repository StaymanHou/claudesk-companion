package com.claudesk.companion.ui.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * The `EditorInfo` flags the keyboard bridge reports (arch → "KeyboardMode: the soft-keyboard
 * bridge"): plain text, no suggestion strip asked for, no auto-capitalisation (the Android half of
 * M1's `hello` → `Hello`), nothing learned from what's typed, and no fullscreen extract UI.
 *
 * Plain text, not the visible-password variation (M4 WP7, operator 2026-12-17): Gboard then offers
 * its mic (voice typing) and glide. The accepted cost (M2 WP2 config B): Gboard auto-corrects anyway
 * (`deleteSurroundingText` + `commitText`, which the bridge types as Backspaces + text), drops its
 * number row, and long-press gives digit hints.
 *
 * Pure: the `InputType` / `EditorInfo` constants are compile-time constants, so the values are
 * unit-testable on the JVM.
 */
object EditorFlags {
    /** Plain text, no suggestions. No variation, no `CAP_*`, no `AUTO_CORRECT`, no `MULTI_LINE`. */
    const val INPUT_TYPE: Int =
        InputType.TYPE_CLASS_TEXT or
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
