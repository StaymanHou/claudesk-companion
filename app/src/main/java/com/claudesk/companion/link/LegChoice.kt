package com.claudesk.companion.link

/** One IPv4 network the phone is on: its own address there and the prefix length. */
data class Subnet(
    val address: String,
    val prefix: Int,
) {
    /** Whether [host] is in this network (false for a name, an IPv6 address or a malformed one). */
    fun contains(host: String): Boolean {
        val a = ipv4(address) ?: return false
        val b = ipv4(host) ?: return false
        if (prefix !in 1..32) return false
        val shift = 32 - prefix
        return (a shr shift) == (b shr shift)
    }

    private companion object {
        fun ipv4(s: String): Long? {
            val parts = s.split('.').map { it.toLongOrNull()?.takeIf { n -> n in 0..255 } ?: return null }
            return if (parts.size == 4) parts.fold(0L) { acc, n -> (acc shl 8) or n } else null
        }
    }
}

/**
 * Which ONE thing to try next (pure; `LegChoiceTest`; operator, 2026-12-24). The Mac's Wi-Fi address changes "even just
 * between home and office", so finding it must need no tap; and Tailscale is off day to day, so the link **never goes to
 * the tailnet by itself**. Claudesk keeps one live connection per phone, so there are never two attempts at once.
 *
 * A round asks the network where the Mac is, by its name ([Step.LookUp]), and tries what it answers; then the address
 * from the last QR code, for a network that blocks the question. No address is remembered from place to place. With no
 * local network at all (cellular) nothing on Wi-Fi is tried.
 * Then the round is over ([next] is null): the strip offers a retry, and the Claudesk panel a new code or **Use tailnet**
 * ([asksAtEnd]), while Wi-Fi is retried.
 *
 * - **Use tailnet** makes every round the tailnet alone, until the phone's networks change or new pins arrive.
 * - Pins with neither a name nor a Wi-Fi address use the tailnet with no question: it is their only way.
 */
class LegChoice {
    sealed interface Step {
        data class Connect(
            val leg: Leg,
            val to: HostPort,
        ) : Step

        /** Ask the network for the Mac's address, then report it with [found]. */
        data object LookUp : Step
    }

    /** What there is to choose from. */
    data class Known(
        /** The Wi-Fi address in the last QR code. */
        val qrLan: HostPort?,
        val tailnet: HostPort?,
        /** The Mac's name is known, so it can be looked up. */
        val named: Boolean,
        /** `ACCESS_LOCAL_NETWORK`: without it nothing on Wi-Fi can be tried. */
        val wifiAllowed: Boolean,
    ) {
        val hasWifi get() = named || qrLan != null
    }

    /** The operator picked "Use tailnet" on these networks. */
    var tailnetChosen = false
        private set

    private var networks: Set<Subnet>? = null
    private val tried = HashSet<HostPort>()
    private var lookedUp = false
    private var found: List<HostPort> = emptyList()

    /** Something in this round answered with another certificate than the pinned one: "pair again" if nothing better. */
    var mismatch = false
        private set

    fun next(
        known: Known,
        on: Set<Subnet>,
    ): Step? {
        if (on != networks) {
            if (networks != null) tailnetChosen = false
            networks = on
            startRound()
        }
        if (known.tailnet != null && (tailnetChosen || !known.hasWifi)) {
            return known.tailnet.takeIf { it !in tried }?.let { Step.Connect(Leg.Tailnet, it) }
        }
        if (!known.wifiAllowed || on.isEmpty()) return null
        if (known.named && !lookedUp) {
            lookedUp = true
            return Step.LookUp
        }
        // The Mac may also answer with addresses the phone can't reach (another interface): those on its networks first.
        val answers = found.sortedByDescending { f -> on.any { it.contains(f.host) } }.take(MAX_FOUND)
        return (answers + listOfNotNull(known.qrLan)).firstOrNull { it !in tried }?.let { Step.Connect(Leg.Wifi, it) }
    }

    /** The look-up's answer (empty: nobody answered). */
    fun found(addresses: List<HostPort>) {
        found = addresses
    }

    fun failed(
        c: Step.Connect,
        otherCertificate: Boolean = false,
    ) {
        tried += c.to
        if (otherCertificate) mismatch = true
    }

    /** Whether the end of a round asks (a new code, and the tailnet if there is one) rather than only trying again. */
    fun asksAtEnd(known: Known): Boolean = known.hasWifi

    /** Everything may be tried again, starting with the question to the network. Also once connected: the Mac may move. */
    fun startRound() {
        tried.clear()
        lookedUp = false
        found = emptyList()
        mismatch = false
    }

    fun useTailnet() {
        tailnetChosen = true
        startRound()
    }

    fun retryWifi() {
        tailnetChosen = false
        startRound()
    }

    companion object {
        /** A Mac on Wi-Fi and a cable answers with both; Claudesk listens on one. */
        const val MAX_FOUND = 2
    }
}
