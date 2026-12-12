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

    /** Throws [VaultKeystoreError] when the Keystore can't say. */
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

    /** No-op when absent. Throws [VaultKeystoreError] when the Keystore refuses. */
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
}

/**
 * A Keystore refusal other than invalidation, already classified. Our own type, so the vault needs no
 * Android class. The cause is kept for its class name only.
 */
class VaultKeystoreError(
    val failure: VaultFailure,
    cause: Throwable? = null,
) : Exception("vault keystore error: $failure", cause)
