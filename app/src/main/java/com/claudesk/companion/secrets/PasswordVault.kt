package com.claudesk.companion.secrets

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher

/** What the vault holds, for the UI. Never the password, its length, or ciphertext. */
sealed interface VaultState {
    data object Empty : VaultState

    data class Stored(
        val securityLevel: SecurityLevel,
        val storedAt: Long,
    ) : VaultState

    /**
     * The key was invalidated (a new fingerprint or face), is gone, or the blob was unreadable. The vault
     * has already cleared itself; the operator sets the password again.
     */
    data object Invalidated : VaultState
}

/** Step 1 of Set or Replace. */
sealed interface BeginStore {
    data class Ready(
        val session: PasswordVault.StoreSession,
    ) : BeginStore

    /** No key was made; the stored password, if any, is untouched. */
    data class Failed(
        val reason: VaultFailure,
    ) : BeginStore
}

/** Step 2 of Set or Replace. */
sealed interface StoreResult {
    data object Stored : StoreResult

    /** [PasswordRule] refused the password: nothing was encrypted or written. Carries a position, never a character. */
    data class Refused(
        val verdict: PasswordRule.Verdict,
    ) : StoreResult

    /** Nothing was written; the stored password, if any, is untouched. */
    data class Failed(
        val reason: VaultFailure,
    ) : StoreResult
}

/** Step 1 of Unlock. */
sealed interface BeginUnlock {
    data class Ready(
        val session: PasswordVault.UnlockSession,
    ) : BeginUnlock

    data object NothingStored : BeginUnlock

    /** The vault has cleared itself; the state is [VaultState.Invalidated]. */
    data object Invalidated : BeginUnlock

    /** The stored password is kept (e.g. the phone was locked); try again later. */
    data class Failed(
        val reason: VaultFailure,
    ) : BeginUnlock
}

/** Delete. */
sealed interface ClearResult {
    data object Cleared : ClearResult

    /** Something stayed behind; the state says what the vault now holds. */
    data class Failed(
        val reason: VaultFailure,
    ) : ClearResult
}

/** Step 2 of Unlock. */
sealed interface UnlockResult<out T> {
    data class Ok<T>(
        val value: T,
    ) : UnlockResult<T>

    /** The blob was unreadable or failed its tag: the vault has cleared itself. */
    data object Invalidated : UnlockResult<Nothing>

    /** The stored password is kept; the block did not run. */
    data class Failed(
        val reason: VaultFailure,
    ) : UnlockResult<Nothing>
}

/**
 * The stored Mac password (arch → Milestone 3 design detail → PasswordVault; stored-password conditions
 * 1, 3 and 4). It holds one secret, encrypted under a per-use biometric key, in one of two [Slot]s.
 *
 * The biometric prompt sits outside: the caller gets a cipher from [beginStore] or [beginUnlock], hands it
 * to the prompt as a `CryptoObject`, and passes the authenticated session back to [store] or
 * [withPassword]. The plaintext is only ever a `CharArray` or a byte buffer, zeroed when done, and never
 * a `String`. No Android imports, so the state machine runs as a JVM test.
 *
 * **One per process:** get it from `VaultHub`. Opening a vault deletes keys that have no blob, so a second
 * instance would destroy the key of a Set still waiting at the first one's biometric prompt. Every
 * operation returns a sealed result and none throws, except whatever the caller's own block throws in
 * [withPassword]. Keystore work is slow (StrongBox): call it off the main thread.
 */
