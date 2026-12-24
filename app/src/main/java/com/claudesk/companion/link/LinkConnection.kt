package com.claudesk.companion.link

import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/** What the hub needs of a live connection (a [LinkConnection], or a fake in `LinkHubTest`). */
interface LinkChannel {
    val leg: Leg

    /** The first message, already read and checked. */
    val hello: Inbound.Hello

    /** Connect + handshake + hello, in ms. */
    val openMs: Long

    /** Writes one line (no newline in it); false when the connection is gone. */
    fun send(line: String): Boolean

    /** Reads until the connection ends, handing each line to [onLine]; returns why it ended. Blocks. */
    fun readLoop(onLine: (String) -> Unit): String

    fun close()
}

/**
 * One TLS connection to Claudesk on one leg. [open] does the TCP connect, the TLS 1.3 handshake against the pinned
 * certificate, and reads the first line, which must be `hello`: in TLS 1.3 only that first read proves Claudesk
 * accepted this phone's certificate (WP1). After that, [readLoop] delivers lines until the connection ends and
 * [send] writes one line at a time. Logs nothing itself: the hub logs the leg, the outcome class and counts.
 */
class LinkConnection private constructor(
    override val leg: Leg,
    private val socket: SSLSocket,
    private val reader: LineReader,
    override val hello: Inbound.Hello,
    override val openMs: Long,
) : LinkChannel {
    private val out: OutputStream = socket.outputStream
    private val writeLock = Any()

    @Volatile
    var closed = false
        private set

    /** How one pairing attempt ended: the flow's [PairingFlow.Attempt], plus the link when Claudesk said yes. */
    data class PairOutcome(
        val attempt: PairingFlow.Attempt,
        /** The same connection, `hello` already read, when the answer was ok and the hello came; else null. */
        val connection: LinkChannel?,
        /** Class names or a short reason, never a message (the log's `why`). */
        val why: String,
    )

    sealed interface Opened {
        data class Ok(
            val connection: LinkChannel,
        ) : Opened

        data class Failed(
            val failure: LegFailure,
            /** The exception's class name (never its message: it can carry an address), or a short reason. */
            val why: String,
        ) : Opened
    }

    override fun send(line: String): Boolean {
        val bytes = (line + "\n").toByteArray(Charsets.UTF_8)
        synchronized(writeLock) {
            if (closed) return false
            return try {
                out.write(bytes)
                out.flush()
                true
            } catch (_: IOException) {
                false
            }
        }
    }

    /**
     * Reads until the connection ends, handing each line to [onLine]; returns why it ended (`eof`, `closed`,
     * `line_too_long`, or an exception's class name). Runs on the caller's thread.
     */
    override fun readLoop(onLine: (String) -> Unit): String =
        try {
            socket.soTimeout = 0
            var line = reader.readLine()
            while (line != null) {
                onLine(line)
                line = reader.readLine()
            }
            if (closed) "closed" else "eof"
        } catch (_: LineReader.LineTooLong) {
            "line_too_long"
        } catch (e: IOException) {
            if (closed) "closed" else e.javaClass.simpleName
        } finally {
            close()
        }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { socket.close() }
    }

    companion object {
        /**
         * A TLS failure → its kind (pure; `LinkConnectionTest`). The pin check's own exception anywhere in the chain is
         * a wrong server key. After our side finished the handshake ([handshook], the first read), only a TLS
         * **alert** is Claudesk refusing this phone's certificate; anything else there (a reset while Claudesk
         * restarts, a cellular hiccup) is the network and is retried (WP5 Phase 1, review MAJOR
         * SURFACE-2026-12-19-QUALITY-LINK-FIRST-READ-SSL-AS-PIN-MISMATCH). A handshake failure when the link key can't
         * sign (asked of [keyUsable] only then, so the happy path costs nothing) is a locked key; anything else is the
         * network. `why` is the exception chain's class names (never a message: those can carry an address), so a
         * dogfood log can tell new failure shapes apart.
         */
        fun classify(
            e: Throwable,
            handshook: Boolean,
            keyUsable: () -> Boolean,
        ): Pair<LegFailure, String> {
            val chain = chainOf(e)
            val names = namesOf(chain)
            return when {
                chain.any { it is PinnedTls.PinMismatch } -> LegFailure.PinMismatch to "server_not_pinned"
                handshook && isAlert(chain) -> LegFailure.PinMismatch to "client_rejected:$names"
                handshook -> LegFailure.Network to "after_handshake:$names"
                !keyUsable() -> LegFailure.KeyLocked to "key_locked:$names"
                else -> LegFailure.Network to names
            }
        }

        /**
         * Whether the peer sent a TLS alert. Conscrypt (BoringSSL) names a received alert in the exception's message
         * by its error code, `SSLV3_ALERT_<NAME>` or `TLSV1_ALERT_<NAME>`, e.g. `SSLV3_ALERT_BAD_CERTIFICATE` when
         * Claudesk doesn't pin this phone. A reset or a timeout names no alert. The message is read here, never logged.
         */
        internal fun isAlert(chain: List<Throwable>): Boolean = chain.any { ALERT.containsMatchIn(it.message ?: "") }

        private val ALERT = Regex("(SSLV3|TLSV1)_ALERT_[A-Z_]+")

        /** [e] and its causes, at most 6 deep. */
        private fun chainOf(e: Throwable): List<Throwable> = generateSequence(e) { it.cause }.take(6).toList()

        /** The chain's class names (never a message: those can carry an address). */
        private fun namesOf(chain: List<Throwable>): String = chain.joinToString("<") { it.javaClass.simpleName }

        /**
         * The one TLS path both [open] and [openPairing] take (WP6 Phase 1, review MINOR
         * SURFACE-2026-12-21-QUALITY-OPEN-PAIRING-DUPLICATES-HANDSHAKE): TCP connect within [timeoutMs], then TLS 1.3
         * only over [raw], with [tls]'s pinned server check. Throws what the socket throws; the callers classify it.
         */
        private fun handshake(
            raw: Socket,
            to: HostPort,
            tls: javax.net.ssl.SSLContext,
            timeoutMs: Int,
        ): SSLSocket {
            raw.connect(InetSocketAddress(to.host, to.port), timeoutMs)
            raw.soTimeout = timeoutMs
            val s = tls.socketFactory.createSocket(raw, to.host, to.port, true) as SSLSocket
            s.enabledProtocols = arrayOf("TLSv1.3")
            s.startHandshake()
            return s
        }

        const val PAIR_REQ_ID = "pair-1"

        /**
         * One pairing attempt on [leg] (Claudesk §D; WP5 Phase 2): connect, TLS 1.3 with Claudesk's certificate pinned
         * to the QR's (in [tls]), send `pair` at once, wait up to [resultWaitMs] for the `result` while the operator
         * answers on the Mac, and on `ok` read `hello` on the same connection, which becomes the link. Blocking; run
         * it off the main thread. [onSocket] gets the raw socket first, so a cancel can close it from another thread;
         * [onSent] runs once `pair` is written. A failure is classified for [PairingFlow]: before `pair` is sent the
         * network can move on to the next leg; after it the code is spent.
         */
        fun openPairing(
            leg: Leg,
            to: HostPort,
            tls: javax.net.ssl.SSLContext,
            code: String,
            phoneLabel: String,
            timeoutMs: Int = if (leg == Leg.Wifi) WIFI_TIMEOUT_MS else OPEN_TIMEOUT_MS,
            resultWaitMs: Int = PairingFlow.RESULT_WAIT_MS,
            keyUsable: () -> Boolean = { true },
            onSocket: (Socket) -> Unit = {},
            onSent: () -> Unit = {},
        ): PairOutcome {
            val t0 = System.nanoTime()
            val raw = Socket()
            var handshook = false
            var sent = false

            fun fail(
                a: PairingFlow.Attempt,
                why: String,
            ): PairOutcome {
                runCatching { raw.close() }
                return PairOutcome(a, null, why)
            }
            try {
                onSocket(raw)
                val s = handshake(raw, to, tls, timeoutMs)
                handshook = true
                val reader = LineReader(s.inputStream)
                s.outputStream.apply {
                    write((LinkProtocol.encodePair(PAIR_REQ_ID, code, phoneLabel) + "\n").toByteArray(Charsets.UTF_8))
                    flush()
                }
                sent = true
                onSent()
                s.soTimeout = resultWaitMs
                val line = reader.readLine() ?: return fail(PairingFlow.Attempt.ClosedAfterPair, "eof_after_pair")
                val r =
                    LinkProtocol.decode(line) as? Inbound.Result
                        ?: return fail(PairingFlow.Attempt.Answered(false, ErrorCode.Other), "first_line_not_result")
                if (!r.ok) return fail(PairingFlow.Attempt.Answered(false, r.error?.code ?: ErrorCode.Other), "declined")
                // Paired: Claudesk pinned this phone; hello follows on this connection.
                s.soTimeout = timeoutMs
                val first = reader.readLine()
                val hello = first?.let { LinkProtocol.decode(it) as? Inbound.Hello }
                if (hello == null || LinkProtocol.checkHello(hello) != null) {
                    return fail(PairingFlow.Attempt.Answered(true, null), if (first == null) "eof_before_hello" else "no_hello")
                }
                val ms = (System.nanoTime() - t0) / 1_000_000
                return PairOutcome(PairingFlow.Attempt.Answered(true, null), LinkConnection(leg, s, reader, hello, ms), "ok")
            } catch (e: SSLException) {
                val chain = chainOf(e)
                val names = namesOf(chain)
                return when {
                    !handshook -> {
                        val (f, why) = classify(e, handshook = false, keyUsable)
                        val a =
                            when (f) {
                                LegFailure.PinMismatch -> PairingFlow.Attempt.KeyMismatch
                                LegFailure.KeyLocked -> PairingFlow.Attempt.KeyLocked
                                else -> PairingFlow.Attempt.NetworkBeforePair
                            }
                        fail(a, why)
                    }
                    // Claudesk has no pairing open: it refused this unpinned phone with an alert.
                    isAlert(chain) -> fail(PairingFlow.Attempt.Refused, "refused:$names")
                    sent -> fail(PairingFlow.Attempt.DroppedAfterPair, "after_pair:$names")
                    else -> fail(PairingFlow.Attempt.NetworkBeforePair, "before_pair:$names")
                }
            } catch (_: SocketTimeoutException) {
                return fail(if (sent) PairingFlow.Attempt.NoResult else PairingFlow.Attempt.NetworkBeforePair, "timeout")
            } catch (e: IOException) {
                val a = if (sent) PairingFlow.Attempt.DroppedAfterPair else PairingFlow.Attempt.NetworkBeforePair
                return fail(a, e.javaClass.simpleName)
            }
        }

        /** WP1: an already-up Tailscale goes direct after one 5 s timeout; the plan takes 5 s a leg (D-e). */
        const val OPEN_TIMEOUT_MS = 5_000

        /** The Wi-Fi leg: up in 0.1–0.2 s when Claudesk is there, so 2 s without an answer means it isn't. */
        const val WIFI_TIMEOUT_MS = 2_000

        /**
         * Opens a connection on [leg]. Blocking (up to about 3 × [timeoutMs]); call it off the main thread. A
         * certificate that isn't the pinned one, or Claudesk refusing this phone's certificate (the alert on the
         * first read), is [LegFailure.PinMismatch]; `hello.protocol` ≠ 1 is [LegFailure.Protocol];
         * everything else is [LegFailure.Network].
         */
        fun open(
            leg: Leg,
            to: HostPort,
            tls: javax.net.ssl.SSLContext,
            timeoutMs: Int = if (leg == Leg.Wifi) WIFI_TIMEOUT_MS else OPEN_TIMEOUT_MS,
            beforeConnect: (Socket) -> Unit = {},
            /** Can the link key sign right now? Asked only after a handshake failure, to tell a locked key apart. */
            keyUsable: () -> Boolean = { true },
        ): Opened {
            val t0 = System.nanoTime()
            val raw = Socket()
            var handshook = false
            try {
                beforeConnect(raw)
                val s = handshake(raw, to, tls, timeoutMs)
                handshook = true
                val reader = LineReader(s.inputStream)
                val first =
                    try {
                        reader.readLine()
                    } catch (e: SSLException) {
                        // The handshake finished on our side, but Claudesk's verdict on our certificate comes now: an
                        // alert is a refusal; anything else is the network.
                        runCatching { s.close() }
                        val (failure, why) = classify(e, handshook = true, keyUsable)
                        return Opened.Failed(failure, why)
                    }
                if (first == null) {
                    runCatching { s.close() }
                    return Opened.Failed(LegFailure.Network, "eof_before_hello")
                }
                val hello = LinkProtocol.decode(first) as? Inbound.Hello
                if (hello == null) {
                    runCatching { s.close() }
                    return Opened.Failed(LegFailure.Network, "first_line_not_hello")
                }
                if (LinkProtocol.checkHello(hello) != null) {
                    runCatching { s.close() }
                    return Opened.Failed(LegFailure.Protocol, "protocol")
                }
                val ms = (System.nanoTime() - t0) / 1_000_000
                return Opened.Ok(LinkConnection(leg, s, reader, hello, ms))
            } catch (e: SSLException) {
                runCatching { raw.close() }
                val (failure, why) = classify(e, handshook, keyUsable)
                return Opened.Failed(failure, why)
            } catch (_: SocketTimeoutException) {
                runCatching { raw.close() }
                return Opened.Failed(LegFailure.Network, "timeout")
            } catch (e: IOException) {
                runCatching { raw.close() }
                return Opened.Failed(LegFailure.Network, e.javaClass.simpleName)
            }
        }
    }
}
