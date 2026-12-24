package com.claudesk.companion.hid

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `HidItem.Secret` + [SecretRun] (M3 WP4 Phase 2): pacing, stop-on-drop, redaction and zeroing on every path. */
class SecretRunTest {
    private sealed interface Ev {
        data class Sent(
            val id: Int,
            val bytes: List<Byte>,
        ) : Ev

        data class Slept(
            val ms: Long,
        ) : Ev
    }

    /** Records every report (copied, since the run zeroes press reports after sending) and sleep. */
    private class FakeLink : SecretLink {
        val events = mutableListOf<Ev>()
        var failSendNo: Int? = null
        var throwOnSendNo: Int? = null
        private var sends = 0

        override fun send(
            id: Int,
            report: ByteArray,
        ): Boolean {
            sends++
            if (sends == throwOnSendNo) throw IllegalStateException("binder died (fake)")
            if (sends == failSendNo) return false
            events += Ev.Sent(id, report.toList())
            return true
        }

        override fun sleep(ms: Long) {
            events += Ev.Slept(ms)
        }
    }

    private val results = mutableListOf<SecretResult>()

    private fun secret(vararg packed: Int) = HidItem.Secret(packed, { results += it })

    private val a = Usage.letter('a')
    private val shiftB = Usage.letter('b') or (HidDescriptor.MOD_SHIFT shl 8)

    private fun press(
        mods: Int,
        usage: Int,
    ) = Ev.Sent(HidDescriptor.KEYBOARD_ID, HidDescriptor.keyboardReport(mods, listOf(usage)).toList())

    private val release = Ev.Sent(HidDescriptor.KEYBOARD_ID, HidDescriptor.keyboardReport().toList())

    @Test
    fun `each key is press, 12 ms, release, 12 ms, then 40 ms before the next, with Shift in the press`() {
        val link = FakeLink()
        val s = secret(a, shiftB)
        val r = SecretRun.run(s, link)
        assertEquals(SecretResult.Typed(2), r)
        assertEquals(
            listOf(
                press(0, a),
                Ev.Slept(KEY_GAP_MS),
                release,
                Ev.Slept(KEY_GAP_MS),
                Ev.Slept(SecretRun.KEY_PACE_MS),
                press(HidDescriptor.MOD_SHIFT, Usage.letter('b')),
                Ev.Slept(KEY_GAP_MS),
                release,
                Ev.Slept(KEY_GAP_MS),
            ),
            link.events,
        )
        assertEquals(40L, SecretRun.KEY_PACE_MS)
        assertEquals(listOf<SecretResult>(SecretResult.Typed(2)), results)
        assertTrue(s.isZeroed)
        assertTrue(s.isFinished)
    }

    @Test
    fun `it never sends Return, and a full run sends exactly two reports per key`() {
        val link = FakeLink()
        SecretRun.run(secret(a, a, a), link)
        val sent = link.events.filterIsInstance<Ev.Sent>()
        assertEquals(6, sent.size)
        assertFalse(sent.any { it.bytes.drop(2).contains(Usage.ENTER.toByte()) })
    }

    @Test
    fun `a drop at key k (its press fails) stops there, reports k of N zeroed, and nothing follows the failure`() {
        // The only drop a run can see: the HID thread is blocked, so no callback can mark the link down
        // mid-run, and the stack's sendReport failing is what ends it (SecretRun KDoc).
        val link = FakeLink().apply { failSendNo = 5 } // key 3's press, after two full keys
        val s = secret(a, a, a, a)
        assertEquals(SecretResult.Dropped(2, 4), SecretRun.run(s, link))
        val two = listOf(press(0, a), Ev.Slept(KEY_GAP_MS), release, Ev.Slept(KEY_GAP_MS), Ev.Slept(SecretRun.KEY_PACE_MS))
        assertEquals(two + two, link.events, "two full keys, then nothing: no sleep, no release, no retry")
        assertEquals(listOf<SecretResult>(SecretResult.Dropped(2, 4)), results)
        assertTrue(s.isZeroed)
    }

