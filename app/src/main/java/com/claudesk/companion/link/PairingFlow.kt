package com.claudesk.companion.link

/**
 * Pairing with Claudesk (arch → "Pairing", Claudesk §D; M5 WP5 plan D-b…D-f), pure (`PairingFlowTest`).
 *
 * The ceremony: the phone connects to an address from the QR, pins Claudesk's certificate to the QR's `fp`, sends
 * `pair {req_id, code, phone_label}` at once (Claudesk closes a pairing connection that sends nothing in 10 s), and
 * waits while Claudesk asks "Pair this phone?". `result ok` → Claudesk has pinned the phone; the phone stores its
 * pins and the **same connection** carries on as the link (`hello` follows). Every attempt spends the code, so:
 * - **one leg at a time (D-c):** the Wi-Fi leg first (the QR's `lan=`, with the local-network grant; Tailscale is off
 *   day to day, operator 2026-12-24), the tailnet leg only when that failed **before** `pair` was sent. Without the
 *   grant a code that has a `lan=` ends as [PairFailure.LocalNetwork] unless the tailnet leg gets in;
 * - every end names why, in words the strip/panel show ([message]).
 *
 * The phone can't check the code's 2-minute expiry (the QR has no timestamp, D-b): an expired code shows up as
 * Claudesk's answer.
 */
class PairingFlow(
    payload: PairPayload,
    wifiGranted: Boolean,
) {
    /** The legs to try, in order. */
    private val legs: List<Pair<Leg, HostPort>> =
        buildList {
            if (payload.lan != null && wifiGranted) add(Leg.Wifi to payload.lan)
            payload.tailnet?.let { add(Leg.Tailnet to it) }
        }

    /** The code has a Wi-Fi address that can't be tried without `ACCESS_LOCAL_NETWORK`. */
    private val needsGrant = payload.lan != null && !wifiGranted
    private var next = 0

    /** What the pairing layer does next. */
    sealed interface Step {
        data class Connect(
            val leg: Leg,
            val to: HostPort,
        ) : Step

        data class Done(
            val end: PairingState.Ended,
        ) : Step
    }

    /** How one attempt on one leg ended (from the connection layer). */
    sealed interface Attempt {
        /** TCP connect or the handshake failed on the network, before `pair` was sent. */
        data object NetworkBeforePair : Attempt

        /** Claudesk's certificate isn't the QR's `fp`. */
        data object KeyMismatch : Attempt

        /** The link key can't sign right now. */
        data object KeyLocked : Attempt

        /** A TLS alert after the handshake: Claudesk has no pairing open, so it refused this unpinned phone. */
        data object Refused : Attempt

        /** The connection closed after `pair` with no `result` (§D: a wrong or spent code closes silently). */
        data object ClosedAfterPair : Attempt

        /** The connection broke after `pair` (a reset, a network drop) with no `result`. */
        data object DroppedAfterPair : Attempt

        /** No `result` within [RESULT_WAIT_MS]. */
        data object NoResult : Attempt

        /** Claudesk answered. */
        data class Answered(
            val ok: Boolean,
            val code: ErrorCode?,
        ) : Attempt
    }

    /** The first step. */
    fun start(): Step = connectNext() ?: unreachable()

    /** The next step after an attempt on the current leg. */
    fun onAttempt(a: Attempt): Step =
        when (a) {
            Attempt.NetworkBeforePair -> connectNext() ?: unreachable()
            Attempt.KeyMismatch -> done(PairFailure.KeyMismatch)
            Attempt.KeyLocked -> done(PairFailure.KeyLocked)
            Attempt.Refused -> done(PairFailure.NotPairing)
            Attempt.ClosedAfterPair -> done(PairFailure.CodeRefused)
            Attempt.DroppedAfterPair -> done(PairFailure.Dropped)
            Attempt.NoResult -> done(PairFailure.TimedOut)
            is Attempt.Answered ->
                when {
                    a.ok -> Step.Done(PairingState.Ended.Paired)
                    a.code == ErrorCode.PairingDeclined -> done(PairFailure.Declined)
                    a.code == ErrorCode.NotInPairingMode -> done(PairFailure.NotPairing)
                    else -> done(PairFailure.Other)
                }
        }

    private fun unreachable() = done(if (needsGrant) PairFailure.LocalNetwork else PairFailure.Unreachable)

    private fun connectNext(): Step.Connect? = legs.getOrNull(next++)?.let { (leg, to) -> Step.Connect(leg, to) }

    private fun done(f: PairFailure) = Step.Done(PairingState.Ended.Failed(f))

    companion object {
        /** Claudesk's Confirm waits up to its code's 120 s; the phone waits a little longer for the `result`. */
        const val RESULT_WAIT_MS = 130_000

        /** The label Claudesk shows in "Pair this phone? “…”" (D-d): the stock model name, never the device's name. */
        fun phoneLabel(model: String?): String = model?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_LABEL) ?: "Android phone"

        private const val MAX_LABEL = 64

        /** What the panel says for each end (D-e). Never an address, a name or a code. */
        fun message(f: PairFailure): String =
            when (f) {
                PairFailure.Invalid -> "That isn't a Claudesk pairing code."
                PairFailure.Unreachable ->
                    "Can't reach Claudesk. Is Pair Phone open in Claudesk, and the phone on the same Wi-Fi as the Mac?"
                PairFailure.OtherClaudesk ->
                    "This code only gives an address, and not for the Claudesk this phone is paired with. Pair with a pairing code."
                PairFailure.KeyMismatch -> "This code doesn't match Claudesk's key. Scan a fresh code."
                PairFailure.NotPairing -> "Claudesk isn't waiting for a phone. Open Pair Phone in Claudesk (⌘⇧M) and scan again."
                PairFailure.CodeRefused -> "That code was already used or is wrong. Click New code in Claudesk and scan again."
                PairFailure.Declined ->
                    "Pairing was declined on the Mac, or the code ran out. Click New code in Claudesk and scan again."
                PairFailure.TimedOut -> "No answer from the Mac in time. Click New code in Claudesk and scan again."
                PairFailure.Dropped -> "The connection dropped while pairing. Click New code in Claudesk and scan again."
                PairFailure.KeyLocked -> "Unlock the phone with your PIN, then scan again."
                PairFailure.LocalNetwork ->
                    "Reaching Claudesk over Wi-Fi needs local network access. Tap Allow, then scan again."
                PairFailure.Other -> "Claudesk couldn't pair. Click New code in Claudesk and scan again."
            }
    }
}

