package com.claudesk.companion.companion

/**
 * Feel-tuned values, chosen by the operator at verify-human. Debug builds can change them for a sitting
 * (`--ei sendSwipeDp N`, src/debug); release builds use the defaults.
 */
object CompanionTuning {
    /** ~100 dp: the WhatsApp/Telegram slide-up-to-lock distance (M4 WP3 spec). */
    const val DEFAULT_SEND_SWIPE_DP = 100

    /** The scroll strip: 2.5 lines for each of the trackpad's 16 dp notches (operator, M5 WP7: "2x or 3x faster"). */
    const val SCROLL_DP_PER_LINE = 6.4f

    /**
     * Debug device checks only (`--ei scrollFlingDp N`): the next release on the strip flings at N dp/s, whatever the
     * finger's own speed, since adb's touch stream is too slow to flick. Used once.
     */
    @Volatile
    var debugFlingDpPerSec: Int = 0

    fun takeDebugFling(): Int = debugFlingDpPerSec.also { debugFlingDpPerSec = 0 }

    @Volatile
    var sendSwipeDp: Int = DEFAULT_SEND_SWIPE_DP
}
