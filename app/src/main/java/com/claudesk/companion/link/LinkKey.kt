package com.claudesk.companion.link

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.ProviderException
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.security.auth.x500.X500Principal

/**
 * The phone's link key (arch → Pairing and authentication): an Android Keystore EC P-256 signing key, non-exportable,
 * **StrongBox** (WP1: a signature ~40 ms; the TEE only if StrongBox key generation fails), usable only while the phone
 * is unlocked (`setUnlockedDeviceRequired`, which Claudesk asked for in M21: a paired phone is the operator's keyboard
 * with no per-command confirm). Keystore issues it a self-signed certificate: that certificate is what the TLS client
 * presents and what Claudesk pins. No biometric per connection: the link isn't a secret. Unpair deletes it (WP5).
 * Nothing here logs; callers log the level and timings only, never the certificate or its fingerprint.
 */
object LinkKey {
    const val ALIAS = "companion-link"
    private const val PROVIDER = "AndroidKeyStore"

    /** Where the key lives: `strongbox`, `tee`, `software` or `unknown`. */
    enum class Level(
        val wire: String,
    ) {
        StrongBox("strongbox"),
        Tee("tee"),
        Software("software"),
        Unknown("unknown"),
    }

    data class Info(
        val level: Level,
        /** Read back from Keystore; null below API 37 (KeyInfo has it from 36.1), where it is only set, not checked. */
        val unlockedDeviceRequired: Boolean?,
        /** Set when this call generated the key: how long it took. */
        val generatedMs: Long?,
    )

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    fun exists(): Boolean = keyStore().containsAlias(ALIAS)

    /** The key, generated on first use. StrongBox first; the TEE only when StrongBox refuses to generate it. */
    @Synchronized
    fun ensure(): Info {
        if (exists()) return info(null)
        val t0 = System.nanoTime()
        try {
            generate(strongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            generate(strongBox = false)
        } catch (_: ProviderException) {
            // Some StrongBox failures surface as a plain ProviderException; fall back the same way.
            generate(strongBox = false)
        }
        return info((System.nanoTime() - t0) / 1_000_000)
    }

    private fun generate(strongBox: Boolean) {
        val spec =
            KeyGenParameterSpec
                .Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                // TLS 1.3's ecdsa_secp256r1_sha256 signs a SHA-256 digest; NONE lets Conscrypt pass a digest it made itself.
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
                .setCertificateSubject(X500Principal("CN=claudesk-companion"))
                .setUnlockedDeviceRequired(true)
                .setIsStrongBoxBacked(strongBox)
                .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).apply { initialize(spec) }.generateKeyPair()
    }

    fun privateKey(): PrivateKey = keyStore().getKey(ALIAS, null) as PrivateKey

    fun certificate(): X509Certificate = keyStore().getCertificate(ALIAS) as X509Certificate

    private fun info(generatedMs: Long?): Info {
        val key = privateKey()
        val ki = KeyFactory.getInstance(key.algorithm, PROVIDER).getKeySpec(key, KeyInfo::class.java)
        val level =
            when (ki.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> Level.StrongBox
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> Level.Tee
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> Level.Software
                else -> Level.Unknown
            }
        val unlocked = if (Build.VERSION.SDK_INT >= 37) ki.isUnlockedDeviceRequired else null
        return Info(level, unlocked, generatedMs)
    }

    /**
     * Whether Keystore will sign with the key right now: one throwaway SHA256withECDSA signature (~40 ms in StrongBox).
     * Asked only after a handshake failure, to tell a locked key (unlocked-device-required, keystore2 LOCKED) from
     * the network.
     */
    fun canSign(): Boolean =
        try {
            Signature.getInstance("SHA256withECDSA").run {
                initSign(privateKey())
                update(ByteArray(32))
                sign()
            }
            true
        } catch (_: Exception) {
            false
        }

    /** The certificate as PEM (public only), for Claudesk's pins. */
    fun certificatePem(): String =
        "-----BEGIN CERTIFICATE-----\n" +
            Base64.getMimeEncoder(PEM_LINE, "\n".toByteArray()).encodeToString(certificate().encoded) +
            "\n-----END CERTIFICATE-----\n"

    /** Unpair / forget: the key is gone, so the old pin on Claudesk's side is dead too. */
    @Synchronized
    fun delete() {
        val ks = keyStore()
        if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
    }

    private const val PEM_LINE = 64
}
