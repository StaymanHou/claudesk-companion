package com.claudesk.companion.secrets

import com.claudesk.companion.secrets.PasswordRule.Verdict
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PasswordRuleTest {
    private fun chars(vararg c: Char) = charArrayOf(*c)

    @Test
    fun `all 95 printable ASCII characters are accepted, in one password`() {
        val all = CharArray(95) { (0x20 + it).toChar() }
        assertEquals(Verdict.Ok, PasswordRule.check(all))
        assertTrue(PasswordRule.accepts(all))
    }

    @Test
    fun `every control character is refused with its index, incl newline, return, tab and delete`() {
        val controls = (0x00..0x1F).map { it.toChar() } + '\u007F'
        for (c in controls) {
            assertEquals(
                Verdict.ControlCharacter(2),
                PasswordRule.check(chars('a', 'b', c, 'd')),
                "U+%04X".format(c.code),
            )
        }
        assertEquals(Verdict.ControlCharacter(0), PasswordRule.check(chars('\n')))
        assertEquals(Verdict.ControlCharacter(1), PasswordRule.check(chars('x', '\r')))
        assertEquals(Verdict.ControlCharacter(1), PasswordRule.check(chars('x', '\t', 'y')))
    }

    @Test
    fun `a non-ASCII letter is refused`() {
        assertEquals(Verdict.NotAscii(1), PasswordRule.check(chars('p', 'é', 's')))
        assertEquals(Verdict.NotAscii(0), PasswordRule.check(chars(' ')))
    }

    @Test
    fun `an emoji (a surrogate pair) is refused at its first half`() {
        val pw = "ab🙂".toCharArray() // a dummy, not a password
        assertEquals(Verdict.NotAscii(2), PasswordRule.check(pw))
    }

    @Test
    fun `empty is refused`() {
        assertEquals(Verdict.Empty, PasswordRule.check(CharArray(0)))
        assertFalse(PasswordRule.accepts(CharArray(0)))
    }

    @Test
    fun `128 characters are accepted and 129 refused`() {
        assertEquals(Verdict.Ok, PasswordRule.check(CharArray(128) { 'a' }))
        assertEquals(Verdict.TooLong(128), PasswordRule.check(CharArray(129) { 'a' }))
    }

    @Test
    fun `the first problem wins`() {
        assertEquals(Verdict.ControlCharacter(1), PasswordRule.check(chars('a', '\n', 'é')))
        assertEquals(Verdict.NotAscii(1), PasswordRule.check(chars('a', 'é', '\n')))
        assertEquals(Verdict.TooLong(128), PasswordRule.check(CharArray(200) { '\n' }))
    }

    @Test
    fun `verdicts name an index, never the character`() {
        val text = PasswordRule.check(chars('s', 'e', 'c', '\t')).toString()
        assertFalse(text.contains("sec"), text)
        assertEquals("ControlCharacter(index=3)", text)
    }

    @Test
    fun `the CharSequence check gives the same verdicts as the CharArray one`() {
        val samples =
            listOf("", "ok-Pw 1!", "tab\there", "line\nbreak", "café", "x".repeat(129), "\u007F", " ~")
        for (s in samples) assertEquals(PasswordRule.check(s.toCharArray()), PasswordRule.check(s as CharSequence), s)
    }
}
