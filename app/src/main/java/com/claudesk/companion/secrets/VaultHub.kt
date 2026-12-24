package com.claudesk.companion.secrets

import android.app.KeyguardManager
import android.content.Context
import android.util.Log
import androidx.biometric.BiometricManager
import com.claudesk.companion.AppInfo

/**
 * The process's one [PasswordVault], like `HidHub` for the HID link. **Never construct a second vault:**
 * opening one deletes keys that have no blob, so it would destroy the key of a Set still waiting at the
 * biometric prompt (WP2 review, SURFACE-2026-12-12-QUALITY-VAULT-SINGLE-OWNER).
 *
 * The first call opens the vault, which is Keystore work (StrongBox, tens of ms): make it off the main
 * thread.
 */
object VaultHub {
    @Volatile
    private var instance: PasswordVault? = null

    fun vault(context: Context): PasswordVault =
        instance ?: synchronized(this) {
            instance ?: open(context.applicationContext).also { instance = it }
        }

    private fun open(app: Context): PasswordVault {
        val keyguard = app.getSystemService(KeyguardManager::class.java)
        val key =
            VaultKey(
                hasBiometric = {
                    BiometricManager.from(app).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) !=
                        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
                },
                isDeviceLocked = { keyguard?.isDeviceLocked == true },
            )
        return PasswordVault(LoggingKeyStore(key), FileBlobStore(app.noBackupFilesDir))
    }

    /**
     * Logs each new key's properties as Android reports them, so a device check can read conditions 1–3
     * from logcat (arch → M3 verification additions). Booleans and the security level only; nothing about
     * the password.
     */
    private class LoggingKeyStore(
        private val inner: VaultKeyStore,
    ) : VaultKeyStore by inner {
        override fun generate(alias: String): KeyFacts = inner.generate(alias).also { Log.i(AppInfo.LOG_TAG, keyLine(it)) }
    }

    fun keyLine(f: KeyFacts): String =
        "vault key security=${f.securityLevel} perUse=${f.perUse} " +
            "authType=${if (f.biometricStrongOnly) "BIOMETRIC_STRONG" else "other"} " +
            "invalidateOnEnroll=${f.invalidatedByEnrollment} " +
            "unlockedDeviceRequired=${f.unlockedDeviceRequired ?: "unreported"}"
}
