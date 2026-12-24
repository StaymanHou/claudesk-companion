package com.claudesk.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Base64

/**
 * WP2 probe hook, **debug builds only**: `am start … --es probeClip <text>` puts <text> on the
 * clipboard, so the probe driver can test Gboard's clipboard-bar paste without typing into another
 * app (a Settings-search detour once typed into a chat that came to the front, 2026-12-09).
 * `--es probeClipB64 <base64 UTF-8>` does the same for text that `am start` quoting would mangle
 * (newlines, quotes, backslashes: the WP4 typing corpus). The release app has no such code (src/debug).
 */
object ProbeClip {
    const val EXTRA = "probeClip"
    const val EXTRA_B64 = "probeClipB64"

    /** Copies the extra's text; returns whether it did. */
    fun handle(
        context: Context,
        intent: Intent?,
    ): Boolean {
        val b64 = intent?.getStringExtra(EXTRA_B64)
        val text =
            if (b64 != null) {
                runCatching { String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8) }.getOrNull()
            } else {
                intent?.getStringExtra(EXTRA)
            }
        if (text.isNullOrEmpty()) return false
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("probe", text))
        return true
    }
}
