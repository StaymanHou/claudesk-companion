package com.claudesk.companion.secrets

import androidx.biometric.BiometricPrompt
import javax.crypto.Cipher

/**
 * What the biometric prompt came back with, reduced to what the app acts on (arch → Biometric prompt →
 * errors). Pure: built from the library's result by [BiometricGate], and from error codes here.
 */
sealed interface PromptOutcome {
    /** A strong biometric passed; [cipher] is now authorised for one operation. */
    class Authenticated(
        val cipher: Cipher,
    ) : PromptOutcome

    /** The operator cancelled, the prompt was dismissed or timed out: nothing to say. */
    data object Cancelled : PromptOutcome

    /** Too many failed tries; the phone's PIN unlocks biometrics again. */
    data object Lockout : PromptOutcome

    /** Locked out until the phone itself is unlocked with its PIN. */
    data object LockoutPermanent : PromptOutcome

    /** No fingerprint or face enrolled. */
    data object NoBiometric : PromptOutcome

    /** The prompt's custom fallback option ("Try face again", Phase 3). */
    data object TryAgain : PromptOutcome

    /** Anything else, by its code only (never the library's text, which may be localised). */
    data class Error(
        val code: Int,
    ) : PromptOutcome

    /** A short name for the log line: outcome names only, never anything about the password. */
    val logName: String
        get() =
            when (this) {
                is Authenticated -> "authenticated"
                Cancelled -> "cancelled"
                Lockout -> "lockout"
                LockoutPermanent -> "lockout-permanent"
                NoBiometric -> "no-biometric"
                TryAgain -> "fallback"
                is Error -> "error-$code"
            }

    companion object {
        // Our own codes for [Error], below any of the library's, so each cause reads differently in the log.

        /** The prompt succeeded without handing back its cipher: never seen, but not a crash. */
        const val NO_CIPHER = -1

        /** The prompt ended with neither a success nor an error code. */
        const val NO_CODE = -2

        /** There was no prompt to open. */
        const val NO_GATE = -3

        fun fromError(code: Int): PromptOutcome =
            when (code) {
                BiometricPrompt.ERROR_USER_CANCELED,
                BiometricPrompt.ERROR_CANCELED,
                BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                BiometricPrompt.ERROR_TIMEOUT,
                -> Cancelled

                BiometricPrompt.ERROR_LOCKOUT -> Lockout

                BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> LockoutPermanent

                BiometricPrompt.ERROR_NO_BIOMETRICS,
                BiometricPrompt.ERROR_HW_NOT_PRESENT,
                -> NoBiometric

                else -> Error(code)
            }
    }
}
