package com.claudesk.companion.companion

import com.claudesk.companion.link.ClaudeskView
import com.claudesk.companion.link.Command
import com.claudesk.companion.link.DisplayState
import com.claudesk.companion.link.ErrorCode
import com.claudesk.companion.link.Inbound
import com.claudesk.companion.link.Leg
import com.claudesk.companion.link.LinkError
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkProtocol
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.Panel
import com.claudesk.companion.link.PickerAction
import com.claudesk.companion.link.Request
import com.claudesk.companion.link.ScrollPanel
import com.claudesk.companion.link.WorkspaceItem
import com.claudesk.companion.speech.Delivery
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** M5 WP6 Phase 2: the tiles, New workspace and Focus Claudesk as link requests, and what a refusal shows. */
class LinkClaudeskActionsTest {
    private fun ws(
        slot: Int?,
        id: String,
        name: String = "name-$id",
    ) = WorkspaceItem(slot, id, name, DisplayState.Idle, false, "claude", emptySet())

    private inner class FakeLink : LinkPort {
        override val state = MutableStateFlow<LinkState>(LinkState.Up(Leg.Tailnet))
        override val view =
            MutableStateFlow(
                ClaudeskView(
                    listOf(ws(1, "ws-1"), ws(2, "ws-7"), ws(3, "ws-3"), ws(null, "ws-10")),
                    Inbound.Focus(true, "ws-7", Panel.Terminal),
                ),
            )
        val sent = mutableListOf<Request>()
        val pending = mutableListOf<(LinkHub.RequestResult) -> Unit>()

        override fun request(
            request: Request,
            onReqId: (String) -> Unit,
            onResult: (LinkHub.RequestResult) -> Unit,
        ) {
            sent += request
            onReqId("r${sent.size}")
            pending += onResult
        }
    }

    private val link = FakeLink()
    private val logged = mutableListOf<String>()
    private val actions = LinkClaudeskActions(NoSessionOpener, NoHandoffTimer, link, log = { logged += it })

    @Test
    fun `tile n sends focus_workspace with the id of the workspace in filmstrip slot n`() {
        assertEquals(Press.Sent, actions.focusWorkspace(2))
        assertEquals(Press.Sent, actions.focusWorkspace(1))
        assertEquals(listOf<Request>(Request.FocusWorkspace("ws-7"), Request.FocusWorkspace("ws-1")), link.sent)
    }

    @Test
    fun `an empty slot, a slot past 9 or slot null sends nothing`() {
        assertEquals(Press.NotSent, actions.focusWorkspace(4))
        assertEquals(Press.NotSent, actions.focusWorkspace(10))
        assertEquals(Press.NotSent, actions.focusWorkspace(0))
        assertTrue(link.sent.isEmpty())
    }

    @Test
    fun `New sends new_workspace and Focus Claudesk sends activate`() {
        assertEquals(Press.Sent, actions.newWorkspace())
        assertEquals(Press.Sent, actions.focusClaudesk())
        assertEquals(listOf(Request.NewWorkspace, Request.Activate), link.sent)
    }

    @Test
    fun `with the link not up every call is NotSent and nothing is sent, never a keystroke`() {
        for (s in listOf(LinkState.Off, LinkState.Connecting, LinkState.NotPaired)) {
            link.state.value = s
            assertEquals(Press.NotSent, actions.focusWorkspace(1), "$s")
            assertEquals(Press.NotSent, actions.newWorkspace(), "$s")
            assertEquals(Press.NotSent, actions.focusClaudesk(), "$s")
        }
        assertTrue(link.sent.isEmpty())
    }

