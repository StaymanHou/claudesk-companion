package com.claudesk.companion.unlock

import com.claudesk.companion.hid.KeyMapper
import com.claudesk.companion.secrets.PasswordRule

/** The password as packed keys for a `HidItem.Secret`, or why it can't be typed. */
sealed interface UnlockKeysResult {
    /** One packed key (`usage | mods << 8`) per character. Not a data class: its [toString] names a count only. */
    class Keys(
        val keys: IntArray,
    ) : UnlockKeysResult {
        override fun toString() = "Keys(${keys.size})"
    }

    /** [PasswordRule] refused it (a position, never the character): nothing to type. */
    data class Refused(
        val verdict: PasswordRule.Verdict,
    ) : UnlockKeysResult
}

/**
 * Password → keys for the Unlock key (M3 WP4; arch → Unlocker → `UnlockKeys`; stored-password condition 5).
 * Pure. It refuses anything [PasswordRule] refuses, before mapping a single key, so only printable ASCII
 * gets through and no Return, Tab or Escape can come from the password itself: the Unlock key never
 * submits anything. The caller still owns [from]'s input and zeroes it; the returned array is the
 * `HidItem.Secret`'s to zero.
 */
object UnlockKeys {
    fun from(password: CharArray): UnlockKeysResult {
        val verdict = PasswordRule.check(password)
        if (verdict != PasswordRule.Verdict.Ok) return UnlockKeysResult.Refused(verdict)
        val keys = IntArray(password.size)
        for (i in password.indices) {
            // Unreachable after the rule: kept so a gap between the rule and the mapper refuses, never skips.
            val k = KeyMapper.packedPrintable(password[i])
            if (k == KeyMapper.NO_KEY) {
                keys.fill(0)
                return UnlockKeysResult.Refused(PasswordRule.Verdict.ControlCharacter(i))
            }
            keys[i] = k
        }
        return UnlockKeysResult.Keys(keys)
    }
}
