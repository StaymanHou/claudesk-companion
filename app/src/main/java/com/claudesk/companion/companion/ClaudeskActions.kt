package com.claudesk.companion.companion

import com.claudesk.companion.hid.TextResult
import com.claudesk.companion.link.Command
import com.claudesk.companion.link.ScrollPanel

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
     * Open Claudesk's project picker for a new workspace. While it is open (`focus.panel` = `picker`), [arrow] up and
     * down, [enter] and [escape] move, pick and cancel in it (M5 WP7).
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

    /**
     * Run [command] in the center-stage workspace (M5 WP7): link only, and only while that workspace offers it. With [on],
     * only if that is still the workspace at center stage ([ClearArm] confirmed it, and Clear can't be undone).
     */
    fun runCommand(
        command: Command,
        on: String? = null,
    ): Press

    /** Type a short reply where the keys land (M5 WP7). Never followed by ⏎ or a send: that is its own press. */
    fun phrase(phrase: Phrase): Press

    /** One scroll-strip gesture on [panel] of the center-stage workspace (M5 WP7): [ScrollSession.begin] first. */
    fun scrollSession(panel: ScrollPanel): ScrollSession
}

/**
 * The shortcut row (⌘Tab, ⌘Space, ⌃↑, ⌘C/V/Z; spec Assumed 1b): macOS's keys, not Claudesk's, so they stay HID chords
 * through the one queue whatever carries Claudesk's keys (M5 WP6; CLAUDE.md "the one HID exception").
 */
fun interface ShortcutKeys {
    fun shortcut(s: Shortcut): Press
}

/** One scroll-strip gesture: nothing is sent unless [begin] says so; always [close] it, from a `finally`. */
interface ScrollSession {
    fun begin(): Press

    /**
     * Positive when the finger moves up, so the content moves up with it, as on any touchscreen (`ScrollMapper`). False
     * when nothing more moves that way (the end of the content, the link down), so a fling can end.
     */
    fun scroll(lines: Int): Boolean

    /** The gesture is over; what it scrolled still goes out. */
    fun close()

    /** Stop now: [close], and what hasn't gone out yet is dropped (a press on the strip during a fling). */
    fun stop()

    /** Where scrolling isn't available: [begin] is [Press.NotSent]. */
    object None : ScrollSession {
        override fun begin(): Press = Press.NotSent

        override fun scroll(lines: Int) = false

        override fun close() = Unit

        override fun stop() = Unit
    }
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

/**
 * The short-reply keys: the operator's most used short messages, counted from their own transcripts and picked by them
 * (M5 WP7, 2026-12-23; uses in the 90 days before, `probes/m5wp7/count-short-replies.py`). To swap one, change its line here
 * and its row in `probes/m4wp3/keys.tsv` (`DriverKeyTableTest` holds the two together): the key and the drivers follow.
 */
enum class Phrase(
    val text: String,
) {
    Continue("continue"), // 118
    AllGood("all good"), // 82
    Ok("ok"), // 54
    Go("go"), // 43
    Yes("yes"), // 29
    Done("done"), // 32
    Approve("approve"), // 17
    HandOff("hand off"), // 27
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
