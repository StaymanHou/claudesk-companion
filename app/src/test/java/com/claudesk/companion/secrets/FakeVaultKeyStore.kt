package com.claudesk.companion.secrets

import java.security.AlgorithmParameters
import java.security.Key
import java.security.SecureRandom
import java.security.spec.AlgorithmParameterSpec
import javax.crypto.Cipher
import javax.crypto.CipherSpi
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * A [VaultKeyStore] with JDK AES-GCM keys in memory. [invalidate] makes an alias behave like a Keystore key
 * after a new fingerprint enrollment. Every cipher it hands out records the input arrays its `doFinal`
 * saw, so a test can check the vault zeroed its plaintext buffer afterwards.
 */
class FakeVaultKeyStore : VaultKeyStore {
    private val keys = mutableMapOf<String, SecretKey>()
    private val invalidated = mutableSetOf<String>()
    val doFinalInputs = mutableListOf<ByteArray>()
    var generated = 0
        private set

    fun invalidate(alias: String) {
        invalidated += alias
    }

    fun aliases(): Set<String> = keys.keys.toSet()

    override fun generate(alias: String): KeyFacts {
        generated++
        invalidated -= alias
        keys[alias] = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return facts(alias)
    }

    override fun exists(alias: String) = alias in keys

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
        return keys[alias] ?: error("no key $alias")
    }

    override fun delete(alias: String) {
        keys -= alias
        invalidated -= alias
    }

    override fun facts(alias: String) =
        KeyFacts(
            SecurityLevel.STRONGBOX,
            perUse = true,
            biometricStrongOnly = true,
            invalidatedByEnrollment = true,
            unlockedDeviceRequired = true,
        )

    private fun recording(
        inner: Cipher,
        mode: Int,
        key: Key,
        spec: AlgorithmParameterSpec?,
    ): Cipher {
        val spi = RecordingSpi(inner, doFinalInputs)
        return object : Cipher(spi, inner.provider, "AES/GCM/NoPadding") {}.apply {
            if (spec == null) init(mode, key) else init(mode, key, spec)
        }
    }

    /** Delegates to an already-initialised JDK cipher; its own init calls are ignored. */
    private class RecordingSpi(
        private val inner: Cipher,
        private val seen: MutableList<ByteArray>,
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
            input?.let { seen += it }
            return inner.doFinal(input, inputOffset, inputLen, output, outputOffset)
        }
    }
}
