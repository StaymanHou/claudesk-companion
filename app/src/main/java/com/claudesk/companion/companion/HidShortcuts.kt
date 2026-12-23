package com.claudesk.companion.companion

import com.claudesk.companion.hid.HidDescriptor.MOD_CTRL
import com.claudesk.companion.hid.HidDescriptor.MOD_GUI
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.SendOutcome
import com.claudesk.companion.hid.Usage

/**
 * The shortcut row's chords over Bluetooth HID: Companion's one HID path (M5 WP8 moved the rest to the link). They go
 * through the same serialized queue as every other HID item. Pure apart from [send]; unit-tested.
 */
class HidShortcuts(
    private val send: (List<HidItem>) -> SendOutcome = { HidHub.send(it) },
) : ShortcutKeys {
    override fun shortcut(s: Shortcut): Press =
        when (send(shortcutItems(s))) {
            SendOutcome.Queued, SendOutcome.DryRun -> Press.Sent
            SendOutcome.Refused -> Press.Refused
            SendOutcome.NotRunning -> Press.NotSent
        }

    companion object {
        fun shortcutItems(s: Shortcut): List<HidItem> =
            listOf(
                when (s) {
                    Shortcut.CmdTab -> HidItem.Chord(MOD_GUI, Usage.TAB)
                    Shortcut.CmdSpace -> HidItem.Chord(MOD_GUI, Usage.SPACE)
                    Shortcut.MissionControl -> HidItem.Chord(MOD_CTRL, Usage.UP)
                    Shortcut.Copy -> HidItem.Chord(MOD_GUI, Usage.letter('c'))
                    Shortcut.Paste -> HidItem.Chord(MOD_GUI, Usage.letter('v'))
                    Shortcut.Undo -> HidItem.Chord(MOD_GUI, Usage.letter('z'))
                },
            )
    }
}
