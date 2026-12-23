package com.claudesk.companion.speech

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictationSessionTest {
    private class FakePort : RecognizerPort {
        var onEvent: ((RecognizerEvent) -> Unit)? = null
        var starts = 0
        val languages = mutableListOf<DictationLanguage>()
        var stops = 0
        var destroys = 0

        override fun start(
            language: DictationLanguage,
            onEvent: (RecognizerEvent) -> Unit,
        ) {
            starts++
            languages += language
            this.onEvent = onEvent
        }

        override fun stop() {
            stops++
        }

        override fun destroy() {
            destroys++
        }

        fun emit(e: RecognizerEvent) = onEvent?.invoke(e)

        fun segment(t: String) = emit(RecognizerEvent.Segment(t))
    }

    /** Holds each delivery until the test answers it, unless [auto] answers Delivered at once (a synchronous sink). */
    private class FakeSink(
        var auto: Boolean = false,
    ) : TextSink {
        val delivered = mutableListOf<String>()
        private val pending = ArrayDeque<(Delivery) -> Unit>()

        val workspaces = mutableListOf<String>()

        override fun deliver(
            workspaceId: String,
            text: String,
            onResult: (Delivery) -> Unit,
        ) {
            delivered += text
            workspaces += workspaceId
            if (auto) onResult(Delivery.Delivered) else pending.addLast(onResult)
        }

        fun typeNext() = answerNext(Delivery.Delivered)

        fun answerNext(d: Delivery) = pending.removeFirst()(d)
    }

    private companion object {
        const val WS = "ws-1"
    }

    private val port = FakePort()
    private val sink = FakeSink()
    private val logs = mutableListOf<String>()
    private val session = DictationSession(port, sink, log = { logs += it })

    private fun startReady() {
        assertTrue(session.start(WS))
        port.emit(RecognizerEvent.Ready("ondevice"))
    }

    @Test
    fun `start listens and reports the recognizer`() {
        startReady()
        assertEquals(1, port.starts)
        val v = session.view.value
        assertTrue(v.listening)
        assertTrue(v.active)
        assertEquals("ondevice", v.recognizer)
        assertTrue("dictation: start recognizer=ondevice" in logs)
    }

    @Test
    fun `partials show on the phone and are cleared by the segment they become`() {
        startReady()
        port.emit(RecognizerEvent.Partial("hello wor"))
        assertEquals("hello wor", session.view.value.partial)
        assertTrue(sink.delivered.isEmpty(), "a partial is never typed")
        port.segment("hello world")
        assertEquals("", session.view.value.partial)
        assertEquals(1, sink.delivered.size)
    }

    @Test
    fun `segments type in order, one run at a time, the later ones waiting on the phone`() {
        startReady()
        port.segment("one")
        port.segment("two")
        port.segment("three")
        assertEquals(1, sink.delivered.size)
        assertEquals(2, session.view.value.waiting)
        assertTrue(session.view.value.typing)
        sink.typeNext()
        assertEquals(2, sink.delivered.size)
        sink.typeNext()
        sink.typeNext()
        assertEquals(listOf(" one", " two", " three"), sink.delivered)
        assertEquals(0, session.view.value.waiting)
        assertTrue("dictation: waiting=2" in logs)
    }

    @Test
    fun `a synchronous sink still types every segment once and in order`() {
        sink.auto = true
        startReady()
        port.segment("a")
        port.segment("b")
        assertEquals(listOf(" a", " b"), sink.delivered)
        assertFalse(session.view.value.typing)
    }

    @Test
    fun `segments are trimmed, fixed up, and empty ones skipped`() {
        startReady()
        port.segment("  open tail scale  ")
        port.segment("   ")
        sink.typeNext()
        assertEquals(listOf(" open Tailscale"), sink.delivered)
    }

    @Test
    fun `spacing - one space between segments, none after a newline, none right after the companion's Send`() {
        sink.auto = true
        startReady()
        port.segment("first")
        port.segment("second")
        session.noteNewline(WS)
        port.segment("third")
        session.noteTyped(WS)
        port.segment("fourth")
        assertEquals(listOf(" first", " second", "third", " fourth"), sink.delivered)
    }

    @Test
    fun `after the companion's Send the next dictation starts with no space`() {
        sink.auto = true
        startReady()
        port.segment("draft")
        session.stop()
        port.emit(RecognizerEvent.End)
        session.notePromptSent(WS)
        startReady()
        port.segment("next prompt")
        assertEquals(listOf(" draft", "next prompt"), sink.delivered)
    }

    @Test
    fun `stop closes the audio, and the final segment still types before idle`() {
        startReady()
        port.segment("before stop")
        session.stop()
        assertEquals(1, port.stops)
        assertTrue(session.view.value.finishing)
        assertTrue(session.view.value.active)
        port.segment("final words")
        port.emit(RecognizerEvent.End)
        assertEquals(1, port.destroys)
        sink.typeNext()
        sink.typeNext()
        assertEquals(listOf(" before stop", " final words"), sink.delivered)
        assertFalse(session.view.value.active)
        assertEquals("dictation: idle", logs.last())
        assertTrue("dictation: stop" in logs)
    }

    @Test
    fun `stop while listening with nothing said ends idle after End, nothing typed`() {
        startReady()
        session.stop()
        port.emit(RecognizerEvent.End)
        assertTrue(sink.delivered.isEmpty())
        assertFalse(session.view.value.active)
        assertEquals(1, port.destroys)
    }

    @Test
    fun `stop names its reason when the mode was left`() {
        startReady()
        session.stop(reason = "left")
        assertTrue("dictation: stop reason=left" in logs)
    }

    @Test
    fun `the end timeout destroys the recognizer, and segments already received still type`() {
        startReady()
        port.segment("said")
        session.stop()
        session.endTimeout(session.generation)
        assertEquals(1, port.destroys)
        port.segment("too late")
        sink.typeNext()
        assertEquals(listOf(" said"), sink.delivered)
        assertFalse(session.view.value.active)
    }

    @Test
    fun `an earlier dictation's end timeout doesn't end a later one`() {
        startReady()
        session.stop()
        val first = session.generation
        port.emit(RecognizerEvent.End)
        startReady()
        session.stop()
        session.endTimeout(first)
        assertTrue(session.view.value.finishing, "the second dictation still waits for its last segment")
        assertEquals(1, port.destroys, "only the first recognizer was released")
        port.segment("last words")
        port.emit(RecognizerEvent.End)
        sink.typeNext()
        assertEquals(listOf(" last words"), sink.delivered)
    }

    @Test
    fun `the workspace is pinned at start, and every segment goes there`() {
        sink.auto = true
        startReady()
        port.segment("one")
        assertFalse(session.start("ws-2"), "a second start can't move it")
        port.segment("two")
        assertEquals(listOf(WS, WS), sink.workspaces)
        assertEquals(WS, session.view.value.workspaceId)
        session.stop()
        port.emit(RecognizerEvent.End)
        assertTrue(session.start("ws-2"))
        port.segment("three")
        assertEquals("ws-2", sink.workspaces.last())
    }

    @Test
    fun `whether the caret follows a break is remembered per workspace`() {
        sink.auto = true
        session.notePromptSent("ws-2")
        startReady()
        port.segment("one")
        session.stop()
        port.emit(RecognizerEvent.End)
        session.start("ws-2")
        port.segment("two")
        assertEquals(listOf(" one", "two"), sink.delivered)
    }

    @Test
    fun `a segment over protocol v1's limit goes in pieces, one at a time, that join back to it`() {
        startReady()
        val long = "中文".repeat(6_000)
        port.segment(long)
        port.segment("after")
        assertEquals(1, sink.delivered.size)
        repeat(3) { sink.typeNext() }
        assertEquals(long, sink.delivered.dropLast(1).joinToString(""))
        assertEquals("after", sink.delivered.last(), "the next segment waits for the last piece")
        assertEquals(1, logs.count { it.startsWith("dictation: segment 1 ") })
    }

    @Test
    fun `a piece that fails leaves itself and the pieces behind it, not the ones that arrived`() {
        startReady()
        port.segment("a".repeat(20_000))
        sink.typeNext()
        sink.answerNext(Delivery.NotSent)
        assertEquals(
            20_001 - 16_384,
            session.view.value.unsent
                ?.length,
        )
        assertEquals(2, sink.delivered.size)
    }

    @Test
    fun `start is refused while a dictation is still active`() {
        startReady()
        assertFalse(session.start(WS))
        port.segment("x")
        session.stop()
        port.emit(RecognizerEvent.End)
        assertFalse(session.start(WS), "the final segment still types")
        sink.typeNext()
        assertTrue(session.start(WS))
        assertEquals(2, port.starts)
    }

    @Test
    fun `a recognizer error ends listening with its name, and segments already received still type`() {
        startReady()
        port.segment("kept")
        port.segment("also kept")
        port.emit(RecognizerEvent.Error("NO_MATCH"))
        assertEquals(1, port.destroys)
        assertFalse(session.view.value.listening)
        assertEquals("NO_MATCH", session.view.value.error)
        sink.typeNext()
        sink.typeNext()
        assertEquals(listOf(" kept", " also kept"), sink.delivered)
        assertTrue("dictation: error=NO_MATCH" in logs)
        assertTrue(session.start(WS))
        assertNull(session.view.value.error)
    }

    @Test
    fun `a delivery that didn't go out ends dictation and keeps its words and the waiting segments, in order`() {
        startReady()
        port.segment("hello world")
        port.segment("second part")
        port.segment("third")
        sink.answerNext(Delivery.NotSent)
        val v = session.view.value
        assertEquals("hello world second part third", v.unsent)
        assertFalse(v.unconfirmed)
        assertEquals(0, v.waiting)
        assertFalse(v.active)
        assertEquals(1, port.destroys)
        port.segment("after the drop")
        assertEquals(1, sink.delivered.size, "nothing waiting or still coming goes out after a failure")
        assertTrue("dictation: dropped unsent=29 bytes" in logs, logs.toString())
    }

    @Test
    fun `a delivery with no clear answer says the words may have arrived, until the next start`() {
        startReady()
        port.segment("maybe there")
        sink.answerNext(Delivery.Unconfirmed)
        assertEquals("maybe there", session.view.value.unsent)
        assertTrue(session.view.value.unconfirmed)
        assertTrue("dictation: dropped unsent=11 bytes unconfirmed" in logs, logs.toString())
        assertTrue(session.start(WS))
        assertFalse(session.view.value.unconfirmed)
    }

    @Test
    fun `link lost while a segment is on its way - it goes ahead of the waiting ones`() {
        startReady()
        port.segment("first segment")
        port.segment("second")
        session.linkLost()
        assertEquals(1, port.destroys)
        assertTrue(session.view.value.active, "the delivery still has to report")
        assertNull(session.view.value.unsent)
        sink.answerNext(Delivery.Unconfirmed)
        assertEquals("first segment second", session.view.value.unsent)
        assertTrue(session.view.value.unconfirmed)
        assertFalse(session.view.value.active)
    }

    @Test
    fun `link lost while a segment that still arrives is on its way - only the waiting ones are unsent`() {
        startReady()
        port.segment("done")
        port.segment("not typed")
        session.linkLost()
        sink.typeNext()
        assertEquals("not typed", session.view.value.unsent)
        assertFalse(session.view.value.unconfirmed)
        assertEquals(1, sink.delivered.size)
    }

    @Test
    fun `link lost while only listening - nothing to show, listening ends`() {
        startReady()
        session.linkLost()
        assertFalse(session.view.value.active)
        assertNull(session.view.value.unsent)
        assertEquals(1, port.destroys)
    }

    @Test
    fun `the unsent words stay until the next start, which clears them`() {
        startReady()
        port.segment("lost words")
        sink.answerNext(Delivery.NotSent)
        assertEquals("lost words", session.view.value.unsent)
        assertTrue(session.start(WS))
        assertNull(session.view.value.unsent)
    }

    @Test
    fun `after a drop the next dictation is joined with a space`() {
        startReady()
        session.notePromptSent(WS)
        port.segment("x")
        sink.answerNext(Delivery.NotSent)
        session.start(WS)
        port.segment("y")
        assertEquals(" y", sink.delivered.last())
    }

    @Test
    fun `the recognizer is destroyed once per dictation, whatever ends it`() {
        startReady()
        port.emit(RecognizerEvent.Error("CLIENT"))
        session.linkLost()
        session.endTimeout(session.generation)
        assertEquals(1, port.destroys)
    }

    @Test
    fun `logs carry counts and states, never text`() {
        startReady()
        port.emit(RecognizerEvent.Partial("secret plans"))
        port.segment("secret plans for tail scale")
        port.segment("more secret words")
        sink.typeNext()
        sink.answerNext(Delivery.NotSent)
        for (word in listOf("secret", "plans", "Tailscale", "tail", "words")) {
            assertTrue(logs.none { it.contains(word, ignoreCase = true) }, "$word leaked: $logs")
        }
        assertTrue("dictation: segment 1 bytes=27 fixups=1 marks=0" in logs, "the fixup is counted, its text never logged")
    }

    // ---------- M5 WP8: 中文 ----------

    @Test
    fun `Chinese is heard in Chinese, joined without spaces, and never fixed up as English`() {
        sink.auto = true
        session.start(WS, DictationLanguage.Chinese)
        port.segment("请打开 log cut")
        port.segment("然后运行测试。")
        port.segment("谢谢")
        assertEquals(listOf(DictationLanguage.Chinese), port.languages)
        assertEquals(listOf("请打开 log cut", "然后运行测试。", "谢谢"), sink.delivered.map { it.trim() })
        assertEquals("请打开 log cut然后运行测试。谢谢", sink.delivered.joinToString(""))
        assertTrue(logs.any { it.endsWith("bytes=21 fixups=0 marks=0") }, "bytes, not characters: $logs")
    }

    @Test
    fun `the end of the last dictation decides the first joint of the next, per workspace`() {
        sink.auto = true
        session.start(WS, DictationLanguage.Chinese)
        port.segment("第一段")
        session.stop()
        port.emit(RecognizerEvent.End)
        session.start(WS)
        port.segment("then English")
        session.stop()
        port.emit(RecognizerEvent.End)
        session.start("ws-2")
        port.segment("elsewhere")
        assertEquals(listOf("第一段", "then English", " elsewhere"), sink.delivered)
    }

    // ---------- M4 WP9: stop, then send ----------

    private var sends = 0

    private fun arm() = session.armSend { sends++ }

    @Test
    fun `arming while listening stops, and the send runs once after End and the last segment typed`() {
        startReady()
        port.segment("one")
        assertTrue(arm())
        assertEquals(1, port.stops, "the swipe stops listening")
        assertTrue(session.view.value.finishing)
        assertTrue(session.view.value.sendArmed)
        assertTrue("dictation: stop reason=send" in logs)
        sink.typeNext()
        port.segment("two")
        assertEquals(0, sends)
        port.emit(RecognizerEvent.End)
        assertEquals(0, sends, "the last segment still types")
        sink.typeNext()
        assertEquals(1, sends)
        assertFalse(session.view.value.sendArmed)
        assertFalse(session.view.value.active)
        assertTrue(logs.indexOf("dictation: idle") < logs.indexOf("dictation: send"), "send after idle: $logs")
    }

    @Test
    fun `End with nothing typing or waiting sends at once`() {
        startReady()
        arm()
        port.emit(RecognizerEvent.End)
        assertEquals(1, sends)
    }

    @Test
    fun `arming after a tap stop, while segments type, sends at the clean end too`() {
        startReady()
        port.segment("words")
        session.stop()
        port.emit(RecognizerEvent.End)
        assertTrue(arm())
        assertEquals(1, port.stops, "already stopped: no second stop")
        sink.typeNext()
        assertEquals(1, sends)
    }

    @Test
    fun `a second arm keeps the first, and the send still runs once`() {
        startReady()
        arm()
        var other = 0
        assertTrue(session.armSend { other++ })
        port.emit(RecognizerEvent.End)
        assertEquals(1, sends)
        assertEquals(0, other)
    }

    @Test
    fun `nothing is armed while idle, dropped or failed`() {
        assertFalse(arm(), "idle")
        startReady()
        port.segment("a")
        session.linkLost()
        assertTrue(session.view.value.active, "the dropped run hasn't reported yet")
        assertFalse(arm(), "dropped")
        sink.answerNext(Delivery.NotSent)
        session.start(WS)
        port.segment("b")
        port.emit(RecognizerEvent.Error("CLIENT"))
        assertTrue(session.view.value.active)
        assertFalse(arm(), "failed")
        sink.typeNext()
        assertEquals(0, sends)
    }

    @Test
    fun `a drop mid-segment cancels the send and shows the untyped words`() {
        startReady()
        port.segment("hello there")
        arm()
        port.emit(RecognizerEvent.End)
        sink.answerNext(Delivery.NotSent)
        assertEquals(0, sends)
        assertEquals("drop", session.view.value.sendCancelled)
        assertEquals("hello there", session.view.value.unsent)
        assertTrue("dictation: send cancelled reason=drop" in logs)
    }

    @Test
    fun `a waiting segment dropped by link loss cancels the send`() {
        startReady()
        port.segment("one")
        port.segment("two")
        arm()
        session.linkLost()
        sink.typeNext()
        assertEquals(0, sends)
        assertEquals("drop", session.view.value.sendCancelled)
        assertEquals("two", session.view.value.unsent)
    }

    @Test
    fun `a recognizer error after the swipe cancels the send, and the received words still type`() {
        startReady()
        port.segment("said")
        arm()
        port.emit(RecognizerEvent.Error("CLIENT"))
        sink.typeNext()
        assertEquals(0, sends)
        assertEquals("error", session.view.value.sendCancelled)
        assertEquals(listOf(" said"), sink.delivered)
    }

    @Test
    fun `the end timeout cancels the send - the last words may be missing`() {
        startReady()
        port.segment("partial prompt")
        arm()
        session.endTimeout(session.generation)
        sink.typeNext()
        assertEquals(0, sends)
        assertEquals("timeout", session.view.value.sendCancelled)
        assertEquals(1, sink.delivered.size, "what was received still types")
    }

    @Test
    fun `an earlier dictation's end timeout neither sends nor cancels a later armed send`() {
        startReady()
        val first = session.generation
        session.stop()
        port.emit(RecognizerEvent.End)
        startReady()
        arm()
        session.endTimeout(first)
        assertTrue(session.view.value.sendArmed)
        port.emit(RecognizerEvent.End)
        assertEquals(1, sends)
    }

    @Test
    fun `cancelSend keeps the typing going, sends nothing, and the reason stays until the next start`() {
        startReady()
        port.segment("words")
        arm()
        session.cancelSend("tap")
        port.emit(RecognizerEvent.End)
        sink.typeNext()
        assertEquals(0, sends)
        assertEquals("tap", session.view.value.sendCancelled)
        assertFalse(session.view.value.active)
        session.cancelSend("left") // nothing armed: no change
        assertEquals("tap", session.view.value.sendCancelled)
        session.start(WS)
        assertNull(session.view.value.sendCancelled)
    }

    @Test
    fun `a segment starting with punctuation attaches to the word before it (M4 WP9)`() {
        sink.auto = true
        startReady()
        port.segment("check the build")
        port.segment(", then run the tests.")
        port.segment("After that")
        port.segment("? really")
        assertEquals(listOf(" check the build", ", then run the tests.", " After that", "? really"), sink.delivered)
    }

    @Test
    fun `the segment log line counts the punctuation the recognizer added, never the text`() {
        sink.auto = true
        startReady()
        port.segment("Check the build, then run the tests. Did it pass?")
        assertTrue("dictation: segment 1 bytes=50 fixups=0 marks=3" in logs, logs.toString())
        assertTrue(logs.none { it.contains("build", ignoreCase = true) })
    }
}
