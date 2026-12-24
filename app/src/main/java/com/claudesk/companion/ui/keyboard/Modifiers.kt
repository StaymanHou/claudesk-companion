package com.claudesk.companion.ui.keyboard

import com.claudesk.companion.hid.HidDescriptor
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.KeyMapper
import com.claudesk.companion.hid.Usage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A sticky modifier on the row (arch → "The modifier row"), with its HID bit and its key cap. */
enum class StickyMod(
    val bit: Int,
    val cap: String,
) {
    Cmd(HidDescriptor.MOD_GUI, "⌘"),
    Alt(HidDescriptor.MOD_ALT, "⌥"),
    Ctrl(HidDescriptor.MOD_CTRL, "⌃"),
    Shift(HidDescriptor.MOD_SHIFT, "⇧"),
}

enum class ModState(
    /** The state as the key's description says it ("⌘ armed"), which the drivers and `check-adb-input-safety.sh` look for. */
    val said: String,
) {
    Off("off"),
    Armed("armed"),
    Locked("locked"),
}

/**
 * The row's sticky modifiers, pure and immutable (the UI keeps one in a Compose state):
 * - a tap arms a modifier for the next key, and a tap on an armed or locked one turns it off;
 * - a long press locks it until tapped again;
 * - [consume] after a key: armed ones turn off, locked ones stay.
 */
data class ModifierRowState(
    private val states: Map<StickyMod, ModState> = emptyMap(),
) {
    fun state(m: StickyMod): ModState = states[m] ?: ModState.Off

    fun tap(m: StickyMod) = with(m, if (state(m) == ModState.Off) ModState.Armed else ModState.Off)

    fun longPress(m: StickyMod) = with(m, ModState.Locked)

    /** The HID modifier bits of everything armed or locked. */
    val bits: Int get() = StickyMod.entries.filter { state(it) != ModState.Off }.fold(0) { acc, m -> acc or m.bit }

    /** After a key went out: armed modifiers turn off, locked ones stay. */
    fun consume() = ModifierRowState(states.filterValues { it == ModState.Locked })

    /** "⌘⇧" for the armed and locked modifiers, in the Mac's order (⌃ ⌥ ⇧ ⌘). */
    val caps: String get() = MAC_ORDER.filter { state(it) != ModState.Off }.joinToString("") { it.cap }

    private fun with(
        m: StickyMod,
        s: ModState,
    ) = ModifierRowState(states + (m to s))

    companion object {
        private val MAC_ORDER = listOf(StickyMod.Ctrl, StickyMod.Alt, StickyMod.Shift, StickyMod.Cmd)
    }
}

/** What to send when keyboard input meets armed modifiers. */
sealed interface WithMods {
    /** Send [items], then type [rest] as plain text (the modifiers apply to the first character only). */
    data class Send(
        val items: List<HidItem>,
        val rest: String = "",
    ) : WithMods {
        override fun toString() = "Send(${items.size} items, rest ${ImeCall.len(rest)})"
    }

    /** The combination can't be sent (a character typed with an Option sequence); nothing is sent. */
    data class Refused(
        val notice: String,
    ) : WithMods
}

/**
 * Armed modifiers [bits] applied to keyboard input (arch: "armed sticky modifiers apply to its first
 * character", ⌘ armed + `s` = ⌘S), pure. The first character becomes a chord with the modifiers, and
 * the rest is typed as it is. A first character that needs more than one key (é = ⌥E then E) or that
 * can't be typed at all is refused, with nothing sent (spec Assumed #4). [caps] names the modifiers
 * in the notice.
 */
fun withMods(
    action: ImeAction,
    bits: Int,
    caps: String,
): WithMods =
    when (action) {
        is ImeAction.Keys -> {
            val first = action.keys.first()
            WithMods.Send(listOf(HidItem.Chord(bits or first.mods, first.usage)) + action.keys.drop(1))
        }
        is ImeAction.Type -> {
            val cp = action.text.codePointAt(0)
            val rest = action.text.substring(Character.charCount(cp))
            val keys = KeyMapper.keys(cp)
            val char = String(Character.toChars(cp))
            if (keys == null || keys.size != 1) {
                WithMods.Refused("$caps + $char can't be sent — nothing sent")
            } else {
                WithMods.Send(listOf(HidItem.Chord(bits or keys[0].mods, keys[0].usage)), rest)
            }
        }
    }

