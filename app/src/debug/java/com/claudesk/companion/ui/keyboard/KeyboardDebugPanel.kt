package com.claudesk.companion.ui.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.claudesk.companion.hid.DebugSequences
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState

/** Debug builds: the last IME call, and buttons that send fixed sequences (`check-hid-hello.sh`). The release twin is empty. */
@Composable
fun KeyboardDebugPanel(lastCall: String) {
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
