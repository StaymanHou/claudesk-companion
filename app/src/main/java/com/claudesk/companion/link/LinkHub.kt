package com.claudesk.companion.link

import android.content.Context
import android.util.Log
import com.claudesk.companion.AppInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors

/**
 * The one Claudesk link (arch → Phone side; like `HidHub`, a process-wide handle). Phase 3 of M5 WP4 builds one
 * connection on the tailnet leg, started when the UI comes to the front and pins exist; Phase 4 adds the Wi-Fi leg
 * and the race, reconnect with backoff, the shared idle stop, network callbacks and the phone's own ping.
 *
 * Threads: one control thread runs every state change in order (start, stop, a connection ending), and each
 * connection has its own reader thread. **Logs carry the leg, outcome classes and counts only** (M5 rule): never an
 * address, a fingerprint, a workspace name or delivered text.
 */
object LinkHub {
    private val _state = MutableStateFlow<LinkState>(LinkState.Off)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    /** Where the hub's log lines go (tag `Companion`); tests swap it. */
    internal var log: (String) -> Unit = { Log.i(AppInfo.LOG_TAG, it) }

    private val control =
        Executors.newSingleThreadExecutor { r -> Thread(r, "link-control").apply { isDaemon = true } }

    /** The live connection; read and written on the control thread only. */
    private var conn: LinkConnection? = null

    /** Stopped on purpose (debug `linkOff`): the UI's return doesn't reconnect until [restart]. Control thread only. */
    private var held = false

    /** The UI came to the front: connect if paired and not already up. */
    fun uiStarted(context: Context) {
        val app = context.applicationContext
        control.execute { if (!held) connectIfIdle(app) }
    }

    /** New pins (the debug seed; WP5's pairing): drop the current connection and connect with them. */
    fun restart(context: Context) {
        val app = context.applicationContext
        control.execute {
            held = false
            closeCurrent("restart")
            connectIfIdle(app)
        }
    }

    /**
     * Stop the link (the debug `linkOff`; Phase 4's idle stop). Pins stay. With [hold], the UI's return doesn't
     * reconnect it (an `am start` carrying `linkOff` brings the activity forward, and its onStart would otherwise
     * reconnect at once); [restart] (a new seed) clears the hold.
     */
    fun stop(
        reason: String,
        hold: Boolean = false,
    ) {
        control.execute {
            if (hold) held = true
            closeCurrent(reason)
            if (_state.value !is LinkState.NotPaired) setState(LinkState.Off)
        }
    }

    private fun connectIfIdle(app: Context) {
        if (conn != null) return
        val pins = runBlocking { LinkStore(app).pins() }
        if (pins == null) {
            setState(LinkState.NotPaired)
            return
        }
        setState(LinkState.Connecting)
        val key =
            try {
                LinkKey.ensure()
            } catch (e: Exception) {
                log("link: key unavailable err=${e.javaClass.simpleName}")
                setState(LinkState.Off)
                return
            }
        key.generatedMs?.let { log("link: key level=${key.level.wire} gen_ms=$it unlocked_required=${key.unlockedDeviceRequired}") }
        val tls = PinnedTls.context(LinkKey.ALIAS, LinkKey.privateKey(), arrayOf(LinkKey.certificate()), pins.fingerprint)
        log("link: connecting legs=${Leg.Tailnet.wire}")
        when (val r = LinkConnection.open(Leg.Tailnet, pins.tailnet, tls, keyUsable = LinkKey::canSign)) {
            is LinkConnection.Opened.Ok -> onUp(app, r.connection)
            is LinkConnection.Opened.Failed -> {
                log("link: leg failed leg=${Leg.Tailnet.wire} failure=${r.failure.name} why=${r.why}")
                setState(
                    when (r.failure) {
                        LegRace.Failure.Protocol -> LinkState.Refused(RefuseReason.Protocol)
                        LegRace.Failure.PinMismatch -> LinkState.Refused(RefuseReason.PairAgain)
                        LegRace.Failure.KeyLocked -> LinkState.Refused(RefuseReason.KeyLocked)
                        else -> LinkState.Off
                    },
                )
            }
        }
    }

    private fun onUp(
        app: Context,
        c: LinkConnection,
    ) {
        conn = c
        setState(LinkState.Up(c.leg), " ms=${c.openMs}")
        val h = c.hello
        log("link: hello protocol=${h.protocol} identity=${h.identity} lan=${if (h.lan != null) "yes" else "no"}")
        runBlocking { LinkStore(app).onHello(h) }
        Thread({
            var lines = 0
            val why =
                c.readLoop { line ->
                    lines++
                    onLine(c, line)
                }
            control.execute {
                if (conn === c) {
                    conn = null
                    log("link: drop leg=${c.leg.wire} reason=$why lines=$lines")
                    setState(LinkState.Off)
                }
            }
        }, "link-reader").apply { isDaemon = true }.start()
    }

    private fun onLine(
        c: LinkConnection,
        line: String,
    ) {
        when (val m = LinkProtocol.decode(line)) {
            Inbound.Ping -> c.send(LinkProtocol.PONG_LINE)
            Inbound.Pong -> Unit
            is Inbound.Workspaces -> log("link: workspaces n=${m.items.size}")
            is Inbound.Focus -> log("link: focus panel=${m.panel.wire} active=${m.claudeskActive} ws=${m.workspaceId != null}")
            is Inbound.Status -> log("link: status state=${m.displayState.wire}")
            is Inbound.Result -> log("link: result ok=${m.ok}${m.error?.let { " code=${it.code.wire}" } ?: ""}")
            is Inbound.Hello -> log("link: hello again ignored")
            is Inbound.Unknown -> log("link: unknown message ignored")
            Inbound.Malformed -> log("link: malformed line ignored bytes=${line.length}")
        }
    }

    private fun closeCurrent(reason: String) {
        val c = conn ?: return
        conn = null
        c.close()
        log("link: closed leg=${c.leg.wire} reason=$reason")
    }

    private fun setState(
        s: LinkState,
        extra: String = "",
    ) {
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
}
