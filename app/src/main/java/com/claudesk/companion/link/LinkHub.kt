package com.claudesk.companion.link

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.util.Log
import com.claudesk.companion.AppInfo
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.UiPresence
import com.claudesk.companion.settings.CompanionSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The one Claudesk link (arch → Phone side; like `HidHub`, a process-wide handle). It runs while the UI is in front,
 * plus the same idle stop as HID after the UI leaves, inside the app's process (no new foreground-service type).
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
 *   a `timeout` are checked first, and nothing is sent when they refuse.
 *
 * Threads: one scheduled control thread owns every field below; each leg attempt and each connection's reader run on
 * their own thread and post back to it. **Logs carry the leg, outcome classes and counts only** (M5 rule): never an
 * address, a fingerprint, a workspace name or delivered text.
 */
@SuppressLint("StaticFieldLeak") // `app` only ever holds the application context, which lives as long as the process
object LinkHub {
    private val _state = MutableStateFlow<LinkState>(LinkState.Off)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _view = MutableStateFlow(ClaudeskView())

    /** The live connection's workspaces and focus (WP6's tiles); empty while the link is down. */
    val view: StateFlow<ClaudeskView> = _view.asStateFlow()

    private val _identity = MutableStateFlow<String?>(null)

    /** The connected Claudesk's `hello.identity` (`dev` is shown on the strip, Phase 5). */
    val identity: StateFlow<String?> = _identity.asStateFlow()

    private val _wifiPermissionNeeded = MutableStateFlow(false)

    /** A Wi-Fi address is known but `ACCESS_LOCAL_NETWORK` isn't granted, so that leg is skipped (plan D-c). */
    val wifiPermissionNeeded: StateFlow<Boolean> = _wifiPermissionNeeded.asStateFlow()

    /** Where the hub's log lines go (tag `Companion`); tests swap it. */
    internal var log: (String) -> Unit = { Log.i(AppInfo.LOG_TAG, it) }

