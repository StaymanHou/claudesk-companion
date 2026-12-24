package com.claudesk.companion.hid

/**
 * Which Bluetooth host the HID link serves (pure; `HostPolicyTest`). Reports go only to the remembered
 * Mac (`pairedMac`); spec AC8 and prior `never-trade-mac-security-for-convenience`.
 *
 * - **Pairing window** (Pair a Mac, AC10): the first *other* Computer-class host that connects becomes the
 *   remembered Mac, replacing any earlier one. The Mac already remembered may reconnect meanwhile: it is accepted
 *   and the window stays open for the new one.
 * - **Automatic adoption** (spec Assumed #4, approved at Phase 1): with nothing remembered and
 *   [autoAdopt] on, the first Computer-class host is adopted, both the host the stack reports as
 *   "plugged" at registration (the Mac bonded in M1, which doesn't connect by itself) and one that
 *   connects. **Forget this Mac turns [autoAdopt] off** (Phase 3): otherwise the next start would
 *   re-adopt the still-bonded Mac and quietly undo the Forget. After that, only a pairing window adopts.
 * - Otherwise only the remembered address is accepted (case-insensitive); any other host is disconnected.
 */
object HostPolicy {
    enum class Decision { Adopt, Accept, Reject, Ignore }

    /** A host connected (or is reported as plugged, when [connected] is false). */
    fun decide(
        pairedMac: String?,
        address: String,
        isComputer: Boolean,
        connected: Boolean = true,
        pairing: Boolean = false,
        autoAdopt: Boolean = true,
    ): Decision =
        when {
            pairedMac != null && address.equals(pairedMac, ignoreCase = true) -> Decision.Accept
            pairing && connected && isComputer -> Decision.Adopt
            pairedMac == null && autoAdopt && isComputer -> Decision.Adopt
            connected -> Decision.Reject
            else -> Decision.Ignore // a plugged-but-unconnected host we don't serve: nothing to disconnect
        }
}
