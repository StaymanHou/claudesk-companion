package com.claudesk.companion.ui

import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.hid.TextRunProgress
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class StripViewTest {
    @Test
    fun `disconnect shows Off with Connect, whatever the state`() {
        assertEquals(
            StripView(OFF_TEXT, null, StripAction.Connect),
            stripView(HidState.Unregistered, HidHub.CONNECT_FAILED, userStopped = true),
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
            stripView(HidState.Registered, HidHub.CONNECT_FAILED, false),
        )
    }

    @Test
    fun `once connected the stale connect notice gets no Reconnect`() {
        assertEquals(null, stripView(HidState.Connected, HidHub.CONNECT_FAILED, false).action)
    }

    @Test
    fun `connected and registered states have no button`() {
        assertEquals(StripView("Connected to the Mac", null, null), stripView(HidState.Connected, null, false))
        assertEquals(null, stripView(HidState.Registered, HidHub.NO_PAIRED_MAC, false).action)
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
    fun `a text run typing shows its count with Stop, over every other state`() {
        val run = TextRunProgress(340, 1500)
        assertEquals(
            StripView("Typing the prompt — 340/1500", null, StripAction.Stop),
            stripView(HidState.Connected, HidHub.TYPING_PROMPT, false, run = run),
            "the 'typing' notice would only repeat the line",
        )
        assertEquals(StripAction.Stop, stripView(HidState.Unregistered, null, userStopped = true, run = run).action)
        assertEquals("Not sent: 🙂", stripView(HidState.Connected, "Not sent: 🙂", false, run = run).notice)
        assertEquals("Stop", StripAction.Stop.label)
    }

    @Test
    fun `Off keeps a text run's stop or drop notice, and only that`() {
        val stopped = HidHub.stoppedNotice(1129, 1500)
        assertEquals(StripView(OFF_TEXT, stopped, StripAction.Connect), stripView(HidState.Unregistered, stopped, userStopped = true))
        val dropped = HidHub.droppedNotice(3, 9)
        assertEquals(dropped, stripView(HidState.Unregistered, dropped, userStopped = true).notice)
        assertEquals(null, stripView(HidState.Unregistered, HidHub.NOT_READY, userStopped = true).notice)
    }
}
