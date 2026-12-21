package com.claudesk.companion.companion

import com.claudesk.companion.hid.TextResult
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
            onResult: (LinkHub.RequestResult) -> Unit,
        ) {
            sent += request
            pending += onResult
        }
    }

    private val link = FakeLink()
    private val actions = LinkClaudeskActions(link)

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

    @Test
    fun `CompanionActions routes the link keys to the link and nothing else to it`() {
        val hidCalls = mutableListOf<String>()
        val hid =
            object : ClaudeskActions {
                fun r(c: String): Press {
                    hidCalls += c
                    return Press.Sent
                }

                override fun focusWorkspace(n: Int) = r("workspace $n")

                override fun newWorkspace() = r("new")

                override fun focusPrompt() = r("focusPrompt")

                override fun deliverText(
                    text: String,
                    onResult: (TextResult) -> Unit,
                ) {
                    r("deliver")
                }

                override fun sendPrompt() = r("send")

                override fun showDocs() = r("docs")

                override fun typeToken(token: Token) = r("token")

                override fun arrow(dir: Arrow) = r("arrow")

                override fun enter() = r("enter")

                override fun escape() = r("escape")

                override fun focusClaudesk() = r("focusClaudesk")

                override fun scrollSession(): ScrollSession = throw UnsupportedOperationException()
            }
        val c = CompanionActions(actions, hid)
        c.focusWorkspace(1)
        c.newWorkspace()
        c.focusClaudesk()
        assertTrue(hidCalls.isEmpty(), "no link key ever falls back to HID: $hidCalls")
        assertEquals(3, link.sent.size)
        link.state.value = LinkState.Off
        assertEquals(Press.NotSent, c.focusWorkspace(1))
        assertTrue(hidCalls.isEmpty(), "link down: still no HID")
        c.typeToken(Token.One)
        c.enter()
        c.sendPrompt()
        c.showDocs()
        c.focusPrompt()
        assertEquals(listOf("token", "enter", "send", "docs", "focusPrompt"), hidCalls, "Phase 2: these stay HID until their WP")
    }
}
