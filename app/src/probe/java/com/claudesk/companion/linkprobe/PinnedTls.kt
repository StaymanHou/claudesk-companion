package com.claudesk.companion.linkprobe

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
 * M5 WP1: a TLS 1.3 client context that presents one Keystore key and trusts exactly one server certificate,
 * by the SHA-256 of its DER encoding (the pin the QR will carry from WP5). No CA, no hostname check: the pin
 * is the server's identity. The platform's default provider (Conscrypt) does the handshake.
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
            val leaf = chain?.firstOrNull() ?: throw CertificateException("no server certificate")
            if (sha256Hex(leaf.encoded) != pinHex) throw CertificateException("server certificate not pinned")
        }

        override fun checkClientTrusted(
            chain: Array<out X509Certificate>?,
            authType: String?,
        ): Unit = throw CertificateException("client role only")

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
