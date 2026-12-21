package com.claudesk.companion.companion

import com.claudesk.companion.link.ClaudeskView
import com.claudesk.companion.link.DisplayState

/**
 * Where Companion's keys land (M5 WP6 Phase 3, WBS 6.3; pure): the workspace Claudesk has in focus and its key target
 * (`focus.panel`), shown on the Claudesk line. [claudeskBehind] is information only: it never gates a key.
 */
data class KeyTarget(
    val name: String,
    val panel: com.claudesk.companion.link.Panel,
    val claudeskBehind: Boolean,
) {
    /**
     * The line's text, panel first so a long name is what gets cut, never where keys land (operator, 2026-12-21):
     * "terminal → <name>", "prompt → …", "picker → …" or "other → …", then " · Claudesk is behind".
     */
    val text: String get() = "${panel.wire} → $name" + if (claudeskBehind) " · Claudesk is behind" else ""

    /** The device checks' test tag: `target-<panel>`. */
    val tag: String get() = "target-${panel.wire}"

    companion object {
        /** From the link's view; null without a workspace in focus (the keys are then off). */
        fun of(view: ClaudeskView): KeyTarget? {
            val f = view.focus ?: return null
            val id = f.workspaceId ?: return null
            val w = view.workspaces.firstOrNull { it.workspaceId == id } ?: return null
            return KeyTarget(w.name, f.panel, !f.claudeskActive)
        }
    }
}

/** One agent tile (M5 WP6): filmstrip slot [slot] (1–9) and the workspace in it, if any. */
data class TileView(
    val slot: Int,
    val workspaceId: String?,
    /** Claudesk's workspace name (shown on the tile, never logged). */
    val name: String?,
    val state: DisplayState?,
    /** The workspace Claudesk has at center stage (`focus.workspace_id`): the outlined tile. */
    val centerStage: Boolean,
) {
    val present: Boolean get() = workspaceId != null
}

/**
 * The agent tiles from the link's [ClaudeskView] (M5 WP6, WBS 6.2; pure, `CompanionTilesTest`): slot n is the workspace
 * Claudesk reports with `slot: n`, so the tiles read like its filmstrip; a workspace from the 10th tile on (`slot:
 * null`, no ⌘⇧digit reaches it) has no tile. The outline follows Claudesk's center stage, not the phone's last press
 * (the link knows the truth; M4's `lastAgent` was a guess).
 */
object CompanionTiles {
    const val SLOTS = 9

    fun of(view: ClaudeskView): List<TileView> =
        (1..SLOTS).map { n ->
            val w = view.workspaces.firstOrNull { it.slot == n }
            TileView(n, w?.workspaceId, w?.name, w?.displayState, w != null && w.workspaceId == view.focus?.workspaceId)
        }

    /** The workspace id in slot [n], or null (empty slot, or n outside 1–9). */
    fun idAt(
        view: ClaudeskView,
        n: Int,
    ): String? = if (n in 1..SLOTS) view.workspaces.firstOrNull { it.slot == n }?.workspaceId else null

    /**
     * The status dot's colour (ARGB) for [state]: Claudesk's own `App.css` status-dot palette, confirmed by Claudesk
     * M21 (WBS 6.2). No red: `[PRIOR: red-means-error-only]`.
     */
    fun dotArgb(state: DisplayState): Long =
        when (state) {
            DisplayState.Running -> 0xFFD97757
            DisplayState.Idle -> 0xFF6E7681
            DisplayState.AwaitingInput -> 0xFF539BF5
            DisplayState.BackgroundWork -> 0xFFA371F7
            DisplayState.Unknown -> 0xFF484F58
        }
}
