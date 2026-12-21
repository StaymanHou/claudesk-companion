package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** WP6 Phase 4 (operator, 2026-12-21): one leg at a time, Wi-Fi first, then ask. */
class LegChoiceTest {
    private val c = LegChoice()

    @Test
    fun `Wi-Fi first when its address is known and allowed, else the tailnet, never both`() {
        assertEquals(Leg.Wifi, c.legFor(wifiUsable = true, hasTailnet = true))
        assertEquals(Leg.Tailnet, c.legFor(wifiUsable = false, hasTailnet = true))
        assertEquals(Leg.Wifi, c.legFor(wifiUsable = true, hasTailnet = false))
        assertNull(c.legFor(wifiUsable = false, hasTailnet = false))
    }

    @Test
    fun `a failed Wi-Fi leg asks when a tailnet leg exists, and only then`() {
        assertTrue(c.askAfterFailure(Leg.Wifi, hasTailnet = true))
        assertFalse(c.askAfterFailure(Leg.Wifi, hasTailnet = false), "nothing to switch to: retry with backoff")
        assertFalse(c.askAfterFailure(Leg.Tailnet, hasTailnet = true), "a failed tailnet leg retries")
    }

    @Test
    fun `Use tailnet holds until the network changes, Retry Wi-Fi goes back to Wi-Fi`() {
        c.useTailnet()
        assertEquals(Leg.Tailnet, c.legFor(wifiUsable = true, hasTailnet = true))
        assertFalse(c.askAfterFailure(Leg.Tailnet, hasTailnet = true))
        c.reset()
        assertEquals(Leg.Wifi, c.legFor(wifiUsable = true, hasTailnet = true), "a new network: Wi-Fi first again")
        c.useTailnet()
        c.retryWifi()
        assertEquals(Leg.Wifi, c.legFor(wifiUsable = true, hasTailnet = true))
    }
}
