package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LineReaderTest {
    private fun reader(
        s: String,
        max: Int = 64,
    ) = LineReader(ByteArrayInputStream(s.toByteArray(Charsets.UTF_8)), max)

    @Test
    fun `lines in order, then null at the end`() {
        val r = reader("{\"type\":\"ping\"}\n{\"type\":\"pong\"}\n")
        assertEquals("""{"type":"ping"}""", r.readLine())
        assertEquals("""{"type":"pong"}""", r.readLine())
        assertNull(r.readLine())
    }

    @Test
    fun `a trailing CR is dropped and an empty line is empty`() {
        val r = reader("a\r\n\nb\n")
        assertEquals("a", r.readLine())
        assertEquals("", r.readLine())
        assertEquals("b", r.readLine())
    }

    @Test
    fun `UTF-8 split across reads decodes whole`() {
        // One byte per read(): a 3-byte 中 arrives in three pieces.
        val bytes = "中文 ok\n".toByteArray(Charsets.UTF_8)
        val slow =
            object : InputStream() {
                var i = 0

                override fun read(): Int = if (i < bytes.size) bytes[i++].toInt() and 0xff else -1

                override fun read(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ): Int {
                    if (i >= bytes.size) return -1
                    b[off] = bytes[i++]
                    return 1
                }
            }
        assertEquals("中文 ok", LineReader(slow).readLine())
    }

    @Test
    fun `a partial last line at end of stream is discarded`() {
        val r = reader("whole\npart")
        assertEquals("whole", r.readLine())
        assertNull(r.readLine())
    }

    @Test
    fun `exactly the limit passes, one byte more throws`() {
        assertEquals("x".repeat(64), reader("x".repeat(64) + "\n").readLine())
        assertThrows<LineReader.LineTooLong> { reader("x".repeat(65) + "\n").readLine() }
    }

    @Test
    fun `the default limit is Claudesk's 64 KiB, and long lines grow the buffer`() {
        val ok = "y".repeat(LinkProtocol.MAX_LINE_BYTES)
        assertEquals(ok, LineReader(ByteArrayInputStream((ok + "\n").toByteArray())).readLine())
        assertThrows<LineReader.LineTooLong> { LineReader(ByteArrayInputStream((ok + "yy\n").toByteArray())).readLine() }
    }
}
