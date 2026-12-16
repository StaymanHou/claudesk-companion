package com.claudesk.companion

import android.content.Intent
import android.util.Log
import com.claudesk.companion.companion.CompanionTuning
import com.claudesk.companion.hid.HidHub

/**
 * M4 WP3 debug-only tuning extras (src/debug; the release build's twin does nothing). Memory only: a process
 * restart restores the defaults.
 *
 *   am start … --ei sendSwipeDp N    the Dictate/Send key's swipe-to-send threshold in dp (0 or less: the default)
 *   am start … --ei stripInsetDp N   the scroll strip's inset from the 16 dp padding in dp (negative: the default)
 *   am start … --ei textRunDemo N    M4 WP4: send N characters of generated ASCII text as one text run, **dry run
 *                                    only** (refused, and logged, while `hidDryRun` is off: it would type on the
 *                                    Mac). Pass `--ez hidDryRun true` in the same start. The extra is consumed, so
 *                                    a recreated activity doesn't send it again.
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
        if (intent.hasExtra(TEXT_RUN_DEMO)) {
            val n = intent.getIntExtra(TEXT_RUN_DEMO, 0)
            intent.removeExtra(TEXT_RUN_DEMO)
            if (!HidHub.debugDryRun) {
                Log.i(AppInfo.LOG_TAG, "companion textRunDemo refused (dry run off)")
            } else if (n > 0) {
                Log.i(AppInfo.LOG_TAG, "companion textRunDemo chars=$n")
                HidHub.sendTextRun(demoText(n)) {}
            }
        }
    }

    /**
     * [n] characters of plain ASCII prose, deterministic, with line breaks. Every sentence holds
     * [DEMO_MARKER], a word nothing else logs, so a device check can grep the log for leaked text.
     */
    fun demoText(n: Int): String {
        val sentence = "The $DEMO_MARKER sings over the quiet harbour, and the tide comes in at seven. "
        val b = StringBuilder(n + sentence.length)
        var line = 0
        while (b.length < n) {
            b.append(sentence)
            if (++line % 3 == 0) b.setCharAt(b.length - 1, '\n')
        }
        b.setLength(n)
        return b.toString()
    }

    const val DEMO_MARKER = "zebrafinch"

    private const val TEXT_RUN_DEMO = "textRunDemo"
    private const val SEND_SWIPE_DP = "sendSwipeDp"
    private const val STRIP_INSET_DP = "stripInsetDp"
}
