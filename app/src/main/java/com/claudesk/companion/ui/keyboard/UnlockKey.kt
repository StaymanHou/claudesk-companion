package com.claudesk.companion.ui.keyboard

import android.os.SystemClock
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.Usage
import com.claudesk.companion.secrets.PasswordVault
import com.claudesk.companion.secrets.PromptFlow
import com.claudesk.companion.secrets.VaultHub
import com.claudesk.companion.secrets.rememberPromptFlow
import com.claudesk.companion.ui.password.MacPasswordSheet
import com.claudesk.companion.unlock.HidUnlocker
import com.claudesk.companion.unlock.UnlockEnd
import com.claudesk.companion.unlock.UnlockSteps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * The Unlock key (M3 WP4; arch → UI), next to Launch Claudesk: one tap, a fresh fingerprint or face, and
 * the stored password is typed on the Mac. **Never Enter by itself**: for 60 s after a fully typed password
 * the key turns into "⏎ Log in", and the operator's tap on it sends Return (operator, verify-human). The prompt
 * opens only from the tap (SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING), never on resume or on link-ready.
 * The run itself is [PromptFlow] + [UnlockSteps], unit-tested; this is only the view.
 */
@Composable
fun UnlockKey(
    ready: Boolean,
    dryRun: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var vault by remember { mutableStateOf<PasswordVault?>(null) }
    LaunchedEffect(Unit) { vault = withContext(Dispatchers.Default) { VaultHub.vault(context) } }
    val state = vault?.state?.collectAsState()?.value
    var sheet by remember { mutableStateOf(false) }

    // After a fully typed password the key offers "⏎ Log in" (UnlockKeyModel.loginOffered): set from the HID
    // thread, so a StateFlow; cleared by the window's end, other input, or a link drop.
    val typed = remember { MutableStateFlow<UnlockKeyModel.Typed?>(null) }
    val unlocker =
        remember {
            HidUnlocker(onTyped = { typed.value = UnlockKeyModel.Typed(SystemClock.elapsedRealtime(), HidHub.inputSeq.value) })
        }
    val typedAt by typed.collectAsState()
    val inputSeq by HidHub.inputSeq.collectAsState()
    val login = UnlockKeyModel.loginOffered(typedAt, SystemClock.elapsedRealtime(), inputSeq, ready)
    LaunchedEffect(typedAt, login) {
        val t = typedAt ?: return@LaunchedEffect
        if (!login) {
            typed.value = null
            return@LaunchedEffect
        }
        delay(UnlockKeyModel.LOGIN_WINDOW_MS - (SystemClock.elapsedRealtime() - t.atMs))
        typed.value = null
    }

    val flow =
        rememberPromptFlow<PasswordVault.UnlockSession, UnlockEnd> { end ->
            UnlockKeyModel.endMessage(end)?.let { HidHub.setNotice(it) }
            if (UnlockKeyModel.opensSheet(end)) sheet = true
        }
    val busy by flow.busy.collectAsState()

    val view = UnlockKeyModel.view(state, ready, busy, login)
    OutlinedButton(
        onClick = {
            when (view.action) {
                // A separate, deliberate press: Return only, and the offer ends with it.
                UnlockKeyAction.LogIn -> {
                    typed.value = null
                    HidHub.send(HidItem.Key(Usage.ENTER))
                }
                UnlockKeyAction.Unlock -> vault?.let { flow.start(UnlockSteps(it, unlocker)) }
                UnlockKeyAction.OpenSheet -> sheet = true
                null -> Unit
            }
        },
        enabled = view.enabled,
        modifier = modifier,
    ) { Text(UnlockKeyModel.label(view.action)) }
    if (sheet) MacPasswordSheet(dryRun) { sheet = false }
}
