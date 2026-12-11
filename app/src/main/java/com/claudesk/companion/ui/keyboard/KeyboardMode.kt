package com.claudesk.companion.ui.keyboard

import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.claudesk.companion.AppInfo
import com.claudesk.companion.hid.DebugSequences
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState

/**
 * Keyboard & mouse mode, WP2 probe form: a "Type here" target that brings up the soft keyboard on
 * our own [HidInputConnection], with every call logged to logcat (`IME …` under tag `Companion`).
 * Typed text is not echoed (no local text; `input-device-first`): only the last call is shown, for
 * the probe. WP3/WP4 replace the logging sink with `HidService`, WP4/WP5 add the modifier row and
 * the trackpoint.
 */
@Composable
fun KeyboardMode(modifier: Modifier = Modifier) {
    val debuggable = (LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    var lastCall by remember { mutableStateOf("—") }
    var sentinel by remember { mutableStateOf(false) }
    var visiblePassword by remember { mutableStateOf(true) }
    var focused by remember { mutableStateOf(false) }
    var restartKey by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    val sink =
        remember {
            ImeCallSink { call ->
                val line = call.logLine()
                Log.d(AppInfo.LOG_TAG, "IME $line")
                if (call !is ImeCall.Other && call !is ImeCall.ReportedSelection) lastCall = line
            }
        }

    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                }.hidTextInput(sink, sentinel, restartKey, visiblePassword)
                .onFocusChanged { focused = it.isFocused }
                .focusRequester(focusRequester)
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (focused) "Typing goes to the Mac" else "Type here",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Text(
            "Last IME call: $lastCall",
            Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (debuggable) {
            HidDebugButtons()
            ProbeSwitch("Empty-editor sentinel", sentinel) { sentinel = it }
            ProbeSwitch("Visible-password variation", visiblePassword) { visiblePassword = it }
        }
    }
}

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

/** A labelled, whole-row switch (debug-only probe controls; the row is the click target). */
@Composable
private fun ProbeSwitch(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}
