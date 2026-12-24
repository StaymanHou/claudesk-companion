package com.claudesk.companion.companion

import com.claudesk.companion.link.Inbound
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Opens a Claude Code session in the Claude app. */
interface SessionOpener {
    /** Companion is on the screen: nothing may pop up over whatever else the operator is doing. */
    fun inFront(): Boolean

    /** [sessionId] has passed [LinkProtocol.isSessionId]. False when the Claude app isn't there to open it. */
    fun open(sessionId: String): Boolean
}

/** Runs a task after a delay, unless the returned handle cancels it first. */
fun interface HandoffTimer {
    fun after(
        ms: Long,
        task: () -> Unit,
    ): () -> Unit
}

/**
 * The RC key's wait (M6 WP2; arch → "Milestone 6 design detail"): asked → accepted by Claudesk → its one pushed
 * `remote_session` → the session opens in the Claude app, or [fail] says why it didn't. Pure apart from its parameters.
 *
 * One request at a time. A push counts only when it carries this request's `req_id`, so one that comes after the limit
 * can't answer the next tap; one from an earlier connection never gets
 * here (the engine drops it, and [onLinkDown] ends the wait). The [LIMIT_MS] start when Claudesk accepts, so requests
 * queued ahead don't use them up. If Companion isn't in front when the push arrives nothing opens, then or later: the
 * next tap is instant, since Remote Control is already on. Logs carry the outcome and the time, never the session's ID.
 */
class SessionHandoff(
    private val opener: SessionOpener,
    private val timer: HandoffTimer,
    private val fail: (String) -> Unit,
    private val log: (String) -> Unit,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    /** One tap on RC. Compared by identity, so an answer to an earlier tap can't end a later one. */
    class Ticket internal constructor(
        val workspaceId: String,
        internal val askedAt: Long,
    ) {
        internal var reqId: String? = null
        internal var accepted = false
        internal var stopTimer: () -> Unit = {}
    }

    private var current: Ticket? = null
    private val _waiting = MutableStateFlow(false)

    /** From the tap to its outcome: the key reads "RC…" and is off. */
    val waiting: StateFlow<Boolean> = _waiting.asStateFlow()

    /** Null while an earlier request is still waiting. */
    @Synchronized
    fun ask(workspaceId: String): Ticket? {
        if (current != null) return null
        _waiting.value = true
        return Ticket(workspaceId, nowMs()).also { current = it }
    }

    /** The request never went out (whoever refused it says so). */
    fun notSent(t: Ticket) {
        end(t, "not_sent")
    }

    /** The request is about to go out as [reqId]: the push that answers it names it. */
    @Synchronized
    fun onReqId(
        t: Ticket,
        reqId: String,
    ) {
        t.reqId = reqId
    }

    /** Claudesk's answer. A refusal's words are already on the screen, from the request itself. */
    fun onResult(
        t: Ticket,
        r: LinkHub.RequestResult,
    ) {
        if (r != LinkHub.RequestResult.Ok) {
            end(t, "refused")
            return
        }
        synchronized(this) {
            if (current !== t) return
            t.accepted = true
            t.stopTimer = timer.after(LIMIT_MS) { if (end(t, "timed_out")) fail(TIMED_OUT) }
        }
    }

    fun onPush(m: Inbound.RemoteSession) {
        val t = synchronized(this) { current?.takeIf { it.reqId == m.reqId && it.workspaceId == m.workspaceId } }
        if (t == null) {
            log("companion rc push ignored")
            return
        }
        when (m) {
            is Inbound.RemoteSession.Failed -> if (end(t, "failed")) fail(m.message.trim().ifEmpty { FAILED })
            is Inbound.RemoteSession.On ->
                when {
                    !LinkProtocol.isSessionId(m.sessionId) -> if (end(t, "bad_id")) fail(BAD_ID)
                    !opener.inFront() -> end(t, "not_in_front")
                    end(t, "opening") -> open(m.sessionId)
                }
        }
    }

    /** The wait is over by now, so an opener that throws must still say something. */
    private fun open(sessionId: String) {
        val opened =
            try {
                opener.open(sessionId)
            } catch (e: Exception) {
                log("companion rc open error err=${e.javaClass.simpleName}")
                fail(OPEN_FAILED)
                return
            }
        if (!opened) fail(NO_APP)
    }

    /** The link isn't up: no push is coming. Before the acceptance the request's own end has already said so. */
    fun onLinkDown() {
        val t = synchronized(this) { current } ?: return
        // Read after the end: an ended ticket is never accepted any more, so the answer can't change under us.
        if (end(t, "link_down") && t.accepted) fail(LINK_DOWN)
    }

    /** Ends [t]'s wait, once; false when it had already ended. */
    private fun end(
        t: Ticket,
        outcome: String,
    ): Boolean {
        synchronized(this) {
            if (current !== t) return false
            current = null
            t.stopTimer()
            _waiting.value = false
        }
        log("companion rc outcome=$outcome ms=${nowMs() - t.askedAt}")
        return true
    }

    companion object {
        /** Claudesk gives up after 20 s and says so; this is for when it says nothing. */
        const val LIMIT_MS = 25_000L

        const val TIMED_OUT = "Claudesk didn't open Remote Control in time."
        const val FAILED = "Claudesk couldn't turn on Remote Control."
        const val BAD_ID = "Claudesk sent a session this phone can't open."
        const val NO_APP = "The Claude app isn't installed."
        const val OPEN_FAILED = "The Claude app didn't open."
        const val LINK_DOWN = "The link dropped before the session opened."
    }
}
