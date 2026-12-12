package com.claudesk.companion.ui.keyboard

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.claudesk.companion.hid.DebugSequences
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState

/**
 * Keyboard & mouse mode: a "Type here" target that brings up the soft keyboard on our own
 * [HidInputConnection]; what the keyboard sends is typed on the Mac ([HidImeSink]). Typed text is not
 * echoed (no local text; `input-device-first`). The label says where typing goes: to the Mac only
 * while the link is ready, otherwise nothing is sent (prior `visible-block-over-silent-buffer`). Above
 * it, Launch Claudesk; below it, the [ModifierRow], whose armed modifiers also apply to the next
 * Gboard key. Both are disabled until the link is ready. WP5 adds the trackpoint.
 */
@Composable
fun KeyboardMode(modifier: Modifier = Modifier) {
    val debuggable = (LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val dryRun by HidHub.dryRun.collectAsState()
    val ready = HidHub.state.collectAsState().value == HidState.Connected
    val enabled = controlsEnabled(ready, dryRun)
    var lastCall by remember { mutableStateOf("—") }
    var focused by remember { mutableStateOf(false) }
    var restartKey by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    val mods = remember { mutableStateOf(ModifierRowState()) }
    val sink =
        remember {
            HidImeSink(onLogged = { line -> lastCall = line }, mods = { mods.value }, setMods = { mods.value = it })
        }

    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (dryRun) {
            Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
        }
        OutlinedButton(
            onClick = { KeyboardActions.launchClaudesk() },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(LaunchClaudesk.LABEL) }
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(12.dp),
                ).clickable {
                    if (focused) restartKey++ else focusRequester.requestFocus()
                }.hidTextInput(sink, restartKey)
                .onFocusChanged { focused = it.isFocused }
                .focusRequester(focusRequester)
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                typeAreaLabel(focused, ready, dryRun),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (debuggable) {
            // Kinds and lengths only, never the text (ImeCall.logLine).
            Text(
                "Last IME call: $lastCall",
                Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            HidDebugButtons()
        }
        ModifierRow(
            mods = mods.value,
            onMods = { mods.value = it },
            onKey = { key -> mods.value = KeyboardActions.pressRowKey(key, mods.value) },
            enabled = enabled,
        )
    }
}

/** What the type area says (pure; `TypeAreaLabelTest`). "Type here" is also what device checks tap. */
fun typeAreaLabel(
    focused: Boolean,
    ready: Boolean,
    dryRun: Boolean,
): String =
    when {
        !focused -> TYPE_HERE
        dryRun -> "Dry run — nothing is sent"
        ready -> "Typing goes to the Mac"
        else -> "Not connected — nothing is sent"
    }

const val TYPE_HERE = "Type here"

/**
 * Whether Launch Claudesk and the modifier row take input: only while the link is ready (prior
 * `visible-block-over-silent-buffer`), or in a dry run, where nothing reaches the Mac and phone-side
 * checks need them. Pure (`TypeAreaLabelTest`).
 */
fun controlsEnabled(
    ready: Boolean,
    dryRun: Boolean,
): Boolean = ready || dryRun

/**
 * WP3.7 device check, debug builds only: fixed sequences straight to `HidService` (not companion UI,
 * so not through `ClaudeskActions`). Labels are what the adb drivers look for; they type into
 * whatever window has focus on the Mac, so every driver checks the Mac side first
 * (`scripts/lib-mac-focus.sh`).
 */
@Composable
private fun HidDebugButtons() {
    // Enabled only when the link is ready for keys (prior visible-block-over-silent-buffer).
    val ready = HidHub.state.collectAsState().value == HidState.Connected
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { HidHub.send(DebugSequences.HELLO) }, enabled = ready) { Text(HELLO_LABEL) }
        OutlinedButton(onClick = { HidHub.send(DebugSequences.CMD_SHIFT_O) }, enabled = ready) { Text("⌘⇧O") }
        OutlinedButton(onClick = { HidHub.send(DebugSequences.CMD_ENTER) }, enabled = ready) { Text("⌘↵") }
    }
}

private const val HELLO_LABEL = "Type \"hello\""
