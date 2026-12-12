package com.claudesk.companion.pointer

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** The Pointer panel's setting (spec revision R5). */
class PointerSettingsTest {
    @Test
    fun `the default is 1x and maps to the default gain`() {
        assertEquals(1f, PointerSettings.DEFAULT_SPEED)
        assertEquals(TrackpadGain().countsPerDp * 1f, PointerSettings.gain(PointerSettings.DEFAULT_SPEED).let { it.countsPerDp * it.speed })
    }

    @Test
    fun `stored values are kept in range`() {
        assertEquals(PointerSettings.MIN_SPEED, PointerSettings.clamp(0f))
        assertEquals(PointerSettings.MAX_SPEED, PointerSettings.clamp(99f))
        assertEquals(PointerSettings.DEFAULT_SPEED, PointerSettings.clamp(Float.NaN))
        assertEquals(2.5f, PointerSettings.clamp(2.5f))
    }

    @Test
    fun `the gain uses the stored speed`() {
        assertEquals(2f, PointerSettings.gain(2f).speed)
        assertEquals(PointerSettings.MAX_SPEED, PointerSettings.gain(10f).speed)
    }

    @Test
    fun `the panel label`() {
        assertEquals("1.00×", PointerSettings.label(1f))
        assertEquals("0.25×", PointerSettings.label(0.1f))
        assertEquals("2.50×", PointerSettings.label(2.5f))
    }
}
