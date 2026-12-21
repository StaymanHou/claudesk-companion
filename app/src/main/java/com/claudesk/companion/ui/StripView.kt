package com.claudesk.companion.ui

import com.claudesk.companion.hid.HidHub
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

    /** The Claudesk link asks after a failed Wi-Fi leg (WP6 Phase 4): try Wi-Fi again. */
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
    notice: String?,
    userStopped: Boolean,
    paired: Boolean = true,
): StripView =
    when {
        // Off drops stale notices, but keeps a text run's stop/drop notice: a Disconnect mid-prompt cuts the run,
        // and the operator must see that the rest wasn't sent (M4 WP4).
        userStopped -> StripView(OFF_TEXT, notice?.takeIf(HidHub::isRunEndNotice), StripAction.Connect)
        !paired && (state == HidState.Registered || state == HidState.Connecting) -> StripView(NO_MAC_TEXT, notice, StripAction.Pair)
        state == HidState.Error(HidState.Reason.PermissionMissing) -> StripView(state.label(), notice, StripAction.Allow)
        state == HidState.Error(HidState.Reason.BluetoothOff) -> StripView(state.label(), notice, StripAction.TurnOn)
        notice == HidHub.CONNECT_FAILED && state != HidState.Connected -> StripView(state.label(), notice, StripAction.Reconnect)
        state == HidState.Unregistered -> StripView(state.label(), notice, StripAction.Connect)
        else -> StripView(state.label(), notice, null)
    }

const val OFF_TEXT = "Off — keyboard link stopped"
const val NO_MAC_TEXT = "No Mac paired"
