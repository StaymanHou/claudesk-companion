package com.claudesk.companion.secrets

import javax.crypto.Cipher

/**
 * One Set or Replace through a [PromptFlow]. It owns [password], the copy taken from the field at Save,
 * and zeroes it exactly once, in [release], on every path: stored, refused, cancelled, failed, or the
 * sheet closed.
 */
class SetSteps(
    private val vault: PasswordVault,
    private val password: CharArray,
) : PromptSteps<PasswordVault.StoreSession, StoreResult> {
    override val copy = PromptCopy.SET

    override fun begin(): Begun<PasswordVault.StoreSession, StoreResult> =
        when (val b = vault.beginStore()) {
            is BeginStore.Ready -> Begun.Ready(b.session)
            is BeginStore.Failed -> Begun.Stopped(StoreResult.Failed(b.reason))
        }

    override fun cipher(session: PasswordVault.StoreSession): Cipher = session.cipher

    override fun complete(session: PasswordVault.StoreSession): StoreResult = vault.store(session, password)

    override fun abandon(session: PasswordVault.StoreSession) = vault.cancel(session)

    override fun release() = password.fill('\u0000')
}