    private val control =
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "link-control").apply { isDaemon = true } }

    // ---- control-thread state ----

    /** Always the APPLICATION context (every setter takes `applicationContext`): it lives as long as the process. */
    private var app: Context? = null
    private val presence = UiPresence()
    private var held = false
    private var live: Live? = null
    private var race: LegRace? = null
    private var raceGen = 0
    private val backoff = Backoff()
    private var retry: ScheduledFuture<*>? = null
    private var idleStop: ScheduledFuture<*>? = null
    private var heartbeat: ScheduledFuture<*>? = null
    private var expiry: ScheduledFuture<*>? = null
    private var networkWatched = false

    /** One live connection and what belongs to it. */
    private class Live(
        val c: LinkConnection,
        val upAt: Long,
    ) {
        @Volatile var lastRx: Long = System.currentTimeMillis()

        @Volatile var lines = 0

        /** Why this side closed it (e.g. `silent`), so the drop line names the cause rather than the reader's error. */
        @Volatile var closeWhy: String? = null
        val requests = Requests(now = System::currentTimeMillis)
        val keyHold = KeyHold()
        val callbacks = HashMap<String, (RequestResult) -> Unit>()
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

    // ---------------------------------------------------------------- lifecycle

    /** The UI came to the front (MainActivity onStart): cancel the idle stop, reset the backoff, connect if paired. */
    fun uiStarted(context: Context) {
        val a = context.applicationContext
        control.execute {
            app = a
            watchNetwork(a)
            presence.onStart()
            idleStop?.cancel(false)
            idleStop = null
            if (held) return@execute
            backoff.reset()
            if (live == null && race == null) {
                cancelRetry()
                connect()
            }
        }
    }

    /** The UI left (MainActivity onStop): when no activity is started, the idle stop counts down. */
    fun uiStopped() {
        control.execute {
            if (presence.onStop() != false) return@execute
            val ms = HidHub.debugIdleStopMs ?: idleLimitMs()
            idleStop?.cancel(false)
            idleStop =
                control.schedule({
                    idleStop = null
                    if (presence.visible) return@schedule
                    log("link: idle stop")
                    cancelRetry()
                    abandonRace()
                    closeLive("idle_stop")
                    setOffUnlessPaused()
                }, ms, TimeUnit.MILLISECONDS)
        }
    }

    /** New pins (the debug seed; WP5's pairing) or a debug reconnect: drop everything, connect with what's stored. */
    fun restart(context: Context) {
        val a = context.applicationContext
        control.execute {
            app = a
            held = false
            backoff.reset()
            cancelRetry()
            abandonRace()
            closeLive("restart")
            connect()
        }
    }

    /**
     * Stop the link (the debug `linkOff`). Pins stay. With [hold], neither a UI return nor a network change
     * reconnects it ([restart] clears the hold).
     */
    fun stop(
        reason: String,
        hold: Boolean = false,
    ) {
        control.execute {
            if (hold) held = true
            cancelRetry()
            abandonRace()
            closeLive(reason)
            setOffUnlessPaused()
        }
    }

    private fun idleLimitMs(): Long {
        val a = app ?: return CompanionSettings.DEFAULT_IDLE_STOP_MINUTES * 60_000L
        val minutes = runBlocking { CompanionSettings(a).idleStopMinutes.first() }
        return minutes * 60_000L
    }

    private fun watchNetwork(a: Context) {
        if (networkWatched) return
        networkWatched = true
        val cm = a.getSystemService(ConnectivityManager::class.java) ?: return
        var first = true
        cm.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // The first call reports the network that was already there at registration: not a change.
                    control.execute {
                        if (first) {
                            first = false
                        } else {
                            onNetworkChange("available")
                        }
                    }
                }

                override fun onLost(network: Network) {
                    control.execute {
                        first = false
                        onNetworkChange("lost")
                    }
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
            control.schedule({
                if (live === l && l.lastRx < now) {
                    log("link: no answer after a network change")
                    l.c.close()
                }
            }, PROBE_MS, TimeUnit.MILLISECONDS)
        } else if (race == null) {
            cancelRetry()
            connect()
        }
    }

    // ---------------------------------------------------------------- connecting

    private fun connect() {
        val a = app ?: return
        val pins = runBlocking { LinkStore(a).pins() }
        if (pins == null) {
            _wifiPermissionNeeded.value = false
            setState(LinkState.NotPaired)
            return
        }
        val key =
            try {
                LinkKey.ensure()
            } catch (e: Exception) {
                log("link: key unavailable err=${e.javaClass.simpleName}")
                setState(LinkState.Refused(RefuseReason.KeyLocked))
                return
            }
        key.generatedMs?.let { log("link: key level=${key.level.wire} gen_ms=$it unlocked_required=${key.unlockedDeviceRequired}") }
        val tls = PinnedTls.context(LinkKey.ALIAS, LinkKey.privateKey(), arrayOf(LinkKey.certificate()), pins.fingerprint)

        val legs = linkedMapOf(Leg.Tailnet to pins.tailnet)
        val granted = wifiGranted()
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
                val r = LinkConnection.open(leg, to, tls, keyUsable = LinkKey::canSign)
                control.execute { onLegResult(gen, leg, r) }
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
                    if (leg == Leg.Wifi && r.failure == LegRace.Failure.Network && !wifiGranted()) {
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

    /**
     * Whether the Wi-Fi leg may connect: below API 37 there is no local-network permission (nothing to grant), from 37
     * `ACCESS_LOCAL_NETWORK` must be granted (WP1: without it the connect times out silently).
     */
    private fun wifiGranted(): Boolean =
        Build.VERSION.SDK_INT < 37 || app?.checkSelfPermission(ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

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
            control.schedule({
                retry = null
                if (live == null && race == null && !held && presence.visible) connect()
            }, ms, TimeUnit.MILLISECONDS)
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

    private fun onUp(c: LinkConnection) {
        val l = Live(c, System.currentTimeMillis())
        live = l
        val h = c.hello
        _identity.value = h.identity
        _view.value = ClaudeskView()
        setState(LinkState.Up(c.leg), " ms=${c.openMs}")
        log("link: hello protocol=${h.protocol} identity=${h.identity} lan=${if (h.lan != null) "yes" else "no"}")
        app?.let { a -> runBlocking { LinkStore(a).onHello(h) } }
        startHeartbeat()
        Thread({
            val why =
                c.readLoop { line ->
                    l.lastRx = System.currentTimeMillis()
                    l.lines++
                    control.execute { onLine(l, line) }
                }
            control.execute { onDropped(l, why) }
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
        val r = if (m.ok) RequestResult.Ok else RequestResult.Error(m.error ?: LinkError(ErrorCode.Other, ""))
        l.callbacks.remove(o.pending.reqId)?.invoke(r)
    }

    private fun onDropped(
        l: Live,
        why: String,
    ) {
        if (live !== l) return
        live = null
        stopHeartbeat()
        settleAll(l, RequestResult.Dropped)
        _view.value = ClaudeskView()
        _identity.value = null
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
        settleAll(l, RequestResult.Dropped)
        _view.value = ClaudeskView()
        _identity.value = null
        l.c.close()
        log("link: closed leg=${l.c.leg.wire} reason=$reason")
    }

    private fun settleAll(
        l: Live,
        r: RequestResult,
    ) {
        l.requests.dropAll()
        val cbs = l.callbacks.values.toList()
        l.callbacks.clear()
        cbs.forEach { it(r) }
    }

    /** A 1 s tick: drop a connection silent for 25 s (checked every second, so it lands at 25–26 s), ping every 10 s. */
    private fun startHeartbeat() {
        stopHeartbeat()
        var lastPing = System.currentTimeMillis()
        heartbeat =
            control.scheduleWithFixedDelay({
                val l = live ?: return@scheduleWithFixedDelay
                val now = System.currentTimeMillis()
                if (now - l.lastRx > SILENT_MS) {
                    log("link: silent for ${SILENT_MS / 1000}s")
                    l.closeWhy = "silent"
                    l.c.close() // the reader ends and onDropped runs
                } else if (now - lastPing >= PING_EVERY_MS) {
                    lastPing = now
                    l.c.send(LinkProtocol.PING_LINE)
                }
            }, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS)
    }

    private fun stopHeartbeat() {
        heartbeat?.cancel(false)
        heartbeat = null
        expiry?.cancel(false)
        expiry = null
    }

    // ---------------------------------------------------------------- requests

    /** Sends [request] if the link is up and the limits allow it; [onResult] runs on the control thread. */
    fun request(
        request: Request,
        onResult: (RequestResult) -> Unit = {},
    ) {
        control.execute {
            val l = live
            if (l == null) {
                log("link: request refused locally type=${request.type} reason=link_off")
                onResult(RequestResult.LinkOff)
                return@execute
            }
            LinkProtocol.check(request)?.let {
                log("link: request refused locally type=${request.type} reason=${it.wire}")
                onResult(RequestResult.RefusedLocally(it.wire))
                return@execute
            }
            if (request is Request.Keys && l.keyHold.isHeld(request.workspaceId)) {
                log("link: request refused locally type=keys reason=held_after_timeout")
                onResult(RequestResult.RefusedLocally("held_after_timeout"))
                return@execute
            }
            val id = l.requests.register(request)
            l.callbacks[id] = onResult
            if (!l.c.send(LinkProtocol.encode(request, id))) {
                l.requests.dropAll()
                l.callbacks.remove(id)?.invoke(RequestResult.Dropped)
                return@execute
            }
            log("link: request sent type=${request.type}")
            scheduleExpiry(l)
        }
    }

    /** Debug only: one raw line on the live connection (a malformed request the encoder can't make). */
    fun sendRawForDebug(line: String) {
        control.execute {
            val l = live
            if (l == null) {
                log("link: raw refused reason=link_off")
            } else {
                l.c.send(line)
                log("link: raw sent bytes=${line.length}")
            }
        }
    }

    /** The connected Claudesk's `claudesk_version` (the debug request guard sends only to the stand-in). */
    @Volatile
    var claudeskVersion: String? = null
        private set

    private fun scheduleExpiry(l: Live) {
        if (expiry != null) return
        val ms = l.requests.nextExpiryInMs() ?: return
        expiry =
            control.schedule({
                expiry = null
                if (live !== l) return@schedule
                for (o in l.requests.expire()) {
                    l.keyHold.onOutcome(o)
                    log("link: request timed out type=${o.pending.request.type}")
                    l.callbacks.remove(o.pending.reqId)?.invoke(RequestResult.TimedOut)
                }
                scheduleExpiry(l)
            }, ms, TimeUnit.MILLISECONDS)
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
        claudeskVersion = if (s is LinkState.Up) live?.c?.hello?.claudeskVersion else null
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

    /** The permission's name (the `Manifest.permission` field is API 37+; minSdk is 31). */
    const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val TICK_MS = 1_000L
    private const val PING_EVERY_MS = 10_000L
    private const val SILENT_MS = 25_000L
    private const val PROBE_MS = 5_000L
}
