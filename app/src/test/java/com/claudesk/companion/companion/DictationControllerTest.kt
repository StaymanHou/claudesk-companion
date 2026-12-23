package com.claudesk.companion.companion

import com.claudesk.companion.speech.Delivery
import com.claudesk.companion.speech.DictationLanguage
import com.claudesk.companion.speech.DictationSession
import com.claudesk.companion.speech.LanguageModelPort
import com.claudesk.companion.speech.LanguageModels
import com.claudesk.companion.speech.ModelState
import com.claudesk.companion.speech.RecognizerEvent
import com.claudesk.companion.speech.RecognizerPort
import com.claudesk.companion.speech.TextSink
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DictationControllerTest {
    private val calls = mutableListOf<String>()
    private var center: String? = "ws-1"
    private var promptTarget: String? = "ws-1"
    private val sentTo = mutableListOf<String>()
    private var granted = true
    private var canAsk = true
    private val notices = mutableListOf<String>()
    private val scheduled = mutableListOf<Pair<Long, () -> Unit>>()
    private val runs = mutableListOf<(Delivery) -> Unit>()

    private val port =
        object : RecognizerPort {
            var onEvent: ((RecognizerEvent) -> Unit)? = null

            override fun start(
                language: DictationLanguage,
                onEvent: (RecognizerEvent) -> Unit,
            ) {
                calls += if (language == DictationLanguage.English) "listen" else "listen ${language.label}"
                this.onEvent = onEvent
            }

            override fun stop() {
                calls += "stop audio"
            }

            override fun destroy() {
                calls += "destroy"
            }
        }

    private val session =
        DictationSession(
            port,
            TextSink { ws, t, r ->
                calls += "deliver $ws ${t.length}"
                runs += r
            },
        )

    private val modelPort = FakeModels()
    private val models = LanguageModels(modelPort)
    private val saved = mutableListOf<DictationLanguage>()

    private val dictation =
        DictationController(
            session,
            pin = { center },
            promptTarget = { promptTarget },
            micGranted = { granted },
            askMic = {
                calls += "ask mic"
                canAsk
            },
            notice = { notices += it },
            schedule = { ms, f -> scheduled += ms to f },
            models = models,
            saveLanguage = { saved += it },
        )

    @Test
    fun `a tap pins the center-stage workspace and listens, and the words go there wherever center stage moves`() {
        assertEquals(Press.Sent, dictation.tap())
        assertEquals(listOf("listen"), calls)
        assertTrue(dictation.view.value.listening)
        center = "ws-2"
        port.onEvent?.invoke(RecognizerEvent.Segment("words"))
        assertEquals("deliver ws-1 6", calls.last())
    }

    @Test
    fun `with no workspace to dictate into, nothing listens`() {
        center = null
        assertEquals(Press.NotSent, dictation.tap())
        assertEquals(emptyList(), calls)
        assertFalse(dictation.view.value.active)
    }

    @Test
    fun `a key counts for the spacing only when it landed in a Prompt`() {
        dictation.noteNewline()
        promptTarget = null // the terminal has the keys now
        dictation.noteTyped()
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.Segment("words"))
        assertEquals("deliver ws-1 5", calls.last(), "no joining space: the Prompt still ends in the newline")
    }

    @Test
    fun `a tap while listening stops, and schedules the end timeout - nothing else`() {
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
        assertTrue(calls.contains("deliver ws-1 10"), "the correction still types")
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
        runs.single()(Delivery.Delivered)
        assertEquals(Press.Sent, dictation.tap(), "idle again: a new dictation")
    }

    @Test
    fun `without the microphone a tap asks for it and sends nothing, and a grant then starts`() {
        granted = false
        assertEquals(Press.NotSent, dictation.tap())
        assertEquals(listOf("ask mic"), calls)
        dictation.onMicResult(true)
        assertEquals(listOf("ask mic", "listen"), calls)
    }

    @Test
    fun `a denial names it on the strip, and so does a tap with no screen to ask from`() {
        granted = false
        dictation.tap()
        dictation.onMicResult(false)
        canAsk = false
        dictation.tap()
        assertEquals(listOf(DictationController.MIC_NEEDED, DictationController.MIC_NEEDED), notices)
        assertFalse(calls.contains("listen"))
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
        runs.single()(Delivery.Unconfirmed)
        assertEquals("first part second part", dictation.view.value.unsent)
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
        calls.clear()
        assertEquals(Press.Sent, dictation.stopAndSend { sentTo += it })
        assertTrue("stop audio" in calls)
        assertEquals(DictationController.END_TIMEOUT_MS, scheduled.single().first)
        port.onEvent?.invoke(RecognizerEvent.End)
        runs.single()(Delivery.Delivered)
        assertEquals(listOf("ws-1"), sentTo)
    }

    @Test
    fun `stopAndSend after a tap stop schedules no second timeout, and is refused while idle`() {
        assertEquals(Press.Refused, dictation.stopAndSend { sentTo += it }, "idle: nothing to arm")
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.Segment("words"))
        dictation.tap()
        assertEquals(Press.Sent, dictation.stopAndSend { sentTo += it })
        assertEquals(1, scheduled.size)
        port.onEvent?.invoke(RecognizerEvent.End)
        runs.single()(Delivery.Delivered)
        assertEquals(listOf("ws-1"), sentTo)
    }

    @Test
    fun `a tap while the send is armed cancels it instead of being refused`() {
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.Segment("words"))
        dictation.stopAndSend { sentTo += it }
        assertEquals(Press.Sent, dictation.tap())
        assertEquals("tap", dictation.view.value.sendCancelled)
        assertEquals(Press.Refused, dictation.tap(), "still typing, nothing armed: refused as before")
        port.onEvent?.invoke(RecognizerEvent.End)
        runs.single()(Delivery.Delivered)
        assertEquals(emptyList(), sentTo)
    }

    @Test
    fun `leaving with the send armed cancels it, and the end timeout firing later sends nothing`() {
        dictation.tap()
        dictation.stopAndSend { sentTo += it }
        dictation.leave()
        assertEquals("left", dictation.view.value.sendCancelled)
        scheduled.single().second()
        assertEquals(emptyList(), sentTo)
    }

    // ---------- M5 WP8: the language ----------

    @Test
    fun `a switch while idle saves the language, looks for its model, and starts nothing`() {
        assertEquals(Press.Sent, dictation.switchLanguage())
        assertEquals(DictationLanguage.Chinese, dictation.voice.value.language)
        assertEquals(ModelState.Checking, dictation.voice.value.model)
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Installed)
        assertEquals(emptyList(), calls, "the model being there never starts a dictation")
        dictation.tap()
        assertEquals(listOf("listen 中文"), calls)
        dictation.tap()
        port.onEvent?.invoke(RecognizerEvent.End)
        dictation.switchLanguage()
        assertEquals(listOf(DictationLanguage.Chinese, DictationLanguage.English), saved)
    }

    @Test
    fun `a switch while dictating is refused`() {
        dictation.tap()
        assertEquals(Press.Refused, dictation.switchLanguage())
        assertEquals(DictationLanguage.English, dictation.voice.value.language)
        assertEquals(emptyList(), saved)
    }

    private fun restartedInChinese() =
        DictationController(
            session,
            pin = { center },
            promptTarget = { promptTarget },
            micGranted = { granted },
            askMic = { canAsk },
            notice = { notices += it },
            schedule = { ms, f -> scheduled += ms to f },
            models = models,
            initialLanguage = DictationLanguage.Chinese,
        )

    @Test
    fun `after a restart the saved language is shown, and the first tap looks for its model and then listens`() {
        val d = restartedInChinese()
        assertEquals(DictationLanguage.Chinese, d.voice.value.language)
        assertEquals(Press.Sent, d.tap())
        assertEquals(emptyList(), calls)
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Installed)
        assertEquals(listOf("listen 中文"), calls)
    }

    @Test
    fun `leaving while the model is looked for cancels the start`() {
        val d = restartedInChinese()
        d.tap()
        d.leave()
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Installed)
        assertEquals(emptyList(), calls)
    }

    @Test
    fun `while the model downloads a tap is refused, and its end starts nothing`() {
        val d = restartedInChinese()
        d.tap()
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Downloadable)
        assertEquals(Press.Refused, d.tap())
        modelPort.onDownload?.invoke(LanguageModelPort.Download.Done)
        assertEquals(emptyList(), calls)
        assertEquals(Press.Sent, d.tap())
        assertEquals(listOf("listen 中文"), calls)
    }

    @Test
    fun `a hold and then a tap before the model is found still listens (review MAJOR)`() {
        dictation.switchLanguage()
        assertEquals(Press.Sent, dictation.tap())
        assertEquals(emptyList(), calls)
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Installed)
        assertEquals(listOf("listen 中文"), calls)
    }

    @Test
    fun `the workspace is the one at center stage at the tap, not when the model is found`() {
        val d = restartedInChinese()
        d.tap()
        center = "ws-2"
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Installed)
        port.onEvent?.invoke(RecognizerEvent.Segment("你好"))
        assertEquals("deliver ws-1 2", calls.last())
    }

    @Test
    fun `the link going down while the model is looked for cancels the start`() {
        val d = restartedInChinese()
        d.tap()
        d.linkUsable(false)
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Installed)
        assertEquals(emptyList(), calls)
    }

    @Test
    fun `after a missing-language error, taps look for the model once and the key stops showing the error (review MAJOR)`() {
        val d = restartedInChinese()
        d.tap()
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Installed)
        port.onEvent?.invoke(RecognizerEvent.Error("LANGUAGE_UNAVAILABLE"))
        val before = modelPort.checks
        repeat(3) { d.tap() }
        assertEquals(before + 1, modelPort.checks)
        assertEquals(null, d.view.value.error)
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Downloadable)
        repeat(3) { assertEquals(Press.Refused, d.tap()) }
        assertEquals(before + 1 to 1, modelPort.checks to modelPort.downloads)
    }

    @Test
    fun `a tap is refused where the language isn't supported, and looks again after a failed check`() {
        val d = restartedInChinese()
        d.tap()
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Failed("NO_ANSWER"))
        assertEquals(Press.Sent, d.tap(), "looking again")
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Unsupported)
        assertEquals(Press.Refused, d.tap())
        assertEquals(emptyList(), calls)
        d.switchLanguage()
        assertEquals(Press.Sent, d.tap())
        assertEquals(listOf("listen"), calls, "English still works")
    }

    @Test
    fun `a recognizer that says the language is missing makes the next tap look again`() {
        val d = restartedInChinese()
        d.tap()
        modelPort.onCheck?.invoke(LanguageModelPort.Support.Installed)
        port.onEvent?.invoke(RecognizerEvent.Error("LANGUAGE_UNAVAILABLE"))
        modelPort.onCheck = null
        d.tap()
        assertTrue(modelPort.onCheck != null)
    }
}
