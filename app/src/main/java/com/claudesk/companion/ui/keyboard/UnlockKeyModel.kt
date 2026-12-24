package com.claudesk.companion.ui.keyboard

import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.secrets.FlowEnd
import com.claudesk.companion.secrets.VaultState
import com.claudesk.companion.ui.password.PasswordSheetModel
import com.claudesk.companion.unlock.UnlockEnd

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

/** The key's labels, which the device driver looks for. */
const val UNLOCK_KEY = "Unlock"
const val LOGIN_KEY = "⏎ Log in"
