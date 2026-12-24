package com.claudesk.companion.secrets

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.security.keystore.UserNotAuthenticatedException
import java.security.GeneralSecurityException
import java.security.InvalidAlgorithmParameterException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * The vault's key in the Android Keystore (arch → Security model, conditions 1–3): AES-256-GCM,
 * StrongBox first (TEE only if StrongBox refuses), a fresh strong biometric for every use, invalidated
 * by a new fingerprint or face, and unusable while the phone is locked. The WP4b probe proved these
 * flags on the Pixel 8a (`probes.md` §Pixel 8a catch-up).
 *
 * Every Keystore failure leaves as one of our own two types: [KeyInvalidated] (new enrollment, or the key
 * is gone) or [VaultKeystoreError] (anything else, classified). [isDeviceLocked] tells a refusal caused
 * by a locked phone from the rest; the Keystore's own exceptions don't say so reliably.
 */
class VaultKey(
    /** Whether a strong biometric is enrolled; asked only to explain a refused new key. */
    private val hasBiometric: () -> Boolean = { false },
    private val isDeviceLocked: () -> Boolean = { false },
) : VaultKeyStore {
    private val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    override fun generate(alias: String): KeyFacts {
        delete(alias)
        try {
            try {
                make(alias, strongBox = true)
            } catch (e: StrongBoxUnavailableException) {
                make(alias, strongBox = false)
            }
        } catch (e: InvalidAlgorithmParameterException) {
            // "At least one biometric must be enrolled to create keys requiring user authentication".
            throw KeystoreFailures.creation(e, isDeviceLocked(), hasBiometric())
        } catch (e: IllegalStateException) {
            throw KeystoreFailures.creation(e, isDeviceLocked(), hasBiometric())
        } catch (e: GeneralSecurityException) {
            throw refusal(e)
        } catch (e: ProviderException) {
            throw refusal(e)
        }
        return facts(alias)
    }

    private fun make(
        alias: String,
        strongBox: Boolean,
    ) {
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(KEY_BITS)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .setUnlockedDeviceRequired(true)
                .setIsStrongBoxBacked(strongBox)
                .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    override fun exists(alias: String): Boolean =
        try {
            keyStore.containsAlias(alias)
        } catch (e: KeyStoreException) {
            throw refusal(e)
        } catch (e: ProviderException) {
            throw refusal(e)
        }

    override fun encryptCipher(alias: String): Cipher = cipher { init(Cipher.ENCRYPT_MODE, key(alias)) }

    override fun decryptCipher(
        alias: String,
        iv: ByteArray,
    ): Cipher = cipher { init(Cipher.DECRYPT_MODE, key(alias), GCMParameterSpec(TAG_BITS, iv)) }

    private fun cipher(init: Cipher.() -> Unit): Cipher =
        try {
            Cipher.getInstance(TRANSFORMATION).apply(init)
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw KeyInvalidated(e)
        } catch (e: GeneralSecurityException) {
            throw refusal(e)
        } catch (e: ProviderException) {
            throw refusal(e)
        }

    /** Any Keystore failure, sorted: invalidated (anywhere in the cause chain), a locked phone, or other. */
    private fun refusal(e: Exception): Exception =
        KeystoreFailures.classify(
            e,
            locked = isDeviceLocked(),
            isInvalidation = { it is KeyPermanentlyInvalidatedException },
            isLockRefusal = { it is UserNotAuthenticatedException },
        )

    override fun delete(alias: String) {
        try {
            if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
        } catch (e: KeyStoreException) {
            throw refusal(e)
        } catch (e: ProviderException) {
            throw refusal(e)
        }
    }

    override fun facts(alias: String): KeyFacts {
        val key = key(alias)
        val info =
            try {
                SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE).getKeySpec(key, KeyInfo::class.java) as KeyInfo
            } catch (e: GeneralSecurityException) {
                throw refusal(e)
            } catch (e: ProviderException) {
                // AndroidKeyStoreSecretKeyFactorySpi wraps Keystore errors as ProviderException.
                throw refusal(e)
            }
        return KeyFacts(
            securityLevel =
                when (info.securityLevel) {
                    KeyProperties.SECURITY_LEVEL_STRONGBOX -> SecurityLevel.STRONGBOX
                    KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> SecurityLevel.TEE
                    KeyProperties.SECURITY_LEVEL_SOFTWARE -> SecurityLevel.SOFTWARE
                    else -> SecurityLevel.UNKNOWN
                },
            perUse = info.isUserAuthenticationRequired && info.userAuthenticationValidityDurationSeconds == 0,
            biometricStrongOnly = info.userAuthenticationType == KeyProperties.AUTH_BIOMETRIC_STRONG,
            invalidatedByEnrollment = info.isInvalidatedByBiometricEnrollment,
            // KeyInfo reports it from API 36.1 (api-versions.xml); the Pixel is on 37.
            unlockedDeviceRequired = if (Build.VERSION.SDK_INT >= API_37) info.isUnlockedDeviceRequired else null,
        )
    }

    /** The key, or [KeyInvalidated] when it is gone (e.g. deleted with the phone's screen lock). */
    private fun key(alias: String): SecretKey =
        try {
            keyStore.getKey(alias, null) as? SecretKey
        } catch (e: GeneralSecurityException) {
            throw refusal(e)
        } catch (e: ProviderException) {
            throw refusal(e)
        } ?: throw KeyInvalidated()

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val TAG_BITS = 128
        private const val API_37 = 37
    }
}
