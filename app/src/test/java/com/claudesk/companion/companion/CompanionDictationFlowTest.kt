package com.claudesk.companion.companion

import com.claudesk.companion.link.ClaudeskView
import com.claudesk.companion.link.DisplayState
import com.claudesk.companion.link.ErrorCode
import com.claudesk.companion.link.Inbound
import com.claudesk.companion.link.Leg
import com.claudesk.companion.link.LinkError
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.Panel
import com.claudesk.companion.link.Request
import com.claudesk.companion.link.WorkspaceItem
import com.claudesk.companion.speech.DictationLanguage
import com.claudesk.companion.speech.DictationSession
import com.claudesk.companion.speech.LanguageModels
import com.claudesk.companion.speech.RecognizerEvent
import com.claudesk.companion.speech.RecognizerPort
import com.claudesk.companion.speech.TextSink
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Dictate/Send key end to end on the JVM (M4 WP5; over the link since M5 WP8): the real [CompanionController],
 * [DictationController], [DictationSession] and [LinkClaudeskActions], with only the link and the recognizer faked.
 */
class CompanionDictationFlowTest {
    private val link =
        object : LinkPort {
            override val state = MutableStateFlow<LinkState>(LinkState.Up(Leg.Tailnet))
            override val view = MutableStateFlow(view("ws-1", Panel.Terminal))
            val sent = mutableListOf<Request>()
            val pending = ArrayDeque<(LinkHub.RequestResult) -> Unit>()

            override fun request(
                request: Request,
                onReqId: (String) -> Unit,
                onResult: (LinkHub.RequestResult) -> Unit,
            ) {
                sent += request
                onReqId("r${sent.size}")
                pending.addLast(onResult)
            }
        }
    private val logged = mutableListOf<String>()
    private val counted = mutableListOf<String>()
    private val timers = mutableListOf<() -> Unit>()

    private val port =
        object : RecognizerPort {
            var onEvent: ((RecognizerEvent) -> Unit)? = null
            var destroyed = 0

            override fun start(
                language: DictationLanguage,
                onEvent: (RecognizerEvent) -> Unit,
            ) {
                this.onEvent = onEvent
            }

            override fun stop() = Unit

            override fun destroy() {
                destroyed++
            }

            fun say(t: String) = onEvent?.invoke(RecognizerEvent.Segment(t))

            fun end() = onEvent?.invoke(RecognizerEvent.End)
        }

    private val actions = LinkClaudeskActions(NoSessionOpener, NoHandoffTimer, link, log = { logged += it })
    private val session = DictationSession(port, TextSink { ws, t, r -> actions.deliverText(ws, t, r) }, log = { logged += it })
    private val dictation =
        DictationController(
            session,
            pin = { KeyContext.of(link.view.value).dictateTo },
            promptTarget = { KeyContext.of(link.view.value).prompt },
            micGranted = { true },
            askMic = { true },
            notice = {},
            schedule = { _, f -> timers += f },
            models = LanguageModels(FakeModels()),
        )
    private val controller =
        CompanionController(
            actions,
            shortcuts = { Press.NotSent },
            log = { logged += it },
            count = { counted += it },
            dictation = dictation,
        )

    private fun view(
        center: String,
        panel: Panel,
    ) = ClaudeskView(
        listOf("ws-1", "ws-2").mapIndexed { i, id -> WorkspaceItem(i + 1, id, id, DisplayState.Idle, false, "claude", emptySet()) },
        Inbound.Focus(false, center, panel),
    )

    /** Claudesk answers the oldest request; text that landed moves the key target to that Prompt, as Claudesk does. */
    private fun answer(r: LinkHub.RequestResult = LinkHub.RequestResult.Ok) {
        val req = link.sent[link.sent.size - link.pending.size]
        if (r == LinkHub.RequestResult.Ok &&
            req is Request.DeliverText &&
            req.workspaceId ==
            link.view.value.focus
                ?.workspaceId
        ) {
            link.view.value = view(req.workspaceId, Panel.Prompt)
        }
        link.pending.removeFirst()(r)
    }

    private fun texts() = link.sent.filterIsInstance<Request.DeliverText>().map { it.text }

    private fun sends() = link.sent.filterIsInstance<Request.SendPrompt>().map { it.workspaceId }

    @Test
    fun `tap, speak, press a token and Return, stop - the segments in order, and nothing sent`() {
        assertEquals(Press.Sent, controller.dictate())
        assertTrue(link.sent.isEmpty(), "starting asks Claudesk for nothing")
        port.say("open the tail scale panel")
        port.say("then check it")
        answer()
        answer()
        controller.press(CompanionKey.Enter)
        answer()
        port.say("next line")
        answer()
        controller.press(CompanionKey.Tok1)
        answer()
        port.say("after a token")
        assertEquals(Press.Sent, controller.dictate(), "the second tap stops")
        port.say("final words")
        port.end()
        answer()
        answer()
        assertEquals(listOf(" open the Tailscale panel", " then check it", "next line", " after a token", " final words"), texts())
        assertTrue(sends().isEmpty())
        assertFalse(session.view.value.active)
        assertEquals(1, port.destroyed)
        assertEquals(listOf("dictate", "enter", "tok1", "dictate"), counted)
    }

