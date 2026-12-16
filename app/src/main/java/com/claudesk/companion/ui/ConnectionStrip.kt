package com.claudesk.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.ui.password.MacPasswordSheet
import com.claudesk.companion.ui.password.PASSWORD_KEY

/** What the strip's buttons do that needs the Activity (permission dialog, system Bluetooth dialog, starting the service). */
class StripActions(
    val askPermission: () -> Unit,
    val turnOnBluetooth: () -> Unit,
    val connect: () -> Unit,
    val pair: () -> Unit,
)

/**
 * The connection strip on every screen (spec AC21): the live [HidState] in words, the last notice, one
 * contextual button (Allow / Turn on / Reconnect / Connect), and "Mac", which opens the Mac panel. One
 * line plus a small panel, not a status screen (`input-device-first`).
 */
@Composable
fun ConnectionStrip(actions: StripActions) {
    val state by HidHub.state.collectAsState()
    val notice by HidHub.notice.collectAsState()
    val stopped by HidHub.userStopped.collectAsState()
    val paired by HidHub.paired.collectAsState()
    val dryRun by HidHub.dryRun.collectAsState()
    val run by HidHub.textRun.collectAsState()
    var panel by remember { mutableStateOf(false) }
    var passwordSheet by remember { mutableStateOf(false) }
    val view = stripView(state, notice, stopped, paired, run)

    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(view.text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                view.notice?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            view.action?.let { a ->
                TextButton(onClick = {
                    when (a) {
                        StripAction.Allow -> actions.askPermission()
                        StripAction.TurnOn -> actions.turnOnBluetooth()
                        StripAction.Reconnect -> HidHub.reconnect()
                        StripAction.Connect -> actions.connect()
                        StripAction.Pair -> {
                            actions.pair()
                            panel = true
                        }
                        StripAction.Stop -> HidHub.stopTextRun()
                    }
                }) { Text(a.label) }
            }
            TextButton(onClick = { panel = true }) { Text("Mac") }
        }
    }
    if (panel) {
        MacPanel(view, stopped, paired, dryRun, actions, onPassword = {
            panel = false
            passwordSheet = true
        }) { panel = false }
    }
    if (passwordSheet) MacPasswordSheet(dryRun) { passwordSheet = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MacPanel(
    view: StripView,
    stopped: Boolean,
    paired: Boolean,
    dryRun: Boolean,
    actions: StripActions,
    onPassword: () -> Unit,
    onDismiss: () -> Unit,
) {
    val message by HidHub.pairing.collectAsState()
    var confirmForget by remember { mutableStateOf(false) }
    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(FORGET_TITLE) },
            text = { Text(FORGET_BODY) },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    HidHub.forget()
                }) { Text("Forget", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } },
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // A sheet is its own window: repeat the dry-run banner so it shows and dry_tap can drive the panel.
            if (dryRun) {
                Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
            }
            Text("Mac", style = MaterialTheme.typography.titleLarge)
            Text(view.text, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (stopped) {
                Button(onClick = {
                    actions.connect()
                    onDismiss()
                }, Modifier.fillMaxWidth()) { Text("Connect") }
            } else {
                Button(onClick = {
                    HidHub.disconnect()
                    onDismiss()
                }, Modifier.fillMaxWidth()) { Text("Disconnect") }
            }
            OutlinedButton(onClick = { actions.pair() }, Modifier.fillMaxWidth()) { Text("Pair a Mac") }
            // Destructive, so it asks first (operator, 2026-12-11: "forgetting a pairing needs a confirmation modal gate").
            OutlinedButton(onClick = { confirmForget = true }, Modifier.fillMaxWidth(), enabled = paired) { Text("Forget this Mac") }
            // M3 WP3: the stored Mac password lives here, with the Mac's other settings, not on the input surface.
            OutlinedButton(onClick = onPassword, Modifier.fillMaxWidth()) { Text(PASSWORD_KEY) }
            message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

const val FORGET_TITLE = "Forget this Mac?"
const val FORGET_BODY =
    "The phone stops being this Mac's keyboard until you pair again with Pair a Mac. " +
        "Removing the pairing on the phone and the Mac is a separate step."
