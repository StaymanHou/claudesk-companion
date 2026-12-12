package com.claudesk.companion.hid

import kotlin.math.abs

/**
 * Where one pointer gesture's reports go (a nub push, a button hold, a scroll drag). Opened per gesture
 * with [HidHub.openPointerSink] and closed when the gesture ends, so logs and notices are **per gesture,
 * not per report** (spec AC 9): a 100 reports/s stream must not flood logcat or the strip.
 */
interface PointerSink {
    /** Whether a report sent now would reach the Mac (or the dry run). A cancelled drag sends its buttons-up only when this holds. */
    val ready: Boolean

    /** Queue one report. Ignored after [close]. */
    fun send(report: HidItem.Pointer)

    /** The gesture is over: log its one summary line. Idempotent. */
    fun close()
}

/**
 * [HidHub]'s [PointerSink].
 * - **Dry run:** nothing is queued. Reports are counted, and [close] logs one `HID dry-run: pointer gesture …`
 *   line with counts and total motion, never coordinates.
 * - **Link ready:** each report goes to the service's queue.
 * - **Not ready:** the first report still goes to the service, which refuses it (one log line, the
 *   "nothing sent" notice, a reconnect request). The rest are dropped here and counted, and [close] logs
 *   one line for them. Nothing is ever buffered (prior `visible-block-over-silent-buffer`).
 */
internal class HubPointerSink(
    private val dryRun: Boolean,
    private val linkReady: () -> Boolean,
    private val deliver: (HidItem.Pointer) -> Unit,
    private val log: (String) -> Unit,
) : PointerSink {
    private var closed = false
    private var reports = 0
    private var withButtons = 0
    private var motion = 0L
    private var wheel = 0L
    private var refusedHere = 0
    private var sentToRefuse = false

    override val ready: Boolean get() = dryRun || linkReady()

    override fun send(report: HidItem.Pointer) {
        if (closed) return
        if (dryRun) return count(report)
        if (linkReady()) {
            deliver(report)
        } else if (!sentToRefuse) {
            sentToRefuse = true
            deliver(report)
        } else {
            refusedHere++
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        if (dryRun && reports > 0) {
            log("HID dry-run: pointer gesture $reports reports (buttons=$withButtons motion=$motion scroll=$wheel)")
        }
        if (refusedHere > 0) log("HID pointer refused (not ready, $refusedHere more reports)")
    }

    private fun count(r: HidItem.Pointer) {
        reports++
        if (r.buttons != 0) withButtons++
        motion += abs(r.dx) + abs(r.dy)
        wheel += abs(r.wheel) + abs(r.pan)
    }
}
