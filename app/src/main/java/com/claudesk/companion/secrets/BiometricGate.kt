package com.claudesk.companion.secrets

import android.util.Log
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.AuthenticationResultLauncher
import androidx.biometric.BiometricPrompt
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.claudesk.companion.AppInfo
import javax.crypto.Cipher

/**
 * The biometric prompt (arch → Milestone 3 design detail → Biometric prompt; stored-password condition 2):
 * `androidx.biometric` 1.4.0's launcher API bound to one vault cipher. A **strong** biometric only
 * (`Class3` with a `CryptoObject`), never the device PIN as a fallback. The prompt opens only when the
 * operator taps (SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING): callers launch it from a button.
 *
 * Get one with [rememberBiometricGate]. The Set prompt and WP4's Unlock prompt both go through it.
 */
class BiometricGate internal constructor(
    private val launcher: AuthenticationResultLauncher,
) {
    fun launch(
        cipher: Cipher,
        copy: PromptCopy,
    ) = launcher.launch(request(cipher, copy))

    /** Closes an open prompt (the sheet went away); the result arrives as Cancelled. */
    fun cancel() = launcher.cancel()

    companion object {
        /** No cipher came back with a success: never seen, but not a crash. */
        const val NO_CRYPTO = -1

        fun request(
            cipher: Cipher,
            copy: PromptCopy,
        ): AuthenticationRequest.Biometric =
            AuthenticationRequest.Biometric
                // Two custom options, never a device credential (condition 2). From API 36.1 the prompt shows
                // both. Below it the library keeps only the first, so Cancel comes first and is always there.
                // (Its own DefaultCancel is internal, and it adds one only when no fallback is given.)
                .Builder(copy.title, *PromptOptions.fallbacks())
                .setMinStrength(AuthenticationRequest.Biometric.Strength.Class3(BiometricPrompt.CryptoObject(cipher)))
                .apply { copy.subtitle?.let { setSubtitle(it) } }
                .build()

        fun outcome(result: AuthenticationResult): PromptOutcome =
            when {
                result.isSuccess() ->
                    result
                        .success()
                        ?.crypto
                        ?.cipher
                        ?.let { PromptOutcome.Authenticated(it) } ?: PromptOutcome.Error(NO_CRYPTO)
                result.isCustomFallbackSelected() ->
                    PromptOptions.outcome(result.customFallbackSelected()?.fallback?.text)
                else -> PromptOutcome.fromError(result.error()?.errorCode ?: NO_CRYPTO)
            }
    }
}

/**
 * The prompt's two options next to the sensors (arch → Biometric prompt; backlog
 * SURFACE-2026-12-09-M3-FACE-PROMPT-TIMING). "Try face again" re-opens the prompt with a fresh cipher, so
 * the face sensor gets a new window when the phone was held low the first time.
 */
object PromptOptions {
    const val CANCEL = "Cancel"
    const val TRY_FACE = "Try face again"

    fun fallbacks(): Array<AuthenticationRequest.Biometric.Fallback> =
        arrayOf(
            AuthenticationRequest.Biometric.Fallback.CustomOption(CANCEL),
            AuthenticationRequest.Biometric.Fallback.CustomOption(TRY_FACE),
        )

    /** Which option was tapped, by its text: "Try face again" retries, anything else is a cancel. */
    fun outcome(text: String?): PromptOutcome = if (text == TRY_FACE) PromptOutcome.TryAgain else PromptOutcome.Cancelled
}

/**
 * A [PromptPort] for a screen whose [PromptFlow] is made before its gate (the gate's callback calls the
 * flow): the screen sets [gate] in a `SideEffect`, never during composition.
 */
class GatePort : PromptPort {
    var gate: BiometricGate? = null

    override fun launch(
        cipher: Cipher,
        copy: PromptCopy,
    ) {
        gate?.launch(cipher, copy)
    }

    override fun cancel() {
        gate?.cancel()
    }
}

/** The prompt's words (arch → Biometric prompt → copy). */
enum class PromptCopy(
    val title: String,
    val subtitle: String?,
) {
    SET("Save the Mac password", null),
    UNLOCK("Unlock the Mac", "Types your Mac password. No Enter."),
}

@Composable
fun rememberBiometricGate(onOutcome: (PromptOutcome) -> Unit): BiometricGate {
    val current by rememberUpdatedState(onOutcome)
    val launcher =
        rememberAuthenticationLauncher(
            object : AuthenticationResultCallback {
                override fun onAuthResult(result: AuthenticationResult) {
                    val outcome = BiometricGate.outcome(result)
                    // Outcome names only (M3 rule: logs carry states and counts, nothing of the password).
                    Log.i(AppInfo.LOG_TAG, "prompt result=${outcome.logName}")
                    current(outcome)
                }
            },
        )
    return remember(launcher) { BiometricGate(launcher) }
}
