package com.claudesk.companion.hid

import com.claudesk.companion.hid.HostPolicy.Decision
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class HostPolicyTest {
    private val mac = "AA:BB:CC:DD:EE:01"
    private val other = "AA:BB:CC:DD:EE:02"

    @Test
    fun `with nothing remembered the plugged computer at registration is adopted (the M1 Mac)`() {
        assertEquals(Decision.Adopt, HostPolicy.decide(null, mac, isComputer = true, connected = false))
    }

    @Test
    fun `with nothing remembered a connecting computer is adopted`() {
        assertEquals(Decision.Adopt, HostPolicy.decide(null, mac, isComputer = true))
    }

    @Test
    fun `a non-computer is never adopted, and is disconnected if it connects`() {
        assertEquals(Decision.Reject, HostPolicy.decide(null, other, isComputer = false))
        assertEquals(Decision.Ignore, HostPolicy.decide(null, other, isComputer = false, connected = false))
    }

    @Test
    fun `the remembered Mac is accepted, case-insensitively`() {
        assertEquals(Decision.Accept, HostPolicy.decide(mac, mac.lowercase(), isComputer = true))
    }

    @Test
    fun `any other computer is disconnected once a Mac is remembered`() {
        assertEquals(Decision.Reject, HostPolicy.decide(mac, other, isComputer = true))
    }

    @Test
    fun `another plugged host is ignored, not adopted, once a Mac is remembered`() {
        assertEquals(Decision.Ignore, HostPolicy.decide(mac, other, isComputer = true, connected = false))
    }

    @Test
    fun `in a pairing window a connecting computer is adopted, replacing the remembered Mac`() {
        assertEquals(Decision.Adopt, HostPolicy.decide(mac, other, isComputer = true, pairing = true))
    }

    @Test
    fun `the remembered Mac reconnecting in a pairing window is accepted, so the window stays open for the new one`() {
        assertEquals(Decision.Accept, HostPolicy.decide(mac, mac.lowercase(), isComputer = true, pairing = true))
        assertEquals(Decision.Adopt, HostPolicy.decide(mac, other, isComputer = true, pairing = true))
    }

    @Test
    fun `a pairing window never adopts a non-computer or a merely plugged host`() {
        assertEquals(Decision.Reject, HostPolicy.decide(mac, other, isComputer = false, pairing = true))
        assertEquals(Decision.Ignore, HostPolicy.decide(mac, other, isComputer = true, connected = false, pairing = true))
    }

    @Test
    fun `after Forget (autoAdopt off) the still-bonded Mac is not re-adopted, plugged or connecting`() {
        assertEquals(Decision.Ignore, HostPolicy.decide(null, mac, isComputer = true, connected = false, autoAdopt = false))
        assertEquals(Decision.Reject, HostPolicy.decide(null, mac, isComputer = true, autoAdopt = false))
    }

    @Test
    fun `after Forget a pairing window still adopts`() {
        assertEquals(Decision.Adopt, HostPolicy.decide(null, mac, isComputer = true, pairing = true, autoAdopt = false))
    }
}
