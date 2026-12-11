package com.claudesk.companion.hid

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** The connection strip's words (verified on the Pixel at Phase 1: "Bluetooth is off" → "Registered — …" → "Connected …"). */
class HidStateTest {
    @Test
    fun `each state has the strip text seen on the device`() {
        assertEquals("Not registered", HidState.Unregistered.label())
        assertEquals("Registered — Mac not connected", HidState.Registered.label())
        assertEquals("Connecting to the Mac…", HidState.Connecting.label())
        assertEquals("Connected to the Mac", HidState.Connected.label())
    }

    @Test
    fun `every error reason has its own wording`() {
        val labels = HidState.Reason.entries.map { HidState.Error(it).label() }
        assertEquals(labels.size, labels.toSet().size)
        assertEquals("Bluetooth is off", HidState.Error(HidState.Reason.BluetoothOff).label())
        assertEquals("Bluetooth permission needed", HidState.Error(HidState.Reason.PermissionMissing).label())
    }
}
