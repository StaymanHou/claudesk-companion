package com.claudesk.companion.debugprobe

import com.claudesk.companion.hid.HidDescriptor
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.Usage

/**
 * M4 WP1 (debug builds only, pure): the chord vocabulary `probes/m4wp1/drive-focus.sh` may send to Claudesk.
 * A spec is comma-separated tokens, e.g. `D,w150,O`:
 *
 * - `O` `D` `T` `E` → ⌘⇧O (Prompt), ⌘⇧D (Diff), ⌘⇧T (Terminal), ⌘⇧E (Editor);
 * - `agent1`…`agent9` → ⌘⇧1…⌘⇧9 (promote filmstrip tile N);
 * - `w<ms>` → a queue wait of 1–[MAX_WAIT_MS] ms;
 * - `selall` → ⌘A and `bksp` → ⌫: clearing the scratch Prompt draft, which the driver sends only after the
 *   accessibility tree shows the Prompt editor has focus.
 *
 * Anything else is refused, the whole spec with it: above all ⌘↵ and ⇧⌘↵ (they send a staged prompt to
 * Claude Code) and Return. This allow-list covers **chords only**. [HidProbeActivity] still sends Return in two
 * other places: the marker's optional Return (`probeReturn`), which the driver sends only after the
 * accessibility tree shows the Prompt editor focused; and one Return per newline of a `probeTextB64` burst
 * (KeyMapper maps `\n` to Enter), which the driver sends only into a scratch TextEdit document behind
 * `mac_guard`. The activity itself doesn't refuse either one; the driver's guards do.
 */
object ProbeChordSpec {
    const val MAX_WAIT_MS = 2_000L
    const val MAX_TOKENS = 12

    private const val CMD_SHIFT = HidDescriptor.MOD_GUI or HidDescriptor.MOD_SHIFT
    private val PANELS = mapOf("O" to 'o', "D" to 'd', "T" to 't', "E" to 'e')
    private val AGENT = Regex("agent([1-9])")
    private val WAIT = Regex("w([0-9]{1,4})")

    /** Usage of digit 1–9 (HID: 1 is 0x1E … 9 is 0x26). */
    private fun digit(n: Int) = 0x1E + (n - 1)

    sealed interface Parsed {
        data class Ok(
            val items: List<HidItem>,
            /** The tokens as names for the log (`D,w150,O`): key names only, never text. */
            val names: List<String>,
        ) : Parsed

        data class Refused(
            val reason: String,
        ) : Parsed
    }

    fun parse(spec: String?): Parsed {
        val tokens = spec?.split(',')?.map { it.trim() }.orEmpty()
        if (tokens.isEmpty() || tokens.any { it.isEmpty() }) return Parsed.Refused("empty token")
        if (tokens.size > MAX_TOKENS) return Parsed.Refused("more than $MAX_TOKENS tokens")
        val items = mutableListOf<HidItem>()
        for (t in tokens) {
            val panel = PANELS[t]
            val agent = AGENT.matchEntire(t)
            val wait = WAIT.matchEntire(t)
            items +=
                when {
                    panel != null -> HidItem.Chord(CMD_SHIFT, Usage.letter(panel))
                    t == "selall" -> HidItem.Chord(HidDescriptor.MOD_GUI, Usage.letter('a'))
                    t == "bksp" -> HidItem.Key(Usage.BACKSPACE)
                    agent != null -> HidItem.Chord(CMD_SHIFT, digit(agent.groupValues[1].toInt()))
                    wait != null -> {
                        val ms = wait.groupValues[1].toLong()
                        if (ms !in 1..MAX_WAIT_MS) return Parsed.Refused("wait out of range")
                        HidItem.Wait(ms)
                    }
                    else -> return Parsed.Refused("token not allowed")
                }
        }
        return Parsed.Ok(items, tokens)
    }

    /** A marker the probe may type: ASCII letters, digits and '-' only, 1–40 characters. */
    fun markerOk(marker: String?): Boolean =
        marker != null && marker.length in 1..MAX_MARKER && marker.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }

    const val MAX_MARKER = 40
}
