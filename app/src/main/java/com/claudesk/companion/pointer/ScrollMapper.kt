package com.claudesk.companion.pointer

/**
 * Two-finger scroll on the trackpad (spec revision R4): the fingers' midpoint movement (dp) → wheel and AC Pan counts, one notch per [dpPerNotch], each
 * axis with its own remainder, paced like the pointer. Dragging **up** sends a positive wheel value
 * (like pushing a mouse wheel away); dragging right sends positive pan. macOS's own "Natural
 * scrolling" setting for mice then decides what the content does (spec Assumed 4). Pure.
 */
class ScrollMapper(
    private val dpPerNotch: Float = DP_PER_NOTCH,
    private val pacer: ReportPacer = ReportPacer(),
) {
    private val remainder = Remainder()
    private var started = false

    /** The finger moved by ([dxDp], [dyDp]) at [nowNanos] (screen axes: +y is down). Returns wheel/pan counts to send now, or null. */
    fun drag(
        nowNanos: Long,
        dxDp: Float,
        dyDp: Float,
    ): Scroll? {
        if (!started) {
            started = true
            pacer.start(nowNanos)
        }
        remainder.add(dxDp / dpPerNotch, -dyDp / dpPerNotch)
        if (!pacer.due(nowNanos) || remainder.isEmpty) return null
        pacer.sent(nowNanos)
        val c = remainder.take()
        return Scroll(wheel = c.dy, pan = c.dx)
    }

    data class Scroll(
        val wheel: Int,
        val pan: Int,
    )

    companion object {
        /** First guess: one wheel notch per 16 dp of finger travel. */
        const val DP_PER_NOTCH = 16f
    }
}
