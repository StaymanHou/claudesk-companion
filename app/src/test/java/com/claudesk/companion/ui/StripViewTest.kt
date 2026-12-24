package com.claudesk.companion.ui

import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidNotice
import com.claudesk.companion.hid.HidState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class StripViewTest {
    private val failed = HidNotice(HidHub.CONNECT_FAILED, offersReconnect = true)

    @Test
    fun `disconnect shows Off with Connect, whatever the state`() {
        assertEquals(
            StripView(OFF_TEXT, null, StripAction.Connect),
            stripView(HidState.Unregistered, failed, userStopped = true),
        )
    }

    @Test
    fun `permission missing offers Allow`() {
        assertEquals(StripAction.Allow, stripView(HidState.Error(HidState.Reason.PermissionMissing), null, false).action)
    }

    @Test
    fun `bluetooth off offers Turn on`() {
        val v = stripView(HidState.Error(HidState.Reason.BluetoothOff), null, false)
        assertEquals("Bluetooth is off", v.text)
        assertEquals(StripAction.TurnOn, v.action)
    }

    @Test
    fun `a failed connect shows the notice with Reconnect`() {
        assertEquals(
            StripView("Registered — Mac not connected", HidHub.CONNECT_FAILED, StripAction.Reconnect),
            stripView(HidState.Registered, failed, false),
        )
    }

    @Test
    fun `once connected the stale connect notice gets no Reconnect`() {
        assertEquals(null, stripView(HidState.Connected, failed, false).action)
    }

    @Test
    fun `connected and registered states have no button`() {
        assertEquals(StripView("Connected to the Mac", null, null), stripView(HidState.Connected, null, false))
        assertEquals(null, stripView(HidState.Registered, HidNotice(HidHub.NO_PAIRED_MAC), false).action)
    }

    @Test
    fun `not registered, as after an idle stop, offers Connect`() {
        assertEquals(StripView("Not registered", null, StripAction.Connect), stripView(HidState.Unregistered, null, false))
    }

    @Test
    fun `with no Mac remembered (after Forget) the strip offers Pair a Mac`() {
        assertEquals(StripView(NO_MAC_TEXT, null, StripAction.Pair), stripView(HidState.Registered, null, false, paired = false))
    }

    @Test
    fun `Off and the error states win over No Mac paired`() {
        assertEquals(StripAction.Connect, stripView(HidState.Unregistered, null, true, paired = false).action)
        assertEquals(StripAction.TurnOn, stripView(HidState.Error(HidState.Reason.BluetoothOff), null, false, paired = false).action)
    }

    @Test
    fun `with the link on, the strip shows the refusal while the password types`() {
        assertEquals(HidHub.TYPING_PASSWORD, stripView(HidState.Connected, HidNotice(HidHub.TYPING_PASSWORD), false).notice)
    }

    @Test
    fun `Off shows no notice`() {
        assertEquals(
            StripView(OFF_TEXT, null, StripAction.Connect),
            stripView(HidState.Unregistered, HidNotice(HidHub.NOT_READY), userStopped = true),
        )
    }
}
