package com.claudesk.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.QrScan

/**
 * The Claudesk panel (WP5 Phase 3, plan D-a): a bottom sheet from the strip's link line, beside the Mac panel, not a
 * settings screen (prior `input-device-first`). Pair (the scanner), the pairing's step, Cancel while it runs, and once
 * paired Pair again and Unpair, each confirmed in a dialog first (prior `confirm-destructive-actions`). No address,
 * name or fingerprint on screen. Tags (`claudesk-panel-*`) are for device checks.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ClaudeskPanel(
    scanQr: () -> Unit,
    askLocalNetwork: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val paired by LinkHub.paired.collectAsState()
    val link by LinkHub.state.collectAsState()
    val pairing by LinkHub.pairing.collectAsState()
    val identity by LinkHub.identity.collectAsState()
    val scan by QrScan.state.collectAsState()
    val dryRun by HidHub.dryRun.collectAsState()
    val view = claudeskPanelView(paired, link, pairing, identity, scan)
    var confirmUnpair by remember { mutableStateOf(false) }
    var confirmPairAgain by remember { mutableStateOf(false) }

    if (confirmUnpair) {
        ConfirmDialog(UNPAIR_TITLE, UNPAIR_BODY, PanelAction.Unpair.label, "unpair-confirm", dryRun, { confirmUnpair = false }) {
            LinkHub.unpair(context)
        }
    }
    if (confirmPairAgain) {
        ConfirmDialog(PAIR_AGAIN_TITLE, PAIR_AGAIN_BODY, "Scan a new code", "pair-again-confirm", dryRun, { confirmPairAgain = false }) {
            scanQr()
        }
    }
    val close = {
        LinkHub.clearPairingEnd() // an old "Paired." or failure doesn't greet the next opening (WP5 review MINOR)
        onDismiss()
    }
    // Fully open at once: half open, its fourth button (Claudesk out of reach) lay under the gesture bar (M8 WP2).
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .semantics { testTagsAsResourceId = true }
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // A sheet is its own window: repeat the dry-run banner so it shows and dry_tap can drive the panel.
            if (dryRun) {
                Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
            }
            Text(PANEL_TITLE, style = MaterialTheme.typography.titleLarge)
            Text(view.status, Modifier.testTag("claudesk-panel-status"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            view.step?.let {
                Text(it, Modifier.testTag("claudesk-panel-step"), style = MaterialTheme.typography.bodyMedium)
            }
            view.hint?.let {
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            view.actions.forEachIndexed { i, a ->
                val tag = Modifier.fillMaxWidth().testTag("claudesk-panel-${a.name.lowercase()}")
                val onClick = {
                    when (a) {
                        PanelAction.Pair -> scanQr()
                        PanelAction.PairAgain -> confirmPairAgain = true
                        PanelAction.Cancel -> LinkHub.cancelPairing()
                        PanelAction.Unpair -> confirmUnpair = true
                        PanelAction.AllowLocalNetwork -> askLocalNetwork()
                        PanelAction.ScanCode -> scanQr()
                        PanelAction.UseTailnet -> {
                            LinkHub.useTailnet()
                            close() // the strip shows how it goes
                        }
                    }
                }
                if (i == 0 && a != PanelAction.Unpair) {
                    Button(onClick = onClick, tag) { Text(a.label) }
                } else {
                    OutlinedButton(onClick = onClick, tag) { Text(a.label) }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    tag: String,
    dryRun: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A dialog is its own window too: the banner again, for dry_tap.
                if (dryRun) {
                    Text(
                        HidHub.DRY_RUN_BANNER,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Text(body)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }, Modifier.testTag(tag)) { Text(confirm, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss, Modifier.testTag("$tag-cancel")) { Text("Cancel") } },
    )
}
