package com.claudesk.companion.pointer

import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.PointerSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The trackpoint's gestures, out of Compose so the stop rules are unit-tested. It owns the mouse
 * buttons (spec Assumed 7): every motion report carries the buttons held right now, so moving a finger
 * on the trackpad while Left is held is a drag.
 *
 * **Cancellation (the WP4 CRITICAL rule, spec AC 5):** each gesture ends in a `finally`. A gesture is
 * *cancelled*, not released, when its control is disabled mid-gesture (the link dropped), the mode
 * changes or the app leaves. Then:
 * - a trackpad touch's frame loop is cancelled and its sink closed, so nothing more is sent;
 * - a held button is cleared, and its buttons-up report goes out only if the link is still ready. If it
 *   isn't, the Mac's own disconnect has already released it.
 * The functions are `inline` (like `KeyRepeat.during`) so `release` can call the gesture scope's
 * restricted suspend functions (the button's `awaitLift`).
 */
class PointerController(
    @PublishedApi internal val open: () -> PointerSink = { HidHub.openPointerSink() },
) {
    /** The buttons held now: bits 0–2, left, right, middle (`HidDescriptor.mouseReport`). */
    val buttons: Int get() = held

    @PublishedApi
    @Volatile
    internal var held: Int = 0

    /**
     * Hold [button] down while [release] runs: press now, buttons-up in the `finally`. [release] returns
     * when the finger **lifts**, wherever it is by then (the button's `awaitLift`: sliding off the button
     * keeps the hold, so a hold-Left drag doesn't drop early), or throws when the gesture is cancelled.
     * A tap is a hold with an immediate release: a click.
     */
    inline fun <T> holdButton(
        button: Int,
        release: () -> T,
    ): T {
        val sink = open()
        held = held or button
        sink.send(HidItem.Pointer(buttons = buttons))
        try {
            return release()
        } finally {
            held = held and button.inv()
            if (sink.ready) sink.send(HidItem.Pointer(buttons = buttons))
            sink.close()
        }
    }

    /**
     * One finger moving the pointer on the trackpad: while [release] runs, a loop in [scope] waits for each
     * display frame ([frame] returns its time in ns; `withFrameNanos` in the UI), feeds the finger's
     * [position] to [motion], and sends a report when one is due. The loop is cancelled and the sink closed
     * in the `finally`, so a cancelled touch sends nothing more.
     */
    inline fun <T> push(
        scope: CoroutineScope,
        motion: PointerMotion,
        noinline frame: suspend () -> Long,
        noinline position: () -> Vec2,
        release: () -> T,
    ): T {
        val sink = open()
        val loop =
            scope.launch {
                while (true) {
                    val now = frame()
                    motion.frame(now, position())?.let { c -> sink.send(HidItem.Pointer(buttons = buttons, dx = c.dx, dy = c.dy)) }
                }
            }
        try {
            return release()
        } finally {
            loop.cancel()
            sink.close()
        }
    }

    /**
     * One two-finger scroll: [drag] gets a function that takes each move (time in ns, dx and dy in dp) and
     * sends wheel/pan when due. The sink is closed in the `finally`.
     */
    inline fun <T> scroll(
        mapper: ScrollMapper,
        drag: ((Long, Float, Float) -> Unit) -> T,
    ): T {
        val sink = open()
        try {
            return drag { now, dx, dy ->
                mapper.drag(now, dx, dy)?.let { s -> sink.send(HidItem.Pointer(buttons = buttons, wheel = s.wheel, pan = s.pan)) }
            }
        } finally {
            sink.close()
        }
    }

    companion object {
        const val LEFT = 0x01
        const val RIGHT = 0x02
    }
}
