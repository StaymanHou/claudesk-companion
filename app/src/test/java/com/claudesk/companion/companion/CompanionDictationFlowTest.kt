package com.claudesk.companion.companion

import com.claudesk.companion.hid.HidDescriptor.MOD_GUI
import com.claudesk.companion.hid.HidDescriptor.MOD_SHIFT
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.SendOutcome
import com.claudesk.companion.hid.TextResult
import com.claudesk.companion.hid.Usage
import com.claudesk.companion.speech.DictationSession
import com.claudesk.companion.speech.RecognizerEvent
import com.claudesk.companion.speech.RecognizerPort
import com.claudesk.companion.speech.TextSink
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Dictate key end to end on the JVM (M4 WP5 Phase 1 codify; the consuming surface is the Companion screen's
 * Dictate/Send key → [CompanionController]): the real controller, [DictationController], [DictationSession] and
 * [HidClaudeskActions], with only the HID queue, the text-run slot and the recognizer faked.
 */
class CompanionDictationFlowTest {
    private val queued = mutableListOf<List<HidItem>>()
    private val runs = mutableListOf<String>()
    private val pending = ArrayDeque<Pair<String, (TextResult) -> Unit>>()
    private val logged = mutableListOf<String>()
    private val counted = mutableListOf<String>()

    private val port =
        object : RecognizerPort {
            var onEvent: ((RecognizerEvent) -> Unit)? = null
            var destroyed = 0

            override fun start(onEvent: (RecognizerEvent) -> Unit) {
                this.onEvent = onEvent
            }

            override fun stop() = Unit

            override fun destroy() {
                destroyed++
            }

            fun say(t: String) = onEvent?.invoke(RecognizerEvent.Segment(t))
        }

    private val actions =
        HidClaudeskActions(
            send = {
                queued += it
                SendOutcome.Queued
            },
            textRun = { t, r ->
                runs += t
                pending.addLast(t to r)
            },
        )
    private val session = DictationSession(port, TextSink { t, r -> actions.deliverText(t, r) }, log = { logged += it })
    private val timers = mutableListOf<() -> Unit>()
    private val dictation =
        DictationController(actions, session, micGranted = { true }, askMic = { true }, notice = {}, schedule = { _, f -> timers += f })
    private val controller =
        CompanionController(
            actions,
            shortcuts = { Press.NotSent },
            log = { logged += it },
            count = { counted += it },
            dictation = dictation,
        )

    private fun typeNext() {
        val (t, r) = pending.removeFirst()
        r(TextResult.Typed(t.length))
    }

