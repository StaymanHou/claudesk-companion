package com.claudesk.companion.secrets

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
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
 */
class VaultKey : VaultKeyStore {
    private val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    override fun generate(alias: String): KeyFacts {
        delete(alias)
        try {
            make(alias, strongBox = true)
        } catch (e: StrongBoxUnavailableException) {
            make(alias, strongBox = false)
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

    override fun exists(alias: String): Boolean = keyStore.containsAlias(alias)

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
        }

    override fun delete(alias: String) {
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    override fun facts(alias: String): KeyFacts {
        val key = key(alias)
        val info = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE).getKeySpec(key, KeyInfo::class.java) as KeyInfo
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

    private fun key(alias: String): SecretKey = keyStore.getKey(alias, null) as SecretKey

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val TAG_BITS = 128
        private const val API_37 = 37

        /** The app's vault: the Keystore key plus blobs in `noBackupFilesDir`. */
        fun vault(context: Context) = PasswordVault(VaultKey(), FileBlobStore(context.noBackupFilesDir))
    }
}
