package com.claudesk.companion.link

/** The two ways to Claudesk (arch D2): the tailnet address always, the Wi-Fi address on networks Claudesk trusts. */
enum class Leg(
    /** The name logs and the strip use; never an address. */
    val wire: String,
) {
    Tailnet("tailnet"),
    Wifi("wifi"),
}

/** Why the link refuses to run until something changes (the network, the app's return, new pins). */
enum class RefuseReason(
    val wire: String,
) {
    /** Claudesk speaks another protocol version. */
    Protocol("protocol"),

    /** The pinned Claudesk key no longer matches, or Claudesk no longer accepts this phone's: pair again. */
    PairAgain("pair_again"),

    /**
     * Keystore won't use the link key until the phone is unlocked again (it is unlocked-device-required; WP4 Phase 3
     * saw keystore2 answer LOCKED while Android counted the phone as unlocked). The next unlock (the UI's return) retries.
     */
    KeyLocked("key_locked"),
}

/** What the Claudesk link is doing (arch: `state: StateFlow<LinkState>`). */
sealed interface LinkState {
    /** No pins stored: the link never connects (plan D-b). */
    data object NotPaired : LinkState

    data object Off : LinkState

    data object Connecting : LinkState

    data class Up(
        val leg: Leg,
    ) : LinkState

    data class Refused(
        val reason: RefuseReason,
    ) : LinkState

    /**
     * The Wi-Fi leg failed and a tailnet leg exists: the phone waits for the operator to pick Retry Wi-Fi or Use tailnet
     * (WP6 Phase 4, [LegChoice]). Nothing is opened or retried meanwhile; a network change starts over, Wi-Fi first.
     */
    data object AskLeg : LinkState
}