    @Test
    fun `an ok is silent, an error shows Claudesk's own words, the next press clears it`() {
        actions.focusClaudesk()
        link.pending.last()(LinkHub.RequestResult.Ok)
        assertNull(actions.notice.value)
        actions.focusClaudesk()
        val words = "macOS did not bring Claudesk forward (another app is in front, or the Mac is locked). It is open behind."
        link.pending.last()(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, words)))
        assertEquals(words, actions.notice.value?.text)
        actions.newWorkspace()
        assertNull(actions.notice.value, "a new link press clears the old notice")
    }

    @Test
    fun `two equal notices are told apart, and a timeout clears only its own`() {
        actions.focusClaudesk()
        link.pending.last()(LinkHub.RequestResult.TimedOut)
        val first = actions.notice.value
        link.pending.last()(LinkHub.RequestResult.TimedOut)
        val second = actions.notice.value
        assertEquals(first?.text, second?.text)
        assertTrue(first != second, "a new seq, so the screen buzzes again")
        actions.clearNotice(first)
        assertEquals(second, actions.notice.value, "the older notice's timeout doesn't clear the newer one")
        actions.clearNotice(second)
        assertNull(actions.notice.value)
    }

    @Test
    fun `every end has words, with a fallback per code when Claudesk sent none`() {
        assertNull(LinkClaudeskActions.noticeFor(LinkHub.RequestResult.Ok))
        for (c in ErrorCode.entries) {
            val t = LinkClaudeskActions.noticeFor(LinkHub.RequestResult.Error(LinkError(c, " ")))
            assertTrue(!t.isNullOrBlank(), "$c")
        }
        for (r in listOf(
            LinkHub.RequestResult.TimedOut,
            LinkHub.RequestResult.Dropped,
            LinkHub.RequestResult.LinkOff,
            LinkHub.RequestResult.RefusedLocally("too_large"),
        )) {
            assertTrue(!LinkClaudeskActions.noticeFor(r).isNullOrBlank(), "$r")
        }
    }

    // ---------------------------------------------------------------- Phase 3: keys

    private fun keysSent() = link.sent.filterIsInstance<Request.Keys>()

    @Test
    fun `each key goes as keys to the workspace Claudesk has in focus, with protocol v1's names`() {
        actions.typeToken(Token.One)
        link.pending.last()(LinkHub.RequestResult.Ok)
        actions.typeToken(Token.A)
        link.pending.last()(LinkHub.RequestResult.Ok)
        for (d in Arrow.entries) {
            actions.arrow(d)
            link.pending.last()(LinkHub.RequestResult.Ok)
        }
        actions.enter()
        link.pending.last()(LinkHub.RequestResult.Ok)
        actions.escape()
        link.pending.last()(LinkHub.RequestResult.Ok)
        assertEquals(
            listOf("1", "A", "up", "down", "left", "right", "enter", "esc").map { Request.Keys("ws-7", listOf(it)) },
            keysSent(),
        )
        assertTrue(logged.all { it == "companion keys batch n=1" }, "counts only, never a key: $logged")
    }

    @Test
    fun `no workspace in focus, or the link down, sends nothing`() {
        link.view.value = link.view.value.copy(focus = Inbound.Focus(true, null, Panel.Other))
        assertEquals(Press.NotSent, actions.enter())
        link.view.value = link.view.value.copy(focus = Inbound.Focus(true, "ws-1", Panel.Terminal))
        link.state.value = LinkState.Off
        assertEquals(Press.NotSent, actions.typeToken(Token.Two))
        assertTrue(link.sent.isEmpty())
    }

    @Test
    fun `one keys request in flight, the presses meanwhile go next as one batch, in order`() {
        assertEquals(Press.Sent, actions.arrow(Arrow.Down))
        repeat(5) { assertEquals(Press.Sent, actions.arrow(Arrow.Down)) }
        actions.enter()
        assertEquals(1, keysSent().size, "nothing more is sent while one is in flight")
        link.pending.last()(LinkHub.RequestResult.Ok)
        assertEquals(Request.Keys("ws-7", List(5) { "down" } + "enter"), keysSent().last())
        link.pending.last()(LinkHub.RequestResult.Ok)
        assertEquals(2, keysSent().size)
        actions.typeToken(Token.B)
        assertEquals(Request.Keys("ws-7", listOf("B")), keysSent().last(), "idle again: the next press goes at once")
    }

    @Test
    fun `a focus change starts a new batch, a batch holds at most 64, and the queue refuses past 64`() {
        actions.arrow(Arrow.Up) // in flight
        actions.arrow(Arrow.Up)
        link.view.value = link.view.value.copy(focus = Inbound.Focus(true, "ws-1", Panel.Prompt))
        actions.typeToken(Token.A)
        repeat(62) { actions.arrow(Arrow.Up) }
        assertEquals(Press.Refused, actions.arrow(Arrow.Up), "64 queued: the next is refused, never buffered")
        link.pending.last()(LinkHub.RequestResult.Ok)
        assertEquals(Request.Keys("ws-7", listOf("up")), keysSent().last(), "the batch keeps the workspace it was pressed for")
        link.pending.last()(LinkHub.RequestResult.Ok)
        assertEquals(Request.Keys("ws-1", listOf("A") + List(62) { "up" }), keysSent().last())
        assertTrue(keysSent().all { it.keys.size <= LinkClaudeskActions.MAX_KEYS })
    }

    @Test
    fun `a failed keys drops what was queued behind it and says how many`() {
        actions.arrow(Arrow.Down)
        repeat(3) { actions.arrow(Arrow.Down) }
        link.pending.last()(LinkHub.RequestResult.TimedOut)
        assertEquals(1, keysSent().size, "nothing more goes out after an unknown outcome")
        assertEquals("No answer from Claudesk. (3 more keys not sent.)", actions.notice.value?.text)
        assertTrue("companion keys dropped n=3" in logged)
        assertEquals(Press.Sent, actions.arrow(Arrow.Up), "the next press is fresh")
        assertEquals(2, keysSent().size)
    }

    @Test
    fun `a keys callback that never comes can't stick the keys past a drop, and a late one is ignored (review MINOR)`() {
        actions.arrow(Arrow.Down)
        actions.arrow(Arrow.Down) // queued behind it
        val lost = link.pending.last()
        actions.onLinkState(LinkState.Up(Leg.Tailnet))
        assertEquals(1, keysSent().size, "still in flight while the link is up")
        actions.onLinkState(LinkState.Off)
        actions.onLinkState(LinkState.Up(Leg.Tailnet))
        actions.arrow(Arrow.Up)
        assertEquals(Request.Keys("ws-7", listOf("up")), keysSent().last(), "a fresh press goes at once, the old queue is gone")
        lost(LinkHub.RequestResult.Ok)
        actions.arrow(Arrow.Up)
        assertEquals(2, keysSent().size, "the late answer didn't clear the new request")
    }

    private fun show(
        panel: Panel,
        center: String? = "ws-7",
        commands: Set<Command> = Command.entries.toSet(),
    ) {
        val items = if (center == null) emptyList() else listOf(ws(1, "ws-1"), ws(2, center).copy(commands = commands))
        link.view.value = ClaudeskView(items, Inbound.Focus(true, center, panel))
    }

    @Test
    fun `Clear and Restore run on the center-stage workspace, and only a command it offers`() {
        show(Panel.Terminal)
        assertEquals(Press.Sent, actions.runCommand(Command.Clear))
        link.pending.last()(LinkHub.RequestResult.Ok)
        assertEquals(Press.Sent, actions.runCommand(Command.SessionRestore))
        link.pending.last()(LinkHub.RequestResult.Ok)
        val both = listOf<Request>(Request.RunCommand("ws-7", Command.Clear), Request.RunCommand("ws-7", Command.SessionRestore))
        assertEquals(both, link.sent)
        show(Panel.Terminal, commands = setOf(Command.Clear))
        assertEquals(Press.NotSent, actions.runCommand(Command.SessionRestore))
        show(Panel.Picker)
        assertEquals(Press.NotSent, actions.runCommand(Command.Clear), "the picker covers the workspace")
        show(Panel.Other, center = null)
        assertEquals(Press.NotSent, actions.runCommand(Command.Clear))
        assertEquals(both, link.sent)
    }

    @Test
    fun `a phrase goes as tokens Claudesk takes, which join back to it and never press a named key`() {
        for (p in Phrase.entries.map { it.text } + listOf("please continue with the plan", "12345678enter", "up")) {
            val t = LinkClaudeskActions.phraseTokens(p)
            assertEquals(p, t.joinToString(""))
            assertTrue(t.all { it.length in 1..LinkProtocol.MAX_TOKEN_CHARS && it !in LinkProtocol.NAMED_KEYS }, "$t")
        }
        assertEquals(Press.Sent, actions.phrase(Phrase.HandOff))
        assertEquals(listOf(Request.Keys("ws-7", listOf("hand off"))), keysSent(), "one request, no enter")
        assertEquals(listOf("companion keys batch n=1"), logged)
    }

    @Test
    fun `with the picker open the arrows, Return and Esc work it, and nothing goes as keys`() {
        for (c in listOf("ws-7", null)) {
            show(Panel.Picker, center = c)
            link.sent.clear()
            for (p in listOf({ actions.arrow(Arrow.Down) }, { actions.arrow(Arrow.Up) }, { actions.enter() }, { actions.escape() })) {
                assertEquals(Press.Sent, p())
                link.pending.last()(LinkHub.RequestResult.Ok)
            }
            val want = listOf(PickerAction.Down, PickerAction.Up, PickerAction.Enter, PickerAction.Cancel).map { Request.Picker(it) }
            assertEquals<List<Request>>(want, link.sent, "center=$c")
            for (p in listOf({ actions.arrow(Arrow.Left) }, { actions.typeToken(Token.One) }, { actions.phrase(Phrase.Ok) })) {
                assertEquals(Press.NotSent, p())
            }
        }
        assertTrue(keysSent().isEmpty())
    }

    @Test
    fun `keys, picker moves and commands share one ordered queue, and a failure drops what is behind it`() {
        show(Panel.Terminal)
        actions.enter()
        actions.typeToken(Token.One)
        actions.runCommand(Command.Clear)
        actions.typeToken(Token.Two)
        show(Panel.Picker)
        actions.arrow(Arrow.Down)
        assertEquals(1, link.sent.size, "one request in flight")
        repeat(4) { link.pending.last()(LinkHub.RequestResult.Ok) }
        assertEquals(
            listOf(
                Request.Keys("ws-7", listOf("enter")),
                Request.Keys("ws-7", listOf("1")),
                Request.RunCommand("ws-7", Command.Clear),
                Request.Keys("ws-7", listOf("2")),
                Request.Picker(PickerAction.Down),
            ),
            link.sent,
        )
        actions.arrow(Arrow.Down)
        actions.enter()
        link.pending.last()(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, "The picker isn't open.")))
        assertEquals(5, link.sent.size, "nothing after the failure")
        assertEquals("The picker isn't open. (2 more keys not sent.)", actions.notice.value?.text)
    }

    private fun scrolls() = link.sent.filterIsInstance<Request.Scroll>()

    private fun answer(r: LinkHub.RequestResult) = link.pending.last()(r)

    @Test
    fun `a finger moving up scrolls by positive lines, one request at a time, the rest summed into the next`() {
        show(Panel.Terminal)
        val mapper =
            com.claudesk.companion.pointer
                .ScrollMapper()
        val s = actions.scrollSession(ScrollPanel.Left)
        assertEquals(Press.Sent, s.begin())
        assertTrue(link.sent.isEmpty(), "a touch alone sends nothing")
        mapper.drag(0L, 0f, 0f)
        s.scroll(mapper.drag(20_000_000L, 0f, -32f)!!.wheel)
        s.scroll(3)
        s.scroll(-1)
        s.close()
        assertEquals(listOf(Request.Scroll("ws-7", ScrollPanel.Left, 2)), scrolls(), "one in flight")
        answer(LinkHub.RequestResult.Ok)
        answer(LinkHub.RequestResult.Ok)
        assertEquals(listOf(2, 2), scrolls().map { it.lines }, "the lifted finger's rest goes once")
        assertEquals("companion scroll end panel=left steps=3 lines=4", logged.single { "end" in it })
    }

    @Test
    fun `movement that cancels out sends nothing more, and a long one splits at the protocol's clamp`() {
        show(Panel.Terminal)
        val s = actions.scrollSession(ScrollPanel.Right)
        s.begin()
        s.scroll(1)
        s.scroll(4)
        s.scroll(-4)
        answer(LinkHub.RequestResult.Ok)
        assertEquals(listOf(1), scrolls().map { it.lines })
        s.scroll(-700)
        answer(LinkHub.RequestResult.Ok)
        answer(LinkHub.RequestResult.Ok)
        assertEquals(listOf(1, -500, -200), scrolls().map { it.lines })
        assertTrue(scrolls().all { it.panel == ScrollPanel.Right })
    }

    @Test
    fun `at the end of the content the scroll stops without a word, until the finger turns or a new gesture starts`() {
        show(Panel.Terminal)
        val s = actions.scrollSession(ScrollPanel.Right)
        s.begin()
        assertTrue(s.scroll(2) && s.scroll(5))
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, LinkClaudeskActions.NOTHING_TO_SCROLL)))
        assertNull(actions.notice.value, "the end isn't an error")
        assertTrue(!s.scroll(3), "a fling ends here")
        assertEquals(1, scrolls().size, "the remainder is dropped and the same direction is ignored")
        assertTrue(s.scroll(-1))
        assertEquals(-1, scrolls().last().lines, "turning back scrolls again")
        answer(LinkHub.RequestResult.Ok)
        s.close()
        val again = actions.scrollSession(ScrollPanel.Right)
        again.begin()
        again.scroll(1)
        assertEquals(1, scrolls().last().lines)
    }

    @Test
    fun `a late refusal for one panel leaves the other panel's lines and direction alone (review MINOR)`() {
        actions.scrollSession(ScrollPanel.Left).apply { begin() }.scroll(2)
        val right = actions.scrollSession(ScrollPanel.Right)
        right.begin()
        assertTrue(right.scroll(3), "waits behind the left panel's request")
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, LinkClaudeskActions.NOTHING_TO_SCROLL)))
        assertEquals(Request.Scroll("ws-7", ScrollPanel.Right, 3), scrolls().last())
        assertTrue(right.scroll(1), "the left panel's end isn't the right panel's")
    }

    @Test
    fun `a confirmed Clear runs only on the workspace it was armed for (review MINOR)`() {
        val v = link.view.value
        link.view.value = v.copy(workspaces = v.workspaces.map { it.copy(commands = setOf(Command.Clear)) })
        assertEquals(Press.NotSent, actions.runCommand(Command.Clear, on = "ws-1"))
        assertTrue(link.sent.isEmpty())
        assertEquals(Press.Sent, actions.runCommand(Command.Clear, on = "ws-7"))
        assertEquals(listOf<Request>(Request.RunCommand("ws-7", Command.Clear)), link.sent)
    }

    @Test
    fun `any other refusal shows Claudesk's words once for the gesture`() {
        show(Panel.Terminal)
        val s = actions.scrollSession(ScrollPanel.Right)
        s.begin()
        s.scroll(2)
        val words = "The program in that terminal handles its own scrolling; scroll it there."
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, words)))
        val notice = actions.notice.value
        assertEquals(words, notice?.text)
        s.scroll(3)
        assertEquals(notice, actions.notice.value, "no second buzz")
        assertEquals(1, scrolls().size)
    }

    @Test
    fun `a press during a fling drops what hasn't gone out, and a finished gesture's rest still goes`() {
        show(Panel.Terminal)
        val s = actions.scrollSession(ScrollPanel.Left)
        s.begin()
        s.scroll(4)
        s.scroll(30)
        s.stop()
        answer(LinkHub.RequestResult.Ok)
        assertEquals(listOf(4), scrolls().map { it.lines }, "30 lines were waiting")
        assertTrue(!s.scroll(5), "a stopped session scrolls no more")
        s.close()
        assertEquals("companion scroll end panel=left steps=2 lines=34 stopped dropped=30", logged.single { "end" in it })
    }

    @Test
    fun `no scroll with the picker open, no workspace or the link down, and a drop forgets the sum`() {
        show(Panel.Picker)
        assertEquals(Press.NotSent, actions.scrollSession(ScrollPanel.Left).begin())
        show(Panel.Other, center = null)
        assertEquals(Press.NotSent, actions.scrollSession(ScrollPanel.Left).begin())
        show(Panel.Terminal)
        val s = actions.scrollSession(ScrollPanel.Left)
        s.begin()
        s.scroll(1)
        s.scroll(9)
        val late = link.pending.last()
        link.state.value = LinkState.Connecting
        actions.onLinkState(LinkState.Connecting)
        s.scroll(2)
        late(LinkHub.RequestResult.Dropped)
        assertEquals(listOf(1), scrolls().map { it.lines })
        assertEquals(Press.NotSent, actions.scrollSession(ScrollPanel.Left).begin())
    }

    @Test
    fun `a slow scroll never holds a key back`() {
        show(Panel.Terminal)
        val s = actions.scrollSession(ScrollPanel.Left)
        s.begin()
        s.scroll(1)
        actions.enter()
        assertEquals(Request.Keys("ws-7", listOf("enter")), link.sent.last())
    }

    @Test
    fun `keys held after a timeout say so`() {
        actions.enter()
        link.pending.last()(LinkHub.RequestResult.RefusedLocally("held_after_timeout"))
        assertTrue(
            actions.notice.value
                ?.text
                .orEmpty()
                .startsWith("Keys paused"),
        )
    }

    // ---------- M5 WP8: dictated text and Send ----------

    private val ends = mutableListOf<Delivery>()
    private val promptsSent = mutableListOf<String>()

    private fun deliver(
        text: String,
        ws: String = "ws-3",
    ) = actions.deliverText(ws, text) { ends += it }

    @Test
    fun `text goes to the workspace it names, whatever is at center stage, and Send to the one named or center stage`() {
        deliver(" hello")
        answer(LinkHub.RequestResult.Ok)
        assertEquals(Press.Sent, actions.sendPrompt("ws-3") { promptsSent += it })
        assertTrue(promptsSent.isEmpty(), "not until Claudesk says so")
        answer(LinkHub.RequestResult.Ok)
        actions.sendPrompt(null) { promptsSent += it }
        answer(LinkHub.RequestResult.Ok)
        assertEquals(
            listOf<Request>(Request.DeliverText("ws-3", " hello"), Request.SendPrompt("ws-3"), Request.SendPrompt("ws-7")),
            link.sent,
        )
        assertEquals(listOf(Delivery.Delivered), ends)
        assertEquals(listOf("ws-3", "ws-7"), promptsSent)
    }

    private fun withDocs(vararg ids: String) {
        val v = link.view.value
        link.view.value =
            v.copy(workspaces = v.workspaces.map { if (it.workspaceId in ids) it.copy(commands = setOf(Command.ShowDocs)) else it })
    }

    @Test
    fun `a sent prompt is followed by that workspace's Docs tab, once Claudesk confirms it (operator, 2026-12-23)`() {
        withDocs("ws-3")
        actions.sendPrompt("ws-3")
        assertEquals(1, link.sent.size, "not before the ok")
        answer(LinkHub.RequestResult.Ok)
        assertEquals(listOf<Request>(Request.SendPrompt("ws-3"), Request.RunCommand("ws-3", Command.ShowDocs)), link.sent)
        actions.sendPrompt(null) // ws-7, at center stage, has no Docs tab
        answer(LinkHub.RequestResult.Ok)
        assertEquals(Request.SendPrompt("ws-7"), link.sent.last())
    }

    @Test
    fun `a refused Send isn't followed by Docs`() {
        withDocs("ws-7")
        actions.sendPrompt(null)
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, "The Prompt is empty, so nothing was sent.")))
        assertEquals(1, link.sent.size)
    }

    @Test
    fun `a refused Docs tab says nothing and costs no key pressed meanwhile`() {
        withDocs("ws-7")
        actions.sendPrompt(null)
        answer(LinkHub.RequestResult.Ok)
        val docs = link.pending.last()
        actions.typeToken(Token.One)
        actions.typeToken(Token.Two)
        docs(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, "This workspace has no Docs tab right now.")))
        assertNull(actions.notice.value)
        answer(LinkHub.RequestResult.Ok)
        assertEquals(listOf(listOf("1"), listOf("2")), keysSent().map { it.keys })
    }

    @Test
    fun `a token, the text after it and Send leave in that order, one at a time`() {
        actions.typeToken(Token.One)
        deliver("words", "ws-7")
        actions.sendPrompt("ws-7")
        assertEquals(1, link.sent.size)
        answer(LinkHub.RequestResult.Ok)
        assertEquals(2, link.sent.size)
        answer(LinkHub.RequestResult.Ok)
        assertEquals(
            listOf(Request.Keys("ws-7", listOf("1")), Request.DeliverText("ws-7", "words"), Request.SendPrompt("ws-7")),
            link.sent,
        )
    }

    @Test
    fun `a failed key drops the Send behind it but not dictated text`() {
        actions.typeToken(Token.One)
        actions.typeToken(Token.Two)
        deliver("words", "ws-7")
        actions.sendPrompt("ws-7") { promptsSent += it }
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, "No.")))
        assertEquals("No. (1 more key not sent.) The prompt wasn't sent.", actions.notice.value?.text)
        assertEquals(Request.DeliverText("ws-7", "words"), link.sent.last())
        answer(LinkHub.RequestResult.Ok)
        assertEquals(listOf(Delivery.Delivered), ends)
        assertTrue(link.sent.none { it is Request.SendPrompt } && promptsSent.isEmpty())
    }

    @Test
    fun `a failed text drops everything behind it`() {
        deliver("words")
        actions.typeToken(Token.One)
        actions.sendPrompt("ws-3")
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.UnknownWorkspace, "Gone.")))
        assertEquals(listOf(Delivery.NotSent), ends)
        assertEquals(1, link.sent.size)
        assertEquals("Gone. (1 more key not sent.) The prompt wasn't sent.", actions.notice.value?.text)
    }

    @Test
    fun `a refused Send shows why and never says it went`() {
        actions.sendPrompt(null) { promptsSent += it }
        answer(LinkHub.RequestResult.Error(LinkError(ErrorCode.SurfaceAbsent, "The Prompt is empty, so nothing was sent.")))
        assertTrue(promptsSent.isEmpty())
        assertEquals("The Prompt is empty, so nothing was sent.", actions.notice.value?.text)
    }

    @Test
    fun `an unknown outcome means the text may have arrived, a refusal that it didn't`() {
        fun error(c: ErrorCode) = LinkHub.RequestResult.Error(LinkError(c, ""))
        val maybe =
            listOf(LinkHub.RequestResult.TimedOut, LinkHub.RequestResult.Dropped, error(ErrorCode.Timeout), error(ErrorCode.Internal))
        val no =
            listOf(LinkHub.RequestResult.LinkOff, LinkHub.RequestResult.RefusedLocally("too_large")) +
                listOf(ErrorCode.UnknownWorkspace, ErrorCode.SurfaceAbsent, ErrorCode.TooLarge, ErrorCode.BadRequest).map(::error)
        for (r in maybe) assertEquals(Delivery.Unconfirmed, LinkClaudeskActions.deliveryOf(r), "$r")
        for (r in no) assertEquals(Delivery.NotSent, LinkClaudeskActions.deliveryOf(r), "$r")
        assertEquals(Delivery.Delivered, LinkClaudeskActions.deliveryOf(LinkHub.RequestResult.Ok))
    }

    @Test
    fun `text whose answer is lost with the link still ends, once`() {
        deliver("words")
        val lost = link.pending.last()
        actions.onLinkState(LinkState.Off)
        assertEquals(listOf(Delivery.Unconfirmed), ends)
        lost(LinkHub.RequestResult.Ok)
        assertEquals(1, ends.size)
    }

    @Test
    fun `with the link down neither goes out, and no workspace means no Send`() {
        link.view.value = ClaudeskView()
        assertEquals(Press.NotSent, actions.sendPrompt(null))
        link.state.value = LinkState.Off
        assertEquals(Press.NotSent, actions.sendPrompt("ws-7"))
        deliver("words")
        assertEquals(listOf(Delivery.NotSent), ends)
        assertTrue(link.sent.isEmpty())
    }

    @Test
    fun `no log line carries the text`() {
        deliver("zebra crossing")
        answer(LinkHub.RequestResult.TimedOut)
        assertTrue(logged.none { "zebra" in it }, logged.toString())
    }

    // ---------------------------------------------------------------- M6: RC

    private fun offerRc() {
        link.view.value =
            ClaudeskView(
                listOf(WorkspaceItem(1, "ws-1", "a", DisplayState.Idle, false, "claude", setOf(Command.RemoteSession))),
                Inbound.Focus(true, "ws-1", Panel.Terminal),
            )
    }

    @Test
    fun `RC waits its turn behind the keys, one at a time, and its push ends it`() {
        offerRc()
        actions.typeToken(Token.One)
        assertEquals(Press.Sent, actions.runCommand(Command.RemoteSession))
        assertEquals(1, link.sent.size, "queued behind the key")
        assertTrue(actions.handoff.waiting.value)
        assertEquals(Press.Refused, actions.runCommand(Command.RemoteSession))
        link.pending[0](LinkHub.RequestResult.Ok)
        assertEquals(Request.RunCommand("ws-1", Command.RemoteSession), link.sent.last())
        link.pending[1](LinkHub.RequestResult.Ok)
        assertTrue(actions.handoff.waiting.value)
        actions.onRemoteSession(Inbound.RemoteSession.Failed("r1", "ws-1", "Not mine."))
        assertTrue(actions.handoff.waiting.value, "the key's own id isn't RC's")
        actions.onRemoteSession(Inbound.RemoteSession.Failed("r2", "ws-1", "No luck."))
        assertEquals("No luck.", actions.notice.value?.text)
        assertTrue(!actions.handoff.waiting.value)
    }

    @Test
    fun `an open question refuses RC in Claudesk's words, or the phone's`() {
        offerRc()
        actions.runCommand(Command.RemoteSession)
        link.pending.last()(LinkHub.RequestResult.Error(LinkError(ErrorCode.WaitingForAnswer, "")))
        assertEquals("Answer the open question first, then tap RC.", actions.notice.value?.text)
        assertTrue(!actions.handoff.waiting.value)
        actions.runCommand(Command.RemoteSession)
        link.pending.last()(LinkHub.RequestResult.Error(LinkError(ErrorCode.WaitingForAnswer, "Answer it.")))
        assertEquals("Answer it.", actions.notice.value?.text)
    }

    @Test
    fun `an RC dropped behind a failed key, or by the link, doesn't stay waiting`() {
        offerRc()
        actions.typeToken(Token.One)
        actions.runCommand(Command.RemoteSession)
        link.pending[0](LinkHub.RequestResult.TimedOut)
        assertTrue(!actions.handoff.waiting.value)
        assertEquals(1, link.sent.size)
        actions.runCommand(Command.RemoteSession)
        link.pending.last()(LinkHub.RequestResult.Ok)
        link.state.value = LinkState.Off
        actions.onLinkState(LinkState.Off)
        assertTrue(!actions.handoff.waiting.value)
        assertEquals(SessionHandoff.LINK_DOWN, actions.notice.value?.text)
        assertEquals(Press.NotSent, actions.runCommand(Command.RemoteSession))
        assertTrue(!actions.handoff.waiting.value, "a refused press leaves nothing waiting")
    }
}
