package com.claudesk.companion.unlock

import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.SecretResult
import com.claudesk.companion.secrets.PasswordRule

/** What [Unlocker.unlock] did with the password it was handed. */
sealed interface UnlockStart {
    /** The keys are on their way; the run's result reaches the strip by itself. */
    data object Queued : UnlockStart

    /** The password can't be typed (a position, never the character): nothing was sent. */
    data class Refused(
        val verdict: PasswordRule.Verdict,
    ) : UnlockStart
}

/**
 * Delivers the decrypted Mac password to the Mac (arch → Unlocker). D1 = Bluetooth HID, so the one
 * implementation is [HidUnlocker]. Called inside `PasswordVault.withPassword`, which zeroes the password
 * when [unlock] returns, so it must only hand the keys on, never keep [password] or block.
 */
interface Unlocker {
    fun unlock(password: CharArray): UnlockStart
}

/**
 * Types the password over the HID link as one `HidItem.Secret` (stored-password condition 5): keys from
 * [UnlockKeys] (printable ASCII only), **never Return**. The run's result goes to the strip as counts only
 * ([UnlockMessages]). [send] and [notice] default to the app's hub; tests swap them.
 */
class HidUnlocker(
    private val send: (HidItem.Secret) -> Unit = HidHub::sendSecret,
    private val notice: (String?) -> Unit = HidHub::setNotice,
    /** After every key was typed (only then): the Unlock key offers "⏎ Log in". Any thread; must not block. */
    private val onTyped: () -> Unit = {},
) : Unlocker {
    override fun unlock(password: CharArray): UnlockStart =
        when (val k = UnlockKeys.from(password)) {
            is UnlockKeysResult.Refused -> {
                notice(UnlockMessages.keysRefused(k.verdict))
                UnlockStart.Refused(k.verdict)
            }
            is UnlockKeysResult.Keys -> {
                // The callback runs on the thread that ends the run (the HID thread): a StateFlow write only.
                send(
                    HidItem.Secret(k.keys) {
                        notice(UnlockMessages.result(it))
                        if (it is SecretResult.Typed) onTyped()
                    },
                )
                UnlockStart.Queued
            }
        }
}

/** The strip's words for an unlock (arch → Unlocker): counts only, never a character. Pure. */
object UnlockMessages {
    const val TIMED_OUT = "Typing the password took too long and was stopped. Clear the field on the Mac."
    const val NOT_CONNECTED = "Not connected — password not typed"

    fun result(r: SecretResult): String =
        when (r) {
            is SecretResult.Typed -> "Password typed (${characters(r.total)}). Press ⏎ to log in."
            is SecretResult.Dropped -> "Link dropped after ${r.sent} of ${characters(r.total)}. Clear the field on the Mac."
            is SecretResult.Refused -> NOT_CONNECTED
            is SecretResult.TimedOut -> TIMED_OUT
            is SecretResult.NotRunning -> HidHub.NOT_RUNNING
        }

    fun keysRefused(verdict: PasswordRule.Verdict): String =
        when (verdict) {
            is PasswordRule.Verdict.ControlCharacter, is PasswordRule.Verdict.NotAscii ->
                "The stored password has a character the Mac's login screen may not take. Set it again."
            else -> "The stored password can't be typed. Set it again."
        }

    private fun characters(n: Int) = if (n == 1) "1 character" else "$n characters"
}
