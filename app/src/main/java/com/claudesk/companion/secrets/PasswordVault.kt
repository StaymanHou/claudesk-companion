package com.claudesk.companion.secrets

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
     * The key was invalidated (a new fingerprint or face), or the blob was unreadable. The vault has
     * already cleared itself; the operator sets the password again.
     */
    data object Invalidated : VaultState
}

/**
 * The stored Mac password (arch → Milestone 3 design detail → PasswordVault; stored-password conditions
 * 1, 3 and 4). It holds one secret, encrypted under a per-use biometric key, in one of two [Slot]s.
 *
 * The biometric prompt sits outside: the caller gets a cipher from [beginStore] or [beginUnlock], hands it
 * to the prompt as a `CryptoObject`, and passes the authenticated session back to [store] or
 * [withPassword]. The plaintext is only ever a `CharArray` or a byte buffer, zeroed when done, and never
 * a `String`. No Android imports, so the state machine runs as a JVM test.
 */
class PasswordVault(
    private val keys: VaultKeyStore,
    private val blobs: BlobStore,
) {
    private val _state = MutableStateFlow<VaultState>(VaultState.Empty)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    /** The slot holding the stored password, when there is one. */
    private var current: Slot? = null

    /** A cipher about to encrypt a new password into [slot], waiting for its biometric. */
    class StoreSession internal constructor(
        internal val slot: Slot,
        val cipher: Cipher,
    )

    /** A cipher about to decrypt the stored password, waiting for its biometric. */
    class UnlockSession internal constructor(
        internal val slot: Slot,
        val cipher: Cipher,
    )

    init {
        refresh()
    }

    /**
     * Reads the vault from disk. When both slots hold a blob (a crash between a Replace's write and its
     * cleanup) the newer one wins. A key with no blob is a leftover from a cancelled Set or Replace and is
     * deleted. The decrypt cipher is initialised once, which needs no biometric, to find an invalidated
     * key before the operator taps Unlock.
     */
    fun refresh() {
        val withBlob = Slot.entries.filter { blobs.modifiedAt(it) != null }
        val keep = withBlob.maxByOrNull { blobs.modifiedAt(it) ?: 0L }
        for (slot in Slot.entries) if (slot != keep) discard(slot)
        current = null
        if (keep == null) {
            _state.value = VaultState.Empty
            return
        }
        val decoded = decode(keep) ?: return invalidate()
        if (!keys.exists(keep.alias)) return invalidate()
        try {
            keys.decryptCipher(keep.alias, decoded.iv)
        } catch (e: KeyInvalidated) {
            return invalidate()
        }
        current = keep
        _state.value = VaultState.Stored(keys.facts(keep.alias).securityLevel, blobs.modifiedAt(keep) ?: 0L)
    }

    /**
     * Step 1 of Set or Replace: a fresh key in the slot not in use. The stored password, if any, stays
     * until [store] succeeds. Check the password with [PasswordRule] before calling this.
     */
    fun beginStore(): StoreSession {
        val slot = current?.other ?: Slot.A
        keys.generate(slot.alias)
        return StoreSession(slot, keys.encryptCipher(slot.alias))
    }

    /**
     * Step 2 of Set or Replace, after the biometric: encrypt and write [password], then drop the old slot.
     * Throws [IllegalArgumentException] for a password [PasswordRule] refuses, before anything is encrypted
     * or written. The caller still owns and zeroes [password].
     */
    fun store(
        session: StoreSession,
        password: CharArray,
    ) {
        val verdict = PasswordRule.check(password)
        require(verdict == PasswordRule.Verdict.Ok) { "password refused: $verdict" }
        // Printable ASCII only, so each char is one byte and no charset encoder (or String) is needed.
        val plain = ByteArray(password.size) { password[it].code.toByte() }
        val ciphertext =
            try {
                session.cipher.doFinal(plain)
            } finally {
                plain.fill(0)
            }
        blobs.write(session.slot, VaultBlob.encode(session.cipher.iv, ciphertext))
        val old = current
        current = session.slot
        if (old != null && old != session.slot) discard(old)
        _state.value =
            VaultState.Stored(keys.facts(session.slot.alias).securityLevel, blobs.modifiedAt(session.slot) ?: 0L)
    }

    /**
     * Step 1 of Unlock: a cipher for the stored password. Returns null, with the state set, when there is
     * nothing to unlock or the key was invalidated (the vault has then cleared itself).
     */
    fun beginUnlock(): UnlockSession? {
        val slot = current ?: return null
        val decoded = decode(slot) ?: return invalidate().let { null }
        return try {
            UnlockSession(slot, keys.decryptCipher(slot.alias, decoded.iv))
        } catch (e: KeyInvalidated) {
            invalidate()
            null
        }
    }

    /**
     * Step 2 of Unlock, after the biometric: decrypt into a `CharArray`, run [block], and zero the array
     * afterwards, whether [block] returns or throws. A blob that fails its GCM tag (tampered or corrupt)
     * clears the vault.
     */
    fun <T> withPassword(
        session: UnlockSession,
        block: (CharArray) -> T,
    ): T {
        val decoded = decode(session.slot) ?: throw IllegalStateException("vault blob unreadable").also { invalidate() }
        val plain =
            try {
                session.cipher.doFinal(decoded.ciphertext)
            } catch (e: AEADBadTagException) {
                invalidate()
                throw e
            }
        val password = CharArray(plain.size) { (plain[it].toInt() and 0xFF).toChar() }
        plain.fill(0)
        try {
            return block(password)
        } finally {
            password.fill('\u0000')
        }
    }

    /** Delete: both slots' blobs (zero-overwritten) and keys. */
    fun clear() {
        Slot.entries.forEach(::discard)
        current = null
        _state.value = VaultState.Empty
    }

    private fun decode(slot: Slot): VaultBlob.Decoded? {
        val bytes = blobs.read(slot) ?: return null
        return (VaultBlob.decode(bytes) as? VaultBlob.Result.Ok)?.blob
    }

    private fun discard(slot: Slot) {
        blobs.clear(slot)
        if (keys.exists(slot.alias)) keys.delete(slot.alias)
    }

    private fun invalidate() {
        Slot.entries.forEach(::discard)
        current = null
        _state.value = VaultState.Invalidated
    }
}
