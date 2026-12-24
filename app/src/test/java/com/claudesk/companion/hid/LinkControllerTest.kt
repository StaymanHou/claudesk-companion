package com.claudesk.companion.hid

import com.claudesk.companion.hid.LinkController.Action
import com.claudesk.companion.hid.LinkController.Phase
import com.claudesk.companion.hid.LinkController.Refusal
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinkControllerTest {
    private var t = 1_000L
    private var timeout = 3_000L
    private val link = LinkController(timeoutMs = { timeout }, retryAtMs = 1_500L, settleMs = 300L, now = { t })

    private val a = HidItem.Key(Usage.letter('a'))
    private val hello = DebugSequences.HELLO

    private fun ready() {
        link.requestConnect(true)
        link.onConnected()
        t += 300
        link.onTick()
    }

    @Test
    fun `input when ready is sent at once`() {
        ready()
        assertEquals(listOf(Action.Send(a)), link.onInput(a, hasPairedMac = true))
    }

    @Test
    fun `input while down is refused, not queued, and starts a connect`() {
        assertEquals(
            listOf(Action.Refused(2, Refusal.NotReady), Action.Connect, Action.Schedule(1_500), Action.Schedule(3_000)),
            link.onInput(a, hasPairedMac = true),
        )
        assertEquals(Phase.Connecting, link.phase)
    }

    @Test
    fun `nothing refused while connecting is sent later (the half-typed hello)`() {
        hello.forEach { link.onInput(it, true) }
        link.onConnected()
        t += 300
        val out = link.onTick()
        assertTrue(out.none { it is Action.Send }, "no flush of earlier input: $out")
    }

    @Test
    fun `input while settling is refused - the Mac drops reports right after connecting`() {
        link.requestConnect(true)
        link.onConnected()
        t += 100
        assertEquals(listOf(Action.Refused(2, Refusal.NotReady)), link.onInput(a, true))
    }

    @Test
    fun `ready comes settleMs after connected, with one connect-log line`() {
        link.requestConnect(true)
        t += 900
        assertEquals(listOf(Action.Schedule(300)), link.onConnected())
        t += 299
        assertEquals(emptyList(), link.onTick())
        t += 1
        assertEquals(listOf(Action.Log("HID connect requested → ready in 1200 ms"), Action.Ready), link.onTick())
        assertEquals(Phase.Ready, link.phase)
    }

    @Test
    fun `a Mac-initiated connection settles too and logs that it was the Mac`() {
        link.onConnected()
        t += 300
        assertEquals(listOf(Action.Log("HID link ready (Mac-initiated)"), Action.Ready), link.onTick())
    }

    @Test
    fun `a second connected callback while settling or ready changes nothing`() {
        link.onConnected()
        assertEquals(emptyList(), link.onConnected())
        t += 300
        link.onTick()
        assertEquals(emptyList(), link.onConnected())
    }

    @Test
    fun `raising the timeout setting mid-connect doesn't leave the attempt stuck`() {
        link.requestConnect(true)
        timeout = 60_000L
        t += 3_000
        assertEquals(listOf(Action.Log("HID connect failed after 3000 ms"), Action.Failed), link.onTick())
        assertEquals(Phase.Down, link.phase)
    }

    @Test
    fun `the retry fires once at the retry time`() {
        link.requestConnect(true)
        t += 1_499
        assertEquals(emptyList(), link.onTick())
        t += 1
        assertEquals(listOf(Action.Connect), link.onTick())
        t += 100
        assertEquals(emptyList(), link.onTick())
    }

    @Test
    fun `no connection by the timeout fails once and goes back down`() {
        link.requestConnect(true)
        t += 3_000
        assertEquals(listOf(Action.Log("HID connect failed after 3000 ms"), Action.Failed), link.onTick())
        assertEquals(Phase.Down, link.phase)
        assertEquals(emptyList(), link.onTick())
    }

    @Test
    fun `requestConnect does nothing when not down or with no paired Mac`() {
        assertEquals(emptyList(), link.requestConnect(hasPairedMac = false))
        link.requestConnect(true)
        assertEquals(emptyList(), link.requestConnect(true))
        link.onConnected()
        assertEquals(emptyList(), link.requestConnect(true))
    }

    @Test
    fun `with no paired Mac input is refused and no connect is requested`() {
        assertEquals(listOf(Action.Refused(3, Refusal.NoPairedMac)), link.onInput(DebugSequences.CMD_ENTER, hasPairedMac = false))
        assertEquals(Phase.Down, link.phase)
    }

    @Test
    fun `a disconnect drops back to down, and the next input refuses and reconnects`() {
        ready()
        link.onDisconnected()
        assertEquals(Action.Connect, link.onInput(a, true)[1])
    }

    @Test
    fun `a failed send means down, and later input is refused rather than resent`() {
        ready()
        link.onDisconnected()
        assertEquals(Phase.Down, link.phase)
        assertEquals(Action.Refused(2, Refusal.NotReady), link.onInput(a, true).first())
    }

    @Test
    fun `the timeout is read when a connect starts`() {
        timeout = 5_000
        assertEquals(listOf(Action.Connect, Action.Schedule(1_500), Action.Schedule(5_000)), link.requestConnect(true))
    }

    @Test
    fun `stale ticks from an earlier connect don't make a later one ready early`() {
        link.requestConnect(true)
        link.onConnected()
        link.onDisconnected()
        link.requestConnect(true)
        t += 100
        link.onConnected()
        t += 250 // a tick scheduled by the first settle fires now
        assertEquals(emptyList(), link.onTick())
    }

    @Test
    fun `defaults are the operator's - a 5 s connect timeout and a 300 ms settle before keys`() {
        assertEquals(5_000L, LinkController.DEFAULT_TIMEOUT_MS)
        assertEquals(300L, LinkController.DEFAULT_SETTLE_MS)
        assertEquals(1_500L, LinkController.DEFAULT_RETRY_AT_MS)
    }
}
