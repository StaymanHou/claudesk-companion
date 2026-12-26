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
     * Claudesk can't be reached: the strip offers Retry Wi-Fi, and the Claudesk panel Scan code, and Use tailnet when
     * there is a tailnet address ([canUseTailnet]; [LegChoice]). The leg in use keeps being retried quietly meanwhile, never the other one. [tailnetFailed]: the
     * operator chose the tailnet and it doesn't answer (most likely Tailscale is off); then Retry Wi-Fi is the way back.
     */
    data class AskLeg(
        val tailnetFailed: Boolean = false,
        val canUseTailnet: Boolean = true,
    ) : LinkState
}
