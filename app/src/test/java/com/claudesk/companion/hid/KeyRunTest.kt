package com.claudesk.companion.hid

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** [KeyRun] (M4 WP4): the loop shared by the stored password and text runs. */
class KeyRunTest {
    private sealed interface Ev {
        data class Sent(
            val bytes: List<Byte>,
        ) : Ev

        data class Slept(
            val ms: Long,
        ) : Ev
    }

    private class FakeLink : KeyLink {
        val events = mutableListOf<Ev>()
        var failSendNo: Int? = null
        private var sends = 0

        override fun send(
            id: Int,
            report: ByteArray,
        ): Boolean {
            sends++
            if (sends == failSendNo) return false
            events += Ev.Sent(report.toList())
            return true
        }

        override fun sleep(ms: Long) {
            events += Ev.Slept(ms)
        }
    }

    private val a = Usage.letter('a')
    private val keys = intArrayOf(a, a, a, a)

    private fun pressA() = Ev.Sent(HidDescriptor.keyboardReport(0, listOf(a)).toList())

    private val release = Ev.Sent(HidDescriptor.keyboardReport().toList())

    @Test
    fun `with no pace there is no sleep between keys beyond the two report gaps`() {
        val link = FakeLink()
        val o = KeyRun.type(2, keys::get, 0L, link)
        assertEquals(KeyRun.Outcome.Completed(2), o)
        val one = listOf(pressA(), Ev.Slept(KEY_GAP_MS), release, Ev.Slept(KEY_GAP_MS))
        assertEquals(one + one, link.events)
    }

    @Test
    fun `a pace sleeps between keys, not after the last`() {
        val link = FakeLink()
        KeyRun.type(2, keys::get, 40L, link)
        assertEquals(1, link.events.count { it == Ev.Slept(40L) })
        assertEquals(Ev.Slept(KEY_GAP_MS), link.events.last())
    }

    @Test
    fun `progress counts each key once its press reaches the link`() {
        val seen = mutableListOf<Int>()
        KeyRun.type(3, keys::get, 0L, FakeLink(), progress = { seen += it })
        assertEquals(listOf(1, 2, 3), seen)
    }

    @Test
    fun `a cancel stops between keys, after the last key's release, and sends nothing more`() {
        val link = FakeLink()
        var calls = 0
        // Answers true on the third check: two full keys typed, then the stop.
        val o = KeyRun.type(4, keys::get, 0L, link, cancelled = { ++calls >= 3 })
        assertEquals(KeyRun.Outcome.Cancelled(2), o)
        val one = listOf(pressA(), Ev.Slept(KEY_GAP_MS), release, Ev.Slept(KEY_GAP_MS))
        assertEquals(one + one, link.events, "the run ends on a release: no key is left held")
    }

    @Test
    fun `cancelled before the first key sends nothing`() {
        val link = FakeLink()
        assertEquals(KeyRun.Outcome.Cancelled(0), KeyRun.type(4, keys::get, 0L, link, cancelled = { true }))
        assertEquals(emptyList(), link.events)
    }

    @Test
    fun `a failed press or release ends the run with how far it got`() {
        assertEquals(KeyRun.Outcome.Dropped(1), KeyRun.type(4, keys::get, 0L, FakeLink().apply { failSendNo = 3 }))
        assertEquals(KeyRun.Outcome.Dropped(2), KeyRun.type(4, keys::get, 0L, FakeLink().apply { failSendNo = 4 }))
    }

    @Test
    fun `pack keeps the usage and the modifiers`() {
        val k = HidItem.Key(Usage.letter('e'), HidDescriptor.MOD_ALT or HidDescriptor.MOD_SHIFT)
        val p = KeyRun.pack(k)
        assertEquals(k.usage, p and 0xFF)
        assertEquals(k.mods, (p shr 8) and 0xFF)
    }
}
