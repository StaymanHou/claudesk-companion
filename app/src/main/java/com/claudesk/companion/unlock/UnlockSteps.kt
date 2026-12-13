package com.claudesk.companion.unlock

import com.claudesk.companion.secrets.BeginUnlock
import com.claudesk.companion.secrets.Begun
import com.claudesk.companion.secrets.PasswordVault
import com.claudesk.companion.secrets.PromptCopy
import com.claudesk.companion.secrets.PromptSteps
import com.claudesk.companion.secrets.UnlockResult
import com.claudesk.companion.secrets.VaultFailure
import javax.crypto.Cipher

/** How an Unlock run through the vault ended (the typing's own result goes to the strip separately). */
sealed interface UnlockEnd {
    /** The password was decrypted and its keys handed to the [Unlocker]. */
    data object Started : UnlockEnd

    /** The stored password had a character that can't be typed: nothing was sent. */
    data object KeysRefused : UnlockEnd

    /** Nothing stored: the screen opens the Mac password sheet. */
    data object NothingStored : UnlockEnd

    /** The vault cleared itself (a new enrollment, an unreadable blob): the sheet says "set again". */
    data object Invalidated : UnlockEnd

    /** The stored password is kept; nothing was sent. */
    data class Failed(
        val reason: VaultFailure,
    ) : UnlockEnd
}

/**
 * One Unlock through a `PromptFlow` (M3 WP4; arch → Unlocker): `beginUnlock` → the prompt ("Unlock the
 * Mac" / "Types your Mac password. No Enter.") → `withPassword` → [Unlocker]. The plaintext exists only
 * inside `withPassword`, which zeroes it; this holds nothing of its own, so [release] and [abandon] have
 * nothing to drop (an unused decrypt session makes no key).
 */
class UnlockSteps(
    private val vault: PasswordVault,
    private val unlocker: Unlocker,
) : PromptSteps<PasswordVault.UnlockSession, UnlockEnd> {
    override val copy = PromptCopy.UNLOCK

    override fun begin(): Begun<PasswordVault.UnlockSession, UnlockEnd> =
        when (val b = vault.beginUnlock()) {
            is BeginUnlock.Ready -> Begun.Ready(b.session)
            BeginUnlock.NothingStored -> Begun.Stopped(UnlockEnd.NothingStored)
            BeginUnlock.Invalidated -> Begun.Stopped(UnlockEnd.Invalidated)
            is BeginUnlock.Failed -> Begun.Stopped(UnlockEnd.Failed(b.reason))
        }

    override fun cipher(session: PasswordVault.UnlockSession): Cipher = session.cipher

    override fun complete(session: PasswordVault.UnlockSession): UnlockEnd =
        when (val r = vault.withPassword(session) { unlocker.unlock(it) }) {
            is UnlockResult.Ok ->
                when (r.value) {
                    UnlockStart.Queued -> UnlockEnd.Started
                    is UnlockStart.Refused -> UnlockEnd.KeysRefused
                }
            UnlockResult.Invalidated -> UnlockEnd.Invalidated
            is UnlockResult.Failed -> UnlockEnd.Failed(r.reason)
        }

    override fun abandon(session: PasswordVault.UnlockSession) = Unit

    override fun release() = Unit
}
