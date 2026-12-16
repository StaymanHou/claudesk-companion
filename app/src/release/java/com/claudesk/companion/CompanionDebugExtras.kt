package com.claudesk.companion

import android.content.Intent

/** The release build ignores M4 WP3's debug tuning extras (the debug twin is in src/debug). */
object CompanionDebugExtras {
    @Suppress("UNUSED_PARAMETER")
    fun handle(intent: Intent?) = Unit
}
