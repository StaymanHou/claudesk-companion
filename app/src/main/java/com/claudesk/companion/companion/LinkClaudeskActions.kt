package com.claudesk.companion.companion

import android.util.Log
import com.claudesk.companion.AppInfo
import com.claudesk.companion.link.ClaudeskView
import com.claudesk.companion.link.Command
import com.claudesk.companion.link.ErrorCode
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkProtocol
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.Panel
import com.claudesk.companion.link.PickerAction
import com.claudesk.companion.link.Request
import com.claudesk.companion.link.ScrollPanel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What [LinkClaudeskActions] needs of the link: [LinkHub] in production ([LinkHubPort]), a fake in tests. */
interface LinkPort {
    val state: StateFlow<LinkState>
    val view: StateFlow<ClaudeskView>

    fun request(
        request: Request,
        onResult: (LinkHub.RequestResult) -> Unit,
    )
}

object LinkHubPort : LinkPort {
    override val state: StateFlow<LinkState> get() = LinkHub.state
    override val view: StateFlow<ClaudeskView> get() = LinkHub.view

    override fun request(
        request: Request,
        onResult: (LinkHub.RequestResult) -> Unit,
    ) = LinkHub.request(request, onResult)
}

/**
 * Something Claudesk (or the link) said no to, shown above the keys (M5 WP6 P2.5): [text] is Claudesk's own plain
 * words when it sent some (e.g. `surface_absent`'s "macOS did not bring Claudesk forward…"), else the phone's. [seq]
 * tells two equal notices apart, so the second still buzzes. Never logged: the engine logs the type and code only.
 */
data class CompanionNotice(
    val text: String,
    val seq: Long,
)

/**
 * Companion's Claudesk keys as link requests (M5 WP6; prior `companion-talks-to-claudesk-not-the-os`): they work
 * whether Claudesk is in front or not, and with the link down they are [Press.NotSent] with nothing sent, never a
 * keystroke.
 * - **Phase 2:** an agent tile → `focus_workspace` (the workspace in that filmstrip slot), New → `new_workspace`,
 *   Focus Claudesk → `activate`.
 * - **Phase 3:** tokens, ⏎, arrows and Esc → `keys` to the workspace Claudesk reports in focus (`focus.workspace_id`;
 *   Claudesk routes them to that workspace's terminal or Prompt; none in focus → [Press.NotSent]). **At most one `keys`
 *   request is in flight**: presses that arrive meanwhile (a held arrow's repeats, quick taps) queue in order and go as
 *   the next request, batched per workspace up to [MAX_KEYS], so a slow link never piles up requests and nothing is
 *   reordered. A failed `keys` drops what was queued behind it and says how many (prior
 *   `visible-block-over-silent-buffer`): typing on after an unknown outcome could land keys in the wrong state.
 * - **WP7 Phase 3:** the scroll strip → `scroll`, in a line of its own ([LinkScroll]).
 * - **WP7:** Clear and Restore → `run_command` on the center-stage workspace; a short reply → its text as `keys` tokens
 *   ([phraseTokens]); while Claudesk's project picker is open, ↑ ↓ ⏎ Esc → `picker`, and the keys with no meaning there
 *   are [Press.NotSent]. All of them share the `keys` queue, so a Clear or a pick never overtakes the keys before it.
 *
 * [Press.Sent] means the request was handed to a live link (or queued behind one); its answer comes later, on the
 * link's thread: an `ok` is silent, anything else becomes the [notice]. Pure apart from [link] and [log]
 * (unit-tested with a fake). Logs carry counts only, never a key's text.
 */
