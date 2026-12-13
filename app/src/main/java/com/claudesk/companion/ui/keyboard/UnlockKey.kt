package com.claudesk.companion.ui.keyboard

import android.os.SystemClock
import android.util.Log
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.claudesk.companion.AppInfo
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.Usage
import com.claudesk.companion.secrets.FlowEnd
import com.claudesk.companion.secrets.GatePort
import com.claudesk.companion.secrets.PasswordVault
import com.claudesk.companion.secrets.PromptFlow
import com.claudesk.companion.secrets.VaultHub
import com.claudesk.companion.secrets.VaultState
import com.claudesk.companion.secrets.VaultThreads
import com.claudesk.companion.secrets.rememberBiometricGate
import com.claudesk.companion.ui.password.MacPasswordSheet
import com.claudesk.companion.ui.password.PasswordSheetModel
import com.claudesk.companion.unlock.HidUnlocker
import com.claudesk.companion.unlock.UnlockEnd
import com.claudesk.companion.unlock.UnlockSteps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** What the Unlock key does when tapped. */
enum class UnlockKeyAction { Unlock, OpenSheet, LogIn }

data class UnlockKeyView(
    val enabled: Boolean,
    val action: UnlockKeyAction?,
)

/** The Unlock key's rules (arch → Milestone 3 design detail → UI), pure so they are unit-tested. */
object UnlockKeyModel {
    /** How long the key offers "⏎ Log in" after a fully typed password (operator, M3 WP4 verify-human). */
    const val LOGIN_WINDOW_MS = 60_000L

    /** A fully typed password: when (ms, monotonic) and [HidHub.inputSeq] at that moment. */
    data class Typed(
        val atMs: Long,
        val inputSeq: Int,
    )

    /**
     * Whether the key offers "⏎ Log in" now: within [LOGIN_WINDOW_MS] of a fully typed password, with no
     * other input since (the input count unchanged) and the link still ready. Anything else ends the offer;
     * it never sends Return by itself (condition 5: the press is always the operator's).
     */
    fun loginOffered(
        typed: Typed?,
        nowMs: Long,
        inputSeq: Int,
        linkReady: Boolean,
    ): Boolean = typed != null && linkReady && inputSeq == typed.inputSeq && nowMs - typed.atMs in 0 until LOGIN_WINDOW_MS

    fun label(action: UnlockKeyAction?): String = if (action == UnlockKeyAction.LogIn) LOGIN_KEY else UNLOCK_KEY

    /**
     * - Stored: Unlock, enabled only while the link is ready (prior `visible-block-over-silent-buffer`;
     *   condition 5: a ready link is the paired Mac). The dry run does not enable it: a dry-run unlock
     *   still needs the link up, like a real one.
     * - Empty or Invalidated: enabled, and a tap opens the Mac password sheet (no prompt).
     * - Still opening, or a prompt already open: disabled.
     */
    fun view(
        state: VaultState?,
        linkReady: Boolean,
        busy: Boolean,
        loginOffered: Boolean = false,
    ): UnlockKeyView =
        when {
            loginOffered && state is VaultState.Stored && !busy -> UnlockKeyView(true, UnlockKeyAction.LogIn)
            else -> unlockView(state, linkReady, busy)
        }

    private fun unlockView(
        state: VaultState?,
        linkReady: Boolean,
        busy: Boolean,
    ): UnlockKeyView =
        when (state) {
            null -> UnlockKeyView(false, null)
            VaultState.Empty, VaultState.Invalidated -> UnlockKeyView(!busy, UnlockKeyAction.OpenSheet)
            is VaultState.Stored -> UnlockKeyView(linkReady && !busy, UnlockKeyAction.Unlock)
        }

    /**
     * What the strip says when the vault part of an Unlock ends; null when the typing's own result will
     * say it (Started), [com.claudesk.companion.unlock.HidUnlocker] already did (KeysRefused), the sheet
     * opens instead, or the prompt was cancelled.
     */
    fun endMessage(end: FlowEnd<UnlockEnd>): String? =
        when (end) {
            is FlowEnd.PromptClosed -> PasswordSheetModel.promptMessage(end.outcome)
            is FlowEnd.Done ->
                when (val r = end.result) {
                    is UnlockEnd.Failed -> PasswordSheetModel.failureMessage(r.reason)
                    UnlockEnd.Started, UnlockEnd.KeysRefused, UnlockEnd.NothingStored, UnlockEnd.Invalidated -> null
                }
        }

    /** Whether the end opens the Mac password sheet: nothing to type, so the operator sets it. */
    fun opensSheet(end: FlowEnd<UnlockEnd>): Boolean =
        end is FlowEnd.Done && (end.result == UnlockEnd.NothingStored || end.result == UnlockEnd.Invalidated)
}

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

    val port = remember { GatePort() }
    val flow =
        remember {
            PromptFlow<PasswordVault.UnlockSession, UnlockEnd>(
                prompt = port,
                threads = VaultThreads,
                log = { Log.i(AppInfo.LOG_TAG, it) },
                onEnd = { end ->
                    UnlockKeyModel.endMessage(end)?.let { HidHub.setNotice(it) }
                    if (UnlockKeyModel.opensSheet(end)) sheet = true
                },
            )
        }
    val busy by flow.busy.collectAsState()
    val gate = rememberBiometricGate { flow.onOutcome(it) }
    SideEffect { port.gate = gate }
    DisposableEffect(Unit) { onDispose { flow.dispose() } }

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

/** The key's labels, which the device driver looks for. */
const val UNLOCK_KEY = "Unlock"
const val LOGIN_KEY = "⏎ Log in"
