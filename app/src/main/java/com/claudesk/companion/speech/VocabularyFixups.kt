package com.claudesk.companion.speech

/**
 * The phone-side fix-up map for product terms the recognizer mishears (M4 WP5; arch → `VocabularyFixups`),
 * applied to each committed segment before it is typed. The starting list is `probes.md` §M4 WP2's: multi-word
 * or unambiguous forms only. Real words the recognizer sometimes puts in a term's place ("closes", "keystone",
 * "ad", "end of") are left alone, because rewriting them would corrupt ordinary speech; the operator corrects
 * those by dictating.
 *
 * Matching is whole-word and case-insensitive, and words may be separated by any whitespace. The replacement
 * keeps the term's own casing (Tailscale, FileVault, logcat), except that when the recognizer capitalized the
 * heard form (it does so at a sentence start) a lowercase term is capitalized too ("Log cut" → "Logcat").
 * Pure; a constant list in v1.
 */
object VocabularyFixups {
    /** One mishearing ([heard], lowercase words) and the term it stands for. */
    data class Fixup(
        val heard: String,
        val term: String,
    )

    val LIST: List<Fixup> =
        listOf(
            Fixup("log cut", "logcat"),
            Fixup("logcut", "logcat"),
            Fixup("log code", "logcat"),
            Fixup("log cart", "logcat"),
            Fixup("tail scale", "Tailscale"),
            Fixup("track point", "trackpoint"),
            Fixup("file vault", "FileVault"),
            Fixup("file world", "FileVault"),
            Fixup("profile vault", "FileVault"),
            Fixup("profile world", "FileVault"),
            Fixup("key store", "keystore"),
            Fixup("cloud desk", "Claudesk"),
            Fixup("claude desk", "Claudesk"),
            Fixup("clone disk", "Claudesk"),
            Fixup("hand off", "handoff"),
            Fixup("a tv", "adb"),
        )

    // Longest heard form first, so a longer phrase wins over one it contains.
    private val patterns: List<Pair<Regex, String>> =
        LIST.sortedByDescending { it.heard.length }.map { f ->
            val words = f.heard.split(' ').joinToString("\\s+") { Regex.escape(it) }
            Regex("(?<![\\p{L}\\p{N}'’])$words(?![\\p{L}\\p{N}'’])", RegexOption.IGNORE_CASE) to f.term
        }

    /** [segment] with every known mishearing replaced by its term. */
    fun apply(segment: String): String = applyCounting(segment).first

    /** [apply], plus how many replacements it made (a count the log may carry; the text never). */
    fun applyCounting(segment: String): Pair<String, Int> {
        var n = 0
        val fixed =
            patterns.fold(segment) { text, (regex, term) ->
                regex.replace(text) { m ->
                    n++
                    if (m.value.first().isUpperCase() && term.first().isLowerCase()) term.replaceFirstChar { it.uppercaseChar() } else term
                }
            }
        return fixed to n
    }
}
