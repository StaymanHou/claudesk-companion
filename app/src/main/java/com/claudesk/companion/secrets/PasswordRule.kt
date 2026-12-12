package com.claudesk.companion.secrets

/**
 * Which Mac passwords the vault accepts (arch → Milestone 3 design detail → Unlocker): **printable ASCII
 * only**, U+0020–U+007E, 1–[MAX_LENGTH] characters.
 *
 * Why: `KeyMapper` turns `\n` and `\r` into Return and `\t` into Tab, so a control character in the stored
 * password could press Enter on the Mac, breaking stored-password condition 5 ("never followed by an
 * automatic Enter"). M1 proved ASCII faithful at the FileVault screen, and that screen falls back to the
 * U.S. layout, so Option sequences there are unproven and not needed.
 *
 * Pure. It never builds a `String` from the password, and a [Verdict] names an index, never a character.
 */
object PasswordRule {
    const val MAX_LENGTH = 128
    private const val FIRST_PRINTABLE = ' '
    private const val LAST_PRINTABLE = '~'
    private const val DELETE = '\u007F'

    sealed interface Verdict {
        data object Ok : Verdict

        data object Empty : Verdict

        data class TooLong(
            val max: Int = MAX_LENGTH,
        ) : Verdict

        /** A control character (U+0000–U+001F or U+007F, incl. newline and tab) at [index]. */
        data class ControlCharacter(
            val index: Int,
        ) : Verdict

        /** A character outside ASCII (an accented letter, an emoji's surrogate, …) at [index]. */
        data class NotAscii(
            val index: Int,
        ) : Verdict
    }

    /** The first problem wins: emptiness and length before characters, then the first bad character. */
    fun check(password: CharArray): Verdict {
        if (password.isEmpty()) return Verdict.Empty
        if (password.size > MAX_LENGTH) return Verdict.TooLong()
        for (i in password.indices) {
            val c = password[i]
            when {
                c < FIRST_PRINTABLE || c == DELETE -> return Verdict.ControlCharacter(i)
                c > LAST_PRINTABLE -> return Verdict.NotAscii(i)
            }
        }
        return Verdict.Ok
    }

    fun accepts(password: CharArray): Boolean = check(password) == Verdict.Ok
}
