package com.claudesk.companion.hid

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * M4 WP1: the burst corpus (`probes/m4wp1/burst-corpus.txt`) the probe types on the Mac is long enough,
 * spans several lines and the whole Option layer, and [KeyMapper] can type every character of it, so a
 * burst diff can only fail on the link, never on the mapping.
 */
class BurstCorpusTest {
    private val corpus = File("../probes/m4wp1/burst-corpus.txt").readText()

    @Test
    fun `the corpus is at least 1,500 characters over several lines`() {
        assertTrue(corpus.length >= 1_500, "only ${corpus.length} characters")
        assertTrue(corpus.lines().size >= 8, "only ${corpus.lines().size} lines")
    }

    @Test
    fun `the corpus holds every single-code-point character of the Mac's Option layer`() {
        val option =
            File("../probes/m2wp4/us-option-layer.tsv")
                .readLines()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .map { it.split('\t') }
                .filter { it[3].split(' ').size == 1 }
                .map { it[2] }
        val missing = option.filterNot { corpus.contains(it) }
        assertTrue(missing.isEmpty(), "missing: $missing")
    }

    @Test
    fun `KeyMapper types all of it`() {
        assertIs<TypeResult.Typed>(KeyMapper.type(corpus))
    }
}
