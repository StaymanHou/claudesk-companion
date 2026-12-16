package com.claudesk.companion

import android.content.Context
import android.content.Intent

/** The release build ignores M4's debug extras (the debug twin is in src/debug): no file-audio path. */
object CompanionDebugExtras {
    @Suppress("UNUSED_PARAMETER")
    fun handle(
        context: Context,
        intent: Intent?,
    ) = Unit
}
