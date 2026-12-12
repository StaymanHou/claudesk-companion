package com.claudesk.companion.secrets

import javax.crypto.Cipher

/**
 * Where the vault's AES key lives. On the phone that is the Android Keystore ([VaultKey]); in unit tests a
 * fake that hands out JDK ciphers. Keeping the vault behind this seam is what lets its state machine run
 * as a plain JVM test, since nothing here can pass a biometric.
 */
interface VaultKeyStore {
    /** Make a fresh key under [alias], replacing any key already there. */
    fun generate(alias: String): KeyFacts

    fun exists(alias: String): Boolean

    /** A cipher ready to encrypt. Using it needs a biometric; creating it doesn't. */
    fun encryptCipher(alias: String): Cipher

    /** A cipher ready to decrypt a blob encrypted with [iv]. Throws [KeyInvalidated] after a new enrollment. */
    fun decryptCipher(
        alias: String,
        iv: ByteArray,
    ): Cipher

    fun delete(alias: String)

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
 * 3). The vault clears itself and asks for the password again. Our own type, so the vault needs no Android
 * class.
 */
class KeyInvalidated(
    cause: Throwable? = null,
) : Exception("vault key invalidated", cause)
