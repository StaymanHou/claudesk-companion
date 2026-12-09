package com.claudesk.companion.ui

/**
 * The app's modes, one tap apart (prior `one-interface-no-app-switching`). Milestone 2 has one;
 * Companion (M4) and Session (M6) join this enum as they arrive.
 */
enum class Mode(
    val label: String,
) {
    KeyboardMouse("Keyboard & mouse"),
    ;

    companion object {
        val DEFAULT: Mode = KeyboardMouse

        /** Restores a saved mode by name, falling back to [DEFAULT] for unknown or missing names. */
        fun fromName(name: String?): Mode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
