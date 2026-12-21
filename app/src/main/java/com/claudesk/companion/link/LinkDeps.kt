package com.claudesk.companion.link

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.settings.CompanionSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Everything [LinkEngine] needs from Android (M5 WP5 Phase 1, the review's "a JVM test with a throwing fake"): the
 * engine itself touches no `Context`, Keystore, DataStore or network API, so `LinkHubTest` runs it on the JVM with
 * fakes. Every call is made on the engine's control thread (blocking is fine there) except [opener]'s function,
 * which runs on a leg thread. Any of them may throw: the engine catches it and logs the class only.
 */
internal interface LinkDeps {
    /** The stored pins, or null when not paired. */
    fun pins(): LinkPins?

    /** A `hello` arrived: remember its identity and Wi-Fi address ([LinkStore.onHello]). */
    fun storeHello(hello: Inbound.Hello)

    /** Whether the Wi-Fi leg may connect (`ACCESS_LOCAL_NETWORK` from API 37). */
    fun wifiGranted(): Boolean

    /** The idle stop after the UI leaves, in ms (settings, or the debug override). */
    fun idleLimitMs(): Long

    /** The link key, generated on first use; throws when Keystore refuses it (a locked key). */
    fun ensureKey(): LinkKey.Info

    /** A leg opener for [pins] (builds the TLS context once); its function blocks, so it runs on a leg thread. */
    fun opener(pins: LinkPins): (Leg, HostPort) -> LinkConnection.Opened

    /** Calls [onAvailable]/[onLost] on the default network's changes (from any thread). */
    fun watchNetwork(
        onAvailable: () -> Unit,
        onLost: () -> Unit,
    )
}

/** The real [LinkDeps]: the application context, set by [LinkHub] before the engine needs it. */
@SuppressLint("StaticFieldLeak") // only ever the APPLICATION context, which lives as long as the process
internal object AndroidLinkDeps : LinkDeps {
    @Volatile private var app: Context? = null

    fun attach(context: Context) {
        app = context.applicationContext
    }

    private fun ctx(): Context = app ?: throw IllegalStateException("link deps not attached")

    override fun pins(): LinkPins? = runBlocking { LinkStore(ctx()).pins() }

    override fun storeHello(hello: Inbound.Hello) = runBlocking { LinkStore(ctx()).onHello(hello) }

    override fun wifiGranted(): Boolean =
        Build.VERSION.SDK_INT < 37 || ctx().checkSelfPermission(LinkHub.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

    override fun idleLimitMs(): Long {
        HidHub.debugIdleStopMs?.let { return it }
        val a = app ?: return CompanionSettings.DEFAULT_IDLE_STOP_MINUTES * 60_000L
        return runBlocking { CompanionSettings(a).idleStopMinutes.first() } * 60_000L
    }

    override fun ensureKey(): LinkKey.Info = LinkKey.ensure()

    override fun opener(pins: LinkPins): (Leg, HostPort) -> LinkConnection.Opened {
        val tls = PinnedTls.context(LinkKey.ALIAS, LinkKey.privateKey(), arrayOf(LinkKey.certificate()), pins.fingerprint)
        return { leg, to -> LinkConnection.open(leg, to, tls, keyUsable = LinkKey::canSign) }
    }

    override fun watchNetwork(
        onAvailable: () -> Unit,
        onLost: () -> Unit,
    ) {
        val cm = ctx().getSystemService(ConnectivityManager::class.java) ?: return
        cm.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = onAvailable()

                override fun onLost(network: Network) = onLost()
            },
        )
    }
}
