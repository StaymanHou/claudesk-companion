package com.claudesk.companion.ui.password

import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.claudesk.companion.AppInfo
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.secrets.BeginStore
import com.claudesk.companion.secrets.BiometricGate
import com.claudesk.companion.secrets.PasswordRule
import com.claudesk.companion.secrets.PasswordVault
import com.claudesk.companion.secrets.PromptCopy
import com.claudesk.companion.secrets.PromptOutcome
import com.claudesk.companion.secrets.StoreResult
import com.claudesk.companion.secrets.VaultHub
import com.claudesk.companion.secrets.rememberBiometricGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * The Mac password sheet (M3 WBS 3.3; arch → Milestone 3 design detail → UI): the state line, Set or
 * Replace (one secure field with a reveal toggle, then the biometric prompt that encrypts), and Delete
 * behind a confirmation (prior `confirm-destructive-actions`). Replace needs no dialog: it's a deliberate
 * entry plus a biometric.
 *
 * - **`FLAG_SECURE`** on the activity's window and on the sheet's and dialog's own windows while the sheet
 *   is open: no screenshot and no Recents thumbnail of a revealed password.
 * - The typed password is read from the field into a `CharArray` only at Save, zeroed after the vault has
 *   it (or the prompt is cancelled), and the field is cleared on save and when the sheet closes. Never a
 *   `String`, never logged.
 * - One Set/Replace at a time: Save is disabled while a prompt is open.
 * - Vault work (Keystore, StrongBox) runs off the main thread.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacPasswordSheet(
    dryRun: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var vault by remember { mutableStateOf<PasswordVault?>(null) }
    LaunchedEffect(Unit) { vault = withContext(Dispatchers.Default) { VaultHub.vault(context) } }
    val state = vault?.state?.collectAsState()?.value

    val field = rememberTextFieldState()
    var reveal by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pending = remember { PendingStore() }
    val gateRef = remember { GateRef() }

    // Step 1 of a Set/Replace, also re-run by "Try face again": a fresh key and cipher, then the prompt.
    fun begin(
        v: PasswordVault,
        password: CharArray,
    ) {
        scope.launch {
            val g = gateRef.gate
            when (val begun = withContext(Dispatchers.Default) { v.beginStore() }) {
                is BeginStore.Ready ->
                    if (g != null) {
                        pending.put(begun.session, password)
                        g.launch(begun.session.cipher, PromptCopy.SET)
                    } else {
                        password.fill('\u0000')
                        busy = false
                    }
                is BeginStore.Failed -> {
                    password.fill('\u0000')
                    message = PasswordSheetModel.failureMessage(begun.reason)
                    busy = false
                }
            }
        }
    }

    val gate =
        rememberBiometricGate { outcome ->
            val p = pending.take() ?: return@rememberBiometricGate
            val v = vault
            if (outcome is PromptOutcome.TryAgain && v != null) {
                // The prompt closed; open it again with a fresh cipher so the face sensor gets a new window.
                // The typed password stays pending (not zeroed) for the retry.
                begin(v, p.password)
            } else if (outcome is PromptOutcome.Authenticated && v != null) {
                scope.launch {
                    val result =
                        try {
                            withContext(Dispatchers.Default) { v.store(p.session, p.password) }
                        } finally {
                            p.zero()
                        }
                    message = PasswordSheetModel.storeMessage(result)
                    if (result == StoreResult.Stored) {
                        field.clearText()
                        reveal = false
                    }
                    busy = false
                }
            } else {
                p.zero()
                message = PasswordSheetModel.promptMessage(outcome)
                busy = false
            }
        }
    gateRef.gate = gate

    SecureWindow()
    DisposableEffect(Unit) {
        onDispose {
            // Leaving the sheet: clear the field, drop a pending password, close a prompt still open.
            field.clearText()
            pending.take()?.let {
                it.zero()
                gate.cancel()
                // The launcher's callback goes away with the sheet, so no result follows: say so here.
                Log.i(AppInfo.LOG_TAG, "prompt result=dropped (sheet closed)")
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(DELETE_TITLE) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (dryRun) DryRunBanner()
                    Text(DELETE_BODY)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    val v = vault ?: return@TextButton
                    scope.launch {
                        val result = withContext(Dispatchers.Default) { v.clear() }
                        message = PasswordSheetModel.clearMessage(result)
                    }
                }) { Text(DELETE_CONFIRM, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    val verdict = PasswordRule.check(field.text)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The sheet is its own window: repeat the dry-run banner, so it's visible and dry_tap can drive it.
            if (dryRun) DryRunBanner()
            Text(SHEET_TITLE, style = MaterialTheme.typography.titleLarge)
            Text(PasswordSheetModel.stateLine(state, ZoneId.systemDefault()), color = MaterialTheme.colorScheme.onSurfaceVariant)
            PasswordField(field, reveal, enabled = !busy) { reveal = !reveal }
            PasswordSheetModel.refusal(verdict)?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val v = vault ?: return@Button
                        val text = field.text
                        busy = true
                        message = null
                        begin(v, CharArray(text.length) { text[it] })
                    },
                    enabled = PasswordSheetModel.saveEnabled(verdict, busy, state),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(PasswordSheetModel.actionLabel(state)) }
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    enabled = PasswordSheetModel.canDelete(state) && !busy,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(DELETE_KEY) }
            }
            PasswordSheetModel.notice(state, message)?.let {
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                "The Unlock key types it at the Mac's FileVault screen after a fingerprint or face check. It never presses Enter.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PasswordField(
    field: TextFieldState,
    reveal: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    OutlinedSecureTextField(
        state = field,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(FIELD_LABEL) },
        textObfuscationMode = if (reveal) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        trailingIcon = { TextButton(onClick = onToggle) { Text(if (reveal) HIDE else SHOW) } },
    )
}

@Composable
private fun DryRunBanner() {
    Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
}

/** `FLAG_SECURE` on the activity's window while the sheet is shown, cleared when it leaves. */
@Composable
private fun SecureWindow() {
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** The sheet's gate, for the "Try face again" retry started from inside the gate's own callback. */
private class GateRef {
    var gate: BiometricGate? = null
}

/** The Set waiting at the prompt: its session and the password copied from the field, zeroed when done. */
private class PendingStore {
    class Pending(
        val session: PasswordVault.StoreSession,
        val password: CharArray,
    ) {
        fun zero() = password.fill('\u0000')
    }

    private var pending: Pending? = null

    fun put(
        session: PasswordVault.StoreSession,
        password: CharArray,
    ) {
        pending?.zero()
        pending = Pending(session, password)
    }

    fun take(): Pending? = pending.also { pending = null }
}

/** Labels the device drivers look for. */
const val PASSWORD_KEY = "Mac password"
const val SHEET_TITLE = "Mac password"
const val FIELD_LABEL = "Mac password"
const val SHOW = "Show"
const val HIDE = "Hide"
const val DELETE_KEY = "Delete"
const val DELETE_TITLE = "Delete the Mac password?"
const val DELETE_BODY = "The phone forgets the stored Mac password. The Unlock key won't work until you set it again."
const val DELETE_CONFIRM = "Delete"
