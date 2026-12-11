package com.claudesk.companion.hid

/**
 * What the HID link is doing (arch: `state: StateFlow<HidState>`). `Connected` always means connected
 * to the remembered Mac: `HidService` disconnects any other host, so the state carries no device.
 */
sealed interface HidState {
    data object Unregistered : HidState

    data object Registered : HidState

    data object Connecting : HidState

    data object Connected : HidState

    data class Error(
        val reason: Reason,
    ) : HidState

    enum class Reason { BluetoothOff, PermissionMissing, NoHidRole, RegisterFailed }
}

/** The connection strip's words for a state. */
fun HidState.label(): String =
    when (this) {
        HidState.Unregistered -> "Not registered"
        HidState.Registered -> "Registered — Mac not connected"
        HidState.Connecting -> "Connecting to the Mac…"
        HidState.Connected -> "Connected to the Mac"
        is HidState.Error ->
            when (reason) {
                HidState.Reason.BluetoothOff -> "Bluetooth is off"
                HidState.Reason.PermissionMissing -> "Bluetooth permission needed"
                HidState.Reason.NoHidRole -> "This phone can't act as a Bluetooth keyboard"
                HidState.Reason.RegisterFailed -> "Couldn't register as a keyboard"
            }
    }
