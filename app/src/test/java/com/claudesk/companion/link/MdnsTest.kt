package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The multicast DNS messages [Mdns] sends and reads. Documentation names and addresses only. */
class MdnsTest {
    private val name = "test-mac.local"

    private fun name(vararg labels: String) = labels.fold(byteArrayOf()) { a, l -> a + l.length.toByte() + l.toByteArray() } + 0

    private fun record(
        owner: ByteArray,
        type: Int,
        data: ByteArray,
    ) = owner + byteArrayOf(0, type.toByte(), 0x80.toByte(), 1, 0, 0, 0, 120, 0, data.size.toByte()) + data

    /** A response echoing the question about [question], as macOS answers an ordinary-port query. */
    private fun response(
        question: ByteArray,
        type: Int,
        vararg records: ByteArray,
        flags: Int = 0x84,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0, 0, flags.toByte(), 0, 0, 1, 0, records.size.toByte(), 0, 0, 0, 0))
        out.write(question + byteArrayOf(0, type.toByte(), 0, 1))
        records.forEach(out::write)
        return out.toByteArray()
    }

    private val toQuestion = byteArrayOf(0xC0.toByte(), 12)
    private val a1 = byteArrayOf(192.toByte(), 0, 2, 10)
    private val a2 = byteArrayOf(198.toByte(), 51, 100, 7)

    @Test
    fun `a question is one record with the unicast bit`() {
        val want = byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0) + name("test-mac", "local") + byteArrayOf(0, 1, 0x80.toByte(), 1)
        assertContentEquals(want, Mdns.encodeQuery(name, Mdns.TYPE_A))
        assertNull(Mdns.encodeQuery("a..local", Mdns.TYPE_A))
        assertNull(Mdns.encodeQuery("x".repeat(64) + ".local", Mdns.TYPE_A))
    }

    @Test
    fun `every address of the asked name is read, a compressed owner too`() {
        val q = name("test-mac", "local")
        val p = response(q, 1, record(toQuestion, 1, a1), record(name("Test-Mac", "local"), 1, a2))
        assertEquals(listOf("192.0.2.10", "198.51.100.7"), Mdns.parseAnswers(p, name, Mdns.TYPE_A))
    }

    @Test
    fun `another machine's record, another type and a query are ignored`() {
        val q = name("test-mac", "local")
        val p = response(q, 1, record(name("other", "local"), 1, a1), record(toQuestion, 28, ByteArray(16)))
        assertEquals(emptyList(), Mdns.parseAnswers(p, name, Mdns.TYPE_A))
        assertEquals(emptyList(), Mdns.parseAnswers(response(q, 1, record(toQuestion, 1, a1), flags = 0), name, Mdns.TYPE_A))
    }

    @Test
    fun `an address's name is read`() {
        val reverse = "10.2.0.192.in-addr.arpa"
        val p = response(name(*reverse.split('.').toTypedArray()), 12, record(toQuestion, 12, name("test-mac", "local")))
        assertEquals(listOf(name), Mdns.parseAnswers(p, reverse, Mdns.TYPE_PTR))
    }

    @Test
    fun `a truncated packet or a name that loops is no answer`() {
        val good = response(name("test-mac", "local"), 1, record(toQuestion, 1, a1))
        for (n in 0 until good.size) assertEquals(emptyList(), Mdns.parseAnswers(good.copyOf(n), name, Mdns.TYPE_A), "length $n")
        val loop = response(toQuestion, 1, record(toQuestion, 1, a1))
        assertEquals(emptyList(), Mdns.parseAnswers(loop, name, Mdns.TYPE_A))
    }
}
