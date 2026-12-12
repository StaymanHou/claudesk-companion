package com.claudesk.companion.secrets

import android.app.KeyguardManager
import android.content.Context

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
        return PasswordVault(VaultKey { keyguard?.isDeviceLocked == true }, FileBlobStore(app.noBackupFilesDir))
    }
}
