package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RequestsTest {
    private var t = 0L
    private val r = Requests(now = { t }, timeoutMs = 10_000)

    private fun result(
        id: String?,
        ok: Boolean = true,
        code: ErrorCode? = null,
    ) = Inbound.Result(id, ok, code?.let { LinkError(it, "") })

    @Test
    fun `ids are r1, r2, … per connection`() {
        assertEquals("r1", r.register(Request.Activate))
        assertEquals("r2", r.register(Request.NewWorkspace))
        assertEquals(2, r.inFlight)
    }

    @Test
    fun `results match by id in any order`() {
        val a = r.register(Request.FocusWorkspace("ws-1"))
        val b = r.register(Request.SendPrompt("ws-1"))
        val second = assertIs<Requests.Outcome.Answered>(r.onResult(result(b)))
        assertEquals(Request.SendPrompt("ws-1"), second.pending.request)
        val first = assertIs<Requests.Outcome.Answered>(r.onResult(result(a, ok = false, code = ErrorCode.UnknownWorkspace)))
        assertEquals(ErrorCode.UnknownWorkspace, first.error?.code)
        assertFalse(first.ok)
        assertEquals(0, r.inFlight)
    }

    @Test
    fun `a result for an unknown, settled or null id is ignored`() {
        val a = r.register(Request.Activate)
        assertNull(r.onResult(result("r99")))
        assertNull(r.onResult(result(null, ok = false, code = ErrorCode.BadRequest)))
        r.onResult(result(a))
        assertNull(r.onResult(result(a)), "already settled")
    }

    @Test
    fun `the head times out first, and the next one's clock starts only then`() {
        r.register(Request.Activate)
        t = 3_000
        r.register(Request.NewWorkspace)
        assertEquals(7_000, r.nextExpiryInMs())
        t = 9_999
        assertTrue(r.expire().isEmpty())
        t = 10_000
        assertEquals(listOf("r1"), r.expire().map { it.pending.reqId })
        // r2 was queued behind r1 at Claudesk: its own time starts now (WP6 Phase 1, Claudesk's serial deadline).
        assertEquals(10_000, r.nextExpiryInMs())
        t = 19_999
        assertTrue(r.expire().isEmpty())
        t = 20_000
        assertEquals(listOf("r2"), r.expire().map { it.pending.reqId })
        assertNull(r.nextExpiryInMs())
    }

    @Test
    fun `requests queued back to back and answered 4 s apart never time out (Claudesk's 7 s deadline is per request)`() {
        val ids = (1..3).map { r.register(Request.Activate) }
        for ((i, id) in ids.withIndex()) {
            t = 4_000L * (i + 1) // 4, 8, 12 s after the sends: the third is past 10 s since its send
            assertTrue(r.expire().isEmpty(), "nothing expires at $t")
            assertIs<Requests.Outcome.Answered>(r.onResult(result(id)))
        }
        assertNull(r.nextExpiryInMs())
    }

    @Test
    fun `an answer out of order leaves the head's clock alone`() {
        val a = r.register(Request.Activate)
        val b = r.register(Request.NewWorkspace)
        t = 6_000
        r.onResult(result(b))
        assertEquals(4_000, r.nextExpiryInMs(), "the head is still r1, on its clock from 0")
        t = 10_000
        assertEquals(listOf(a), r.expire().map { it.pending.reqId })
    }

    @Test
    fun `a request sent to an idle link starts its clock at its send`() {
        r.register(Request.Activate).let { r.onResult(result(it)) }
        t = 50_000
        r.register(Request.Activate)
        assertEquals(10_000, r.nextExpiryInMs())
    }

    @Test
    fun `a result after the timeout is ignored`() {
        val a = r.register(Request.Activate)
        t = 10_000
        r.expire()
        assertNull(r.onResult(result(a)))
    }

    @Test
    fun `a drop settles everything in flight`() {
        r.register(Request.Activate)
        r.register(Request.Unpair)
        assertEquals(listOf("r1", "r2"), r.dropAll().map { it.pending.reqId })
        assertEquals(0, r.inFlight)
    }
}

class KeyHoldTest {
    private val h = KeyHold()
    private var n = 0

    private fun answered(
        req: Request,
        ok: Boolean,
        code: ErrorCode? = null,
    ) = Requests.Outcome.Answered(Requests.Pending("r${++n}", req, 0), ok, code?.let { LinkError(it, "") })

    private fun timedOut(req: Request) = Requests.Outcome.TimedOut(Requests.Pending("r${++n}", req, 0))

    @Test
    fun `a timeout error holds keys for that workspace only`() {
        h.onOutcome(answered(Request.DeliverText("ws-1", "x"), ok = false, code = ErrorCode.Timeout))
        assertTrue(h.isHeld("ws-1"))
        assertFalse(h.isHeld("ws-2"))
    }

    @Test
    fun `no answer at all holds too`() {
        h.onOutcome(timedOut(Request.Keys("ws-2", listOf("up"))))
        assertTrue(h.isHeld("ws-2"))
    }

    @Test
    fun `a successful deliver_text to that workspace releases it, other successes don't`() {
        h.onOutcome(answered(Request.SendPrompt("ws-1"), ok = false, code = ErrorCode.Timeout))
        h.onOutcome(answered(Request.FocusWorkspace("ws-1"), ok = true))
        assertTrue(h.isHeld("ws-1"), "a focus_workspace success doesn't re-sync the order")
        h.onOutcome(answered(Request.DeliverText("ws-2", "x"), ok = true))
        assertTrue(h.isHeld("ws-1"), "another workspace's deliver_text doesn't release it")
        h.onOutcome(answered(Request.DeliverText("ws-1", "x"), ok = true))
        assertFalse(h.isHeld("ws-1"))
    }

    @Test
    fun `a Docs tab that times out holds no key, another command does (M5 WP8 review)`() {
        h.onOutcome(timedOut(Request.RunCommand("ws-1", Command.ShowDocs)))
        assertFalse(h.isHeld("ws-1"))
        h.onOutcome(timedOut(Request.RunCommand("ws-1", Command.Clear)))
        assertTrue(h.isHeld("ws-1"))
    }

    @Test
    fun `a failed deliver_text doesn't release`() {
        h.onOutcome(answered(Request.Keys("ws-1", listOf("up")), ok = false, code = ErrorCode.Timeout))
        h.onOutcome(answered(Request.DeliverText("ws-1", "x"), ok = false, code = ErrorCode.TooLarge))
        assertTrue(h.isHeld("ws-1"))
    }

    @Test
    fun `other errors and workspace-less requests don't hold`() {
        h.onOutcome(answered(Request.Keys("ws-1", listOf("up")), ok = false, code = ErrorCode.SurfaceAbsent))
        h.onOutcome(answered(Request.Activate, ok = false, code = ErrorCode.Timeout))
        h.onOutcome(Requests.Outcome.Dropped(Requests.Pending("r1", Request.Keys("ws-1", listOf("up")), 0)))
        assertEquals(0, h.heldCount)
    }

    @Test
    fun `a workspaces snapshot releases everything (a new connection starts with a new KeyHold)`() {
        h.onOutcome(timedOut(Request.Keys("ws-1", listOf("up"))))
        h.onOutcome(timedOut(Request.Keys("ws-2", listOf("up"))))
        h.onSnapshot()
        assertEquals(0, h.heldCount)
        assertFalse(h.isHeld("ws-1"))
    }
}
