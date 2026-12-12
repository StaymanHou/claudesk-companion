package com.claudesk.companion.pointer

/**
 * One finger on the trackpad, frame by frame (spec revision R1–R2, position control): the finger's
 * position → [OneEuroFilter2D] → its movement since the last frame → [TrackpadGain] → [Remainder] →
 * a report when [ReportPacer] says one is due and at least one count is waiting. The pointer moves
 * only while the finger moves, and stops when it stops. Nothing moves until the finger has left a
 * [slopDp] circle around where it landed, so resting a finger (or a tap) doesn't nudge the pointer, and
 * the slop distance itself is never sent (no jump). All-zero reports are never produced. One instance
 * per touch. Pure (frame times are passed in).
 */
class PointerMotion(
    private val gain: TrackpadGain,
    private val slopDp: Float = SLOP_DP,
    private val pacer: ReportPacer = ReportPacer(),
) {
    private val filter = OneEuroFilter2D()
    private val remainder = Remainder()
    private var lastFrame: Long? = null
    private var landed: Vec2? = null
    private var moving = false
    private var last = Vec2.ZERO

    /** A display frame at [nowNanos] with the finger at [position] (dp, any fixed origin): the counts to send now, or null. */
    fun frame(
        nowNanos: Long,
        position: Vec2,
    ): Counts? {
        val prev = lastFrame
        lastFrame = nowNanos
        val start = landed
        if (prev == null || start == null) {
            landed = position
            pacer.start(nowNanos)
            return null
        }
        if (!moving) {
            if ((position - start).length < slopDp) return null
            moving = true
            filter.reset(position)
            last = position
            return null
        }
        val dt = (nowNanos - prev).coerceAtLeast(0L) / NANOS_PER_SEC
        val p = filter.filter(position, dt)
        val c = gain.counts(p - last, dt)
        last = p
        remainder.add(c.x, c.y)
        if (!pacer.due(nowNanos) || remainder.isEmpty) return null
        pacer.sent(nowNanos)
        return remainder.take()
    }

    companion object {
        /** Touch slop before the pointer moves (Android's own is 8 dp; smaller keeps fine moves responsive). */
        const val SLOP_DP = 3f
        private const val NANOS_PER_SEC = 1_000_000_000f
    }
}
