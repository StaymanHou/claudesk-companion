package com.claudesk.companion.ui

import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.hid.TextRunProgress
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

    /** Stop the text run typing now (M4 WP4). */
    Stop("Stop"),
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
    run: TextRunProgress? = null,
): StripView =
    when {
        // A prompt typing wins over everything: its Stop must be on screen for the whole run (M4 WP4).
        run != null -> StripView(HidHub.typingProgress(run), notice?.takeIf { it != HidHub.TYPING_PROMPT }, StripAction.Stop)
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
