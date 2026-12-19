package com.claudesk.companion.link

import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/**
 * One TLS connection to Claudesk on one leg. [open] does the TCP connect, the TLS 1.3 handshake against the pinned
 * certificate, and reads the first line, which must be `hello`: in TLS 1.3 only that first read proves Claudesk
 * accepted this phone's certificate (WP1). After that, [readLoop] delivers lines until the connection ends and
 * [send] writes one line at a time. Logs nothing itself: the hub logs the leg, the outcome class and counts.
 */
class LinkConnection private constructor(
    val leg: Leg,
    private val socket: SSLSocket,
    private val reader: LineReader,
    /** The first message, already read and checked. */
    val hello: Inbound.Hello,
    /** Connect + handshake + hello, in ms. */
    val openMs: Long,
) {
    private val out: OutputStream = socket.outputStream
    private val writeLock = Any()

    @Volatile
    var closed = false
        private set

    sealed interface Opened {
        data class Ok(
            val connection: LinkConnection,
        ) : Opened

        data class Failed(
            val failure: LegRace.Failure,
            /** The exception's class name (never its message: it can carry an address), or a short reason. */
            val why: String,
        ) : Opened
    }

    /** Writes one line (no newline in [line]); false when the connection is gone. */
    fun send(line: String): Boolean {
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
    fun readLoop(onLine: (String) -> Unit): String =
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

    fun close() {
        if (closed) return
        closed = true
        runCatching { socket.close() }
    }

    companion object {
        /**
         * A TLS failure → its kind (pure; `LinkConnectionTest`). The pin check's own exception anywhere in the chain is
         * a wrong server key; an alert after our side finished the handshake is Claudesk refusing this phone's
         * certificate; a handshake failure when the link key can't sign (asked of [keyUsable] only then, so the happy
         * path costs nothing) is a locked key; anything else is the network. `why` is the exception chain's class
         * names (never a message: those can carry an address), so a dogfood log can tell new failure shapes apart.
         */
        fun classify(
            e: Throwable,
            handshook: Boolean,
            keyUsable: () -> Boolean,
        ): Pair<LegRace.Failure, String> {
            val chain = generateSequence(e) { it.cause }.take(6).toList()
            val names = chain.joinToString("<") { it.javaClass.simpleName }
            return when {
                chain.any { it is PinnedTls.PinMismatch } -> LegRace.Failure.PinMismatch to "server_not_pinned"
                handshook -> LegRace.Failure.PinMismatch to "client_rejected:$names"
                !keyUsable() -> LegRace.Failure.KeyLocked to "key_locked:$names"
                else -> LegRace.Failure.Network to names
            }
        }

        /** WP1: an already-up Tailscale goes direct after one 5 s timeout; the plan takes 5 s a leg (D-e). */
        const val OPEN_TIMEOUT_MS = 5_000

        /**
         * Opens a connection on [leg]. Blocking (up to about 3 × [timeoutMs]); call it off the main thread. A
         * certificate that isn't the pinned one, or Claudesk refusing this phone's certificate (the alert on the
         * first read), is [LegRace.Failure.PinMismatch]; `hello.protocol` ≠ 1 is [LegRace.Failure.Protocol];
         * everything else is [LegRace.Failure.Network].
         */
        fun open(
            leg: Leg,
            to: HostPort,
            tls: javax.net.ssl.SSLContext,
            timeoutMs: Int = OPEN_TIMEOUT_MS,
            beforeConnect: (Socket) -> Unit = {},
            /** Can the link key sign right now? Asked only after a handshake failure, to tell a locked key apart. */
            keyUsable: () -> Boolean = { true },
        ): Opened {
            val t0 = System.nanoTime()
            val raw = Socket()
            var handshook = false
            try {
                beforeConnect(raw)
                raw.connect(InetSocketAddress(to.host, to.port), timeoutMs)
                raw.soTimeout = timeoutMs
                val s = tls.socketFactory.createSocket(raw, to.host, to.port, true) as SSLSocket
                s.enabledProtocols = arrayOf("TLSv1.3")
                s.startHandshake()
                handshook = true
                val reader = LineReader(s.inputStream)
                val first =
                    try {
                        reader.readLine()
                    } catch (e: SSLException) {
                        // The handshake finished on our side, but Claudesk's verdict on our certificate comes now.
                        runCatching { s.close() }
                        return Opened.Failed(LegRace.Failure.PinMismatch, "client_rejected:" + e.javaClass.simpleName)
                    }
                if (first == null) {
                    runCatching { s.close() }
                    return Opened.Failed(LegRace.Failure.Network, "eof_before_hello")
                }
                val hello = LinkProtocol.decode(first) as? Inbound.Hello
                if (hello == null) {
                    runCatching { s.close() }
                    return Opened.Failed(LegRace.Failure.Network, "first_line_not_hello")
                }
                if (LinkProtocol.checkHello(hello) != null) {
                    runCatching { s.close() }
                    return Opened.Failed(LegRace.Failure.Protocol, "protocol")
                }
                val ms = (System.nanoTime() - t0) / 1_000_000
                return Opened.Ok(LinkConnection(leg, s, reader, hello, ms))
            } catch (e: SSLException) {
                runCatching { raw.close() }
                val (failure, why) = classify(e, handshook, keyUsable)
                return Opened.Failed(failure, why)
            } catch (_: SocketTimeoutException) {
                runCatching { raw.close() }
                return Opened.Failed(LegRace.Failure.Network, "timeout")
            } catch (e: IOException) {
                runCatching { raw.close() }
                return Opened.Failed(LegRace.Failure.Network, e.javaClass.simpleName)
            }
        }
    }
}
