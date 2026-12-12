package com.claudesk.companion.pointer

/**
 * The trackpad's two-finger scroll, one touch (spec revision R4; operator decision P2.verify-human.3 = A).
 * Fed the pressed fingers (id → position, px) of each pointer event, it returns how far their midpoint
 * moved, for [ScrollMapper]:
 * - a finger landing or lifting (even both in one event) moves the midpoint without scrolling, so it
 *   re-anchors and returns nothing (no jump);
 * - once fewer than two fingers remain, the scroll has [ended] for the rest of the touch: a finger left
 *   behind does nothing (as on a Mac trackpad), even if a second one lands again.
 * Pure.
 */
class TwoFingerScroll(
    start: Map<Long, Vec2>,
) {
    private var fingers = start.keys
    private var last = midpoint(start)

    /** True once fewer than two fingers remain. */
    var ended = start.size < 2
        private set

    /** The midpoint's movement (px) for this event's [pressed] fingers, or null when nothing scrolls. */
    fun event(pressed: Map<Long, Vec2>): Vec2? {
        if (ended) return null
        if (pressed.size < 2) {
            ended = true
            return null
        }
        val mid = midpoint(pressed)
        val moved = if (pressed.keys == fingers) mid - last else null
        fingers = pressed.keys
        last = mid
        return moved
    }

    private fun midpoint(p: Map<Long, Vec2>): Vec2 {
        if (p.isEmpty()) return Vec2.ZERO
        var sum = Vec2.ZERO
        for (v in p.values) sum += v
        return sum * (1f / p.size)
    }
}
