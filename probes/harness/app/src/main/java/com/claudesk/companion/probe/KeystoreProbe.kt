package com.claudesk.companion.probe

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * WBS 4.1 / 4.2. A probe-only key under the arch "Security model" conditions 1-3:
 * StrongBox (TEE fallback), a fresh strong biometric per use, invalidated by new
 * enrollment. It only ever protects [DUMMY_SECRET], never the real Mac password.
 */
class KeystoreProbe(
    private val activity: FragmentActivity,
) {
    private val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    private val prefs = activity.getSharedPreferences("wp4-crypt", Context.MODE_PRIVATE)

    /** `probe=keystore` (and `regen=true` to delete and recreate the key). */
    fun keystore(regen: Boolean) {
        if (regen) {
            keyStore.deleteEntry(KEY_ALIAS)
            prefs.edit { clear() }
        }
        val pm = activity.packageManager
        // Device facts, logged whether or not a key can be made.
        val device =
            arrayOf<Pair<String, Any?>>(
                "sdk" to Build.VERSION.SDK_INT,
                "canAuthStrong" to canAuthName(BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG)),
                "featStrongbox" to pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE),
                "featFingerprint" to pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT),
                "featFace" to featFace(pm),
            )
        val created = !keyStore.containsAlias(KEY_ALIAS)
        val strongbox =
            try {
                if (created) generate() else "existing"
            } catch (e: Exception) {
                // e.g. no biometric enrolled: a result to record, not a crash.
                val cause = generateSequence<Throwable>(e) { it.cause }.last()
                ProbeLog.result(
                    "keystore",
                    *device,
                    "result" to "gen-error",
                    "exception" to e.javaClass.simpleName,
                    "cause" to cause.javaClass.simpleName,
                    "msg" to cause.message,
                )
                return
            }
        val key = keyStore.getKey(KEY_ALIAS, null) as SecretKey
        val info = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE).getKeySpec(key, KeyInfo::class.java) as KeyInfo
        ProbeLog.result(
            "keystore",
            *device,
            "result" to "ok",
            "created" to created,
            "strongbox" to strongbox,
            "security" to securityLevel(info),
            "insideSecureHw" to insideSecureHardware(info),
            "perUse" to perUse(info),
            "invalidateOnEnroll" to info.isInvalidatedByBiometricEnrollment,
            "userAuthRequired" to info.isUserAuthenticationRequired,
        )
    }

    /** `probe=crypt`: encrypt once (one prompt), then decrypt on every run (one prompt). */
    fun crypt() {
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            ProbeLog.result("crypt", "result" to "no-key", "hint" to "run_probe=keystore_first")
            return
        }
        val stored = prefs.getString(PREF_CT, null)
        if (stored == null) encrypt() else decrypt(stored, prefs.getString(PREF_IV, null) ?: "")
    }

    /** `probe=crypt-reset`: forget the stored ciphertext so the next crypt encrypts again. */
    fun cryptReset() {
        prefs.edit { clear() }
        ProbeLog.result("crypt-reset", "result" to "ok")
    }

    private fun encrypt() {
        val cipher = initCipher(Cipher.ENCRYPT_MODE, null) ?: return
        prompt("encrypt", cipher) { c, authType ->
            val ct = c.doFinal(DUMMY_SECRET.toByteArray())
            prefs.edit {
                putString(PREF_CT, Base64.encodeToString(ct, Base64.NO_WRAP))
                putString(PREF_IV, Base64.encodeToString(c.iv, Base64.NO_WRAP))
            }
            ProbeLog.result("crypt", "step" to "encrypt", "result" to "ok", "authType" to authType)
            // Chain into the decrypt so one `crypt` run proves the round trip. Posted, so the
            // first prompt has dismissed before the second one shows.
            val ctB64 = Base64.encodeToString(ct, Base64.NO_WRAP)
            val ivB64 = Base64.encodeToString(c.iv, Base64.NO_WRAP)
            activity.window.decorView.postDelayed({ decrypt(ctB64, ivB64) }, PROMPT_GAP_MS)
        }
    }

    private fun decrypt(
        ctB64: String,
        ivB64: String,
    ) {
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val cipher = initCipher(Cipher.DECRYPT_MODE, iv) ?: return
        prompt("decrypt", cipher) { c, authType ->
            val pt = String(c.doFinal(Base64.decode(ctB64, Base64.NO_WRAP)))
            ProbeLog.result(
                "crypt",
                "step" to "decrypt",
                "result" to "ok",
                "roundtrip" to if (pt == DUMMY_SECRET) "match" else "MISMATCH",
                "authType" to authType,
            )
        }
    }

    /** Null (and a logged result) when the key can no longer be used. */
    private fun initCipher(
        mode: Int,
        iv: ByteArray?,
    ): Cipher? {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        return try {
            val key = keyStore.getKey(KEY_ALIAS, null) as SecretKey
            if (iv == null) cipher.init(mode, key) else cipher.init(mode, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher
        } catch (e: KeyPermanentlyInvalidatedException) {
            ProbeLog.result("crypt", "result" to "invalidated", "exception" to e.javaClass.simpleName)
            null
        } catch (e: Exception) {
            ProbeLog.result("crypt", "result" to "init-error", "exception" to e.javaClass.simpleName, "msg" to e.message)
            null
        }
    }

    private fun prompt(
        step: String,
        cipher: Cipher,
        onOk: (Cipher, String) -> Unit,
    ) {
        val callback =
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val c = result.cryptoObject?.cipher
                    if (c == null) {
                        ProbeLog.result("crypt", "step" to step, "result" to "no-cipher")
                        return
                    }
                    try {
                        onOk(c, authTypeName(result.authenticationType))
                    } catch (e: Exception) {
                        ProbeLog.result("crypt", "step" to step, "result" to "dofinal-error", "exception" to e.javaClass.simpleName)
                    }
                }

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence,
                ) {
                    ProbeLog.result("crypt", "step" to step, "result" to "error", "code" to errorCode, "msg" to errString)
                }

                override fun onAuthenticationFailed() {
                    // A non-matching finger/face; the prompt stays up, so this is only a note.
                    ProbeLog.result("crypt", "step" to step, "result" to "attempt-failed")
                }
            }
        val info =
            BiometricPrompt.PromptInfo
                .Builder()
                .setTitle("WP4 probe: $step")
                .setSubtitle("Dummy secret only")
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                .setNegativeButtonText("Cancel")
                .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            .authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    /** Returns "granted", or "unavailable" when it fell back to the TEE. */
    private fun generate(): String =
        try {
            generateKey(strongBox = true)
            "granted"
        } catch (_: StrongBoxUnavailableException) {
            generateKey(strongBox = false)
            "unavailable"
        }

    private fun generateKey(strongBox: Boolean) {
        val spec =
            KeyGenParameterSpec
                .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .setIsStrongBoxBacked(strongBox)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .apply { setPerUseAuth(this) }
                .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private fun setPerUseAuth(b: KeyGenParameterSpec.Builder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            // API 28-29: -1 means "every use needs a biometric bound to a CryptoObject".
            @Suppress("DEPRECATION")
            b.setUserAuthenticationValidityDurationSeconds(-1)
        }
    }

    private fun securityLevel(info: KeyInfo): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "STRONGBOX"
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "TRUSTED_ENVIRONMENT"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "SOFTWARE"
                KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE -> "UNKNOWN_SECURE"
                else -> "UNKNOWN(${info.securityLevel})"
            }
        } else {
            "n/a(API${Build.VERSION.SDK_INT})"
        }

    @Suppress("DEPRECATION")
    private fun insideSecureHardware(info: KeyInfo): Boolean = info.isInsideSecureHardware

    private fun perUse(info: KeyInfo): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "api30:timeout=${info.userAuthenticationValidityDurationSeconds}:type=${info.userAuthenticationType}"
        } else {
            @Suppress("DEPRECATION")
            "legacy:timeout=${info.userAuthenticationValidityDurationSeconds}"
        }

    private fun featFace(pm: PackageManager): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            pm.hasSystemFeature(PackageManager.FEATURE_FACE).toString()
        } else {
            "n/a(API${Build.VERSION.SDK_INT})"
        }

    private fun canAuthName(code: Int): String =
        when (code) {
            BiometricManager.BIOMETRIC_SUCCESS -> "SUCCESS"
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "NO_HARDWARE"
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "HW_UNAVAILABLE"
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "NONE_ENROLLED"
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "SECURITY_UPDATE_REQUIRED"
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> "UNSUPPORTED"
            else -> "code$code"
        }

    private fun authTypeName(t: Int): String =
        when (t) {
            BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC -> "biometric"
            BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL -> "credential"
            else -> "unknown($t)"
        }

    companion object {
        /** Never the real password (CLAUDE.md security posture). */
        const val DUMMY_SECRET = "wp4-dummy-secret"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "wp4-probe-key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val GCM_TAG_BITS = 128
        private const val PREF_CT = "ct"
        private const val PREF_IV = "iv"
        private const val PROMPT_GAP_MS = 600L
    }
}
