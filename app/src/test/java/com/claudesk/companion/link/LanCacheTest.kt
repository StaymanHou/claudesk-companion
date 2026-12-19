package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Plan D-a (operator-confirmed at WP4 Phase 5): one cached Wi-Fi address. Documentation addresses only. */
class LanCacheTest {
    private val old = HostPort("192.0.2.10", 47830)
    private val new = HostPort("192.0.2.20", 47830)

    @Test
    fun `a hello with lan replaces the cache`() {
        assertEquals(new, LanCache.afterHello(old, "192.0.2.20:47830"))
        assertEquals(new, LanCache.afterHello(null, "192.0.2.20:47830"))
    }

    @Test
    fun `a hello without lan keeps the cache`() {
        assertEquals(old, LanCache.afterHello(old, null))
        assertEquals(old, LanCache.afterHello(old, ""))
        assertNull(LanCache.afterHello(null, null))
    }

    @Test
    fun `an unparsable hello lan keeps the cache`() {
        assertEquals(old, LanCache.afterHello(old, "claudesk.local:47830"))
        assertEquals(old, LanCache.afterHello(old, "192.0.2.20"))
    }

    @Test
    fun `pairing replaces the cache with the QR's lan, or clears it`() {
        assertEquals(new, LanCache.afterPairing(new))
        assertNull(LanCache.afterPairing(null))
    }
}
