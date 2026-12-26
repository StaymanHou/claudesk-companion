package com.claudesk.companion.link

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * The one Claudesk link (arch → Phone side; like `HidHub`, a process-wide handle): a thin front for one [LinkEngine]
 * built on the Android [AndroidLinkDeps]. The UI and the debug extras call this; `LinkHubTest` drives a [LinkEngine]
 * of its own with fakes.
 */
object LinkHub {
    internal val engine: LinkEngine = LinkEngine(AndroidLinkDeps)

    val state: StateFlow<LinkState> get() = engine.state

    /** The live connection's workspaces and focus (WP6's tiles); empty while the link is down. */
    val view: StateFlow<ClaudeskView> get() = engine.view

    /** The connected Claudesk's `hello.identity` (`dev` is shown on the strip). */
    val identity: StateFlow<String?> get() = engine.identity

    /** A Wi-Fi address is known but `ACCESS_LOCAL_NETWORK` isn't granted, so that leg is skipped (plan D-c). */
    val wifiPermissionNeeded: StateFlow<Boolean> get() = engine.wifiPermissionNeeded

    /** [LinkEngine.onState]: one listener, Companion's keys. */
    fun onState(listener: (LinkState) -> Unit) {
        engine.onState = listener
    }

    /** [LinkEngine.onRemoteSession]: one listener, the RC key. */
    fun onRemoteSession(listener: (Inbound.RemoteSession) -> Unit) {
        engine.onRemoteSession = listener
    }

    /** The connected Claudesk's `claudesk_version` (the debug request guard sends only to the stand-in). */
    val claudeskVersion: String? get() = engine.claudeskVersion

    /** The UI came to the front (MainActivity onStart). */
    fun uiStarted(context: Context) {
        AndroidLinkDeps.attach(context)
        engine.uiStarted()
    }

    /** The UI left (MainActivity onStop). */
    fun uiStopped() = engine.uiStopped()

    /** New pins (the debug seed; WP5's pairing) or a debug reconnect: drop everything, connect with what's stored. */
    fun restart(context: Context) {
        AndroidLinkDeps.attach(context)
        engine.restart()
    }

    /** Local network access was just granted (the strip's or the panel's Allow). */
    fun localNetworkGranted(context: Context) {
        AndroidLinkDeps.attach(context)
        engine.localNetworkGranted()
    }

    /** Stop the link (the debug `linkOff`); see [LinkEngine.stop]. */
    fun stop(
        reason: String,
        hold: Boolean = false,
    ) = engine.stop(reason, hold)

    fun request(
        request: Request,
        onReqId: (String) -> Unit = {},
        onResult: (RequestResult) -> Unit = {},
    ) = engine.request(request, onReqId, onResult)

    /** Debug only: one raw line on the live connection (a malformed request the encoder can't make). */
    fun sendRawForDebug(line: String) = engine.sendRawForDebug(line)

    /** Where pairing is (WP5): the Claudesk panel shows it. */
    val pairing: StateFlow<PairingState> get() = engine.pairing

    /**
     * Pair with the Claudesk in a scanned QR [uri] (the scanner, or the debug `pairPayload` extra). Only its length is
     * logged. A payload that isn't a Claudesk pairing code ends as [PairFailure.Invalid] with nothing sent.
     */
    fun pairUri(
        context: Context,
        uri: String,
    ) {
        AndroidLinkDeps.attach(context)
        engine.pairUri(uri)
    }

    /** The strip's Retry Wi-Fi, when the link asks after a failed Wi-Fi leg (WP6 Phase 4). */
    fun retryWifi() = engine.retryWifi()

    /** The Claudesk panel's Use tailnet: the tailnet leg until the phone's networks change (WP6 Phase 4). */
    fun useTailnet() = engine.useTailnet()

    /** The operator cancelled pairing on the phone: close the connection, nothing changes. */
    fun cancelPairing() = engine.cancelPairing()

    /** The Claudesk panel closed: a finished pairing's end ("Paired.", a failure) stops showing. */
    fun clearPairingEnd() = engine.clearPairingEnd()

    /** Whether pins are stored (the panel's "Paired with Claudesk"), independent of the link's state. */
    val paired: StateFlow<Boolean> get() = engine.paired

    /** Unpair (D-g): tell Claudesk if the link is up, then delete the pins and the link key. */
    fun unpair(context: Context) {
        AndroidLinkDeps.attach(context)
        engine.unpair()
    }

    /** A request's end (the WP6+ keys read it; the debug extra logs it). */
    sealed interface RequestResult {
        data object Ok : RequestResult

        data class Error(
            val error: LinkError,
        ) : RequestResult

        /** Refused before sending: a limit, or `keys` held after a `timeout`. */
        data class RefusedLocally(
            val reason: String,
        ) : RequestResult

        data object TimedOut : RequestResult

        data object Dropped : RequestResult

        data object LinkOff : RequestResult
    }

    /** The permission's name (the `Manifest.permission` field is API 37+; minSdk is 31). */
    const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
}
