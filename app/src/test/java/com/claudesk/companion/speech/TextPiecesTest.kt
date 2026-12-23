package com.claudesk.companion.speech

import com.claudesk.companion.link.LinkProtocol
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `deliver_text` takes 16 KiB in UTF-8 bytes (protocol v1). */
class TextPiecesTest {
    @Test
    fun `text that fits is one piece, at the limit too`() {
        assertEquals(listOf("abc"), TextPieces.split("abc"))
        val full = "a".repeat(LinkProtocol.MAX_TEXT_BYTES)
        assertEquals(listOf(full), TextPieces.split(full))
    }

    @Test
    fun `longer text is cut at a character, every piece within the limit, and joins back`() {
        val zh = "中文".repeat(6_000) // 36,000 bytes
        val mixed = "x" + "🙂é中".repeat(4_000)
        for (t in listOf(zh, mixed)) {
            val p = TextPieces.split(t)
            assertTrue(p.size > 1)
            assertTrue(p.all { LinkProtocol.utf8Bytes(it) <= LinkProtocol.MAX_TEXT_BYTES })
            assertEquals(t, p.joinToString(""))
            assertTrue(p.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() }, "no character cut in half")
        }
        assertEquals(listOf("a中", "中b"), TextPieces.split("a中中b", maxBytes = 5), "bytes, not characters")
    }
}
