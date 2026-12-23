package com.claudesk.companion.companion

import com.claudesk.companion.hid.TextResult

/**
 * The companion's vocabulary of Claudesk operations (arch → `ClaudeskActions`): the stable seam. Companion
 * UI calls only this, never `HidHub` or `HidService`. M4's implementation, [HidClaudeskActions], sends
 * Claudesk's existing hotkeys over Bluetooth HID; M5 moves the calls onto the link one by one ([CompanionActions]
 * routes each, WP6–WP8, prior `companion-talks-to-claudesk-not-the-os`). The shortcut row is not Claudesk's: it is
 * [ShortcutKeys], always HID. Every call reports what became of it ([Press]), so the UI can give a `Reject` haptic
 * when nothing was sent.
 */
interface ClaudeskActions {
    /** `focus_workspace` for the workspace in filmstrip slot [n] (1–9). Claudesk comes to the front and focuses that workspace's CC terminal. */
    fun focusWorkspace(n: Int): Press

    /**
     * Open Claudesk's project picker for a new workspace (⌘⇧N, `newWorkspaceChord.ts`; Claudesk listens for it while
     * a workspace is open). The project is chosen on the Mac (M4 WP8; arrow-key picking is an M5 request).
     */
    fun newWorkspace(): Press

    /** Focus the Prompt editor, caret at the end (⌘⇧O on Claudesk ≥ v0.11.3, M4 WP1). Dictate's first step (WP5). */
    fun focusPrompt(): Press

    /**
     * Type one dictated segment at the caret as one stoppable run (M4 WP5; arch → `deliverText`). Dictation
     * focuses the Prompt editor once, when it starts; this never focuses and is never followed by ⌘↵.
     * [onResult] gets the run's result once, possibly synchronously, possibly from the HID thread.
     */
    fun deliverText(
        text: String,
        onResult: (TextResult) -> Unit,
    )

    /** Send the Prompt draft (⌘↵). */
    fun sendPrompt(): Press

    /**
     * Show the right panel's Docs tab (⌘⇧K; Claudesk's workflow-features gate on). The swipe-to-send follows a
     * sent prompt with it (operator, 2026-12-16: Docs is where they spend most of their time after sending).
     */
    fun showDocs(): Press

    /** Type one answer token where focus is: CC's menu takes it, or the Prompt editor gets the character. */
    fun typeToken(token: Token): Press

    fun arrow(dir: Arrow): Press

    /** Return: a newline in the Prompt editor (M4 WP1), Enter in CC's terminal. */
    fun enter(): Press

    fun escape(): Press

    /** Bring Claudesk's window forward (M5 WP6, `activate`): link only; HID has no such key ([Press.NotSent]). */
    fun focusClaudesk(): Press

    /** One scroll-strip gesture (spec AC 10c): call [ScrollSession.begin] first, then wheel, then close. */
    fun scrollSession(): ScrollSession
}

/**
 * The shortcut row (⌘Tab, ⌘Space, ⌃↑, ⌘C/V/Z; spec Assumed 1b): macOS's keys, not Claudesk's, so they stay HID chords
 * through the one queue whatever carries Claudesk's keys (M5 WP6; CLAUDE.md "the one HID exception").
 */
fun interface ShortcutKeys {
    fun shortcut(s: Shortcut): Press
}

/**
 * One scroll-strip gesture. The Mac scrolls whatever is under its pointer, so [begin] first puts the pointer
 * over the Claude Code panel ([PointerHoming]); [wheel] then scrolls; [close] ends the gesture (always call it,
 * from a `finally`).
 */
interface ScrollSession {
    fun begin(): Press

    /** Wheel notches: positive scrolls as a finger moving up does on the trackpad (M2 `ScrollMapper`). */
    fun wheel(notches: Int)

    fun close()
}

/** What became of one action. */
sealed interface Press {
    /** Queued for the Mac (or logged, in the debug dry run). */
    data object Sent : Press

    /** Refused while the stored password or a text run types: nothing queued (prior `visible-block-over-silent-buffer`). */
    data object Refused : Press

    /** Not sent: no running link, or an argument outside the action's range (e.g. workspace 10). */
    data object NotSent : Press

    val sent: Boolean get() = this == Sent
}

/** The answer tokens (backlog SURFACE-2026-12-08-M4-DICTATION-DESIGN-INPUTS: `1`–`5` cover 87 %, `A`–`C` 93 %). */
enum class Token(
    val text: String,
) {
    One("1"),
    Two("2"),
    Three("3"),
    Four("4"),
    Five("5"),
    A("A"),
    B("B"),
    C("C"),
}

enum class Arrow {
    Up,
    Down,
    Left,
    Right,
}

/** The shortcut row (spec Assumed 1b): hard-coded, one line each to swap. */
enum class Shortcut(
    val cap: String,
) {
    CmdTab("⌘Tab"),
    CmdSpace("⌘Space"),
    MissionControl("⌃↑"),
    Copy("⌘C"),
    Paste("⌘V"),
    Undo("⌘Z"),
}