    @Test
    fun `a secret finished elsewhere mid-run (the safety deadline) stops at the next key, its last one released`() {
        val s = secret(a, a, a)
        val link =
            object : SecretLink {
                val sent = mutableListOf<List<Byte>>()

                override fun send(
                    id: Int,
                    report: ByteArray,
                ): Boolean {
                    sent += report.toList()
                    if (sent.size == 1) s.finish(SecretResult.TimedOut(3))
                    return true
                }

                override fun sleep(ms: Long) = Unit
            }
        SecretRun.run(s, link)
        assertEquals(2, link.sent.size, "the first key's press and release, then nothing")
        assertTrue(link.sent.last().all { it == 0.toByte() }, "released")
        assertEquals(listOf<SecretResult>(SecretResult.TimedOut(3)), results, "one result")
    }

    @Test
    fun `a failed release counts the pressed key as sent`() {
        val link = FakeLink().apply { failSendNo = 2 } // key 1's release
        assertEquals(SecretResult.Dropped(1, 3), SecretRun.run(secret(a, a, a), link))
    }

    @Test
    fun `a link that throws still finishes the secret zeroed, with how far it got`() {
        val link = FakeLink().apply { throwOnSendNo = 3 }
        val s = secret(a, a, a)
        runCatching { SecretRun.run(s, link) }
        assertEquals(listOf<SecretResult>(SecretResult.Dropped(1, 3)), results)
        assertTrue(s.isZeroed)
    }

    @Test
    fun `finish reports once and zeroes every time`() {
        val s = secret(a, shiftB)
        s.finish(SecretResult.Refused(2))
        s.finish(SecretResult.Typed(2))
        assertEquals(listOf<SecretResult>(SecretResult.Refused(2)), results)
        assertTrue(s.isZeroed)
        assertEquals(2, s.size, "the count survives the zeroing")
    }

    @Test
    fun `a Secret is redacted, compared by identity, counted not expanded`() {
        val one = secret(a, shiftB)
        val same = secret(a, shiftB)
        assertEquals("Secret(2 keys)", one.toString())
        assertFalse(one.toString().contains(a.toString()))
        assertFalse(one == same, "no structural equality over the keys")
        assertEquals(4, one.reportCount())
        assertTrue(runCatching { one.steps() }.isFailure, "never expanded into a list of reports")
    }

    @Test
    fun `results carry counts only`() {
        assertEquals(3, SecretResult.Typed(3).sent)
        assertEquals(0, SecretResult.Refused(3).sent)
        assertEquals(0, SecretResult.NotRunning(3).sent)
        assertEquals("Dropped(sent=1, total=3)", SecretResult.Dropped(1, 3).toString())
    }

    @Test
    fun `a secret reaching the HID thread with the link not ready is refused, zeroed, and never typed`() {
        val ran = mutableListOf<List<LinkController.Action>>()
        val s = secret(a, a)
        val refusal = listOf(LinkController.Action.Refused(4, LinkController.Refusal.NotReady), LinkController.Action.Connect)
        val r = SecretRun.dispatch(s, refusal, { ran += it }) { error("must not type") }
        assertEquals(SecretResult.Refused(2), r)
        assertEquals(listOf(refusal), ran, "the refusal's log, notice and connect request still run")
        assertEquals(listOf<SecretResult>(SecretResult.Refused(2)), results)
        assertTrue(s.isZeroed)
    }

    @Test
    fun `a secret with the link ready is typed, and only the non-send actions are run`() {
        val ran = mutableListOf<List<LinkController.Action>>()
        val s = secret(a)
        val actions = listOf(LinkController.Action.Send(s), LinkController.Action.Log("x"))
        val r = SecretRun.dispatch(s, actions, { ran += it }) { SecretRun.run(it, FakeLink()) }
        assertEquals(SecretResult.Typed(1), r)
        assertEquals(listOf(listOf<LinkController.Action>(LinkController.Action.Log("x"))), ran)
        assertTrue(s.isZeroed)
    }
}
