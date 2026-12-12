package com.claudesk.companion.pointer

import kotlin.math.hypot

/** A 2-D vector (dp offsets, counts per second). Pure, so the pointer maths runs on the JVM. */
data class Vec2(
    val x: Float,
    val y: Float,
) {
    val length: Float get() = hypot(x, y)

    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)

    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)

    operator fun times(k: Float) = Vec2(x * k, y * k)

    companion object {
        val ZERO = Vec2(0f, 0f)
    }
}

/** Whole HID counts for one mouse report, each within ±[Remainder.MAX_COUNT]. */
data class Counts(
    val dx: Int,
    val dy: Int,
) {
    val isZero: Boolean get() = dx == 0 && dy == 0
}
