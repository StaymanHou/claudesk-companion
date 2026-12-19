package com.claudesk.companion.link

import com.claudesk.companion.link.LegRace.Event
import com.claudesk.companion.link.LegRace.Failure
import com.claudesk.companion.link.LegRace.Verdict
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LegRaceTest {
    private val both = setOf(Leg.Tailnet, Leg.Wifi)

    @Test
    fun `the first hello wins and the other leg is closed`() {
        val r = LegRace(both)
        assertEquals(Event.Won(Leg.Wifi, setOf(Leg.Tailnet)), r.onHello(Leg.Wifi))
        assertEquals(Leg.Wifi, r.winner)
        assertEquals(Event.Lost(Leg.Tailnet), r.onHello(Leg.Tailnet), "a later hello loses")
    }

    @Test
    fun `a loser that fails after the win is just lost`() {
        val r = LegRace(both)
        r.onHello(Leg.Tailnet)
        assertEquals(Event.Lost(Leg.Wifi), r.onFailed(Leg.Wifi, Failure.Network))
        assertEquals(Event.Waiting, r.onFailed(Leg.Wifi, Failure.Network), "already settled")
    }

    @Test
    fun `one leg failing while the other still runs waits, then the other can win`() {
        val r = LegRace(both)
        assertEquals(Event.Waiting, r.onFailed(Leg.Wifi, Failure.LocalNetworkPermission))
        assertEquals(Event.Won(Leg.Tailnet, emptySet()), r.onHello(Leg.Tailnet))
    }

    @Test
    fun `a single leg`() {
        val r = LegRace(setOf(Leg.Tailnet))
        assertEquals(Event.Won(Leg.Tailnet, emptySet()), r.onHello(Leg.Tailnet))
        val r2 = LegRace(setOf(Leg.Tailnet))
        assertEquals(Event.AllFailed(Verdict.Retry(permissionNeeded = false)), r2.onFailed(Leg.Tailnet, Failure.Network))
    }

    @Test
    fun `all failed - the verdict ranks protocol, then pin, then permission, then network`() {
        fun verdict(
            tailnet: Failure,
            wifi: Failure,
        ): Verdict {
            val r = LegRace(both)
            r.onFailed(Leg.Tailnet, tailnet)
            return (r.onFailed(Leg.Wifi, wifi) as Event.AllFailed).verdict
        }
        assertEquals(Verdict.Refused(RefuseReason.Protocol), verdict(Failure.PinMismatch, Failure.Protocol))
        assertEquals(Verdict.Refused(RefuseReason.PairAgain), verdict(Failure.PinMismatch, Failure.Network))
        assertEquals(Verdict.Refused(RefuseReason.PairAgain), verdict(Failure.Network, Failure.PinMismatch))
        assertEquals(Verdict.Refused(RefuseReason.PairAgain), verdict(Failure.KeyLocked, Failure.PinMismatch))
        assertEquals(Verdict.Refused(RefuseReason.KeyLocked), verdict(Failure.KeyLocked, Failure.Network))
        assertEquals(Verdict.Refused(RefuseReason.KeyLocked), verdict(Failure.LocalNetworkPermission, Failure.KeyLocked))
        assertEquals(Verdict.Retry(permissionNeeded = true), verdict(Failure.Network, Failure.LocalNetworkPermission))
        assertEquals(Verdict.Retry(permissionNeeded = false), verdict(Failure.Network, Failure.Network))
        assertNull(LegRace(both).winner)
    }

    @Test
    fun `a race needs a leg, and a hello on a leg that isn't running is a bug`() {
        assertThrows<IllegalArgumentException> { LegRace(emptySet()) }
        val r = LegRace(setOf(Leg.Tailnet))
        assertThrows<IllegalStateException> { r.onHello(Leg.Wifi) }
    }
}

class BackoffTest {
    @Test
    fun `1, 2, 4, 8, 16, then 30 s`() {
        val b = Backoff()
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L, 30_000L), List(8) { b.next() })
    }

    @Test
    fun `reset starts again at 1 s`() {
        val b = Backoff()
        repeat(4) { b.next() }
        b.reset()
        assertEquals(1_000L, b.next())
    }
}
