package com.claudesk.companion.hid

import com.claudesk.companion.DebugHooks
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Per-gesture logging for pointer streams (spec AC 9): 100 reports/s must not flood logcat or the strip. */
class PointerSinkTest {
    private val logged = mutableListOf<String>()
    private val delivered = mutableListOf<HidItem.Pointer>()
    private var ready = true
    private var clock = 1_000L

    private fun sink(dryRun: Boolean = false) =
        HubPointerSink(dryRun = dryRun, linkReady = { ready }, deliver = { delivered += it }, log = { logged += it }, nowMs = { clock })

    private val move = HidItem.Pointer(dx = 3, dy = -2)

    @Test
    fun `when ready every report is delivered and nothing is logged`() {
        val s = sink()
        repeat(200) { s.send(move) }
        s.close()
        assertEquals(200, delivered.size)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun `when not ready one report goes to the service to be refused and the rest are counted in one line`() {
        ready = false
        val s = sink()
        repeat(200) { s.send(move) }
        s.close()
        assertEquals(1, delivered.size) // the service refuses it: one log line, the notice, a reconnect
        assertEquals(listOf("HID pointer refused (not ready, 199 more reports)"), logged)
    }

    @Test
    fun `in a dry run nothing is delivered and one summary line has no coordinates`() {
        val s = sink(dryRun = true)
        repeat(150) { s.send(move) }
        s.send(HidItem.Pointer(buttons = 1, dx = 1))
        s.send(HidItem.Pointer(wheel = 2))
        clock += 2_345
        s.close()
        s.close() // idempotent
        assertTrue(delivered.isEmpty())
        assertEquals(listOf("HID dry-run: pointer gesture 152 reports (buttons=1 motion=751 scroll=2 ms=2345)"), logged)
    }

    @Test
    fun `a dry-run button hold logs its length from open to close (press to lift)`() {
        val s = sink(dryRun = true)
        s.send(HidItem.Pointer(buttons = 1))
        clock += 4_800 // the finger slid off the button and lifted 4.8 s later
        s.send(HidItem.Pointer(buttons = 0))
        s.close()
        assertEquals(listOf("HID dry-run: pointer gesture 2 reports (buttons=1 motion=0 scroll=0 ms=4800)"), logged)
    }

    @Test
    fun `after close nothing is sent`() {
        val s = sink()
        s.close()
        s.send(move)
        assertTrue(delivered.isEmpty())
    }

    @Test
    fun `a dry run counts as ready (a cancelled dry drag logs its buttons-up)`() {
        ready = false
        assertTrue(sink(dryRun = true).ready)
        assertEquals(false, sink().ready)
    }
}

/** HidHub's sink: per gesture, not per report (spec AC 9), through the real hub. */
class HidHubPointerSinkTest {
    private val logged = mutableListOf<String>()

    @BeforeEach
    fun reset() {
        HidHub.log = { logged += it }
        DebugHooks.dryRun = false
        HidHub.setNotice(null)
    }

    @AfterEach
    fun cleanUp() {
        DebugHooks.dryRun = false
        HidHub.setNotice(null)
    }

    @Test
    fun `a dry-run pointer gesture logs one line, not one per report`() {
        DebugHooks.dryRun = true
        val s = HidHub.openPointerSink()
        repeat(200) { s.send(HidItem.Pointer(dx = 1)) }
        s.close()
        assertEquals(1, logged.size)
        assertTrue(logged.single().startsWith("HID dry-run: pointer gesture 200 reports"))
    }

    private class CountingLink : HidLink {
        val sent = mutableListOf<HidItem>()

        override fun enqueue(items: List<HidItem>): Int {
            sent += items
            return items.size
        }

        override fun stopByUser() = Unit

        override fun openPairingWindow(seconds: Int) = Unit

        override fun forgetMac() = Unit

        override fun reconnect() = Unit

        override fun onUiVisibility(visible: Boolean) = Unit

        override fun onPairedMacOverridden() = Unit
    }

    @Test
    fun `a refused pointer gesture reaches the service once, so its refusal and notice fire once`() {
        val link = CountingLink()
        HidHub.attach(link)
        try {
            HidHub.setState(link, HidState.Connecting) // not ready
            val s = HidHub.openPointerSink()
            repeat(200) { s.send(HidItem.Pointer(dx = 1)) }
            s.close()
            // HidService refuses each item it gets with one log line + setNotice(NOT_READY): it gets one.
            assertEquals(1, link.sent.size)
            assertEquals(listOf("HID pointer refused (not ready, 199 more reports)"), logged)
        } finally {
            HidHub.detach(link)
            HidHub.setStateIfNoService(HidState.Unregistered)
        }
    }

    @Test
    fun `with no service a pointer gesture sets the not-running notice and logs once`() {
        HidHub.setStateIfNoService(HidState.Unregistered)
        val s = HidHub.openPointerSink()
        repeat(200) { s.send(HidItem.Pointer(dx = 1)) }
        s.close()
        assertEquals(HidHub.NOT_RUNNING, HidHub.notice.value?.text)
        assertEquals(listOf("HID pointer refused (not ready, 199 more reports)"), logged)
    }

    @Test
    fun `keys in the dry run still log per send (WP4's line is unchanged)`() {
        DebugHooks.dryRun = true
        HidHub.send(HidItem.Key(4))
        assertEquals(listOf("HID dry-run: 1 items (keys=1 chords=0 waits=0 pointers=0)"), logged)
    }
}
