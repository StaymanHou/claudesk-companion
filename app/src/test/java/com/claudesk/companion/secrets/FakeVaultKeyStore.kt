package com.claudesk.companion.secrets

import java.security.AlgorithmParameters
import java.security.Key
import java.security.SecureRandom
import java.security.spec.AlgorithmParameterSpec
import javax.crypto.Cipher
import javax.crypto.CipherSpi
import javax.crypto.IllegalBlockSizeException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * A [VaultKeyStore] with JDK AES-GCM keys in memory, failing the way [VaultKey] does:
 * - [invalidate] makes an alias behave like a Keystore key after a new fingerprint enrollment;
 * - [vanish] deletes a key behind the vault's back (the phone's screen lock removed);
 * - [refuseInit] / [refuseGenerate] make cipher init / key generation refuse with a [VaultKeystoreError]
 *   (e.g. the phone is locked, or no biometric is enrolled);
 * - [refuseExists] / [refuseDelete] / [refuseFacts] make the Keystore's alias lookups and `KeyInfo` refuse
 *   the same way;
 * - [refuseDoFinal] makes every cipher's `doFinal` throw `IllegalBlockSizeException`, as an unauthenticated
 *   use does on the phone.
 *
 * Every cipher it hands out records the input arrays its `doFinal` saw, so a test can check the vault
 * zeroed its plaintext buffer afterwards.
 */
class FakeVaultKeyStore : VaultKeyStore {
    private val keys = mutableMapOf<String, SecretKey>()
    private val invalidated = mutableSetOf<String>()
    val doFinalInputs = mutableListOf<ByteArray>()
    var generated = 0
        private set
    var refuseInit: VaultFailure? = null
    var refuseGenerate: VaultFailure? = null
    var refuseExists: VaultFailure? = null
    var refuseDelete: VaultFailure? = null
    var refuseFacts: VaultFailure? = null
    var refuseDoFinal = false

    fun invalidate(alias: String) {
        invalidated += alias
    }

    fun vanish(alias: String) {
        keys -= alias
    }

    fun aliases(): Set<String> = keys.keys.toSet()

    override fun generate(alias: String): KeyFacts {
        refuseGenerate?.let { throw VaultKeystoreError(it) }
        generated++
        invalidated -= alias
        keys[alias] = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return facts(alias)
    }

    override fun exists(alias: String): Boolean {
        refuseExists?.let { throw VaultKeystoreError(it) }
        return alias in keys
    }

    override fun encryptCipher(alias: String): Cipher {
        val key = usable(alias)
        val inner = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        return recording(inner, Cipher.ENCRYPT_MODE, key, null)
    }

    override fun decryptCipher(
        alias: String,
        iv: ByteArray,
    ): Cipher {
        val key = usable(alias)
        val spec = GCMParameterSpec(128, iv)
        val inner = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, spec) }
        return recording(inner, Cipher.DECRYPT_MODE, key, spec)
    }

    private fun usable(alias: String): SecretKey {
        if (alias in invalidated) throw KeyInvalidated()
        val key = keys[alias] ?: throw KeyInvalidated()
        refuseInit?.let { throw VaultKeystoreError(it) }
        return key
    }

    override fun delete(alias: String) {
        refuseDelete?.let { throw VaultKeystoreError(it) }
        keys -= alias
        invalidated -= alias
    }

    override fun facts(alias: String): KeyFacts {
        if (alias !in keys) throw KeyInvalidated()
        refuseFacts?.let { throw VaultKeystoreError(it) }
        return KeyFacts(
            SecurityLevel.STRONGBOX,
            perUse = true,
            biometricStrongOnly = true,
            invalidatedByEnrollment = true,
            unlockedDeviceRequired = true,
        )
    }

    private fun recording(
        inner: Cipher,
        mode: Int,
        key: Key,
        spec: AlgorithmParameterSpec?,
    ): Cipher {
        val spi = RecordingSpi(inner, doFinalInputs) { refuseDoFinal }
        return object : Cipher(spi, inner.provider, "AES/GCM/NoPadding") {}.apply {
            if (spec == null) init(mode, key) else init(mode, key, spec)
        }
    }

    /** Delegates to an already-initialised JDK cipher; its own init calls are ignored. */
    private class RecordingSpi(
        private val inner: Cipher,
        private val seen: MutableList<ByteArray>,
        private val refuse: () -> Boolean,
    ) : CipherSpi() {
        override fun engineSetMode(mode: String?) = Unit

        override fun engineSetPadding(padding: String?) = Unit

        override fun engineGetBlockSize() = inner.blockSize

        override fun engineGetOutputSize(inputLen: Int) = inner.getOutputSize(inputLen)

        override fun engineGetIV(): ByteArray? = inner.iv

        override fun engineGetParameters(): AlgorithmParameters? = inner.parameters

        override fun engineInit(
            opmode: Int,
            key: Key?,
            random: SecureRandom?,
        ) = Unit

        override fun engineInit(
            opmode: Int,
            key: Key?,
            params: AlgorithmParameterSpec?,
            random: SecureRandom?,
        ) = Unit

        override fun engineInit(
            opmode: Int,
            key: Key?,
            params: AlgorithmParameters?,
            random: SecureRandom?,
        ) = Unit

        override fun engineUpdate(
            input: ByteArray?,
            inputOffset: Int,
            inputLen: Int,
        ): ByteArray? = inner.update(input, inputOffset, inputLen)

        override fun engineUpdate(
            input: ByteArray?,
            inputOffset: Int,
            inputLen: Int,
            output: ByteArray?,
            outputOffset: Int,
        ) = inner.update(input, inputOffset, inputLen, output, outputOffset)

        override fun engineDoFinal(
            input: ByteArray?,
            inputOffset: Int,
            inputLen: Int,
        ): ByteArray? {
            if (refuse()) throw IllegalBlockSizeException("not authenticated (fake)")
            input?.let { seen += it }
            return inner.doFinal(input, inputOffset, inputLen)
        }

        override fun engineDoFinal(
            input: ByteArray?,
            inputOffset: Int,
            inputLen: Int,
            output: ByteArray?,
            outputOffset: Int,
        ): Int {
            if (refuse()) throw IllegalBlockSizeException("not authenticated (fake)")
            input?.let { seen += it }
            return inner.doFinal(input, inputOffset, inputLen, output, outputOffset)
        }
    }
}
