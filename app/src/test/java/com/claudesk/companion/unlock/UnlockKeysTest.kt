package com.claudesk.companion.unlock

import com.claudesk.companion.hid.HidDescriptor
import com.claudesk.companion.hid.Usage
import com.claudesk.companion.secrets.PasswordRule
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Stored-password condition 5: nothing the password can contain types Return, Tab, Escape or any non-character key. */
class UnlockKeysTest {
    // Letters a–z (0x04–0x1D), digits 1–0 (0x1E–0x27), Space (0x2C), and the punctuation keys - = [ ] \ ; ' ` , . /
    private val characterKeys = (0x04..0x27).toSet() + 0x2C + (0x2D..0x38).toSet() - 0x32

    @Test
    fun `each of the 95 printable ASCII characters is one character key, with at most Shift`() {
        val all = (' '..'~').toList()
        assertEquals(95, all.size)
        for (c in all) {
            val keys = assertIs<UnlockKeysResult.Keys>(UnlockKeys.from(charArrayOf(c)), "U+%04X".format(c.code)).keys
            assertEquals(1, keys.size)
            val usage = keys[0] and 0xFF
            val mods = keys[0] shr 8
            assertTrue(usage in characterKeys, "U+%04X maps to usage 0x%02X".format(c.code, usage))
            assertTrue(usage != Usage.ENTER && usage != Usage.TAB && usage != Usage.ESCAPE && usage != Usage.BACKSPACE)
            assertTrue(mods == 0 || mods == HidDescriptor.MOD_SHIFT, "U+%04X has mods 0x%02X".format(c.code, mods))
        }
    }

    @Test
    fun `a dummy password maps in order, Shift only where the character needs it`() {
        val keys = assertIs<UnlockKeysResult.Keys>(UnlockKeys.from("aB1!".toCharArray())).keys
        assertEquals(listOf(Usage.letter('a'), Usage.letter('b'), 0x1E, 0x1E), keys.map { it and 0xFF })
        assertEquals(listOf(0, HidDescriptor.MOD_SHIFT, 0, HidDescriptor.MOD_SHIFT), keys.map { it shr 8 })
    }

    @Test
    fun `control characters, DEL, non-ASCII and emoji are refused by position, never echoed`() {
        val cases =
            mapOf(
                "ab\nc" to PasswordRule.Verdict.ControlCharacter(2),
                "a\rb" to PasswordRule.Verdict.ControlCharacter(1),
                "\tab" to PasswordRule.Verdict.ControlCharacter(0),
                "ab\u007F" to PasswordRule.Verdict.ControlCharacter(2),
                "café" to PasswordRule.Verdict.NotAscii(3),
                "a😀" to PasswordRule.Verdict.NotAscii(1),
            )
        for ((pw, verdict) in cases) {
            val r = UnlockKeys.from(pw.toCharArray())
            assertEquals(UnlockKeysResult.Refused(verdict), r)
            assertFalse(r.toString().contains(pw), "the refusal never carries the password")
        }
    }

    @Test
    fun `empty and too long are refused`() {
        assertEquals(UnlockKeysResult.Refused(PasswordRule.Verdict.Empty), UnlockKeys.from(CharArray(0)))
        assertIs<UnlockKeysResult.Refused>(UnlockKeys.from(CharArray(PasswordRule.MAX_LENGTH + 1) { 'a' }))
        assertIs<UnlockKeysResult.Keys>(UnlockKeys.from(CharArray(PasswordRule.MAX_LENGTH) { 'a' }))
    }

    @Test
    fun `the keys' toString is a count only`() {
        assertEquals("Keys(3)", UnlockKeys.from("abc".toCharArray()).toString())
    }
}
