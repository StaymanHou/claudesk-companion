package com.claudesk.companion.ui.companion

import android.os.SystemClock
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.claudesk.companion.DebugHooks
import com.claudesk.companion.companion.ClearArm
import com.claudesk.companion.companion.CompanionController
import com.claudesk.companion.companion.CompanionHub
import com.claudesk.companion.companion.CompanionKey
import com.claudesk.companion.companion.CompanionNotice
import com.claudesk.companion.companion.CompanionTiles
import com.claudesk.companion.companion.CompanionTuning
import com.claudesk.companion.companion.KeyContext
import com.claudesk.companion.companion.KeyTarget
import com.claudesk.companion.companion.LinkClaudeskActions
import com.claudesk.companion.companion.Press
import com.claudesk.companion.companion.ScrollGesture
import com.claudesk.companion.companion.SendSwipe
import com.claudesk.companion.companion.TileView
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.ScrollPanel
import com.claudesk.companion.ui.keyboard.KeyRepeat
import com.claudesk.companion.ui.keyboard.controlsEnabled
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Companion mode (M4 WP3; layout decided at spec review, `docs/reference/m4-wp3-companion-layout/` v4,
 * the WIP's "Layout decisions" govern):
 * - top: the shortcut row (Esc, ⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z, ⋯), then the agent tiles, 5 + 4, read left to
 *   right like Claudesk's filmstrip, its center stage outlined, and in the 10th slot the New workspace tile "+";
 * - middle (layout A, operator 2026-12-23, M5 WP7): five equal rows: `1`–`5`, `A B C ⏎` (prior
 *   `group-keys-by-effect`), two rows of short replies, and the arrows. The scroll strip and
 *   its panel toggle stand to their left ([ScrollColumn], left thumb);
 * - bottom: one Dictate/Send key across the row (right thumb): a tap starts or stops dictation (WP5), a
 *   swipe up sends the prompt.
 * Every key is disabled until its carrier is ready (prior `visible-block-over-silent-buffer`), and calls only
 * [CompanionController] → `ClaudeskActions`:
 * - **Claudesk link requests** ([CompanionKey.LINK]), enabled only while the link is up and never sent as keystrokes:
 *   the tiles, New workspace, Focus Claudesk, Clear, Restore, the tokens, ⏎, the short replies, the arrows, Esc, the
 *   scroll strip and Dictate/Send (M5 WP8). Each tile shows its workspace's name and status dot ([CompanionTiles]).
 * - **The Claudesk line** above the tiles holds Focus Claudesk, Clear and Restore (M5 WP7), RC (M6), and the last refusal ([LinkClaudeskActions.notice]:
 *   Claudesk's own words, a Reject haptic, cleared by the next link press or after [NOTICE_MS]).
 * - **HID:** only the shortcut row's chords, ready when the HID link is, or in the debug dry run.
 */
@Composable
fun CompanionMode(
    modifier: Modifier = Modifier,
    controller: CompanionController = CompanionHub.controller,
    link: LinkClaudeskActions = CompanionHub.link,
) {
    val dryRun by HidHub.dryRun.collectAsState()
    val ready = HidHub.state.collectAsState().value == HidState.Connected
    val hidReady = controlsEnabled(ready, dryRun)
    val linkUp = LinkHub.state.collectAsState().value is LinkState.Up
    val claudesk by LinkHub.view.collectAsState()
    val ctx = KeyContext.of(claudesk)
    val notice by link.notice.collectAsState()
    // While dictation is active, the keys that would leave the Prompt it goes to are off (M4 WP5 AC 8).
    val dictation by controller.dictation.view.collectAsState()
    val dictating = dictation.active
    // Leaving Companion mode (another mode, or the screen going away) stops listening (WP5 AC 12).
    DisposableEffect(controller) { onDispose { controller.dictation.leave() } }
    // RC opens the Claude app only while this screen is in front (M6).
    LifecycleResumeEffect(Unit) {
        CompanionHub.launcher.companionInFront = true
        onPauseOrDispose { CompanionHub.launcher.companionInFront = false }
    }
    val rcWaiting by link.handoff.waiting.collectAsState()
    val press: (CompanionKey, Boolean) -> Press = { k, repeat -> controller.press(k, repeat) }
    // One rule for every key: its carrier is ready (the link for link keys, HID for the rest), dictation allows it, and
    // Claudesk has something for it to act on.
    val target = KeyTarget.of(claudesk)
    val keyEnabled: (
        CompanionKey,
    ) -> Boolean = { k -> controller.enabled(k, dictating, linkUp, hidReady, ctx, dictation.workspaceId, rcWaiting) }
    var more by remember { mutableStateOf(false) }
    if (more) UsageSheet(dryRun) { more = false }

    // Test tags (the Dictate key's tone, M4 WP9) show as resource-ids in a uiautomator dump.
    Column(
        modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (dryRun) {
            Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
        }
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (k in CompanionKey.SHORTCUT_ROW_LAYOUT) {
                Key(
                    k,
                    keyEnabled(k),
                    press,
                    Modifier.weight(shortcutWeight(k)).fillMaxHeight(),
                    fontSize = 12,
                )
            }
            // The usage record (Phase 3). Reading it sends nothing, so it works with the link down.
            MoreKey(Modifier.weight(0.7f).fillMaxHeight()) { more = true }
        }
        ClaudeskLine(keyEnabled, ctx, controller, notice, if (linkUp) target else null, link, rcWaiting, press)
        AgentTiles(keyEnabled, ctx.tiles, press)
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScrollColumn(controller.scrollEnabled(linkUp, ctx), controller, Modifier.width(STRIP_WIDTH).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Link keys since M5 WP6 Phase 3: each key's own rule (the link + a workspace in focus), never HID
                // readiness (P3.verify-human.1: they stayed off without Bluetooth).
                TypingKeys(keyEnabled, press)
                PhraseKeys(keyEnabled, press)
                ArrowKeys(keyEnabled, press)
            }
        }
        DictateSendKey(controller.dictateEnabled(dictating, linkUp, ctx), controller, Modifier.fillMaxWidth().height(88.dp))
    }
}

