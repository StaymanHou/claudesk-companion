package com.claudesk.companion.hid

/**
 * Whether any of the app's activities is started (pure; `UiPresenceTest`). A counter, not a flag: on a
 * clear-task relaunch the new activity's onStart runs before the old one's onStop, so a flag set by both
 * ended at "gone" with the app in front, and the idle stop fired after 20 s (Phase 2 verify-self,
 * 2026-12-11). Returns the new visibility when it changed, else null.
 */
class UiPresence {
    private var started = 0

    val visible: Boolean get() = started > 0

    fun onStart(): Boolean? {
        started++
        return if (started == 1) true else null
    }

    fun onStop(): Boolean? {
        if (started == 0) return null
        started--
        return if (started == 0) false else null
    }
}
