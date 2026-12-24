package com.claudesk.companion.secrets

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class PromptOutcomeTest {
    @Test
    fun `cancels, dismissals and timeouts say nothing`() {
        // ERROR_CANCELED 5, ERROR_TIMEOUT 3, ERROR_USER_CANCELED 10, ERROR_NEGATIVE_BUTTON 13 (BiometricConstants).
        for (code in listOf(3, 5, 10, 13)) assertEquals(PromptOutcome.Cancelled, PromptOutcome.fromError(code), "code $code")
    }

    @Test
    fun `lockouts and no-biometric are told apart`() {
        assertEquals(PromptOutcome.Lockout, PromptOutcome.fromError(7))
        assertEquals(PromptOutcome.LockoutPermanent, PromptOutcome.fromError(9))
        assertEquals(PromptOutcome.NoBiometric, PromptOutcome.fromError(11))
        assertEquals(PromptOutcome.NoBiometric, PromptOutcome.fromError(12))
    }

    @Test
    fun `anything else keeps its code`() {
        assertEquals(PromptOutcome.Error(8), PromptOutcome.fromError(8))
        assertEquals(PromptOutcome.Error(1), PromptOutcome.fromError(1))
    }

    @Test
    fun `log names are outcome names only`() {
        assertEquals("cancelled", PromptOutcome.Cancelled.logName)
        assertEquals("lockout", PromptOutcome.Lockout.logName)
        assertEquals("fallback", PromptOutcome.TryAgain.logName)
        assertEquals("error-8", PromptOutcome.Error(8).logName)
        val own = listOf(PromptOutcome.NO_CIPHER, PromptOutcome.NO_CODE, PromptOutcome.NO_GATE)
        assertEquals(3, own.map { PromptOutcome.Error(it).logName }.toSet().size, "our own causes read differently")
    }

    @Test
    fun `the vault key line carries the key's facts only`() {
        val line =
            VaultHub.keyLine(
                KeyFacts(
                    SecurityLevel.STRONGBOX,
                    perUse = true,
                    biometricStrongOnly = true,
                    invalidatedByEnrollment = true,
                    unlockedDeviceRequired = true,
                ),
            )
        assertEquals(
            "vault key security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG invalidateOnEnroll=true unlockedDeviceRequired=true",
            line,
        )
    }

    @Test
    fun `the prompt's options are Cancel first, then Try face again`() {
        // Below API 36.1 the library keeps only the first option, so Cancel must come first.
        assertEquals(
            listOf(PromptOptions.CANCEL, PromptOptions.TRY_FACE),
            PromptOptions.fallbacks().map {
                (it as androidx.biometric.AuthenticationRequest.Biometric.Fallback.CustomOption).text
            },
        )
    }

    @Test
    fun `Try face again retries, and Cancel or anything else cancels`() {
        assertEquals(PromptOutcome.TryAgain, PromptOptions.outcome("Try face again"))
        assertEquals(PromptOutcome.Cancelled, PromptOptions.outcome("Cancel"))
        assertEquals(PromptOutcome.Cancelled, PromptOptions.outcome(null))
    }
}
