package com.claudesk.companion.speech

import com.claudesk.companion.link.LinkProtocol

/** What became of one piece of dictated text (M5 WP8). */
enum class Delivery {
    /** Claudesk answered `ok`: it is in that workspace's Prompt. */
    Delivered,

    /** It never went out, or Claudesk refused it: nothing arrived. */
    NotSent,

    /** It went out and no clear answer came (the link dropped, a timeout): it may have arrived. Never resent. */
    Unconfirmed,
}

/** Delivers one piece of text to a workspace's Prompt and reports its [Delivery] once (on the session's thread, or synchronously). */
fun interface TextSink {
    fun deliver(
        workspaceId: String,
        text: String,
        onResult: (Delivery) -> Unit,
    )
}

/**
 * Splits text into pieces of at most [maxBytes] UTF-8 bytes, never inside a character, that join back to it: protocol
 * v1 takes 16 KiB per `deliver_text`, in bytes (a Chinese character is 3). Pure.
 */
object TextPieces {
    fun split(
        text: String,
        maxBytes: Int = LinkProtocol.MAX_TEXT_BYTES,
    ): List<String> {
        require(maxBytes >= 4) { "a character can take 4 bytes" }
        if (LinkProtocol.utf8Bytes(text) <= maxBytes) return listOf(text)
        val out = mutableListOf<String>()
        var start = 0
        var bytes = 0
        var i = 0
        while (i < text.length) {
            val end = text.offsetByCodePoints(i, 1)
            val n = LinkProtocol.utf8Bytes(text.substring(i, end))
            if (bytes + n > maxBytes) {
                out += text.substring(start, i)
                start = i
                bytes = 0
            }
            bytes += n
            i = end
        }
        out += text.substring(start)
        return out
    }
}