class PasswordVault(
    private val keys: VaultKeyStore,
    private val blobs: BlobStore,
) {
    private val _state = MutableStateFlow<VaultState>(VaultState.Empty)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    /** The slot holding the stored password, when there is one. */
    private var current: Slot? = null

    /** A cipher about to encrypt a new password into [slot], waiting for its biometric. Good for one [store]. */
    class StoreSession internal constructor(
        internal val slot: Slot,
        val cipher: Cipher,
        /** The stored slot when this session began; a session is stale once the vault has moved on. */
        internal val base: Slot?,
    ) {
        internal var used = false
    }

    /**
     * A cipher about to decrypt the stored password, waiting for its biometric. Good for one [withPassword]:
     * each use needs its own biometric (condition 2), which the Keystore enforces and the vault mirrors.
     */
    class UnlockSession internal constructor(
        internal val slot: Slot,
        val cipher: Cipher,
    ) {
        internal var used = false
    }

    init {
        refresh()
    }

    /**
     * Reads the vault from disk. When both slots hold a blob (a crash between a Replace's write and its
     * cleanup) the newer one wins. A key with no blob is a leftover from a cancelled Set or Replace and is
     * deleted. The decrypt cipher is initialised once, which needs no biometric, to find an invalidated
     * key before the operator taps Unlock. A refusal for another reason (the phone is locked) keeps the
     * password: Unlock reports it when tapped. Internal: only construction runs it.
     */
    @Synchronized
    internal fun refresh() {
        val withBlob = Slot.entries.filter { blobs.modifiedAt(it) != null }
        val keep = withBlob.maxByOrNull { blobs.modifiedAt(it) ?: 0L }
        for (slot in Slot.entries) if (slot != keep) discard(slot)
        current = null
        if (keep == null) {
            _state.value = VaultState.Empty
            return
        }
        val decoded = decode(keep) ?: return invalidate()
        try {
            if (!keys.exists(keep.alias)) return invalidate()
            keys.decryptCipher(keep.alias, decoded.iv)
        } catch (e: KeyInvalidated) {
            return invalidate()
        } catch (e: VaultKeystoreError) {
            // Not a verdict on the stored password: keep it.
        }
        current = keep
        _state.value = stored(keep)
    }

    /**
     * Step 1 of Set or Replace: a fresh key in the slot not in use. The stored password, if any, stays
     * until [store] succeeds.
     */
    @Synchronized
    fun beginStore(): BeginStore {
        val slot = current?.other ?: Slot.A
        return try {
            keys.generate(slot.alias)
            BeginStore.Ready(StoreSession(slot, keys.encryptCipher(slot.alias), base = current))
        } catch (e: VaultKeystoreError) {
            discard(slot)
            BeginStore.Failed(e.failure)
        } catch (e: KeyInvalidated) {
            // A key that is invalid the moment it is made: treat as a Keystore refusal.
            discard(slot)
            BeginStore.Failed(VaultFailure.KEYSTORE)
        }
    }

    /**
     * Step 2 of Set or Replace, after the biometric: encrypt and write [password], then drop the old slot.
     * [PasswordRule] is checked first, before anything is encrypted or written. The caller still owns and
     * zeroes [password]. On any result but [StoreResult.Stored] the session's new key is dropped and the
     * stored password, if any, is untouched.
     */
    @Synchronized
    fun store(
        session: StoreSession,
        password: CharArray,
    ): StoreResult {
        if (session.used) return StoreResult.Failed(VaultFailure.STALE)
        session.used = true
        // Begun before another Set/Replace or a Delete completed: its slot may now hold the stored password.
        if (session.base != current) return StoreResult.Failed(VaultFailure.STALE)
        val verdict = PasswordRule.check(password)
        if (verdict != PasswordRule.Verdict.Ok) {
            abandon(session)
            return StoreResult.Refused(verdict)
        }
        // Printable ASCII only, so each char is one byte and no charset encoder (or String) is needed.
        val plain = ByteArray(password.size) { password[it].code.toByte() }
        val ciphertext =
            try {
                session.cipher.doFinal(plain)
            } catch (e: GeneralSecurityException) {
                abandon(session)
                return StoreResult.Failed(VaultFailure.KEYSTORE)
            } catch (e: ProviderException) {
                abandon(session)
                return StoreResult.Failed(VaultFailure.KEYSTORE)
            } catch (e: IllegalStateException) {
                // A session used twice: the cipher is spent.
                abandon(session)
                return StoreResult.Failed(VaultFailure.KEYSTORE)
            } finally {
                plain.fill(0)
            }
        try {
            blobs.write(session.slot, VaultBlob.encode(session.cipher.iv, ciphertext))
        } catch (e: IOException) {
            abandon(session)
            return StoreResult.Failed(VaultFailure.STORAGE)
        } catch (e: IllegalStateException) {
            // FileBlobStore's rename refused.
            abandon(session)
            return StoreResult.Failed(VaultFailure.STORAGE)
        }
        val old = current
        current = session.slot
        if (old != null && old != session.slot) discard(old)
        _state.value = stored(session.slot)
        return StoreResult.Stored
    }

    /**
     * A Set or Replace that won't reach [store] (the prompt was cancelled, failed, or its screen closed):
     * drop the session's new key now instead of at the next process start. The stored password, if any,
     * is untouched. A no-op for a session already used or cancelled.
     */
    @Synchronized
    fun cancel(session: StoreSession) {
        if (session.used) return
        session.used = true
        abandon(session)
    }

    /** Step 1 of Unlock: a cipher for the stored password. */
    @Synchronized
    fun beginUnlock(): BeginUnlock {
        val slot = current ?: return BeginUnlock.NothingStored
        val decoded = decode(slot) ?: return invalidate().let { BeginUnlock.Invalidated }
        return try {
            if (!keys.exists(slot.alias)) return invalidate().let { BeginUnlock.Invalidated }
            BeginUnlock.Ready(UnlockSession(slot, keys.decryptCipher(slot.alias, decoded.iv)))
        } catch (e: KeyInvalidated) {
            invalidate()
            BeginUnlock.Invalidated
        } catch (e: VaultKeystoreError) {
            BeginUnlock.Failed(e.failure)
        }
    }

    /**
     * Step 2 of Unlock, after the biometric: decrypt into a `CharArray`, run [block], and zero the array
     * afterwards, whether [block] returns or throws. A blob that fails its GCM tag (tampered or corrupt)
     * clears the vault. An exception from [block] is the caller's and propagates; nothing else throws.
     * The vault stays locked while [block] runs, so keep it short (WP4 only enqueues the keys).
     */
    @Synchronized
    fun <T> withPassword(
        session: UnlockSession,
        block: (CharArray) -> T,
    ): UnlockResult<T> {
        if (session.used) return UnlockResult.Failed(VaultFailure.STALE)
        session.used = true
        // Begun before a Replace or Delete moved the vault on: its slot is not the stored password any more,
        // so a missing blob there says nothing about the current one. Refuse it, never invalidate.
        if (session.slot != current) return UnlockResult.Failed(VaultFailure.STALE)
        val decoded = decode(session.slot) ?: return invalidate().let { UnlockResult.Invalidated }
        val plain =
            try {
                session.cipher.doFinal(decoded.ciphertext)
            } catch (e: AEADBadTagException) {
                invalidate()
                return UnlockResult.Invalidated
            } catch (e: GeneralSecurityException) {
                return UnlockResult.Failed(VaultFailure.KEYSTORE)
            } catch (e: ProviderException) {
                return UnlockResult.Failed(VaultFailure.KEYSTORE)
            } catch (e: IllegalStateException) {
                // A session used twice: the cipher is spent.
                return UnlockResult.Failed(VaultFailure.KEYSTORE)
            }
        val password = CharArray(plain.size) { (plain[it].toInt() and 0xFF).toChar() }
        plain.fill(0)
        try {
            return UnlockResult.Ok(block(password))
        } finally {
            password.fill('\u0000')
        }
    }

    /**
     * Delete: both slots' blobs (zero-overwritten) and keys. When something can't be removed, the result
     * says so and the state is re-read from what is left, so the UI never shows "Not set" over a blob
     * still on disk.
     */
    @Synchronized
    fun clear(): ClearResult {
        val failure = Slot.entries.mapNotNull(::discard).firstOrNull()
        current = null
        if (failure == null) {
            _state.value = VaultState.Empty
            return ClearResult.Cleared
        }
        refresh()
        return ClearResult.Failed(failure)
    }

    private fun stored(slot: Slot): VaultState.Stored {
        val level =
            try {
                keys.facts(slot.alias).securityLevel
            } catch (e: KeyInvalidated) {
                SecurityLevel.UNKNOWN
            } catch (e: VaultKeystoreError) {
                SecurityLevel.UNKNOWN
            }
        return VaultState.Stored(level, blobs.modifiedAt(slot) ?: 0L)
    }

    /** Drop a Set/Replace that won't complete: its new key and any blob in its slot, never the stored one. */
    private fun abandon(session: StoreSession) {
        if (session.slot != current) discard(session.slot)
    }

    /** The slot's blob, or null when absent or unreadable (which the operator decided reads as Invalidated). */
    private fun decode(slot: Slot): VaultBlob.Decoded? {
        val bytes =
            try {
                blobs.read(slot)
            } catch (e: IOException) {
                null
            } ?: return null
        return (VaultBlob.decode(bytes) as? VaultBlob.Result.Ok)?.blob
    }

    /**
     * Best-effort removal of a slot's blob and key; returns why it failed, or null. Never throws: it runs
     * on every cleanup path, and a leftover is found again (and retried) on the next open.
     */
    private fun discard(slot: Slot): VaultFailure? {
        var failure: VaultFailure? = null
        try {
            blobs.clear(slot)
        } catch (e: IOException) {
            failure = VaultFailure.STORAGE
        }
        try {
            if (keys.exists(slot.alias)) keys.delete(slot.alias)
        } catch (e: VaultKeystoreError) {
            failure = failure ?: e.failure
        } catch (e: KeyInvalidated) {
            failure = failure ?: VaultFailure.KEYSTORE
        }
        return failure
    }

    private fun invalidate() {
        Slot.entries.forEach { discard(it) }
        current = null
        _state.value = VaultState.Invalidated
    }
}
