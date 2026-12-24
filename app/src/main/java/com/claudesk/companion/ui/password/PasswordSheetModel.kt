package com.claudesk.companion.ui.password

import com.claudesk.companion.secrets.ClearResult
import com.claudesk.companion.secrets.FlowEnd
import com.claudesk.companion.secrets.PasswordRule
import com.claudesk.companion.secrets.PromptOutcome
import com.claudesk.companion.secrets.SecurityLevel
import com.claudesk.companion.secrets.StoreResult
import com.claudesk.companion.secrets.VaultFailure
import com.claudesk.companion.secrets.VaultState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Mac password sheet's words and rules (arch → Milestone 3 design detail → UI), pure so they are unit
 * tested. Messages name problems and positions, never characters, and never the password's length.
 */
object PasswordSheetModel {
    const val NOT_SET = "Not set"
    const val INVALIDATED = "Can't be read any more: set it again"
    const val LOADING = "Reading…"
    const val SET = "Set"
    const val REPLACE = "Replace"
    const val LOCKOUT = "Too many tries. Use the PIN to unlock the phone's biometrics, then try again"
    const val LOCKOUT_PERMANENT = "Biometrics are locked. Unlock the phone with its PIN, then try again"
    const val NO_BIOMETRIC = "Set up a fingerprint or face first"
    const val DEVICE_LOCKED = "Unlock the phone, then try again"
    const val SAVED = "Saved"
    const val DELETED = "Deleted"
    const val STALE = "That request was overtaken by another change. Try again"
    const val INVALIDATED_MESSAGE = "Fingerprint or face enrollment changed. Set the Mac password again."

    private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

    /** The state line; null while the vault is still opening. */
    fun stateLine(
        state: VaultState?,
        zone: ZoneId,
    ): String =
        when (state) {
            null -> LOADING
            VaultState.Empty -> NOT_SET
            VaultState.Invalidated -> INVALIDATED
            is VaultState.Stored -> "Stored, ${levelName(
                state.securityLevel,
            )}, ${dateFormat.format(Instant.ofEpochMilli(state.storedAt).atZone(zone))}"
        }

    fun levelName(level: SecurityLevel): String =
        when (level) {
            SecurityLevel.STRONGBOX -> "StrongBox"
            SecurityLevel.TEE -> "TEE"
            SecurityLevel.SOFTWARE -> "software key"
            SecurityLevel.UNKNOWN -> "security level unknown"
        }

    /** Set when there is nothing to replace, Replace when a password is stored. */
    fun actionLabel(state: VaultState?): String = if (state is VaultState.Stored) REPLACE else SET

    fun canDelete(state: VaultState?): Boolean = state is VaultState.Stored

    /**
     * Save is enabled only for a password [PasswordRule] accepts, when no prompt is already open (one
     * Set/Replace at a time: two store sessions on one slot must never overlap), and once the vault is open.
     */
    fun saveEnabled(
        verdict: PasswordRule.Verdict,
        busy: Boolean,
        state: VaultState?,
    ): Boolean = verdict == PasswordRule.Verdict.Ok && !busy && state != null

    /** What to say about the field as typed; null when there's nothing to say (OK, or still empty). */
    fun refusal(verdict: PasswordRule.Verdict): String? =
        when (verdict) {
            PasswordRule.Verdict.Ok, PasswordRule.Verdict.Empty -> null
            is PasswordRule.Verdict.TooLong -> "Too long: at most ${verdict.max} characters"
            is PasswordRule.Verdict.ControlCharacter -> "Character ${verdict.index + 1} is a control character, which can't be typed"
            is PasswordRule.Verdict.NotAscii ->
                "Character ${verdict.index + 1} isn't plain ASCII, and the FileVault screen may not take it"
        }

    /** What to say after the prompt closed without authorising; null when nothing should be said. */
    fun promptMessage(outcome: PromptOutcome): String? =
        when (outcome) {
            is PromptOutcome.Authenticated, PromptOutcome.Cancelled, PromptOutcome.TryAgain -> null
            PromptOutcome.Lockout -> LOCKOUT
            PromptOutcome.LockoutPermanent -> LOCKOUT_PERMANENT
            PromptOutcome.NoBiometric -> NO_BIOMETRIC
            is PromptOutcome.Error -> "The fingerprint or face check failed (error ${outcome.code}). Try again"
        }

    /**
     * The sheet's message line: the last action's message, or, when the vault was found invalidated (a new
     * fingerprint or face since the password was stored), why the operator must set it again.
     */
    fun notice(
        state: VaultState?,
        message: String?,
    ): String? = message ?: INVALIDATED_MESSAGE.takeIf { state == VaultState.Invalidated }

    fun failureMessage(reason: VaultFailure): String =
        when (reason) {
            VaultFailure.DEVICE_LOCKED -> DEVICE_LOCKED
            VaultFailure.NO_BIOMETRIC -> NO_BIOMETRIC
            VaultFailure.KEYSTORE -> "The phone's key store refused. Try again"
            VaultFailure.STORAGE -> "Couldn't write the password file. Try again"
            VaultFailure.STALE -> STALE
        }

    fun storeMessage(result: StoreResult): String =
        when (result) {
            StoreResult.Stored -> SAVED
            is StoreResult.Refused -> refusal(result.verdict) ?: "Enter the Mac password"
            is StoreResult.Failed -> failureMessage(result.reason)
        }

    /** What the sheet says when a Set/Replace run ends ([com.claudesk.companion.secrets.PromptFlow]). */
    fun endMessage(end: FlowEnd<StoreResult>): String? =
        when (end) {
            is FlowEnd.Done -> storeMessage(end.result)
            is FlowEnd.PromptClosed -> promptMessage(end.outcome)
        }

    /** Whether the run's end clears the field (and hides a revealed password): only once it is stored. */
    fun clearsField(end: FlowEnd<StoreResult>): Boolean = end is FlowEnd.Done && end.result == StoreResult.Stored

    fun clearMessage(result: ClearResult): String =
        when (result) {
            ClearResult.Cleared -> DELETED
            is ClearResult.Failed -> "Couldn't delete everything (${failureMessage(result.reason)})"
        }
}
