package com.claudesk.companion.speech

/**
 * How dictated segments join in a Prompt (pure, `JoiningTest`): one space between them, and none after a line break or in
 * an empty Prompt, before closing punctuation, or beside Chinese text, which is written without spaces (M5 WP8).
 */
object Joining {
    /** What is known about the end of a Prompt. */
    enum class Edge {
        /** Ordinary text, or unknown. */
        Text,

        /** A line break, or nothing at all. */
        Break,

        /** A Chinese character or full-width mark. */
        Wide,
    }

    fun edgeOf(text: String): Edge =
        when {
            text.endsWith('\n') -> Edge.Break
            text.isNotEmpty() && isWide(text.codePointBefore(text.length)) -> Edge.Wide
            else -> Edge.Text
        }

    fun join(
        edge: Edge,
        segment: String,
    ): String = if (edge != Edge.Text || segment.first() in CLOSING_MARKS || isWide(segment.codePointAt(0))) segment else " $segment"

    /** Chinese characters, CJK punctuation (，。「」…) and full-width forms. */
    fun isWide(cp: Int): Boolean =
        Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN || cp in 0x3000..0x303F || cp in 0xFF00..0xFFEF

    /** The marks that attach to the word before them; also what a segment's `marks=` count covers in the log. */
    const val CLOSING_MARKS = ".,;:?!"
}
