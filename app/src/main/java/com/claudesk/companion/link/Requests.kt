package com.claudesk.companion.link

/**
 * `req_id` allocation and matching (pure; `RequestsTest`). One tracker per connection: ids are `r1`, `r2`, … and a
 * result is matched by id, so results may arrive in any order (Claudesk answers in arrival order today, but the phone
 * doesn't rely on it for matching). A request with no result after [timeoutMs] expires. The caller completes whatever
 * it was waiting on with the returned [Outcome].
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

    val inFlight: Int get() = pending.size

    /** Registers [request] and returns its `req_id`. */
    fun register(request: Request): String {
        val id = "r${next++}"
        pending[id] = Pending(id, request, now())
        return id
    }

    /** A `result` → its outcome, or null for an id this connection never sent (or already settled): ignored. */
    fun onResult(result: Inbound.Result): Outcome? {
        val p = result.reqId?.let { pending.remove(it) } ?: return null
        return Outcome.Answered(p, result.ok, result.error)
    }

    /** Requests past [timeoutMs], oldest first, removed from the tracker. */
    fun expire(): List<Outcome.TimedOut> {
        val t = now()
        val out = pending.values.filter { t - it.sentAt >= timeoutMs }.map { Outcome.TimedOut(it) }
        out.forEach { pending.remove(it.pending.reqId) }
        return out
    }

    /** The ms until the oldest request expires, or null with nothing in flight (for the caller's timer). */
    fun nextExpiryInMs(): Long? = pending.values.minOfOrNull { it.sentAt }?.let { (it + timeoutMs - now()).coerceAtLeast(0) }

    /** The connection ended: every request still waiting is dropped. */
    fun dropAll(): List<Outcome.Dropped> = pending.values.map { Outcome.Dropped(it) }.also { pending.clear() }

    companion object {
        /** Claudesk gives up on its webview after 5 s and answers `timeout`; the phone waits longer than that. */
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
        val ws = outcome.pending.request.workspace ?: return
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

    /** A new connection starts with nothing held (ids don't outlive a connection anyway). */
    fun reset() {
        held.clear()
    }
}
