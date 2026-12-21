package com.claudesk.companion.link

/**
 * Which ONE leg to try (pure; `LegChoiceTest`; operator decision 2026-12-21, WP6 Phase 4, replaces arch D-e's race).
 * Claudesk keeps one live connection per phone and a new authenticated connection replaces the older one, so racing
 * both legs left the phone with none. Now:
 * - **Wi-Fi first** when a Wi-Fi address is known and `ACCESS_LOCAL_NETWORK` is granted;
 * - when that Wi-Fi attempt fails on the network and a tailnet address exists, **ask** (the strip's Retry Wi-Fi /
 *   Use tailnet): no silent fallback;
 * - **Use tailnet** holds until the network changes (or new pins), then Wi-Fi comes first again;
 * - no Wi-Fi address, or no grant → the tailnet leg, no question; no tailnet address → Wi-Fi, retried with backoff.
 */
class LegChoice {
    /** The operator picked "Use tailnet" on this network. */
    var tailnetChosen = false
        private set

    /** The leg to try, or null when there is none (e.g. Wi-Fi-only pins without the grant). */
    fun legFor(
        wifiUsable: Boolean,
        hasTailnet: Boolean,
    ): Leg? =
        when {
            wifiUsable && !tailnetChosen -> Leg.Wifi
            hasTailnet -> Leg.Tailnet
            wifiUsable -> Leg.Wifi
            else -> null
        }

    /** After [leg] failed on the network: ask the operator (true) instead of retrying the same leg with backoff. */
    fun askAfterFailure(
        leg: Leg,
        hasTailnet: Boolean,
    ): Boolean = leg == Leg.Wifi && hasTailnet && !tailnetChosen

    fun useTailnet() {
        tailnetChosen = true
    }

    fun retryWifi() {
        tailnetChosen = false
    }

    /** A new network (or new pins): Wi-Fi first again. */
    fun reset() {
        tailnetChosen = false
    }
}
