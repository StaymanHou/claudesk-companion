package com.claudesk.companion.companion

/**
 * Swipe-to-send on the Dictate/Send key (spec "Layout decisions", operator 2026-12-16: "B + drag fill"), as a
 * pure state machine for one gesture. A tap (no movement past touch slop) is Dictate; a swipe up past
 * [thresholdPx] and released there sends the prompt; a swipe released short, or moved any other way, is [End.Short]
 * and sends nothing. A thumb resting on the key never moves past slop, so it can only be a tap, or a [hold] when the
 * caller asks (the language switch, while idle). Nothing else is decided until release, so a cancelled gesture (the link drops, the key is disabled) sends nothing.
 */
class SendSwipe(
    private val thresholdPx: Float,
    private val slopPx: Float,
) {
    private var upPx = 0f
    private var moved = false
    private var crossed = false
    private var held = false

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
        if (held) return false
        if (!moved && dxPx * dxPx + dyPx * dyPx > slopPx * slopPx) moved = true
        upPx = (-dyPx).coerceAtLeast(0f)
        if (armed && !crossed) {
            crossed = true
            return true
        }
        return false
    }

    /**
     * The finger has rested here for the long-press time. True when that makes it a hold (it never moved past slop): the
     * caller acts now, and nothing it does afterwards, release included, is a tap or a swipe (M5 WP8).
     */
    fun hold(): Boolean {
        if (moved || held) return false
        held = true
        upPx = 0f
        return true
    }

    fun release(): End =
        when {
            held -> End.Held
            !moved -> End.Tap
            armed -> End.Send
            else -> End.Short
        }

    enum class End {
        /** No movement past slop: the Dictate tap. */
        Tap,

        /** Released past the threshold: send. */
        Send,

        /** A long press that has already acted ([hold]). */
        Held,

        /** Moved, but released short of the threshold (or not upward): nothing sent. */
        Short,
    }
}
