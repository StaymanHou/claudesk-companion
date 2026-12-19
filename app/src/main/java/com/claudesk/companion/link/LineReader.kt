package com.claudesk.companion.link

import java.io.IOException
import java.io.InputStream

/**
 * Newline-delimited UTF-8 lines off a stream, at most [maxBytes] a line (Claudesk closes on a longer one, and so does
 * the phone). Pure over any [InputStream] (`LineReaderTest`). Returns null at end of stream; a trailing `\r` is
 * dropped; a partial last line without `\n` at end of stream is discarded (the connection broke mid-line).
 */
class LineReader(
    private val input: InputStream,
    private val maxBytes: Int = LinkProtocol.MAX_LINE_BYTES,
) {
    class LineTooLong : IOException("line over the limit")

    private val buf = ByteArray(8192)
    private var pos = 0
    private var end = 0
    private var line = ByteArray(1024)

    /** The next line, or null at end of stream. Throws [LineTooLong] past [maxBytes], or the stream's IOException. */
    fun readLine(): String? {
        var n = 0
        while (true) {
            if (pos == end) {
                end = input.read(buf)
                pos = 0
                if (end <= 0) {
                    end = 0
                    return null
                }
            }
            val b = buf[pos++]
            if (b == NL) {
                val len = if (n > 0 && line[n - 1] == CR) n - 1 else n
                return String(line, 0, len, Charsets.UTF_8)
            }
            if (n == maxBytes) throw LineTooLong()
            if (n == line.size) line = line.copyOf(minOf(line.size * 2, maxBytes))
            line[n++] = b
        }
    }

    private companion object {
        const val NL = '\n'.code.toByte()
        const val CR = '\r'.code.toByte()
    }
}
