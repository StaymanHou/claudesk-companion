package com.claudesk.companion.pointer

/**
 * The trackpad's pointer gain (spec revision R1): pointer counts = finger movement (dp) × [countsPerDp]
 * × [speed] × a **velocity-dependent gain**: 1× for slow, precise moves, rising smoothly to [maxBoost]×
 * for fast flicks, as laptop trackpads do (libinput, Android `AccelerationCurve`). The Mac sees a mouse
 * and applies its own mouse acceleration and tracking speed on top, so the phone's curve stays mild.
 * Pure.
 */
class TrackpadGain(
    val speed: Float = DEFAULT_SPEED,
    val countsPerDp: Float = COUNTS_PER_DP,
    val slowDpPerSec: Float = SLOW_DP_PER_SEC,
    val fastDpPerSec: Float = FAST_DP_PER_SEC,
    val maxBoost: Float = MAX_BOOST,
) {
    init {
        require(speed > 0f && countsPerDp > 0f) { "speed must be positive" }
        require(fastDpPerSec > slowDpPerSec && maxBoost >= 1f) { "the gain must rise from slow to fast" }
    }

    /** The gain at finger speed [v] dp/s: 1 up to [slowDpPerSec], [maxBoost] from [fastDpPerSec], smooth between. */
    fun gainAt(v: Float): Float {
        val t = ((v - slowDpPerSec) / (fastDpPerSec - slowDpPerSec)).coerceIn(0f, 1f)
        return 1f + (maxBoost - 1f) * t * t * (3f - 2f * t)
    }

    /** Pointer counts for a finger movement of [deltaDp] over [dtSec]. */
    fun counts(
        deltaDp: Vec2,
        dtSec: Float,
    ): Vec2 {
        if (dtSec <= 0f) return Vec2.ZERO
        return deltaDp * (countsPerDp * speed * gainAt(deltaDp.length / dtSec))
    }

    companion object {
        const val DEFAULT_SPEED = 1f
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 4f

        /** First guesses, for the operator's feel session to tune (the Pointer panel's speed slider scales them). */
        const val COUNTS_PER_DP = 2f
        const val SLOW_DP_PER_SEC = 60f
        const val FAST_DP_PER_SEC = 800f
        const val MAX_BOOST = 2f
    }
}
