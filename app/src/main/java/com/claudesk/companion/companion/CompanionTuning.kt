package com.claudesk.companion.companion

import com.claudesk.companion.DebugHooks

/**
 * Feel-tuned values, chosen by the operator at verify-human. Debug builds can change them for a sitting
 * (`--ei sendSwipeDp N`, [DebugHooks]); release builds use the defaults.
 */
object CompanionTuning {
    /** ~100 dp: the WhatsApp/Telegram slide-up-to-lock distance (M4 WP3 spec). */
    const val DEFAULT_SEND_SWIPE_DP = 100

    /** The scroll strip: 2.5 lines for each of the trackpad's 16 dp notches (operator, M5 WP7: "2x or 3x faster"). */
    const val SCROLL_DP_PER_LINE = 6.4f

    /** The Dictate/Send key's swipe threshold in dp. */
    val sendSwipeDp: Int get() = DebugHooks.sendSwipeDp ?: DEFAULT_SEND_SWIPE_DP
}
