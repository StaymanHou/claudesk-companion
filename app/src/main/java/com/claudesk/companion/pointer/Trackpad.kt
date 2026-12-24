package com.claudesk.companion.pointer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The pointer half of Keyboard & mouse mode (WP5, spec revision R1–R4): a laptop-style **trackpad** with
 * dedicated Left/Right click below it.
 * - One finger moves the pointer by its movement (position control), and the pointer stops when the
 *   finger stops. Lift and re-place to go further.
 * - Two fingers scroll.
 * - A tap on the pad does nothing (operator): clicks come only from the buttons. Hold Left and move a
 *   finger on the pad to drag.
 *
 * Every gesture goes through [controller], whose `finally`s stop a gesture that is cancelled (the
 * controls disable when the link drops, the keyboard comes up, the app leaves). Disabled unless
 * [enabled] (prior `visible-block-over-silent-buffer`). [motion] makes a fresh [PointerMotion] for each
 * touch, so the speed in force when the finger lands applies to that touch.
 */
@Composable
fun PointerPad(
    controller: PointerController,
    enabled: Boolean,
    motion: () -> PointerMotion,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Pad(controller, enabled, motion, Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth().height(BUTTON_HEIGHT), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClickButton(LEFT_CLICK, PointerController.LEFT, controller, enabled, Modifier.weight(1f))
            ClickButton(RIGHT_CLICK, PointerController.RIGHT, controller, enabled, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Pad(
    controller: PointerController,
    enabled: Boolean,
    motion: () -> PointerMotion,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val newMotion by rememberUpdatedState(motion)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .background(colors.surfaceVariant.copy(alpha = if (enabled) 0.35f else 0.12f), PAD_SHAPE)
            .border(1.dp, colors.outline.copy(alpha = alphaFor(enabled)), PAD_SHAPE)
            .clearAndSetSemantics {
                contentDescription = TRACKPAD
                if (!enabled) disabled()
            }.pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val dp = density.density
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var finger = down.position
                    var twoFingers = false
                    // One finger: move the pointer until it lifts, or until a second finger lands.
                    controller.track(
                        scope,
                        newMotion(),
                        frame = { withFrameNanos { it } },
                        position = { Vec2(finger.x / dp, finger.y / dp) },
                    ) {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } >= 2) {
                                twoFingers = true
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            finger = change.position
                            event.changes.forEach { it.consume() }
                        }
                    }
                    if (!twoFingers) return@awaitEachGesture
                    // Two fingers: scroll by their midpoint's movement until fewer than two remain (TwoFingerScroll).
                    val twoFinger = TwoFingerScroll(currentEvent.changes.pressedAt())
                    controller.scroll(ScrollMapper()) { move ->
                        while (!twoFinger.ended) {
                            val event = awaitPointerEvent()
                            twoFinger.event(event.changes.pressedAt())?.let { d ->
                                move(event.changes.first().uptimeMillis * NANOS_PER_MILLI, d.x / dp, d.y / dp)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                    // Down to one finger (or none): swallow the rest of the touch.
                    while (currentEvent.changes.any { it.pressed }) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            PAD_HINT,
            color = colors.onSurfaceVariant.copy(alpha = if (enabled) 0.5f else 0.25f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

/** A mouse button: a tap clicks, a press-and-hold holds the button down (a drag, with a finger on the pad). */
@Composable
private fun ClickButton(
    label: String,
    bit: Int,
    controller: PointerController,
    enabled: Boolean,
    modifier: Modifier,
) {
    var pressed by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxHeight()
            .background(if (pressed && enabled) colors.primary else Color.Transparent, BUTTON_SHAPE)
            .border(1.dp, colors.outline.copy(alpha = alphaFor(enabled)), BUTTON_SHAPE)
            .clearAndSetSemantics {
                // One node for the button: its label, role and enabled state (a device check reads `enabled`).
                contentDescription = label
                role = Role.Button
                if (!enabled) disabled()
            }.pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown().also { it.consume() }
                    pressed = true
                    try {
                        controller.holdButton(bit) { awaitLift(down.id) }
                    } finally {
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (pressed && enabled) colors.onPrimary else colors.onSurface.copy(alpha = alphaFor(enabled)),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/**
 * Wait until pointer [id] lifts, wherever it is now. Unlike `waitForUpOrCancellation`, a finger that slides
 * off the button (a thumb drifting during a hold-Left drag) keeps the hold; only a lift (or a pointer
 * that disappears from the stream) ends it. Cancellation still propagates, so `holdButton`'s `finally`
 * releases the button when the gesture is cancelled (link drop, keyboard up, app gone).
 */
private suspend fun AwaitPointerEventScope.awaitLift(id: PointerId) {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return
        if (!change.pressed) return
    }
}

/** The pressed fingers of an event: id → position (px). */
private fun List<PointerInputChange>.pressedAt(): Map<Long, Vec2> =
    filter { it.pressed }.associate { it.id.value to Vec2(it.position.x, it.position.y) }

private fun alphaFor(enabled: Boolean) = if (enabled) 1f else 0.38f

/** Labels the device drivers look for (uiautomator content-desc). They send HID input: see check-adb-input-safety.sh. */
const val TRACKPAD = "Trackpad"
const val LEFT_CLICK = "Left click"
const val RIGHT_CLICK = "Right click"

private const val PAD_HINT = "Trackpad\ntwo fingers scroll"
private val BUTTON_HEIGHT = 72.dp
private val PAD_SHAPE = RoundedCornerShape(12.dp)
private val BUTTON_SHAPE = RoundedCornerShape(10.dp)
private const val NANOS_PER_MILLI = 1_000_000L
