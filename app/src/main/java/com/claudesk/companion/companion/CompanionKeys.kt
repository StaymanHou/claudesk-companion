package com.claudesk.companion.companion

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.claudesk.companion.AppInfo
import com.claudesk.companion.link.Command
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.ScrollPanel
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
 * "Shortcut ", "Esc key", "Command ", "Phrase "), so a driver that names one must tap it through `dry_tap` or `hid_tap`.
 */
enum class CompanionKey(
    val usageName: String,
    val cap: String,
    val description: String,
    /** 1–9 for an agent key (its ⌘⇧N), else 0. Explicit, so the enum's order can't renumber a workspace. */
    val workspace: Int = 0,
    /** The Claudesk command this key runs (M5 WP7), hidden while the center-stage workspace doesn't offer it. */
    val command: Command? = null,
    /** The short reply this key types (M5 WP7). */
    val phrase: Phrase? = null,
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
    FocusClaudesk("focusClaudesk", "Focus", "Focus Claudesk"),

    /** `run_command` on the center-stage workspace (M5 WP7). The screen asks for a second tap on Clear ([ClearArm]). */
    Clear("clear", "Clear", "Command Clear", command = Command.Clear),
    Restore("restore", "Restore", "Command Restore", command = Command.SessionRestore),

    /** Opens the center-stage workspace's session in the Claude app (M6): Remote Control on, then [SessionHandoff]. */
    RemoteControl("rc", "RC", "Command RC", command = Command.RemoteSession),
    Tok1("tok1", "1", "Type 1"),
    Tok2("tok2", "2", "Type 2"),
    Tok3("tok3", "3", "Type 3"),
    Tok4("tok4", "4", "Type 4"),
    Tok5("tok5", "5", "Type 5"),
    TokA("tokA", "A", "Type A"),
    TokB("tokB", "B", "Type B"),
    TokC("tokC", "C", "Type C"),
    Enter("enter", "⏎", "Type Return"),

    // The short replies (M5 WP7). Everything but the usage name comes from [Phrase]; the usage
    // names are numbers, since the logs never carry text that was typed.
    Phrase1("phrase1", Phrase.entries[0]),
    Phrase2("phrase2", Phrase.entries[1]),
    Phrase3("phrase3", Phrase.entries[2]),
    Phrase4("phrase4", Phrase.entries[3]),
    Phrase5("phrase5", Phrase.entries[4]),
    Phrase6("phrase6", Phrase.entries[5]),
    Phrase7("phrase7", Phrase.entries[6]),
    Phrase8("phrase8", Phrase.entries[7]),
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

    constructor(usageName: String, phrase: Phrase) : this(usageName, phrase.text, "Phrase ${phrase.text}", phrase = phrase)

    /** Arrows repeat while held (M2 `KeyRepeat`); nothing else does. */
    val repeats: Boolean get() = this == Up || this == Down || this == Left || this == Right

    companion object {
        val AGENTS: List<CompanionKey> = entries.filter { it.workspace > 0 }

        /** The tile grid, read left to right in rows of 5: the nine agent keys, then New workspace in the 10th slot (M4 WP8). */
        val TILES: List<CompanionKey> = AGENTS + NewWorkspace
        val CLAUDESK_LINE: List<CompanionKey> = listOf(FocusClaudesk, Clear, Restore, RemoteControl)
        val TOKEN_ROW_1: List<CompanionKey> = listOf(Tok1, Tok2, Tok3, Tok4, Tok5)
        val TOKEN_ROW_2: List<CompanionKey> = listOf(TokA, TokB, TokC)

        val PHRASE_ROW_1: List<CompanionKey> = listOf(Phrase1, Phrase2, Phrase3, Phrase4)
        val PHRASE_ROW_2: List<CompanionKey> = listOf(Phrase5, Phrase6, Phrase7, Phrase8)
        val ARROW_ROW: List<CompanionKey> = listOf(Left, Up, Down, Right)

        /** The top row as laid out, not its carrier: Esc is a link key ([KEYS]), the rest are HID chords. */
        val SHORTCUT_ROW_LAYOUT: List<CompanionKey> = listOf(Esc, CmdTab, CmdSpace, MissionControl, CmdC, CmdV, CmdZ)

        /**
         * Keys that would take the operator away from the Prompt they dictate into: off while dictation is active (M4
         * WP5 spec AC 8). The words themselves are safe since M5 WP8 (they go to the pinned workspace, whatever has the
         * focus), so the shortcut row stays on: the operator may look at another app while they talk (2026-12-23). Clear and
         * Restore are off too (M5 WP7): they act on the session the words are meant for. RC is off (M6): it leaves Companion,
         * which would stop the mic.
         */
        val FOCUS_MOVING: Set<CompanionKey> =
            AGENTS.toSet() + setOf(NewWorkspace, Clear, Restore, RemoteControl, Esc)

        /** Keys that type a character at the caret: refused while a segment types or waits (spec AC 7). */
        val TYPING: Set<CompanionKey> = (TOKEN_ROW_1 + TOKEN_ROW_2 + Enter + PHRASE_ROW_1 + PHRASE_ROW_2).toSet()

        /** The keys sent as `keys` to the workspace Claudesk has in focus (M5 WP6 Phase 3): they need one in focus. */
        val KEYS: Set<CompanionKey> = TYPING + ARROW_ROW + Esc

        /** Of [KEYS], the ones that work the project picker while it is open (M5 WP7); the others are off then. */
        val PICKER: Set<CompanionKey> = setOf(Up, Down, Enter, Esc)

        /**
         * Keys carried by the Claudesk link (M5 WP6): enabled only while it is up, and never sent as keystrokes (prior
         * `companion-talks-to-claudesk-not-the-os`). Only the shortcut row (⌘Tab … ⌘Z) stays HID.
         */
        val LINK: Set<CompanionKey> = (TILES + CLAUDESK_LINE + KEYS).toSet()
    }
}

