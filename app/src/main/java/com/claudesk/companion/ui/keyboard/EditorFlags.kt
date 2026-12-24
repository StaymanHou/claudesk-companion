package com.claudesk.companion.ui.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * The `EditorInfo` flags the keyboard bridge reports (arch → "KeyboardMode: the soft-keyboard
 * bridge"): plain text, no suggestion strip asked for, no auto-capitalisation (the Android half of
 * M1's `hello` → `Hello`), and no fullscreen extract UI.
 *
 * Plain text, not the visible-password variation (M4 WP7, operator 2026-12-17): Gboard then offers
 * its mic (voice typing) and glide. The accepted cost (M2 WP2 config B): Gboard auto-corrects anyway
 * (`deleteSurroundingText` + `commitText`, which the bridge types as Backspaces + text), drops its
 * number row, and long-press gives digit hints. Gboard's mic also needs personalized learning allowed:
 * with `IME_FLAG_NO_PERSONALIZED_LEARNING` (its incognito mode) it shows "Voice input not supported here"
 * in every field type (M4 WP7 device probe, 2026-12-17), so that flag is gone too (operator: "drop it,
 * get the mic"), and Gboard may learn typed words as in any other app.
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
     * No editor action (Enter is a plain Return, not Done/Go/Send) and no extract UI. Under this Gboard sends
     * Enter as a `KEYCODE_ENTER` key event (WP2). No `IME_FLAG_NO_PERSONALIZED_LEARNING`: it turns Gboard's mic off.
     */
    const val IME_OPTIONS: Int =
        EditorInfo.IME_ACTION_NONE or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI

    /**
     * Debug-only overrides (`--ei imeInputType N` / `--ei imeOptions N`, set from src/debug's
     * `CompanionDebugExtras`; nothing in the release build sets them): every text input session from the next
     * one on reports these instead, until a negative value resets them or the process restarts, so a device probe can compare what Gboard offers under other flags. Null = the pinned value.
     */
    @Volatile var debugInputType: Int? = null

    @Volatile var debugImeOptions: Int? = null

    fun inputType(): Int = debugInputType ?: INPUT_TYPE

    fun imeOptions(): Int = debugImeOptions ?: IME_OPTIONS
}
