package com.claudesk.companion.companion

import android.util.Log
import com.claudesk.companion.AppInfo
import com.claudesk.companion.link.ClaudeskView
import com.claudesk.companion.link.ErrorCode
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.Request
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

    fun typeToken(token: Token): Press = keys(token.text)

    fun arrow(dir: Arrow): Press =
        keys(
            when (dir) {
                Arrow.Up -> "up"
                Arrow.Down -> "down"
                Arrow.Left -> "left"
                Arrow.Right -> "right"
            },
        )

    /** Return: a newline in the Prompt (Claudesk: never a send), Enter in the terminal. */
    fun enter(): Press = keys("enter")

    fun escape(): Press = keys("esc")

    private class Batch(
        val workspaceId: String,
        val keys: MutableList<String>,
    )

    private val keysLock = Any()
    private var inFlight: Batch? = null
    private val keysQueue = ArrayDeque<Batch>()

    /** One `keys` entry (a protocol v1 named key or a token) for the focused workspace; see the class doc. */
    private fun keys(k: String): Press {
        if (link.state.value !is LinkState.Up) return Press.NotSent
        val ws =
            link.view.value.focus
                ?.workspaceId ?: return Press.NotSent
        val now: Batch?
        synchronized(keysLock) {
            if (inFlight == null) {
                now = Batch(ws, mutableListOf(k))
                inFlight = now
            } else {
                if (keysQueue.sumOf { it.keys.size } >= MAX_QUEUED) return Press.Refused
                val last = keysQueue.lastOrNull()
                if (last != null && last.workspaceId == ws && last.keys.size < MAX_KEYS) {
                    last.keys += k
                } else {
                    keysQueue.addLast(Batch(ws, mutableListOf(k)))
                }
                now = null
            }
        }
        if (now != null) {
            clearNotice()
            sendKeys(now)
        }
        return Press.Sent
    }

    private fun sendKeys(b: Batch) {
        log("companion keys batch n=${b.keys.size}")
        link.request(Request.Keys(b.workspaceId, b.keys.toList())) { onKeysResult(b, it) }
    }

    private fun onKeysResult(
        b: Batch,
        r: LinkHub.RequestResult,
    ) {
        val next: Batch?
        var dropped = 0
        synchronized(keysLock) {
            if (inFlight !== b) return // [onLinkState] already gave up on it
            if (r == LinkHub.RequestResult.Ok) {
                next = keysQueue.removeFirstOrNull()
            } else {
                dropped = keysQueue.sumOf { it.keys.size }
                keysQueue.clear()
                next = null
            }
            inFlight = next
        }
        if (dropped > 0) log("companion keys dropped n=$dropped")
        noticeFor(r)?.let { show(if (dropped > 0) "$it ($dropped more ${if (dropped == 1) "key" else "keys"} not sent.)" else it) }
        next?.let { sendKeys(it) }
    }

    /**
     * The link's state changed: once it isn't up, no answer is coming, so nothing stays in flight. The engine settles
     * every request before it leaves `Up`, so this only matters if a callback was ever lost (the keys would stick).
     */
    fun onLinkState(s: LinkState) {
        if (s is LinkState.Up) return
        synchronized(keysLock) {
            inFlight = null
            keysQueue.clear()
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

    companion object {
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
