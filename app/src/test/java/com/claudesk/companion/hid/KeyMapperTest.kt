package com.claudesk.companion.hid

import com.claudesk.companion.hid.HidDescriptor.MOD_ALT
import com.claudesk.companion.hid.HidDescriptor.MOD_SHIFT
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeyMapperTest {
    /** The repository root, set in app/build.gradle.kts. */
    private val repo = File(requireNotNull(System.getProperty("companion.repoRoot")))

    private fun key(
        usage: Int,
        mods: Int = 0,
    ) = HidItem.Key(usage, mods)

    // An independent statement of the U.S. ANSI keyboard: the HID usage table's key order from 0x04
    // (a–z, 1–0, Return, Esc, Backspace, Tab, Space, - = [ ] \ (non-US #) ; ' ` , . /), with what each
    // key types plain and shifted. '\u0000' marks keys that type nothing printable.
    private val plain = "abcdefghijklmnopqrstuvwxyz1234567890\u0000\u0000\u0000\u0000 -=[]\\\u0000;'`,./"
    private val shifted = "ABCDEFGHIJKLMNOPQRSTUVWXYZ!@#$%^&*()\u0000\u0000\u0000\u0000\u0000_+{}|\u0000:\"~<>?"

    private fun expectedAscii(c: Char): HidItem.Key {
        val p = plain.indexOf(c)
        if (p >= 0) return key(0x04 + p)
        val s = shifted.indexOf(c)
        require(s >= 0) { "not printable ASCII: $c" }
        return key(0x04 + s, MOD_SHIFT)
    }

    @TestFactory
    fun `every printable ASCII character is one key, shifted where the US layout needs it`(): List<DynamicTest> =
        (' '..'~').map { c ->
            dynamicTest("'$c'") { assertEquals(listOf(expectedAscii(c)), KeyMapper.keys(c.code)) }
        }

    @Test
    fun `newline is Return and tab is Tab`() {
        assertEquals(listOf(key(Usage.ENTER)), KeyMapper.keys('\n'.code))
        assertEquals(listOf(key(Usage.TAB)), KeyMapper.keys('\t'.code))
    }

    @Test
    fun `CRLF and a lone CR each type one Return`() {
        assertEquals(TypeResult.Typed(List(2) { key(Usage.ENTER) }), KeyMapper.type("\r\n\r"))
    }

    @Test
    fun `other control characters are untypable`() {
        assertNull(KeyMapper.keys(0x1B))
        assertNull(KeyMapper.keys(0x7F))
    }

    private val e = Usage.letter('e')
    private val n = Usage.letter('n')
    private val u = Usage.letter('u')
    private val i = Usage.letter('i')
    private val grave = 0x35

    // The arch's Option-sequence rows (arch → "KeyMapper"), pinned key by key. The full table is checked
    // against the Mac's layout data by probes/m2wp4/check-option-table.sh.
    private val pinned: Map<Char, List<HidItem.Key>> =
        mapOf(
            'é' to listOf(key(e, MOD_ALT), key(e)),
            'É' to listOf(key(e, MOD_ALT), key(e, MOD_SHIFT)),
            'á' to listOf(key(e, MOD_ALT), key(Usage.letter('a'))),
            'ñ' to listOf(key(n, MOD_ALT), key(n)),
            'Ñ' to listOf(key(n, MOD_ALT), key(n, MOD_SHIFT)),
            'ã' to listOf(key(n, MOD_ALT), key(Usage.letter('a'))),
            'ü' to listOf(key(u, MOD_ALT), key(u)),
            'Ü' to listOf(key(u, MOD_ALT), key(u, MOD_SHIFT)),
            'ÿ' to listOf(key(u, MOD_ALT), key(Usage.letter('y'))),
            'è' to listOf(key(grave, MOD_ALT), key(e)),
            'À' to listOf(key(grave, MOD_ALT), key(Usage.letter('a'), MOD_SHIFT)),
            'ê' to listOf(key(i, MOD_ALT), key(e)),
            'ô' to listOf(key(i, MOD_ALT), key(Usage.letter('o'))),
            'Î' to listOf(key(Usage.letter('d'), MOD_ALT or MOD_SHIFT)),
            '—' to listOf(key(0x2D, MOD_ALT or MOD_SHIFT)),
            '–' to listOf(key(0x2D, MOD_ALT)),
            '“' to listOf(key(0x2F, MOD_ALT)),
            '”' to listOf(key(0x2F, MOD_ALT or MOD_SHIFT)),
            '‘' to listOf(key(0x30, MOD_ALT)),
            '’' to listOf(key(0x30, MOD_ALT or MOD_SHIFT)),
            '…' to listOf(key(0x33, MOD_ALT)),
            'ç' to listOf(key(Usage.letter('c'), MOD_ALT)),
            '€' to listOf(key(0x1F, MOD_ALT or MOD_SHIFT)),
            '•' to listOf(key(0x25, MOD_ALT)),
        )

    @TestFactory
    fun `the Option-sequence rows type their characters`(): List<DynamicTest> =
        pinned.map { (c, keys) -> dynamicTest("$c") { assertEquals(keys, KeyMapper.keys(c.code)) } }

    /**
     * The Mac's own U.S. Option layer (golden data from `probes/m2wp4/option-table.swift --dump`, checked
     * in): character → every key sequence that types it. Only single-code-point results count (⌥E then J
     * gives j + a combining accent), and dead key + Space (a spacing accent) is left out.
     */
    private val macLayer: Map<Char, List<String>> by lazy {
        repo
            .resolve("probes/m2wp4/us-option-layer.tsv")
            .readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t') }
            .filter { cols -> cols[3].split(' ').size == 1 && !(cols[0] == "dead" && cols[1].endsWith(":2c")) }
            .groupBy({ cols -> cols[3].removePrefix("U+").toInt(16).toChar() }, { cols -> cols[1] })
            .filterKeys { it.code >= 0x80 }
    }

    private fun steps(keys: List<HidItem.Key>) = keys.joinToString(",") { "%02x:%02x".format(it.mods, it.usage) }

    @TestFactory
    fun `every Option-layer row types its character on the Mac's layout, with the fewest keys`(): List<DynamicTest> =
        KeyMapper.table().filterKeys { it.code >= 0x80 }.map { (c, keys) ->
            dynamicTest("$c U+%04X".format(c.code)) {
                val mac = macLayer[c] ?: error("$c is not in the Mac's Option layer")
                assertTrue(steps(keys) in mac, "$c: ${steps(keys)} is not one of the Mac's ways: $mac")
                assertEquals(mac.minOf { it.split(',').size }, keys.size, "$c: a shorter sequence exists: $mac")
            }
        }

    @Test
    fun `every character the Mac's Option layer types is in the table`() {
        val missing = macLayer.keys - KeyMapper.table().keys
        assertTrue(missing.isEmpty(), "Option-layer characters KeyMapper can't type: $missing")
    }

    @Test
    fun `every Option-layer entry starts with an Option key and has at most one more, plain or shifted`() {
        val option = KeyMapper.table().filterKeys { it.code >= 0x80 }
        assertTrue(option.size > 100, "the U.S. Option layer has ~120 characters; got ${option.size}")
        for ((c, keys) in option) {
            assertTrue(keys.first().mods and MOD_ALT != 0, "$c: first key without ⌥")
            assertTrue(keys.size <= 2, "$c: ${keys.size} keys")
            if (keys.size == 2) assertTrue(keys[1].mods and MOD_ALT == 0, "$c: dead key followed by another ⌥ key")
        }
    }

    @Test
    fun `text types in order, and untypable characters are listed without stopping the rest`() {
        val r = KeyMapper.type("a🙂b")
        assertEquals(TypeResult.Untypable(listOf(key(Usage.letter('a')), key(Usage.letter('b'))), listOf("🙂")), r)
    }

    @Test
    fun `untypable characters are reported one per character, in order, repeats included`() {
        val r = KeyMapper.type("日本🙂🙂") as TypeResult.Untypable
        assertEquals(emptyList(), r.keys)
        assertEquals(listOf("日", "本", "🙂", "🙂"), r.chars)
    }

    @Test
    fun `a decomposed accent is normalised first, so it types like the composed character`() {
        assertEquals(KeyMapper.type("é"), KeyMapper.type("é"))
    }

    @Test
    fun `fully typable text is Typed`() {
        assertEquals(TypeResult.Typed(pinned.getValue('é') + listOf(key(0x2C))), KeyMapper.type("é "))
    }

    /**
     * Writes the whole map for probes/m2wp4/check-option-table.sh, which checks every row against the
     * Mac's own U.S. layout data (UCKeyTranslate). Lines: `<code point hex>\t<mods>:<usage>,…`.
     */
    @Test
    fun `exports the key map for the layout check`() {
        val out = repo.resolve("app/build/keymap/keymap.tsv")
        checkNotNull(out.parentFile).mkdirs()
        val lines =
            KeyMapper.table().entries.sortedBy { it.key }.map { (c, keys) ->
                "%04x\t".format(c.code) + keys.joinToString(",") { "%02x:%02x".format(it.mods, it.usage) }
            }
        out.writeText(lines.joinToString("\n", postfix = "\n"))
        assertEquals(KeyMapper.table().size, out.readLines().size)
    }
}
