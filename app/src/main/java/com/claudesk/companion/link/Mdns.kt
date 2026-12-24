package com.claudesk.companion.link

import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException

/**
 * Finds the Mac on the local network by its own `.local` name (operator, 2026-12-24: its Wi-Fi address changes with every
 * place, and Tailscale is off day to day). macOS announces that name itself, so Claudesk isn't involved: the phone
 * learns the name once from an address it is connected to ([nameOf]) and asks for its current address later
 * ([addressesOf]). One-shot multicast DNS questions (RFC 6762 §5.1) from an ordinary port, answered straight back to it.
 *
 * An answer is only a hint about where to connect: the pinned certificate decides who is there. **Never log a name or
 * an address.** The message encoding is pure (`MdnsTest`).
 */
internal object Mdns {
    const val TYPE_A = 1
    const val TYPE_PTR = 12
    private const val CLASS_IN_UNICAST = 0x8001
    private const val PORT = 5353
    private const val WAIT_MS = 1_200L
    private const val RESEND_MS = 400
    private const val MAX_PACKET = 9_000
    private const val MAX_JUMPS = 16
    private const val HEADER = 12
    private const val POINTER = 0xC0

    /** The IPv4 addresses the machine called [name] (`something.local`) has now; empty when none answered in time. */
    fun addressesOf(name: String): List<String> = ask(name, TYPE_A)

    /** The `.local` name of the machine at [address], or null. */
    fun nameOf(address: String): String? =
        ask(address.split('.').reversed().joinToString(".") + ".in-addr.arpa", TYPE_PTR)
            .firstOrNull { it.endsWith(".local", ignoreCase = true) }

    /** Blocking, up to [WAIT_MS]: asks on every local interface and returns the first useful answer's records. */
    private fun ask(
        name: String,
        type: Int,
    ): List<String> {
        val query = encodeQuery(name, type) ?: return emptyList()
        val to = InetSocketAddress(InetAddress.getByAddress(byteArrayOf(224.toByte(), 0, 0, 251.toByte())), PORT)
        val end = System.nanoTime() + WAIT_MS * 1_000_000
        MulticastSocket(0).use { s ->
            s.soTimeout = RESEND_MS
            val buf = DatagramPacket(ByteArray(MAX_PACKET), MAX_PACKET)
            while (System.nanoTime() < end) {
                for (i in localInterfaces()) {
                    // An interface that just went away mustn't stop the others.
                    runCatching {
                        s.networkInterface = i
                        s.send(DatagramPacket(query, query.size, to))
                    }
                }
                val resendAt = System.nanoTime() + RESEND_MS * 1_000_000L
                while (System.nanoTime() < resendAt) {
                    try {
                        buf.length = MAX_PACKET
                        s.receive(buf)
                    } catch (_: SocketTimeoutException) {
                        break
                    }
                    val found = parseAnswers(buf.data.copyOf(buf.length), name, type)
                    if (found.isNotEmpty()) return found
                }
            }
        }
        return emptyList()
    }

    /** The interfaces a Mac can share with the phone: Wi-Fi, the phone's own hotspot, a cable. Never cellular or a VPN. */
    fun localInterfaces(): List<NetworkInterface> =
        NetworkInterface
            .getNetworkInterfaces()
            ?.toList()
            .orEmpty()
            .filter { i -> LOCAL_NAMES.any { i.name.startsWith(it) } && i.isUp }

    private val LOCAL_NAMES = listOf("wlan", "swlan", "ap", "eth", "usb", "rndis", "ncm", "bt-pan")

    fun encodeQuery(
        name: String,
        type: Int,
    ): ByteArray? {
        val labels = name.trimEnd('.').split('.').map { it.toByteArray() }
        if (labels.any { it.isEmpty() || it.size > 63 }) return null
        val out = ByteArrayOutputStream()
        for (n in listOf(0, 0, 1, 0, 0, 0)) out.short(n) // id, flags, one question
        for (l in labels) {
            out.write(l.size)
            out.write(l)
        }
        out.write(0)
        out.short(type)
        out.short(CLASS_IN_UNICAST)
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.short(n: Int) {
        write(n shr 8)
        write(n and 0xFF)
    }

    /** The [type] records about [name] in a response; empty for a query, another name's answer or a malformed packet. */
    fun parseAnswers(
        packet: ByteArray,
        name: String,
        type: Int,
    ): List<String> =
        try {
            answers(packet, name.trimEnd('.'), type)
        } catch (_: IndexOutOfBoundsException) {
            emptyList()
        }

    private fun answers(
        p: ByteArray,
        name: String,
        type: Int,
    ): List<String> {
        fun u8(i: Int) = p[i].toInt() and 0xFF

        fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)

        /** The name at [at] and the offset just after it. */
        fun readName(at: Int): Pair<String, Int> {
            val labels = mutableListOf<String>()
            var i = at
            var after = -1
            var jumps = 0
            while (true) {
                val n = u8(i)
                if (n >= POINTER) {
                    if (after < 0) after = i + 2
                    if (++jumps > MAX_JUMPS) throw IndexOutOfBoundsException("name loop")
                    i = u16(i) and 0x3FFF
                } else if (n == 0) {
                    if (after < 0) after = i + 1
                    return labels.joinToString(".") to after
                } else {
                    labels += String(p, i + 1, n)
                    i += 1 + n
                }
            }
        }

        if (u8(2) and 0x80 == 0) return emptyList() // a query, not a response
        var i = HEADER
        repeat(u16(4)) { i = readName(i).second + 4 }
        val found = mutableListOf<String>()
        repeat(u16(6) + u16(8) + u16(10)) {
            val (owner, at) = readName(i)
            val size = u16(at + 8)
            val data = at + 10
            if (u16(at) == type && owner.equals(name, ignoreCase = true)) {
                when (type) {
                    TYPE_A -> if (size == 4) found += (0..3).joinToString(".") { u8(data + it).toString() }
                    TYPE_PTR -> found += readName(data).first
                }
            }
            i = data + size
        }
        return found.distinct()
    }
}
