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
    private val dictation =
        DictationController(actions, session, micGranted = { true }, askMic = { true }, notice = {}, schedule = { _, _ -> })
    private val controller = CompanionController(actions, log = { logged += it }, count = { counted += it }, dictation = dictation)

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
}
