package com.claudesk.companion.ui.companion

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.claudesk.companion.companion.CompanionController
import com.claudesk.companion.companion.CompanionHub
import com.claudesk.companion.companion.CompanionKey
import com.claudesk.companion.companion.Press
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.ui.keyboard.KeyRepeat
import com.claudesk.companion.ui.keyboard.controlsEnabled
import kotlinx.coroutines.delay

/**
 * Companion mode (M4 WP3; layout decided at spec review, `docs/reference/m4-wp3-companion-layout/` v4,
 * the WIP's "Layout decisions" govern):
 * - top: the shortcut row (Esc, ⌘Tab, ⌘Space, ⌃↑, ⌘C, ⌘V, ⌘Z, ⋯), then the agent tiles, 5 + 4, blank,
 *   read left to right like Claudesk's filmstrip (⌘⇧1…9); the last one sent is outlined;
 * - middle: the scroll strip on the left (left thumb; Phase 2), the typing keys `1`–`5` / `A B C ⏎`
 *   (prior `group-keys-by-effect`), and the arrows, ← and → two rows tall;
 * - bottom: one Dictate/Send key across the row (right thumb). Dictation is WP5 and swipe-to-send is
 *   Phase 2, so for now a tap only says so.
 * Every key is disabled until the link is ready, or in the debug dry run (prior
 * `visible-block-over-silent-buffer`), and calls only [CompanionController] → `ClaudeskActions`.
 */
@Composable
fun CompanionMode(
    modifier: Modifier = Modifier,
    controller: CompanionController = CompanionHub.controller,
) {
    val dryRun by HidHub.dryRun.collectAsState()
    val ready = HidHub.state.collectAsState().value == HidState.Connected
    val enabled = controlsEnabled(ready, dryRun)
    val lastAgent by controller.lastAgent.collectAsState()
    val press: (CompanionKey, Boolean) -> Press = { k, repeat -> controller.press(k, repeat) }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (dryRun) {
            Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
        }
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (k in CompanionKey.SHORTCUTS) {
                Key(k, enabled, press, Modifier.weight(if (k == CompanionKey.CmdSpace) 1.3f else 1f).fillMaxHeight(), fontSize = 13)
            }
            // The usage record's menu (Phase 3).
            Cap("⋯", "More", enabled = false, Modifier.weight(0.7f).fillMaxHeight())
        }
        AgentTiles(enabled, lastAgent, press)
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ScrollStripSlot(Modifier.padding(start = STRIP_EDGE_INSET).width(STRIP_WIDTH).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TypingKeys(enabled, press)
                ArrowKeys(enabled, press)
            }
        }
        DictateSendKey(enabled, Modifier.fillMaxWidth().height(88.dp))
    }
}

@Composable
private fun AgentTiles(
    enabled: Boolean,
    lastAgent: Int,
    press: (CompanionKey, Boolean) -> Press,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in CompanionKey.AGENTS.chunked(TILES_PER_ROW)) {
            Row(Modifier.fillMaxWidth().height(TILE_HEIGHT), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in row) Tile(k, enabled, outlined = k.workspace == lastAgent, press, Modifier.weight(1f).fillMaxHeight())
                repeat(TILES_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ColumnScope.TypingKeys(
    enabled: Boolean,
    press: (CompanionKey, Boolean) -> Press,
) {
    Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in CompanionKey.TOKEN_ROW_1) Key(k, enabled, press, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in CompanionKey.TOKEN_ROW_2) Key(k, enabled, press, Modifier.weight(1f).fillMaxHeight())
            // ⏎ takes the last two columns: it adds to the prompt like the tokens (prior group-keys-by-effect).
            Key(CompanionKey.Enter, enabled, press, Modifier.weight(2f).fillMaxHeight())
        }
    }
}

@Composable
private fun ColumnScope.ArrowKeys(
    enabled: Boolean,
    press: (CompanionKey, Boolean) -> Press,
) {
    Row(Modifier.fillMaxWidth().weight(ARROWS_WEIGHT), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Key(CompanionKey.Left, enabled, press, Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Key(CompanionKey.Up, enabled, press, Modifier.fillMaxWidth().weight(1f))
            Key(CompanionKey.Down, enabled, press, Modifier.fillMaxWidth().weight(1f))
        }
        Key(CompanionKey.Right, enabled, press, Modifier.weight(1f).fillMaxHeight())
    }
}

/** The scroll strip's place (left thumb, inset from the back-gesture edge). It scrolls from Phase 2. */
@Composable
private fun ScrollStripSlot(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .background(colors.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
            .border(1.dp, colors.outline.copy(alpha = 0.38f), RoundedCornerShape(28.dp))
            .semantics { contentDescription = "Scroll strip" },
        contentAlignment = Alignment.Center,
    ) {
        Text("▲\n\n\n▼", color = colors.onSurfaceVariant.copy(alpha = 0.38f), textAlign = TextAlign.Center)
    }
}

