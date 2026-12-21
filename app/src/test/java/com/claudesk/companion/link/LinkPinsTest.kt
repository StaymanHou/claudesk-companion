package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Stored values → [LinkPins] (WP6 Phase 1: a pairing from a Wi-Fi-only code stores no tailnet address). */
class LinkPinsTest {
    private val fp = "ab".repeat(32)

    @Test
    fun `either address alone is a pin set, neither is none`() {
        assertEquals(LinkPins(HostPort("100.64.0.1", 1), null, fp, null), LinkPins.read("100.64.0.1:1", null, fp, null))
        assertEquals(LinkPins(null, HostPort("192.0.2.2", 2), fp, "dev"), LinkPins.read(null, "192.0.2.2:2", fp, "dev"))
        assertNull(LinkPins.read(null, null, fp, null))
        assertNull(LinkPins.read("garbage", null, fp, null))
    }

    @Test
    fun `no fingerprint is no pin set`() {
        assertNull(LinkPins.read("100.64.0.1:1", "192.0.2.2:2", null, null))
    }

    @Test
    fun `toString names no address`() {
        assertEquals("LinkPins(tailnet=false, lan=true, identity=null)", LinkPins.read(null, "192.0.2.2:2", fp, null).toString())
    }
}
