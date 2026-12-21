package com.claudesk.companion.link

import android.content.Context
import android.util.Log
import com.claudesk.companion.AppInfo
import com.claudesk.companion.hid.UiPresence
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The one Claudesk link (arch → Phone side; like `HidHub`, a process-wide handle): a thin front for one [LinkEngine]
 * built on the Android [AndroidLinkDeps]. The UI and the debug extras call this; `LinkHubTest` drives a [LinkEngine]
 * of its own with fakes.
 */
object LinkHub {
    internal var engine: LinkEngine = LinkEngine(AndroidLinkDeps)

    val state: StateFlow<LinkState> get() = engine.state

    /** The live connection's workspaces and focus (WP6's tiles); empty while the link is down. */
    val view: StateFlow<ClaudeskView> get() = engine.view

    /** The connected Claudesk's `hello.identity` (`dev` is shown on the strip). */
    val identity: StateFlow<String?> get() = engine.identity

    /** A Wi-Fi address is known but `ACCESS_LOCAL_NETWORK` isn't granted, so that leg is skipped (plan D-c). */
    val wifiPermissionNeeded: StateFlow<Boolean> get() = engine.wifiPermissionNeeded

    /** The connected Claudesk's `claudesk_version` (the debug request guard sends only to the stand-in). */
    val claudeskVersion: String? get() = engine.claudeskVersion

    /** The UI came to the front (MainActivity onStart). */
    fun uiStarted(context: Context) {
        AndroidLinkDeps.attach(context)
        engine.uiStarted()
    }

    /** The UI left (MainActivity onStop). */
    fun uiStopped() = engine.uiStopped()

    /** New pins (the debug seed; WP5's pairing) or a debug reconnect: drop everything, connect with what's stored. */
    fun restart(context: Context) {
        AndroidLinkDeps.attach(context)
        engine.restart()
    }

    /** Stop the link (the debug `linkOff`); see [LinkEngine.stop]. */
    fun stop(
        reason: String,
        hold: Boolean = false,
    ) = engine.stop(reason, hold)

    fun request(
        request: Request,
        onResult: (RequestResult) -> Unit = {},
    ) = engine.request(request, onResult)

    /** Debug only: one raw line on the live connection (a malformed request the encoder can't make). */
    fun sendRawForDebug(line: String) = engine.sendRawForDebug(line)

    /** Where pairing is (WP5): the Claudesk panel shows it. */
    val pairing: StateFlow<PairingState> get() = engine.pairing

    /**
     * Pair with the Claudesk in a scanned QR [uri] (the scanner, or the debug `pairPayload` extra). Only its length is
     * logged. A payload that isn't a Claudesk pairing code ends as [PairFailure.Invalid] with nothing sent.
     */
    fun pairUri(
        context: Context,
        uri: String,
    ) {
        AndroidLinkDeps.attach(context)
        engine.pairUri(uri)
    }

    /** The operator cancelled pairing on the phone: close the connection, nothing changes. */
    fun cancelPairing() = engine.cancelPairing()

    /** Unpair (D-g): tell Claudesk if the link is up, then delete the pins and the link key. */
    fun unpair(context: Context) {
        AndroidLinkDeps.attach(context)
        engine.unpair()
    }

    /** A request's end (the WP6+ keys read it; the debug extra logs it). */
    sealed interface RequestResult {
        data object Ok : RequestResult

        data class Error(
            val error: LinkError,
        ) : RequestResult

        /** Refused before sending: a limit, or `keys` held after a `timeout`. */
        data class RefusedLocally(
            val reason: String,
        ) : RequestResult

        data object TimedOut : RequestResult

        data object Dropped : RequestResult

        data object LinkOff : RequestResult
    }

    /** The permission's name (the `Manifest.permission` field is API 37+; minSdk is 31). */
    const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
}

