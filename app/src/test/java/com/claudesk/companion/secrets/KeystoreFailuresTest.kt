package com.claudesk.companion.secrets

import org.junit.jupiter.api.Test
import java.security.GeneralSecurityException
import java.security.UnrecoverableKeyException
import kotlin.test.assertEquals
import kotlin.test.assertIs

class KeystoreFailuresTest {
    // Stand-ins for the Android-only KeyPermanentlyInvalidatedException / UserNotAuthenticatedException.
    private class Invalidated : GeneralSecurityException("invalidated (fake)")

    private class NotAuthenticated : GeneralSecurityException("not authenticated (fake)")

    private fun classify(
        e: Throwable,
        locked: Boolean = false,
    ) = KeystoreFailures.classify(e, locked, isInvalidation = { it is Invalidated }, isLockRefusal = { it is NotAuthenticated })

    @Test
    fun `an invalidation is KeyInvalidated`() {
        assertIs<KeyInvalidated>(classify(Invalidated()))
    }

    @Test
    fun `an invalidation wrapped by keystore2 (getKey's UnrecoverableKeyException) is still KeyInvalidated`() {
        val wrapped = UnrecoverableKeyException("Failed to obtain information about key").apply { initCause(Invalidated()) }
        assertIs<KeyInvalidated>(classify(wrapped))
        assertIs<KeyInvalidated>(classify(RuntimeException(wrapped)), "two levels deep")
    }

    @Test
    fun `invalidation wins over a locked phone`() {
        assertIs<KeyInvalidated>(classify(Invalidated(), locked = true))
    }

    @Test
    fun `a locked phone or a not-authenticated refusal is DEVICE_LOCKED`() {
        assertEquals(
            VaultFailure.DEVICE_LOCKED,
            assertIs<VaultKeystoreError>(classify(GeneralSecurityException("x"), locked = true)).failure,
        )
        assertEquals(VaultFailure.DEVICE_LOCKED, assertIs<VaultKeystoreError>(classify(NotAuthenticated())).failure)
        assertEquals(
            VaultFailure.DEVICE_LOCKED,
            assertIs<VaultKeystoreError>(classify(GeneralSecurityException(NotAuthenticated()))).failure,
        )
    }

    @Test
    fun `anything else is KEYSTORE`() {
        assertEquals(VaultFailure.KEYSTORE, assertIs<VaultKeystoreError>(classify(GeneralSecurityException("x"))).failure)
        assertEquals(VaultFailure.KEYSTORE, assertIs<VaultKeystoreError>(classify(java.security.ProviderException("x"))).failure)
    }

    @Test
    fun `a cause cycle doesn't hang`() {
        val a = GeneralSecurityException("a")
        val b = GeneralSecurityException("b", a)
        a.initCause(b)
        assertEquals(VaultFailure.KEYSTORE, assertIs<VaultKeystoreError>(classify(a)).failure)
    }

    @Test
    fun `a refused new key names a missing biometric only when there is none`() {
        fun why(
            locked: Boolean,
            hasBiometric: Boolean,
        ) = KeystoreFailures.creation(IllegalStateException("x"), locked, hasBiometric).failure
        assertEquals(VaultFailure.NO_BIOMETRIC, why(locked = false, hasBiometric = false))
        assertEquals(VaultFailure.KEYSTORE, why(locked = false, hasBiometric = true))
        assertEquals(VaultFailure.DEVICE_LOCKED, why(locked = true, hasBiometric = false))
    }
}
