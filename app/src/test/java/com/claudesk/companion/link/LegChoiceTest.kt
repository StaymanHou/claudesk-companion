package com.claudesk.companion.link

import com.claudesk.companion.link.LegChoice.Step
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Operator, 2026-12-24: ask the network where the Mac is every time, remember no addresses, fall back to the QR code; and
 * the tailnet is never used unasked.
 */
class LegChoiceTest {
    private val c = LegChoice()

    private val tailnet = HostPort("100.64.0.1", 47824)
    private val now = HostPort("192.0.2.99", 47824)
    private val cable = HostPort("192.0.2.98", 47824)
    private val scanned = HostPort("192.0.2.10", 47824)
    private val onWifi = setOf(Subnet("192.0.2.5", 24))
    private val cellular = emptySet<Subnet>()

    private fun known(
        qrLan: HostPort? = scanned,
        tailnet: HostPort? = this.tailnet,
        named: Boolean = true,
        wifiAllowed: Boolean = true,
    ) = LegChoice.Known(qrLan, tailnet, named, wifiAllowed)

    private fun wifi(to: HostPort) = Step.Connect(Leg.Wifi, to)

    private val viaTailnet = Step.Connect(Leg.Tailnet, tailnet)

    /** Everything one round tries when nothing connects; a look-up finds [finds]. */
    private fun round(
        k: LegChoice.Known,
        on: Set<Subnet>,
        finds: List<HostPort> = emptyList(),
    ): List<Step> {
        val seen = mutableListOf<Step>()
        while (true) {
            val s = c.next(k, on) ?: return seen
            seen += s
            if (s is Step.Connect) c.failed(s) else c.found(finds)
            check(seen.size < 20) { "a round that never ends" }
        }
    }

    @Test
    fun `every round asks the network first, then tries what it answers`() {
        repeat(2) {
            assertEquals(Step.LookUp, c.next(known(), onWifi))
            c.found(listOf(now))
            assertEquals(wifi(now), c.next(known(), onWifi))
            c.startRound()
        }
    }

    @Test
    fun `the code's address comes after the look-up, each address once`() {
        assertEquals(listOf(Step.LookUp, wifi(now), wifi(cable), wifi(scanned)), round(known(), onWifi, listOf(now, cable)))
        c.startRound()
        assertEquals(listOf(Step.LookUp, wifi(scanned)), round(known(), onWifi, listOf(scanned)))
        c.startRound()
        assertEquals(listOf(Step.LookUp, wifi(scanned)), round(known(), onWifi), "the look-up is blocked here")
    }

    @Test
    fun `just paired, with no name yet, the code's address is the way in`() {
        assertEquals(listOf<Step>(wifi(scanned)), round(known(named = false), onWifi))
    }

    @Test
    fun `nothing leads to the tailnet by itself`() {
        for (on in listOf(onWifi, cellular)) {
            for (allowed in listOf(true, false)) {
                for (k in listOf(known(wifiAllowed = allowed), known(qrLan = null, wifiAllowed = allowed))) {
                    repeat(2) {
                        assertTrue(round(k, on).none { it == viaTailnet }, "on=$on $allowed")
                        c.startRound()
                    }
                    assertTrue(c.asksAtEnd(k))
                }
            }
        }
    }

    @Test
    fun `on cellular, or without the grant, nothing on Wi-Fi is tried`() {
        assertNull(c.next(known(), cellular))
        assertNull(c.next(known(wifiAllowed = false), onWifi))
    }

    @Test
    fun `Use tailnet holds through every round until the networks change or Retry Wi-Fi`() {
        round(known(), cellular)
        c.useTailnet()
        repeat(2) {
            assertEquals(listOf<Step>(viaTailnet), round(known(), cellular))
            c.startRound()
        }
        assertEquals(Step.LookUp, c.next(known(), onWifi), "another network")
        assertFalse(c.tailnetChosen)
        c.useTailnet()
        c.retryWifi()
        assertEquals(Step.LookUp, c.next(known(), onWifi))
    }

    @Test
    fun `pins with neither a name nor a Wi-Fi address use the tailnet with no question`() {
        val k = known(qrLan = null, named = false)
        assertEquals(listOf<Step>(viaTailnet), round(k, onWifi))
        assertFalse(c.asksAtEnd(k))
    }

    @Test
    fun `without a tailnet address it still asks, for a new code`() {
        assertTrue(c.asksAtEnd(known(tailnet = null)))
    }

    @Test
    fun `of the Mac's answers, those on the phone's networks come first`() {
        val far = listOf(HostPort("198.51.100.1", 47824), HostPort("203.0.113.1", 47824))
        assertEquals(listOf(Step.LookUp, wifi(now), wifi(far[0]), wifi(scanned)), round(known(), onWifi, far + now))
    }

    @Test
    fun `another certificate counts for its own round only`() {
        c.next(known(), onWifi)
        c.failed(wifi(now), otherCertificate = true)
        assertTrue(c.mismatch)
        c.useTailnet()
        assertFalse(c.mismatch)
    }

    @Test
    fun `a subnet holds its own addresses only`() {
        assertTrue(Subnet("192.0.2.5", 24).contains("192.0.2.250"))
        assertFalse(Subnet("192.0.2.5", 24).contains("192.0.3.5"))
        assertTrue(Subnet("10.1.200.1", 16).contains("10.1.3.4"))
        assertTrue(Subnet("192.0.2.129", 25).contains("192.0.2.200"))
        assertFalse(Subnet("192.0.2.129", 25).contains("192.0.2.5"))
        assertFalse(Subnet("192.0.2.5", 24).contains("fd7a::1"))
        assertFalse(Subnet("192.0.2.5", 0).contains("192.0.2.6"))
    }
}
