package com.claudesk.companion.link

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
 * The link's state machine. It runs while the UI is in front, plus the same idle stop as HID after the UI leaves,
 * inside the app's process (no new foreground-service type).
 *
 * - **Legs:** one attempt at a time ([LegChoice]; operator, 2026-12-24), on Wi-Fi: the Mac
 *   looked up by its name ([Mdns]) every time, then the last QR code's address. When a round finds nothing
 *   the strip offers a retry and the Claudesk panel the tailnet ([LinkState.AskLeg])
 *   and Wi-Fi keeps being retried; the tailnet is never used unasked. Without `ACCESS_LOCAL_NETWORK`,
 *   [wifiPermissionNeeded] says so. Never two at once: Claudesk keeps one connection per phone, the newest.
 * - **Retry (plan D-d):** while the UI is in front, a network failure retries with [Backoff] (1, 2, 4, 8, 16, 30 s;
 *   reset by a UI return, a network change, new pins, or a connection that stayed up 30 s). A refusal (protocol,
 *   pair again, key locked) waits for one of those triggers instead.
 * - **Health:** the phone answers Claudesk's `ping` and sends its own every 10 s; a connection with no line for 25 s
 *   is dropped. A network change while up sends an immediate ping with a 5 s deadline.
 * - **Requests:** [request] sends one request and calls back with its outcome; the limits and the `keys` hold after
 *   a `timeout` are checked first, and nothing is sent when they refuse. A failed send closes the connection, so
 *   every request in flight settles as dropped.
 * - **Errors (WP5 Phase 1):** every control task runs guarded. An exception logs `link: control error err=<Class>`,
 *   drops the attempt and the connection, and schedules a retry, so the state machine never stalls silently. A leg or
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

    /**
     * Hears every state change on the control thread, **behind every request made before it**: a callback that asks for
     * something as the link drops gets its own answer (link off) first. A collector of [state] runs on its own thread
     * and can overtake those answers.
     */
    @Volatile
    var onState: (LinkState) -> Unit = {}

    /** Each `remote_session` push on the live connection, on the thread that settles results (M6). */
    @Volatile
    var onRemoteSession: (Inbound.RemoteSession) -> Unit = {}

    private val _view = MutableStateFlow(ClaudeskView())
    val view: StateFlow<ClaudeskView> = _view.asStateFlow()

    private val _identity = MutableStateFlow<String?>(null)
    val identity: StateFlow<String?> = _identity.asStateFlow()

    private val _wifiPermissionNeeded = MutableStateFlow(false)
    val wifiPermissionNeeded: StateFlow<Boolean> = _wifiPermissionNeeded.asStateFlow()

    /** The connected Claudesk's `claudesk_version`, set beside [identity]. */
    @Volatile
    var claudeskVersion: String? = null
        private set

    private val control =
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "link-control").apply { isDaemon = true } }

    // ---- control-thread state ----

    private val presence = UiPresence()
    private val choice = LegChoice()

    private var held = false
    private var live: Live? = null
    private var attempt: Attempt? = null
    private var retry: ScheduledFuture<*>? = null
    private var idleStop: ScheduledFuture<*>? = null
    private var heartbeat: ScheduledFuture<*>? = null
    private var expiry: ScheduledFuture<*>? = null
    private var networkWatched = false
    private var firstNetworkCall = true

    /** Pairing and Unpair ([LinkPairing]); its methods run on the control thread. */
    private val pairingDriver =
        LinkPairing(
            deps,
            log,
            object : LinkPairing.Host {
                override fun post(task: () -> Unit) = this@LinkEngine.post(task)

                override fun later(
                    ms: Long,
                    task: () -> Unit,
                ) {
                    this@LinkEngine.later(ms, task)
                }

                override fun stopForPairing() {
                    cancelRetry()
                    abandonAttempt()
                    closeLive("pairing")
                    setState(LinkState.Connecting)
                }

                override fun adopt(conn: LinkChannel?) {
                    backoff.reset()
                    choice.retryWifi() // new pins: Wi-Fi first
                    held = false
                    _paired.value = true
                    if (conn != null) onUp(conn) else connect()
                }

                override fun reconnect() = reconnectIfAllowed()

                override fun startOverOnWifi() = this@LinkEngine.restart()

                override fun isUp(): Boolean = live != null

                override fun request(
                    request: Request,
                    onResult: (LinkHub.RequestResult) -> Unit,
                ) = this@LinkEngine.request(request, onResult = onResult)

                override fun dropForUnpair() {
                    cancelRetry()
                    abandonAttempt()
                    closeLive("unpaired")
                    held = false
                }
            },
        )

    /** Where pairing is (WP5): the Claudesk panel shows it. */
    val pairing: StateFlow<PairingState> get() = pairingDriver.state

    private val _paired = MutableStateFlow(false)

    /**
     * Whether pins are stored (review MAJOR SURFACE-2026-12-21-QUALITY-PANEL-PAIRED-FROM-LINK-STATE): read from the pins on
     * every connect, set by a pairing's success and cleared by Unpair. The panel's "Paired with Claudesk" comes from this,
     * never from the link state (a first pairing reads `Connecting` with no pins).
     */
    val paired: StateFlow<Boolean> = _paired.asStateFlow()

    /** One connect attempt at one address, or the look-up of the Mac's address ([to] null). */
    private class Attempt(
        val to: LegChoice.Step.Connect?,
    ) {
        val leg get() = to?.leg ?: Leg.Wifi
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
            pairingDriver.recover()
            cancelRetry()
            abandonAttempt()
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
            if (live == null && attempt == null) {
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
                    abandonAttempt()
                    closeLive("idle_stop")
                    setOffUnlessPaused()
                }
        }

    /** New pins or a debug reconnect: drop everything, connect with what's stored. */
    fun restart() =
        post {
            held = false
            backoff.reset()
            choice.retryWifi() // new pins or a debug reconnect: Wi-Fi first
            cancelRetry()
            abandonAttempt()
            closeLive("restart")
            if (_state.value is LinkState.AskLeg) setState(LinkState.Connecting) // the question was about the old pins
            connect()
        }

    /** The strip's Retry Wi-Fi: a new round on Wi-Fi now, dropping a Use tailnet. */
    fun retryWifi() =
        post {
            log("link: leg choice=retry_wifi")
            choice.retryWifi()
            startOver()
        }

    /** The Claudesk panel's Use tailnet: only the tailnet leg, until the phone's networks change. */
    fun useTailnet() =
        post {
            log("link: leg choice=use_tailnet")
            choice.useTailnet()
            startOver()
        }

    /** The operator chose: what is being tried quietly gives way to it. */
    private fun startOver() {
        backoff.reset()
        if (live != null) return
        cancelRetry()
        abandonAttempt()
        setState(LinkState.Connecting)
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
        abandonAttempt()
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
        // Turning Tailscale on is a change too, right after Use tailnet: the choice falls only with the phone's own
        // networks ([LegChoice.next]).
        choice.startRound()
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
        } else {
            reconnectIfAllowed()
        }
    }

    /**
     * Connect unless something already is, the link is held (the debug `linkOff`) or the UI is away (review MINOR
     * SURFACE-2026-12-21-QUALITY-PAIRING-CONNECT-SKIPS-HOLD: every caller outside [uiStarted]/[restart] goes through
     * here). Held or away, the state still settles: not paired, or off.
     */
    private fun reconnectIfAllowed() {
        if (live != null || attempt != null) return
        cancelRetry()
        if (!held && presence.visible) {
            connect()
            return
        }
        val pins = deps.pins()
        _paired.value = pins != null
        if (pins == null) setState(LinkState.NotPaired) else setOffUnlessPaused()
    }

    // ---------------------------------------------------------------- connecting

    private fun connect() {
        if (pairingDriver.active) return // the pairing's own connection; its end connects (D-f)
        val pins = deps.pins()
        _paired.value = pins != null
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

        // ONE thing per attempt ([LegChoice]): Claudesk keeps one live connection per phone, so two legs that
        // both authenticate leave the phone with none.
        val granted = deps.wifiGranted()
        val known = LegChoice.Known(pins.lan, pins.tailnet, named = pins.macName != null, wifiAllowed = granted)
        if (known.hasWifi && !granted) log("link: wifi leg skipped reason=permission")
        _wifiPermissionNeeded.value = known.hasWifi && !granted
        if (!granted && pins.tailnet == null) {
            // Paired from a Wi-Fi-only code (no `ts=`) without the local-network grant: nothing to try until Allow.
            log("link: no leg reason=permission")
            setState(LinkState.Off)
            return
        }
        val step = choice.next(known, deps.localNetworks())
        if (step == null) {
            endRound(known)
            return
        }
        if (_state.value !is LinkState.AskLeg) setState(LinkState.Connecting) // a quiet retry keeps the question up
        val a = Attempt(step as? LegChoice.Step.Connect)
        attempt = a
        if (step is LegChoice.Step.Connect) {
            log("link: connecting leg=${step.leg.wire}")
            onLegThread(step.leg.wire) {
                // A leg that throws (a bug, not the network's answer) still ends the attempt.
                val r =
                    try {
                        open(step.leg, step.to)
                    } catch (e: Exception) {
                        LinkConnection.Opened.Failed(LegFailure.Network, "leg_error:${e.javaClass.simpleName}")
                    }
                post { onAttemptResult(a, r) }
            }
        } else {
            val name = pins.macName.orEmpty()
            val port = (pins.lan ?: pins.tailnet)?.port ?: 0 // Claudesk uses one port on every address
            onLegThread("lookup") {
                val found =
                    try {
                        deps.lookUp(name).mapNotNull { HostPort.parse("$it:$port") }
                    } catch (e: Exception) {
                        log("link: look-up error err=${e.javaClass.simpleName}")
                        emptyList()
                    }
                post {
                    if (attempt !== a) return@post
                    attempt = null
                    log("link: look-up found=${found.size}")
                    choice.found(found)
                    if (held || !presence.visible) scheduleRetry() else connect()
                }
            }
        }
    }

    private fun onLegThread(
        name: String,
        block: () -> Unit,
    ) = Thread(block, "link-leg-$name").apply { isDaemon = true }.start()

    /** Nothing left to try: offer the tailnet if there is one, and start the next round after the backoff. */
    private fun endRound(known: LegChoice.Known) {
        val mismatch = choice.mismatch
        choice.startRound()
        when {
            mismatch -> setState(LinkState.Refused(RefuseReason.PairAgain))
            choice.asksAtEnd(known) -> {
                setState(LinkState.AskLeg(tailnetFailed = choice.tailnetChosen, canUseTailnet = known.tailnet != null))
                scheduleRetry(quiet = true)
            }
            else -> scheduleRetry()
        }
    }

    private fun onAttemptResult(
        a: Attempt,
        r: LinkConnection.Opened,
    ) {
        if (attempt !== a) {
            // An abandoned attempt: close whatever it opened.
            if (r is LinkConnection.Opened.Ok) {
                log("link: leg lost leg=${a.leg.wire}")
                r.connection.close()
            }
            return
        }
        attempt = null
        when (r) {
            is LinkConnection.Opened.Ok -> onUp(r.connection)
            is LinkConnection.Opened.Failed -> {
                val noGrant = a.leg == Leg.Wifi && r.failure == LegFailure.Network && !deps.wifiGranted()
                val failure = if (noGrant) LegFailure.LocalNetworkPermission else r.failure
                log("link: leg failed leg=${a.leg.wire} failure=${failure.name} why=${r.why}")
                onAttemptFailed(a, failure)
            }
        }
    }

    private fun onAttemptFailed(
        a: Attempt,
        failure: LegFailure,
    ) {
        val refusal = failure.refusal
        val needsGrant = failure == LegFailure.LocalNetworkPermission
        if (needsGrant) _wifiPermissionNeeded.value = true
        // On Wi-Fi an old address may be some other machine's by now, so another certificate there isn't the verdict yet.
        val otherMachine = a.leg == Leg.Wifi && failure == LegFailure.PinMismatch
        if (refusal != null && !otherMachine) {
            choice.startRound()
            setState(LinkState.Refused(refusal))
            return
        }
        a.to?.let { choice.failed(it, otherCertificate = otherMachine) }
        if (held || !presence.visible) scheduleRetry() else connect() // the next address at once, or the round's end
    }

    /**
     * Claudesk says it is at [address] and the phone is on that network: ask the network for the machine's name, so it can
     * be found again at its next address. Off the control thread; no answer changes nothing.
     */
    private fun learnMacName(
        l: Live,
        address: String?,
    ) {
        if (address == null || !deps.wifiGranted() || deps.localNetworks().none { it.contains(address) }) return
        onLegThread("name") {
            try {
                val name = deps.nameOf(address)
                post {
                    if (live !== l) return@post // unpaired or paired with another Mac meanwhile
                    if (name != null) deps.storeMacName(name)
                    log("link: mac name known=${name != null}")
                }
            } catch (e: Exception) {
                log("link: mac name error err=${e.javaClass.simpleName}")
            }
        }
    }

    /** [quiet]: keep the state (the question on the strip) while waiting. */
    private fun scheduleRetry(quiet: Boolean = false) {
        if (held || !presence.visible) {
            setOffUnlessPaused()
            return
        }
        val ms = backoff.next()
        if (!quiet) setState(LinkState.Connecting)
        log("link: retry backoff_ms=$ms")
        cancelRetry()
        retry =
            later(ms) {
                retry = null
                if (live != null || attempt != null) return@later
                if (!held && presence.visible) connect() else setOffUnlessPaused()
            }
    }

    private fun cancelRetry() {
        retry?.cancel(false)
        retry = null
    }

    /** A late result from the abandoned attempt closes itself ([onAttemptResult]). */
    private fun abandonAttempt() {
        attempt = null
    }

    // ---------------------------------------------------------------- a live connection

    private fun onUp(c: LinkChannel) {
        val l = Live(c, System.currentTimeMillis())
        live = l
        choice.startRound() // the next connect asks the network again: the Mac may have moved by then
        val h = c.hello
        _identity.value = h.identity
        claudeskVersion = h.claudeskVersion
        _view.value = ClaudeskView()
        setState(LinkState.Up(c.leg), " ms=${c.openMs}")
        log("link: hello protocol=${h.protocol} identity=${h.identity} lan=${if (h.lan != null) "yes" else "no"}")
        deps.storeHello(h)
        learnMacName(l, HostPort.parse(h.lan)?.host)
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
            is Inbound.RemoteSession -> {
                log("link: remote_session state=${if (m is Inbound.RemoteSession.On) "on" else "failed"}")
                shielded("link: listener error err=") { onRemoteSession(m) }
            }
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

    /** Calls one request's callback. */
    private fun settle(
        cb: (LinkHub.RequestResult) -> Unit,
        r: LinkHub.RequestResult,
    ) = shielded("link: callback error err=") { cb(r) }

    /** Code from outside the link: one that throws is logged and skipped, never stopping the others or the link. */
    private inline fun shielded(
        line: String,
        call: () -> Unit,
    ) {
        try {
            call()
        } catch (e: Exception) {
            log(line + e.javaClass.simpleName)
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

    // ---------------------------------------------------------------- pairing (WP5; LinkPairing)

    /** Parse [uri] and pair, or end as [PairFailure.Invalid] (only the payload's length is logged). */
    fun pairUri(uri: String) = post { pairingDriver.pairUri(uri) }

    /** The operator cancelled pairing on the phone. */
    fun cancelPairing() = post { pairingDriver.cancel() }

    /** The Claudesk panel closed: a finished pairing's end stops showing (review MINOR PAIRING-END-STATE-STICKS). */
    fun clearPairingEnd() = post { pairingDriver.clearEnd() }

    /** The operator granted local network access: the pairing panel moves on, and the link connects again, Wi-Fi first. */
    fun localNetworkGranted() {
        post { pairingDriver.localNetworkGranted() }
        restart()
    }

    /** Unpair (D-g): if up, `unpair {}` and its `result`; then the pins and the key go. */
    fun unpair() = post { pairingDriver.unpair() }

    // ---------------------------------------------------------------- requests

    /**
     * Sends [request] if the link is up and the limits allow it; [onResult] runs on the control thread. [onReqId] gets its
     * `req_id` first, on the same thread and before it goes out, so no answer or push can come before the caller knows it.
     */
    fun request(
        request: Request,
        onReqId: (String) -> Unit = {},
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
        shielded("link: callback error err=") { onReqId(id) }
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
        post { onState(s) }
        // A refusal makes any old pairing end ("Paired.", a failure) stale beside "pair again" (review MINOR).
        if (s is LinkState.Refused) pairingDriver.clearEnd()
        val name =
            when (s) {
                LinkState.NotPaired -> "not_paired"
                LinkState.Off -> "off"
                LinkState.Connecting -> "connecting"
                is LinkState.Up -> "up leg=${s.leg.wire}"
                is LinkState.Refused -> "refused reason=${s.reason.wire}"
                is LinkState.AskLeg ->
                    "ask_leg" +
                        if (s.tailnetFailed) {
                            " tailnet=failed"
                        } else if (!s.canUseTailnet) {
                            " tailnet=none"
                        } else {
                            ""
                        }
            }
        log("link: state=$name$extra")
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val PING_EVERY_MS = 10_000L
        const val SILENT_MS = 25_000L
        const val PROBE_MS = 5_000L
    }
}