    @Test
    fun `the words follow the workspace pinned at the tap when center stage moves, and so does the armed send`() {
        controller.dictate()
        link.view.value = view("ws-2", Panel.Terminal)
        port.say("for the first one")
        controller.swipeSend()
        port.end()
        answer()
        answer()
        assertEquals(
            listOf<Request>(Request.DeliverText("ws-1", " for the first one"), Request.SendPrompt("ws-1")),
            link.sent,
        )
        controller.swipeSend()
        assertEquals("ws-2", sends().last(), "idle again: a swipe sends the prompt at center stage")
    }

    @Test
    fun `after Claudesk confirms a Send the next dictation starts with no space, after a refused one it keeps it`() {
        controller.swipeSend()
        answer()
        controller.dictate()
        port.say("new prompt")
        answer()
        controller.dictate()
        port.end()
        controller.swipeSend()
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, "Nothing was sent.")))
        controller.dictate()
        port.say("more")
        assertEquals(listOf("new prompt", " more"), texts())
    }

    @Test
    fun `swipe while listening - stop, the last words land, then exactly one send`() {
        controller.dictate()
        port.say("first part")
        assertEquals(Press.Sent, controller.swipeSend())
        assertTrue(session.view.value.finishing && session.view.value.sendArmed)
        port.say("final words")
        answer()
        port.end()
        assertTrue(sends().isEmpty(), "the final segment hasn't landed yet")
        answer()
        assertEquals(listOf("ws-1"), sends())
        assertFalse(session.view.value.active)
        assertEquals(listOf("dictate", "dictateSend", "send"), counted)
        assertTrue(logged.indexOf("dictation: idle") < logged.indexOf("dictation: send"))
    }

    @Test
    fun `a drop mid-segment ends it - nothing more goes out, no send, and the words say they may have arrived`() {
        controller.dictate()
        port.say("hello there")
        port.say("waiting words")
        controller.swipeSend()
        link.state.value = LinkState.Off
        answer(LinkHub.RequestResult.Dropped)
        dictation.linkUsable(false)
        val v = session.view.value
        assertEquals("hello there waiting words", v.unsent)
        assertTrue(v.unconfirmed)
        assertEquals("drop", v.sendCancelled)
        assertFalse(v.active)
        link.state.value = LinkState.Up(Leg.Tailnet)
        dictation.linkUsable(true)
        assertEquals(1, link.sent.size, "nothing retried when the link is back")
        controller.dictate()
        assertEquals(null, session.view.value.unsent)
    }

    @Test
    fun `a refusal ends it with Claudesk's words, and the text is known not to have arrived`() {
        controller.dictate()
        port.say("hello")
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.UnknownWorkspace, "That workspace is not open in Claudesk.")))
        assertEquals("hello", session.view.value.unsent)
        assertFalse(session.view.value.unconfirmed)
        assertEquals("That workspace is not open in Claudesk.", actions.notice.value?.text)
        assertEquals(1, port.destroyed)
    }

    @Test
    fun `while dictating, an agent key and New workspace send nothing`() {
        controller.dictate()
        assertEquals(Press.Refused, controller.press(CompanionKey.Agent2))
        assertEquals(Press.Refused, controller.press(CompanionKey.NewWorkspace))
        assertTrue(link.sent.isEmpty())
        controller.dictate()
        port.end()
        assertEquals(Press.Sent, controller.press(CompanionKey.Agent2), "idle again: the agent key works")
    }

    @Test
    fun `a tap cancels an armed send, and the words still land`() {
        controller.dictate()
        port.say("keep this")
        controller.swipeSend()
        assertEquals(Press.Sent, controller.dictate())
        port.end()
        answer()
        assertEquals(listOf(" keep this"), texts())
        assertTrue(sends().isEmpty(), "a tap never sends")
        assertEquals("tap", session.view.value.sendCancelled)
    }

    @Test
    fun `leaving the mode stops listening and cancels the send, and what was said still lands`() {
        controller.dictate()
        controller.swipeSend()
        dictation.leave()
        port.say("said before leaving")
        port.end()
        answer()
        assertEquals(listOf(" said before leaving"), texts())
        assertTrue(sends().isEmpty())
        assertEquals("left", session.view.value.sendCancelled)
    }

    @Test
    fun `the end timeout or a recognizer error cancels the send, and the heard words land`() {
        controller.dictate()
        port.say("heard so far")
        controller.swipeSend()
        timers.single()() // the 8 s end timeout: no End ever came
        answer()
        assertEquals("timeout", session.view.value.sendCancelled)
        controller.dictate()
        port.say("words")
        controller.swipeSend()
        port.onEvent?.invoke(RecognizerEvent.Error("CLIENT"))
        answer()
        assertEquals("error", session.view.value.sendCancelled)
        assertEquals(2, texts().size)
        assertTrue(sends().isEmpty(), "a possibly cut-off prompt is never sent")
    }

    @Test
    fun `punctuated segments go as the recognizer formatted them, and no log line carries a word`() {
        controller.dictate()
        port.say("Check the log cut.")
        port.say(", then run the tests.")
        port.say("Did it pass?")
        repeat(3) { answer() }
        assertEquals(listOf(" Check the logcat.", ", then run the tests.", " Did it pass?"), texts())
        assertTrue(logged.any { it.endsWith("fixups=1 marks=1") }, logged.toString())
        assertTrue(logged.none { it.contains("logcat", ignoreCase = true) || "tests" in it })
    }
}