/**
 * What a Companion key press does: the [ClaudeskActions] call, one `companion key=<name>` log line (names
 * only), one [count] for the usage record (Phase 3; only presses that went out, never a refused one, and a
 * hold once).
 * Pure apart from [log] and [count]; unit-tested.
 */
class CompanionController(
    private val actions: ClaudeskActions,
    /** The shortcut row: always HID chords, a separate path from Claudesk's keys (M5 WP6). */
    private val shortcuts: ShortcutKeys,
    private val log: (String) -> Unit = { Log.i(AppInfo.LOG_TAG, it) },
    private val count: (String) -> Unit = {},
    /** The Dictate key's half (M4 WP5); none in tests that don't need it. */
    val dictation: Dictation = NoDictation,
    /** Runs a link callback on the main thread, where [dictation] lives. */
    private val onMain: (() -> Unit) -> Unit = { it() },
) {
    /**
     * Press [key]. [repeat] marks a hold's repeats (arrows): they send, but don't log again, so one hold is
     * one press in the log and in the usage counts. [on] is the workspace a confirmed Clear was armed for: it runs there
     * or not at all.
     */
    fun press(
        key: CompanionKey,
        repeat: Boolean = false,
        on: String? = null,
    ): Press {
        val result = if (blocked(key)) Press.Refused else act(key, on)
        if (!repeat) record(key.usageName, result)
        // Dictation joins its next segment with a space, unless the caret is known to follow a line break.
        // Only the keys that go into a Prompt count: a tile or ⌘Tab types nothing.
        if (result.sent && !repeat && key in CompanionKey.KEYS) {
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
     * the rest: the HID link or the debug dry run), dictation allows it, and what Claudesk shows ([ctx]) gives it
     * something to act on: an agent key a workspace in its slot, a command key a workspace that offers it, a `keys` key
     * a workspace at center stage. While the project picker is open only [CompanionKey.PICKER] work it, with or without
     * a workspace. While dictating, a `keys` key needs the pinned workspace's **Prompt** as its target ([pinned]; M5
     * WP8): until the first words land, Claudesk may still send keys to the terminal. A link key with the link down is
     * never enabled, so it can't be sent as a keystroke. RC is off while its last tap waits ([rcWaiting]; M6).
     */
    fun enabled(
        key: CompanionKey,
        dictating: Boolean,
        linkUp: Boolean,
        hidReady: Boolean,
        ctx: KeyContext,
        pinned: String? = null,
        rcWaiting: Boolean = false,
    ): Boolean {
        if (key == CompanionKey.RemoteControl && rcWaiting) return false
        val carrier = if (key in CompanionKey.LINK) linkUp else hidReady
        val actsOn =
            when {
                key.workspace > 0 -> ctx.tiles.getOrNull(key.workspace - 1)?.present == true
                key.command != null -> !ctx.picker && ctx.commands?.contains(key.command) == true
                key in CompanionKey.KEYS ->
                    when {
                        dictating -> ctx.prompt != null && ctx.prompt == pinned
                        ctx.picker -> key in CompanionKey.PICKER
                        else -> ctx.center != null
                    }
                else -> true
            }
        return carrier && enabled(key, dictating) && actsOn
    }

    /**
     * Whether [key] is on the screen at all: a command key is hidden while the center-stage workspace doesn't offer its
     * command (WBS 7.2). With no workspace there (the link down) it stays, disabled, so the row doesn't jump.
     */
    fun visible(
        key: CompanionKey,
        ctx: KeyContext,
    ): Boolean = key.command == null || ctx.commands == null || key.command in ctx.commands

    /** The first tap on Clear ([ClearArm]): nothing sent, so logged but not counted. */
    fun clearArmed() = log("companion key=${CompanionKey.Clear.usageName} armed")

    /**
     * Whether the Dictate/Send key works (M5 WP8): the link is up and a workspace is at center stage to dictate into or
     * send, with no project picker over it. A running dictation can always be stopped.
     */
    fun dictateEnabled(
        dictating: Boolean,
        linkUp: Boolean,
        ctx: KeyContext,
    ): Boolean = dictating || (linkUp && ctx.dictateTo != null)

    /** A tap on the Dictate/Send key: start or stop dictation (M4 WP5); logged and counted like a key. */
    fun dictate(): Press {
        val r = dictation.tap()
        record(UsageNames.DICTATE, r)
        return r
    }

    /** A long press on the Dictate/Send key (M5 WP8): English or 中文 from the next dictation on. Sends nothing, so not counted. */
    fun switchLanguage(): Press {
        val r = dictation.switchLanguage()
        log(if (r.sent) "companion key=dictateLang" else "companion key=dictateLang ${r.word}")
        return r
    }

    /**
     * A swipe up past the threshold on the Dictate/Send key. Idle: Claudesk sends the center-stage workspace's draft now
     * ([sendNow]). While dictation is active (M4 WP9): stop, and send the pinned workspace's once every segment has been
     * delivered, logged and counted as `dictateSend`; the send that follows counts as `send`. A failed delivery, an
     * error, the end timeout, a tap or leaving the mode cancels it ([Dictation.stopAndSend]). Another swipe while
     * that send waits changes nothing, so it isn't logged or counted again.
     */
    fun swipeSend(): Press {
        if (!dictation.view.value.active) return sendNow(null)
        if (dictation.view.value.sendArmed) return Press.Sent
        val r = dictation.stopAndSend { sendNow(it) }
        record(UsageNames.DICTATE_SEND, r)
        return r
    }

    /**
     * `send_prompt` (M5 WP8). The spacing is reset only once Claudesk says it went: a refused send leaves the draft.
     */
    private fun sendNow(workspaceId: String?): Press {
        val r = actions.sendPrompt(workspaceId) { sent -> onMain { dictation.notePromptSent(sent) } }
        record(UsageNames.SEND, r)
        return r
    }

    /** A swipe released short of the threshold: nothing sent; logged, so the usage record shows a too-long threshold. */
    fun swipeShort() {
        log("companion key=${UsageNames.SEND_SHORT}")
        count(UsageNames.SEND_SHORT)
    }

    private val _scrollPanel = MutableStateFlow(ScrollPanel.Left)

    /** The panel the scroll strip moves (M5 WP7): left (Claude Code) until toggled; kept while the app's process lives. */
    val scrollPanel: StateFlow<ScrollPanel> = _scrollPanel.asStateFlow()

    fun toggleScrollPanel() {
        val p = if (_scrollPanel.value == ScrollPanel.Left) ScrollPanel.Right else ScrollPanel.Left
        _scrollPanel.value = p
        log("companion scrollPanel=${p.wire}")
    }

    /**
     * Whether the strip works: the link is up, a workspace is at center stage and the project picker isn't over it.
     * Dictation doesn't matter: scrolling never moves the caret.
     */
    fun scrollEnabled(
        linkUp: Boolean,
        ctx: KeyContext,
    ): Boolean = linkUp && ctx.center != null && !ctx.picker

    /** A scroll-strip gesture starts on [scrollPanel]; null when it can't (nothing is sent this gesture). */
    fun beginScroll(): ScrollSession? {
        val s = actions.scrollSession(_scrollPanel.value)
        val r = s.begin()
        record(UsageNames.SCROLL, r)
        return if (r.sent) s else null
    }

    private fun act(
        key: CompanionKey,
        on: String?,
    ): Press =
        when (key) {
            CompanionKey.Agent1, CompanionKey.Agent2, CompanionKey.Agent3, CompanionKey.Agent4, CompanionKey.Agent5,
            CompanionKey.Agent6, CompanionKey.Agent7, CompanionKey.Agent8, CompanionKey.Agent9,
            -> actions.focusWorkspace(key.workspace)
            CompanionKey.NewWorkspace -> actions.newWorkspace()
            CompanionKey.FocusClaudesk -> actions.focusClaudesk()
            CompanionKey.Clear -> actions.runCommand(Command.Clear, on)
            CompanionKey.Restore -> actions.runCommand(Command.SessionRestore, on)
            CompanionKey.RemoteControl -> actions.runCommand(Command.RemoteSession, on)
            CompanionKey.Tok1 -> actions.typeToken(Token.One)
            CompanionKey.Tok2 -> actions.typeToken(Token.Two)
            CompanionKey.Tok3 -> actions.typeToken(Token.Three)
            CompanionKey.Tok4 -> actions.typeToken(Token.Four)
            CompanionKey.Tok5 -> actions.typeToken(Token.Five)
            CompanionKey.TokA -> actions.typeToken(Token.A)
            CompanionKey.TokB -> actions.typeToken(Token.B)
            CompanionKey.TokC -> actions.typeToken(Token.C)
            CompanionKey.Enter -> actions.enter()
            CompanionKey.Phrase1, CompanionKey.Phrase2, CompanionKey.Phrase3, CompanionKey.Phrase4,
            CompanionKey.Phrase5, CompanionKey.Phrase6, CompanionKey.Phrase7, CompanionKey.Phrase8,
            -> actions.phrase(checkNotNull(key.phrase))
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
 * The one controller for the app's process, so dictation's state survives a mode switch. Its presses are
 * counted into DataStore once [attach] has given it the app's settings (`MainActivity.onCreate`, before any
 * screen exists). Each count is its own write on a background scope; DataStore serializes them.
 */
object CompanionHub {
    @Volatile
    private var settings: CompanionSettings? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    fun attach(context: Context) {
        launcher.attach(context)
        if (settings == null) settings = CompanionSettings(context.applicationContext)
        DictationHub.attach(context)
    }

    private val mainTimer =
        HandoffTimer { ms, task ->
            val r = Runnable { task() }
            main.postDelayed(r, ms)
            val cancel: () -> Unit = { main.removeCallbacks(r) }
            cancel
        }

    /** Opens the RC key's sessions in the Claude app (M6). */
    @SuppressLint("StaticFieldLeak") // it only ever holds the APPLICATION context (as AndroidLinkDeps)
    val launcher = ClaudeAppLauncher()

    /** The Claudesk link's half of Companion's keys (M5 WP6): its [LinkClaudeskActions.notice] is shown on the screen. */
    val link: LinkClaudeskActions by lazy {
        LinkClaudeskActions(opener = launcher, timer = mainTimer).also { a ->
            LinkHub.onState(a::onLinkState)
            LinkHub.onRemoteSession(a::onRemoteSession)
        }
    }

    val controller: CompanionController by lazy {
        CompanionController(
            link,
            shortcuts = HidShortcuts(),
            count = { name -> settings?.let { s -> scope.launch { s.countUsage(name) } } },
            dictation = DictationHub.controller(link),
            onMain = { f -> main.post(f) },
        )
    }
}
