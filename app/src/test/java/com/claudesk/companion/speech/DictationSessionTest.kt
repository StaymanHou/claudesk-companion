package com.claudesk.companion.speech

import com.claudesk.companion.hid.TextResult
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictationSessionTest {
    private class FakePort : RecognizerPort {
        var onEvent: ((RecognizerEvent) -> Unit)? = null
        var starts = 0
        var stops = 0
        var destroys = 0

        override fun start(onEvent: (RecognizerEvent) -> Unit) {
            starts++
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

    /** Holds each run until the test answers it, unless [auto] answers Typed at once (a synchronous sink). */
    private class FakeSink(
        var auto: Boolean = false,
    ) : TextSink {
        val delivered = mutableListOf<String>()
        private val pending = ArrayDeque<Pair<String, (TextResult) -> Unit>>()

        override fun deliver(
            text: String,
            onResult: (TextResult) -> Unit,
        ) {
            delivered += text
            if (auto) onResult(TextResult.Typed(text.length)) else pending.addLast(text to onResult)
        }

        fun typeNext() {
            val (t, cb) = pending.removeFirst()
            cb(TextResult.Typed(t.length))
        }

        fun answerNext(r: (String) -> TextResult) {
            val (t, cb) = pending.removeFirst()
            cb(r(t))
        }

        val waitingOnRun get() = pending.size
    }

    private val port = FakePort()
    private val sink = FakeSink()
    private val logs = mutableListOf<String>()
    private val session = DictationSession(port, sink, log = { logs += it })

    private fun startReady() {
        assertTrue(session.start())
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
        session.noteNewline()
        port.segment("third")
        session.noteTyped()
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
        session.notePromptSent()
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
    fun `the untyped rest is cut by keys, so a two-key accent or a skipped character doesn't shift it`() {
        // é is a dead-key accent (2 keys); 🙂 is untypable (0 keys, skipped by the run).
        val count = { t: String ->
            t
                .codePoints()
                .map {
                    if (it == 'é'.code) {
                        2
                    } else if (it == 0x1F642) {
                        0
                    } else {
                        1
                    }
                }.sum()
        }
        val keys = DictationSession(port, sink, keyCount = count)
        keys.start()
        port.segment("café 🙂 ok")
        // " café" is 1 + 3 + 2 = 6 keys; the run sent 6, so the rest starts at the space after it.
        sink.answerNext { TextResult.Dropped(6, 10) }
        assertEquals("🙂 ok", keys.view.value.unsent)
        val p2 = FakePort()
        val k2 = FakeSink()
        val cut = DictationSession(p2, k2, keyCount = count)
        cut.start()
        p2.segment("café")
        // 4 keys sent: " caf" (4) — the é (2 keys) wasn't, so it shows whole.
        k2.answerNext { TextResult.Dropped(4, 6) }
        assertEquals("é", cut.view.value.unsent)
    }

    @Test
    fun `start is refused while a dictation is still active`() {
        startReady()
        assertFalse(session.start())
        port.segment("x")
        session.stop()
        port.emit(RecognizerEvent.End)
        assertFalse(session.start(), "the final segment still types")
        sink.typeNext()
        assertTrue(session.start())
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
        assertTrue(session.start())
        assertNull(session.view.value.error)
    }

    @Test
    fun `a dropped run ends dictation and keeps its untyped rest and the waiting segments, in order`() {
        startReady()
        port.segment("hello world")
        port.segment("second part")
        port.segment("third")
        sink.answerNext { TextResult.Dropped(sent = 6, total = it.length) }
        val v = session.view.value
        assertEquals("world second part third", v.unsent)
        assertEquals(0, v.waiting)
        assertFalse(v.active)
        assertFalse(v.listening)
        assertEquals(1, port.destroys)
        assertEquals(1, sink.delivered.size, "nothing waiting is typed after a drop")
        port.segment("after the drop")
        assertEquals(1, sink.delivered.size, "nor anything the recognizer still sends")
        assertTrue(logs.any { it.startsWith("dictation: dropped unsent=") && it.endsWith(" keys") })
    }

    @Test
    fun `refused, stopped and not-running runs drop too, not-running showing the whole segment`() {
        for (result in listOf<
            (
                Int,
            ) -> TextResult,
        >({ TextResult.Refused(it) }, { TextResult.Stopped(3, it) }, { TextResult.NotRunning(it) })) {
            val p = FakePort()
            val k = FakeSink()
            val s = DictationSession(p, k)
            s.start()
            p.segment("abcdef")
            k.answerNext { result(it.length) }
            // The run typed " ab" (the joining space counts) when stopped after 3 keys.
            val expected = if (result(7) is TextResult.Stopped) "cdef" else "abcdef"
            assertEquals(expected, s.view.value.unsent)
            assertFalse(s.view.value.active)
        }
    }

    @Test
    fun `link lost while a segment types - its untyped rest goes ahead of the waiting ones`() {
        startReady()
        port.segment("first segment")
        port.segment("second")
        session.linkLost()
        assertEquals(1, port.destroys)
        assertTrue(session.view.value.active, "the typing run still has to report")
        assertNull(session.view.value.unsent)
        sink.answerNext { TextResult.Dropped(sent = 7, total = it.length) }
        assertEquals("segment second", session.view.value.unsent)
        assertFalse(session.view.value.active)
    }

    @Test
    fun `link lost while a segment types that still finishes - only the waiting ones are unsent`() {
        startReady()
        port.segment("done")
        port.segment("not typed")
        session.linkLost()
        sink.typeNext()
        assertEquals("not typed", session.view.value.unsent)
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
        sink.answerNext { TextResult.Dropped(0, it.length) }
        assertEquals("lost words", session.view.value.unsent)
        assertTrue(session.start())
        assertNull(session.view.value.unsent)
    }

    @Test
    fun `after a drop the next dictation is joined with a space`() {
        startReady()
        session.notePromptSent()
        port.segment("x")
        sink.answerNext { TextResult.Dropped(0, 1) }
        session.start()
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
        sink.answerNext { TextResult.Dropped(2, it.length) }
        for (word in listOf("secret", "plans", "Tailscale", "tail", "words")) {
            assertTrue(logs.none { it.contains(word, ignoreCase = true) }, "$word leaked: $logs")
        }
        assertTrue("dictation: segment 1 keys=27 fixups=1 marks=0" in logs, "the fixup is counted, its text never logged")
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
        sink.answerNext { TextResult.Dropped(0, it.length) }
        session.start()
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
        sink.answerNext { TextResult.Dropped(6, it.length) }
        assertEquals(0, sends)
        assertEquals("drop", session.view.value.sendCancelled)
        assertEquals("there", session.view.value.unsent)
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
        session.start()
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
        assertTrue("dictation: segment 1 keys=50 fixups=0 marks=3" in logs, logs.toString())
        assertTrue(logs.none { it.contains("build", ignoreCase = true) })
    }
}