    private val focusPrompt = listOf<HidItem>(HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('o')))

    @Test
    fun `tap, speak, type a token and a newline, stop - one cmd-shift-O, then the segments in order, nothing sent`() {
        assertEquals(Press.Sent, controller.dictate())
        assertEquals(listOf(focusPrompt), queued, "the tap sends exactly one cmd-shift-O")
        port.onEvent?.invoke(RecognizerEvent.Ready("ondevice"))

        port.say("open the tail scale panel")
        port.say("then check it")
        typeNext()
        typeNext()
        controller.press(CompanionKey.Enter)
        port.say("next line")
        typeNext()
        controller.press(CompanionKey.Tok1)
        port.say("after a token")
        assertEquals(Press.Sent, controller.dictate(), "the second tap stops")
        port.say("final words")
        port.onEvent?.invoke(RecognizerEvent.End)
        typeNext()
        typeNext()

        assertEquals(
            listOf(" open the Tailscale panel", " then check it", "next line", " after a token", " final words"),
            runs,
        )
        val chords = queued.flatten().filterIsInstance<HidItem.Chord>()
        assertEquals(1, chords.size, "only the one cmd-shift-O: never a cmd-return")
        assertFalse(session.view.value.active)
        assertEquals(1, port.destroyed)
        assertEquals(listOf("dictate", "enter", "tok1", "dictate"), counted)
    }

    @Test
    fun `after the swipe's Send the next dictation starts with no space`() {
        controller.dictate()
        port.say("draft")
        typeNext()
        controller.dictate()
        port.onEvent?.invoke(RecognizerEvent.End)
        assertTrue(controller.swipeSend().sent)
        controller.dictate()
        port.say("new prompt")
        typeNext()
        assertEquals(listOf(" draft", "new prompt"), runs)
        assertEquals(2, queued.count { it == focusPrompt }, "one cmd-shift-O per dictation")
    }

    @Test
    fun `a tap while the final segment still types is refused and sends nothing`() {
        controller.dictate()
        port.say("long segment")
        controller.dictate()
        port.onEvent?.invoke(RecognizerEvent.End)
        val before = queued.size
        assertEquals(Press.Refused, controller.dictate())
        assertEquals(before, queued.size)
        assertTrue("companion key=dictate refused" in logged)
    }

    @Test
    fun `while dictating, an agent key and cmd-Tab send nothing, and arrows still go`() {
        controller.dictate()
        val before = queued.size
        assertEquals(Press.Refused, controller.press(CompanionKey.Agent3))
        assertEquals(Press.Refused, controller.press(CompanionKey.CmdTab))
        assertEquals(before, queued.size, "no chord: the caret stays in the Prompt editor, nothing sent")
        assertEquals(Press.Sent, controller.press(CompanionKey.Left))
        assertFalse(controller.enabled(CompanionKey.Agent3, session.view.value.active))
        controller.dictate()
        port.onEvent?.invoke(RecognizerEvent.End)
        assertTrue(controller.enabled(CompanionKey.Agent3, session.view.value.active))
        assertEquals(Press.Sent, controller.press(CompanionKey.Agent3), "idle again: the agent key works")
    }

    @Test
    fun `a link drop mid-dictation ends it, keeps the untyped words, and the next tap starts fresh with one cmd-shift-O`() {
        controller.dictate()
        port.say("hello there")
        port.say("waiting words")
        controller.dictation.linkUsable(false)
        val (t, r) = pending.removeFirst()
        r(TextResult.Dropped(6, t.length)) // " hello" went out
        assertEquals("there waiting words", session.view.value.unsent)
        assertFalse(session.view.value.active)
        assertEquals(listOf(" hello there"), runs, "nothing typed or retried after the drop")
        controller.dictate()
        assertEquals(null, session.view.value.unsent)
        assertEquals(2, queued.count { it == focusPrompt })
    }

    @Test
    fun `leaving the mode stops listening, and what was already said still types`() {
        controller.dictate()
        controller.dictation.leave()
        assertTrue("dictation: stop reason=left" in logged)
        port.say("said before leaving")
        port.onEvent?.invoke(RecognizerEvent.End)
        typeNext()
        assertEquals(listOf(" said before leaving"), runs)
        assertFalse(session.view.value.active)
    }

    private val sendChords =
        listOf(
            HidItem.Chord(MOD_GUI, Usage.ENTER),
            HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('k')),
        )

    private fun chords() = queued.flatten().filterIsInstance<HidItem.Chord>()

    @Test
    fun `swipe while listening - stop, the last words type, then exactly one cmd-return and Docs (M4 WP9)`() {
        controller.dictate()
        port.say("first part")
        assertEquals(Press.Sent, controller.swipeSend())
        assertTrue(session.view.value.finishing, "the swipe stopped listening")
        assertTrue(session.view.value.sendArmed)
        assertEquals(1, chords().size, "nothing sent yet: only the cmd-shift-O")
        port.say("final words")
        typeNext()
        assertEquals(1, chords().size, "still typing the final words")
        port.onEvent?.invoke(RecognizerEvent.End)
        assertEquals(1, chords().size, "the final segment hasn't typed yet")
        typeNext()
        assertEquals(listOf(" first part", " final words"), runs)
        assertEquals(focusPrompt + sendChords, chords())
        assertFalse(session.view.value.active)
        assertEquals(listOf("dictate", "dictateSend", "send"), counted)
        assertTrue(logged.indexOf("dictation: idle") < logged.indexOf("dictation: send"))
        assertTrue("dictation: stop reason=send" in logged)
    }

    @Test
    fun `swipe after a tap stop, while the last words type - the same single send at the clean end`() {
        controller.dictate()
        port.say("words")
        controller.dictate()
        port.onEvent?.invoke(RecognizerEvent.End)
        assertEquals(Press.Sent, controller.swipeSend())
        typeNext()
        assertEquals(focusPrompt + sendChords, chords())
    }

    @Test
    fun `a link drop after the swipe cancels the send - no cmd-return, the untyped words shown`() {
        controller.dictate()
        port.say("hello there")
        controller.swipeSend()
        port.onEvent?.invoke(RecognizerEvent.End)
        val (t, r) = pending.removeFirst()
        r(TextResult.Dropped(6, t.length))
        assertEquals(focusPrompt, chords(), "no cmd-return after a drop")
        assertEquals("there", session.view.value.unsent)
        assertEquals("drop", session.view.value.sendCancelled)
        assertTrue("dictation: send cancelled reason=drop" in logged)
    }

    @Test
    fun `a tap while the send is armed cancels it, and the words still type`() {
        controller.dictate()
        port.say("keep this")
        controller.swipeSend()
        assertEquals(Press.Sent, controller.dictate(), "the tap cancels the armed send")
        port.onEvent?.invoke(RecognizerEvent.End)
        typeNext()
        assertEquals(listOf(" keep this"), runs)
        assertEquals(focusPrompt, chords(), "a tap never sends")
        assertEquals("tap", session.view.value.sendCancelled)
        assertEquals(Press.Sent, controller.swipeSend(), "idle again: a swipe sends at once")
        assertEquals(focusPrompt + sendChords, chords())
    }

    @Test
    fun `leaving Companion mode with a send armed cancels it`() {
        controller.dictate()
        port.say("words")
        controller.swipeSend()
        controller.dictation.leave()
        port.onEvent?.invoke(RecognizerEvent.End)
        typeNext()
        assertEquals(focusPrompt, chords())
        assertEquals("left", session.view.value.sendCancelled)
    }

    @Test
    fun `the end timeout cancels the send - the heard words type, no cmd-return (operator 2026-12-17)`() {
        controller.dictate()
        port.say("heard so far")
        controller.swipeSend()
        timers.single()() // the 8 s end timeout: no End ever came
        typeNext()
        assertEquals(listOf(" heard so far"), runs, "what was heard still types")
        assertEquals(focusPrompt, chords(), "a possibly cut-off prompt is never sent")
        assertEquals("timeout", session.view.value.sendCancelled)
        assertFalse(session.view.value.active)
        assertEquals(listOf("dictate", "dictateSend"), counted, "no send counted")
    }

    @Test
    fun `a recognizer error after the swipe cancels the send`() {
        controller.dictate()
        port.say("words")
        controller.swipeSend()
        port.onEvent?.invoke(RecognizerEvent.Error("CLIENT"))
        typeNext()
        assertEquals(focusPrompt, chords())
        assertEquals("error", session.view.value.sendCancelled)
    }

    @Test
    fun `punctuated segments type as the recognizer formatted them, a leading comma joining the word before (M4 WP9)`() {
        controller.dictate()
        port.say("Check the log cut.")
        port.say(", then run the tests.")
        port.say("Did it pass?")
        repeat(3) { typeNext() }
        assertEquals(listOf(" Check the logcat.", ", then run the tests.", " Did it pass?"), runs)
        assertTrue(logged.any { it.endsWith("fixups=1 marks=1") }, "marks counted, text never logged: $logged")
        assertTrue(logged.none { it.contains("logcat", ignoreCase = true) })
    }
}
