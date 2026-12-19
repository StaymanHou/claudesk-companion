package com.claudesk.companion.link

/**
 * One connect attempt over both legs (pure; `LegRaceTest`; plan D-e). The legs start together; **the first leg whose
 * `hello` arrives wins** (in TLS 1.3 only the first read proves Claudesk accepted the client certificate, WP1), and
 * every other leg is closed at once. When every leg has failed with no winner, the attempt's verdict ranks the
 * failures: a protocol mismatch, then a pin problem ("pair again"), then a locked link key ("unlock the phone"), then
 * a Wi-Fi leg blocked by the missing local network grant, then a plain network failure (retry with backoff).
 */
class LegRace(
    legs: Set<Leg>,
) {
    init {
        require(legs.isNotEmpty()) { "a race needs at least one leg" }
    }

    enum class Failure {
        /** Couldn't connect or handshake in time, or the connection broke before `hello`. */
        Network,

        /** The Wi-Fi leg timed out while `ACCESS_LOCAL_NETWORK` isn't granted: "permission needed", not "Claudesk down". */
        LocalNetworkPermission,

        /** Claudesk's certificate isn't the pinned one, or Claudesk refused this phone's certificate. */
        PinMismatch,

        /** `hello.protocol` isn't this phone's. */
        Protocol,

        /**
         * Keystore refused the link key (it is unlocked-device-required, and keystore2 answered LOCKED): the phone has
         * to be unlocked again (WP4 Phase 3 finding, 2026-12-19). Not a network failure: no backoff retry.
         */
        KeyLocked,
    }

    sealed interface Event {
        /** [leg] won: keep it, close [losers] (the legs still running). */
        data class Won(
            val leg: Leg,
            val losers: Set<Leg>,
        ) : Event

        /** [leg] finished after another leg won: close it. */
        data class Lost(
            val leg: Leg,
        ) : Event

        /** This leg failed; others are still running. */
        data object Waiting : Event

        /** Every leg failed and none won. */
        data class AllFailed(
            val verdict: Verdict,
        ) : Event
    }

    sealed interface Verdict {
        data class Refused(
            val reason: RefuseReason,
        ) : Verdict

        /** Retry with backoff; [permissionNeeded] when the Wi-Fi leg failed for want of the local network grant. */
        data class Retry(
            val permissionNeeded: Boolean,
        ) : Verdict
    }

    private val running = legs.toMutableSet()
    private val failures = mutableMapOf<Leg, Failure>()

    var winner: Leg? = null
        private set

    /** Every leg has reported (hello or failure): nothing more will come from this attempt. */
    val settled: Boolean get() = running.isEmpty()

    fun onHello(leg: Leg): Event {
        check(leg in running) { "hello on a leg that isn't running: $leg" }
        running -= leg
        if (winner != null) return Event.Lost(leg)
        winner = leg
        return Event.Won(leg, running.toSet())
    }

    fun onFailed(
        leg: Leg,
        failure: Failure,
    ): Event {
        if (!running.remove(leg)) return Event.Waiting // already settled (e.g. closed as a loser)
        if (winner != null) return Event.Lost(leg)
        failures[leg] = failure
        if (running.isNotEmpty()) return Event.Waiting
        return Event.AllFailed(verdict())
    }

    private fun verdict(): Verdict {
        val all = failures.values
        return when {
            Failure.Protocol in all -> Verdict.Refused(RefuseReason.Protocol)
            Failure.PinMismatch in all -> Verdict.Refused(RefuseReason.PairAgain)
            Failure.KeyLocked in all -> Verdict.Refused(RefuseReason.KeyLocked)
            else -> Verdict.Retry(permissionNeeded = Failure.LocalNetworkPermission in all)
        }
    }
}

/**
 * Reconnect delays (pure; `BackoffTest`; plan D-d): 1, 2, 4, 8, 16 s, then 30 s for every later try. A network change
 * or the UI's return calls [reset], so the next try is immediate.
 */
class Backoff(
    private val steps: List<Long> = DEFAULT_STEPS_MS,
) {
    private var tries = 0

    /** The delay before the next try, and counts it. */
    fun next(): Long = steps[tries.coerceAtMost(steps.lastIndex)].also { tries++ }

    fun reset() {
        tries = 0
    }

    companion object {
        val DEFAULT_STEPS_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L)
    }
}
