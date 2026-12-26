package com.claudesk.companion.ui

import com.claudesk.companion.link.Leg
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.PairFailure
import com.claudesk.companion.link.PairingFlow
import com.claudesk.companion.link.PairingState
import com.claudesk.companion.link.QrScan
import com.claudesk.companion.link.RefuseReason
import com.claudesk.companion.link.ScanState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClaudeskPanelModelTest {
    private fun view(
        link: LinkState = LinkState.Up(Leg.Tailnet),
        pairing: PairingState = PairingState.Idle,
        identity: String? = "prod",
        scan: ScanState = ScanState.Idle,
        paired: Boolean = link != LinkState.NotPaired,
    ) = claudeskPanelView(paired, link, pairing, identity, scan)

    @Test
    fun `a first pairing never reads paired before the Mac confirms (WP5 review MAJOR)`() {
        // startPairing sets the link to Connecting with no pins stored: the status comes from the pins, not the link.
        for (p in listOf(PairingState.Connecting(Leg.Tailnet), PairingState.AwaitingConfirm)) {
            val v = view(link = LinkState.Connecting, pairing = p, identity = null, paired = false)
            assertEquals("Not paired with Claudesk", v.status, "$p")
            assertEquals(listOf(PanelAction.Cancel), v.actions)
        }
        // And a recovery's Off before any pins: still not paired.
        assertEquals("Not paired with Claudesk", view(link = LinkState.Off, identity = null, paired = false).status)
    }

    @Test
    fun `a Wi-Fi-only code without the grant offers Allow first, then Pair`() {
        val end = PairingState.Ended.Failed(PairFailure.LocalNetwork)
        val v = view(link = LinkState.NotPaired, pairing = end, identity = null)
        assertEquals(listOf(PanelAction.AllowLocalNetwork, PanelAction.Pair), v.actions)
        assertEquals(PairingFlow.message(PairFailure.LocalNetwork), v.step)
        assertEquals(listOf(PanelAction.AllowLocalNetwork, PanelAction.PairAgain, PanelAction.Unpair), view(pairing = end).actions)
    }

    @Test
    fun `once access is allowed the panel says so and offers the scan, not Allow again`() {
        val v = view(link = LinkState.NotPaired, pairing = PairingState.Ended.NowAllowed, identity = null)
        assertEquals("Allowed. Scan the code again.", v.step)
        assertEquals(listOf(PanelAction.Pair), v.actions)
        assertEquals(listOf(PanelAction.PairAgain, PanelAction.Unpair), view(pairing = PairingState.Ended.NowAllowed).actions)
    }

    @Test
    fun `not paired offers Pair and says how to start on the Mac`() {
        val v = view(link = LinkState.NotPaired, identity = null)
        assertEquals("Not paired with Claudesk", v.status)
        assertEquals(listOf(PanelAction.Pair), v.actions)
        assertTrue("⌘⇧M" in (v.hint ?: ""), v.hint)
        assertNull(v.step)
    }

    @Test
    fun `paired offers Pair again and Unpair, with the dev build named`() {
        assertEquals("Paired with Claudesk", view().status)
        assertEquals("Paired with Claudesk (dev build)", view(identity = "dev").status)
        assertEquals(listOf(PanelAction.PairAgain, PanelAction.Unpair), view().actions)
        assertNull(view().hint)
        // Paired but the link is down: still paired (the pins are kept).
        assertEquals("Paired with Claudesk", view(link = LinkState.Off, identity = null).status)
    }

    @Test
    fun `a refused pin says pair again, with Pair again first`() {
        val v = view(link = LinkState.Refused(RefuseReason.PairAgain), identity = null)
        assertEquals("Claudesk no longer accepts this phone: pair again", v.status)
        assertEquals(PanelAction.PairAgain, v.actions.first())
    }

    @Test
    fun `while pairing only Cancel is offered, with the step in words`() {
        for ((p, step) in listOf(
            PairingState.Connecting(Leg.Tailnet) to "Connecting to Claudesk…",
            PairingState.AwaitingConfirm to "Click Pair on the Mac to finish.",
        )) {
            val v = view(link = LinkState.Connecting, pairing = p)
            assertEquals(listOf(PanelAction.Cancel), v.actions, "$p")
            assertEquals(step, v.step)
            assertNull(v.hint, "no hint while busy")
        }
    }

    @Test
    fun `an end shows its message and the actions come back`() {
        val v = view(link = LinkState.NotPaired, pairing = PairingState.Ended.Failed(PairFailure.CodeRefused), identity = null)
        assertEquals(PairingFlow.message(PairFailure.CodeRefused), v.step)
        assertEquals(listOf(PanelAction.Pair), v.actions)
        assertEquals("Paired.", view(pairing = PairingState.Ended.Paired).step)
        assertEquals("Pairing cancelled.", view(link = LinkState.NotPaired, pairing = PairingState.Ended.Cancelled).step)
    }

    @Test
    fun `the scanner's own state wins over the pairing's step`() {
        assertEquals(QrScan.PREPARING, view(link = LinkState.NotPaired, scan = ScanState.Preparing).step)
        assertEquals(QrScan.FAILED, view(link = LinkState.NotPaired, scan = ScanState.Failed("x")).step)
    }

    @Test
    fun `no address, fingerprint or code in any panel string`() {
        val all =
            listOf(
                PANEL_HINT,
                PANEL_NOT_PAIRED,
                PANEL_PAIRED,
                PANEL_PAIR_AGAIN,
                UNPAIR_TITLE,
                UNPAIR_BODY,
                PAIR_AGAIN_TITLE,
                PAIR_AGAIN_BODY,
            ) +
                PairFailure.entries.map(PairingFlow::message)
        for (s in all) assertTrue(!Regex("""\d+\.\d+\.\d+\.\d+|[0-9a-f]{16}""").containsMatchIn(s), s)
    }

    @Test
    fun `while Claudesk can't be reached the panel offers a code to scan and Use tailnet first (M8 WP2)`() {
        val rest = listOf(PanelAction.PairAgain, PanelAction.Unpair)
        assertEquals(listOf(PanelAction.ScanCode, PanelAction.UseTailnet) + rest, view(link = LinkState.AskLeg()).actions)
        assertEquals(listOf(PanelAction.ScanCode) + rest, view(link = LinkState.AskLeg(canUseTailnet = false)).actions)
        val failed = view(link = LinkState.AskLeg(tailnetFailed = true))
        assertEquals(rest, failed.actions, "the strip's Retry Wi-Fi is the way back")
        assertEquals(PANEL_TAILNET_HINT, failed.hint)
        // A pairing that is running, or a missing grant, still comes first.
        assertEquals(listOf(PanelAction.Cancel), view(link = LinkState.AskLeg(), pairing = PairingState.AwaitingConfirm).actions)
        val needsGrant = PairingState.Ended.Failed(PairFailure.LocalNetwork)
        assertEquals(PanelAction.AllowLocalNetwork, view(link = LinkState.AskLeg(), pairing = needsGrant).actions.first())
    }

    @Test
    fun `a paired phone is sent to the address code, not to Unpair (WP10)`() {
        // Claudesk shows no QR while a phone is paired until Show address code is clicked.
        val hint = view(link = LinkState.AskLeg(tailnetFailed = false, canUseTailnet = true)).hint
        assertEquals(PANEL_SCAN_HINT, hint)
        assertTrue("Show address code" in PANEL_SCAN_HINT && "Unpair" !in PANEL_SCAN_HINT, PANEL_SCAN_HINT)
        assertTrue(PAIR_AGAIN_BODY.indexOf("Show address code") in 0..<PAIR_AGAIN_BODY.indexOf("Unpair"), PAIR_AGAIN_BODY)
    }
}
