package com.claudesk.companion

import com.claudesk.companion.link.HostPort
import com.claudesk.companion.link.LinkPins
import com.claudesk.companion.link.PairPayload
import java.io.File

/**
 * The debug `linkPinsSave` / `linkPinsRestore` backup (M5 WP6; pure, `PinsBackupTest`): the operator's real pairing,
 * set aside while a driver seeds stand-in pins. Addresses and a public-key pin, not secrets, but never logged. One
 * `key=value` line each; `none` means "not paired".
 */
object PinsBackup {
    private const val NONE = "none"

    fun format(pins: LinkPins?): String =
        if (pins == null) {
            NONE + "\n"
        } else {
            "tailnet=${pins.tailnet ?: ""}\nlan=${pins.lan ?: ""}\nfp=${pins.fingerprint}\nname=${pins.macName ?: ""}\n"
        }

    /**
     * Writes the backup. One that exists is from a run whose restore never happened: it is the real pairing, and it is
     * kept (false), unless the operator has paired for real since (M5 WP7 review). That is certain only when the current
     * pin isn't one a debug extra put there ([debugPins]); with no record of those (null), or not paired, it is kept.
     */
    fun saveTo(
        file: File,
        pins: LinkPins?,
        debugPins: Set<String>?,
    ): Boolean {
        val pairedSince = pins != null && debugPins != null && pins.fingerprint !in debugPins
        if (file.exists() && !pairedSince) return false
        file.writeText(format(pins))
        return true
    }

    /** The Mac's `.local` name in the backup, or null; the look-up needs it (M5 WP9). */
    fun macName(text: String): String? =
        text
            .lines()
            .firstOrNull { it.startsWith("name=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotEmpty() }

    /** The pins as a seed payload (no code), or null for "not paired" or an unreadable backup. */
    fun parse(text: String): PairPayload? {
        if (text.trim() == NONE) return null
        val m = text.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val fp = m["fp"]?.takeIf { it.isNotEmpty() } ?: return null
        val ts = HostPort.parse(m["tailnet"]?.takeIf { it.isNotEmpty() })
        val lan = HostPort.parse(m["lan"]?.takeIf { it.isNotEmpty() })
        if (ts == null && lan == null) return null
        return PairPayload(ts, lan, fp, null)
    }
}
