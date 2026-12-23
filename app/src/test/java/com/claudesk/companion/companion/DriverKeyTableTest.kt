package com.claudesk.companion.companion

import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.SendOutcome
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/**
 * `probes/m4wp3/keys.tsv` is the device driver's list of Companion keys (`drive-companion.sh`: it taps each
 * one in the dry run and checks its log line and HID item). It must stay in step with [CompanionKey], or a
 * key added or renamed here would silently drop out of the device check. Each row's kind must also be what
 * the key really sends: one chord, or one key.
 */
class DriverKeyTableTest {
    private val rows =
        File("../probes/m4wp3/keys.tsv")
            .readLines()
            .filter { it.isNotBlank() }
            .map { it.split('\t') }

    @Test
    fun `the driver's table lists every Companion key once, in order, with its usage name and description`() {
        assertEquals(CompanionKey.entries.map { listOf(it.usageName, it.description) }, rows.map { it.take(2) })
    }

    @Test
    fun `a phrase key takes its cap, description and action from its Phrase`() {
        val keys = CompanionKey.PHRASE_ROW_1 + CompanionKey.PHRASE_ROW_2
        assertEquals(Phrase.entries.toList(), keys.map { it.phrase })
        assertEquals(Phrase.entries.map { it.text to "Phrase ${it.text}" }, keys.map { it.cap to it.description })
    }

    @Test
    fun `each row's kind is what the key sends`() {
        var sent: List<HidItem> = emptyList()
        val hid =
            HidClaudeskActions(send = {
                sent = it
                SendOutcome.DryRun
            })
        val controller = CompanionController(hid, shortcuts = ShortcutKeys(hid::shortcut), log = {})
        for ((key, row) in CompanionKey.entries.zip(rows)) {
            // M5 WP6: the link keys (agent tiles, New workspace, Focus Claudesk) go over the Claudesk link in production
            // (CompanionActions), never as HID: the table marks exactly those `link`, and the M4 driver skips them.
            assertEquals(key in CompanionKey.LINK, row[2] == "link", key.name)
            if (row[2] == "link") continue
            sent = emptyList()
            controller.press(key)
            val kind =
                when {
                    sent.size == 1 && sent[0] is HidItem.Chord -> "chord"
                    sent.size == 1 && sent[0] is HidItem.Key -> "key"
                    else -> "other(${sent.size})"
                }
            assertEquals(row[2], kind, key.name)
        }
    }
}
