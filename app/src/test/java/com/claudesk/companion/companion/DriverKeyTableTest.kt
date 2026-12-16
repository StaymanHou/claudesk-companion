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
    fun `each row's kind is what the key sends`() {
        var sent: List<HidItem> = emptyList()
        val controller =
            CompanionController(
                HidClaudeskActions(send = {
                    sent = it
                    SendOutcome.DryRun
                }),
                log = {},
            )
        for ((key, row) in CompanionKey.entries.zip(rows)) {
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
