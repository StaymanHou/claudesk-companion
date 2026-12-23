package com.claudesk.companion.link

/**
 * `req_id` allocation and matching (pure; `RequestsTest`). One tracker per connection: ids are `r1`, `r2`, … and a
 * result is matched by id, so results may arrive in any order (Claudesk answers in arrival order today, but the phone
 * doesn't rely on it for matching). The caller completes whatever it was waiting on with the returned [Outcome].
 *
 * **The clock is the head of the line's** (WP6 Phase 1, Claudesk M21 WP4/WP5): Claudesk handles one request at a time,
 * in arrival order, with one overall deadline of about 7 s each, so a request queued behind others starts its own
 * time only when it reaches the head. Only the oldest unanswered request can expire, [timeoutMs] after it became the
 * head (its send, or the moment the one before it settled); the next one's clock starts then. Measured from the send
 * instead, three requests answered 4 s apart would time the third out at 10 s while Claudesk was still on time.
 */
class Requests(
    private val now: () -> Long,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {
    data class Pending(
        val reqId: String,
        val request: Request,
        val sentAt: Long,
    )

    sealed interface Outcome {
        val pending: Pending

        data class Answered(
            override val pending: Pending,
            val ok: Boolean,
            val error: LinkError?,
        ) : Outcome

        /** No result in time: the request's effect is unknown (it may still apply, late). */
        data class TimedOut(
            override val pending: Pending,
        ) : Outcome

        /** The connection ended first. */
        data class Dropped(
            override val pending: Pending,
        ) : Outcome
    }

    private var next = 1
    private val pending = LinkedHashMap<String, Pending>()

    /** When the current head (the oldest pending request) became the head. */
    private var headSince = 0L

    private fun head(): Pending? = pending.values.firstOrNull()

    /** Removes [id]; when it was the head, the next one's clock starts now. */
    private fun take(id: String): Pending? {
        val wasHead = head()?.reqId == id
        val p = pending.remove(id) ?: return null
        if (wasHead) headSince = now()
        return p
    }

    val inFlight: Int get() = pending.size

    /** Registers [request] and returns its `req_id`. */
    fun register(request: Request): String {
        val id = "r${next++}"
        val t = now()
        if (pending.isEmpty()) headSince = t
        pending[id] = Pending(id, request, t)
        return id
    }

    /** A `result` → its outcome, or null for an id this connection never sent (or already settled): ignored. */
    fun onResult(result: Inbound.Result): Outcome? {
        val p = result.reqId?.let { take(it) } ?: return null
        return Outcome.Answered(p, result.ok, result.error)
    }

    /** The head, if it has been the head for [timeoutMs], removed from the tracker (the next one's clock starts now). */
    fun expire(): List<Outcome.TimedOut> {
        val h = head() ?: return emptyList()
        if (now() - headSince < timeoutMs) return emptyList()
        take(h.reqId)
        return listOf(Outcome.TimedOut(h))
    }

    /** The ms until the head expires, or null with nothing in flight (for the caller's timer). */
    fun nextExpiryInMs(): Long? = head()?.let { (headSince + timeoutMs - now()).coerceAtLeast(0) }

    /** The connection ended: every request still waiting is dropped. */
    fun dropAll(): List<Outcome.Dropped> = pending.values.map { Outcome.Dropped(it) }.also { pending.clear() }

    companion object {
        /**
         * Claudesk answers `timeout` itself once a request has run ~7 s (its overall deadline, M21 WP5; the webview's own
         * limit is 5 s); the phone's backstop waits longer than that, counted from when the request reached the head.
         */
        const val DEFAULT_TIMEOUT_MS = 10_000L
    }
}

/**
 * The `keys` hold (pure; `KeyHoldTest`). Claudesk handles one connection's requests in arrival order, so `keys` sent
 * after a `deliver_text` land after the text, **except after a `timeout`**: that request's effect is unknown and may
 * apply late, after the next one (arch → "Where keys land"). So after a timeout for workspace W, `keys` to W are held
 * (refused locally, nothing sent) until a `deliver_text` to W succeeds or the next `workspaces` snapshot re-syncs the
 * phone. A request that got no answer at all ([Requests.Outcome.TimedOut]) counts the same. Other workspaces are not
 * affected.
 */
class KeyHold {
    private val held = mutableSetOf<String>()

    fun isHeld(workspaceId: String): Boolean = workspaceId in held

    val heldCount: Int get() = held.size

    fun onOutcome(outcome: Requests.Outcome) {
        val request = outcome.pending.request
        // Fronting the Docs tab doesn't touch where keys land, so a late one can't misplace them (M5 WP8).
        if (request is Request.RunCommand && request.command == Command.ShowDocs) return
        val ws = request.workspace ?: return
        when (outcome) {
            is Requests.Outcome.TimedOut -> held += ws
            is Requests.Outcome.Answered ->
                when {
                    outcome.error?.code == ErrorCode.Timeout -> held += ws
                    outcome.ok && outcome.pending.request is Request.DeliverText -> held -= ws
                }
            is Requests.Outcome.Dropped -> Unit
        }
    }

    /** A fresh `workspaces` snapshot re-syncs every workspace. */
    fun onSnapshot() {
        held.clear()
    }
}
