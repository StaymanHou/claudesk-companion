package com.claudesk.companion.link

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [LinkConnection.openPairing] against a real local TLS 1.3 server (WP5 Phase 2 codify): the pairing connection's
 * sequencing — pinned handshake, `pair` written at once, the `result`, then `hello` on the SAME connection — and how
 * each Claudesk answer is classified for [PairingFlow]. The keys are throwaway test fixtures (`resources/link/tls`).
 * The TLS-alert case (Claudesk refusing an unpinned phone) is Conscrypt-specific and is checked on the phone
 * (`probes/m5wp5/drive-pair.sh not-pairing`).
 */
class LinkPairingTest {
    private fun res(name: String) = javaClass.getResource("/link/tls/$name")!!.readText()

    private fun cert(name: String): X509Certificate =
        CertificateFactory.getInstance("X.509").generateCertificate(res(name).byteInputStream()) as X509Certificate

    private fun key(name: String): PrivateKey {
        val b64 = res(name).lines().filter { !it.startsWith("-----") }.joinToString("")
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64)))
    }

    private val serverCert = cert("server.pem")
    private val serverPin = PinnedTls.sha256Hex(serverCert.encoded)
    private val code = "ABCDEFGHJKMNPQRSTVWXYZ0123"
    private val received = CopyOnWriteArrayList<String>()
    private val servers = mutableListOf<ServerSocket>()

    @AfterEach
    fun tearDown() = servers.forEach { runCatching { it.close() } }

    /** A one-connection TLS 1.3 server with the fixture key that accepts any client certificate (as pairing mode does). */
    private fun server(script: (SSLSocket, BufferedReader) -> Unit): Int {
        val ks = KeyStore.getInstance("PKCS12").apply { load(null) }
        ks.setKeyEntry("server", key("server.key"), CharArray(0), arrayOf(serverCert))
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, CharArray(0)) }
        val acceptAny =
            object : X509TrustManager {
                override fun checkClientTrusted(
                    chain: Array<out X509Certificate>?,
                    authType: String?,
                ) = Unit

                override fun checkServerTrusted(
                    chain: Array<out X509Certificate>?,
                    authType: String?,
                ) = Unit

                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        val ctx = SSLContext.getInstance("TLSv1.3").apply { init(kmf.keyManagers, arrayOf(acceptAny), null) }
        val ss = ctx.serverSocketFactory.createServerSocket(0, 1, InetAddress.getLoopbackAddress()) as SSLServerSocket
        ss.needClientAuth = true
        ss.enabledProtocols = arrayOf("TLSv1.3")
        servers += ss
        Thread {
            runCatching {
                val s = ss.accept() as SSLSocket
                s.startHandshake()
                assertNotNull(s.session.peerCertificates.firstOrNull(), "the phone presented its certificate")
                script(s, BufferedReader(InputStreamReader(s.inputStream, Charsets.UTF_8)))
            }
        }.apply { isDaemon = true }.start()
        return ss.localPort
    }

    private fun SSLSocket.line(s: String) {
        outputStream.write((s + "\n").toByteArray(Charsets.UTF_8))
        outputStream.flush()
    }

    private fun open(
        port: Int,
        pin: String = serverPin,
        resultWaitMs: Int = 5_000,
        sent: AtomicBoolean = AtomicBoolean(false),
    ): LinkConnection.PairOutcome {
        val tls = PinnedTls.context("phone", key("client.key"), arrayOf(cert("client.pem")), pin)
        return LinkConnection.openPairing(
            Leg.Tailnet,
            HostPort("127.0.0.1", port),
            tls,
            code,
            "Test phone",
            timeoutMs = 3_000,
            resultWaitMs = resultWaitMs,
            onSent = { sent.set(true) },
        )
    }

    private val hello = """{"type":"hello","protocol":1,"claudesk_version":"0.0.0-test","identity":"dev"}"""

    @Test
    fun `a confirmed pairing sends pair at once, then the same connection carries hello and becomes the link`() {
        val port =
            server { s, r ->
                received += r.readLine()
                s.line("""{"type":"result","req_id":"pair-1","ok":true}""")
                s.line(hello)
                s.line("""{"type":"workspaces","items":[]}""")
                Thread.sleep(2_000)
            }
        val sent = AtomicBoolean(false)
        val o = open(port, sent = sent)
        assertEquals(PairingFlow.Attempt.Answered(true, null), o.attempt)
        assertTrue(sent.get())
        val c = assertNotNull(o.connection, "why=${o.why}")
        assertEquals("dev", c.hello.identity)
        // The pair line: exactly the protocol's fields, the code and the label.
        val pair = received.single()
        assertTrue(""""type":"pair"""" in pair && """"req_id":"pair-1"""" in pair, pair)
        assertTrue(""""code":"$code"""" in pair && """"phone_label":"Test phone"""" in pair, pair)
        // The link reads on: the next line arrives on this very connection.
        val next = CopyOnWriteArrayList<String>()
        Thread { c.readLoop { next += it } }.apply { isDaemon = true }.start()
        val end = System.currentTimeMillis() + 2_000
        while (next.isEmpty() && System.currentTimeMillis() < end) Thread.sleep(10)
        assertEquals(listOf("""{"type":"workspaces","items":[]}"""), next.toList())
        c.close()
    }

    @Test
    fun `a declined pairing is Claudesk's answer, with no connection`() {
        val port =
            server { s, r ->
                r.readLine()
                s.line("""{"type":"result","req_id":"pair-1","ok":false,"error":{"code":"pairing_declined","message":"Declined"}}""")
                s.close()
            }
        val o = open(port)
        assertEquals(PairingFlow.Attempt.Answered(false, ErrorCode.PairingDeclined), o.attempt)
        assertNull(o.connection)
    }

    @Test
    fun `a close after pair with no result is a spent or wrong code`() {
        val port =
            server { s, r ->
                r.readLine()
                s.close()
            }
        val sent = AtomicBoolean(false)
        val o = open(port, sent = sent)
        assertTrue(sent.get(), "pair was sent first")
        assertEquals(PairingFlow.Attempt.ClosedAfterPair, o.attempt, "why=${o.why}")
        assertNull(o.connection)
    }

    @Test
    fun `no result in time is a timeout, after pair`() {
        val port =
            server { _, r ->
                r.readLine()
                Thread.sleep(3_000)
            }
        val o = open(port, resultWaitMs = 400)
        assertEquals(PairingFlow.Attempt.NoResult, o.attempt)
        assertEquals("timeout", o.why)
    }

    @Test
    fun `a server certificate that isn't the QR's is a key mismatch, and pair is never sent`() {
        val port = server { _, r -> received += (r.readLine() ?: "<eof>") }
        val sent = AtomicBoolean(false)
        val o = open(port, pin = "00".repeat(32), sent = sent)
        assertEquals(PairingFlow.Attempt.KeyMismatch, o.attempt)
        assertEquals("server_not_pinned", o.why)
        assertTrue(!sent.get())
    }

    @Test
    fun `nothing listening is a network failure before pair, so the next leg may be tried`() {
        val port = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort } // closed again at once
        val o = open(port)
        assertEquals(PairingFlow.Attempt.NetworkBeforePair, o.attempt)
    }

    @Test
    fun `the socket is handed out first, so a cancel can close it while Claudesk is asking`() {
        val port =
            server { _, r ->
                r.readLine()
                Thread.sleep(3_000)
            }
        var raw: Socket? = null
        val tls = PinnedTls.context("phone", key("client.key"), arrayOf(cert("client.pem")), serverPin)
        Thread {
            Thread.sleep(500)
            raw?.close()
        }.apply { isDaemon = true }.start()
        val o =
            LinkConnection.openPairing(
                Leg.Tailnet,
                HostPort("127.0.0.1", port),
                tls,
                code,
                "Test phone",
                timeoutMs = 3_000,
                resultWaitMs = 5_000,
                onSocket = { raw = it },
            )
        assertEquals(PairingFlow.Attempt.DroppedAfterPair, o.attempt, "why=${o.why}")
    }
}
