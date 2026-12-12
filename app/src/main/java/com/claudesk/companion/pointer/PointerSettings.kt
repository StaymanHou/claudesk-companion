package com.claudesk.companion.pointer

import java.util.Locale

/** The Pointer panel's one setting (spec revision R5): pointer speed, a scale on [TrackpadGain]. Pure. */
object PointerSettings {
    const val DEFAULT_SPEED = TrackpadGain.DEFAULT_SPEED
    const val MIN_SPEED = TrackpadGain.MIN_SPEED
    const val MAX_SPEED = TrackpadGain.MAX_SPEED

    /** A stored or slider value, kept in range (a corrupt or out-of-range store reads as the nearest valid speed). */
    fun clamp(speed: Float): Float = if (speed.isNaN()) DEFAULT_SPEED else speed.coerceIn(MIN_SPEED, MAX_SPEED)

    /** What the panel shows, e.g. "1.00×". */
    fun label(speed: Float): String = String.format(Locale.US, "%.2f×", clamp(speed))

    /** The gain for a stored [speed]. */
    fun gain(speed: Float): TrackpadGain = TrackpadGain(speed = clamp(speed))
}
