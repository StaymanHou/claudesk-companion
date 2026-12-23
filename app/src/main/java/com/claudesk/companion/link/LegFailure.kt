package com.claudesk.companion.link

/**
 * Why a connect attempt failed, and what the link does about it (pure; `LegFailureTest`). An attempt is always ONE leg
 * ([LegChoice]): Claudesk keeps one live connection per phone, so two legs that both authenticate would leave the phone
 * with none (operator decision 2026-12-21).
 */
enum class LegFailure {
    /** Couldn't connect or handshake in time, or the connection broke before `hello`. */
    Network,

    /** The Wi-Fi leg timed out while `ACCESS_LOCAL_NETWORK` isn't granted: "permission needed", not "Claudesk down". */
    LocalNetworkPermission,

    /** Claudesk's certificate isn't the pinned one, or Claudesk refused this phone's certificate. */
    PinMismatch,

    /** `hello.protocol` isn't this phone's. */
    Protocol,

    /**
     * Keystore refused the link key (it is unlocked-device-required, and keystore2 answered LOCKED): the phone has
     * to be unlocked again (WP4 Phase 3 finding, 2026-12-19). Not a network failure: no backoff retry.
     */
    KeyLocked,
    ;

    /** The refusal this failure means (no retry until something changes), or null: retry with [Backoff]. */
    val refusal: RefuseReason?
        get() =
            when (this) {
                Protocol -> RefuseReason.Protocol
                PinMismatch -> RefuseReason.PairAgain
                KeyLocked -> RefuseReason.KeyLocked
                Network, LocalNetworkPermission -> null
            }
}
