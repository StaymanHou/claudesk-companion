package com.claudesk.companion

import android.content.Context
import android.content.Intent

/** The probe build (M5 WP1) ignores M4's debug extras, as release does (a copy of src/release's no-op). */
object CompanionDebugExtras {
    @Suppress("UNUSED_PARAMETER")
    fun handle(
        context: Context,
        intent: Intent?,
    ) = Unit
}
