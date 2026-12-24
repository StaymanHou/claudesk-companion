package com.claudesk.companion.link

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * [LinkEngine] on the JVM with fakes (WP5 Phase 1, review MAJOR SURFACE-2026-12-19-QUALITY-LINK-HUB-SWALLOWED-EXCEPTIONS):
 * whatever throws on the control thread, a leg thread or a callback is logged by class and the engine keeps working.
 */
class LinkHubTest {
    private val logs = CopyOnWriteArrayList<String>()
    private val engines = mutableListOf<LinkEngine>()

    @AfterEach
    fun tearDown() = engines.forEach { it.shutdown() }

    private val pins = LinkPins(HostPort.parse("100.64.0.1:40000")!!, null, "ab".repeat(32), null)
    private val hello = Inbound.Hello(1, "0.0.0-test", "dev", null)

    /** A connection fed from a queue; [sendFails]/[sendThrows] model a dead or buggy socket. */
    private inner class FakeChannel(
        override val leg: Leg = Leg.Tailnet,
        lan: String? = null,
    ) : LinkChannel {
        override val hello = this@LinkHubTest.hello.copy(lan = lan)
        override val openMs = 1L
        val sent: MutableList<String> = Collections.synchronizedList(mutableListOf())
        private val inbox = LinkedBlockingQueue<String>()

        @Volatile var sendFails = false

        @Volatile var sendThrows = false

        @Volatile var closed = false

        override fun send(line: String): Boolean {
            if (sendThrows) throw IllegalStateException("send bug")
            if (sendFails || closed) return false
            sent += line
            return true
        }

        fun deliver(line: String) = inbox.put(line)

        override fun readLoop(onLine: (String) -> Unit): String {
            while (!closed) {
                val l = inbox.poll(20, TimeUnit.MILLISECONDS) ?: continue
                if (l == EOF) break
                onLine(l)
            }
            return if (closed) "closed" else "eof"
        }

        override fun close() {
            closed = true
        }
    }

    private inner class FakeDeps : LinkDeps {
        @Volatile var pinsFn: () -> LinkPins? = { pins }

        @Volatile var openerFn: (LinkPins) -> (Leg, HostPort) -> LinkConnection.Opened = { { leg, _ -> ok(leg) } }
        val channels = CopyOnWriteArrayList<FakeChannel>()

        @Volatile var granted = true

        @Volatile var storeThrows = false

        fun ok(leg: Leg = Leg.Tailnet): LinkConnection.Opened = LinkConnection.Opened.Ok(FakeChannel(leg, helloLan).also { channels += it })

        override fun pins() = pinsFn()

        override fun storeHello(hello: Inbound.Hello) = Unit

        override fun wifiGranted() = granted

        @Volatile var networks = setOf(Subnet("192.0.2.5", 24))

        override fun localNetworks() = networks

        @Volatile var lookUpFn: (String) -> List<String> = { emptyList() }

        override fun lookUp(name: String) = lookUpFn(name)

        @Volatile var nameFn: (String) -> String? = { null }

        override fun nameOf(address: String) = nameFn(address)

        val macNames = CopyOnWriteArrayList<String>()

        override fun storeMacName(name: String) {
            macNames += name
        }

        @Volatile var helloLan: String? = null

        override fun idleLimitMs() = 60_000L

        override fun ensureKey() = LinkKey.Info(LinkKey.Level.StrongBox, true, null)

        override fun opener(pins: LinkPins) = openerFn(pins)

        @Volatile var netAvailable: (() -> Unit)? = null

        override fun watchNetwork(
            onAvailable: () -> Unit,
            onLost: () -> Unit,
        ) {
            netAvailable = onAvailable
        }

        val stored = CopyOnWriteArrayList<PairPayload>()

        @Volatile var cleared = 0

        @Volatile var keysDeleted = 0

        @Volatile var pairOpenerFn: (PairPayload) -> PairOpener = { PairOpener { _, _, _, _ -> error("no pairing in this test") } }

        override fun storePins(payload: PairPayload) {
            if (storeThrows) throw IllegalStateException("datastore")
            stored += payload
            pinsFn = { LinkPins(payload.tailnet, payload.lan, payload.fingerprint, null) }
        }

        val addresses = CopyOnWriteArrayList<PairPayload>()

        override fun storeAddresses(payload: PairPayload) {
            addresses += payload
        }

        override fun clearPins() {
            cleared++
            pinsFn = { null }
        }

        override fun deleteKey() {
            keysDeleted++
        }

        override fun phoneLabel() = "Test phone"

        override fun pairOpener(payload: PairPayload) = pairOpenerFn(payload)
    }

    private fun engine(
        deps: LinkDeps,
        tickMs: Long = 1_000L,
        pingEveryMs: Long = 10_000L,
    ) = LinkEngine(deps, log = { logs += it }, backoff = Backoff(listOf(30L)), tickMs = tickMs, pingEveryMs = pingEveryMs)
        .also { engines += it }

