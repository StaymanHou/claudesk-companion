package com.claudesk.companion.companion

/**
 * The usage record (M4 WP3 spec AC 11–12): how many times each Companion key was pressed, kept so WP6's
 * dogfood day can say which keys earned their place and which were never touched. Pure; the counts live in
 * DataStore (`CompanionSettings.usage`), and [CompanionController] counts only presses that went out.
 */
data class UsageCounts(
    val counts: Map<String, Int> = emptyMap(),
) {
    fun count(name: String): Int = counts[name] ?: 0

    operator fun plus(name: String): UsageCounts = UsageCounts(counts + (name to count(name) + 1))

    /** Every name in [names] with its count, zeros included ("never touched" is the point). */
    fun rows(names: List<String> = UsageNames.all()): List<Pair<String, Int>> = names.map { it to count(it) }

    fun total(names: List<String> = UsageNames.all()): Int = names.sumOf { count(it) }

    /** What Copy puts on the clipboard: one `name count` line per key, in screen order, zeros included. */
    fun copyText(names: List<String> = UsageNames.all()): String = rows(names).joinToString("\n") { (n, c) -> "$n $c" }
}

/** The names the usage record lists, in the Companion screen's order. */
object UsageNames {
    const val DICTATE = "dictate"
    const val SEND = "send"
    const val SEND_SHORT = "sendShort"

    /** A swipe up while dictating (M4 WP9): stop, then send once the last words typed. Its ⌘↵ counts as [SEND]. */
    const val DICTATE_SEND = "dictateSend"
    const val SCROLL = "scroll"

    /** The shortcut row, the agent tiles, New workspace, Focus Claudesk, Clear and Restore: the sheet's first column. */
    fun top(): List<String> =
        (CompanionKey.SHORTCUT_ROW_LAYOUT + CompanionKey.TILES + CompanionKey.FocusClaudesk + CompanionKey.Clear + CompanionKey.Restore)
            .map { it.usageName }

    /** What the sheet shows for [name]: a short reply's own words, which its number alone wouldn't tell. */
    fun label(name: String): String = CompanionKey.entries.firstOrNull { it in PHRASES && it.usageName == name }?.cap ?: name

    private val PHRASES = CompanionKey.PHRASE_ROW_1 + CompanionKey.PHRASE_ROW_2

    /**
     * The strip (while it's on), the typing keys, the short replies, the arrows (as laid out: ←, ↑, ↓, →) and the Dictate/Send
     * key: the sheet's second column. `dictate` stays 0 until WP5 builds dictation.
     */
    fun bottom(scrollStrip: Boolean = CompanionTuning.SCROLL_STRIP): List<String> =
        (if (scrollStrip) listOf(SCROLL) else emptyList()) +
            (CompanionKey.TOKEN_ROW_1 + CompanionKey.TOKEN_ROW_2 + CompanionKey.Enter + PHRASES + CompanionKey.ARROW_ROW).map {
                it.usageName
            } +
            listOf(DICTATE, SEND, DICTATE_SEND, SEND_SHORT)

    fun all(scrollStrip: Boolean = CompanionTuning.SCROLL_STRIP): List<String> = top() + bottom(scrollStrip)
}
