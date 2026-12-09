package com.claudesk.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo

/**
 * WP2 probe hook, **debug builds only**: `am start … --es probeClip <text>` puts <text> on the
 * clipboard, so the probe driver can test Gboard's clipboard-bar paste without typing into another
 * app (a Settings-search detour once typed into a chat that came to the front, 2026-12-09).
 * Release builds ignore the extra.
 */
object ProbeClip {
    const val EXTRA = "probeClip"

    /** Copies the extra's text when the app is debuggable; returns whether it did. */
    fun handle(
        context: Context,
        intent: Intent?,
    ): Boolean {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val text = intent?.getStringExtra(EXTRA)
        if (!debuggable || text.isNullOrEmpty()) return false
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("probe", text))
        return true
    }
}
