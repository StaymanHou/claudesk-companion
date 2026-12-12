package com.claudesk.companion.pointer

import kotlin.math.abs

/**
 * Fractional motion carried between reports, so a slow, steady push still moves the pointer: each
 * [take] hands out the whole counts (truncated toward zero, each within ±[MAX_COUNT], the report's
 * 8-bit range) and keeps the rest, including anything past the cap, for the next report. Pure.
 */
class Remainder {
    private var x = 0.0
    private var y = 0.0

    fun add(
        dx: Float,
        dy: Float,
    ) {
        x += dx
        y += dy
    }

    fun take(): Counts {
        val cx = whole(x)
        val cy = whole(y)
        x -= cx
        y -= cy
        return Counts(cx, cy)
    }

    /** Whether less than one count is waiting on both axes. */
    val isEmpty: Boolean get() = abs(x) < 1.0 && abs(y) < 1.0

    private fun whole(v: Double): Int = v.toInt().coerceIn(-MAX_COUNT, MAX_COUNT)

    companion object {
        const val MAX_COUNT = 127
    }
}
