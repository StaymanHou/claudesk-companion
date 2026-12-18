package com.claudesk.companion.linkprobe

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import javax.security.auth.x500.X500Principal

/**
 * M5 WP1: the probe's client keys, one Keystore EC P-256 signing key per storage class (`strongbox`, `tee`).
 * Keystore issues each key its own self-signed certificate, which is what the TLS client presents and what
 * the Mac-side listener pins. No user authentication (the link key in WP4 decides its own flags).
 */
object ProbeKeys {
    private const val PROVIDER = "AndroidKeyStore"

    enum class Store(
        val wire: String,
    ) {
        STRONGBOX("strongbox"),
        TEE("tee"),
    }

    fun parse(s: String?): Store? = Store.entries.firstOrNull { it.wire == s }

    fun alias(store: Store) = "linkprobe-${store.wire}"

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    fun exists(store: Store): Boolean = keyStore().containsAlias(alias(store))

    /** (Re)generates the key; returns the generation time in ms. Throws if StrongBox is unavailable. */
    fun generate(store: Store): Long {
        val ks = keyStore()
        if (ks.containsAlias(alias(store))) ks.deleteEntry(alias(store))
        val spec =
            KeyGenParameterSpec
                .Builder(alias(store), KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                .setCertificateSubject(X500Principal("CN=companion-link-probe"))
                .setIsStrongBoxBacked(store == Store.STRONGBOX)
                .build()
        val t0 = System.nanoTime()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).apply { initialize(spec) }.generateKeyPair()
        return (System.nanoTime() - t0) / 1_000_000
    }

    fun privateKey(store: Store): PrivateKey = keyStore().getKey(alias(store), null) as PrivateKey

    fun certificate(store: Store): X509Certificate = keyStore().getCertificate(alias(store)) as X509Certificate

    /** What the key actually got: `strongbox`, `tee`, `software` or `unknown`. */
    fun level(store: Store): String {
        val key = privateKey(store)
        val info = KeyFactory.getInstance(key.algorithm, PROVIDER).getKeySpec(key, KeyInfo::class.java)
        return when (info.securityLevel) {
            KeyProperties.SECURITY_LEVEL_STRONGBOX -> "strongbox"
            KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "tee"
            KeyProperties.SECURITY_LEVEL_SOFTWARE -> "software"
            else -> "unknown"
        }
    }

    /** The median time of [n] SHA256withECDSA signatures, the operation a TLS 1.3 client's CertificateVerify needs. */
    fun signMs(
        store: Store,
        n: Int,
    ): Long {
        val key = privateKey(store)
        val data = ByteArray(64) { it.toByte() }
        val times =
            (1..n).map {
                val t0 = System.nanoTime()
                Signature.getInstance("SHA256withECDSA").apply {
                    initSign(key)
                    update(data)
                    sign()
                }
                (System.nanoTime() - t0) / 1_000_000
            }
        return times.sorted()[times.size / 2]
    }
}
