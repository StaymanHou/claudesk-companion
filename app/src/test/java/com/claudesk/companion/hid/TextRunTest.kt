package com.claudesk.companion.hid

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `HidItem.TextRun` + [TextRunner] (M4 WP4): pace, progress, Stop, drop, refusal, finish-once, redaction. */
class TextRunTest {
    private class FakeLink : KeyLink {
        val sleeps = mutableListOf<Long>()
        var sends = 0
        var failSendNo: Int? = null
        var throwOnSendNo: Int? = null
        var onSend: (Int) -> Unit = {}

        override fun send(
            id: Int,
            report: ByteArray,
        ): Boolean {
            sends++
            onSend(sends)
            if (sends == throwOnSendNo) throw IllegalStateException("binder died (fake)")
            return sends != failSendNo
        }

        override fun sleep(ms: Long) {
            sleeps += ms
        }
    }

    private val results = mutableListOf<TextResult>()
    private val a = Usage.letter('a')

    private fun run(n: Int) = HidItem.TextRun(IntArray(n) { a }) { results += it }

    @Test
    fun `a text run types every key with no pace, only the two report gaps`() {
        val link = FakeLink()
        val r = run(3)
        assertEquals(TextResult.Typed(3), TextRunner.run(r, link))
        assertEquals(0L, TextRunner.TEXT_PACE_MS)
        assertEquals(List(6) { KEY_GAP_MS }, link.sleeps)
        assertEquals(6, link.sends)
        assertEquals(listOf<TextResult>(TextResult.Typed(3)), results)
        assertTrue(r.isFinished)
    }

    @Test
    fun `progress is reported after each key`() {
        val seen = mutableListOf<Int>()
        val r = run(3).apply { onProgress = { seen += it } }
        TextRunner.run(r, FakeLink())
        assertEquals(listOf(1, 2, 3), seen)
    }

    @Test
    fun `Stop mid-run ends it as stopped after the keys already sent, with nothing sent after`() {
        val r = run(5)
        val link = FakeLink().apply { onSend = { if (it == 4) r.cancel() } } // during key 2's release
        assertEquals(TextResult.Stopped(2, 5), TextRunner.run(r, link))
        assertEquals(4, link.sends, "key 2's release still goes out, then nothing")
        assertEquals(listOf<TextResult>(TextResult.Stopped(2, 5)), results)
    }

    @Test
    fun `a run stopped before it starts types nothing`() {
        val r = run(3).apply { cancel() }
        val link = FakeLink()
        assertEquals(TextResult.Stopped(0, 3), TextRunner.run(r, link))
        assertEquals(0, link.sends)
    }

    @Test
    fun `the first failed send drops the run, and nothing follows`() {
        val link = FakeLink().apply { failSendNo = 5 }
        assertEquals(TextResult.Dropped(2, 4), TextRunner.run(run(4), link))
        assertEquals(5, link.sends)
    }

    @Test
    fun `a link that throws still finishes the run once, with how far it got`() {
        val r = run(3)
        runCatching { TextRunner.run(r, FakeLink().apply { throwOnSendNo = 3 }) }
        assertEquals(listOf<TextResult>(TextResult.Dropped(1, 3)), results)
    }

    @Test
    fun `finish reports exactly once and runs the hub's hook first`() {
        val order = mutableListOf<String>()
        val r = HidItem.TextRun(IntArray(2) { a }) { order += "result $it" }
        r.afterFinish = { order += "hook" }
        r.finish(TextResult.Refused(2))
        r.finish(TextResult.Typed(2))
        assertEquals(listOf("hook", "result Refused(total=2)"), order)
    }

    @Test
    fun `a text run is redacted, compared by identity, counted not expanded`() {
        val one = run(2)
        assertEquals("TextRun(2 keys)", one.toString())
        assertFalse(one == run(2))
        assertEquals(4, one.reportCount())
        assertTrue(runCatching { one.steps() }.isFailure)
    }

    @Test
    fun `results carry counts only`() {
        assertEquals(3, TextResult.Typed(3).sent)
        assertEquals(0, TextResult.Refused(3).sent)
        assertEquals(0, TextResult.NotRunning(3).sent)
        assertEquals("Stopped(sent=1, total=3)", TextResult.Stopped(1, 3).toString())
        assertEquals("Dropped(sent=1, total=3)", TextResult.Dropped(1, 3).toString())
    }

    @Test
    fun `a text run reaching the HID thread with the link not ready is refused and never typed`() {
        val ran = mutableListOf<List<LinkController.Action>>()
        val r = run(2)
        val refusal = listOf(LinkController.Action.Refused(4, LinkController.Refusal.NotReady), LinkController.Action.Connect)
        assertEquals(TextResult.Refused(2), TextRunner.dispatch(r, refusal, { ran += it }) { error("must not type") })
        assertEquals(listOf(refusal), ran)
        assertEquals(listOf<TextResult>(TextResult.Refused(2)), results)
    }

    @Test
    fun `a text run with the link ready is typed, and only the non-send actions are run`() {
        val ran = mutableListOf<List<LinkController.Action>>()
        val r = run(1)
        val actions = listOf(LinkController.Action.Send(r), LinkController.Action.Log("x"))
        assertEquals(TextResult.Typed(1), TextRunner.dispatch(r, actions, { ran += it }) { TextRunner.run(it, FakeLink()) })
        assertEquals(listOf(listOf<LinkController.Action>(LinkController.Action.Log("x"))), ran)
    }

    @Test
    fun `the secret keeps its 40 ms pace on the shared loop`() {
        assertEquals(40L, SecretRun.KEY_PACE_MS)
        val link = FakeLink()
        SecretRun.run(HidItem.Secret(IntArray(2) { a }) {}, link)
        assertEquals(listOf(KEY_GAP_MS, KEY_GAP_MS, 40L, KEY_GAP_MS, KEY_GAP_MS), link.sleeps)
    }
}
