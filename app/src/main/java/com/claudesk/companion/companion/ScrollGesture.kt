package com.claudesk.companion.companion

import com.claudesk.companion.pointer.ScrollMapper
import kotlin.math.abs

/**
 * The scroll strip's decisions (M5 WP8 Phase 1, out of `CompanionMode.kt`; pure, `ScrollGestureTest`): one per strip,
 * fed by the screen's pointer events. Distances and speeds are in dp, +y down, times in nanoseconds.
 * - [press] stops a running fling at once, what it hadn't sent included. A press that only does that is not a scroll:
 *   the [ScrollSession] opens with the first whole line of a drag.
 * - A refused session is reported once ([onRefused]) and the rest of that drag is ignored.
 * - [release] closes the session, or hands it to a [Fling] when the finger was faster than [MIN_FLING_DP].
 * - [end] always runs, from the gesture's `finally`: it closes what a cancelled gesture left open.
 */
class ScrollGesture(
    private val begin: () -> ScrollSession?,
    private val onRefused: () -> Unit,
    /** Debug device checks only: a speed (dp/s) that replaces the finger's own, taken once; 0 for none. */
    private val takeForcedFling: () -> Int = { 0 },
    private val newMapper: () -> ScrollMapper = { ScrollMapper(CompanionTuning.SCROLL_DP_PER_LINE) },
) {
    private var mapper = newMapper()
    private var session: ScrollSession? = null
    private var refused = false
    private var movedDp = 0f
    private var fling: Fling? = null

    fun press() {
        fling?.stop()
        fling = null
        session?.close()
        session = null
        refused = false
        movedDp = 0f
        mapper = newMapper()
    }

    /** The finger moved by [dyDp] at [nowNanos]. */
    fun drag(
        nowNanos: Long,
        dyDp: Float,
    ) {
        movedDp += dyDp
        val lines = mapper.drag(nowNanos, 0f, dyDp)?.wheel ?: return
        if (session == null && !refused) {
            session = begin()
            refused = session == null
            if (refused) onRefused()
        }
        session?.scroll(lines)
    }

    /** The finger lifted at [velocityDp] dp/s: the fling to run, or null when the gesture simply ends. */
    fun release(velocityDp: Float): Fling? {
        val s = session ?: return null
        val forced = takeForcedFling()
        val v =
            if (forced == 0) {
                velocityDp
            } else if (movedDp < 0) {
                -forced.toFloat()
            } else {
                forced.toFloat()
            }
        if (abs(v) < MIN_FLING_DP) return null
        session = null // the fling closes it
        return Fling(s, mapper, v).also { fling = it }
    }

    fun end() {
        session?.close()
        session = null
    }

    /** The momentum after a flick: the screen animates its decay from [velocityDp], and calls [end] from a `finally`. */
    class Fling internal constructor(
        private val session: ScrollSession,
        private val mapper: ScrollMapper,
        val velocityDp: Float,
    ) {
        /** The content moved on by [dyDp]; false when nothing more moves that way, so the animation can stop. */
        fun drag(
            nowNanos: Long,
            dyDp: Float,
        ): Boolean {
            val lines = mapper.drag(nowNanos, 0f, dyDp)?.wheel ?: return true
            return session.scroll(lines)
        }

        fun end() = session.close()

        internal fun stop() = session.stop()
    }

    companion object {
        /** Slower than this at release (dp/s) is a stop, not a flick (Android's own minimum fling velocity). */
        const val MIN_FLING_DP = 50f
    }
}
