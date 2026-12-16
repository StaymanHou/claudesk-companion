package com.claudesk.companion.companion

/**
 * Swipe-to-send on the Dictate/Send key (spec "Layout decisions", operator 2026-12-16: "B + drag fill"), as a
 * pure state machine for one gesture. A tap (no movement past touch slop) is Dictate; a swipe up past
 * [thresholdPx] and released there sends ⌘↵; a swipe released short, or moved any other way, is [End.Short]
 * and sends nothing. A thumb resting on the key never moves past slop, so it can only ever be a tap. Nothing
 * is decided until release, so a cancelled gesture (the link drops, the key is disabled) sends nothing.
 */
class SendSwipe(
    private val thresholdPx: Float,
    private val slopPx: Float,
) {
    private var upPx = 0f
    private var moved = false
    private var crossed = false

    /** How far up the finger is, toward the threshold: 0–1, for the key's fill. */
    val fill: Float get() = (upPx / thresholdPx).coerceIn(0f, 1f)

    /** Whether the finger is past the threshold now (releasing here sends). */
    val armed: Boolean get() = upPx >= thresholdPx

    /**
     * The finger is now [dxPx], [dyPx] from where it went down (screen axes: +y is down). Returns true once,
     * the first time it reaches the threshold (the haptic tick).
     */
    fun move(
        dxPx: Float,
        dyPx: Float,
    ): Boolean {
        if (!moved && dxPx * dxPx + dyPx * dyPx > slopPx * slopPx) moved = true
        upPx = (-dyPx).coerceAtLeast(0f)
        if (armed && !crossed) {
            crossed = true
            return true
        }
        return false
    }

    fun release(): End =
        when {
            !moved -> End.Tap
            armed -> End.Send
            else -> End.Short
        }

    enum class End {
        /** No movement past slop: the Dictate tap. */
        Tap,

        /** Released past the threshold: send ⌘↵. */
        Send,

        /** Moved, but released short of the threshold (or not upward): nothing sent. */
        Short,
    }
}

/**
 * Feel-tuned values (spec: the swipe threshold "tuned by feel at verify-human"; the strip's inset, a Phase 2
 * decision). Debug builds can change them for a sitting (`--ei sendSwipeDp N`, `--ei stripInsetDp N`, src/debug);
 * release builds use the defaults. The chosen values go into the defaults.
 */
object CompanionTuning {
    /** ~100 dp: the WhatsApp/Telegram slide-up-to-lock distance (spec). */
    const val DEFAULT_SEND_SWIPE_DP = 100

    /**
     * The scroll strip is off until M5 (Phase 2 verify-human, 2026-12-16: the pointer jump before every scroll
     * was "terrible"; backlog SURFACE-2026-12-16-SCROLL-STRIP-DEFERRED-TO-M5). Its code and tests stay.
     */
    const val SCROLL_STRIP = false

    /** Flush with the 16 dp padding (operator: "remove the margin"); the strip is excluded from the back gesture. */
    const val DEFAULT_STRIP_INSET_DP = 0

    @Volatile
    var sendSwipeDp: Int = DEFAULT_SEND_SWIPE_DP

    @Volatile
    var stripInsetDp: Int = DEFAULT_STRIP_INSET_DP
}
