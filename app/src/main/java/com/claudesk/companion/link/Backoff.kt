package com.claudesk.companion.link

/**
 * Reconnect delays (pure; `BackoffTest`; plan D-d): 1, 2, 4, 8, 16 s, then 30 s for every later try. A network change
 * or the UI's return calls [reset], so the next try is immediate.
 */
class Backoff(
    private val steps: List<Long> = DEFAULT_STEPS_MS,
) {
    private var tries = 0

    /** The delay before the next try, and counts it. */
    fun next(): Long = steps[tries.coerceAtMost(steps.lastIndex)].also { tries++ }

    fun reset() {
        tries = 0
    }

    companion object {
        val DEFAULT_STEPS_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L)
    }
}