/**
 * The link's state machine. It runs while the UI is in front, plus the same idle stop as HID after the UI leaves,
 * inside the app's process (no new foreground-service type).
 *
 * - **Legs (plan D-a, D-e):** the tailnet address always, plus the last Wi-Fi address Claudesk reported when
 *   `ACCESS_LOCAL_NETWORK` is granted (else that leg is skipped and [wifiPermissionNeeded] says so). Both start
 *   together; the first leg whose `hello` arrives wins ([LegRace]) and the others are closed.
 * - **Retry (plan D-d):** while the UI is in front, a network failure retries with [Backoff] (1, 2, 4, 8, 16, 30 s;
 *   reset by a UI return, a network change, new pins, or a connection that stayed up 30 s). A refusal (protocol,
 *   pair again, key locked) waits for one of those triggers instead.
 * - **Health:** the phone answers Claudesk's `ping` and sends its own every 10 s; a connection with no line for 25 s
 *   is dropped. A network change while up sends an immediate ping with a 5 s deadline.
 * - **Requests:** [request] sends one request and calls back with its outcome; the limits and the `keys` hold after
 *   a `timeout` are checked first, and nothing is sent when they refuse. A failed send closes the connection, so
 *   every request in flight settles as dropped.
 * - **Errors (WP5 Phase 1):** every control task runs guarded. An exception logs `link: control error err=<Class>`,
 *   drops the race and the connection, and schedules a retry, so the state machine never stalls silently. A leg or
 *   reader thread that throws reports a network failure; a request callback that throws is logged and skipped.
 *
 * Threads: one scheduled control thread owns every field below; each leg attempt and each connection's reader run on
 * their own thread and post back to it. **Logs carry the leg, outcome classes and counts only** (M5 rule): never an
 * address, a fingerprint, a workspace name or delivered text.
 */
