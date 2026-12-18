package com.claudesk.companion.linkprobe

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.RequiresApi
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket

/**
 * M5 WP1 (probe build only): the link probe's commands, run one at a time on a background thread.
 *
 *  - `key ks=strongbox|tee`: (re)generate the client key; logs the level it got, generation and signing ms.
 *  - `export ks=`: write the key's public certificate (PEM) to `files/link-probe-<ks>.pem` for the Mac-side listener.
 *  - `connect ks= host= port= pin= leg= n= timeoutMs=`: n TLS 1.3 connects with the pinned server certificate, each
 *    sending one JSON line and reading one back (in TLS 1.3 the server checks the client certificate after the
 *    client's handshake returns, so only the echo proves the server accepted it).
 *
 *  - `discover type= timeoutMs= [connect=true ks= pin= n=]` (M5 WP1 Phase 4): Bonjour discovery with `NsdManager`,
 *    resolving the first service found (`registerServiceInfoCallback`, API 34), then optionally `connect` to it
 *    with `leg=bonjour`. Logs counts, timings and whether an IPv4 address came back, never the address or name.
 *
 * Host, port and pin arrive as intent extras and are never logged (M5 rule); `leg` is a label from the driver.
 */
class LinkProbe(
    private val context: Context,
) {
    private val worker = Executors.newSingleThreadExecutor()

    /**
     * NsdManager's callbacks. Never shut down: NSD still delivers `onServiceInfoCallbackUnregistered` after we
     * unregister, and a terminated executor rejects it, crashing the process (seen in the first Phase 4 run).
     */
    private val nsdCallbacks = Executors.newSingleThreadExecutor()

    fun submit(block: () -> Unit) {
        worker.execute {
            try {
                block()
            } catch (e: Exception) {
                LinkProbeLog.result("error", "err" to e.javaClass.simpleName, "errno" to errno(e))
            }
        }
    }

    fun key(
        run: String,
        store: ProbeKeys.Store,
    ) {
        val genMs =
            try {
                ProbeKeys.generate(store)
            } catch (e: Exception) {
                LinkProbeLog.result("key", "run" to run, "ks" to store.wire, "ok" to false, "err" to e.javaClass.simpleName)
                return
            }
        LinkProbeLog.result(
            "key",
            "run" to run,
            "ks" to store.wire,
            "ok" to true,
            "level" to ProbeKeys.level(store),
            "gen_ms" to genMs,
            "sign_ms" to ProbeKeys.signMs(store, SIGN_SAMPLES),
        )
    }

    fun export(
        run: String,
        store: ProbeKeys.Store,
    ) {
        if (!ProbeKeys.exists(store)) ProbeKeys.generate(store)
        val der = ProbeKeys.certificate(store).encoded
        val pem =
            "-----BEGIN CERTIFICATE-----\n" +
                Base64.getMimeEncoder(PEM_LINE, "\n".toByteArray()).encodeToString(der) +
                "\n-----END CERTIFICATE-----\n"
        File(context.filesDir, "link-probe-${store.wire}.pem").writeText(pem)
        LinkProbeLog.result("export", "run" to run, "ks" to store.wire, "ok" to true, "level" to ProbeKeys.level(store))
    }

    fun connect(
        run: String,
        store: ProbeKeys.Store,
        host: String,
        port: Int,
        pin: String,
        leg: String,
        n: Int,
        timeoutMs: Int,
    ) {
        if (!ProbeKeys.exists(store)) ProbeKeys.generate(store)
        val alias = ProbeKeys.alias(store)
        val ssl = PinnedTls.context(alias, ProbeKeys.privateKey(store), arrayOf(ProbeKeys.certificate(store)), pin)
        val common =
            arrayOf(
                "run" to run,
                "leg" to leg,
                "perm" to localNetworkPermission(),
                "net" to transports(),
                "ks" to ProbeKeys.level(store),
            )
        LinkProbeLog.result("connect", *common, "start" to n)
        var okCount = 0
        for (i in 1..n) {
            val r = attempt(ssl.socketFactory, host, port, timeoutMs, i)
            if (r.ok) okCount++
            LinkProbeLog.result(
                "connect",
                *common,
                "i" to i,
                "ok" to r.ok,
                "phase" to r.phase,
                "tcp_ms" to r.tcpMs,
                "tls_ms" to r.tlsMs,
                "rtt_ms" to r.rttMs,
                "err" to r.err,
                "errno" to r.errno,
            )
        }
        LinkProbeLog.result("connect", *common, "done" to n, "ok_count" to okCount)
    }

    /** Bonjour discovery + resolve; returns (host, port) of the first service found, or null. Blocks the worker. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun discover(
        run: String,
        type: String,
        timeoutMs: Int,
    ): Pair<String, Int>? {
        val nsd = context.getSystemService(NsdManager::class.java)
        val resolved = CountDownLatch(1)
        val t0 = System.nanoTime()
        var found = 0
        var foundMs: Long? = null
        var resolveMs: Long? = null
        var err: String? = null
        var result: Pair<String, Int>? = null
        var v4 = false
        var infoCallback: NsdManager.ServiceInfoCallback? = null
        LinkProbeLog.result("discover", "run" to run, "perm" to localNetworkPermission(), "net" to transports(), "start" to 1)
        val discovery =
            object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit

                override fun onServiceFound(info: NsdServiceInfo) {
                    found++
                    if (infoCallback != null) return
                    foundMs = ms(t0)
                    val cb =
                        object : NsdManager.ServiceInfoCallback {
                            override fun onServiceUpdated(si: NsdServiceInfo) {
                                val addrs = si.hostAddresses
                                val pick = addrs.firstOrNull { it is Inet4Address } ?: addrs.firstOrNull()
                                if (pick != null && result == null) {
                                    v4 = pick is Inet4Address
                                    resolveMs = ms(t0)
                                    result = (pick.hostAddress ?: return) to si.port
                                    resolved.countDown()
                                }
                            }

                            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                                err = "resolve-$errorCode"
                                resolved.countDown()
                            }

                            override fun onServiceLost() = Unit

                            override fun onServiceInfoCallbackUnregistered() = Unit
                        }
                    infoCallback = cb
                    nsd.registerServiceInfoCallback(info, nsdCallbacks, cb)
                }

                override fun onServiceLost(info: NsdServiceInfo) = Unit

                override fun onDiscoveryStopped(serviceType: String) = Unit

                override fun onStartDiscoveryFailed(
                    serviceType: String,
                    errorCode: Int,
                ) {
                    err = "start-$errorCode"
                    resolved.countDown()
                }

                override fun onStopDiscoveryFailed(
                    serviceType: String,
                    errorCode: Int,
                ) = Unit
            }
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, discovery)
            if (!resolved.await(timeoutMs.toLong(), TimeUnit.MILLISECONDS) && err == null) {
                err = if (found == 0) "timeout-none-found" else "timeout-resolve"
            }
        } catch (e: Exception) {
            err = e.javaClass.simpleName
        } finally {
            runCatching { infoCallback?.let { nsd.unregisterServiceInfoCallback(it) } }
            runCatching { nsd.stopServiceDiscovery(discovery) }
        }
        LinkProbeLog.result(
            "discover",
            "run" to run,
            "perm" to localNetworkPermission(),
            "net" to transports(),
            "ok" to (result != null),
            "found" to found,
            "found_ms" to foundMs,
            "resolve_ms" to resolveMs,
            "ipv4" to v4,
            "err" to err,
        )
        return result
    }

    private data class Attempt(
        val ok: Boolean,
        val phase: String,
        val tcpMs: Long? = null,
        val tlsMs: Long? = null,
        val rttMs: Long? = null,
        val err: String? = null,
        val errno: String? = null,
    )

    private fun attempt(
        factory: javax.net.ssl.SSLSocketFactory,
        host: String,
        port: Int,
        timeoutMs: Int,
        i: Int,
    ): Attempt {
        val raw = Socket()
        var phase = "tcp"
        var tcpMs: Long? = null
        var tlsMs: Long? = null
        try {
            val t0 = System.nanoTime()
            raw.connect(InetSocketAddress(host, port), timeoutMs)
            tcpMs = ms(t0)
            raw.soTimeout = timeoutMs
            phase = "tls"
            val t1 = System.nanoTime()
            (factory.createSocket(raw, host, port, true) as SSLSocket).use { s ->
                s.enabledProtocols = arrayOf("TLSv1.3")
                s.startHandshake()
                tlsMs = ms(t1)
                phase = "echo"
                val t2 = System.nanoTime()
                s.outputStream.write("{\"probe\":\"hello\",\"i\":$i}\n".toByteArray())
                s.outputStream.flush()
                val line = BufferedReader(InputStreamReader(s.inputStream)).readLine()
                val rtt = ms(t2)
                return if (line != null && line.contains("\"ok\":true")) {
                    Attempt(true, "done", tcpMs, tlsMs, rtt)
                } else {
                    Attempt(false, phase, tcpMs, tlsMs, rtt, if (line == null) "EOF" else "BadReply")
                }
            }
        } catch (e: SocketTimeoutException) {
            return Attempt(false, phase, tcpMs, tlsMs, err = "timeout")
        } catch (e: Exception) {
            return Attempt(false, phase, tcpMs, tlsMs, err = e.javaClass.simpleName, errno = errno(e))
        } finally {
            runCatching { raw.close() }
        }
    }

    private fun ms(t0: Long) = (System.nanoTime() - t0) / 1_000_000

    fun localNetworkPermission(): String =
        if (context.checkSelfPermission(ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) "granted" else "denied"

    /** The default network's transports, e.g. `wifi` or `wifi+vpn` (labels only). */
    private fun transports(): String {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "none"
        val names =
            listOf(
                NetworkCapabilities.TRANSPORT_WIFI to "wifi",
                NetworkCapabilities.TRANSPORT_CELLULAR to "cell",
                NetworkCapabilities.TRANSPORT_VPN to "vpn",
                NetworkCapabilities.TRANSPORT_ETHERNET to "eth",
            ).filter { caps.hasTransport(it.first) }.map { it.second }
        return names.joinToString("+").ifEmpty { "other" }
    }

    companion object {
        const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
        private const val SIGN_SAMPLES = 9
        private const val PEM_LINE = 64

        /** The errno name anywhere in the cause chain (e.g. EPERM, ECONNREFUSED), never the message. */
        fun errno(e: Throwable): String? {
            var c: Throwable? = e
            while (c != null) {
                if (c is ErrnoException) return OsConstants.errnoName(c.errno)
                c = c.cause
            }
            return null
        }
    }
}
