package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkProtocolTest {
    private fun lines(name: String): List<String> =
        requireNotNull(javaClass.getResource("/link/$name")) { "missing test resource $name" }
            .readText()
            .lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }

    private val inbound by lazy { lines("claudesk-inbound.jsonl").map(LinkProtocol::decode) }

    // ---------- decode: every Claudesk -> phone message, from lines captured from the stand-in ----------

    @Test
    fun `every captured line decodes to a known message, none malformed or unknown`() {
        assertEquals(24, inbound.size)
        inbound.forEach { assertTrue(it !is Inbound.Malformed && it !is Inbound.Unknown, "decoded as $it") }
    }

    @Test
    fun `hello with lan`() {
        val h = inbound.filterIsInstance<Inbound.Hello>()
        assertEquals(Inbound.Hello(protocol = 1, claudeskVersion = "0.0.0-stand-in", identity = "dev", lan = "192.0.2.10:47830"), h[0])
        assertNull(h[1].lan, "a hello without lan (Claudesk's network not trusted)")
        assertNull(LinkProtocol.checkHello(h[0]))
    }

    @Test
    fun `a slot of null from the 10th tile on keeps the item and the whole snapshot`() {
        // Claudesk M21 WP3 as built: slot is 1–9, then null (inbox 2026-12-19-claudesk-m21-dev-build-reachable.md).
        val items =
            (1..11).joinToString(",") { i ->
                val slot = if (i <= 9) "$i" else "null"
                """{"slot":$slot,"workspace_id":"ws-$i","name":"w$i","display_state":"idle","remote":false,"agent":"claude","commands":["clear"]}"""
            }
        val w = LinkProtocol.decode("""{"type":"workspaces","items":[$items]}""")
        assertTrue(w is Inbound.Workspaces, "not Malformed: $w")
        assertEquals(11, w.items.size)
        assertEquals((1..9).toList() + listOf(null, null), w.items.map { it.slot })
        assertEquals("ws-11", w.items.last().workspaceId)
    }

    @Test
    fun `workspaces items in filmstrip order with every field`() {
        val w = inbound.filterIsInstance<Inbound.Workspaces>().single()
        assertEquals(listOf(1, 2, 3), w.items.map { it.slot })
        assertEquals(listOf("ws-1", "ws-2", "ws-3"), w.items.map { it.workspaceId })
        assertEquals(listOf("alpha", "beta", "gamma"), w.items.map { it.name })
        assertEquals(listOf(DisplayState.Idle, DisplayState.Running, DisplayState.Idle), w.items.map { it.displayState })
        assertEquals(setOf(Command.Clear, Command.SessionRestore), w.items[0].commands)
        assertEquals(setOf(Command.Clear), w.items[1].commands)
        assertEquals(emptySet(), w.items[2].commands, "an agy workspace with commands: []")
        assertEquals("agy", w.items[2].agent)
    }

    @Test
    fun `focus, status, ping and pong`() {
        assertEquals(
            Inbound.Focus(claudeskActive = true, workspaceId = "ws-1", panel = Panel.Terminal),
            inbound.filterIsInstance<Inbound.Focus>().single(),
        )
        assertEquals(Inbound.Status("ws-2", DisplayState.AwaitingInput, null), inbound.filterIsInstance<Inbound.Status>().single())
        assertTrue(Inbound.Ping in inbound)
        assertTrue(Inbound.Pong in inbound)
    }

    @Test
    fun `results - ok, every error code the stand-in can earn, and a null req_id`() {
        val r = inbound.filterIsInstance<Inbound.Result>()
        assertTrue(r.filter { it.ok }.all { it.error == null })
        val codes = r.mapNotNull { it.error?.code }.toSet()
        assertEquals(
            setOf(
                ErrorCode.UnknownWorkspace,
                ErrorCode.SurfaceAbsent,
                ErrorCode.BadRequest,
                ErrorCode.Internal,
                ErrorCode.Timeout,
                ErrorCode.TooLarge,
            ),
            codes,
        )
        val bad = r.single { it.error?.code == ErrorCode.BadRequest }
        assertNull(bad.reqId, "a malformed line is answered with req_id null")
        assertEquals("That workspace isn't open in Claudesk.", r.single { it.error?.code == ErrorCode.UnknownWorkspace }.error?.message)
    }

    @Test
    fun `the remaining error codes and an unknown one`() {
        for (c in listOf("pairing_declined", "not_in_pairing_mode", "waiting_for_answer")) {
            val r = LinkProtocol.decode("""{"type":"result","req_id":"r1","ok":false,"error":{"code":"$c","message":"m"}}""")
            assertEquals(c, assertIs<Inbound.Result>(r).error?.code?.wire)
        }
        val r = LinkProtocol.decode("""{"type":"result","req_id":"r1","ok":false,"error":{"code":"rate_limited","message":"Slow down."}}""")
        assertEquals(LinkError(ErrorCode.Other, "Slow down."), assertIs<Inbound.Result>(r).error)
        assertEquals(ErrorCode.Other, ErrorCode.of("other"), "the wire can't name Other itself")
    }

    @Test
    fun `remote_session - on, failed, and without its words or ID`() {
        val on = LinkProtocol.decode("""{"type":"remote_session","req_id":"r4","workspace_id":"ws-1","state":"on","session_id":"cse_A1"}""")
        assertEquals(Inbound.RemoteSession.On("r4", "ws-1", "cse_A1"), on)
        assertTrue("cse_A1" !in on.toString(), "the ID is never printed")
        assertEquals(
            Inbound.RemoteSession.Failed("r4", "ws-1", "No."),
            LinkProtocol.decode("""{"type":"remote_session","req_id":"r4","workspace_id":"ws-1","state":"failed","message":"No."}"""),
        )
        assertEquals(
            Inbound.RemoteSession.Failed("r4", "ws-1", ""),
            LinkProtocol.decode("""{"type":"remote_session","req_id":"r4","workspace_id":"ws-1","state":"failed"}"""),
        )
        assertEquals(
            Inbound.RemoteSession.On("r4", "ws-1", ""),
            LinkProtocol.decode("""{"type":"remote_session","req_id":"r4","workspace_id":"ws-1","state":"on"}"""),
        )
    }

    @Test
    fun `remote_session without a req_id or a workspace, or with an unknown state is malformed`() {
        for (l in listOf(
            """{"type":"remote_session","req_id":"r4","state":"on","session_id":"cse_A1"}""",
            """{"type":"remote_session","req_id":"r4","workspace_id":"ws-1","state":"maybe"}""",
            """{"type":"remote_session","req_id":"r4","workspace_id":"ws-1"}""",
            """{"type":"remote_session","workspace_id":"ws-1","state":"on","session_id":"cse_A1"}""",
        )) {
            assertEquals(Inbound.Malformed, LinkProtocol.decode(l), l)
        }
    }

    @Test
    fun `a session ID is letters and digits after its prefix, and nothing else`() {
        for (s in listOf("cse_A1", "session_A1")) assertTrue(LinkProtocol.isSessionId(s), s)
        for (s in listOf("", "foo_1", "cse_", "cse_a/b", "cse_a\n", " cse_a", "cse_a?x=1", "cse_é", "xcse_a")) {
            assertTrue(!LinkProtocol.isSessionId(s), s)
        }
    }

    @Test
    fun `a numeric req_id reads as its text`() {
        assertEquals("7", assertIs<Inbound.Result>(LinkProtocol.decode("""{"type":"result","req_id":7,"ok":true}""")).reqId)
    }

    // ---------- tolerance: unknown fields and types are ignored, bad lines are Malformed ----------

    @Test
    fun `unknown fields are ignored`() {
        val h =
            LinkProtocol.decode(
                """{"type":"hello","protocol":1,"claudesk_version":"9.9","identity":"prod","new_field":{"x":[1]},"lan":""}""",
            )
        assertEquals(Inbound.Hello(1, "9.9", "prod", null), h, "an empty lan reads as absent")
        val w =
            LinkProtocol.decode(
                """{"type":"workspaces","items":[{"slot":1,"workspace_id":"ws-1","name":"a","display_state":"sleeping","remote":false,"agent":"claude","commands":["clear","teleport"],"colour":"red"}]}""",
            )
        val item = assertIs<Inbound.Workspaces>(w).items.single()
        assertEquals(DisplayState.Unknown, item.displayState, "an unknown display_state reads as unknown")
        assertEquals(setOf(Command.Clear), item.commands, "an unknown command is dropped")
        assertEquals(
            Panel.Other,
            assertIs<Inbound.Focus>(LinkProtocol.decode("""{"type":"focus","claudesk_active":false,"panel":"sidebar"}""")).panel,
        )
    }

    @Test
    fun `an unknown type is Unknown, not an error`() {
        assertEquals(Inbound.Unknown("toast"), LinkProtocol.decode("""{"type":"toast","text":"hi"}"""))
    }

    @Test
    fun `malformed lines`() {
        for (l in listOf(
            "",
            "not json",
            "[1,2]",
            "\"hello\"",
            """{"no_type":1}""",
            """{"type":7}""",
            """{"type":"hello"}""", // no protocol
            """{"type":"hello","protocol":"1"}""", // protocol as text
            """{"type":"status","display_state":"idle"}""", // no workspace_id
            """{"type":"workspaces"}""",
            """{"type":"workspaces","items":[{"slot":1}]}""", // item without workspace_id
            """{"type":"workspaces","items":[7]}""",
            """{"type":"result","req_id":"r1","ok":true""", // truncated
        )) {
            assertEquals(Inbound.Malformed, LinkProtocol.decode(l), "line: $l")
        }
    }

    @Test
    fun `the version check refuses any other protocol`() {
        assertEquals(LinkState.Refused(RefuseReason.Protocol), LinkProtocol.checkHello(Inbound.Hello(2, "x", "prod", null)))
        assertEquals(LinkState.Refused(RefuseReason.Protocol), LinkProtocol.checkHello(Inbound.Hello(0, "x", "prod", null)))
    }

    // ---------- encode: byte-compared to golden lines the stand-in accepted ----------

    @Test
    fun `every request encodes byte for byte as the golden lines`() {
        val requests =
            listOf(
                "r1" to Request.FocusWorkspace("ws-2"),
                "r2" to Request.DeliverText("ws-2", "héllo 中文"),
                "r3" to Request.Keys("ws-2", listOf("down", "enter", "1")),
                "r4" to Request.SendPrompt("ws-2"),
                "r5" to Request.RunCommand("ws-1", Command.Clear),
                "r6" to Request.Scroll("ws-1", ScrollPanel.Left, -500),
                "r7" to Request.Activate,
                "r8" to Request.NewWorkspace,
                "r9" to Request.Picker(PickerAction.Down),
                "r10" to Request.Picker(PickerAction.Cancel),
                "r15" to Request.Unpair,
            )
        assertEquals(lines("phone-requests.jsonl"), requests.map { (id, r) -> LinkProtocol.encode(r, id) })
    }

    @Test
    fun `the remaining enum values encode as their wire names`() {
        assertEquals(
            """{"type":"run_command","req_id":"r1","workspace_id":"ws-1","command":"session_restore"}""",
            LinkProtocol.encode(Request.RunCommand("ws-1", Command.SessionRestore), "r1"),
        )
        assertEquals(
            """{"type":"run_command","req_id":"r1","workspace_id":"ws-1","command":"remote_session"}""",
            LinkProtocol.encode(Request.RunCommand("ws-1", Command.RemoteSession), "r1"),
        )
        assertEquals(
            """{"type":"scroll","req_id":"r1","workspace_id":"ws-1","panel":"right","lines":3}""",
            LinkProtocol.encode(Request.Scroll("ws-1", ScrollPanel.Right, 3), "r1"),
        )
        assertEquals(listOf("up", "down", "enter", "cancel"), PickerAction.entries.map { it.wire })
    }

    @Test
    fun `text with quotes, newlines and control characters is escaped into one line`() {
        val line = LinkProtocol.encode(Request.DeliverText("ws-1", "a \"q\"\nb\t\\ \u0001"), "r1")
        assertTrue('\n' !in line, "one line")
        assertEquals("""{"type":"deliver_text","req_id":"r1","workspace_id":"ws-1","text":"a \"q\"\nb\t\\ \u0001"}""", line)
    }

    @Test
    fun `scroll is clamped to plus or minus 500 at encoding`() {
        assertTrue(LinkProtocol.encode(Request.Scroll("ws-1", ScrollPanel.Left, -9999), "r1").endsWith(""""lines":-500}"""))
        assertTrue(LinkProtocol.encode(Request.Scroll("ws-1", ScrollPanel.Left, 501), "r1").endsWith(""""lines":500}"""))
        assertNull(LinkProtocol.check(Request.Scroll("ws-1", ScrollPanel.Left, 9999)), "clamped, not refused")
    }

    @Test
    fun `heartbeat lines are exactly Claudesk's, with no req_id`() {
        assertEquals("""{"type":"ping"}""", LinkProtocol.PING_LINE)
        assertEquals("""{"type":"pong"}""", LinkProtocol.PONG_LINE)
    }

    @Test
    fun `heartbeat lines`() {
        assertEquals(Inbound.Ping, LinkProtocol.decode(LinkProtocol.PING_LINE))
        assertEquals(Inbound.Pong, LinkProtocol.decode(LinkProtocol.PONG_LINE))
    }

    // ---------- limits, checked before sending ----------

    @Test
    fun `keys - 64 entries pass, 65 are too large, empty is a bad request`() {
        assertNull(LinkProtocol.check(Request.Keys("ws-1", List(64) { "up" })))
        assertEquals(ErrorCode.TooLarge, LinkProtocol.check(Request.Keys("ws-1", List(65) { "up" })))
        assertEquals(ErrorCode.BadRequest, LinkProtocol.check(Request.Keys("ws-1", emptyList())))
        assertEquals(ErrorCode.BadRequest, LinkProtocol.check(Request.Keys("ws-1", listOf("up", ""))))
    }

    @Test
    fun `keys - tokens of 8 characters pass, 9 are too large, named keys are not tokens`() {
        assertNull(LinkProtocol.check(Request.Keys("ws-1", listOf("12345678", "backspace", "中文中文中文中文"))))
        assertEquals(ErrorCode.TooLarge, LinkProtocol.check(Request.Keys("ws-1", listOf("123456789"))))
        assertEquals(ErrorCode.TooLarge, LinkProtocol.check(Request.Keys("ws-1", listOf("中文中文中文中文中"))))
        assertNull(LinkProtocol.check(Request.Keys("ws-1", listOf("😀😀😀😀😀😀😀😀"))), "8 code points (16 UTF-16 units) is 8 characters")
    }

    @Test
    fun `deliver_text - 16 KiB of UTF-8 bytes pass, one more is too large`() {
        assertNull(LinkProtocol.check(Request.DeliverText("ws-1", "a".repeat(16_384))))
        assertEquals(ErrorCode.TooLarge, LinkProtocol.check(Request.DeliverText("ws-1", "a".repeat(16_385))))
        assertNull(LinkProtocol.check(Request.DeliverText("ws-1", "中".repeat(5_461))), "16 383 bytes")
        assertEquals(ErrorCode.TooLarge, LinkProtocol.check(Request.DeliverText("ws-1", "中".repeat(5_462))), "16 386 bytes")
        assertNull(LinkProtocol.check(Request.DeliverText("ws-1", "")), "empty is a no-op success at Claudesk")
    }

    @Test
    fun `a DeliverText never prints its text`() {
        val s = Request.DeliverText("ws-1", "secret words").toString()
        assertTrue("secret" !in s, s)
        assertTrue("bytes=12" in s, s)
    }
}
