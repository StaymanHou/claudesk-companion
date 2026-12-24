package com.claudesk.companion.hid

import java.text.Normalizer

/**
 * Text → HID key strokes for a Mac on the **U.S. (ANSI)** layout (arch → "KeyMapper"). Pure.
 *
 * - Printable ASCII is one key, with Shift where the character needs it. `\n` is Return and `\t` is Tab
 *   (`\r\n` and a lone `\r` count as one `\n`).
 * - Other characters use the layout's Option layer: one ⌥ / ⌥⇧ key (`…` = ⌥;), or a dead key then the
 *   base letter (`é` = ⌥E then E, `É` = ⌥E then ⇧E). [OPTION] was read from the Mac's own layout data
 *   (`probes/m2wp4/option-table.swift --dump`, 2026-12-11), and `probes/m2wp4/check-option-table.sh`
 *   checks the whole map against that data again.
 * - Anything else (emoji, CJK, …) is untypable: [type] reports it in [TypeResult.Untypable] and types the
 *   rest. Nothing is dropped silently.
 *
 * Text is NFC-normalised first, so `e` + a combining acute arrives as `é`.
 */
object KeyMapper {
    /** The keys that type [codePoint], or null when the U.S. layout has no way to type it. */
    fun keys(codePoint: Int): List<HidItem.Key>? {
        if (codePoint < 0x80) return ascii(codePoint.toChar())?.let(::listOf)
        if (codePoint > 0xFFFF) return null
        return OPTION[codePoint.toChar()]
    }

    /** Every mappable character of [text] as keys, in order; untypable ones are listed, not typed. */
    fun type(text: CharSequence): TypeResult {
        val keys = mutableListOf<HidItem.Key>()
        val untypable = mutableListOf<String>()
        val normal =
            Normalizer
                .normalize(text, Normalizer.Form.NFC)
                .replace("\r\n", "\n")
                .replace('\r', '\n')
        var i = 0
        while (i < normal.length) {
            val cp = normal.codePointAt(i)
            val k = keys(cp)
            if (k != null) keys += k else untypable += String(Character.toChars(cp))
            i += Character.charCount(cp)
        }
        return if (untypable.isEmpty()) TypeResult.Typed(keys) else TypeResult.Untypable(keys, untypable)
    }

    /**
     * One **printable ASCII** character (U+0020–U+007E) as a packed key, `usage | mods << 8`, or [NO_KEY] for
     * anything else (control characters such as `\n` and `\t` included, so no Return or Tab can come out).
     * The unlock path's lookup (`unlock.UnlockKeys`): it allocates nothing, so no object holds a password key
     * that can't be zeroed.
     */
    fun packedPrintable(c: Char): Int = if (c in ' '..'~') packedAscii(c) else NO_KEY

    /** [packedPrintable]'s "no such key": never a packed key, since those are positive. */
    const val NO_KEY = -1

    /** Every printable character [keys] can type (no control characters): what the layout check verifies. */
    fun table(): Map<Char, List<HidItem.Key>> =
        buildMap {
            for (c in ' '..'~') put(c, listOf(requireNotNull(ascii(c))))
            putAll(OPTION)
        }

    private fun ascii(c: Char): HidItem.Key? {
        val packed = packedAscii(c)
        return if (packed == NO_KEY) null else HidItem.Key(packed and 0xFF, packed shr 8)
    }

    private fun packedAscii(c: Char): Int =
        when (c) {
            in 'a'..'z' -> Usage.letter(c)
            in 'A'..'Z' -> Usage.letter(c.lowercaseChar()) or SHIFT
            '\n' -> Usage.ENTER
            '\t' -> Usage.TAB
            else -> {
                val plain = PLAIN.indexOf(c)
                val shifted = SHIFTED.indexOf(c)
                when {
                    plain >= 0 -> OTHER_KEYS[plain]
                    shifted >= 0 -> OTHER_KEYS[shifted] or SHIFT
                    else -> NO_KEY
                }
            }
        }

    private const val SHIFT = HidDescriptor.MOD_SHIFT shl 8

