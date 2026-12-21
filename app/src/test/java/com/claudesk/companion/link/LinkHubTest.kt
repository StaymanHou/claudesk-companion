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
    private inner class FakeChannel : LinkChannel {
        override val leg = Leg.Tailnet
        override val hello = this@LinkHubTest.hello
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

        @Volatile var openerFn: (LinkPins) -> (Leg, HostPort) -> LinkConnection.Opened = { { _, _ -> ok() } }
        val channels = CopyOnWriteArrayList<FakeChannel>()

        fun ok(): LinkConnection.Opened = LinkConnection.Opened.Ok(FakeChannel().also { channels += it })

        override fun pins() = pinsFn()

        override fun storeHello(hello: Inbound.Hello) = Unit

        override fun wifiGranted() = true

        override fun idleLimitMs() = 60_000L

        override fun ensureKey() = LinkKey.Info(LinkKey.Level.StrongBox, true, null)

        override fun opener(pins: LinkPins) = openerFn(pins)

        override fun watchNetwork(
            onAvailable: () -> Unit,
            onLost: () -> Unit,
        ) = Unit

        val stored = CopyOnWriteArrayList<PairPayload>()

        @Volatile var cleared = 0

        @Volatile var keysDeleted = 0

        @Volatile var pairOpenerFn: (PairPayload) -> PairOpener = { PairOpener { _, _, _, _ -> error("no pairing in this test") } }

        override fun storePins(payload: PairPayload) {
            stored += payload
            pinsFn = { LinkPins(payload.tailnet, payload.lan, payload.fingerprint, null) }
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
        assertTrue(logs.contains("link: control error err=IllegalStateException"), logs.toString())
        assertTrue(logged("link: retry backoff_ms=30"))
    }

    @Test
    fun `a key read that throws while building the TLS client is a control error, not a stall`() {
        val deps = FakeDeps()
        var calls = 0
        deps.openerFn = { if (calls++ == 0) throw ClassCastException("no key") else { _, _ -> deps.ok() } }
        val e = engine(deps)
        e.uiStarted()
        eventually("up after the retry") { e.state.value == LinkState.Up(Leg.Tailnet) }
        assertTrue(logs.contains("link: control error err=ClassCastException"), logs.toString())
    }

    @Test
    fun `a leg thread that throws settles the race as a network failure and retries`() {
        val deps = FakeDeps()
        var calls = 0
        deps.openerFn = { { _, _ -> if (calls++ == 0) throw RuntimeException("bug") else deps.ok() } }
        val e = engine(deps)
        e.uiStarted()
        eventually("up after the retry") { e.state.value == LinkState.Up(Leg.Tailnet) }
        assertTrue(logs.contains("link: leg failed leg=tailnet failure=Network why=leg_error:RuntimeException"), logs.toString())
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
        assertTrue(logged("link: closed leg=tailnet reason=control_error"), logs.toString())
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
        assertTrue(logs.contains("link: send failed type=activate"), logs.toString())
        eventually("drop names the cause") { logged("link: drop leg=tailnet reason=send_failed") }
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
        assertEquals(listOf(Leg.Tailnet), legs.toList())
        assertEquals(fp, deps.stored.single().fingerprint)
        assertEquals(0, normalOpens, "no reconnect: the pairing connection is the link")
        val states = logs.filter { it.startsWith("pair: state=") }
        assertEquals(listOf("pair: state=connecting leg=tailnet", "pair: state=awaiting_confirm", "pair: state=paired"), states)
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
        assertTrue(logged("link: closed leg=tailnet reason=pairing"), logs.toString())
    }

    @Test
    fun `the Wi-Fi leg is tried only when the tailnet leg failed before pair was sent`() {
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
        assertEquals(listOf(Leg.Tailnet, Leg.Wifi), legs.toList())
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
        assertEquals(listOf(Leg.Tailnet), legs.toList(), "the code is spent: no second leg")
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
        e.pairUri(qr.replace("&code=CODE1", ""))
        eventually("missing code refused") { logs.contains("pair: payload refused reason=MissingCode") }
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
        assertTrue(logs.contains("link: unpaired pins=cleared key=deleted"), logs.toString())
    }

    @Test
    fun `unpair with the link down deletes at once`() {
        val deps = FakeDeps()
        deps.openerFn = { { _, _ -> LinkConnection.Opened.Failed(LegRace.Failure.Network, "timeout") } }
        val e = engine(deps)
        e.uiStarted()
        eventually("connecting") { logged("link: retry backoff_ms=") }
        e.unpair()
        eventually("not paired") { e.state.value == LinkState.NotPaired }
        assertEquals(1, deps.keysDeleted)
    }

    private companion object {
        const val EOF = "\u0000eof"
    }
}
