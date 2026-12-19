package com.claudesk.companion.link

import java.net.Socket
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * A TLS 1.3 client context that presents the one link key and trusts exactly one server certificate, by the SHA-256
 * of its DER encoding (the pin from the pairing QR's `fp`). No CA and no host-name check: the pin is Claudesk's
 * identity. The platform's provider (Conscrypt) does the handshake. Carried from WP1's probe (`PinnedTls`, archived
 * with the probe build), plus [PinMismatch] so a wrong server key reads as "pair again", never as a network error.
 */
object PinnedTls {
    fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun context(
        alias: String,
        key: PrivateKey,
        chain: Array<X509Certificate>,
        pinHex: String,
    ): SSLContext =
        SSLContext.getInstance("TLSv1.3").apply {
            init(arrayOf(OneKey(alias, key, chain)), arrayOf(PinTrust(pinHex.lowercase())), null)
        }

    /** Claudesk's certificate isn't the pinned one (Unpair, "Reset link key", or another listener): pair again. */
    class PinMismatch : CertificateException("server certificate not pinned")

    private class OneKey(
        private val alias: String,
        private val key: PrivateKey,
        private val chain: Array<X509Certificate>,
    ) : X509ExtendedKeyManager() {
        override fun chooseClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            socket: Socket?,
        ) = alias

        override fun chooseEngineClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            engine: SSLEngine?,
        ) = alias

        override fun getClientAliases(
            keyType: String?,
            issuers: Array<out Principal>?,
        ) = arrayOf(alias)

        override fun getCertificateChain(alias: String?) = if (alias == this.alias) chain else null

        override fun getPrivateKey(alias: String?) = if (alias == this.alias) key else null

        override fun getServerAliases(
            keyType: String?,
            issuers: Array<out Principal>?,
        ): Array<String>? = null

        override fun chooseServerAlias(
            keyType: String?,
            issuers: Array<out Principal>?,
            socket: Socket?,
        ): String? = null
    }

    @Suppress("CustomX509TrustManager") // the point: trust exactly one pinned certificate, nothing else
    private class PinTrust(
        private val pinHex: String,
    ) : X509TrustManager {
        override fun checkServerTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
        ) {
            val leaf = chain?.firstOrNull() ?: throw PinMismatch()
            if (sha256Hex(leaf.encoded) != pinHex) throw PinMismatch()
        }

        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
        ): Unit = throw CertificateException("client role only")

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
