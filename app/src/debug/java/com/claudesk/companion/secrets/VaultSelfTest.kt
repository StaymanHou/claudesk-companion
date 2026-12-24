package com.claudesk.companion.secrets

/**
 * The debug build's key check (`--ez vaultSelfTest true`, M3 WBS 2.6). It proves the vault key's
 * properties on the phone without a biometric. Creating a key needs no authentication, but *using* it
 * must be refused until a biometric is passed. It uses its own throwaway alias and never touches the
 * vault's slots or files.
 */
object VaultSelfTest {
    const val ALIAS = "vault-selftest"

    /** Runs the check and returns its one log line. Keys only; there is no password here. */
    fun run(keys: VaultKeyStore): String {
        val facts =
            try {
                keys.generate(ALIAS)
            } catch (e: Exception) {
                // e.g. no biometric enrolled: a result, not a crash.
                return "vault self-test result=gen-error exception=${e.javaClass.simpleName}"
            }
        val use =
            try {
                keys.encryptCipher(ALIAS).doFinal(byteArrayOf(1))
                "allowed"
            } catch (e: Exception) {
                "refused refusedBy=${e.javaClass.simpleName}"
            }
        keys.delete(ALIAS)
        return "vault self-test " +
            "security=${facts.securityLevel} " +
            "perUse=${facts.perUse} " +
            "authType=${if (facts.biometricStrongOnly) "BIOMETRIC_STRONG" else "other"} " +
            "invalidateOnEnroll=${facts.invalidatedByEnrollment} " +
            "unlockedDeviceRequired=${facts.unlockedDeviceRequired ?: "unreported"} " +
            "unauthenticatedUse=$use " +
            "deleted=${!keys.exists(ALIAS)}"
    }
}
