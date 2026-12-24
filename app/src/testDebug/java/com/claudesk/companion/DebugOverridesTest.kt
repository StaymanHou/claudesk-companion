package com.claudesk.companion

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DebugOverridesTest {
    @Test
    fun `only a start with neither an action nor extras leaves the HID service off`() {
        assertTrue(DebugOverrides.isBareStart(null, noExtras = true), "Android's relaunch after an install")
        assertFalse(DebugOverrides.isBareStart("android.intent.action.MAIN", noExtras = true), "the launcher icon")
        assertFalse(DebugOverrides.isBareStart(null, noExtras = false), "a driver's extras")
    }
}
