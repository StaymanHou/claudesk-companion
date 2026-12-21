package com.claudesk.companion.companion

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
 * keystroke. Phase 2: an agent tile → `focus_workspace` (the workspace in that filmstrip slot), New → `new_workspace`,
 * Focus Claudesk → `activate`.
 *
 * [Press.Sent] means the request was handed to a live link; its answer comes later, on the link's thread: an `ok` is
 * silent, anything else becomes the [notice]. Pure apart from [link] (unit-tested with a fake).
 */
class LinkClaudeskActions(
    private val link: LinkPort = LinkHubPort,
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
                is LinkHub.RequestResult.RefusedLocally -> "Not sent: Claudesk would refuse it."
                LinkHub.RequestResult.TimedOut -> "No answer from Claudesk."
                LinkHub.RequestResult.Dropped -> "The link dropped before Claudesk answered."
                LinkHub.RequestResult.LinkOff -> NOT_SENT_LINK_OFF
            }

        const val NOT_SENT_LINK_OFF = "Not sent: the Claudesk link is off."
    }
}