/**
 * The one Dictate/Send key (spec "Layout decisions"). Phase 1 shows only its place: dictation comes in WP5
 * and swipe-to-send in Phase 2, so a tap says that and sends nothing.
 */
@Composable
private fun DictateSendKey(
    enabled: Boolean,
    modifier: Modifier,
) {
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(hint) {
        if (hint) {
            delay(HINT_MS)
            hint = false
        }
    }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .border(1.dp, if (enabled) colors.outline else colors.outline.copy(alpha = 0.38f), KEY_SHAPE)
            .clickable(enabled = enabled, role = Role.Button) { hint = true }
            .semantics(mergeDescendants = true) { contentDescription = "Dictate" },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Dictate", color = colors.onSurface.copy(alpha = if (enabled) 1f else 0.38f), fontSize = 20.sp)
            Text(
                if (hint) DICTATE_LATER else "tap: dictate · swipe up: send ⌘↵",
                color = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f),
                fontSize = 12.sp,
            )
        }
    }
}

/** One Companion key: the press (arrows repeat while held, cancelled in a `finally`), its haptic, its description. */
@Composable
private fun Key(
    key: CompanionKey,
    enabled: Boolean,
    press: (CompanionKey, Boolean) -> Press,
    modifier: Modifier,
    fontSize: Int = 22,
) {
    val haptic = LocalHapticFeedback.current
    val onPress = rememberUpdatedState(press)
    val scope = rememberCoroutineScope()
    val gesture =
        if (key.repeats) {
            Modifier
                .semantics {
                    role = Role.Button
                    if (enabled) {
                        onClick {
                            feel(haptic, onPress.value(key, false))
                            true
                        }
                    } else {
                        disabled()
                    }
                }.pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown()
                        var first = true
                        // The first send is the press (logged, felt); KeyRepeat's later ones are its repeats.
                        KeyRepeat.during(scope, {
                            val r = onPress.value(key, !first)
                            if (first) feel(haptic, r)
                            first = false
                        }) { waitForUpOrCancellation() }
                    }
                }
        } else {
            Modifier.clickable(enabled = enabled, role = Role.Button) { feel(haptic, onPress.value(key, false)) }
        }
    Cap(key.cap, key.description, enabled, modifier.then(gesture), fontSize = fontSize)
}

@Composable
private fun Tile(
    key: CompanionKey,
    enabled: Boolean,
    outlined: Boolean,
    press: (CompanionKey, Boolean) -> Press,
    modifier: Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val edge =
        when {
            !enabled -> colors.outline.copy(alpha = 0.38f)
            outlined -> colors.onSurface
            else -> colors.outline
        }
    Column(
        modifier
            .background(colors.surfaceVariant.copy(alpha = if (enabled) 0.35f else 0.12f), TILE_SHAPE)
            .border(if (outlined && enabled) 2.dp else 1.dp, edge, TILE_SHAPE)
            .clickable(enabled = enabled, role = Role.Button) { feel(haptic, press(key, false)) }
            .semantics(mergeDescendants = true) { contentDescription = key.description },
    ) {
        // A window's title bar: the tile reads as a screen, like a filmstrip thumbnail, with no number on it.
        Box(Modifier.fillMaxWidth().height(8.dp).border(Dp.Hairline, edge.copy(alpha = 0.5f)))
    }
}

@Composable
private fun Cap(
    text: String,
    description: String,
    enabled: Boolean,
    modifier: Modifier,
    fontSize: Int = 22,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .border(1.dp, if (enabled) colors.outline else colors.outline.copy(alpha = 0.38f), KEY_SHAPE)
            .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f), fontSize = fontSize.sp, maxLines = 1)
    }
}

/** A press that went out feels like a key; one that didn't (refused, no link) feels like a refusal. */
private fun feel(
    haptic: HapticFeedback,
    r: Press,
) = haptic.performHapticFeedback(if (r.sent) HapticFeedbackType.VirtualKey else HapticFeedbackType.Reject)

private val KEY_SHAPE = RoundedCornerShape(12.dp)
private val TILE_SHAPE = RoundedCornerShape(6.dp)
private val TILE_HEIGHT = 64.dp
private const val TILES_PER_ROW = 5
private const val ARROWS_WEIGHT = 1.1f

/** Android's back gesture claims ~30 dp at each edge (`dumpsys window` systemGestures); 16 dp padding + this clears it. */
private val STRIP_EDGE_INSET = 14.dp
private val STRIP_WIDTH = 60.dp
private const val HINT_MS = 2_500L

/** What a tap on the Dictate/Send key says until dictation exists (WP5). */
const val DICTATE_LATER = "Dictation comes with WP5"