internal class LinkEngine(
    private val deps: LinkDeps,
    /** Where log lines go (tag `Companion`); `LinkHubTest` collects them. */
    private val log: (String) -> Unit = { Log.i(AppInfo.LOG_TAG, it) },
    private val backoff: Backoff = Backoff(),
    private val tickMs: Long = TICK_MS,
    private val pingEveryMs: Long = PING_EVERY_MS,
    private val silentMs: Long = SILENT_MS,
) {
    private val _state = MutableStateFlow<LinkState>(LinkState.Off)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _view = MutableStateFlow(ClaudeskView())
    val view: StateFlow<ClaudeskView> = _view.asStateFlow()

    private val _identity = MutableStateFlow<String?>(null)
    val identity: StateFlow<String?> = _identity.asStateFlow()

    private val _wifiPermissionNeeded = MutableStateFlow(false)
    val wifiPermissionNeeded: StateFlow<Boolean> = _wifiPermissionNeeded.asStateFlow()

    private val _pairing = MutableStateFlow<PairingState>(PairingState.Idle)
    val pairing: StateFlow<PairingState> = _pairing.asStateFlow()

    /** The connected Claudesk's `claudesk_version`, set beside [identity]. */
    @Volatile
    var claudeskVersion: String? = null
        private set

    private val control =
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "link-control").apply { isDaemon = true } }

    // ---- control-thread state ----

    private val presence = UiPresence()
    private var held = false
    private var live: Live? = null
    private var race: LegRace? = null
    private var raceGen = 0
    private var retry: ScheduledFuture<*>? = null
    private var idleStop: ScheduledFuture<*>? = null
    private var heartbeat: ScheduledFuture<*>? = null
    private var expiry: ScheduledFuture<*>? = null
    private var networkWatched = false
    private var firstNetworkCall = true

    // Pairing (WP5): while one runs, the link doesn't connect; a new pair or a cancel bumps the generation, so a late
    // result from an older attempt closes its connection instead of being adopted.
    private var pairingActive = false
    private var pairingGen = 0

    @Volatile private var pairingSocket: java.net.Socket? = null
    private var unpairing: Unpairing? = null

    private class Unpairing {
        var done = false
    }

    /** One live connection and what belongs to it. */
    private class Live(
        val c: LinkChannel,
        val upAt: Long,
    ) {
        @Volatile var lastRx: Long = System.currentTimeMillis()

        @Volatile var lines = 0

        /** Why this side closed it (e.g. `silent`), so the drop line names the cause rather than the reader's error. */
        @Volatile var closeWhy: String? = null
        val requests = Requests(now = System::currentTimeMillis)
        val keyHold = KeyHold()
        val callbacks = HashMap<String, (LinkHub.RequestResult) -> Unit>()
    }

    // ---------------------------------------------------------------- guarded control tasks

    /** Runs [task] on the control thread, guarded. */
    private fun post(task: () -> Unit) = control.execute { guarded(task) }

    private fun later(
        ms: Long,
        task: () -> Unit,
    ): ScheduledFuture<*> = control.schedule({ guarded(task) }, ms, TimeUnit.MILLISECONDS)

    private fun guarded(task: () -> Unit) {
        try {
            task()
        } catch (e: Exception) {
            onControlError(e)
        }
    }

    /** A control task threw: name it, drop what's in flight, and try again later (never a silent stall). */
    private fun onControlError(e: Exception) {
        log("link: control error err=${e.javaClass.simpleName}")
        try {
            cancelRetry()
            abandonRace()
            closeLive("control_error")
            setState(LinkState.Off)
            scheduleRetry()
        } catch (again: Exception) {
            log("link: control error err=${again.javaClass.simpleName} during recovery")
        }
    }

    /** Test hook: returns once every task queued before it has run. */
    internal fun sync() {
        control.submit {}.get(5, TimeUnit.SECONDS)
    }

    /** Test hook: stop the control thread. */
    internal fun shutdown() {
        control.shutdownNow()
    }

    // ---------------------------------------------------------------- lifecycle

    /** The UI came to the front: cancel the idle stop, reset the backoff, connect if paired. */
    fun uiStarted() =
        post {
            watchNetwork()
            presence.onStart()
            idleStop?.cancel(false)
            idleStop = null
            if (held) return@post
            backoff.reset()
            if (live == null && race == null) {
                cancelRetry()
                connect()
            }
        }

    /** The UI left: when no activity is started, the idle stop counts down. */
    fun uiStopped() =
        post {
            if (presence.onStop() != false) return@post
            val ms = deps.idleLimitMs()
            idleStop?.cancel(false)
            idleStop =
                later(ms) {
                    idleStop = null
                    if (presence.visible) return@later
                    log("link: idle stop")
                    cancelRetry()
                    abandonRace()
                    closeLive("idle_stop")
                    setOffUnlessPaused()
                }
        }

    /** New pins or a debug reconnect: drop everything, connect with what's stored. */
    fun restart() =
        post {
            held = false
            backoff.reset()
            cancelRetry()
            abandonRace()
            closeLive("restart")
            connect()
        }

    /**
     * Stop the link (the debug `linkOff`). Pins stay. With [hold], neither a UI return nor a network change
     * reconnects it ([restart] clears the hold).
     */
    fun stop(
        reason: String,
        hold: Boolean = false,
    ) = post {
        if (hold) held = true
        cancelRetry()
        abandonRace()
        closeLive(reason)
        setOffUnlessPaused()
    }

    private fun watchNetwork() {
        if (networkWatched) return
        networkWatched = true
        deps.watchNetwork(
            onAvailable = {
                // The first call reports the network that was already there at registration: not a change.
                post {
                    if (firstNetworkCall) {
                        firstNetworkCall = false
                    } else {
                        onNetworkChange("available")
                    }
                }
            },
            onLost = {
                post {
                    firstNetworkCall = false
                    onNetworkChange("lost")
                }
            },
        )
    }

    private fun onNetworkChange(what: String) {
        log("link: network change what=$what")
        backoff.reset()
        if (held || !presence.visible) return
        val l = live
        if (l != null) {
            // Still the same path? One immediate ping; no line within 5 s means it's gone.
            val now = System.currentTimeMillis()
            l.c.send(LinkProtocol.PING_LINE)
            later(PROBE_MS) {
                if (live === l && l.lastRx < now) {
                    log("link: no answer after a network change")
                    l.c.close()
                }
            }
        } else if (race == null) {
            cancelRetry()
            connect()
        }
    }

    // ---------------------------------------------------------------- connecting

    private fun connect() {
        if (pairingActive) return // the pairing's own connection; its end connects (D-f)
        val pins = deps.pins()
        if (pins == null) {
            _wifiPermissionNeeded.value = false
            setState(LinkState.NotPaired)
            return
        }
        val key =
            try {
                deps.ensureKey()
            } catch (e: Exception) {
                log("link: key unavailable err=${e.javaClass.simpleName}")
                setState(LinkState.Refused(RefuseReason.KeyLocked))
                return
            }
        key.generatedMs?.let { log("link: key level=${key.level.wire} gen_ms=$it unlocked_required=${key.unlockedDeviceRequired}") }
        val open = deps.opener(pins)

        val legs = linkedMapOf(Leg.Tailnet to pins.tailnet)
        val granted = deps.wifiGranted()
        if (pins.lan != null) {
            if (granted) {
                legs[Leg.Wifi] = pins.lan
            } else {
                log("link: wifi leg skipped reason=permission")
            }
        }
        _wifiPermissionNeeded.value = pins.lan != null && !granted
        setState(LinkState.Connecting)
        log("link: connecting legs=${legs.keys.joinToString(",") { it.wire }}")
        log("link: legs tried=${legs.size}")
        val gen = ++raceGen
        race = LegRace(legs.keys)
        for ((leg, to) in legs) {
            Thread({
                // A leg that throws (a bug, not the network's answer) still settles the race.
                val r =
                    try {
                        open(leg, to)
                    } catch (e: Exception) {
                        LinkConnection.Opened.Failed(LegRace.Failure.Network, "leg_error:${e.javaClass.simpleName}")
                    }
                post { onLegResult(gen, leg, r) }
            }, "link-leg-${leg.wire}").apply { isDaemon = true }.start()
        }
    }

    private fun onLegResult(
        gen: Int,
        leg: Leg,
        r: LinkConnection.Opened,
    ) {
        val rc = race
        if (gen != raceGen || rc == null) {
            // An abandoned or finished attempt: close whatever it opened.
            if (r is LinkConnection.Opened.Ok) {
                log("link: leg lost leg=${leg.wire}")
                r.connection.close()
            }
            return
        }
        when (r) {
            is LinkConnection.Opened.Ok ->
                when (rc.onHello(leg)) {
                    is LegRace.Event.Won -> {
                        if (rc.settled) race = null
                        onUp(r.connection)
                    }
                    else -> {
                        log("link: leg lost leg=${leg.wire}")
                        r.connection.close()
                        if (rc.settled) race = null
                    }
                }
            is LinkConnection.Opened.Failed -> {
                val failure =
                    if (leg == Leg.Wifi && r.failure == LegRace.Failure.Network && !deps.wifiGranted()) {
                        LegRace.Failure.LocalNetworkPermission
                    } else {
                        r.failure
                    }
                if (rc.winner == null) log("link: leg failed leg=${leg.wire} failure=${failure.name} why=${r.why}")
                val e = rc.onFailed(leg, failure)
                if (rc.settled) race = null
                if (e is LegRace.Event.AllFailed) onAllFailed(e.verdict)
            }
        }
    }

    private fun onAllFailed(v: LegRace.Verdict) {
        when (v) {
            is LegRace.Verdict.Refused -> setState(LinkState.Refused(v.reason))
            is LegRace.Verdict.Retry -> {
                if (v.permissionNeeded) _wifiPermissionNeeded.value = true
                scheduleRetry()
            }
        }
    }

    private fun scheduleRetry() {
        if (held || !presence.visible) {
            setOffUnlessPaused()
            return
        }
        val ms = backoff.next()
        setState(LinkState.Connecting)
        log("link: retry backoff_ms=$ms")
        cancelRetry()
        retry =
            later(ms) {
                retry = null
                if (live == null && race == null && !held && presence.visible) connect()
            }
    }

    private fun cancelRetry() {
        retry?.cancel(false)
        retry = null
    }

    private fun abandonRace() {
        if (race != null) {
            raceGen++ // late results from the old attempt close themselves
            race = null
        }
    }

    // ---------------------------------------------------------------- a live connection

    private fun onUp(c: LinkChannel) {
        val l = Live(c, System.currentTimeMillis())
        live = l
        val h = c.hello
        _identity.value = h.identity
        claudeskVersion = h.claudeskVersion
        _view.value = ClaudeskView()
        setState(LinkState.Up(c.leg), " ms=${c.openMs}")
        log("link: hello protocol=${h.protocol} identity=${h.identity} lan=${if (h.lan != null) "yes" else "no"}")
        deps.storeHello(h)
        startHeartbeat()
        Thread({
            val why =
                try {
                    c.readLoop { line ->
                        l.lastRx = System.currentTimeMillis()
                        l.lines++
                        post { onLine(l, line) }
                    }
                } catch (e: Exception) {
                    c.close()
                    "reader_error:${e.javaClass.simpleName}"
                }
            post { onDropped(l, why) }
        }, "link-reader").apply { isDaemon = true }.start()
    }

    private fun onLine(
        l: Live,
        line: String,
    ) {
        if (live !== l) return
        when (val m = LinkProtocol.decode(line)) {
            Inbound.Ping -> l.c.send(LinkProtocol.PONG_LINE)
            Inbound.Pong -> Unit
            is Inbound.Workspaces -> {
                l.keyHold.onSnapshot()
                _view.value = _view.value.apply(m)
                log("link: workspaces n=${m.items.size}")
            }
            is Inbound.Focus -> {
                _view.value = _view.value.apply(m)
                log("link: focus panel=${m.panel.wire} active=${m.claudeskActive} ws=${m.workspaceId != null}")
            }
            is Inbound.Status -> {
                _view.value = _view.value.apply(m)
                log("link: status state=${m.displayState.wire}")
            }
            is Inbound.Result -> onResult(l, m)
            is Inbound.Hello -> log("link: hello again ignored")
            is Inbound.Unknown -> log("link: unknown message ignored")
            Inbound.Malformed -> log("link: malformed line ignored bytes=${line.length}")
        }
    }

    private fun onResult(
        l: Live,
        m: Inbound.Result,
    ) {
        val code = m.error?.let { " code=${it.code.wire}" } ?: ""
        val o = l.requests.onResult(m)
        if (o == null) {
            log("link: result unmatched ok=${m.ok}$code")
            return
        }
        l.keyHold.onOutcome(o)
        log("link: result type=${o.pending.request.type} ok=${m.ok}$code")
        val r = if (m.ok) LinkHub.RequestResult.Ok else LinkHub.RequestResult.Error(m.error ?: LinkError(ErrorCode.Other, ""))
        l.callbacks.remove(o.pending.reqId)?.let { settle(it, r) }
    }

    private fun onDropped(
        l: Live,
        why: String,
    ) {
        if (live !== l) return
        live = null
        stopHeartbeat()
        settleAll(l, LinkHub.RequestResult.Dropped)
        clearConnectionInfo()
        val upFor = System.currentTimeMillis() - l.upAt
        // ui=away: with no foreground service holding the process (HidService is the only one), Android cuts a
        // background app's network a few seconds after the UI leaves, before the idle stop (P4 verify-self, 2026-12-19).
        val ui = if (presence.visible) "front" else "away"
        log("link: drop leg=${l.c.leg.wire} reason=${l.closeWhy ?: why} lines=${l.lines} up_ms=$upFor ui=$ui")
        if (BackoffReset.afterDrop(upFor)) backoff.reset()
        setState(LinkState.Off)
        scheduleRetry()
    }

    private fun closeLive(reason: String) {
        val l = live ?: return
        live = null
        stopHeartbeat()
        settleAll(l, LinkHub.RequestResult.Dropped)
        clearConnectionInfo()
        l.c.close()
        log("link: closed leg=${l.c.leg.wire} reason=$reason")
    }

    private fun clearConnectionInfo() {
        _view.value = ClaudeskView()
        _identity.value = null
        claudeskVersion = null
    }

    private fun settleAll(
        l: Live,
        r: LinkHub.RequestResult,
    ) {
        l.requests.dropAll()
        val cbs = l.callbacks.values.toList()
        l.callbacks.clear()
        cbs.forEach { settle(it, r) }
    }

    /** Calls one request's callback; one that throws is logged and skipped, never stopping the others or the link. */
    private fun settle(
        cb: (LinkHub.RequestResult) -> Unit,
        r: LinkHub.RequestResult,
    ) {
        try {
            cb(r)
        } catch (e: Exception) {
            log("link: callback error err=${e.javaClass.simpleName}")
        }
    }

    /** A tick: drop a connection silent for [silentMs] (checked every tick, so it lands within one), ping every [pingEveryMs]. */
    private fun startHeartbeat() {
        stopHeartbeat()
        var lastPing = System.currentTimeMillis()
        // Guarded per tick: a throw is logged and recovered, and can't cancel the later ticks of a new connection.
        heartbeat =
            control.scheduleWithFixedDelay({
                guarded {
                    val l = live ?: return@guarded
                    val now = System.currentTimeMillis()
                    if (now - l.lastRx > silentMs) {
                        log("link: silent for ${silentMs / 1000}s")
                        l.closeWhy = "silent"
                        l.c.close() // the reader ends and onDropped runs
                    } else if (now - lastPing >= pingEveryMs) {
                        lastPing = now
                        l.c.send(LinkProtocol.PING_LINE)
                    }
                }
            }, tickMs, tickMs, TimeUnit.MILLISECONDS)
    }

    private fun stopHeartbeat() {
        heartbeat?.cancel(false)
        heartbeat = null
        expiry?.cancel(false)
        expiry = null
    }

    // ---------------------------------------------------------------- pairing (WP5 Phase 2)

    /** Parse [uri] and pair, or end as [PairFailure.Invalid] (only the payload's length is logged). */
    fun pairUri(uri: String) =
        post {
            log("pair: payload bytes=${uri.length}")
            when (val p = PairPayload.parse(uri, requireCode = true)) {
                is PairPayload.Parsed.Ok -> startPairing(p.payload)
                is PairPayload.Parsed.Invalid -> {
                    log("pair: payload refused reason=${p.reason.name}")
                    setPairing(PairingState.Ended.Failed(PairFailure.Invalid))
                }
            }
        }

    /**
     * Pairing (D-c, D-f): the current link stops while it runs (pins kept); one leg at a time on a pairing thread;
     * `result ok` → the new pins are stored and the same connection becomes the link; any other end restarts the
     * link with the pins there were before.
     */
    private fun startPairing(payload: PairPayload) {
        val gen = ++pairingGen
        closePairingSocket()
        pairingActive = true
        cancelRetry()
        abandonRace()
        closeLive("pairing")
        setState(LinkState.Connecting)
        val key =
            try {
                deps.ensureKey()
            } catch (e: Exception) {
                log("pair: key unavailable err=${e.javaClass.simpleName}")
                endPairing(gen, PairingState.Ended.Failed(PairFailure.KeyLocked), null, payload)
                return
            }
        key.generatedMs?.let { log("pair: key level=${key.level.wire} gen_ms=$it") }
        val flow = PairingFlow(payload, deps.wifiGranted())
        val opener = deps.pairOpener(payload)
        Thread({
            var step = flow.start()
            var conn: LinkChannel? = null
            while (step is PairingFlow.Step.Connect) {
                val leg = step.leg
                post { if (gen == pairingGen) setPairing(PairingState.Connecting(leg), " leg=${leg.wire}") }
                val outcome =
                    try {
                        opener.open(leg, step.to, onSocket = { pairingSocket = it }) {
                            post { if (gen == pairingGen) setPairing(PairingState.AwaitingConfirm) }
                        }
                    } catch (e: Exception) {
                        LinkConnection.PairOutcome(PairingFlow.Attempt.DroppedAfterPair, null, "pair_error:${e.javaClass.simpleName}")
                    }
                post { if (gen == pairingGen) log("pair: attempt leg=${leg.wire} why=${outcome.why}") }
                conn = outcome.connection
                step = flow.onAttempt(outcome.attempt)
            }
            val end = (step as PairingFlow.Step.Done).end
            val c = conn
            post { endPairing(gen, end, c, payload) }
        }, "link-pairing").apply { isDaemon = true }.start()
    }

    private fun endPairing(
        gen: Int,
        end: PairingState.Ended,
        conn: LinkChannel?,
        payload: PairPayload,
    ) {
        if (gen != pairingGen) {
            conn?.close() // superseded or cancelled: never adopt it
            return
        }
        pairingActive = false
        pairingSocket = null
        if (end is PairingState.Ended.Paired) {
            deps.storePins(payload)
            setPairing(end)
            backoff.reset()
            held = false
            if (conn != null) onUp(conn) else connect()
        } else {
            conn?.close()
            setPairing(end)
            connect() // D-f: the old pins, if there were any
        }
    }

    /** The operator cancelled on the phone. */
    fun cancelPairing() =
        post {
            if (!pairingActive) return@post
            pairingGen++
            pairingActive = false
            closePairingSocket()
            setPairing(PairingState.Ended.Cancelled)
            connect()
        }

    private fun closePairingSocket() {
        pairingSocket?.let { runCatching { it.close() } }
        pairingSocket = null
    }

    private fun setPairing(
        s: PairingState,
        extra: String = "",
    ) {
        _pairing.value = s
        log("pair: state=${s.wire}$extra")
    }

    /** Unpair (D-g): if up, `unpair {}` and its `result` (≤ [UNPAIR_WAIT_MS]); then the pins and the key go. */
    fun unpair() =
        post {
            if (unpairing != null) return@post
            val u = Unpairing()
            unpairing = u
            log("link: unpair up=${live != null}")
            if (pairingActive) {
                pairingGen++
                pairingActive = false
                closePairingSocket()
            }
            if (live == null) {
                finishUnpair(u)
            } else {
                request(Request.Unpair) { post { finishUnpair(u) } }
                later(UNPAIR_WAIT_MS) { finishUnpair(u) }
            }
        }

    private fun finishUnpair(u: Unpairing) {
        if (u.done) return
        u.done = true
        unpairing = null
        cancelRetry()
        abandonRace()
        closeLive("unpaired")
        deps.clearPins()
        deps.deleteKey()
        held = false
        _pairing.value = PairingState.Idle
        log("link: unpaired pins=cleared key=deleted")
        connect() // no pins: not paired
    }

    // ---------------------------------------------------------------- requests

    /** Sends [request] if the link is up and the limits allow it; [onResult] runs on the control thread. */
    fun request(
        request: Request,
        onResult: (LinkHub.RequestResult) -> Unit = {},
    ) = post {
        val l = live
        if (l == null) {
            log("link: request refused locally type=${request.type} reason=link_off")
            settle(onResult, LinkHub.RequestResult.LinkOff)
            return@post
        }
        LinkProtocol.check(request)?.let {
            log("link: request refused locally type=${request.type} reason=${it.wire}")
            settle(onResult, LinkHub.RequestResult.RefusedLocally(it.wire))
            return@post
        }
        if (request is Request.Keys && l.keyHold.isHeld(request.workspaceId)) {
            log("link: request refused locally type=keys reason=held_after_timeout")
            settle(onResult, LinkHub.RequestResult.RefusedLocally("held_after_timeout"))
            return@post
        }
        val id = l.requests.register(request)
        l.callbacks[id] = onResult
        if (!l.c.send(LinkProtocol.encode(request, id))) {
            // The connection is gone: close it, so the reader ends and onDropped settles every request in flight.
            log("link: send failed type=${request.type}")
            l.closeWhy = "send_failed"
            l.c.close()
            return@post
        }
        log("link: request sent type=${request.type}")
        scheduleExpiry(l)
    }

    /** Debug only: one raw line on the live connection (a malformed request the encoder can't make). */
    fun sendRawForDebug(line: String) =
        post {
            val l = live
            if (l == null) {
                log("link: raw refused reason=link_off")
            } else {
                l.c.send(line)
                log("link: raw sent bytes=${line.length}")
            }
        }

    private fun scheduleExpiry(l: Live) {
        if (expiry != null) return
        val ms = l.requests.nextExpiryInMs() ?: return
        expiry =
            later(ms) {
                expiry = null
                if (live !== l) return@later
                for (o in l.requests.expire()) {
                    l.keyHold.onOutcome(o)
                    log("link: request timed out type=${o.pending.request.type}")
                    l.callbacks.remove(o.pending.reqId)?.let { settle(it, LinkHub.RequestResult.TimedOut) }
                }
                scheduleExpiry(l)
            }
    }

    // ---------------------------------------------------------------- state

    private fun setOffUnlessPaused() {
        when (_state.value) {
            LinkState.NotPaired, is LinkState.Refused -> Unit
            else -> setState(LinkState.Off)
        }
    }

    private fun setState(
        s: LinkState,
        extra: String = "",
    ) {
        if (_state.value == s && extra.isEmpty()) return
        _state.value = s
        val name =
            when (s) {
                LinkState.NotPaired -> "not_paired"
                LinkState.Off -> "off"
                LinkState.Connecting -> "connecting"
                is LinkState.Up -> "up leg=${s.leg.wire}"
                is LinkState.Refused -> "refused reason=${s.reason.wire}"
            }
        log("link: state=$name$extra")
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val PING_EVERY_MS = 10_000L
        const val SILENT_MS = 25_000L
        const val PROBE_MS = 5_000L
        const val UNPAIR_WAIT_MS = 5_000L
    }
}
