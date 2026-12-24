package com.claudesk.companion.secrets

import javax.crypto.Cipher

/**
 * Where the vault's AES key lives. On the phone that is the Android Keystore ([VaultKey]); in unit tests a
 * fake that hands out JDK ciphers. Keeping the vault behind this seam is what lets its state machine run
 * as a plain JVM test, since nothing here can pass a biometric.
 */
interface VaultKeyStore {
    /**
     * Make a fresh key under [alias], replacing any key already there. Throws [VaultKeystoreError] when the
     * Keystore refuses (e.g. [VaultFailure.NO_BIOMETRIC] with no fingerprint or face enrolled).
     */
    fun generate(alias: String): KeyFacts

    /** Throws [VaultKeystoreError] (or [KeyInvalidated]) when the Keystore can't say. */
    fun exists(alias: String): Boolean

    /**
     * A cipher ready to encrypt. Using it needs a biometric; creating it doesn't. Throws [KeyInvalidated]
     * after a new enrollment or when the key is gone, and [VaultKeystoreError] for any other refusal (e.g.
     * the phone is locked).
     */
    fun encryptCipher(alias: String): Cipher

    /** A cipher ready to decrypt a blob encrypted with [iv]. Throws as [encryptCipher] does. */
    fun decryptCipher(
        alias: String,
        iv: ByteArray,
    ): Cipher

    /** No-op when absent. Throws [VaultKeystoreError] (or [KeyInvalidated]) when the Keystore refuses. */
    fun delete(alias: String)

    /** Throws [KeyInvalidated] when the key is gone, [VaultKeystoreError] when the Keystore can't say. */
    fun facts(alias: String): KeyFacts
}

/** The key's properties as the Keystore reports them (stored-password conditions 1–3). Not secret. */
data class KeyFacts(
    val securityLevel: SecurityLevel,
    /** Every use needs its own authentication (validity 0 s), bound to one cipher operation. */
    val perUse: Boolean,
    val biometricStrongOnly: Boolean,
    val invalidatedByEnrollment: Boolean,
    /** null where the platform can't report it (before API 36.1). */
    val unlockedDeviceRequired: Boolean?,
)

enum class SecurityLevel { STRONGBOX, TEE, SOFTWARE, UNKNOWN }

/**
 * The key was permanently invalidated: a fingerprint or face was enrolled, or all were removed (condition
 * 3), or the key is gone (e.g. the phone's screen lock was removed, which deletes auth-bound keys). The
 * vault clears itself and asks for the password again. Our own type, so the vault needs no Android class.
 */
class KeyInvalidated(
    cause: Throwable? = null,
) : Exception("vault key invalidated", cause)

/**
 * Why a vault operation failed, other than invalidation. A reason the UI can name; never the password,
 * its length, or an exception message.
 */
enum class VaultFailure {
    /** The phone is locked: a `setUnlockedDeviceRequired` key refuses until it is unlocked. */
    DEVICE_LOCKED,

    /** No strong biometric is enrolled, so a per-use biometric key can't be made. */
    NO_BIOMETRIC,

    /** Any other Keystore refusal. */
    KEYSTORE,

    /** The blob couldn't be written. */
    STORAGE,

    /**
     * A session used twice, or begun before the vault moved on (another Set/Replace or a Delete
     * completed in between): a caller race, not a Keystore refusal. Nothing was changed.
     */
    STALE,
}

/**
 * A Keystore refusal other than invalidation, already classified. Our own type, so the vault needs no
 * Android class. The cause is kept for its class name only.
 */
class VaultKeystoreError(
    val failure: VaultFailure,
    cause: Throwable? = null,
) : Exception("vault keystore error: $failure", cause)

/**
 * Sorts a Keystore failure into one of the vault's two types. Pure, so it is unit-tested. The cause chain is
 * walked: keystore2 can wrap a permanently invalidated key in another exception (e.g. `getKey` throwing an
 * `UnrecoverableKeyException` whose cause is `KeyPermanentlyInvalidatedException`), and that must read as
 * [KeyInvalidated] ("set again"), not as a refusal that keeps a password nobody can decrypt.
 */
object KeystoreFailures {
    private const val MAX_CAUSES = 8

    /**
     * Why a new key was refused with Android's "illegal parameter or state" exceptions. They are what it throws with no
     * biometric enrolled, but not only then, so [NO_BIOMETRIC][VaultFailure.NO_BIOMETRIC] is said only when that is so.
     */
    fun creation(
        e: Throwable,
        locked: Boolean,
        hasBiometric: Boolean,
    ): VaultKeystoreError =
        VaultKeystoreError(
            when {
                locked -> VaultFailure.DEVICE_LOCKED
                !hasBiometric -> VaultFailure.NO_BIOMETRIC
                else -> VaultFailure.KEYSTORE
            },
            e,
        )

    fun classify(
        e: Throwable,
        locked: Boolean,
        isInvalidation: (Throwable) -> Boolean,
        isLockRefusal: (Throwable) -> Boolean,
    ): Exception {
        val chain = generateSequence(e) { it.cause }.take(MAX_CAUSES).toList()
        return when {
            chain.any(isInvalidation) -> KeyInvalidated(e)
            locked || chain.any(isLockRefusal) -> VaultKeystoreError(VaultFailure.DEVICE_LOCKED, e)
            else -> VaultKeystoreError(VaultFailure.KEYSTORE, e)
        }
    }
}
