package com.claudesk.companion.link

import java.net.URLDecoder

/** A literal IP address and port, never a host name (no DNS on the link: the QR and `hello.lan` carry addresses). */
data class HostPort(
    /** The address without brackets (`100.64.0.1`, `fd7a::1`). */
    val host: String,
    val port: Int,
) {
    /** `host:port`, IPv6 in brackets: the QR's own form. */
    override fun toString(): String = if (':' in host) "[$host]:$port" else "$host:$port"

    companion object {
        private val IPV4 = Regex("""(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(\.(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)){3}""")
        private val IPV6 = Regex("""[0-9A-Fa-f:.]+""")

        /** `a.b.c.d:port` or `[v6]:port` → a HostPort, else null (a name, a wildcard, a bad port). */
        fun parse(s: String?): HostPort? {
            if (s.isNullOrEmpty()) return null
            val (host, portText) =
                if (s.startsWith("[")) {
                    val end = s.indexOf("]:")
                    if (end < 0) return null
                    s.substring(1, end) to s.substring(end + 2)
                } else {
                    val i = s.lastIndexOf(':')
                    if (i < 0 || s.indexOf(':') != i) return null
                    s.substring(0, i) to s.substring(i + 1)
                }
            val port = portText.toIntOrNull()?.takeIf { it in 1..65535 && portText.all(Char::isDigit) } ?: return null
            val ok =
                if (s.startsWith("[")) {
                    host.count { it == ':' } >= 2 && IPV6.matches(host) && host != "::"
                } else {
                    IPV4.matches(host) && host != "0.0.0.0"
                }
            return if (ok) HostPort(host, port) else null
        }
    }
}

/**
 * The pairing QR's payload (Claudesk §D): `claudesk-companion://pair?v=1[&ts=<host:port>][&lan=<host:port>]&fp=<sha256
 * hex>&code=<code>` (pure; `PairPayloadTest`). **`ts=` is optional** since Claudesk M21 WP5 (2026-12-21: on a trusted
 * network with Tailscale down the QR carries `lan=` alone); at least one address is required. WP4's debug seed reads it
 * without a code; WP5's `PairingFlow` requires one. Its fields are never logged.
 */
data class PairPayload(
    /** The tailnet `host:port`; null in a Wi-Fi-only code. */
    val tailnet: HostPort?,
    val lan: HostPort?,
    /** Claudesk's certificate SHA-256, lowercase hex (64 characters). */
    val fingerprint: String,
    val code: String?,
) {
    override fun toString() = "PairPayload(lan=${lan != null}, code=${code != null})" // no addresses, pin or code

    sealed interface Parsed {
        data class Ok(
            val payload: PairPayload,
        ) : Parsed

        data class Invalid(
            val reason: Reason,
        ) : Parsed
    }

    enum class Reason { NotAPairingCode, WrongVersion, BadAddress, BadFingerprint, MissingCode }

    companion object {
        private const val PREFIX = "claudesk-companion://pair?"
        private val HEX64 = Regex("[0-9a-f]{64}")

        fun parse(
            uri: String,
            requireCode: Boolean,
        ): Parsed {
            val s = uri.trim()
            if (!s.startsWith(PREFIX)) return Parsed.Invalid(Reason.NotAPairingCode)
            val q =
                try {
                    fields(s.removePrefix(PREFIX))
                } catch (_: IllegalArgumentException) {
                    // a broken %-escape: a damaged code, not a crash
                    return Parsed.Invalid(Reason.NotAPairingCode)
                }
            if (q["v"] != "1") return Parsed.Invalid(Reason.WrongVersion)
            val ts = q["ts"]?.let { HostPort.parse(it) ?: return Parsed.Invalid(Reason.BadAddress) }
            val lan = q["lan"]?.let { HostPort.parse(it) ?: return Parsed.Invalid(Reason.BadAddress) }
            if (ts == null && lan == null) return Parsed.Invalid(Reason.BadAddress)
            val fp = q["fp"]?.lowercase()?.takeIf { HEX64.matches(it) } ?: return Parsed.Invalid(Reason.BadFingerprint)
            val code = q["code"]?.takeIf { it.isNotEmpty() }
            if (requireCode && code == null) return Parsed.Invalid(Reason.MissingCode)
            return Parsed.Ok(PairPayload(ts, lan, fp, code))
        }

        /** `k=v&k=v` → a map, values %-decoded. Throws IllegalArgumentException on a broken escape. */
        private fun fields(query: String): Map<String, String> =
            query
                .split('&')
                .filter { it.isNotEmpty() }
                .associate {
                    // The charset-name overload: decode(String, Charset) needs API 33, minSdk is 31.
                    it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                }
    }
}