    private fun eventually(
        what: String,
        ms: Long = 3_000,
        ok: () -> Boolean,
    ) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (ok()) return
            Thread.sleep(10)
        }
        fail("never: $what; log:\n${logs.joinToString("\n")}")
    }

    private fun logged(prefix: String) = logs.any { it.startsWith(prefix) }

    @Test
    fun `a pins read that throws is logged by class, retried, and the engine connects once it stops throwing`() {
        val deps = FakeDeps()
        var calls = 0
        deps.pinsFn = { if (calls++ == 0) throw IllegalStateException("datastore") else pins }
        val e = engine(deps)
        e.uiStarted()
        eventually("up after the retry") { e.state.value == LinkState.Up(Leg.Tailnet) }
        eventually("the log line") { logs.contains("link: control error err=IllegalStateException") }
        eventually("the log line") { logged("link: retry backoff_ms=30") }
    }

    @Test
    fun `a key read that throws while building the TLS client is a control error, not a stall`() {
        val deps = FakeDeps()
        var calls = 0
        deps.openerFn = { if (calls++ == 0) throw ClassCastException("no key") else { _, _ -> deps.ok() } }
        val e = engine(deps)
        e.uiStarted()
        eventually("up after the retry") { e.state.value == LinkState.Up(Leg.Tailnet) }
        eventually("the log line") { logs.contains("link: control error err=ClassCastException") }
    }

    @Test
    fun `a leg thread that throws settles the race as a network failure and retries`() {
        val deps = FakeDeps()
        var calls = 0
        deps.openerFn = { { _, _ -> if (calls++ == 0) throw RuntimeException("bug") else deps.ok() } }
        val e = engine(deps)
        e.uiStarted()
        eventually("up after the retry") { e.state.value == LinkState.Up(Leg.Tailnet) }
        eventually("the log line") { logs.contains("link: leg failed leg=tailnet failure=Network why=leg_error:RuntimeException") }
    }

    @Test
    fun `a remote_session push reaches its listener, and its ID never the log`() {
        val deps = FakeDeps()
        val e = engine(deps)
        val got = CopyOnWriteArrayList<Inbound.RemoteSession>()
        e.onRemoteSession = { got += it }
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        val c = deps.channels.single()
        c.deliver("""{"type":"remote_session","req_id":"r1","workspace_id":"ws-1","state":"on","session_id":"cse_Secret1"}""")
        eventually("pushed") { got.toList() == listOf(Inbound.RemoteSession.On("r1", "ws-1", "cse_Secret1")) }
        assertTrue(logs.contains("link: remote_session state=on"))
        assertTrue(logs.none { "Secret1" in it })
    }

    @Test
    fun `a remote_session listener that throws is logged and skipped, and the link and its request in flight carry on`() {
        val deps = FakeDeps()
        val e = engine(deps)
        e.onRemoteSession = { throw IllegalStateException("ui bug") }
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        val c = deps.channels.single()
        var answer: LinkHub.RequestResult? = null
        e.request(Request.Activate) { answer = it }
        eventually("sent") { c.sent.size == 1 }
        c.deliver("""{"type":"remote_session","req_id":"r1","workspace_id":"ws-1","state":"on","session_id":"cse_Secret1"}""")
        eventually("listener error logged") { logs.contains("link: listener error err=IllegalStateException") }
        c.deliver("""{"type":"result","req_id":"r1","ok":true}""")
        eventually("answered") { answer == LinkHub.RequestResult.Ok }
        assertEquals(LinkState.Up(Leg.Tailnet), e.state.value)
        assertEquals(1, deps.channels.size)
    }

    @Test
    fun `a request's req_id is named before it goes out, and never when it doesn't`() {
        val deps = FakeDeps()
        val e = engine(deps)
        val named = CopyOnWriteArrayList<String>()
        var refused: LinkHub.RequestResult? = null
        e.request(Request.Activate, { named += it }) { refused = it }
        eventually("refused") { refused == LinkHub.RequestResult.LinkOff }
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        val c = deps.channels.single()
        e.request(Request.Activate, { named += "$it sent=${c.sent.size}" })
        e.request(Request.Activate, { throw IllegalStateException("ui bug") })
        eventually("both sent") { c.sent.size == 2 }
        assertEquals(listOf("r1 sent=0"), named.toList())
        assertTrue(logs.contains("link: callback error err=IllegalStateException"))
    }

    @Test
    fun `a request callback that throws is logged and skipped, the link stays up and the next request still works`() {
        val deps = FakeDeps()
        val e = engine(deps)
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        val c = deps.channels.single()
        e.request(Request.Activate) { throw IllegalArgumentException("ui bug") }
        eventually("sent") { c.sent.size == 1 }
        c.deliver("""{"type":"result","req_id":"r1","ok":true}""")
        eventually("callback error logged") { logs.contains("link: callback error err=IllegalArgumentException") }
        var second: LinkHub.RequestResult? = null
        e.request(Request.Activate) { second = it }
        eventually("second sent") { c.sent.size == 2 }
        c.deliver("""{"type":"result","req_id":"r2","ok":true}""")
        eventually("second answered") { second == LinkHub.RequestResult.Ok }
        assertEquals(LinkState.Up(Leg.Tailnet), e.state.value)
    }

    @Test
    fun `a heartbeat tick that throws is recovered and later ticks still run on the next connection`() {
        val deps = FakeDeps()
        val e = engine(deps, tickMs = 20, pingEveryMs = 20)
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        deps.channels.single().sendThrows = true
        eventually("control error from the tick") { logs.contains("link: control error err=IllegalStateException") }
        eventually("a second connection") { deps.channels.size == 2 && e.state.value == LinkState.Up(Leg.Tailnet) }
        val next = deps.channels[1]
        eventually("the new connection is pinged by the heartbeat") { next.sent.any { it.contains("\"ping\"") } }
        eventually("the log line") { logged("link: closed leg=tailnet reason=control_error") }
    }

    @Test
    fun `a failed send closes the connection and every request in flight settles as dropped`() {
        val deps = FakeDeps()
        val e = engine(deps)
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        val c = deps.channels.single()
        val results = CopyOnWriteArrayList<LinkHub.RequestResult>()
        e.request(Request.Activate) { results += it }
        eventually("first sent") { c.sent.size == 1 }
        c.sendFails = true
        e.request(Request.Activate) { results += it }
        eventually("both settled") { results.size == 2 }
        assertEquals(listOf<LinkHub.RequestResult>(LinkHub.RequestResult.Dropped, LinkHub.RequestResult.Dropped), results.toList())
        eventually("the log line") { logs.contains("link: send failed type=activate") }
        eventually("drop names the cause") { logged("link: drop leg=tailnet reason=send_failed") }
    }

    @Test
    fun `a request made while the link drops hears link off before the listener hears the drop`() {
        val deps = FakeDeps()
        val e = engine(deps)
        val events = CopyOnWriteArrayList<String>()
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        e.onState = { events += "state $it" }
        // Dictated text waiting behind a key: the key's drop asks for the text at once.
        e.request(Request.Activate) { first ->
            events += "first $first"
            e.request(Request.Activate) { events += "second $it" }
        }
        eventually("sent") {
            deps.channels
                .single()
                .sent.size == 1
        }
        deps.channels.single().deliver(EOF)
        eventually("the drop is heard") { events.any { it.startsWith("state") } }
        assertEquals(
            listOf("first ${LinkHub.RequestResult.Dropped}", "second ${LinkHub.RequestResult.LinkOff}", "state ${LinkState.Off}"),
            events.take(3),
        )
    }

    @Test
    fun `no pins reads not paired and never opens a leg`() {
        val deps = FakeDeps()
        deps.pinsFn = { null }
        var opened = false
        deps.openerFn = {
            opened = true;
            { _, _ -> deps.ok() }
        }
        val e = engine(deps)
        e.uiStarted()
        e.sync()
        assertEquals(LinkState.NotPaired, e.state.value)
        assertTrue(!opened)
    }

    // ---------------------------------------------------------------- pairing (WP5 Phase 2)

    private val fp = "cd".repeat(32)
    private val qr = "claudesk-companion://pair?v=1&ts=100.64.0.9:41000&lan=192.0.2.2:41000&fp=$fp&code=CODE1"

    private fun answered(
        ok: Boolean,
        code: ErrorCode? = null,
    ) = PairingFlow.Attempt.Answered(ok, code)

    @Test
    fun `a pairing that Claudesk confirms stores the pins and the same connection becomes the link`() {
        val deps = FakeDeps()
        deps.pinsFn = { null }
        var normalOpens = 0
        deps.openerFn = {
            normalOpens++;
            { _, _ -> deps.ok() }
        }
        val pairConn = FakeChannel()
        val legs = CopyOnWriteArrayList<Leg>()
        deps.pairOpenerFn =
            {
                PairOpener { leg, _, _, onSent ->
                    legs += leg
                    onSent()
                    LinkConnection.PairOutcome(answered(true), pairConn, "ok")
                }
            }
        val e = engine(deps)
        e.uiStarted()
        eventually("not paired") { e.state.value == LinkState.NotPaired }
        e.pairUri(qr)
        eventually("up on the pairing connection") { e.state.value == LinkState.Up(Leg.Tailnet) }
        assertEquals(PairingState.Ended.Paired, e.pairing.value)
        assertEquals(listOf(Leg.Wifi), legs.toList())
        assertEquals(fp, deps.stored.single().fingerprint)
        assertEquals(0, normalOpens, "no reconnect: the pairing connection is the link")
        val states = logs.filter { it.startsWith("pair: state=") }
        assertEquals(listOf("pair: state=connecting leg=wifi", "pair: state=awaiting_confirm", "pair: state=paired"), states)
        assertTrue(logs.none { "CODE1" in it || fp in it || "100.64.0.9" in it || "Test phone" in it }, logs.toString())
    }

    @Test
    fun `a declined pairing keeps the old pins and the link comes back with them`() {
        val deps = FakeDeps()
        deps.pairOpenerFn =
            {
                PairOpener {
                    _,
                    _,
                    _,
                    onSent,
                    ->
                    onSent()
                    LinkConnection.PairOutcome(answered(false, ErrorCode.PairingDeclined), null, "declined")
                }
            }
        val e = engine(deps)
        e.uiStarted()
        eventually("up on the old pins") { e.state.value == LinkState.Up(Leg.Tailnet) }
        e.pairUri(qr)
        eventually("declined") { e.pairing.value == PairingState.Ended.Failed(PairFailure.Declined) }
        eventually("up again on the old pins") { e.state.value == LinkState.Up(Leg.Tailnet) && deps.channels.size == 2 }
        assertTrue(deps.stored.isEmpty())
        eventually("the log line") { logged("link: closed leg=tailnet reason=pairing") }
    }

    @Test
    fun `the tailnet leg is tried only when the Wi-Fi leg failed before pair was sent`() {
        val deps = FakeDeps()
        deps.pinsFn = { null }
        val legs = CopyOnWriteArrayList<Leg>()
        deps.pairOpenerFn =
            {
                PairOpener {
                    leg,
                    _,
                    _,
                    _,
                    ->
                    legs += leg
                    LinkConnection.PairOutcome(PairingFlow.Attempt.NetworkBeforePair, null, "timeout")
                }
            }
        val e = engine(deps)
        e.uiStarted()
        e.pairUri(qr)
        eventually("unreachable") { e.pairing.value == PairingState.Ended.Failed(PairFailure.Unreachable) }
        assertEquals(listOf(Leg.Wifi, Leg.Tailnet), legs.toList())
        assertEquals(LinkState.NotPaired, e.state.value)

        legs.clear()
        deps.pairOpenerFn =
            {
                PairOpener {
                    leg,
                    _,
                    _,
                    onSent,
                    ->
                    legs += leg
                    onSent()
                    LinkConnection.PairOutcome(PairingFlow.Attempt.ClosedAfterPair, null, "eof_after_pair")
                }
            }
        e.pairUri(qr)
        eventually("code refused") { e.pairing.value == PairingState.Ended.Failed(PairFailure.CodeRefused) }
        assertEquals(listOf(Leg.Wifi), legs.toList(), "the code is spent: no second leg")
    }

    @Test
    fun `a payload that isn't a pairing code ends as invalid with nothing opened`() {
        val deps = FakeDeps()
        var opened = false
        deps.pairOpenerFn = {
            opened = true
            PairOpener { _, _, _, _ -> error("unreachable") }
        }
        val e = engine(deps)
        e.pairUri("https://example.com/not-a-pairing-code")
        eventually("invalid") { e.pairing.value == PairingState.Ended.Failed(PairFailure.Invalid) }
        assertTrue(!opened)
    }

    @Test
    fun `a cancel while Claudesk is asking closes the socket and a late yes is never adopted`() {
        val deps = FakeDeps()
        deps.pinsFn = { null }
        val release = java.util.concurrent.CountDownLatch(1)
        val late = FakeChannel()
        val sock = java.net.Socket()
        deps.pairOpenerFn = {
            PairOpener { _, _, onSocket, onSent ->
                onSocket(sock)
                onSent()
                release.await(3, TimeUnit.SECONDS)
                LinkConnection.PairOutcome(answered(true), late, "ok")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        e.pairUri(qr)
        eventually("awaiting confirm") { e.pairing.value == PairingState.AwaitingConfirm }
        e.cancelPairing()
        eventually("cancelled") { e.pairing.value == PairingState.Ended.Cancelled }
        assertTrue(sock.isClosed, "the pairing socket is closed at once")
        release.countDown()
        eventually("the late connection is closed") { late.closed }
        e.sync()
        assertEquals(LinkState.NotPaired, e.state.value)
        assertTrue(deps.stored.isEmpty())
    }

    @Test
    fun `unpair with the link up sends unpair, then deletes the pins and the key`() {
        val deps = FakeDeps()
        val e = engine(deps)
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        val c = deps.channels.single()
        e.unpair()
        eventually("unpair sent") { c.sent.any { it.contains("\"type\":\"unpair\"") } }
        c.deliver("""{"type":"result","req_id":"r1","ok":true}""")
        eventually("not paired") { e.state.value == LinkState.NotPaired }
        assertEquals(1, deps.cleared)
        assertEquals(1, deps.keysDeleted)
        eventually("the log line") { logs.contains("link: unpaired pins=cleared key=deleted") }
    }

    @Test
    fun `unpair with the link down deletes at once`() {
        val deps = FakeDeps()
        deps.openerFn = { { _, _ -> LinkConnection.Opened.Failed(LegFailure.Network, "timeout") } }
        val e = engine(deps)
        e.uiStarted()
        eventually("connecting") { logged("link: retry backoff_ms=") }
        e.unpair()
        eventually("not paired") { e.state.value == LinkState.NotPaired }
        assertEquals(1, deps.keysDeleted)
    }

    // ---------------------------------------------------------------- WP6 Phase 1: WP5's review + Claudesk's 2026-12-21 note

    @Test
    fun `a cancel during the Wi-Fi attempt never moves on to the tailnet leg or sends pair (review MAJOR)`() {
        val deps = FakeDeps()
        deps.pinsFn = { null }
        val release = java.util.concurrent.CountDownLatch(1)
        val legs = CopyOnWriteArrayList<Leg>()
        var sent = false
        deps.pairOpenerFn = {
            PairOpener { leg, _, _, onSent ->
                legs += leg
                if (leg == Leg.Wifi) {
                    release.await(3, TimeUnit.SECONDS)
                    LinkConnection.PairOutcome(PairingFlow.Attempt.NetworkBeforePair, null, "timeout")
                } else {
                    sent = true
                    onSent()
                    LinkConnection.PairOutcome(answered(true), FakeChannel(Leg.Tailnet), "ok")
                }
            }
        }
        val e = engine(deps)
        e.uiStarted()
        e.pairUri(qr) // has lan=, and the grant is there
        eventually("connecting on the Wi-Fi leg") { e.pairing.value == PairingState.Connecting(Leg.Wifi) }
        e.cancelPairing()
        eventually("cancelled") { e.pairing.value == PairingState.Ended.Cancelled }
        release.countDown()
        Thread.sleep(200)
        e.sync()
        assertEquals(listOf(Leg.Wifi), legs.toList(), "no tailnet attempt after the cancel")
        assertTrue(!sent, "no pair sent: the code isn't spent")
        assertEquals(PairingState.Ended.Cancelled, e.pairing.value)
        assertTrue(deps.stored.isEmpty())
        assertTrue(logs.none { it == "pair: state=connecting leg=tailnet" }, logs.toString())
    }

    @Test
    fun `a pairing opener that throws ends the pairing as failed and the link connects again (review MAJOR)`() {
        val deps = FakeDeps()
        deps.pairOpenerFn = { throw IllegalStateException("keystore") }
        val e = engine(deps)
        e.uiStarted()
        eventually("up on the old pins") { e.state.value == LinkState.Up(Leg.Tailnet) }
        e.pairUri(qr)
        eventually("failed") { e.pairing.value == PairingState.Ended.Failed(PairFailure.Other) }
        eventually("up again") { e.state.value == LinkState.Up(Leg.Tailnet) && deps.channels.size == 2 }
        eventually("the log line") { logs.contains("link: control error err=IllegalStateException") }
        e.cancelPairing() // nothing running: a no-op, never a stall
        e.sync()
        assertEquals(PairingState.Ended.Failed(PairFailure.Other), e.pairing.value)
    }

    @Test
    fun `a pins write that throws closes the confirmed connection and ends as failed (review MAJOR)`() {
        val deps = FakeDeps()
        deps.pinsFn = { null }
        deps.storeThrows = true
        val conn = FakeChannel()
        deps.pairOpenerFn = {
            PairOpener { _, _, _, onSent ->
                onSent()
                LinkConnection.PairOutcome(answered(true), conn, "ok")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        e.pairUri(qr)
        eventually("failed") { e.pairing.value == PairingState.Ended.Failed(PairFailure.Other) }
        eventually("the pairing connection is closed") { conn.closed }
        eventually("not paired again") { e.state.value == LinkState.NotPaired }
        assertEquals(false, e.paired.value)
    }

    @Test
    fun `paired comes from the pins, never from the link state (review MAJOR)`() {
        val deps = FakeDeps()
        deps.pinsFn = { null }
        val release = java.util.concurrent.CountDownLatch(1)
        val pairConn = FakeChannel()
        deps.pairOpenerFn = {
            PairOpener { _, _, _, onSent ->
                onSent()
                release.await(3, TimeUnit.SECONDS)
                LinkConnection.PairOutcome(answered(true), pairConn, "ok")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        eventually("not paired") { e.state.value == LinkState.NotPaired }
        e.pairUri(qr)
        eventually("awaiting confirm") { e.pairing.value == PairingState.AwaitingConfirm }
        assertEquals(LinkState.Connecting, e.state.value)
        assertEquals(false, e.paired.value, "connecting, but nothing is paired yet")
        release.countDown()
        eventually("paired") { e.paired.value && e.state.value == LinkState.Up(Leg.Tailnet) }
        e.unpair()
        eventually("unpair sent") { pairConn.sent.any { it.contains("\"type\":\"unpair\"") } }
        pairConn.deliver("""{"type":"result","req_id":"r1","ok":true}""")
        eventually("unpaired") { !e.paired.value && e.state.value == LinkState.NotPaired }
    }

    @Test
    fun `a failed pairing doesn't undo a hold (review MINOR)`() {
        val deps = FakeDeps()
        deps.pairOpenerFn = {
            PairOpener { _, _, _, onSent ->
                onSent()
                LinkConnection.PairOutcome(answered(false, ErrorCode.PairingDeclined), null, "declined")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        e.stop("link_off", hold = true)
        eventually("off") { e.state.value == LinkState.Off }
        e.pairUri(qr)
        eventually("declined") { e.pairing.value == PairingState.Ended.Failed(PairFailure.Declined) }
        e.sync()
        assertEquals(LinkState.Off, e.state.value)
        assertEquals(1, deps.channels.size, "held: no reconnect")
    }

    @Test
    fun `an ended pairing clears when the panel closes, and when the link is refused`() {
        val deps = FakeDeps()
        deps.pairOpenerFn = {
            PairOpener { _, _, _, onSent ->
                onSent()
                LinkConnection.PairOutcome(answered(false, ErrorCode.PairingDeclined), null, "declined")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        e.pairUri(qr)
        eventually("declined") { e.pairing.value == PairingState.Ended.Failed(PairFailure.Declined) }
        e.clearPairingEnd()
        eventually("idle") { e.pairing.value == PairingState.Idle }
        eventually("the log line") { logs.contains("pair: state=idle") }

        e.pairUri(qr)
        eventually("declined again") { e.pairing.value == PairingState.Ended.Failed(PairFailure.Declined) }
        deps.openerFn = { { _, _ -> LinkConnection.Opened.Failed(LegFailure.PinMismatch, "client_rejected") } }
        e.restart()
        eventually("refused, and the old end is gone") {
            e.state.value is LinkState.Refused && e.pairing.value == PairingState.Idle
        }
    }

    @Test
    fun `a Wi-Fi-only code pairs on the Wi-Fi leg, or asks for the grant with nothing opened`() {
        val deps = FakeDeps()
        deps.pinsFn = { null }
        val legs = CopyOnWriteArrayList<Leg>()
        val wifiOnly = "claudesk-companion://pair?v=1&lan=192.0.2.2:41000&fp=$fp&code=CODE1"
        deps.pairOpenerFn = {
            PairOpener { leg, _, _, onSent ->
                legs += leg
                onSent()
                LinkConnection.PairOutcome(answered(true), FakeChannel(Leg.Wifi), "ok")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        deps.granted = false
        e.pairUri(wifiOnly)
        eventually("needs the grant") { e.pairing.value == PairingState.Ended.Failed(PairFailure.LocalNetwork) }
        assertTrue(legs.isEmpty(), "nothing opened: the code isn't spent")

        deps.granted = true
        e.localNetworkGranted()
        eventually("the panel moves on") { e.pairing.value == PairingState.Ended.NowAllowed }
        e.pairUri(wifiOnly)
        eventually("up on Wi-Fi") { e.state.value == LinkState.Up(Leg.Wifi) }
        assertEquals(listOf(Leg.Wifi), legs.toList())
        // A later grant (the strip's Allow) leaves another end alone.
        e.localNetworkGranted()
        eventually("up again") { e.state.value == LinkState.Up(Leg.Wifi) }
        assertEquals(PairingState.Ended.Paired, e.pairing.value)
        assertEquals(null, deps.stored.single().tailnet)
    }

    @Test
    fun `Wi-Fi-only pins race the Wi-Fi leg alone, and without the grant the link is off with Allow`() {
        val deps = FakeDeps()
        deps.pinsFn = { LinkPins(null, HostPort.parse("192.0.2.2:41000"), fp, null) }
        val tried = CopyOnWriteArrayList<Leg>()
        deps.openerFn = {
            { leg, _ ->
                tried += leg
                deps.ok(leg)
            }
        }
        deps.granted = false
        val e = engine(deps)
        e.uiStarted()
        eventually("no leg") { logs.contains("link: no leg reason=permission") }
        e.sync()
        assertEquals(LinkState.Off, e.state.value)
        assertTrue(e.wifiPermissionNeeded.value)
        assertTrue(tried.isEmpty())

        deps.granted = true
        e.restart()
        eventually("up on Wi-Fi") { e.state.value == LinkState.Up(Leg.Wifi) }
        assertEquals(listOf(Leg.Wifi), tried.toList())
        eventually("the log line") { logs.contains("link: connecting leg=wifi") }
    }

    // ---------------------------------------------------------------- one attempt at a time on Wi-Fi, the tailnet only when chosen (WP9)

    private val bothPins = LinkPins(HostPort.parse("100.64.0.1:40000")!!, HostPort.parse("192.0.2.2:40000"), "ab".repeat(32), null)

    @Test
    fun `with both addresses only the Wi-Fi leg is opened, never two at once`() {
        val deps = FakeDeps()
        deps.pinsFn = { bothPins }
        val tried = CopyOnWriteArrayList<Leg>()
        deps.openerFn = {
            { leg, _ ->
                tried += leg
                deps.ok(leg)
            }
        }
        val e = engine(deps)
        e.uiStarted()
        eventually("up on Wi-Fi") { e.state.value == LinkState.Up(Leg.Wifi) }
        assertEquals(listOf(Leg.Wifi), tried.toList())
        eventually("the log line") { logs.contains("link: connecting leg=wifi") }
    }

    /** Both addresses; Wi-Fi fails while [wifiFails] says so. Returns the engine, its deps and the legs tried. */
    private fun failingWifi(
        failure: LegFailure = LegFailure.Network,
        wifiFails: () -> Boolean = { true },
    ): Triple<LinkEngine, FakeDeps, CopyOnWriteArrayList<Leg>> {
        val deps = FakeDeps()
        deps.pinsFn = { bothPins }
        val tried = CopyOnWriteArrayList<Leg>()
        deps.openerFn = {
            { leg, _ ->
                tried += leg
                if (leg == Leg.Wifi && wifiFails()) LinkConnection.Opened.Failed(failure, "test") else deps.ok(leg)
            }
        }
        return Triple(engine(deps), deps, tried)
    }

    @Test
    fun `Wi-Fi out of reach offers the tailnet and never takes it, and Wi-Fi coming back connects without a tap`() {
        val fails =
            java.util.concurrent.atomic
                .AtomicBoolean(true)
        val (e, _, tried) = failingWifi { fails.get() }
        e.uiStarted()
        eventually("quiet retries") { tried.size >= 4 }
        assertEquals(LinkState.AskLeg(), e.state.value, "the question stays up while Wi-Fi is retried")
        assertTrue(tried.none { it == Leg.Tailnet })
        assertEquals(1, logs.count { it == "link: state=ask_leg" }, "no flicker")
        fails.set(false)
        eventually("up on Wi-Fi") { e.state.value == LinkState.Up(Leg.Wifi) }
    }

    @Test
    fun `Use tailnet connects there, holds over a drop and a reported change, and ends with the phone's networks`() {
        val (e, deps, tried) = failingWifi()
        e.uiStarted()
        eventually("asks") { e.state.value == LinkState.AskLeg() }
        e.useTailnet()
        eventually("up on the tailnet") { e.state.value == LinkState.Up(Leg.Tailnet) }
        val before = tried.size
        deps.netAvailable?.invoke() // the registration's first call (not a change)
        deps.netAvailable?.invoke() // e.g. Tailscale came up: the phone's own networks are the same
        deps.channels.last().deliver(EOF)
        eventually("back up") { deps.channels.size == 2 && e.state.value == LinkState.Up(Leg.Tailnet) }
        assertEquals(listOf(Leg.Tailnet), tried.drop(before))
        deps.networks = setOf(Subnet("198.51.100.5", 24))
        deps.channels.last().deliver(EOF)
        eventually("Wi-Fi again elsewhere") { tried.last() == Leg.Wifi }
    }

    @Test
    fun `a chosen tailnet that doesn't answer says so and connects once it does`() {
        val deps = FakeDeps()
        deps.pinsFn = { bothPins }
        val tailscale =
            java.util.concurrent.atomic
                .AtomicBoolean(false)
        deps.openerFn = {
            { leg, _ ->
                if (leg == Leg.Tailnet && tailscale.get()) deps.ok(leg) else LinkConnection.Opened.Failed(LegFailure.Network, "test")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        eventually("asks") { e.state.value == LinkState.AskLeg() }
        e.useTailnet()
        eventually("names the tailnet") { e.state.value == LinkState.AskLeg(tailnetFailed = true) }
        tailscale.set(true)
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
    }

    @Test
    fun `the Mac is found by its name wherever it is now, before the last code's address`() {
        val deps = FakeDeps()
        deps.pinsFn = { bothPins.copy(macName = "test-mac.local") }
        deps.lookUpFn = { name -> if (name == "test-mac.local") listOf("192.0.2.200") else emptyList() }
        val tried = CopyOnWriteArrayList<HostPort>()
        deps.openerFn = {
            { leg, to ->
                tried += to
                if (to.host == "192.0.2.200") deps.ok(leg) else LinkConnection.Opened.Failed(LegFailure.Network, "test")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        eventually("up on Wi-Fi") { e.state.value == LinkState.Up(Leg.Wifi) }
        assertEquals(listOf(HostPort("192.0.2.200", 40000)), tried.toList())
        assertTrue(logs.none { "ask_leg" in it || "retry" in it })
        assertTrue(logs.none { "test-mac" in it || "192.0.2" in it }, "no name or address in the log")
    }

    @Test
    fun `the Mac's name is learned from an address on the phone's network only`() {
        for ((lan, want) in listOf("192.0.2.2:40000" to 1, "198.51.100.2:40000" to 0)) {
            val deps = FakeDeps()
            deps.helloLan = lan
            deps.nameFn = { "test-mac.local" }
            val e = engine(deps)
            e.uiStarted()
            eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
            if (want == 1) eventually("learned") { deps.macNames.size == 1 } else e.sync()
            assertEquals(want, deps.macNames.size)
        }
        assertTrue(logs.none { "test-mac" in it })
    }

    @Test
    fun `after a drop the network is asked again, so a Mac that moved is found at once (review MAJOR)`() {
        val deps = FakeDeps()
        deps.pinsFn = { bothPins.copy(macName = "test-mac.local") }
        val now =
            java.util.concurrent.atomic
                .AtomicReference("192.0.2.200")
        deps.lookUpFn = { listOf(now.get()) }
        val tried = CopyOnWriteArrayList<String>()
        deps.openerFn = {
            { leg, to ->
                tried += to.host
                if (to.host == now.get()) deps.ok(leg) else LinkConnection.Opened.Failed(LegFailure.Network, "test")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Wifi) }
        now.set("192.0.2.201") // same network, new address
        deps.channels.last().deliver(EOF)
        eventually("up again") { deps.channels.size == 2 && e.state.value == LinkState.Up(Leg.Wifi) }
        assertEquals(listOf("192.0.2.200", "192.0.2.201"), tried.toList(), "never the old address again")
    }

    @Test
    fun `a name that arrives after the connection is gone is dropped (review MINOR)`() {
        val deps = FakeDeps()
        deps.helloLan = "192.0.2.2:40000"
        val release = java.util.concurrent.CountDownLatch(1)
        deps.nameFn = {
            release.await(3, TimeUnit.SECONDS)
            "old-mac.local"
        }
        val e = engine(deps)
        e.uiStarted()
        eventually("up") { e.state.value == LinkState.Up(Leg.Tailnet) }
        e.stop("test", hold = true)
        e.sync()
        release.countDown()
        Thread.sleep(100)
        e.sync()
        assertTrue(deps.macNames.isEmpty())
    }

    @Test
    fun `a look-up that throws ends the round like an empty one`() {
        val (e, deps, _) = failingWifi()
        deps.pinsFn = { bothPins.copy(macName = "test-mac.local") }
        deps.lookUpFn = { throw java.io.IOException("socket") }
        e.uiStarted()
        eventually("asks") { e.state.value == LinkState.AskLeg() }
        eventually("logged by class") { "link: look-up error err=IOException" in logs }
    }

    @Test
    fun `another machine at the found address isn't 'pair again' when the code's address gets in`() {
        val deps = FakeDeps()
        deps.pinsFn = { bothPins.copy(macName = "test-mac.local") }
        deps.lookUpFn = { listOf("192.0.2.200") }
        deps.openerFn = {
            { leg, to ->
                if (to == bothPins.lan) deps.ok(leg) else LinkConnection.Opened.Failed(LegFailure.PinMismatch, "test")
            }
        }
        val e = engine(deps)
        e.uiStarted()
        eventually("up on Wi-Fi") { e.state.value == LinkState.Up(Leg.Wifi) }
        assertTrue(logs.none { "refused" in it })
    }

    private val addressCode = qr.replace("&code=CODE1", "")

    @Test
    fun `an address code from the paired Claudesk updates the addresses and connects, with nothing exchanged`() {
        val reachable =
            java.util.concurrent.atomic
                .AtomicBoolean(false)
        val (e, deps, _) = failingWifi { !reachable.get() }
        deps.pinsFn = { bothPins.copy(fingerprint = fp) }
        e.uiStarted()
        eventually("asks") { e.state.value == LinkState.AskLeg() }
        reachable.set(true)
        e.pairUri(addressCode)
        eventually("stored") { deps.addresses.singleOrNull()?.lan == HostPort("192.0.2.2", 41000) }
        eventually("up") { e.state.value == LinkState.Up(Leg.Wifi) }
        assertEquals(PairingState.Ended.AddressUpdated, e.pairing.value)
        val after = logs.dropWhile { it != "pair: state=address_updated" }
        assertTrue("link: state=connecting" in after, "the old question is gone at once: $after")
        assertTrue(deps.stored.isEmpty(), "the pairing is untouched")
        assertTrue(logs.none { "192.0.2" in it || fp in it })
    }

    @Test
    fun `an address code from another Claudesk, or with no pairing, changes nothing`() {
        for (pinned in listOf(bothPins.copy(fingerprint = "ef".repeat(32)), null)) {
            val deps = FakeDeps()
            deps.pinsFn = { pinned }
            val e = engine(deps)
            e.uiStarted()
            e.pairUri(addressCode)
            eventually("refused") { e.pairing.value == PairingState.Ended.Failed(PairFailure.OtherClaudesk) }
            assertTrue(deps.addresses.isEmpty() && deps.stored.isEmpty())
        }
    }

    @Test
    fun `a wrong certificate and nothing better is 'pair again'`() {
        val (e, _, tried) = failingWifi(LegFailure.PinMismatch)
        e.uiStarted()
        eventually("refused") { e.state.value == LinkState.Refused(RefuseReason.PairAgain) }
        assertEquals(listOf(Leg.Wifi), tried.toList())
    }

    @Test
    fun `without the grant it asks, and Wi-Fi-only pins retry`() {
        val (e, deps, tried) = failingWifi()
        deps.granted = false
        e.uiStarted()
        eventually("asks") { e.state.value == LinkState.AskLeg() }
        assertTrue(e.wifiPermissionNeeded.value)
        assertTrue(tried.isEmpty())

        val deps2 = FakeDeps()
        deps2.pinsFn = { LinkPins(null, HostPort.parse("192.0.2.2:40000"), "ab".repeat(32), null) }
        deps2.openerFn = { { _, _ -> LinkConnection.Opened.Failed(LegFailure.Network, "timeout") } }
        val e2 = engine(deps2)
        e2.uiStarted()
        eventually("retries with backoff") { logs.count { it.startsWith("link: retry backoff_ms=") } >= 3 }
        eventually("asks for a code, no tailnet to offer") { e2.state.value == LinkState.AskLeg(canUseTailnet = false) }
    }

    @Test
    fun `while the UI is away nothing is tried, and its return tries Wi-Fi at once`() {
        val (e, _, tried) = failingWifi()
        e.uiStarted()
        eventually("asks") { e.state.value == LinkState.AskLeg() }
        e.uiStopped()
        eventually("settles") {
            e.sync()
            e.state.value == LinkState.Off
        }
        val before = tried.size
        Thread.sleep(150) // the backoff here is 30 ms
        assertEquals(before, tried.size)
        e.uiStarted()
        eventually("Wi-Fi at once") { tried.size > before }
        assertEquals(Leg.Wifi, tried.last())
    }

    @Test
    fun `new pins from a pairing go back to Wi-Fi after a Use tailnet (review MINOR)`() {
        val (e, deps, tried) = failingWifi()
        e.uiStarted()
        eventually("asks") { e.state.value == LinkState.AskLeg() }
        e.useTailnet()
        eventually("up on the tailnet") { e.state.value == LinkState.Up(Leg.Tailnet) }
        val fresh = FakeChannel(Leg.Tailnet)
        deps.pairOpenerFn = {
            PairOpener { _, _, _, onSent ->
                onSent()
                LinkConnection.PairOutcome(answered(true), fresh, "ok")
            }
        }
        e.pairUri(qr)
        eventually("the pairing's connection is the link") { deps.stored.size == 1 && e.state.value == LinkState.Up(Leg.Tailnet) }
        deps.pinsFn = { bothPins } // the test's QR has no lan=
        val before = tried.size
        fresh.deliver(EOF)
        eventually("the next attempt") { tried.size > before }
        assertEquals(Leg.Wifi, tried[before])
    }

    private companion object {
        const val EOF = "\u0000eof"
    }
}
