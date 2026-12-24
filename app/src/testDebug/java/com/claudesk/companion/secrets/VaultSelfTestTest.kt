package com.claudesk.companion.secrets

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The debug build's key check ([VaultSelfTest], src/debug). */
class VaultSelfTestTest {
    private val keys = FakeVaultKeyStore()

    @Test
    fun `the self-test reports the key facts and that unauthenticated use is refused`() {
        // On the JVM fake nothing refuses an unauthenticated use, so the line says "allowed": the device
        // run is what proves refusal. This pins the line's shape and that the throwaway alias is deleted.
        val line = VaultSelfTest.run(keys)
        assertTrue(line.startsWith("vault self-test security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG"), line)
        assertTrue(line.contains("invalidateOnEnroll=true unlockedDeviceRequired=true unauthenticatedUse=allowed"), line)
        assertTrue(line.endsWith("deleted=true"), line)
        assertFalse(keys.exists(VaultSelfTest.ALIAS))
    }
}
