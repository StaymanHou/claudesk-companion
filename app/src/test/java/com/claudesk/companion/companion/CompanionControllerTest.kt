package com.claudesk.companion.companion

import com.claudesk.companion.hid.TextResult
import com.claudesk.companion.speech.DictationView
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CompanionControllerTest {
    private val calls = mutableListOf<String>()
    private var result: Press = Press.Sent
    private val logged = mutableListOf<String>()
    private val counted = mutableListOf<String>()

    private val actions =
        object : ClaudeskActions {
            fun r(call: String): Press {
                calls += call
                return result
            }

            override fun focusWorkspace(n: Int) = r("workspace $n")

            override fun newWorkspace() = r("newWorkspace")

            override fun focusPrompt() = r("focusPrompt")

            override fun sendPrompt() = r("sendPrompt")

            override fun deliverText(
                text: String,
                onResult: (TextResult) -> Unit,
            ) {
                r("deliver ${text.length}")
                onResult(TextResult.Typed(text.length))
            }

            override fun showDocs() = r("showDocs")

            override fun typeToken(token: Token) = r("token ${token.text}")

            override fun arrow(dir: Arrow) = r("arrow $dir")

            override fun enter() = r("enter")

            override fun escape() = r("escape")

            override fun focusClaudesk() = r("focusClaudesk")

            override fun scrollSession(): ScrollSession =
                object : ScrollSession {
                    override fun begin() = r("scroll begin")

                    override fun wheel(notches: Int) {
                        calls += "wheel $notches"
                    }

                    override fun close() {
                        calls += "scroll close"
                    }
                }
        }

    /** Records what the controller tells the Dictate half. */
    private val dictation =
        object : Dictation {
            val notes = mutableListOf<String>()
            var tapResult: Press = Press.Sent
            var armResult: Press = Press.Sent
            var armedSend: (() -> Unit)? = null

            override val view = MutableStateFlow(DictationView())

            override fun tap() = tapResult

            override fun stopAndSend(send: () -> Unit): Press {
                if (armResult.sent) armedSend = send
                return armResult
            }

            override fun onMicResult(granted: Boolean) = Unit

            override fun leave() = Unit

            override fun linkUsable(usable: Boolean) = Unit

            override fun notePromptSent() {
                notes += "sent"
            }

            override fun noteNewline() {
                notes += "newline"
            }

            override fun noteTyped() {
                notes += "typed"
            }
        }

    /** The shortcut row's own path (M5 WP6): never through [actions]. */
    private val shortcuts = ShortcutKeys { s -> actions.r("shortcut $s") }

    private val controller =
        CompanionController(actions, shortcuts = shortcuts, log = { logged += it }, count = { counted += it }, dictation = dictation)

    @Test
    fun `each key calls its action`() {
        for (k in CompanionKey.entries) controller.press(k)
        assertEquals(
            (1..9).map { "workspace $it" } +
                listOf("newWorkspace", "focusClaudesk") +
                listOf("1", "2", "3", "4", "5", "A", "B", "C").map { "token $it" } +
                listOf("enter", "arrow Up", "arrow Down", "arrow Left", "arrow Right", "escape") +
                Shortcut.entries.map { "shortcut $it" },
            calls,
        )
    }

    @Test
    fun `a press logs its key name only, and a refused one says so`() {
        controller.press(CompanionKey.Agent3)
        controller.press(CompanionKey.TokA)
        result = Press.Refused
        controller.press(CompanionKey.Enter)
        result = Press.NotSent
        controller.press(CompanionKey.CmdTab)
        assertEquals(
            listOf("companion key=agent3", "companion key=tokA", "companion key=enter refused", "companion key=cmdTab not-sent"),
            logged,
        )
    }

    @Test
    fun `a hold's repeats send but log once`() {
        controller.press(CompanionKey.Up)
        controller.press(CompanionKey.Up, repeat = true)
        controller.press(CompanionKey.Up, repeat = true)
        assertEquals(3, calls.size)
        assertEquals(listOf("companion key=up"), logged)
    }

    @Test
    fun `the last agent sent is remembered, and a refused one doesn't replace it`() {
        assertEquals(0, controller.lastAgent.value)
        controller.press(CompanionKey.Agent4)
        assertEquals(4, controller.lastAgent.value)
        result = Press.Refused
        controller.press(CompanionKey.Agent7)
        assertEquals(4, controller.lastAgent.value)
        result = Press.Sent
        controller.press(CompanionKey.TokA)
        assertEquals(4, controller.lastAgent.value)
    }

    @Test
    fun `usage names and descriptions are unique, and every description starts with a word the input-safety pin knows`() {
        val keys = CompanionKey.entries
        assertEquals(keys.size, keys.map { it.usageName }.toSet().size)
        assertEquals(keys.size, keys.map { it.description }.toSet().size)
        // The pin's own list, read from the script, so deleting a prefix there fails here (M4 WP3 review).
        val prefixes =
            java.io
                .File("../scripts/check-adb-input-safety.sh")
                .readLines()
                .filter { it.trimStart().startsWith("HID_LABELS") }
                .flatMap { line -> Regex("'([^']*)'").findAll(line).map { it.groupValues[1] } }
        kotlin.test.assertTrue("Workspace " in prefixes && "Dictate" in prefixes, "HID_LABELS read from the script: $prefixes")
        for (k in keys) kotlin.test.assertTrue(prefixes.any { k.description.startsWith(it) }, k.description)
        // The two non-key controls that send: the Dictate/Send key and the scroll strip (CompanionMode.kt).
        for (d in listOf("Dictate", "Scroll strip")) kotlin.test.assertTrue(prefixes.any { d.startsWith(it) }, d)
    }

    @Test
    fun `a Dictate tap goes to the dictation and is logged like a key`() {
        assertEquals(Press.Sent, controller.dictate())
        dictation.tapResult = Press.Refused
        assertEquals(Press.Refused, controller.dictate())
        assertEquals(emptyList(), calls, "the controller itself sends nothing for a Dictate tap")
        assertEquals(listOf("companion key=dictate", "companion key=dictate refused"), logged)
    }

    @Test
    fun `dictation hears where the caret stands - newline after Return, typed after other keys, sent after Send`() {
        controller.press(CompanionKey.Enter)
        controller.press(CompanionKey.Tok1)
        controller.press(CompanionKey.Down)
        controller.press(CompanionKey.Down, repeat = true)
        controller.swipeSend()
        result = Press.Refused
        controller.press(CompanionKey.Enter)
        controller.swipeSend()
        assertEquals(listOf("newline", "typed", "typed", "sent"), dictation.notes, "only presses that went out, a hold once")
    }

    private fun dictating(v: DictationView) {
        dictation.view.value = v
    }

    @Test
    fun `while dictation is active, focus-moving keys are refused and send nothing`() {
        dictating(DictationView(listening = true))
        for (k in CompanionKey.FOCUS_MOVING) assertEquals(Press.Refused, controller.press(k), k.name)
        assertEquals(emptyList(), calls)
        assertTrue(logged.all { it.endsWith(" refused") })
        assertEquals(emptyList(), counted)
        dictating(DictationView(finishing = true))
        assertEquals(Press.Refused, controller.press(CompanionKey.Agent1))
        dictating(DictationView(typing = true))
        assertEquals(Press.Refused, controller.press(CompanionKey.CmdTab))
    }

    @Test
    fun `the focus-moving set is the agent keys, New workspace, cmd-Tab, cmd-Space, Mission Control and Esc`() {
        assertEquals(
            CompanionKey.AGENTS.toSet() +
                setOf(CompanionKey.NewWorkspace, CompanionKey.CmdTab, CompanionKey.CmdSpace, CompanionKey.MissionControl, CompanionKey.Esc),
            CompanionKey.FOCUS_MOVING,
        )
    }

    @Test
    fun `arrows and cmd-C, cmd-V, cmd-Z still send while listening, they act inside the Prompt editor`() {
        dictating(DictationView(listening = true))
        for (k in listOf(CompanionKey.Up, CompanionKey.Left, CompanionKey.CmdC, CompanionKey.CmdV, CompanionKey.CmdZ)) {
            assertEquals(Press.Sent, controller.press(k), k.name)
        }
        assertEquals(5, calls.size)
    }

    @Test
    fun `tokens and Return are refused while a segment types or waits, and send while only listening`() {
        dictating(DictationView(listening = true))
        assertEquals(Press.Sent, controller.press(CompanionKey.Tok1))
        assertEquals(Press.Sent, controller.press(CompanionKey.Enter))
        dictating(DictationView(listening = true, typing = true))
        assertEquals(Press.Refused, controller.press(CompanionKey.TokA))
        dictating(DictationView(listening = true, waiting = 1))
        assertEquals(Press.Refused, controller.press(CompanionKey.Enter))
        assertEquals(listOf("token 1", "enter"), calls)
    }

    @Test
    fun `the screen disables only the focus-moving keys while dictation is active`() {
        for (k in CompanionKey.entries) {
            assertTrue(controller.enabled(k, active = false), k.name)
            assertEquals(k !in CompanionKey.FOCUS_MOVING, controller.enabled(k, active = true), k.name)
        }
    }

    @Test
    fun `a swipe while dictation is active arms stop-then-send and sends nothing yet (M4 WP9)`() {
        for (v in listOf(
            DictationView(listening = true),
            DictationView(finishing = true),
            DictationView(typing = true),
            DictationView(waiting = 2),
        )) {
            dictating(v)
            dictation.armedSend = null
            assertEquals(Press.Sent, controller.swipeSend(), v.toString())
            kotlin.test.assertNotNull(dictation.armedSend, v.toString())
        }
        assertEquals(emptyList(), calls, "no cmd-return, no Docs chord until the last words typed")
        assertEquals(List(4) { "companion key=dictateSend" }, logged)
        assertEquals(List(4) { "dictateSend" }, counted)
    }

    @Test
    fun `the armed send, when the dictation runs it, is cmd return then Docs, counted as send, and resets the spacing`() {
        dictating(DictationView(listening = true))
        controller.swipeSend()
        dictating(DictationView())
        checkNotNull(dictation.armedSend)()
        assertEquals(listOf("sendPrompt", "showDocs"), calls)
        assertEquals(listOf("companion key=dictateSend", "companion key=send"), logged)
        assertEquals(listOf("dictateSend", "send"), counted)
        assertEquals(listOf("sent"), dictation.notes)
    }

    @Test
    fun `an armed send whose cmd return doesn't go out sends no Docs chord and counts nothing`() {
        dictating(DictationView(listening = true))
        controller.swipeSend()
        result = Press.NotSent
        checkNotNull(dictation.armedSend)()
        assertEquals(listOf("sendPrompt"), calls)
        assertEquals("companion key=send not-sent", logged.last())
        assertEquals(listOf("dictateSend"), counted)
    }

    @Test
    fun `a swipe the dictation can't arm (dropped, failed) is refused and not counted`() {
        dictating(DictationView(typing = true))
        dictation.armResult = Press.Refused
        assertEquals(Press.Refused, controller.swipeSend())
        assertEquals(listOf("companion key=dictateSend refused"), logged)
        assertEquals(emptyList(), counted)
        assertEquals(emptyList(), calls)
    }

    @Test
    fun `an idle swipe still sends at once, never through the dictation`() {
        dictating(DictationView(sendCancelled = "tap"))
        assertEquals(Press.Sent, controller.swipeSend())
        assertEquals(null, dictation.armedSend)
        assertEquals(listOf("sendPrompt", "showDocs"), calls)
    }

    @Test
    fun `a swipe past the threshold sends cmd return and logs send, a short one sends nothing`() {
        assertEquals(Press.Sent, controller.swipeSend())
        controller.swipeShort()
        result = Press.Refused
        assertEquals(Press.Refused, controller.swipeSend())
        assertEquals(listOf("sendPrompt", "showDocs", "sendPrompt"), calls, "Docs follows a sent prompt only")
        assertEquals(listOf("companion key=send", "companion key=sendShort", "companion key=send refused"), logged)
    }

    @Test
    fun `a scroll gesture homes first and logs once, and a refused one returns no session`() {
        val s = controller.beginScroll()
        kotlin.test.assertNotNull(s)
        s.wheel(2)
        s.close()
        result = Press.Refused
        kotlin.test.assertNull(controller.beginScroll())
        assertEquals(listOf("scroll begin", "wheel 2", "scroll close", "scroll begin"), calls)
        assertEquals(listOf("companion key=scroll", "companion key=scroll refused"), logged)
    }

    @Test
    fun `the usage record counts a press that went out, never a refused or unsent one`() {
        controller.press(CompanionKey.Agent2)
        controller.press(CompanionKey.Agent2)
        controller.press(CompanionKey.TokA)
        result = Press.Refused
        controller.press(CompanionKey.Agent2)
        result = Press.NotSent
        controller.press(CompanionKey.Esc)
        assertEquals(listOf("agent2", "agent2", "tokA"), counted)
    }

    @Test
    fun `a held arrow counts once`() {
        controller.press(CompanionKey.Down)
        repeat(5) { controller.press(CompanionKey.Down, repeat = true) }
        assertEquals(listOf("down"), counted)
    }

    @Test
    fun `send, sendShort and dictate are counted, the Docs chord isn't a key of its own, refusals aren't`() {
        controller.swipeSend()
        controller.swipeShort()
        controller.dictate()
        result = Press.Refused
        dictation.tapResult = Press.NotSent
        controller.swipeSend()
        controller.dictate()
        assertEquals(listOf("send", "sendShort", "dictate"), counted)
    }

    @Test
    fun `a scroll gesture counts once, a refused one not at all`() {
        controller.beginScroll()?.apply {
            wheel(3)
            wheel(1)
            close()
        }
        result = Press.Refused
        controller.beginScroll()
        assertEquals(listOf("scroll"), counted)
    }

    @Test
    fun `New workspace logs and counts its name, isn't an agent key, and leaves the last-sent outline alone`() {
        controller.press(CompanionKey.Agent4)
        controller.press(CompanionKey.NewWorkspace)
        assertEquals(listOf("companion key=agent4", "companion key=newWorkspace"), logged)
        assertEquals(listOf("agent4", "newWorkspace"), counted)
        assertEquals(0, CompanionKey.NewWorkspace.workspace)
        assertTrue(CompanionKey.NewWorkspace !in CompanionKey.AGENTS)
        assertEquals(4, controller.lastAgent.value)
    }

    @Test
    fun `New workspace is refused and shown disabled while dictating, so the picker can't take a segment`() {
        dictating(DictationView(listening = true))
        assertEquals(Press.Refused, controller.press(CompanionKey.NewWorkspace))
        assertTrue(calls.isEmpty())
        assertEquals(listOf("companion key=newWorkspace refused"), logged)
        assertTrue(counted.isEmpty())
        assertEquals(false, controller.enabled(CompanionKey.NewWorkspace, active = true))
    }

    @Test
    fun `the tile grid is the nine agent keys then New workspace, two full rows of five`() {
        assertEquals(CompanionKey.AGENTS + CompanionKey.NewWorkspace, CompanionKey.TILES)
        assertEquals(listOf(5, 5), CompanionKey.TILES.chunked(5).map { it.size })
        assertEquals("+", CompanionKey.NewWorkspace.cap)
        assertTrue(CompanionKey.AGENTS.all { it.cap.isEmpty() }, "agent tiles carry no cap")
    }

    @Test
    fun `only the agent tile sent last is outlined, never New workspace`() {
        for (last in 0..9) {
            for (k in CompanionKey.TILES) assertEquals(k.workspace > 0 && k.workspace == last, k.outlinedAsLastSent(last), "$k at $last")
        }
        assertEquals(false, CompanionKey.NewWorkspace.outlinedAsLastSent(0), "no agent sent yet: New workspace isn't outlined")
    }

    @Test
    fun `only the arrows repeat`() {
        assertEquals(
            setOf(CompanionKey.Up, CompanionKey.Down, CompanionKey.Left, CompanionKey.Right),
            CompanionKey.entries.filter { it.repeats }.toSet(),
        )
    }
}
