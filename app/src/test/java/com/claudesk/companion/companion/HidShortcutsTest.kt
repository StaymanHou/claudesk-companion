package com.claudesk.companion.companion

import com.claudesk.companion.hid.HidDescriptor.MOD_CTRL
import com.claudesk.companion.hid.HidDescriptor.MOD_GUI
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.SendOutcome
import com.claudesk.companion.hid.Usage
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** The shortcut row, Companion's one HID path since M5 WP8. */
class HidShortcutsTest {
    private val sent = mutableListOf<List<HidItem>>()
    private var outcome = SendOutcome.Queued
    private val shortcuts =
        HidShortcuts(send = {
            sent += it
            outcome
        })

    @Test
    fun `the shortcuts are their chords`() {
        for (s in Shortcut.entries) shortcuts.shortcut(s)
        assertEquals(
            listOf(
                HidItem.Chord(MOD_GUI, Usage.TAB),
                HidItem.Chord(MOD_GUI, Usage.SPACE),
                HidItem.Chord(MOD_CTRL, Usage.UP),
                HidItem.Chord(MOD_GUI, Usage.letter('c')),
                HidItem.Chord(MOD_GUI, Usage.letter('v')),
                HidItem.Chord(MOD_GUI, Usage.letter('z')),
            ).map { listOf<HidItem>(it) },
            sent,
        )
    }

    @Test
    fun `the hub's outcome becomes the press result`() {
        outcome = SendOutcome.DryRun
        assertEquals(Press.Sent, shortcuts.shortcut(Shortcut.CmdTab))
        outcome = SendOutcome.Refused
        assertEquals(Press.Refused, shortcuts.shortcut(Shortcut.CmdTab))
        outcome = SendOutcome.NotRunning
        assertEquals(Press.NotSent, shortcuts.shortcut(Shortcut.CmdTab))
    }
}
