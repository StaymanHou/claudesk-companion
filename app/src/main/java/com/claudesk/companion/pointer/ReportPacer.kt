package com.claudesk.companion.pointer

/**
 * Coalesces a stream of frames (or touch events) to at most one report per [intervalNanos] on
 * average, and never more than one per frame: about 100 reports/s at 120 Hz, every frame at 60 Hz
 * (arch → "about 100 reports/s"). The schedule advances by the interval on each report, so a 120 Hz
 * display sends about 5 frames in 6 instead of every other frame. Pure.
 */
class ReportPacer(
    private val intervalNanos: Long = INTERVAL_NANOS,
) {
    private var nextDue: Long? = null

    /** The stream's first frame: reports are due one interval later. */
    fun start(nowNanos: Long) {
        nextDue = nowNanos + intervalNanos
    }

    /** Whether a report may be sent at [nowNanos]. */
    fun due(nowNanos: Long): Boolean = nowNanos >= (nextDue ?: Long.MIN_VALUE)

    /** A report was sent at [nowNanos]. */
    fun sent(nowNanos: Long) {
        val next = (nextDue ?: nowNanos) + intervalNanos
        nextDue = maxOf(next, nowNanos)
    }

    companion object {
        const val INTERVAL_NANOS = 10_000_000L
    }
}
