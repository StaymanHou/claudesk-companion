package com.claudesk.companion.link

import com.claudesk.companion.link.PairingFlow.Attempt
import com.claudesk.companion.link.PairingFlow.Step
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PairingFlowTest {
    private val ts = HostPort.parse("100.64.0.9:41000")!!
    private val lan = HostPort.parse("192.0.2.2:41000")!!
    private val fp = "ab".repeat(32)

    private fun flow(
        withLan: Boolean = true,
        granted: Boolean = true,
    ) = PairingFlow(PairPayload(ts, if (withLan) lan else null, fp, "CODE"), granted)

    private fun failed(f: PairFailure) = Step.Done(PairingState.Ended.Failed(f))

    @Test
    fun `a Wi-Fi-only code goes straight to the Wi-Fi leg, or ends asking for the grant with nothing sent`() {
        assertEquals(Step.Connect(Leg.Wifi, lan), PairingFlow(PairPayload(null, lan, fp, "CODE"), true).start())
        assertEquals(failed(PairFailure.LocalNetwork), PairingFlow(PairPayload(null, lan, fp, "CODE"), false).start())
        val f = PairingFlow(PairPayload(null, lan, fp, "CODE"), true)
        f.start()
        assertEquals(failed(PairFailure.Unreachable), f.onAttempt(Attempt.NetworkBeforePair))
        assertTrue("Allow" in PairingFlow.message(PairFailure.LocalNetwork))
    }

    @Test
    fun `the Wi-Fi leg goes first (Tailscale is off day to day)`() {
        assertEquals(Step.Connect(Leg.Wifi, lan), flow().start())
    }

    @Test
    fun `a network failure before pair moves to the tailnet leg, then gives up as unreachable`() {
        val f = flow()
        f.start()
        assertEquals(Step.Connect(Leg.Tailnet, ts), f.onAttempt(Attempt.NetworkBeforePair))
        assertEquals(failed(PairFailure.Unreachable), f.onAttempt(Attempt.NetworkBeforePair))
    }

    @Test
    fun `without a lan address or the grant only the tailnet leg is tried, and a missing grant is named`() {
        for ((f, end) in listOf(
            flow(withLan = false) to PairFailure.Unreachable,
            flow(granted = false) to PairFailure.LocalNetwork,
        )) {
            assertEquals(Step.Connect(Leg.Tailnet, ts), f.start())
            assertEquals(failed(end), f.onAttempt(Attempt.NetworkBeforePair))
        }
    }

    @Test
    fun `after pair was sent the code is spent, so no other leg is tried`() {
        for ((a, want) in listOf(
            Attempt.ClosedAfterPair to PairFailure.CodeRefused,
            Attempt.DroppedAfterPair to PairFailure.Dropped,
            Attempt.NoResult to PairFailure.TimedOut,
        )) {
            val f = flow()
            f.start()
            assertEquals(failed(want), f.onAttempt(a))
        }
    }

    @Test
    fun `refusals end at once on any leg`() {
        for ((a, want) in listOf(
            Attempt.KeyMismatch to PairFailure.KeyMismatch,
            Attempt.KeyLocked to PairFailure.KeyLocked,
            Attempt.Refused to PairFailure.NotPairing,
        )) {
            val f = flow()
            f.start()
            assertEquals(failed(want), f.onAttempt(a))
        }
    }

    @Test
    fun `Claudesk's answer decides`() {
        fun end(a: Attempt): Step {
            val f = flow()
            f.start()
            return f.onAttempt(a)
        }
        assertEquals(Step.Done(PairingState.Ended.Paired), end(Attempt.Answered(true, null)))
        assertEquals(failed(PairFailure.Declined), end(Attempt.Answered(false, ErrorCode.PairingDeclined)))
        assertEquals(failed(PairFailure.NotPairing), end(Attempt.Answered(false, ErrorCode.NotInPairingMode)))
        assertEquals(failed(PairFailure.Other), end(Attempt.Answered(false, ErrorCode.Internal)))
    }

    @Test
    fun `every failure has its words, with no address, code or fingerprint`() {
        for (f in PairFailure.entries) {
            val m = PairingFlow.message(f)
            assertTrue(m.isNotBlank() && (m.endsWith(".") || m.endsWith("?")), "$f: $m")
            assertTrue("100.64" !in m && "CODE" !in m && fp !in m, m)
        }
        assertTrue("New code" in PairingFlow.message(PairFailure.CodeRefused))
        assertTrue("⌘⇧M" in PairingFlow.message(PairFailure.NotPairing))
    }

    @Test
    fun `the phone label is the stock model name, trimmed, with a fallback`() {
        assertEquals("Pixel 8a", PairingFlow.phoneLabel(" Pixel 8a "))
        assertEquals("Android phone", PairingFlow.phoneLabel(""))
        assertEquals("Android phone", PairingFlow.phoneLabel(null))
        assertEquals(64, PairingFlow.phoneLabel("x".repeat(100)).length)
    }

    @Test
    fun `every pairing state has a log name`() {
        val names =
            listOf(
                PairingState.Idle,
                PairingState.Connecting(Leg.Tailnet),
                PairingState.AwaitingConfirm,
                PairingState.Ended.Paired,
                PairingState.Ended.Cancelled,
            ).map { it.wire } + PairFailure.entries.map { PairingState.Ended.Failed(it).wire }
        assertEquals(names.size, names.toSet().size, names.toString())
    }
}
