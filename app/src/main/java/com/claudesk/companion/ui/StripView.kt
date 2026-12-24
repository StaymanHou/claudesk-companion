package com.claudesk.companion.ui

import com.claudesk.companion.hid.HidNotice
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.hid.label

/** The strip's contextual button. */
enum class StripAction(
    val label: String,
) {
    Allow("Allow"),
    TurnOn("Turn on"),
    Reconnect("Reconnect"),
    Connect("Connect"),
    Pair("Pair a Mac"),

    /** The Claudesk link's line while not paired (WP5): opens the scanner. */
    PairClaudesk("Pair"),

    /** The Mac isn't found on Wi-Fi: scan its code for the address (or to pair again). Wi-Fi is retried meanwhile. */
    ScanCode("Scan code"),

    /** The chosen tailnet doesn't answer: back to Wi-Fi. */
    RetryWifi("Retry Wi-Fi"),

    /** … or switch to the tailnet until the network changes. */
    UseTailnet("Use tailnet"),
}

data class StripView(
    val text: String,
    val notice: String?,
    val action: StripAction?,
)

/** What the strip shows (pure; `StripViewTest`). Disconnect wins over everything: it holds until Connect. */
fun stripView(
    state: HidState,
    notice: HidNotice?,
    userStopped: Boolean,
    paired: Boolean = true,
): StripView =
    when {
        // Off drops stale notices.
        userStopped -> StripView(OFF_TEXT, null, StripAction.Connect)
        !paired && (state == HidState.Registered || state == HidState.Connecting) -> StripView(NO_MAC_TEXT, notice?.text, StripAction.Pair)
        state == HidState.Error(HidState.Reason.PermissionMissing) -> StripView(state.label(), notice?.text, StripAction.Allow)
        state == HidState.Error(HidState.Reason.BluetoothOff) -> StripView(state.label(), notice?.text, StripAction.TurnOn)
        notice?.offersReconnect == true && state != HidState.Connected -> StripView(state.label(), notice.text, StripAction.Reconnect)
        state == HidState.Unregistered -> StripView(state.label(), notice?.text, StripAction.Connect)
        else -> StripView(state.label(), notice?.text, null)
    }

const val OFF_TEXT = "Off — keyboard link stopped"
const val NO_MAC_TEXT = "No Mac paired"
