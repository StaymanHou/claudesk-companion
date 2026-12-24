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
import java.net.Inet4Address

/**
 * Everything [LinkEngine] needs from Android (M5 WP5 Phase 1, the review's "a JVM test with a throwing fake"): the
 * engine itself touches no `Context`, Keystore, DataStore or network API, so `LinkHubTest` runs it on the JVM with
 * fakes. Every call is made on the engine's control thread (blocking is fine there) except [opener]'s function,
 * [lookUp] and [nameOf], which run on threads of their own. Any of them may throw: the engine catches it and logs the class only.
 */
internal interface LinkDeps {
    /** The stored pins, or null when not paired. */
    fun pins(): LinkPins?

    /** A `hello` arrived: remember its identity ([LinkStore.onHello]). */
    fun storeHello(hello: Inbound.Hello)

    /** Whether the Wi-Fi leg may connect (`ACCESS_LOCAL_NETWORK` from API 37). */
    fun wifiGranted(): Boolean

    /** The IPv4 networks the phone is on now (Wi-Fi, its own hotspot, …), for [LegChoice]. */
    fun localNetworks(): Set<Subnet>

    /** The Mac's addresses on the local network now, by its name; blocks about a second when nobody answers. */
    fun lookUp(name: String): List<String>

    /** The name of the machine at [address] on the local network, or null; blocks like [lookUp]. */
    fun nameOf(address: String): String?

    fun storeMacName(name: String)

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

    // ---- pairing (WP5 Phase 2) ----

    /** Pairing succeeded: the payload's addresses and pin replace any older ones ([LinkStore.setPins]). */
    fun storePins(payload: PairPayload)

    /** A code scanned for its addresses only ([LinkStore.setAddresses]). */
    fun storeAddresses(payload: PairPayload)

    /** Unpair: the pins are gone. */
    fun clearPins()

    /** Unpair: the link key is gone (the old pin on Claudesk's side dies with it). */
    fun deleteKey()

    /** What Claudesk shows in "Pair this phone? “…”" (D-d). */
    fun phoneLabel(): String

    /** A pairing opener for [payload] (builds the TLS context pinned to its `fp`); it blocks, so it runs off the control thread. */
    fun pairOpener(payload: PairPayload): PairOpener
}

/** One pairing attempt on one leg ([LinkConnection.openPairing] in production). */
internal fun interface PairOpener {
    fun open(
        leg: Leg,
        to: HostPort,
        onSocket: (java.net.Socket) -> Unit,
        onSent: () -> Unit,
    ): LinkConnection.PairOutcome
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

    // The interfaces, not ConnectivityManager: with a VPN up the default network is the VPN, and the phone's own hotspot
    // is no Network at all.
    override fun localNetworks(): Set<Subnet> =
        Mdns
            .localInterfaces()
            .flatMap { it.interfaceAddresses }
            .mapNotNull { a -> (a.address as? Inet4Address)?.hostAddress?.let { Subnet(it, a.networkPrefixLength.toInt()) } }
            .toSet()

    override fun lookUp(name: String): List<String> = Mdns.addressesOf(name)

    override fun nameOf(address: String): String? = Mdns.nameOf(address)

    override fun storeMacName(name: String) = runBlocking { LinkStore(ctx()).setMacName(name) }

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

    override fun storePins(payload: PairPayload) = runBlocking { LinkStore(ctx()).setPins(payload) }

    override fun storeAddresses(payload: PairPayload) = runBlocking { LinkStore(ctx()).setAddresses(payload) }

    override fun clearPins() = runBlocking { LinkStore(ctx()).clear() }

    override fun deleteKey() = LinkKey.delete()

    override fun phoneLabel(): String = PairingFlow.phoneLabel(Build.MODEL)

    override fun pairOpener(payload: PairPayload): PairOpener {
        val code = payload.code ?: throw IllegalArgumentException("pairing needs a code")
        val tls = PinnedTls.context(LinkKey.ALIAS, LinkKey.privateKey(), arrayOf(LinkKey.certificate()), payload.fingerprint)
        val label = phoneLabel()
        return PairOpener { leg, to, onSocket, onSent ->
            LinkConnection.openPairing(leg, to, tls, code, label, keyUsable = LinkKey::canSign, onSocket = onSocket, onSent = onSent)
        }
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
