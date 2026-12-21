package com.claudesk.companion.companion

import android.content.Context
import android.util.Log
import com.claudesk.companion.AppInfo
import com.claudesk.companion.settings.CompanionSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Every key on the Companion screen, with the name the usage record and the logs use (`companion key=<name>`:
 * key names only, never text; M4 rule) and the description device checks find it by. Descriptions start
 * with a word `scripts/check-adb-input-safety.sh` knows as HID-sending ("Workspace ", "Type ", "Arrow ",
 * "Shortcut ", "Esc key"), so a driver that names one must tap it through `dry_tap` or `hid_tap`.
 */
enum class CompanionKey(
    val usageName: String,
    val cap: String,
    val description: String,
    /** 1–9 for an agent key (its ⌘⇧N), else 0. Explicit, so the enum's order can't renumber a workspace. */
    val workspace: Int = 0,
) {
    Agent1("agent1", "", "Workspace 1", 1),
    Agent2("agent2", "", "Workspace 2", 2),
    Agent3("agent3", "", "Workspace 3", 3),
    Agent4("agent4", "", "Workspace 4", 4),
    Agent5("agent5", "", "Workspace 5", 5),
    Agent6("agent6", "", "Workspace 6", 6),
    Agent7("agent7", "", "Workspace 7", 7),
    Agent8("agent8", "", "Workspace 8", 8),
    Agent9("agent9", "", "Workspace 9", 9),

    /** The agent grid's 10th slot (M4 WP8): ⌘⇧N opens Claudesk's project picker. Not an agent key ([workspace] is 0). */
    NewWorkspace("newWorkspace", "+", "Workspace new"),

    /** Bring Claudesk's window forward (M5 WP6, `activate`): a link key with no HID meaning, on the Claudesk line. */
    FocusClaudesk("focusClaudesk", "Focus Claudesk", "Focus Claudesk"),
    Tok1("tok1", "1", "Type 1"),
    Tok2("tok2", "2", "Type 2"),
    Tok3("tok3", "3", "Type 3"),
    Tok4("tok4", "4", "Type 4"),
    Tok5("tok5", "5", "Type 5"),
    TokA("tokA", "A", "Type A"),
    TokB("tokB", "B", "Type B"),
    TokC("tokC", "C", "Type C"),
    Enter("enter", "⏎", "Type Return"),
    Up("up", "↑", "Arrow up"),
    Down("down", "↓", "Arrow down"),
    Left("left", "←", "Arrow left"),
    Right("right", "→", "Arrow right"),
    Esc("esc", "Esc", "Esc key"),
    CmdTab("cmdTab", Shortcut.CmdTab.cap, "Shortcut ⌘Tab"),
    CmdSpace("cmdSpace", Shortcut.CmdSpace.cap, "Shortcut ⌘Space"),
    MissionControl("missionControl", Shortcut.MissionControl.cap, "Shortcut Mission Control"),
    CmdC("cmdC", Shortcut.Copy.cap, "Shortcut ⌘C"),
    CmdV("cmdV", Shortcut.Paste.cap, "Shortcut ⌘V"),
    CmdZ("cmdZ", Shortcut.Undo.cap, "Shortcut ⌘Z"),
    ;

    /** Whether this tile shows the "last sent" outline: only an agent key, and only the one sent last (0 = none yet). */
    fun outlinedAsLastSent(lastAgent: Int): Boolean = workspace > 0 && workspace == lastAgent

    /** Arrows repeat while held (M2 `KeyRepeat`); nothing else does. */
    val repeats: Boolean get() = this == Up || this == Down || this == Left || this == Right

    companion object {
        val AGENTS: List<CompanionKey> = entries.filter { it.workspace > 0 }

        /** The tile grid, read left to right in rows of 5: the nine agent keys, then New workspace in the 10th slot (M4 WP8). */
        val TILES: List<CompanionKey> = AGENTS + NewWorkspace
        val TOKEN_ROW_1: List<CompanionKey> = listOf(Tok1, Tok2, Tok3, Tok4, Tok5)
        val TOKEN_ROW_2: List<CompanionKey> = listOf(TokA, TokB, TokC)
        val SHORTCUTS: List<CompanionKey> = listOf(Esc, CmdTab, CmdSpace, MissionControl, CmdC, CmdV, CmdZ)

        /**
         * Keys that would move the Mac's focus out of the Prompt editor: off while dictation is active (M4 WP5
         * spec AC 8), so a segment can never land in a CC terminal or another app, and no segment needs another
         * ⌘⇧O.
         */
        val FOCUS_MOVING: Set<CompanionKey> = AGENTS.toSet() + setOf(NewWorkspace, CmdTab, CmdSpace, MissionControl, Esc)

        /** Keys that type a character at the caret: refused while a segment types or waits (spec AC 7). */
        val TYPING: Set<CompanionKey> = (TOKEN_ROW_1 + TOKEN_ROW_2 + Enter).toSet()

        /** The keys sent as `keys` to the workspace Claudesk has in focus (M5 WP6 Phase 3): they need one in focus. */
        val KEYS: Set<CompanionKey> = (TOKEN_ROW_1 + TOKEN_ROW_2 + listOf(Enter, Up, Down, Left, Right, Esc)).toSet()

        /**
         * Keys carried by the Claudesk link (M5 WP6): enabled only while it is up, and never sent as keystrokes (prior
         * `companion-talks-to-claudesk-not-the-os`). Only the shortcut row (⌘Tab … ⌘Z) stays HID.
         */
        val LINK: Set<CompanionKey> = (TILES + FocusClaudesk + KEYS).toSet()
    }
}

