package com.claudesk.companion.companion

import com.claudesk.companion.link.ErrorCode
import com.claudesk.companion.link.Inbound
import com.claudesk.companion.link.LinkError
import com.claudesk.companion.link.LinkHub
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** M6 WP2: the RC key's wait, from the tap to the Claude app. */
class SessionHandoffTest {
    private val ok = LinkHub.RequestResult.Ok
    private val refused = LinkHub.RequestResult.Error(LinkError(ErrorCode.WaitingForAnswer, "Answer it."))

    private val opened = mutableListOf<String>()
    private val failed = mutableListOf<String>()
    private val logged = mutableListOf<String>()
    private var front = true
    private var appThere = true
    private var openerThrows = false
    private var now = 0L

    private inner class Alarm(
        val at: Long,
        val task: () -> Unit,
    )

    private val alarms = mutableListOf<Alarm>()

    private fun advance(ms: Long) {
        now += ms
        alarms.filter { it.at <= now }.forEach {
            alarms.remove(it)
            it.task()
        }
    }

    private val handoff =
        SessionHandoff(
            object : SessionOpener {
                override fun inFront() = front

                override fun open(sessionId: String): Boolean {
                    opened += sessionId
                    if (openerThrows) throw IllegalStateException("cse_A1")
                    return appThere
                }
            },
            { ms, task ->
                val a = Alarm(now + ms, task)
                alarms += a
                val cancel: () -> Unit = { alarms.remove(a) }
                cancel
            },
            fail = { failed += it },
            log = { logged += it },
            nowMs = { now },
        )

    private fun on(
        ws: String = "ws-1",
        id: String = "cse_A1",
    ) = Inbound.RemoteSession.On(ws, id)

    private fun accepted() = handoff.ask("ws-1")!!.also { handoff.onResult(it, ok) }

    private fun assertIdle() {
        assertTrue(!handoff.waiting.value)
        assertTrue(alarms.isEmpty(), "no timer left behind")
        assertNotNull(handoff.ask("ws-9"), "the key works again")
    }

    @Test
    fun `the push opens the session, once, and the log has the time but not the ID`() {
        accepted()
        assertTrue(handoff.waiting.value)
        now += 3_000
        handoff.onPush(on())
        handoff.onPush(on())
        assertEquals(listOf("cse_A1"), opened)
        assertTrue(failed.isEmpty())
        assertEquals(listOf("companion rc outcome=opening ms=3000", "companion rc push ignored"), logged)
        assertIdle()
    }

    @Test
    fun `a push that beats the ok still opens, and the late ok starts no timer`() {
        val t = handoff.ask("ws-1")!!
        handoff.onPush(on())
        handoff.onResult(t, ok)
        assertEquals(listOf("cse_A1"), opened)
        assertIdle()
    }

    @Test
    fun `a push nobody asked for, or for another workspace, is ignored`() {
        handoff.onPush(on())
        accepted()
        handoff.onPush(on(ws = "ws-2"))
        handoff.onPush(Inbound.RemoteSession.Failed("ws-2", "x"))
        assertTrue(opened.isEmpty() && failed.isEmpty())
        assertTrue(handoff.waiting.value)
    }

    @Test
    fun `one request at a time`() {
        accepted()
        assertNull(handoff.ask("ws-1"))
        assertNull(handoff.ask("ws-2"))
    }

    @Test
    fun `a refusal ends it without a second message`() {
        handoff.onResult(handoff.ask("ws-1")!!, refused)
        assertTrue(failed.isEmpty(), "the request's own end has already said so")
        assertIdle()
    }

    @Test
    fun `failed shows Claudesk's words, or the phone's`() {
        accepted()
        handoff.onPush(Inbound.RemoteSession.Failed("ws-1", "It didn't connect."))
        accepted()
        handoff.onPush(Inbound.RemoteSession.Failed("ws-1", " "))
        assertEquals(listOf("It didn't connect.", SessionHandoff.FAILED), failed)
        assertIdle()
    }

    @Test
    fun `an ID that isn't one never reaches the opener`() {
        for (id in listOf("", "cse_a/../b", "https://x")) {
            accepted()
            handoff.onPush(on(id = id))
        }
        assertTrue(opened.isEmpty())
        assertEquals(List(3) { SessionHandoff.BAD_ID }, failed)
        assertIdle()
    }

    @Test
    fun `25 s from the ok, not from the tap, and a later push is ignored`() {
        val t = handoff.ask("ws-1")!!
        advance(10_000)
        handoff.onResult(t, ok)
        advance(24_999)
        assertTrue(handoff.waiting.value)
        advance(1)
        assertEquals(listOf(SessionHandoff.TIMED_OUT), failed)
        handoff.onPush(on())
        assertTrue(opened.isEmpty())
        assertIdle()
    }

    @Test
    fun `an answer to an earlier tap doesn't touch a later one`() {
        val first = accepted()
        handoff.onPush(on())
        handoff.ask("ws-1")
        handoff.onResult(first, refused)
        handoff.notSent(first)
        handoff.onResult(first, ok)
        assertTrue(handoff.waiting.value)
        assertTrue(alarms.isEmpty(), "an old ok starts no limit for the new tap")
    }

    @Test
    fun `a link drop ends an accepted wait with a message, an unanswered one silently`() {
        accepted()
        handoff.onLinkDown()
        assertEquals(listOf(SessionHandoff.LINK_DOWN), failed)
        handoff.ask("ws-1")
        handoff.onLinkDown()
        assertEquals(1, failed.size)
        handoff.onLinkDown()
        assertIdle()
    }

    @Test
    fun `with Companion not in front nothing opens, then or later`() {
        accepted()
        front = false
        handoff.onPush(on())
        front = true
        handoff.onPush(on())
        assertTrue(opened.isEmpty() && failed.isEmpty())
        assertTrue("companion rc outcome=not_in_front ms=0" in logged)
        assertIdle()
    }

    @Test
    fun `an opener that throws ends the wait with a message, and the log has no ID`() {
        openerThrows = true
        accepted()
        handoff.onPush(on())
        assertEquals(listOf(SessionHandoff.OPEN_FAILED), failed)
        assertTrue(logged.contains("companion rc open error err=IllegalStateException"))
        assertTrue(logged.none { "cse_" in it })
        assertIdle()
    }

    @Test
    fun `without the Claude app it says so`() {
        accepted()
        appThere = false
        handoff.onPush(on())
        assertEquals(listOf(SessionHandoff.NO_APP), failed)
        assertIdle()
    }
}