class LinkClaudeskActions(
    private val link: LinkPort = LinkHubPort,
    private val log: (String) -> Unit = { Log.i(AppInfo.LOG_TAG, it) },
) {
    private val _notice = MutableStateFlow<CompanionNotice?>(null)

    /** The latest refusal or failure, until [clearNotice] (the next press, or the screen's timeout). */
    val notice: StateFlow<CompanionNotice?> = _notice.asStateFlow()
    private var seq = 0L

    /** Filmstrip slot [n] (1–9): `focus_workspace` with that workspace's id; no workspace there → [Press.NotSent]. */
    fun focusWorkspace(n: Int): Press {
        val id = CompanionTiles.idAt(link.view.value, n) ?: return Press.NotSent
        return send(Request.FocusWorkspace(id))
    }

    fun newWorkspace(): Press = send(Request.NewWorkspace)

    fun focusClaudesk(): Press = send(Request.Activate)

    fun typeToken(token: Token): Press = keys(listOf(token.text))

    /** The reply's text only, all of it in one request; never a ⏎ or a send. */
    fun phrase(phrase: Phrase): Press = keys(phraseTokens(phrase.text))

    fun arrow(dir: Arrow): Press =
        when (dir) {
            Arrow.Up -> pickerOr(PickerAction.Up, "up")
            Arrow.Down -> pickerOr(PickerAction.Down, "down")
            Arrow.Left -> keys(listOf("left"))
            Arrow.Right -> keys(listOf("right"))
        }

    /** Return: a newline in the Prompt (Claudesk: never a send), Enter in the terminal, the pick in the project picker. */
    fun enter(): Press = pickerOr(PickerAction.Enter, "enter")

    fun escape(): Press = pickerOr(PickerAction.Cancel, "esc")

    /** [command] on the center-stage workspace (and only if that is [on], when given), if it offers it; not while the project picker covers it. */
    fun runCommand(
        command: Command,
        on: String? = null,
    ): Press {
        val v = link.view.value
        val ws = v.workspaces.firstOrNull { it.workspaceId == v.focus?.workspaceId } ?: return Press.NotSent
        if (on != null && ws.workspaceId != on) return Press.NotSent
        if (pickerOpen() || command !in ws.commands) return Press.NotSent
        return offer(Single(Request.RunCommand(ws.workspaceId, command)))
    }

    private fun pickerOpen(): Boolean =
        link.view.value.focus
            ?.panel == Panel.Picker

    private fun pickerOr(
        action: PickerAction,
        key: String,
    ): Press = if (pickerOpen()) offer(Single(Request.Picker(action))) else keys(listOf(key))

    /** One request's worth of work in the ordered queue; [size] counts presses, for the queue's limit and the notice. */
    private sealed interface Work {
        val size: Int
    }

    private class Batch(
        val workspaceId: String,
        val keys: MutableList<String>,
    ) : Work {
        override val size get() = keys.size
    }

    private class Single(
        val request: Request,
    ) : Work {
        override val size get() = 1
    }

    private val queueLock = Any()
    private var inFlight: Work? = null
    private val queue = ArrayDeque<Work>()

    /** `keys` entries (protocol v1 named keys or tokens) for the focused workspace, kept together in one request. */
    private fun keys(k: List<String>): Press {
        if (pickerOpen()) return Press.NotSent
        val ws =
            link.view.value.focus
                ?.workspaceId ?: return Press.NotSent
        return offer(Batch(ws, k.toMutableList()))
    }

    /** Sends [w] now, or queues it behind the request in flight (joining the last batch if it can); see the class doc. */
    private fun offer(w: Work): Press {
        if (link.state.value !is LinkState.Up) return Press.NotSent
        synchronized(queueLock) {
            if (inFlight != null) {
                if (queue.sumOf { it.size } + w.size > MAX_QUEUED) return Press.Refused
                val last = queue.lastOrNull()
                if (w is Batch && last is Batch && last.workspaceId == w.workspaceId && last.size + w.size <= MAX_KEYS) {
                    last.keys += w.keys
                } else {
                    queue.addLast(w)
                }
                return Press.Sent
            }
            inFlight = w
        }
        clearNotice()
        sendWork(w)
        return Press.Sent
    }

    private fun sendWork(w: Work) {
        val r =
            when (w) {
                is Batch -> {
                    log("companion keys batch n=${w.size}")
                    Request.Keys(w.workspaceId, w.keys.toList())
                }
                is Single -> w.request
            }
        link.request(r) { onWorkResult(w, it) }
    }

    private fun onWorkResult(
        w: Work,
        r: LinkHub.RequestResult,
    ) {
        val next: Work?
        var dropped = 0
        synchronized(queueLock) {
            if (inFlight !== w) return // [onLinkState] already gave up on it
            if (r == LinkHub.RequestResult.Ok) {
                next = queue.removeFirstOrNull()
            } else {
                dropped = queue.sumOf { it.size }
                queue.clear()
                next = null
            }
            inFlight = next
        }
        if (dropped > 0) log("companion keys dropped n=$dropped")
        noticeFor(r)?.let { show(if (dropped > 0) "$it ($dropped more ${if (dropped == 1) "key" else "keys"} not sent.)" else it) }
        next?.let { sendWork(it) }
    }

    /**
     * The link's state changed: once it isn't up, no answer is coming, so nothing stays in flight. The engine settles
     * every request before it leaves `Up`, so this only matters if a callback was ever lost (the keys would stick).
     */
    fun onLinkState(s: LinkState) {
        if (s is LinkState.Up) return
        synchronized(queueLock) {
            inFlight = null
            queue.clear()
        }
        synchronized(scrollLock) {
            scrollInFlight = null
            scrollPending.clear()
            scrollStuck.clear()
        }
    }

    // ---------------------------------------------------------------- the scroll strip (WP7 Phase 3)

    private data class ScrollTarget(
        val workspaceId: String,
        val panel: ScrollPanel,
    )

    private val scrollLock = Any()

    /** The one `scroll` request in flight, if any. Its own line, apart from the keys': a slow scroll never holds a key. */
    private var scrollInFlight: ScrollTarget? = null
    private val scrollPending = LinkedHashMap<ScrollTarget, Int>()

    /** Per target, the direction (sign) Claudesk refused in the current gesture, e.g. at the end of the content. */
    private val scrollStuck = mutableMapOf<ScrollTarget, Int>()

    fun scrollSession(panel: ScrollPanel): ScrollSession = LinkScroll(panel)

    /**
     * One drag on the strip → `scroll` on the workspace at center stage when it began. One request is in flight at a
     * time; what the finger adds meanwhile is summed into the next one, so a slow link gets fewer, larger requests and
     * loses nothing. A refusal drops that panel's sum and ignores that direction there until the finger turns or lifts, and ends a
     * fling. The end of the content ([NOTHING_TO_SCROLL]) is silent (operator, 2026-12-23: not an error); any other
     * refusal shows Claudesk's words, once.
     */
    private inner class LinkScroll(
        private val panel: ScrollPanel,
    ) : ScrollSession {
        private var target: ScrollTarget? = null
        private var steps = 0
        private var lines = 0

        override fun begin(): Press {
            val v = link.view.value
            val ws = v.workspaces.firstOrNull { it.workspaceId == v.focus?.workspaceId }
            if (link.state.value !is LinkState.Up || ws == null || pickerOpen()) return Press.NotSent
            val t = ScrollTarget(ws.workspaceId, panel)
            target = t
            synchronized(scrollLock) { scrollStuck.remove(t) }
            clearNotice()
            return Press.Sent
        }

        override fun scroll(lines: Int): Boolean {
            val t = target ?: return false
            if (link.state.value !is LinkState.Up) return false
            if (lines == 0) return true
            synchronized(scrollLock) {
                val dir = if (lines > 0) 1 else -1
                if (dir == scrollStuck[t]) return false
                scrollStuck.remove(t)
                scrollPending[t] = (scrollPending[t] ?: 0) + lines
            }
            steps++
            this.lines += lines
            sendScroll()
            return true
        }

        override fun close() = end("")

        override fun stop() {
            val t = target ?: return
            val dropped = synchronized(scrollLock) { scrollPending.remove(t) ?: 0 }
            end(" stopped dropped=$dropped")
        }

        private fun end(how: String) {
            if (target != null) log("companion scroll end panel=${panel.wire} steps=$steps lines=$lines$how")
            target = null
        }
    }

    /** Sends the oldest pending sum if nothing is in flight; what exceeds the protocol's clamp waits for the next one. */
    private fun sendScroll() {
        val t: ScrollTarget
        val n: Int
        synchronized(scrollLock) {
            if (scrollInFlight != null) return
            scrollPending.values.removeAll { it == 0 }
            val (k, sum) = scrollPending.entries.firstOrNull() ?: return
            t = k
            n = sum.coerceIn(-LinkProtocol.SCROLL_CLAMP, LinkProtocol.SCROLL_CLAMP)
            if (sum == n) scrollPending.remove(k) else scrollPending[k] = sum - n
            scrollInFlight = t
        }
        log("companion scroll panel=${t.panel.wire} lines=$n")
        link.request(Request.Scroll(t.workspaceId, t.panel, n)) { r ->
            synchronized(scrollLock) {
                if (scrollInFlight !== t) return@request // [onLinkState] already gave up on it
                scrollInFlight = null
                if (r != LinkHub.RequestResult.Ok) {
                    scrollPending.remove(t)
                    scrollStuck[t] = if (n > 0) 1 else -1
                }
            }
            if (!isEndOfContent(r)) noticeFor(r)?.let { show(it) }
            sendScroll()
        }
    }

    /** Clears [notice], or only [n] when given (a timeout must not clear a newer notice). */
    fun clearNotice(n: CompanionNotice? = null) {
        if (n == null) {
            _notice.value = null
        } else {
            _notice.compareAndSet(n, null)
        }
    }

    private fun send(r: Request): Press {
        if (link.state.value !is LinkState.Up) return Press.NotSent
        clearNotice()
        link.request(r) { res -> noticeFor(res)?.let { show(it) } }
        return Press.Sent
    }

    @Synchronized
    private fun show(text: String) {
        _notice.value = CompanionNotice(text, ++seq)
    }

    private fun isEndOfContent(r: LinkHub.RequestResult): Boolean =
        r is LinkHub.RequestResult.Error && r.error.code == ErrorCode.SurfaceAbsent && r.error.message == NOTHING_TO_SCROLL

    companion object {
        /**
         * Claudesk's words for a scroll that moved nothing (its `panelScroll.ts`). The code is `surface_absent`, shared
         * with real refusals, so the words tell them apart; were they to change, the notice would just show again.
         */
        const val NOTHING_TO_SCROLL = "Nothing to scroll in that direction."

        /**
         * [text] as `keys` tokens of at most [LinkProtocol.MAX_TOKEN_CHARS] characters that join back to it. A piece that
         * happens to spell a named key ("up", "enter") goes letter by letter, or Claudesk would press that key.
         */
        fun phraseTokens(text: String): List<String> =
            text.chunked(LinkProtocol.MAX_TOKEN_CHARS).flatMap { c ->
                if (c in LinkProtocol.NAMED_KEYS) c.map { it.toString() } else listOf(c)
            }

        /** What the screen says for a request's end; null for `ok`. Claudesk's own words win when it sent some. */
        fun noticeFor(r: LinkHub.RequestResult): String? =
            when (r) {
                LinkHub.RequestResult.Ok -> null
                is LinkHub.RequestResult.Error ->
                    r.error.message
                        .trim()
                        .takeIf { it.isNotEmpty() } ?: when (r.error.code) {
                        ErrorCode.UnknownWorkspace -> "That workspace is gone from Claudesk."
                        ErrorCode.SurfaceAbsent -> "Claudesk can't do that right now."
                        ErrorCode.Timeout -> "Claudesk didn't finish that in time."
                        else -> "Claudesk couldn't do that."
                    }
                is LinkHub.RequestResult.RefusedLocally ->
                    if (r.reason == "held_after_timeout") {
                        "Keys paused: an earlier request timed out. They resume once Claudesk catches up."
                    } else {
                        "Not sent: Claudesk would refuse it."
                    }
                LinkHub.RequestResult.TimedOut -> "No answer from Claudesk."
                LinkHub.RequestResult.Dropped -> "The link dropped before Claudesk answered."
                LinkHub.RequestResult.LinkOff -> NOT_SENT_LINK_OFF
            }

        const val NOT_SENT_LINK_OFF = "Not sent: the Claudesk link is off."

        /** Protocol v1's `keys` limit (Claudesk §E 7). */
        const val MAX_KEYS = 64

        /** Presses queued behind the one in flight; more are refused (a stuck link must not buffer a burst). */
        const val MAX_QUEUED = 64
    }
}
