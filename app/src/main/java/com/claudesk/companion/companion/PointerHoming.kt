package com.claudesk.companion.companion

import com.claudesk.companion.hid.HidItem
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Where the scroll strip's wheel reports land (spec AC 10c, operator 2026-12-16: "I don't want to have to
 * always remember to park the pointer"). The Mac scrolls whatever is under its pointer, and a HID mouse only
 * moves relatively, so before the first wheel report of a gesture the pointer is:
 * - **homed**: [HOME_REPORTS] moves of (−127, −127) pin it in the top-left corner from anywhere on a display
 *   up to 8K, even with no acceleration (7680 / 127 ≈ 61). The operator's top-left hot corner does nothing
 *   (read 2026-12-16); a bottom corner is never touched;
 * - **nudged** to about ([TARGET_X], [TARGET_Y]) points: the middle of the left (Claude Code) panel of a
 *   1920×1080 display in the 50/50 layout, in small paced steps so macOS's pointer acceleration stays low.
 *   It is an estimate: acceleration can stretch it roughly 0.5–2.5×, and the target keeps that range inside
 *   the left half (x 180–900, y 175–875). verify-human (or a greenlit Quartz read) confirms the landing.
 * Pure: the items go to the one HID queue as one batch, so nothing interleaves.
 */
object PointerHoming {
    const val HOME_REPORTS = 64
    const val TARGET_X = 360
    const val TARGET_Y = 350

    /** Counts per nudge report, and the pause after each, keeping the nudge slow enough to stay near 1:1. */
    const val STEP = 6
    const val STEP_WAIT_MS = 6L

    /** A short settle after homing, before the nudge. */
    const val SETTLE_MS = 30L

    private const val REL_MAX = 127

    fun items(
        targetX: Int = TARGET_X,
        targetY: Int = TARGET_Y,
    ): List<HidItem> = home() + listOf(HidItem.Wait(SETTLE_MS)) + nudge(targetX, targetY)

    fun home(): List<HidItem> = List(HOME_REPORTS) { HidItem.Pointer(dx = -REL_MAX, dy = -REL_MAX) }

    /** Steps of at most [STEP] counts on each axis, summing exactly to ([x], [y]), each followed by a pause. */
    fun nudge(
        x: Int,
        y: Int,
    ): List<HidItem> {
        val steps = max(1, (max(abs(x), abs(y)) + STEP - 1) / STEP)
        val out = ArrayList<HidItem>(steps * 2)
        var sentX = 0
        var sentY = 0
        for (i in 1..steps) {
            val toX = (x.toFloat() * i / steps).roundToInt()
            val toY = (y.toFloat() * i / steps).roundToInt()
            out += HidItem.Pointer(dx = toX - sentX, dy = toY - sentY)
            out += HidItem.Wait(STEP_WAIT_MS)
            sentX = toX
            sentY = toY
        }
        return out
    }
}
