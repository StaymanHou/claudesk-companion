package com.claudesk.companion.link

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Socket

/**
 * Pairing and Unpair (WP5 Phase 2; split out of `LinkEngine` at WP6 Phase 1). Every method runs on the engine's
 * control thread (the engine posts into it), and touches the link only through [Host].
 *
 * - **Pairing (D-c, D-f):** the current link stops while it runs (pins kept); one leg at a time on a pairing thread;
 *   `result ok` → the new pins are stored and the same connection becomes the link; any other end restarts the link
 *   with the pins there were before. A new pair or a cancel bumps the generation, so a late result from an older
 *   attempt closes its connection instead of being adopted.
 * - **Unpair (D-g):** if up, `unpair {}` and its `result` (≤ [UNPAIR_WAIT_MS]); then the pins and the key go.
 */
internal class LinkPairing(
    private val deps: LinkDeps,
    private val log: (String) -> Unit,
    private val host: Host,
) {
    /** What pairing needs from the engine (all called on the control thread). */
    interface Host {
        /** Run [task] on the control thread, guarded. */
        fun post(task: () -> Unit)

        fun later(
            ms: Long,
            task: () -> Unit,
        )

        /** Pairing starts: stop the link (retry, attempt, live connection), pins kept, state `Connecting`. */
        fun stopForPairing()

        /** Pairing succeeded: [conn] becomes the link (or, with none, connect with the new pins). */
        fun adopt(conn: LinkChannel?)

        /** Connect with what's stored (pairing ended, or unpaired), unless the link is held or the UI is away. */
        fun reconnect()

        /** New addresses for the same Mac: drop what runs and connect, Wi-Fi first. */
        fun startOverOnWifi()

        /** Whether a connection is live. */
        fun isUp(): Boolean

        fun request(
            request: Request,
            onResult: (LinkHub.RequestResult) -> Unit,
        )

        /** Unpair: drop the link (retry, attempt, live connection) and clear any hold. */
        fun dropForUnpair()
    }

    private val _state = MutableStateFlow<PairingState>(PairingState.Idle)
    val state: StateFlow<PairingState> = _state.asStateFlow()

    /** While true, the link doesn't connect: the pairing's own connection is in use, and its end connects (D-f). */
    var active = false
        private set

    /** Bumped by a new pair, a cancel, an unpair or a recovery; the pairing thread reads it before each leg. */
    @Volatile private var gen = 0

    /** The current attempt's raw socket, so a cancel can close it from the control thread. */
    @Volatile private var socket: Socket? = null

    /** A confirmed pairing's connection until it is adopted: a recovery closes it (it was never handed over). */
    private var pending: LinkChannel? = null
    private var unpairing: Unpairing? = null

    private class Unpairing {
        var done = false
    }

    /** Parse [uri] and pair, or end as [PairFailure.Invalid] (only the payload's length is logged). */
    fun pairUri(uri: String) {
        log("pair: payload bytes=${uri.length}")
        when (val p = PairPayload.parse(uri, requireCode = false)) {
            is PairPayload.Parsed.Ok -> if (p.payload.code != null) start(p.payload) else takeAddresses(p.payload)
            is PairPayload.Parsed.Invalid -> {
                log("pair: payload refused reason=${p.reason.name}")
                set(PairingState.Ended.Failed(PairFailure.Invalid))
            }
        }
    }

    /**
     * A code with no one-time `code=` only says where Claudesk is (operator, 2026-12-24): for a network that blocks the
     * look-up by name. Nothing is exchanged: the certificate already pinned must be the one it names.
     */
    private fun takeAddresses(payload: PairPayload) {
        if (active) { // a pairing still running gives way, as to a second pairing
            gen++
            active = false
            closeSocket()
        }
        val same = deps.pins()?.fingerprint == payload.fingerprint
        log("pair: address code known=$same")
        if (!same) {
            set(PairingState.Ended.Failed(PairFailure.OtherClaudesk))
            host.reconnect()
            return
        }
        deps.storeAddresses(payload)
        set(PairingState.Ended.AddressUpdated)
        host.startOverOnWifi()
    }

    private fun start(payload: PairPayload) {
        val g = ++gen
        closeSocket()
        active = true
        host.stopForPairing()
        val key =
            try {
                deps.ensureKey()
            } catch (e: Exception) {
                log("pair: key unavailable err=${e.javaClass.simpleName}")
                end(g, PairingState.Ended.Failed(PairFailure.KeyLocked), null, payload)
                return
            }
        key.generatedMs?.let { log("pair: key level=${key.level.wire} gen_ms=$it") }
        val flow = PairingFlow(payload, deps.wifiGranted())
        val opener = deps.pairOpener(payload)
        Thread({
            var step = flow.start()
            var conn: LinkChannel? = null
            while (step is PairingFlow.Step.Connect) {
                // Cancelled or superseded (review MAJOR SURFACE-2026-12-21-QUALITY-PAIRING-CANCEL-DOESNT-STOP-THREAD):
                // no further leg, so no `pair` is sent and the code isn't spent after the operator said no.
                if (g != gen) {
                    step = PairingFlow.Step.Done(PairingState.Ended.Cancelled)
                    break
                }
                val leg = step.leg
                host.post { if (g == gen) set(PairingState.Connecting(leg), " leg=${leg.wire}") }
                val outcome =
                    try {
                        opener.open(leg, step.to, onSocket = { s -> adoptSocket(g, s) }) {
                            host.post { if (g == gen) set(PairingState.AwaitingConfirm) }
                        }
                    } catch (e: Exception) {
                        LinkConnection.PairOutcome(PairingFlow.Attempt.DroppedAfterPair, null, "pair_error:${e.javaClass.simpleName}")
                    }
                host.post { if (g == gen) log("pair: attempt leg=${leg.wire} why=${outcome.why}") }
                conn = outcome.connection
                step = flow.onAttempt(outcome.attempt)
            }
            val end = (step as PairingFlow.Step.Done).end
            val c = conn
            host.post { end(g, end, c, payload) }
        }, "link-pairing").apply { isDaemon = true }.start()
    }

    private fun end(
        g: Int,
        end: PairingState.Ended,
        conn: LinkChannel?,
        payload: PairPayload,
    ) {
        if (g != gen) {
            conn?.close() // superseded or cancelled: never adopt it
            return
        }
        socket = null
        if (end is PairingState.Ended.Paired) {
            pending = conn
            deps.storePins(payload) // if this throws, the recovery closes [pending] and ends the pairing as failed
            pending = null
            active = false
            set(end)
            host.adopt(conn)
        } else {
            active = false
            conn?.close()
            set(end)
            host.reconnect() // D-f: the old pins, if there were any
        }
    }

    /** The pairing thread's socket for attempt [g]: kept only while [g] is current, else closed at once. */
    private fun adoptSocket(
        g: Int,
        s: Socket,
    ) {
        socket = s
        // A cancel between the check and the store would leave it open: check again after storing.
        if (g != gen) runCatching { s.close() }
    }

    /**
     * The engine's control error recovery (review MAJOR SURFACE-2026-12-21-QUALITY-PAIRING-ESCAPES-CONTROL-RECOVERY): an
     * exception while pairing (an opener that throws, a pins write that throws) ends the pairing as failed, closes
     * its socket and any connection not yet handed over, so the link can connect again and Cancel isn't a no-op.
     */
    fun recover() {
        val wasPairing = active || pending != null
        gen++
        active = false
        closeSocket()
        pending?.close()
        pending = null
        unpairing = null
        if (wasPairing || state.value is PairingState.Connecting || state.value == PairingState.AwaitingConfirm) {
            set(PairingState.Ended.Failed(PairFailure.Other))
        }
    }

    /** The panel closed, or the link was refused: an old end ("Paired.", a failure) stops showing. */
    fun clearEnd() {
        if (state.value is PairingState.Ended) set(PairingState.Idle)
    }

    /** Local network access was granted: a pairing that failed for lack of it stops asking for it. */
    fun localNetworkGranted() {
        if (state.value == PairingState.Ended.Failed(PairFailure.LocalNetwork)) set(PairingState.Ended.NowAllowed)
    }

    /** The operator cancelled on the phone. */
    fun cancel() {
        if (!active) return
        gen++
        active = false
        closeSocket()
        set(PairingState.Ended.Cancelled)
        host.reconnect()
    }

    /** Unpair (D-g). */
    fun unpair() {
        if (unpairing != null) return
        val u = Unpairing()
        unpairing = u
        val up = host.isUp()
        log("link: unpair up=$up")
        if (active) {
            gen++
            active = false
            closeSocket()
        }
        if (!up) {
            finishUnpair(u)
        } else {
            host.request(Request.Unpair) { host.post { finishUnpair(u) } }
            host.later(UNPAIR_WAIT_MS) { finishUnpair(u) }
        }
    }

    private fun finishUnpair(u: Unpairing) {
        if (u.done) return
        u.done = true
        unpairing = null
        host.dropForUnpair()
        deps.clearPins()
        deps.deleteKey()
        set(PairingState.Idle)
        log("link: unpaired pins=cleared key=deleted")
        host.reconnect() // no pins: not paired
    }

    private fun closeSocket() {
        socket?.let { runCatching { it.close() } }
        socket = null
    }

    private fun set(
        s: PairingState,
        extra: String = "",
    ) {
        _state.value = s
        log("pair: state=${s.wire}$extra")
    }

    private companion object {
        const val UNPAIR_WAIT_MS = 5_000L
    }
}
