package com.claudesk.companion.ui.password

import com.claudesk.companion.secrets.ClearResult
import com.claudesk.companion.secrets.FlowEnd
import com.claudesk.companion.secrets.PasswordRule
import com.claudesk.companion.secrets.PromptOutcome
import com.claudesk.companion.secrets.SecurityLevel
import com.claudesk.companion.secrets.StoreResult
import com.claudesk.companion.secrets.VaultFailure
import com.claudesk.companion.secrets.VaultState
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PasswordSheetModelTest {
    private val utc = ZoneOffset.UTC
    private val dec12 =
        LocalDate
            .of(2026, 12, 12)
            .atStartOfDay()
            .toInstant(utc)
            .toEpochMilli()

    @Test
    fun `the state line names each vault state`() {
        assertEquals("Not set", PasswordSheetModel.stateLine(VaultState.Empty, utc))
        assertEquals("Stored, StrongBox, 12 Dec 2026", PasswordSheetModel.stateLine(VaultState.Stored(SecurityLevel.STRONGBOX, dec12), utc))
        assertEquals("Stored, TEE, 12 Dec 2026", PasswordSheetModel.stateLine(VaultState.Stored(SecurityLevel.TEE, dec12), utc))
        assertEquals("Can't be read any more: set it again", PasswordSheetModel.stateLine(VaultState.Invalidated, utc))
        assertEquals("Reading…", PasswordSheetModel.stateLine(null, utc))
    }

    @Test
    fun `Set when nothing is stored, Replace when a password is`() {
        assertEquals("Set", PasswordSheetModel.actionLabel(VaultState.Empty))
        assertEquals("Set", PasswordSheetModel.actionLabel(VaultState.Invalidated))
        assertEquals("Set", PasswordSheetModel.actionLabel(null))
        assertEquals("Replace", PasswordSheetModel.actionLabel(VaultState.Stored(SecurityLevel.STRONGBOX, dec12)))
    }

    @Test
    fun `Delete only when a password is stored`() {
        assertTrue(PasswordSheetModel.canDelete(VaultState.Stored(SecurityLevel.STRONGBOX, dec12)))
        assertFalse(PasswordSheetModel.canDelete(VaultState.Empty))
        assertFalse(PasswordSheetModel.canDelete(VaultState.Invalidated))
        assertFalse(PasswordSheetModel.canDelete(null))
    }

    @Test
    fun `Save needs an accepted password, no open prompt, and an open vault`() {
        val ok = PasswordRule.Verdict.Ok
        assertTrue(PasswordSheetModel.saveEnabled(ok, busy = false, state = VaultState.Empty))
        assertFalse(PasswordSheetModel.saveEnabled(ok, busy = true, state = VaultState.Empty), "one Set/Replace at a time")
        assertFalse(PasswordSheetModel.saveEnabled(ok, busy = false, state = null), "vault still opening")
        assertFalse(PasswordSheetModel.saveEnabled(PasswordRule.Verdict.Empty, busy = false, state = VaultState.Empty))
        assertFalse(PasswordSheetModel.saveEnabled(PasswordRule.Verdict.NotAscii(0), busy = false, state = VaultState.Empty))
    }

    @Test
    fun `refusals name the problem and a 1-based position, never the character`() {
        assertNull(PasswordSheetModel.refusal(PasswordRule.Verdict.Ok))
        assertNull(PasswordSheetModel.refusal(PasswordRule.Verdict.Empty), "an empty field just disables Save")
        assertEquals("Too long: at most 128 characters", PasswordSheetModel.refusal(PasswordRule.Verdict.TooLong()))
        val control = assertNotNull(PasswordSheetModel.refusal(PasswordRule.check("ab\tc")))
        assertTrue(control.startsWith("Character 3 is a control character"), control)
        val nonAscii = assertNotNull(PasswordSheetModel.refusal(PasswordRule.check("café")))
        assertTrue(nonAscii.startsWith("Character 4 isn't plain ASCII"), nonAscii)
        assertFalse(nonAscii.contains("é"))
    }

    @Test
    fun `prompt outcomes map to the arch's words, and a cancel says nothing`() {
        assertNull(PasswordSheetModel.promptMessage(PromptOutcome.Cancelled))
        assertNull(PasswordSheetModel.promptMessage(PromptOutcome.TryAgain))
        assertEquals(
            "Too many tries. Use the PIN to unlock the phone's biometrics, then try again",
            PasswordSheetModel.promptMessage(PromptOutcome.Lockout),
        )
        assertEquals("Set up a fingerprint or face first", PasswordSheetModel.promptMessage(PromptOutcome.NoBiometric))
        assertNotNull(PasswordSheetModel.promptMessage(PromptOutcome.LockoutPermanent))
        assertTrue(assertNotNull(PasswordSheetModel.promptMessage(PromptOutcome.Error(8))).contains("error 8"))
    }

    @Test
    fun `vault results map to messages`() {
        assertEquals("Saved", PasswordSheetModel.storeMessage(StoreResult.Stored))
        assertEquals("Unlock the phone, then try again", PasswordSheetModel.storeMessage(StoreResult.Failed(VaultFailure.DEVICE_LOCKED)))
        assertEquals("Set up a fingerprint or face first", PasswordSheetModel.failureMessage(VaultFailure.NO_BIOMETRIC))
        assertEquals("Deleted", PasswordSheetModel.clearMessage(ClearResult.Cleared))
        assertTrue(PasswordSheetModel.clearMessage(ClearResult.Failed(VaultFailure.STORAGE)).startsWith("Couldn't delete everything"))
        for (r in VaultFailure.entries) assertTrue(PasswordSheetModel.failureMessage(r).isNotBlank())
    }

    @Test
    fun `an invalidated vault explains itself until the next action says something else`() {
        assertEquals(
            "Fingerprint or face enrollment changed. Set the Mac password again.",
            PasswordSheetModel.notice(VaultState.Invalidated, null),
        )
        assertEquals("Saved", PasswordSheetModel.notice(VaultState.Invalidated, "Saved"))
        assertNull(PasswordSheetModel.notice(VaultState.Empty, null))
        assertNull(PasswordSheetModel.notice(null, null))
    }

    @Test
    fun `a stale session has its own message, not the key store's`() {
        assertEquals(PasswordSheetModel.STALE, PasswordSheetModel.failureMessage(VaultFailure.STALE))
        assertTrue(PasswordSheetModel.STALE != PasswordSheetModel.failureMessage(VaultFailure.KEYSTORE))
    }

    @Test
    fun `a run's end maps to the sheet's message, and only a stored password clears the field`() {
        val stored = FlowEnd.Done(StoreResult.Stored)
        assertEquals("Saved", PasswordSheetModel.endMessage(stored))
        assertTrue(PasswordSheetModel.clearsField(stored))

        val failed = FlowEnd.Done(StoreResult.Failed(VaultFailure.NO_BIOMETRIC))
        assertEquals(PasswordSheetModel.NO_BIOMETRIC, PasswordSheetModel.endMessage(failed))
        assertFalse(PasswordSheetModel.clearsField(failed), "a failed save keeps what was typed, to try again")

        val refused = FlowEnd.Done<StoreResult>(StoreResult.Refused(PasswordRule.Verdict.ControlCharacter(2)))
        assertEquals("Character 3 is a control character, which can't be typed", PasswordSheetModel.endMessage(refused))
        assertFalse(PasswordSheetModel.clearsField(refused))

        assertNull(PasswordSheetModel.endMessage(FlowEnd.PromptClosed(PromptOutcome.Cancelled)))
        assertEquals(PasswordSheetModel.LOCKOUT, PasswordSheetModel.endMessage(FlowEnd.PromptClosed(PromptOutcome.Lockout)))
        assertFalse(PasswordSheetModel.clearsField(FlowEnd.PromptClosed(PromptOutcome.Cancelled)))
    }
}
