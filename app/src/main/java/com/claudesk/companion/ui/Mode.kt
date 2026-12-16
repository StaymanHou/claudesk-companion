package com.claudesk.companion.ui

/**
 * The app's modes, one tap apart (prior `one-interface-no-app-switching`). Companion joined in M4 WP3;
 * Session (M6) joins as it arrives. The selected mode is remembered across launches
 * (`CompanionSettings.lastMode`, restored through [fromName]).
 */
enum class Mode(
    val label: String,
) {
    KeyboardMouse("Keyboard & mouse"),
    Companion("Companion"),
    ;

    // Named, because an unnamed companion object is called `Companion` and would clash with the entry above.
    companion object Lookup {
        val DEFAULT: Mode = KeyboardMouse

        /** Restores a saved mode by name, falling back to [DEFAULT] for unknown or missing names. */
        fun fromName(name: String?): Mode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
