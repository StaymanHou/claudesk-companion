package com.claudesk.companion

import com.claudesk.companion.link.HostPort
import com.claudesk.companion.link.LinkPins
import com.claudesk.companion.link.PairPayload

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
            "tailnet=${pins.tailnet ?: ""}\nlan=${pins.lan ?: ""}\nfp=${pins.fingerprint}\n"
        }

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