    // The U.S. layout's non-letter keys: what each types plain and with Shift (same index), and its usage.
    private const val PLAIN = "1234567890 -=[]\\;'`,./"
    private const val SHIFTED = "!@#$%^&*() _+{}|:\"~<>?"
    private val OTHER_KEYS =
        intArrayOf(
            0x1E,
            0x1F,
            0x20,
            0x21,
            0x22,
            0x23,
            0x24,
            0x25,
            0x26,
            0x27, // 1 … 0
            Usage.SPACE,
            0x2D,
            0x2E,
            0x2F,
            0x30,
            0x31,
            0x33,
            0x34,
            0x35,
            0x36,
            0x37,
            0x38, // space … /
        )

    /** The unshifted key that types ASCII [base] (a letter, digit or punctuation key). */
    private fun key(base: Char): Int {
        val k = requireNotNull(ascii(base)) { "no key for $base" }
        require(k.mods == 0) { "$base needs Shift" }
        return k.usage
    }

    private fun opt(base: Char) = listOf(HidItem.Key(key(base), HidDescriptor.MOD_ALT))

    private fun optShift(base: Char) = listOf(HidItem.Key(key(base), HidDescriptor.MOD_ALT or HidDescriptor.MOD_SHIFT))

    /** A dead key (⌥ + [accent]), then the base [letter], shifted for upper case. */
    private fun dead(
        accent: Char,
        letter: Char,
        shift: Boolean = false,
    ) = listOf(
        HidItem.Key(key(accent), HidDescriptor.MOD_ALT),
        HidItem.Key(key(letter), if (shift) HidDescriptor.MOD_SHIFT else 0),
    )

