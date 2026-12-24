package com.claudesk.companion.companion

import android.util.Log
import com.claudesk.companion.AppInfo
import com.claudesk.companion.link.ClaudeskView
import com.claudesk.companion.link.Command
import com.claudesk.companion.link.ErrorCode
import com.claudesk.companion.link.Inbound
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkProtocol
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.Panel
import com.claudesk.companion.link.PickerAction
import com.claudesk.companion.link.Request
import com.claudesk.companion.link.ScrollPanel
import com.claudesk.companion.speech.Delivery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What [LinkClaudeskActions] needs of the link: [LinkHub] in production ([LinkHubPort]), a fake in tests. */
interface LinkPort {
    val state: StateFlow<LinkState>
    val view: StateFlow<ClaudeskView>

    fun request(
        request: Request,
        onReqId: (String) -> Unit = {},
        onResult: (LinkHub.RequestResult) -> Unit,
    )
}

object LinkHubPort : LinkPort {
    override val state: StateFlow<LinkState> get() = LinkHub.state
    override val view: StateFlow<ClaudeskView> get() = LinkHub.view

    override fun request(
        request: Request,
        onReqId: (String) -> Unit,
        onResult: (LinkHub.RequestResult) -> Unit,
    ) = LinkHub.request(request, onReqId, onResult)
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
 * - **WP8:** dictated text → `deliver_text`, Send → `send_prompt`, in the same queue, so a Send never overtakes the keys
 *   or the text before it. A failed *key* or command drops the keys and any Send behind it (the prompt would go out
 *   wrong), but not dictated text; a failed *text* drops all of them.
 *
 * - **M6:** RC → `run_command remote_session`, in the same queue; [handoff] waits for the pushed outcome.
 *
 * [Press.Sent] means the request was handed to a live link (or queued behind one); its answer comes later, on the
 * link's thread: an `ok` is silent, anything else becomes the [notice]. Pure apart from [link] and [log]
 * (unit-tested with a fake). Logs carry counts only, never a key's text.
 */
class LinkClaudeskActions(
    opener: SessionOpener,
    timer: HandoffTimer,
    private val link: LinkPort = LinkHubPort,
    private val log: (String) -> Unit = { Log.i(AppInfo.LOG_TAG, it) },
) : ClaudeskActions {
    /** The RC key's wait for its session (M6). */
    val handoff = SessionHandoff(opener, timer, fail = ::show, log = log)

    private val _notice = MutableStateFlow<CompanionNotice?>(null)

    /** The latest refusal or failure, until [clearNotice] (the next press, or the screen's timeout). */
    val notice: StateFlow<CompanionNotice?> = _notice.asStateFlow()
    private var seq = 0L

    /** Filmstrip slot [n] (1–9): `focus_workspace` with that workspace's id; no workspace there → [Press.NotSent]. */
    override fun focusWorkspace(n: Int): Press {
        val id = CompanionTiles.idAt(link.view.value, n) ?: return Press.NotSent
        return send(Request.FocusWorkspace(id))
    }

    override fun newWorkspace(): Press = send(Request.NewWorkspace)

    override fun focusClaudesk(): Press = send(Request.Activate)

    override fun typeToken(token: Token): Press = keys(listOf(token.text))

    /** The reply's text only, all of it in one request; never a ⏎ or a send. */
    override fun phrase(phrase: Phrase): Press = keys(phraseTokens(phrase.text))

    override fun arrow(dir: Arrow): Press =
        when (dir) {
            Arrow.Up -> pickerOr(PickerAction.Up, "up")
            Arrow.Down -> pickerOr(PickerAction.Down, "down")
            Arrow.Left -> keys(listOf("left"))
            Arrow.Right -> keys(listOf("right"))
        }

    /** Return: a newline in the Prompt (Claudesk: never a send), Enter in the terminal, the pick in the project picker. */
    override fun enter(): Press = pickerOr(PickerAction.Enter, "enter")

    override fun escape(): Press = pickerOr(PickerAction.Cancel, "esc")

    /** [command] on the center-stage workspace (and only if that is [on], when given), if it offers it; not while the project picker covers it. */
    override fun runCommand(
        command: Command,
        on: String?,
    ): Press {
        val v = link.view.value
        val ws = v.workspaces.firstOrNull { it.workspaceId == v.focus?.workspaceId } ?: return Press.NotSent
        if (on != null && ws.workspaceId != on) return Press.NotSent
        if (pickerOpen() || command !in ws.commands) return Press.NotSent
        val request = Request.RunCommand(ws.workspaceId, command)
        return if (command == Command.RemoteSession) remoteControl(request) else offer(Single(request))
    }

    private fun remoteControl(request: Request.RunCommand): Press {
        val ticket = handoff.ask(request.workspaceId) ?: return Press.Refused
        return offer(RemoteControl(request, ticket)).also { if (!it.sent) handoff.notSent(ticket) }
    }

    override fun sendPrompt(
        workspaceId: String?,
        onSent: (String) -> Unit,
    ): Press {
        val v = link.view.value
        val id = workspaceId ?: v.focus?.workspaceId ?: return Press.NotSent
        return offer(Send(id) { onSent(id) })
    }

    /**
     * After a sent prompt, that workspace's Docs tab (operator, 2026-12-16 and 2026-12-23: it is where they read next), if
     * it has one. Apart from the keys' queue and silent when refused: it must never cost a key pressed meanwhile.
     */
    private fun showDocs(workspaceId: String) {
        val ws =
            link.view.value.workspaces
                .firstOrNull { it.workspaceId == workspaceId } ?: return
        if (Command.ShowDocs in ws.commands) link.request(Request.RunCommand(workspaceId, Command.ShowDocs)) {}
    }

    override fun deliverText(
        workspaceId: String,
        text: String,
        onResult: (Delivery) -> Unit,
    ) {
        val t = Text(Request.DeliverText(workspaceId, text), onResult)
        if (!offer(t).sent) onResult(Delivery.NotSent)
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

    private class RemoteControl(
        val request: Request.RunCommand,
        val ticket: SessionHandoff.Ticket,
    ) : Work {
        override val size get() = 1
    }

    /** `send_prompt` for one workspace; [onSent] on its `ok`. */
    private class Send(
        val workspaceId: String,
        val onSent: () -> Unit,
    ) : Work {
        override val size get() = 1
    }

    /** One piece of dictated text. Not a press, so it doesn't count towards the queue's limit. */
    private class Text(
        val request: Request.DeliverText,
        val onResult: (Delivery) -> Unit,
    ) : Work {
        override val size get() = 0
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
                is RemoteControl -> w.request
                is Send -> Request.SendPrompt(w.workspaceId)
                is Text -> w.request
            }
        val onReqId: (String) -> Unit = { if (w is RemoteControl) handoff.onReqId(w.ticket, it) }
        link.request(r, onReqId) { onWorkResult(w, it) }
    }

    private fun onWorkResult(
        w: Work,
        r: LinkHub.RequestResult,
    ) {
        val next: Work?
        var dropped = emptyList<Work>()
        synchronized(queueLock) {
            if (inFlight !== w) return // [onLinkState] already gave up on it
            if (r != LinkHub.RequestResult.Ok) {
                // Dictated text outlives a failed key, not a failed text (see the class doc).
                dropped = queue.filter { w is Text || it !is Text }
                queue.removeAll(dropped)
            }
            next = queue.removeFirstOrNull()
            inFlight = next
        }
        val keys = dropped.sumOf { if (it is Send) 0 else it.size }
        if (keys > 0) log("companion keys dropped n=$keys")
        val send = dropped.any { it is Send }
        if (send) log("companion send dropped")
        noticeFor(r)?.let {
            val more = if (keys > 0) " ($keys more ${if (keys == 1) "key" else "keys"} not sent.)" else ""
            show(it + more + if (send) " The prompt wasn't sent." else "")
        }
        next?.let { sendWork(it) }
        when (w) {
            is Text -> w.onResult(deliveryOf(r))
            is RemoteControl -> handoff.onResult(w.ticket, r)
            is Send ->
                if (r == LinkHub.RequestResult.Ok) {
                    showDocs(w.workspaceId)
                    w.onSent()
                }
            else -> Unit
        }
        dropped.forEach {
            (it as? Text)?.onResult?.invoke(Delivery.NotSent)
            (it as? RemoteControl)?.let { rc -> handoff.notSent(rc.ticket) }
        }
    }

    /**
     * The link's state changed ([LinkHub.onState], on the thread that settles results): once it isn't up, no answer is
     * coming, so nothing stays in flight. The engine settles every request before this runs, one made while it dropped
     * included, so it only matters if a callback was ever lost (the keys would stick).
     */
    fun onLinkState(s: LinkState) {
        if (s is LinkState.Up) return
        val lost: Work?
        val unsent: List<Work>
        synchronized(queueLock) {
            lost = inFlight
            unsent = queue.toList()
            inFlight = null
            queue.clear()
        }
        // Dictation must hear the end of a text it waits for, or its key would stay "Typing…".
        (lost as? Text)?.onResult?.invoke(Delivery.Unconfirmed)
        unsent.forEach { (it as? Text)?.onResult?.invoke(Delivery.NotSent) }
        handoff.onLinkDown()
        synchronized(scrollLock) {
            scrollInFlight = null
            scrollPending.clear()
            scrollStuck.clear()
        }
    }

    /** Claudesk's `remote_session` push ([LinkHub.onRemoteSession]). */
    fun onRemoteSession(m: Inbound.RemoteSession) = handoff.onPush(m)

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

    override fun scrollSession(panel: ScrollPanel): ScrollSession = LinkScroll(panel)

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

    /** The phone's own words on the same line (e.g. the microphone permission Dictate needs). */
    fun say(text: String) = show(text)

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

        /** What a `deliver_text`'s end means for the words: with no clear answer they may have arrived. */
        fun deliveryOf(r: LinkHub.RequestResult): Delivery =
            when (r) {
                LinkHub.RequestResult.Ok -> Delivery.Delivered
                is LinkHub.RequestResult.Error ->
                    when (r.error.code) {
                        ErrorCode.Timeout, ErrorCode.Internal, ErrorCode.Other -> Delivery.Unconfirmed
                        else -> Delivery.NotSent
                    }
                is LinkHub.RequestResult.RefusedLocally, LinkHub.RequestResult.LinkOff -> Delivery.NotSent
                LinkHub.RequestResult.TimedOut, LinkHub.RequestResult.Dropped -> Delivery.Unconfirmed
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
                        ErrorCode.WaitingForAnswer -> "Answer the open question first, then tap RC."
                        else -> "Claudesk couldn't do that."
                    }
                is LinkHub.RequestResult.RefusedLocally ->
                    if (r.reason == "held_after_timeout") {
                        "Keys paused: an earlier request timed out. They resume once Claudesk catches up."
                    } else {
                        "Not sent: Claudesk would refuse it."
                    }
                LinkHub.RequestResult.TimedOut -> "No answer from Claudesk."
                LinkHub.RequestResult.Dropped -> "The link dropped, no answer."
                LinkHub.RequestResult.LinkOff -> NOT_SENT_LINK_OFF
            }

        const val NOT_SENT_LINK_OFF = "Not sent: the Claudesk link is off."

        /** Protocol v1's `keys` limit (Claudesk §E 7). */
        const val MAX_KEYS = 64

        /** Presses queued behind the one in flight; more are refused (a stuck link must not buffer a burst). */
        const val MAX_QUEUED = 64
    }
}
