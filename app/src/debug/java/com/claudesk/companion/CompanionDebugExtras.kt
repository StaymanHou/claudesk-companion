package com.claudesk.companion

import android.content.Intent
import android.util.Log
import com.claudesk.companion.companion.CompanionTuning

/**
 * M4 WP3 debug-only tuning extras (src/debug; the release build's twin does nothing). Memory only: a process
 * restart restores the defaults.
 *
 *   am start … --ei sendSwipeDp N    the Dictate/Send key's swipe-to-send threshold in dp (0 or less: the default)
 *   am start … --ei stripInsetDp N   the scroll strip's inset from the 16 dp padding in dp (negative: the default)
 *
 * The operator tries values by feel at verify-human; the chosen one goes into `CompanionTuning`'s default.
 */
object CompanionDebugExtras {
    fun handle(intent: Intent?) {
        if (intent == null) return
        if (intent.hasExtra(SEND_SWIPE_DP)) {
            val dp = intent.getIntExtra(SEND_SWIPE_DP, 0)
            CompanionTuning.sendSwipeDp = if (dp > 0) dp else CompanionTuning.DEFAULT_SEND_SWIPE_DP
            Log.i(AppInfo.LOG_TAG, "companion sendSwipeDp=${CompanionTuning.sendSwipeDp}")
        }
        if (intent.hasExtra(STRIP_INSET_DP)) {
            val dp = intent.getIntExtra(STRIP_INSET_DP, -1)
            CompanionTuning.stripInsetDp = if (dp >= 0) dp else CompanionTuning.DEFAULT_STRIP_INSET_DP
            Log.i(AppInfo.LOG_TAG, "companion stripInsetDp=${CompanionTuning.stripInsetDp}")
        }
    }

    private const val SEND_SWIPE_DP = "sendSwipeDp"
    private const val STRIP_INSET_DP = "stripInsetDp"
}