    /**
     * The U.S. layout's Option layer, as the Mac's layout data reports it (2026-12-11). A character that a
     * single ⌥ / ⌥⇧ key types uses that key rather than a dead-key pair (`Î` = ⌥⇧D, not ⌥I then ⇧I).
     */
    private val OPTION: Map<Char, List<HidItem.Key>> =
        mapOf(
            '\u00A0' to opt(' '), // no-break space
            '¡' to opt('1'),
            '¢' to opt('4'),
            '£' to opt('3'),
            '¥' to opt('y'),
            '§' to opt('6'),
            '¨' to optShift('u'),
            '©' to opt('g'),
            'ª' to opt('9'),
            '«' to opt('\\'),
            '¬' to opt('l'),
            '®' to opt('r'),
            '¯' to optShift(','),
            '°' to optShift('8'),
            '±' to optShift('='),
            '´' to optShift('e'),
            'µ' to opt('m'),
            '¶' to opt('7'),
            '·' to optShift('9'),
            '¸' to optShift('z'),
            'º' to opt('0'),
            '»' to optShift('\\'),
            '¿' to optShift('/'),
            'À' to dead('`', 'a', shift = true),
            'Á' to optShift('y'),
            'Â' to optShift('m'),
            'Ã' to dead('n', 'a', shift = true),
            'Ä' to dead('u', 'a', shift = true),
            'Å' to optShift('a'),
            'Æ' to optShift('\''),
            'Ç' to optShift('c'),
            'È' to dead('`', 'e', shift = true),
            'É' to dead('e', 'e', shift = true),
            'Ê' to dead('i', 'e', shift = true),
            'Ë' to dead('u', 'e', shift = true),
            'Ì' to dead('`', 'i', shift = true),
            'Í' to optShift('s'),
            'Î' to optShift('d'),
            'Ï' to optShift('f'),
            'Ñ' to dead('n', 'n', shift = true),
            'Ò' to optShift('l'),
            'Ó' to optShift('h'),
            'Ô' to optShift('j'),
            'Õ' to dead('n', 'o', shift = true),
            'Ö' to dead('u', 'o', shift = true),
            'Ø' to optShift('o'),
            'Ù' to dead('`', 'u', shift = true),
            'Ú' to optShift(';'),
            'Û' to dead('i', 'u', shift = true),
            'Ü' to dead('u', 'u', shift = true),
            'ß' to opt('s'),
            'à' to dead('`', 'a'),
            'á' to dead('e', 'a'),
            'â' to dead('i', 'a'),
            'ã' to dead('n', 'a'),
            'ä' to dead('u', 'a'),
            'å' to opt('a'),
            'æ' to opt('\''),
            'ç' to opt('c'),
            'è' to dead('`', 'e'),
            'é' to dead('e', 'e'),
            'ê' to dead('i', 'e'),
            'ë' to dead('u', 'e'),
            'ì' to dead('`', 'i'),
            'í' to dead('e', 'i'),
            'î' to dead('i', 'i'),
            'ï' to dead('u', 'i'),
            'ñ' to dead('n', 'n'),
            'ò' to dead('`', 'o'),
            'ó' to dead('e', 'o'),
            'ô' to dead('i', 'o'),
            'õ' to dead('n', 'o'),
            'ö' to dead('u', 'o'),
            '÷' to opt('/'),
            'ø' to opt('o'),
            'ù' to dead('`', 'u'),
            'ú' to dead('e', 'u'),
            'û' to dead('i', 'u'),
            'ü' to dead('u', 'u'),
            'ÿ' to dead('u', 'y'),
            'ı' to optShift('b'),
            'Œ' to optShift('q'),
            'œ' to opt('q'),
            'Ÿ' to dead('u', 'y', shift = true),
            'ƒ' to opt('f'),
            'ˆ' to optShift('i'),
            'ˇ' to optShift('t'),
            '˘' to optShift('.'),
            '˙' to opt('h'),
            '˚' to opt('k'),
            '˛' to optShift('x'),
            '˜' to optShift('n'),
            '˝' to optShift('g'),
            'Ω' to opt('z'),
            'π' to opt('p'),
            '–' to opt('-'),
            '—' to optShift('-'),
            '‘' to opt(']'),
            '’' to optShift(']'),
            '‚' to optShift('0'),
            '“' to opt('['),
            '”' to optShift('['),
            '„' to optShift('w'),
            '†' to opt('t'),
            '‡' to optShift('7'),
            '•' to opt('8'),
            '…' to opt(';'),
            '‰' to optShift('r'),
            '‹' to optShift('3'),
            '›' to optShift('4'),
            '⁄' to optShift('1'),
            '€' to optShift('2'),
            '™' to opt('2'),
            '∂' to opt('d'),
            '∆' to opt('j'),
            '∏' to optShift('p'),
            '∑' to opt('w'),
            '√' to opt('v'),
            '∞' to opt('5'),
            '∫' to opt('b'),
            '≈' to opt('x'),
            '≠' to opt('='),
            '≤' to opt(','),
            '≥' to opt('.'),
            '◊' to optShift('v'),
            '\uF8FF' to optShift('k'), // Apple logo (private use)
            'ﬁ' to optShift('5'),
            'ﬂ' to optShift('6'),
        )
}

/** What typing a text gives: the keys to send, and any characters with no way to type them. */
sealed interface TypeResult {
    val keys: List<HidItem.Key>

    data class Typed(
        override val keys: List<HidItem.Key>,
    ) : TypeResult

    /** [keys] types everything else; [chars] (one string per character, in order) can't be typed. */
    data class Untypable(
        override val keys: List<HidItem.Key>,
        val chars: List<String>,
    ) : TypeResult
}

/** HID keyboard usages (HID Usage Tables, page 0x07) for keys named outside [KeyMapper]. */
object Usage {
    const val A = 0x04
    const val ENTER = 0x28
    const val ESCAPE = 0x29
    const val BACKSPACE = 0x2A
    const val TAB = 0x2B
    const val SPACE = 0x2C
    const val DELETE_FORWARD = 0x4C
    const val RIGHT = 0x4F
    const val LEFT = 0x50
    const val DOWN = 0x51
    const val UP = 0x52

    /** Usage of lower-case letter [c] (a–z). */
    fun letter(c: Char): Int {
        require(c in 'a'..'z') { "not a lower-case letter: $c" }
        return A + (c - 'a')
    }
}