/** Why pairing ended without a pairing (D-e). [wire] is what the log says. */
enum class PairFailure(
    val wire: String,
) {
    Invalid("invalid"),
    Unreachable("unreachable"),
    KeyMismatch("key_mismatch"),

    /** An address-only code from a Claudesk this phone isn't paired with. */
    OtherClaudesk("other_claudesk"),
    NotPairing("not_pairing"),
    CodeRefused("code_refused"),
    Declined("declined"),
    TimedOut("timed_out"),
    Dropped("dropped"),
    KeyLocked("key_locked"),

    /** The code's Wi-Fi address needs `ACCESS_LOCAL_NETWORK`, and no tailnet leg got in: nothing sent, the code isn't spent. */
    LocalNetwork("local_network"),
    Other("other"),
}

/** Where pairing is (the panel shows it; `LinkHub.pairing`). */
sealed interface PairingState {
    val wire: String

    data object Idle : PairingState {
        override val wire = "idle"
    }

    /** Connecting on a leg (TCP + TLS, Claudesk's certificate checked against the QR). */
    data class Connecting(
        val leg: Leg,
    ) : PairingState {
        override val wire = "connecting"
    }

    /** `pair` sent: Claudesk is asking "Pair this phone?" on the Mac. */
    data object AwaitingConfirm : PairingState {
        override val wire = "awaiting_confirm"
    }

    sealed interface Ended : PairingState {
        data object Paired : Ended {
            override val wire = "paired"
        }

        /** An address-only code from the paired Claudesk: nothing exchanged, the link connects again. */
        data object AddressUpdated : Ended {
            override val wire = "address_updated"
        }

        /** The operator allowed local network access after a [PairFailure.LocalNetwork]: the code can be scanned again. */
        data object NowAllowed : Ended {
            override val wire = "local_network_allowed"
        }

        data class Failed(
            val failure: PairFailure,
        ) : Ended {
            override val wire get() = failure.wire
        }

        /** The operator cancelled on the phone: the connection is closed, nothing changed. */
        data object Cancelled : Ended {
            override val wire = "cancelled"
        }
    }
}
