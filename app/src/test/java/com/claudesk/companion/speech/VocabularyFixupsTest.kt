package com.claudesk.companion.speech

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class VocabularyFixupsTest {
    private fun fix(s: String) = VocabularyFixups.apply(s)

    @Test
    fun `every fixup in the starting list replaces its heard form mid-sentence`() {
        for (f in VocabularyFixups.LIST) {
            assertEquals("check the ${f.term} now", fix("check the ${f.heard} now"), f.heard)
        }
    }

    @Test
    fun `the starting list is probes md's, product terms only`() {
        assertEquals(
            setOf("logcat", "Tailscale", "trackpoint", "FileVault", "keystore", "Claudesk", "handoff", "adb"),
            VocabularyFixups.LIST.map { it.term }.toSet(),
        )
        assertEquals(16, VocabularyFixups.LIST.size)
    }

    @Test
    fun `matching ignores case and keeps the term's own casing`() {
        assertEquals("open Tailscale and FileVault", fix("open TAIL SCALE and File Vault"))
        assertEquals("read the logcat", fix("read the log CUT"))
    }

    @Test
    fun `a capitalized heard form, as at a sentence start, capitalizes a lowercase term`() {
        assertEquals("Logcat shows it. Trackpoint too.", fix("Log cut shows it. Track point too."))
        assertEquals("Claudesk is up", fix("Cloud desk is up"))
    }

    @Test
    fun `only whole words match`() {
        assertEquals("the tail scales are fine", fix("the tail scales are fine"))
        assertEquals("a tvs and catalog cutters", fix("a tvs and catalog cutters"))
        assertEquals("handoffs, hand offs", fix("handoffs, hand offs"))
        assertEquals("data tv", fix("data tv"))
    }

    @Test
    fun `words may be split by any whitespace and punctuation ends a word`() {
        assertEquals("use Tailscale.", fix("use tail  scale."))
        assertEquals("FileVault, then keystore", fix("file\nvault, then key store"))
    }

    @Test
    fun `the longer heard form wins over one it contains`() {
        assertEquals("the FileVault screen", fix("the profile vault screen"))
    }

    @Test
    fun `real words the recognizer puts in a term's place are left alone`() {
        val s = "it closes the keystone ad at the end of the day"
        assertEquals(s, fix(s))
    }

    @Test
    fun `applyCounting reports how many replacements it made`() {
        assertEquals("adb, adb and Tailscale" to 3, VocabularyFixups.applyCounting("a tv, a tv and tail scale"))
        assertEquals("plain" to 0, VocabularyFixups.applyCounting("plain"))
    }

    @Test
    fun `several fixups in one segment and none at all`() {
        assertEquals("adb then logcat over Tailscale", fix("a tv then logcut over tail scale"))
        assertEquals("", fix(""))
        assertEquals("nothing to fix here", fix("nothing to fix here"))
    }

    @Test
    fun `fixups still match next to the recognizer's punctuation (M4 WP9 formatting)`() {
        assertEquals(
            "Check the logcat. Then the FileVault, please.",
            VocabularyFixups.apply("Check the log cut. Then the file vault, please."),
        )
        assertEquals("Logcat, then Tailscale?", VocabularyFixups.apply("Log cut, then tail scale?"))
    }
}
