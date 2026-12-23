package com.claudesk.companion.companion

import com.claudesk.companion.hid.TextResult
import com.claudesk.companion.speech.DictationSession
import com.claudesk.companion.speech.RecognizerEvent
import com.claudesk.companion.speech.RecognizerPort
import com.claudesk.companion.speech.TextSink
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DictationControllerTest {
    private val calls = mutableListOf<String>()
    private var focus: Press = Press.Sent
    private var granted = true
    private var canAsk = true
    private val notices = mutableListOf<String>()
    private val scheduled = mutableListOf<Pair<Long, () -> Unit>>()
    private val runs = mutableListOf<(TextResult) -> Unit>()

    private val port =
        object : RecognizerPort {
            var onEvent: ((RecognizerEvent) -> Unit)? = null

            override fun start(onEvent: (RecognizerEvent) -> Unit) {
                calls += "listen"
                this.onEvent = onEvent
            }

            override fun stop() {
                calls += "stop audio"
            }

            override fun destroy() {
                calls += "destroy"
            }
        }

    private val actions =
        object : ClaudeskActions by stubActions() {
            override fun focusPrompt(): Press {
                calls += "focusPrompt"
                return focus
            }
        }

    private val session =
        DictationSession(
            port,
            TextSink { t, r ->
                calls += "deliver ${t.length}"
                runs += r
            },
        )

    private val dictation =
        DictationController(
            actions,
            session,
            micGranted = { granted },
            askMic = {
                calls += "ask mic"
                canAsk
            },
            notice = { notices += it },
            schedule = { ms, f -> scheduled += ms to f },
        )

    @Test
    fun `a tap focuses the Prompt editor once, then listens`() {
        assertEquals(Press.Sent, dictation.tap())
        assertEquals(listOf("focusPrompt", "listen"), calls)
        assertTrue(dictation.view.value.listening)
    }

    @Test
    fun `if cmd shift O didn't go out, nothing listens`() {
        focus = Press.Refused
        assertEquals(Press.Refused, dictation.tap())
        focus = Press.NotSent
        assertEquals(Press.NotSent, dictation.tap())
        assertEquals(listOf("focusPrompt", "focusPrompt"), calls)
        assertFalse(dictation.view.value.active)
    }

    @Test
    fun `a tap while listening stops, and schedules the end timeout - no second focus`() {
        dictation.tap()
        calls.clear()
        assertEquals(Press.Sent, dictation.tap())
        assertEquals(listOf("stop audio"), calls)
        assertEquals(DictationController.END_TIMEOUT_MS, scheduled.single().first)
        scheduled.single().second()
        assertTrue("destroy" in calls, "the timeout releases a recognizer that never ended")
    }

    @Test
    fun `back to back - the first stop's timer, firing during the second stop, loses none of the second's words`() {
        dictation.tap()
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.End)
        dictation.tap()
        dictation.tap()
        assertEquals(2, scheduled.size)
        calls.clear()
        scheduled[0].second() // the first dictation's 8 s timer fires while the second is finishing
        assertTrue(dictation.view.value.finishing)
        assertFalse("destroy" in calls, "the second recognizer is kept for its last segment")
        port.onEvent?.invoke(RecognizerEvent.Segment("quick fix"))
        port.onEvent?.invoke(RecognizerEvent.End)
        assertTrue(calls.contains("deliver 10"), "the correction still types")
        scheduled[1].second() // and the second's own timer, after its end, does nothing
    }

    @Test
    fun `a tap while the last segments still type is refused`() {
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.Segment("still typing"))
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.End)
        calls.clear()
        assertEquals(Press.Refused, dictation.tap())
        assertEquals(emptyList(), calls)
        runs.single()(TextResult.Typed(13))
        assertEquals(Press.Sent, dictation.tap(), "idle again: a new dictation")
    }

    @Test
    fun `without the microphone a tap asks for it and sends nothing, and a grant then starts`() {
        granted = false
        assertEquals(Press.NotSent, dictation.tap())
        assertEquals(listOf("ask mic"), calls)
        dictation.onMicResult(true)
        assertEquals(listOf("ask mic", "focusPrompt", "listen"), calls)
    }

    @Test
    fun `a denial names it on the strip, and so does a tap with no screen to ask from`() {
        granted = false
        dictation.tap()
        dictation.onMicResult(false)
        canAsk = false
        dictation.tap()
        assertEquals(listOf(DictationController.MIC_NEEDED, DictationController.MIC_NEEDED), notices)
        assertFalse(calls.contains("focusPrompt"))
    }

    @Test
    fun `leaving stops a listening dictation, and does nothing when idle`() {
        dictation.leave()
        assertEquals(emptyList(), calls)
        dictation.tap()
        dictation.leave()
        assertTrue(dictation.view.value.finishing)
        assertEquals(1, scheduled.size)
    }

    @Test
    fun `the link going down ends a dictation at once, and the untyped words stay to be shown`() {
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.Segment("first part"))
        port.onEvent?.invoke(RecognizerEvent.Segment("second part"))
        dictation.linkUsable(false)
        assertTrue("destroy" in calls)
        runs.single()(TextResult.Dropped(7, 11)) // " first " went out (the joining space counts)
        assertEquals("part second part", dictation.view.value.unsent)
        assertFalse(dictation.view.value.active)
        assertEquals(1, runs.size, "nothing more typed, nothing retried")
    }

    @Test
    fun `the link coming up, or going down while idle, does nothing`() {
        dictation.linkUsable(true)
        dictation.linkUsable(false)
        assertEquals(emptyList(), calls)
        assertFalse(dictation.view.value.active)
    }

    @Test
    fun `stopAndSend while listening stops, schedules the end timeout, and sends at the clean end (M4 WP9)`() {
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.Segment("words"))
        var sends = 0
        calls.clear()
        assertEquals(Press.Sent, dictation.stopAndSend { sends++ })
        assertTrue("stop audio" in calls)
        assertEquals(DictationController.END_TIMEOUT_MS, scheduled.single().first)
        port.onEvent?.invoke(RecognizerEvent.End)
        runs.single()(TextResult.Typed(6))
        assertEquals(1, sends)
    }

    @Test
    fun `stopAndSend after a tap stop schedules no second timeout, and is refused while idle`() {
        var sends = 0
        assertEquals(Press.Refused, dictation.stopAndSend { sends++ }, "idle: nothing to arm")
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.Segment("words"))
        dictation.tap()
        assertEquals(Press.Sent, dictation.stopAndSend { sends++ })
        assertEquals(1, scheduled.size)
        port.onEvent?.invoke(RecognizerEvent.End)
        runs.single()(TextResult.Typed(6))
        assertEquals(1, sends)
    }

    @Test
    fun `a tap while the send is armed cancels it instead of being refused`() {
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.Segment("words"))
        var sends = 0
        dictation.stopAndSend { sends++ }
        assertEquals(Press.Sent, dictation.tap())
        assertEquals("tap", dictation.view.value.sendCancelled)
        assertEquals(Press.Refused, dictation.tap(), "still typing, nothing armed: refused as before")
        port.onEvent?.invoke(RecognizerEvent.End)
        runs.single()(TextResult.Typed(6))
        assertEquals(0, sends)
    }

    @Test
    fun `leaving with the send armed cancels it, and the end timeout firing later sends nothing`() {
        dictation.tap()
        var sends = 0
        dictation.stopAndSend { sends++ }
        dictation.leave()
        assertEquals("left", dictation.view.value.sendCancelled)
        scheduled.single().second()
        assertEquals(0, sends)
    }

    private fun stubActions(): ClaudeskActions =
        object : ClaudeskActions {
            override fun focusWorkspace(n: Int) = Press.Sent

            override fun newWorkspace() = Press.Sent

            override fun focusPrompt() = Press.Sent

            override fun deliverText(
                text: String,
                onResult: (TextResult) -> Unit,
            ) = onResult(TextResult.Typed(text.length))

            override fun sendPrompt() = Press.Sent

            override fun showDocs() = Press.Sent

            override fun typeToken(token: Token) = Press.Sent

            override fun arrow(dir: Arrow) = Press.Sent

            override fun enter() = Press.Sent

            override fun escape() = Press.Sent

            override fun focusClaudesk() = Press.Sent

            override fun runCommand(
                command: com.claudesk.companion.link.Command,
                on: String?,
            ) = Press.NotSent

            override fun phrase(phrase: Phrase) = Press.NotSent

            override fun scrollSession(panel: com.claudesk.companion.link.ScrollPanel): ScrollSession = ScrollSession.None
        }
}
