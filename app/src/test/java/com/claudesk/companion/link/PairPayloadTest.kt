package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PairPayloadTest {
    private val fp = "0123456789abcdef".repeat(4)

    private fun ok(
        uri: String,
        requireCode: Boolean = true,
    ) = assertIs<PairPayload.Parsed.Ok>(PairPayload.parse(uri, requireCode)).payload

    private fun invalid(
        uri: String,
        requireCode: Boolean = true,
    ) = assertIs<PairPayload.Parsed.Invalid>(PairPayload.parse(uri, requireCode)).reason

    @Test
    fun `the stand-in's payload form, with lan`() {
        val p = ok("claudesk-companion://pair?v=1&ts=100.64.0.1:47830&lan=192.0.2.10:47830&fp=$fp&code=ABCDEFGHJKMNPQRSTVWXYZ0123\n")
        assertEquals(HostPort("100.64.0.1", 47830), p.tailnet)
        assertEquals(HostPort("192.0.2.10", 47830), p.lan)
        assertEquals(fp, p.fingerprint)
        assertEquals("ABCDEFGHJKMNPQRSTVWXYZ0123", p.code)
    }

    @Test
    fun `without lan, an IPv6 tailnet address, an uppercase fingerprint`() {
        val p = ok("claudesk-companion://pair?v=1&ts=[fd7a:115c:a1e0::1]:47823&fp=${fp.uppercase()}&code=X")
        assertEquals(HostPort("fd7a:115c:a1e0::1", 47823), p.tailnet)
        assertEquals("[fd7a:115c:a1e0::1]:47823", p.tailnet.toString())
        assertNull(p.lan)
        assertEquals(fp, p.fingerprint, "stored lowercase")
    }

    @Test
    fun `a Wi-Fi-only code has lan and no ts (Claudesk M21 WP5), and at least one address is required`() {
        val p = ok("claudesk-companion://pair?v=1&lan=192.0.2.10:47824&fp=$fp&code=X")
        assertNull(p.tailnet)
        assertEquals(HostPort("192.0.2.10", 47824), p.lan)
        assertEquals("PairPayload(lan=true, code=true)", p.toString())
        assertEquals(PairPayload.Reason.BadAddress, invalid("claudesk-companion://pair?v=1&ts=&lan=192.0.2.10:1&fp=$fp&code=X"))
        assertEquals(PairPayload.Reason.BadAddress, invalid("claudesk-companion://pair?v=1&lan=&fp=$fp&code=X"))
    }

    @Test
    fun `a seed (debug, WP4) needs no code, pairing (WP5) does`() {
        val seed = "claudesk-companion://pair?v=1&ts=100.64.0.1:47830&fp=$fp"
        assertNull(ok(seed, requireCode = false).code)
        assertEquals(PairPayload.Reason.MissingCode, invalid(seed))
        assertEquals(PairPayload.Reason.MissingCode, invalid("$seed&code="))
    }

    @Test
    fun `invalid payloads say why`() {
        assertEquals(PairPayload.Reason.NotAPairingCode, invalid("https://example.com/?v=1"))
        assertEquals(PairPayload.Reason.NotAPairingCode, invalid("claudesk-companion://other?v=1"))
        assertEquals(PairPayload.Reason.WrongVersion, invalid("claudesk-companion://pair?v=2&ts=100.64.0.1:1&fp=$fp&code=X"))
        assertEquals(PairPayload.Reason.WrongVersion, invalid("claudesk-companion://pair?ts=100.64.0.1:1&fp=$fp&code=X"))
        assertEquals(PairPayload.Reason.BadAddress, invalid("claudesk-companion://pair?v=1&fp=$fp&code=X"))
        assertEquals(PairPayload.Reason.BadAddress, invalid("claudesk-companion://pair?v=1&ts=mac.local:47830&fp=$fp&code=X"))
        assertEquals(PairPayload.Reason.BadAddress, invalid("claudesk-companion://pair?v=1&ts=100.64.0.1:47830&lan=nope&fp=$fp&code=X"))
        assertEquals(PairPayload.Reason.BadFingerprint, invalid("claudesk-companion://pair?v=1&ts=100.64.0.1:47830&code=X"))
        assertEquals(
            PairPayload.Reason.BadFingerprint,
            invalid("claudesk-companion://pair?v=1&ts=100.64.0.1:47830&fp=${fp.dropLast(1)}&code=X"),
        )
        assertEquals(
            PairPayload.Reason.BadFingerprint,
            invalid("claudesk-companion://pair?v=1&ts=100.64.0.1:47830&fp=${fp.dropLast(1)}g&code=X"),
        )
    }

    @Test
    fun `a damaged code with a broken percent-escape is invalid, not a crash`() {
        assertEquals(PairPayload.Reason.NotAPairingCode, invalid("claudesk-companion://pair?v=1&ts=100.64.0.1:47830&fp=$fp&code=%zz"))
        assertEquals(PairPayload.Reason.NotAPairingCode, invalid("claudesk-companion://pair?v=1%"))
        assertEquals("A B", ok("claudesk-companion://pair?v=1&ts=100.64.0.1:47830&fp=$fp&code=A%20B").code, "a valid escape decodes")
    }

    @Test
    fun `its toString carries no address, pin or code`() {
        val s = ok("claudesk-companion://pair?v=1&ts=100.64.0.1:47830&lan=192.0.2.10:47830&fp=$fp&code=SECRETCODE").toString()
        for (leak in listOf("100.64", "192.0.2", fp.take(8), "SECRETCODE")) assertTrue(leak !in s, s)
    }
}

class HostPortTest {
    @Test
    fun `literal addresses with a port`() {
        assertEquals(HostPort("100.101.102.103", 47823), HostPort.parse("100.101.102.103:47823"))
        assertEquals(HostPort("::1", 1), HostPort.parse("[::1]:1"))
        assertEquals(HostPort("192.0.2.10", 65535), HostPort.parse("192.0.2.10:65535"))
    }

    @Test
    fun `names, wildcards, bad ports and malformed forms are refused`() {
        for (s in listOf(
            null,
            "",
            "localhost:80",
            "mac.local:47823",
            "0.0.0.0:47823",
            "[::]:47823",
            "256.1.1.1:80",
            "01.2.3.4:80",
            "1.2.3:80",
            "1.2.3.4",
            "1.2.3.4:0",
            "1.2.3.4:65536",
            "1.2.3.4:+80",
            "1.2.3.4:80x",
            "fd7a::1:47823", // IPv6 without brackets
            "[fd7a::1]",
            "[fd7a::1]:",
            "[zz::1]:80",
        )) {
            assertNull(HostPort.parse(s), "parsed: $s")
        }
    }
}
