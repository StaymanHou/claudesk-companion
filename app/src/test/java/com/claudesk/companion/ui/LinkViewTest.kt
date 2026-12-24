package com.claudesk.companion.ui

import com.claudesk.companion.link.Leg
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.RefuseReason
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class LinkViewTest {
    private fun text(
        s: LinkState,
        identity: String? = null,
    ) = linkView(s, identity, wifiPermissionNeeded = false).text

    @Test
    fun `up names the leg, never an address`() {
        assertEquals("Link: tailnet", text(LinkState.Up(Leg.Tailnet), "release"))
        assertEquals("Link: Wi-Fi", text(LinkState.Up(Leg.Wifi), "release"))
    }

    @Test
    fun `a dev Claudesk is marked`() {
        assertEquals("Link: tailnet (dev build)", text(LinkState.Up(Leg.Tailnet), "dev"))
        assertEquals("Link: Wi-Fi (dev build)", text(LinkState.Up(Leg.Wifi), "dev"))
    }

    @Test
    fun `off, connecting and not paired`() {
        assertEquals("Claudesk link: off", text(LinkState.Off))
        assertEquals("Claudesk link: connecting…", text(LinkState.Connecting))
        assertEquals("Claudesk link: not paired", text(LinkState.NotPaired))
    }

    @Test
    fun `refusals say what to do`() {
        assertEquals("Link refused: Claudesk speaks another protocol version", text(LinkState.Refused(RefuseReason.Protocol)))
        assertEquals("Link refused: pair again", text(LinkState.Refused(RefuseReason.PairAgain)))
        assertEquals("Link refused: unlock the phone with your PIN", text(LinkState.Refused(RefuseReason.KeyLocked)))
    }

    @Test
    fun `no notice and no action when nothing is missing`() {
        val v = linkView(LinkState.Up(Leg.Tailnet), "dev", wifiPermissionNeeded = false)
        assertEquals(null, v.notice)
        assertEquals(null, v.action)
    }

    @Test
    fun `a missing local-network grant asks with Allow, beside any state`() {
        for (s in listOf(LinkState.Up(Leg.Tailnet), LinkState.Connecting, LinkState.Off, LinkState.Refused(RefuseReason.PairAgain))) {
            val v = linkView(s, null, wifiPermissionNeeded = true)
            assertEquals("Direct Wi-Fi to Claudesk needs local network access", v.notice, "$s")
            assertEquals(StripAction.Allow, v.action, "$s")
        }
    }

    @Test
    fun `not paired never asks for the grant, and offers Pair (WP5)`() {
        val v = linkView(LinkState.NotPaired, null, wifiPermissionNeeded = true)
        assertEquals(null, v.notice)
        assertEquals(StripAction.PairClaudesk, v.action)
        assertEquals("Pair", v.action?.label)
        for (st in listOf(LinkState.Up(Leg.Tailnet), LinkState.Off, LinkState.Connecting)) {
            assertEquals(null, linkView(st, null, wifiPermissionNeeded = false).action, "$st offers nothing")
        }
    }

    @Test
    fun `with the Mac not found on Wi-Fi the line offers a code to scan and Use tailnet`() {
        val v = linkView(LinkState.AskLeg(), "dev", wifiPermissionNeeded = false)
        assertEquals("Can't reach Claudesk on Wi-Fi", v.text)
        assertEquals(StripAction.ScanCode, v.action)
        assertEquals(StripAction.UseTailnet, v.action2)
        assertEquals(null, v.notice)
        assertEquals(null, linkView(LinkState.Up(Leg.Wifi), null, wifiPermissionNeeded = false).action2)
        val wifiOnly = linkView(LinkState.AskLeg(canUseTailnet = false), null, wifiPermissionNeeded = false)
        assertEquals(StripAction.ScanCode, wifiOnly.action)
        assertEquals(null, wifiOnly.action2)
    }

    @Test
    fun `without the grant it asks for that first, and after a failed tailnet it says to check Tailscale`() {
        val blocked = linkView(LinkState.AskLeg(), null, wifiPermissionNeeded = true)
        assertEquals("Direct Wi-Fi to Claudesk needs local network access", blocked.notice)
        assertEquals(StripAction.Allow, blocked.action)
        assertEquals(StripAction.UseTailnet, blocked.action2)
        val v = linkView(LinkState.AskLeg(tailnetFailed = true), null, wifiPermissionNeeded = false)
        assertEquals("Can't reach Claudesk on the tailnet. Is Tailscale on?", v.text)
        assertEquals(StripAction.RetryWifi, v.action)
        assertEquals(null, v.action2)
    }
}