/**
 * The Claudesk line (M5 WP6): Focus Claudesk, Clear, Restore (M5 WP7) and RC (M6; each only while the center-stage workspace
 * offers it, and Clear only on its second tap, [ClearArm]), and beside them the last thing Claudesk (or the link) refused, in its own
 * words, or else where the keys land ([target], Phase 3). A new notice buzzes Reject once; it clears after [NOTICE_MS]
 * unless a newer one replaced it.
 */
@Composable
private fun ClaudeskLine(
    enabled: (CompanionKey) -> Boolean,
    ctx: KeyContext,
    controller: CompanionController,
    notice: CompanionNotice?,
    target: KeyTarget?,
    link: LinkClaudeskActions,
    rcWaiting: Boolean,
    press: (CompanionKey, Boolean) -> Press,
) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(notice) {
        val n = notice ?: return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.Reject)
        delay(NOTICE_MS)
        link.clearNotice(n)
    }
    var arm by remember { mutableStateOf<ClearArm?>(null) }
    LaunchedEffect(arm) {
        if (arm == null) return@LaunchedEffect
        delay(ClearArm.WINDOW_MS)
        arm = null
    }
    val armed = arm != null && arm?.workspaceId == ctx.center
    val clear: (CompanionKey, Boolean) -> Press = { k, repeat ->
        val now = SystemClock.elapsedRealtime()
        val a = arm
        if (a != null && a.confirms(ctx.center, now)) {
            arm = null
            controller.press(k, repeat, on = a.workspaceId)
        } else {
            arm = ctx.center?.let { ClearArm(it, now) }
            controller.clearArmed()
            Press.Sent
        }
    }
    Row(
        Modifier.fillMaxWidth().height(44.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val focus = CompanionKey.FocusClaudesk
        Key(focus, enabled(focus), press, Modifier.width(56.dp).fillMaxHeight(), fontSize = LINE_KEY_SP, fit = true)
        if (controller.visible(CompanionKey.Clear, ctx)) {
            val k = CompanionKey.Clear
            Key(k, enabled(k), clear, Modifier.width(56.dp).fillMaxHeight(), LINE_KEY_SP, if (armed) "Clear?" else k.cap, armed, fit = true)
        }
        if (controller.visible(CompanionKey.Restore, ctx)) {
            val k = CompanionKey.Restore
            Key(k, enabled(k), press, Modifier.width(64.dp).fillMaxHeight(), fontSize = LINE_KEY_SP, fit = true)
        }
        if (controller.visible(CompanionKey.RemoteControl, ctx)) {
            val k = CompanionKey.RemoteControl
            Key(k, enabled(k), press, Modifier.width(48.dp).fillMaxHeight(), LINE_KEY_SP, if (rcWaiting) "RC…" else k.cap, fit = true)
        }
        Box(Modifier.weight(1f).fillMaxHeight().testTag("companion-notice"), contentAlignment = Alignment.CenterStart) {
            if (notice != null) {
                Text(
                    notice.text,
                    color = MaterialTheme.colorScheme.error,
                    // Claudesk's words can be a full sentence, and the keys take two thirds of the row: shrink before cutting.
                    fontSize = 11.sp,
                    lineHeight = 1.15.em,
                    autoSize = TextAutoSize.StepBased(MIN_NOTICE_SP.sp, 11.sp, 0.5.sp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (target != null) {
                Text(
                    target.text,
                    Modifier.testTag(target.tag),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AgentTiles(
    enabled: (CompanionKey) -> Boolean,
    tiles: List<TileView>,
    press: (CompanionKey, Boolean) -> Press,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The 10th slot is the New workspace tile (M4 WP8): a workspace-level function key, next to the workspaces.
        for (row in CompanionKey.TILES.chunked(TILES_PER_ROW)) {
            Row(Modifier.fillMaxWidth().height(TILE_HEIGHT), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in row) {
                    val t = if (k.workspace > 0) tiles[k.workspace - 1] else null
                    Tile(k, t, enabled(k), press, Modifier.weight(1f).fillMaxHeight())
                }
                repeat(TILES_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ColumnScope.TypingKeys(
    enabled: (CompanionKey) -> Boolean,
    press: (CompanionKey, Boolean) -> Press,
) {
    KeyRow {
        for (k in CompanionKey.TOKEN_ROW_1) Key(k, enabled(k), press, Modifier.weight(1f).fillMaxHeight())
    }
    KeyRow {
        for (k in CompanionKey.TOKEN_ROW_2) Key(k, enabled(k), press, Modifier.weight(1f).fillMaxHeight())
        // ⏎ takes the last two columns: it adds to the prompt like the tokens (prior group-keys-by-effect).
        Key(CompanionKey.Enter, enabled(CompanionKey.Enter), press, Modifier.weight(2f).fillMaxHeight())
    }
}

/** The short replies (M5 WP7): they type only, so ⏎ stays its own press. */
@Composable
private fun ColumnScope.PhraseKeys(
    enabled: (CompanionKey) -> Boolean,
    press: (CompanionKey, Boolean) -> Press,
) {
    for (row in listOf(CompanionKey.PHRASE_ROW_1, CompanionKey.PHRASE_ROW_2)) {
        KeyRow {
            for (k in row) Key(k, enabled(k), press, Modifier.weight(1f).fillMaxHeight(), fontSize = PHRASE_SP, fit = true)
        }
    }
}

@Composable
private fun ColumnScope.ArrowKeys(
    enabled: (CompanionKey) -> Boolean,
    press: (CompanionKey, Boolean) -> Press,
) {
    KeyRow {
        for (k in CompanionKey.ARROW_ROW) Key(k, enabled(k), press, Modifier.weight(1f).fillMaxHeight())
    }
}

/** One of the key block's equal rows. */
@Composable
private fun ColumnScope.KeyRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/**
 * The left column (layout A): the ◧/◨ toggle, which picks the panel, above the strip that scrolls it. The toggle sends
 * nothing itself and stays where it was left.
 */
@Composable
private fun ScrollColumn(
    enabled: Boolean,
    controller: CompanionController,
    modifier: Modifier,
) {
    val panel by controller.scrollPanel.collectAsState()
    val colors = MaterialTheme.colorScheme
    val pressed = remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("scroll-panel-${panel.wire}")
                .background(if (pressed.value) colors.surfaceVariant else Color.Transparent, KEY_SHAPE)
                .border(1.dp, if (enabled) colors.outline else colors.outline.copy(alpha = 0.38f), KEY_SHAPE)
                .keyInput("Scroll panel ${panel.wire}", enabled, false, pressed) { controller.toggleScrollPanel() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (panel == ScrollPanel.Left) "◧" else "◨",
                color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
                fontSize = 22.sp,
                maxLines = 1,
            )
        }
        ScrollStrip(enabled, panel, controller, Modifier.fillMaxWidth().weight(1f))
    }
}

/**
 * The scroll strip (left thumb): a drag scrolls the chosen panel over the link, the content following the finger, and a
 * flick keeps going ([scrollGestures]). It sits in Android's back-gesture edge, so it is excluded from that gesture.
 */
@Composable
private fun ScrollStrip(
    enabled: Boolean,
    panel: ScrollPanel,
    controller: CompanionController,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val active = remember { mutableStateOf(false) }
    Box(
        modifier
            .systemGestureExclusion()
            .background(
                colors.surfaceVariant.copy(
                    alpha =
                        if (active.value) {
                            0.8f
                        } else if (enabled) {
                            0.35f
                        } else {
                            0.12f
                        },
                ),
                STRIP_SHAPE,
            ).border(1.dp, if (enabled) colors.outline else colors.outline.copy(alpha = 0.38f), STRIP_SHAPE)
            .semantics {
                contentDescription = "Scroll strip"
                if (!enabled) disabled()
            }.pointerInput(enabled, panel) {
                if (enabled) scrollGestures(controller, active) { haptic.performHapticFeedback(HapticFeedbackType.Reject) }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "▲\n\n▼",
            color = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f),
            textAlign = TextAlign.Center,
            fontSize = 13.sp,
        )
    }
}

/**
 * The strip's touches: a drag scrolls, and letting go keeps the momentum with Android's own fling curve, so it feels
 * like scrolling on the phone (operator, M5 WP7). [ScrollGesture] decides; this only feeds it and animates the fling.
 * The scope ends with the strip (link down, panel toggled, mode left), which ends a fling too.
 */
private suspend fun PointerInputScope.scrollGestures(
    controller: CompanionController,
    active: MutableState<Boolean>,
    onRefused: () -> Unit,
) = coroutineScope {
    val decay = splineBasedDecay<Float>(this@scrollGestures)
    val gesture = ScrollGesture(controller::beginScroll, onRefused, DebugHooks::takeFling)
    var fling: Job? = null
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        gesture.press()
        fling?.cancel()
        val speed = VelocityTracker().apply { addPointerInputChange(down) }
        var last = down.position.y
        active.value = true
        try {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                speed.addPointerInputChange(change)
                if (!change.pressed) {
                    val f = gesture.release(speed.calculateVelocity().y / density) ?: break
                    fling = this@coroutineScope.launch { f.run(decay, density) }
                    break
                }
                val dy = change.position.y - last
                last = change.position.y
                change.consume()
                gesture.drag(change.uptimeMillis * NANOS_PER_MS, dy / density)
            }
        } finally {
            active.value = false
            gesture.end()
        }
    }
}

private suspend fun ScrollGesture.Fling.run(
    decay: DecayAnimationSpec<Float>,
    density: Float,
) {
    var last = 0f
    try {
        AnimationState(initialValue = 0f, initialVelocity = velocityDp * density).animateDecay(decay) {
            val dy = value - last
            last = value
            if (!drag(SystemClock.uptimeMillis() * NANOS_PER_MS, dy / density)) cancelAnimation()
        }
    } finally {
        end()
    }
}

/**
 * The one Dictate/Send key (spec "Layout decisions"). A tap is Dictate (M4 WP5; over the link since M5 WP8): it listens
 * for the workspace at center stage, and a second tap stops; each finished segment lands in that workspace's Prompt. A
 * swipe up is Send (operator: "B + drag fill"): the key fills as the thumb travels, a tick at the threshold
 * ([CompanionTuning.sendSwipeDp]), and only releasing past it sends ([SendSwipe]). While dictating, the same swipe
 * stops and sends once the last words have landed (M4 WP9), and a tap then cancels that send. Released short, it
 * springs back and logs `companion key=sendShort`. A long press while idle switches English / 中文 (M5 WP8). A resting thumb never moves, so it can't send.
 */
@Composable
private fun DictateSendKey(
    enabled: Boolean,
    controller: CompanionController,
    modifier: Modifier,
) {
    val dictation by controller.dictation.view.collectAsState()
    val voice by controller.dictation.voice.collectAsState()
    val fill = remember { mutableFloatStateOf(0f) }
    val armed = remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val slop = LocalViewConfiguration.current.touchSlop
    val holdMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val colors = MaterialTheme.colorScheme
    val tone = dictateTone(dictation)
    val (toneFill, toneEdge) = toneColors(tone, colors.outline)
    val onTap = {
        val r = controller.dictate()
        haptic.performHapticFeedback(if (r.sent) HapticFeedbackType.VirtualKey else HapticFeedbackType.Reject)
    }
    val onHold = {
        val r = controller.switchLanguage()
        haptic.performHapticFeedback(if (r.sent) HapticFeedbackType.LongPress else HapticFeedbackType.Reject)
    }
    Box(
        modifier
            // The state at a glance (M4 WP9): the whole key takes the tone's fill and edge.
            .background(if (enabled) toneFill else Color.Transparent, KEY_SHAPE)
            .border(
                if (tone == DictateTone.Idle) 1.dp else 2.dp,
                if (enabled || tone == DictateTone.NotTyped || tone == DictateTone.Error) toneEdge else colors.outline.copy(alpha = 0.38f),
                KEY_SHAPE,
            ).testTag(tone.tag)
            .semantics(mergeDescendants = true) {
                contentDescription = "Dictate"
                stateDescription = tone.state
                role = Role.Button
                if (enabled) {
                    onClick {
                        onTap()
                        true
                    }
                    customActions =
                        listOf(
                            CustomAccessibilityAction("Send") { controller.swipeSend().sent },
                            CustomAccessibilityAction("Switch to ${voice.language.other.label}") { controller.switchLanguage().sent },
                        )
                } else {
                    disabled()
                }
            }.pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val swipe = SendSwipe(CompanionTuning.sendSwipeDp * density, slop)
                    var end: SendSwipe.End? = null
                    // A long press switches the language, only while idle: while dictating, a long hold is still a tap.
                    var holdAt: Long? = down.uptimeMillis + holdMs
                    try {
                        while (true) {
                            val left = holdAt?.let { (it - SystemClock.uptimeMillis()).coerceAtLeast(1) }
                            val event = if (left == null) awaitPointerEvent() else withTimeoutOrNull(left) { awaitPointerEvent() }
                            if (event == null) {
                                holdAt = null
                                if (!controller.dictation.view.value.active && swipe.hold()) onHold()
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                end = swipe.release()
                                break
                            }
                            val d = change.position - down.position
                            if (swipe.move(d.x, d.y)) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            fill.floatValue = swipe.fill
                            armed.value = swipe.armed
                            change.consume()
                        }
                    } finally {
                        fill.floatValue = 0f
                        armed.value = false
                    }
                    when (end) {
                        SendSwipe.End.Tap -> onTap()
                        SendSwipe.End.Send -> {
                            val r = controller.swipeSend()
                            haptic.performHapticFeedback(if (r.sent) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
                        }
                        SendSwipe.End.Short -> controller.swipeShort()
                        SendSwipe.End.Held -> Unit // [onHold] already ran
                        null -> Unit // cancelled: nothing sent
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // The fill rises from the bottom as the thumb travels up; it brightens once releasing would send.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(fill.floatValue)
                .background(if (armed.value) colors.primary.copy(alpha = 0.35f) else colors.surfaceVariant, KEY_SHAPE),
        )
        val face = dictateFace(dictation, armed.value, voice)
        val alpha = if (enabled) 1f else 0.38f
        // Title, up to two body lines and the hint must fit the 88 dp key (verify-self: the hint was clipped once
        // the partial wrapped), so the body takes only the room left and the hint always shows.
        Column(
            Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                face.title,
                color = if (face.unsent) ERROR_RED else colors.onSurface.copy(alpha = alpha),
                fontSize = if (face.body == null) 20.sp else 14.sp,
                lineHeight = if (face.body == null) 24.sp else 17.sp,
                maxLines = 1,
            )
            face.body?.let { body ->
                // Bounded to the key: the partial is already its tail; untyped words scroll.
                Text(
                    body,
                    // Undelivered words stay readable while the link that lost them is down.
                    color = colors.onSurface.copy(alpha = if (face.unsent) 1f else alpha),
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    maxLines = if (face.unsent) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier.weight(1f, fill = false).let {
                            if (face.unsent) it.heightIn(max = 36.dp).verticalScroll(rememberScrollState()) else it
                        },
                )
            }
            Text(face.detail, color = colors.onSurfaceVariant.copy(alpha = alpha), fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
        }
    }
}

/** The Dictate key's fill and edge for [tone], from the pure [DictatePalette]; idle's edge is the theme's outline. */
private fun toneColors(
    tone: DictateTone,
    outline: Color,
): Pair<Color, Color> =
    (DictatePalette.fill(tone)?.let { Color(it) } ?: Color.Transparent) to (DictatePalette.edge(tone)?.let { Color(it) } ?: outline)

private val ERROR_RED = Color(DictatePalette.ERROR_RED)

/** One Companion key: its press (arrows repeat while held), its haptic, its description, all on one node. */
@Composable
private fun Key(
    key: CompanionKey,
    enabled: Boolean,
    press: (CompanionKey, Boolean) -> Press,
    modifier: Modifier,
    fontSize: Int = 22,
    cap: String = key.cap,
    /** Waiting for its second tap (Clear): a bright edge, never red (prior `red-means-error-only`). */
    armed: Boolean = false,
    /** Shrink a long caption to the key's width instead of cutting it (the short replies at large text sizes). */
    fit: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val onPress = rememberUpdatedState(press)
    val pressed = remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .background(if (pressed.value) colors.surfaceVariant else Color.Transparent, KEY_SHAPE)
            .border(
                if (armed) 2.dp else 1.dp,
                when {
                    !enabled -> colors.outline.copy(alpha = 0.38f)
                    armed -> colors.onSurface
                    else -> colors.outline
                },
                KEY_SHAPE,
            ).keyInput(key.description, enabled, key.repeats, pressed) { repeat ->
                val r = onPress.value(key, repeat)
                if (!repeat) feel(haptic, r)
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            cap,
            if (fit) Modifier.padding(horizontal = 4.dp) else Modifier,
            color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
            fontSize = fontSize.sp,
            autoSize = if (fit) TextAutoSize.StepBased(MIN_FIT_SP.sp, fontSize.sp, 0.5.sp) else null,
            maxLines = 1,
        )
    }
}

/**
 * One tile: an agent tile shows its workspace's name and status dot ([tile], from the link; M5 WP6), outlined when it
 * is Claudesk's center stage; New workspace shows "+". For device checks the tile's one (merged) node carries the test
 * tag `tile-<n>-<display_state>` (or `tile-<n>-empty`), with `-center` appended at center stage: a child's tag would be
 * merged away, and uiautomator shows no state-description (memory `uiautomator-no-state-description-use-testtag`).
 */
@Composable
private fun Tile(
    key: CompanionKey,
    tile: TileView?,
    enabled: Boolean,
    press: (CompanionKey, Boolean) -> Press,
    modifier: Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val onPress = rememberUpdatedState(press)
    val pressed = remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val outlined = tile?.centerStage == true
    val tag =
        when {
            tile == null -> null
            !tile.present -> "tile-${tile.slot}-empty"
            else ->
                "tile-${tile.slot}-${(tile.state ?: com.claudesk.companion.link.DisplayState.Unknown).wire}" +
                    if (outlined) "-center" else ""
        }
    val edge =
        when {
            !enabled -> colors.outline.copy(alpha = 0.38f)
            outlined -> colors.onSurface
            else -> colors.outline
        }
    Column(
        modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            // Clipped, so the square title bar's hairline stays inside the rounded corners.
            .clip(TILE_SHAPE)
            .background(colors.surfaceVariant.copy(alpha = tileAlpha(pressed.value, enabled)), TILE_SHAPE)
            .border(if (outlined && enabled) 2.dp else 1.dp, edge, TILE_SHAPE)
            .keyInput(key.description, enabled, repeats = false, pressed) { feel(haptic, onPress.value(key, false)) },
    ) {
        // A window's title bar: the tile reads as a screen, like a filmstrip thumbnail, with no number on it.
        Box(Modifier.fillMaxWidth().height(8.dp).border(Dp.Hairline, edge.copy(alpha = 0.5f)))
        if (tile?.present == true) {
            TileFace(tile, enabled, Modifier.fillMaxWidth().weight(1f))
        }
        // New workspace's "+" (M4 WP8): a screen with a plus on it, a new one. Agent tiles have no cap.
        if (key.cap.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    key.cap,
                    color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
                    fontSize = 26.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

/** A workspace's name (up to two lines, ellipsized) over its status dot, in Claudesk's filmstrip colours. */
@Composable
private fun TileFace(
    tile: TileView,
    enabled: Boolean,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val state = tile.state ?: com.claudesk.companion.link.DisplayState.Unknown
    Column(
        modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(
            tile.name.orEmpty(),
            color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
            fontSize = 11.sp,
            lineHeight = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Box(
            Modifier
                .width(10.dp)
                .height(10.dp)
                .background(Color(CompanionTiles.dotArgb(state)), RoundedCornerShape(5.dp)),
        )
    }
}

private fun tileAlpha(
    pressed: Boolean,
    enabled: Boolean,
): Float =
    when {
        pressed -> 0.8f
        enabled -> 0.35f
        else -> 0.12f
    }

/** ⋯: opens the usage sheet. Always enabled (it sends nothing); its description on its one node. */
@Composable
private fun MoreKey(
    modifier: Modifier,
    onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .border(1.dp, colors.outline, KEY_SHAPE)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) { contentDescription = MORE_KEY },
        contentAlignment = Alignment.Center,
    ) {
        Text("⋯", color = colors.onSurface, fontSize = 22.sp, maxLines = 1)
    }
}

/**
 * A key's input and its semantics: the description, the button role, the click action and the disabled
 * state in one merging `semantics` (a `uiautomator dump` still shows the description on a child of the
 * enabled/clickable node, as for Material's own buttons; `probes/m4wp3/companion_nodes.py` reads both).
 * A tap fires [onPress] on release inside the key (`repeat = false`); a key that [repeats] fires on
 * touch-down, synchronously, and then on `KeyRepeat`'s schedule (`repeat = true`) until the finger lifts,
 * the gesture is cancelled, or the key is disabled. [pressed] shows the press, and is reset in a `finally` (M2 WP4 rule).
 */
private fun Modifier.keyInput(
    description: String,
    enabled: Boolean,
    repeats: Boolean,
    pressed: MutableState<Boolean>,
    onPress: (repeat: Boolean) -> Unit,
): Modifier =
    semantics(mergeDescendants = true) {
        contentDescription = description
        role = Role.Button
        if (enabled) {
            onClick {
                onPress(false)
                true
            }
        } else {
            disabled()
        }
    }.pointerInput(enabled, repeats) {
        if (!enabled) return@pointerInput
        coroutineScope {
            awaitEachGesture {
                awaitFirstDown()
                pressed.value = true
                try {
                    if (repeats) {
                        KeyRepeat.during(this@coroutineScope, { onPress(false) }, { onPress(true) }) { waitForUpOrCancellation() }
                    } else if (waitForUpOrCancellation() != null) {
                        onPress(false)
                    }
                } finally {
                    pressed.value = false
                }
            }
        }
    }

/** A press that went out feels like a key; one that didn't (refused, no link) feels like a refusal. */
private fun feel(
    haptic: HapticFeedback,
    r: Press,
) = haptic.performHapticFeedback(if (r.sent) HapticFeedbackType.VirtualKey else HapticFeedbackType.Reject)

/** Room by label length, so "⌘Space" fits on the narrowest row (M4 WP3 verify-self: it showed "⌘Spac" at 1.3). */
private fun shortcutWeight(k: CompanionKey): Float =
    when (k) {
        CompanionKey.CmdSpace -> 1.55f
        CompanionKey.CmdTab -> 1.2f
        else -> 1f
    }

private val KEY_SHAPE = RoundedCornerShape(12.dp)
private const val NOTICE_MS = 6_000L
private val TILE_SHAPE = RoundedCornerShape(6.dp)
private val TILE_HEIGHT = 64.dp
private const val TILES_PER_ROW = 5
private const val LINE_KEY_SP = 13
private const val PHRASE_SP = 14
private const val MIN_FIT_SP = 9
private const val MIN_NOTICE_SP = 8

private val STRIP_WIDTH = 52.dp
private val STRIP_SHAPE = RoundedCornerShape(28.dp)

private const val NANOS_PER_MS = 1_000_000L
