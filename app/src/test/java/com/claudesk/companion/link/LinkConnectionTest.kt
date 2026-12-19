package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import java.io.IOException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinkConnectionTest {
    private fun handshake(cause: Throwable? = null) =
        SSLHandshakeException("Handshake failed 100.64.0.1").apply { cause?.let { initCause(it) } }

    @Test
    fun `the pin check's own exception anywhere in the chain is a wrong server key`() {
        val e = handshake(java.security.cert.CertificateException("wrapped", PinnedTls.PinMismatch()))
        assertEquals(LegRace.Failure.PinMismatch to "server_not_pinned", LinkConnection.classify(e, handshook = false) { true })
    }

    @Test
    fun `an alert after our side finished the handshake is Claudesk refusing this phone`() {
        val (f, why) = LinkConnection.classify(javax.net.ssl.SSLException("alert"), handshook = true) { true }
        assertEquals(LegRace.Failure.PinMismatch, f)
        assertEquals("client_rejected:SSLException", why)
    }

    @Test
    fun `a handshake failure while the key can't sign is a locked key, and the key is asked only then`() {
        var asked = 0
        val (f, why) =
            LinkConnection.classify(handshake(IOException("keystore")), handshook = false) {
                asked++
                false
            }
        assertEquals(LegRace.Failure.KeyLocked, f)
        assertEquals("key_locked:SSLHandshakeException<IOException", why)
        assertEquals(1, asked)
        var askedOnPin = 0
        LinkConnection.classify(handshake(PinnedTls.PinMismatch()), handshook = false) {
            askedOnPin++
            false
        }
        assertEquals(0, askedOnPin, "a pin mismatch never costs a signature")
    }

    @Test
    fun `any other handshake failure is the network`() {
        val (f, why) = LinkConnection.classify(handshake(), handshook = false) { true }
        assertEquals(LegRace.Failure.Network, f)
        assertEquals("SSLHandshakeException", why)
    }

    @Test
    fun `why carries class names only, never a message (they can hold an address)`() {
        val (_, why) = LinkConnection.classify(handshake(IOException("connect to 100.64.0.1:47830 failed")), handshook = false) { true }
        assertFalse("100.64" in why, why)
        assertTrue(why.matches(Regex("[A-Za-z<]+")), why)
    }
}
