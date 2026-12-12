package com.claudesk.companion.ui.keyboard

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * The keys a soft keyboard lacks (arch → "The modifier row"), two rows of six, each at least 48 dp tall:
 * `⌘ ⌥ ⌃ ⇧ Esc Tab` / `← ↑ ↓ → ⌫ ⏎`. Modifiers are sticky ([ModifierRowState]): off is outlined,
 * armed is filled, locked is filled and underlined, and the content description says which
 * ("⌘ armed"). Arrows and Delete repeat while held ([KeyRepeat]). Everything is disabled while
 * [enabled] is false (the link isn't ready; prior `visible-block-over-silent-buffer`).
 */
@Composable
fun ModifierRow(
    mods: ModifierRowState,
    onMods: (ModifierRowState) -> Unit,
    onKey: (RowKey) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (m in StickyMod.entries) {
                ModKey(m, mods.state(m), enabled, onTap = { onMods(mods.tap(m)) }, onLock = { onMods(mods.longPress(m)) })
            }
            RowKeyCap(RowKey.Esc, enabled, onKey)
            RowKeyCap(RowKey.Tab, enabled, onKey)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (k in listOf(RowKey.Left, RowKey.Up, RowKey.Down, RowKey.Right, RowKey.Delete, RowKey.Return)) {
                RowKeyCap(k, enabled, onKey)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.ModKey(
    m: StickyMod,
    state: ModState,
    enabled: Boolean,
    onTap: () -> Unit,
    onLock: () -> Unit,
) {
    val on = state != ModState.Off
    Cap(
        text = m.cap,
        description = "${m.cap} ${state.name.lowercase()}",
        filled = on,
        underlined = state == ModState.Locked,
        enabled = enabled,
        modifier =
            Modifier.combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onLongClick = onLock,
                onClick = onTap,
            ),
    )
}

@Composable
private fun RowScope.RowKeyCap(
    key: RowKey,
    enabled: Boolean,
    onKey: (RowKey) -> Unit,
) {
    val send = rememberUpdatedState { onKey(key) }
    val scope = rememberCoroutineScope()
    val gesture =
        if (key.repeats) {
            // One key on press, then KeyRepeat.whileHeld's schedule until the finger lifts.
            Modifier
                .semantics {
                    role = Role.Button
                    if (enabled) {
                        onClick {
                            send.value()
                            true
                        }
                    } else {
                        disabled()
                    }
                }.pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown()
                        val repeat = scope.launch { KeyRepeat.whileHeld({ send.value() }) }
                        waitForUpOrCancellation()
                        repeat.cancel()
                    }
                }
        } else {
            @OptIn(ExperimentalFoundationApi::class)
            Modifier.combinedClickable(enabled = enabled, role = Role.Button, onClick = { send.value() })
        }
    Cap(key.cap, key.label, filled = false, underlined = false, enabled = enabled, modifier = gesture)
}

@Composable
private fun RowScope.Cap(
    text: String,
    description: String,
    filled: Boolean,
    underlined: Boolean,
    enabled: Boolean,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val fg =
        when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            filled -> colors.onPrimary
            else -> colors.onSurface
        }
    Box(
        Modifier
            .weight(1f)
            .height(52.dp)
            .background(if (filled && enabled) colors.primary else Color.Transparent, shape)
            .border(1.dp, if (enabled) colors.outline else colors.outline.copy(alpha = 0.38f), shape)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .then(modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = fg,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (filled) FontWeight.Bold else FontWeight.Normal,
            textDecoration = if (underlined) TextDecoration.Underline else null,
        )
    }
}
