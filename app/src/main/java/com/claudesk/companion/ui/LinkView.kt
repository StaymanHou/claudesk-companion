package com.claudesk.companion.ui

import com.claudesk.companion.link.Leg
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.RefuseReason

/** The strip's second line: the Claudesk link beside the HID line (plan D-b). */
data class LinkView(
    val text: String,
    val notice: String?,
    /**
     * The line's one button beside "Claudesk", so it stays one row like the HID line (operator, 2026-12-26):
     * [StripAction.Allow] (the Wi-Fi leg's local-network grant, plan D-c), [StripAction.PairClaudesk] (not paired),
     * [StripAction.RetryWifi] (can't be reached; the other ways are in the Claudesk panel), or none.
     */
    val action: StripAction? = null,
)

/**
 * What the strip's link line shows (pure; `LinkViewTest`). Names the leg, never an address. [identity] is the
 * Claudesk build's `hello.identity` while up (`dev` gets a " (dev build)" suffix). [wifiPermissionNeeded]: a Wi-Fi
 * address is known but `ACCESS_LOCAL_NETWORK` isn't granted, so the notice asks for it with Allow, whatever the state.
 */
fun linkView(
    state: LinkState,
    identity: String?,
    wifiPermissionNeeded: Boolean,
): LinkView {
    val text =
        when (state) {
            LinkState.NotPaired -> LINK_NOT_PAIRED
            LinkState.Off -> LINK_OFF
            LinkState.Connecting -> LINK_CONNECTING
            is LinkState.Up -> {
                val leg = if (state.leg == Leg.Wifi) "Wi-Fi" else "tailnet"
                "Link: $leg" + if (identity == DEV_IDENTITY) DEV_SUFFIX else ""
            }
            is LinkState.Refused ->
                when (state.reason) {
                    RefuseReason.Protocol -> LINK_REFUSED_PROTOCOL
                    RefuseReason.PairAgain -> LINK_REFUSED_PAIR_AGAIN
                    RefuseReason.KeyLocked -> LINK_REFUSED_KEY_LOCKED
                }
            is LinkState.AskLeg -> if (state.tailnetFailed) LINK_ASK_TAILNET_FAILED else LINK_ASK_LEG
        }
    // The operator picks: the tailnet is never used on its own (2026-12-24); Use tailnet is in the Claudesk panel.
    if (state is LinkState.AskLeg) {
        // Without the grant a retry can't work, so Allow comes in its place.
        return if (wifiPermissionNeeded && !state.tailnetFailed) {
            LinkView(text, LINK_WIFI_NEEDS_GRANT, StripAction.Allow)
        } else {
            // Wi-Fi is retried by itself too, but up to 30 s apart (operator, 2026-12-25: a tap tries now).
            LinkView(text, null, StripAction.RetryWifi)
        }
    }
    val ask = wifiPermissionNeeded && state != LinkState.NotPaired
    // Not paired (WP5): the line offers Pair, which opens the scanner (D-a).
    val action =
        when {
            state == LinkState.NotPaired -> StripAction.PairClaudesk
            ask -> StripAction.Allow
            else -> null
        }
    return LinkView(text, if (ask) LINK_WIFI_NEEDS_GRANT else null, action)
}

const val LINK_NOT_PAIRED = "Claudesk link: not paired"
const val LINK_OFF = "Claudesk link: off"
const val LINK_CONNECTING = "Claudesk link: connecting…"
const val LINK_REFUSED_PROTOCOL = "Link refused: Claudesk speaks another protocol version"
const val LINK_REFUSED_PAIR_AGAIN = "Link refused: pair again"
const val LINK_REFUSED_KEY_LOCKED = "Link refused: unlock the phone with your PIN"
const val LINK_WIFI_NEEDS_GRANT = "Direct Wi-Fi to Claudesk needs local network access"
const val LINK_ASK_LEG = "Can't reach Claudesk"
const val LINK_ASK_TAILNET_FAILED = "Tailnet didn't answer"
const val DEV_IDENTITY = "dev"
const val DEV_SUFFIX = " (dev build)"