/**
 * What a Companion key press does: the [ClaudeskActions] call, one `companion key=<name>` log line (names
 * only), one [count] for the usage record (Phase 3; only presses that went out, never a refused one, and a
 * hold once), and the last agent key sent, which the screen outlines (the phone's own memory, not Claudesk's).
 * Pure apart from [log] and [count]; unit-tested.
 */
class CompanionController(
    private val actions: ClaudeskActions,
    /** The shortcut row: always HID chords, a separate path from Claudesk's keys (M5 WP6). */
    private val shortcuts: ShortcutKeys = ShortcutKeys(HidClaudeskActions()::shortcut),
    private val log: (String) -> Unit = { Log.i(AppInfo.LOG_TAG, it) },
    private val count: (String) -> Unit = {},
    /** The Dictate key's half (M4 WP5); none in tests that don't need it. */
    val dictation: Dictation = NoDictation,
) {
    private val _lastAgent = MutableStateFlow(0)

    /** The workspace (1–9) of the last agent key sent, 0 before any. */
    val lastAgent: StateFlow<Int> = _lastAgent.asStateFlow()

    /**
     * Press [key]. [repeat] marks a hold's repeats (arrows): they send, but don't log again, so one hold is
     * one press in the log and in the usage counts.
     */
    fun press(
        key: CompanionKey,
        repeat: Boolean = false,
    ): Press {
        val result = if (blocked(key)) Press.Refused else act(key)
        if (!repeat) record(key.usageName, result)
        if (result.sent && key.workspace > 0) _lastAgent.value = key.workspace
        // Dictation joins its next segment with a space, unless the caret is known to follow a line break.
        if (result.sent && !repeat) {
            if (key == CompanionKey.Enter) {
                dictation.noteNewline()
            } else {
                dictation.noteTyped()
            }
        }
        return result
    }

    /**
     * Whether [key] is available given dictation (spec AC 7–8): focus-moving keys are off while it is active;
     * the typing keys are off while a segment types or waits, so they never jump ahead of recognized speech.
     * The screen disables the focus-moving ones ([enabled]); a press that arrives anyway is refused here.
     */
    private fun blocked(key: CompanionKey): Boolean {
        val v = dictation.view.value
        return (key in CompanionKey.FOCUS_MOVING && v.active) || (key in CompanionKey.TYPING && (v.typing || v.waiting > 0))
    }

    /** Whether the screen shows [key] enabled while dictation is in [active] (link readiness is the screen's own). */
    fun enabled(
        key: CompanionKey,
        active: Boolean,
    ): Boolean = !(active && key in CompanionKey.FOCUS_MOVING)

    /**
     * The screen's one enable rule (M5 WP6): [key]'s carrier is ready ([linkUp] for [CompanionKey.LINK], [hidReady] for
     * the rest: the HID link or the debug dry run), dictation allows it, an agent key has a workspace in its slot
     * ([tiles]), and a `keys` key has a workspace in focus ([hasTarget]). A link key with the link down is therefore
     * never enabled, so it can't be sent as a keystroke.
     */
    fun enabled(
        key: CompanionKey,
        dictating: Boolean,
        linkUp: Boolean,
        hidReady: Boolean,
        tiles: List<TileView>,
        hasTarget: Boolean = true,
    ): Boolean {
        val carrier = if (key in CompanionKey.LINK) linkUp else hidReady
        val slotFilled = key.workspace == 0 || tiles.getOrNull(key.workspace - 1)?.present == true
        val targeted = key !in CompanionKey.KEYS || hasTarget
        return carrier && enabled(key, dictating) && slotFilled && targeted
    }

    /** A tap on the Dictate/Send key: start or stop dictation (M4 WP5); logged and counted like a key. */
    fun dictate(): Press {
        val r = dictation.tap()
        record(UsageNames.DICTATE, r)
        return r
    }

    /**
     * A swipe up past the threshold on the Dictate/Send key. Idle: ⌘↵ now ([sendNow]). While dictation is active
     * (M4 WP9; reverses WP5's refusal): stop, and send once every segment has typed in full, logged and counted
     * as `dictateSend`; the ⌘↵ that follows counts as `send`. A drop, an error, the end timeout, a tap or leaving
     * the mode cancels it ([Dictation.stopAndSend]).
     */
    fun swipeSend(): Press {
        if (!dictation.view.value.active) return sendNow()
        val r = dictation.stopAndSend { sendNow() }
        record(UsageNames.DICTATE_SEND, r)
        return r
    }

    /**
     * ⌘↵, then, only if that went out, ⌘⇧K to show the Docs tab (P2.5, operator: "after the prompt got sent out …
     * automatically switch to the Docs tab"). Claudesk sends the draft inside the ⌘↵ keydown, so the panel switch
     * right after can't lose it.
     */
    private fun sendNow(): Press {
        val r = actions.sendPrompt()
        if (r.sent) {
            actions.showDocs()
            dictation.notePromptSent()
        }
        record(UsageNames.SEND, r)
        return r
    }

    /** A swipe released short of the threshold: nothing sent; logged, so the usage record shows a too-long threshold. */
    fun swipeShort() {
        log("companion key=${UsageNames.SEND_SHORT}")
        count(UsageNames.SEND_SHORT)
    }

    /**
     * A scroll-strip gesture starts: the pointer is put over the CC panel, and the session is returned for the
     * wheel reports, or null when that was refused or not sent (nothing more is sent this gesture).
     */
    fun beginScroll(): ScrollSession? {
        val s = actions.scrollSession()
        val r = s.begin()
        record(UsageNames.SCROLL, r)
        return if (r.sent) s else null
    }

    private fun act(key: CompanionKey): Press =
        when (key) {
            CompanionKey.Agent1, CompanionKey.Agent2, CompanionKey.Agent3, CompanionKey.Agent4, CompanionKey.Agent5,
            CompanionKey.Agent6, CompanionKey.Agent7, CompanionKey.Agent8, CompanionKey.Agent9,
            -> actions.focusWorkspace(key.workspace)
            CompanionKey.NewWorkspace -> actions.newWorkspace()
            CompanionKey.FocusClaudesk -> actions.focusClaudesk()
            CompanionKey.Tok1 -> actions.typeToken(Token.One)
            CompanionKey.Tok2 -> actions.typeToken(Token.Two)
            CompanionKey.Tok3 -> actions.typeToken(Token.Three)
            CompanionKey.Tok4 -> actions.typeToken(Token.Four)
            CompanionKey.Tok5 -> actions.typeToken(Token.Five)
            CompanionKey.TokA -> actions.typeToken(Token.A)
            CompanionKey.TokB -> actions.typeToken(Token.B)
            CompanionKey.TokC -> actions.typeToken(Token.C)
            CompanionKey.Enter -> actions.enter()
            CompanionKey.Up -> actions.arrow(Arrow.Up)
            CompanionKey.Down -> actions.arrow(Arrow.Down)
            CompanionKey.Left -> actions.arrow(Arrow.Left)
            CompanionKey.Right -> actions.arrow(Arrow.Right)
            CompanionKey.Esc -> actions.escape()
            CompanionKey.CmdTab -> shortcuts.shortcut(Shortcut.CmdTab)
            CompanionKey.CmdSpace -> shortcuts.shortcut(Shortcut.CmdSpace)
            CompanionKey.MissionControl -> shortcuts.shortcut(Shortcut.MissionControl)
            CompanionKey.CmdC -> shortcuts.shortcut(Shortcut.Copy)
            CompanionKey.CmdV -> shortcuts.shortcut(Shortcut.Paste)
            CompanionKey.CmdZ -> shortcuts.shortcut(Shortcut.Undo)
        }

    /** One log line per press; the usage record counts it only if it went out (spec Assumed 1). */
    private fun record(
        name: String,
        r: Press,
    ) {
        log(if (r.sent) "companion key=$name" else "companion key=$name ${r.word}")
        if (r.sent) count(name)
    }

    private val Press.word: String
        get() =
            when (this) {
                Press.Sent -> "sent"
                Press.Refused -> "refused"
                Press.NotSent -> "not-sent"
            }
}

/**
 * The one controller for the app's process, so the "last sent" outline survives a mode switch. Its presses are
 * counted into DataStore once [attach] has given it the app's settings (`MainActivity.onCreate`, before any
 * screen exists). Each count is its own write on a background scope; DataStore serializes them.
 */
object CompanionHub {
    @Volatile
    private var settings: CompanionSettings? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun attach(context: Context) {
        if (settings == null) settings = CompanionSettings(context.applicationContext)
        DictationHub.attach(context)
    }

    /** The Claudesk link's half of Companion's keys (M5 WP6): its [LinkClaudeskActions.notice] is shown on the screen. */
    val link: LinkClaudeskActions by lazy { LinkClaudeskActions() }

    val controller: CompanionController by lazy {
        val hid = HidClaudeskActions()
        CompanionController(
            CompanionActions(link, hid),
            shortcuts = ShortcutKeys(hid::shortcut),
            count = { name -> settings?.let { s -> scope.launch { s.countUsage(name) } } },
            // Dictation stays on HID until WP8 moves it to the link as a whole (focus, text, Send + Docs).
            dictation = DictationHub.controller(hid),
        )
    }
}