/** A non-modifier key on the row: its cap, what screen readers and device checks call it, its usage, and whether it repeats while held. */
enum class RowKey(
    val cap: String,
    val label: String,
    val usage: Int,
    val repeats: Boolean = false,
) {
    Esc("Esc", "Esc key", Usage.ESCAPE),
    Tab("Tab", "Tab key", Usage.TAB),
    Left("←", "Left arrow key", Usage.LEFT, repeats = true),
    Up("↑", "Up arrow key", Usage.UP, repeats = true),
    Down("↓", "Down arrow key", Usage.DOWN, repeats = true),
    Right("→", "Right arrow key", Usage.RIGHT, repeats = true),
    Delete("⌫", "Delete key", Usage.BACKSPACE, repeats = true),
    Return("⏎", "Return key", Usage.ENTER),
    ;

    /** The item one press sends: a plain key, or a chord when modifiers are armed (⌘ + ← = ⌘←). */
    fun item(bits: Int): HidItem = if (bits == 0) HidItem.Key(usage) else HidItem.Chord(bits, usage)
}

/** Hold-to-repeat for arrows and Delete (spec Assumed #6): each repeat is one more atomic key item. */
object KeyRepeat {
    const val FIRST_MS = 400L
    const val EVERY_MS = 50L

    /**
     * While a key is held: [send] once now, again after [FIRST_MS], then every [EVERY_MS], until the
     * caller cancels (the finger lifts). Each [send] queues one whole key item, so the HID key is never
     * held down and the Mac's own auto-repeat never starts. [wait] is `delay` (tests pass their own clock).
     */
    suspend fun whileHeld(
        send: () -> Unit,
        wait: suspend (Long) -> Unit = { delay(it) },
    ) {
        send()
        wait(FIRST_MS)
        while (true) {
            send()
            wait(EVERY_MS)
        }
    }

    /** Start [whileHeld] in [scope]; the caller cancels the job when the hold ends. */
    fun start(
        scope: CoroutineScope,
        send: () -> Unit,
        wait: suspend (Long) -> Unit = { delay(it) },
    ): Job = scope.launch { whileHeld(send, wait) }

    /**
     * One hold of a repeating key: the repeat runs while [release] does, and stops when it returns **or
     * throws**. A gesture is cancelled, not released, when the key is disabled mid-hold (the link dropped,
     * so `pointerInput(enabled)` restarts). Without the `finally`, the orphaned repeat kept sending every
     * [EVERY_MS], and each refused key asked for a reconnect, so once the link came back the keys reached
     * whatever had the Mac's focus (WP4 code-quality review, CRITICAL). `inline`, so [release] can call
     * the gesture scope's restricted suspend functions (`waitForUpOrCancellation`).
     */
    inline fun <T> during(
        scope: CoroutineScope,
        noinline send: () -> Unit,
        noinline wait: suspend (Long) -> Unit = { delay(it) },
        release: () -> T,
    ): T {
        val repeat = start(scope, send, wait)
        try {
            return release()
        } finally {
            repeat.cancel()
        }
    }
}

/**
 * Launch Claudesk (arch → "Launch Claudesk"): ⌘Space (Spotlight) → wait → "Claudesk" → wait → Return,
 * queued together, so no other key or tap lands between them. It isn't atomic: each item is its own HID-thread
 * message, so a link drop can fall in between, and the rest is then refused. The 300 ms waits are tunable after real use.
 */
object LaunchClaudesk {
    const val LABEL = "Launch Claudesk"
    const val WAIT_MS = 300L

    val items: List<HidItem> =
        listOf<HidItem>(HidItem.Chord(HidDescriptor.MOD_GUI, Usage.SPACE), HidItem.Wait(WAIT_MS)) +
            KeyMapper.type("Claudesk").keys +
            listOf(HidItem.Wait(WAIT_MS), HidItem.Key(Usage.ENTER))
}

/**
 * What the row's keys and Launch Claudesk do, out of Compose so the path to the HID layer is testable
 * (`KeyboardBridgeTest`).
 */
object KeyboardActions {
    /** A row key press: the key, chorded with any armed or locked modifiers; returns the modifiers after it (armed ones off). */
    fun pressRowKey(
        key: RowKey,
        mods: ModifierRowState,
    ): ModifierRowState {
        HidHub.send(key.item(mods.bits))
        return if (mods.bits != 0) mods.consume() else mods
    }

    /** Launch Claudesk as one run of queue items. */
    fun launchClaudesk() = HidHub.send(LaunchClaudesk.items)
}
