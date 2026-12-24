package com.claudesk.companion.companion

import com.claudesk.companion.link.ClaudeskView
import com.claudesk.companion.link.Command
import com.claudesk.companion.link.DisplayState
import com.claudesk.companion.link.Inbound
import com.claudesk.companion.link.Panel
import com.claudesk.companion.link.WorkspaceItem
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** M5 WP6 Phase 2 (WBS 6.2): the agent tiles from the link's view. */
class CompanionTilesTest {
    private fun ws(
        slot: Int?,
        id: String,
        state: DisplayState = DisplayState.Idle,
    ) = WorkspaceItem(slot, id, "name-$id", state, false, "claude", emptySet())

    @Test
    fun `nine tiles in filmstrip slot order, whatever order the snapshot lists them in`() {
        val v = ClaudeskView(listOf(ws(3, "c"), ws(1, "a"), ws(2, "b")))
        val t = CompanionTiles.of(v)
        assertEquals(9, t.size)
        assertEquals((1..9).toList(), t.map { it.slot })
        assertEquals(listOf("a", "b", "c", null, null, null, null, null, null), t.map { it.workspaceId })
        assertEquals(listOf("name-a", "name-b", "name-c"), t.take(3).map { it.name })
        assertTrue(t.drop(3).none { it.present }, "slots 4–9 empty")
    }

    @Test
    fun `a workspace from the 10th tile on (slot null) has no tile`() {
        val v = ClaudeskView((1..9).map { ws(it, "w$it") } + ws(null, "w10"))
        assertTrue(CompanionTiles.of(v).none { it.workspaceId == "w10" })
        assertNull(CompanionTiles.idAt(v, 10))
    }

    @Test
    fun `each tile carries its status, and a status push moves the dot`() {
        var v = ClaudeskView(listOf(ws(1, "a", DisplayState.Running), ws(2, "b", DisplayState.AwaitingInput)))
        assertEquals(listOf(DisplayState.Running, DisplayState.AwaitingInput), CompanionTiles.of(v).take(2).map { it.state })
        v = v.apply(Inbound.Status("b", DisplayState.Idle, null))
        assertEquals(DisplayState.Idle, CompanionTiles.of(v)[1].state)
    }

    @Test
    fun `the outline is Claudesk's center stage, and nothing is outlined without a focus`() {
        val ws = listOf(ws(1, "a"), ws(2, "b"))
        assertTrue(CompanionTiles.of(ClaudeskView(ws)).none { it.centerStage })
        val t = CompanionTiles.of(ClaudeskView(ws, Inbound.Focus(false, "b", Panel.Prompt)))
        assertEquals(listOf(false, true), t.take(2).map { it.centerStage })
        assertTrue(CompanionTiles.of(ClaudeskView(ws, Inbound.Focus(true, null, Panel.Other))).none { it.centerStage })
    }

    @Test
    fun `the dot colours are Claudesk's filmstrip palette, with no red`() {
        assertEquals(0xFFD97757, CompanionTiles.dotArgb(DisplayState.Running))
        assertEquals(0xFF6E7681, CompanionTiles.dotArgb(DisplayState.Idle))
        assertEquals(0xFF539BF5, CompanionTiles.dotArgb(DisplayState.AwaitingInput))
        assertEquals(0xFFA371F7, CompanionTiles.dotArgb(DisplayState.BackgroundWork))
        assertEquals(0xFF484F58, CompanionTiles.dotArgb(DisplayState.Unknown))
        for (s in DisplayState.entries) {
            val c = CompanionTiles.dotArgb(s)
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            assertTrue(!(r > 0xC0 && g < 0x60 && b < 0x60), "$s is not a routine red")
        }
    }

    @Test
    fun `the link keys are everything but the shortcut row`() {
        assertEquals(CompanionKey.entries.toSet() - CompanionKey.LINK, (CompanionKey.SHORTCUT_ROW_LAYOUT - CompanionKey.Esc).toSet())
        assertTrue(CompanionKey.Esc in CompanionKey.KEYS, "Esc is a Claudesk key (keys [\"esc\"])")
    }

    @Test
    fun `the key target names the focused workspace and its panel, and Claudesk behind only as information`() {
        val ws = listOf(ws(1, "a"), ws(2, "b"))
        assertNull(KeyTarget.of(ClaudeskView(ws)))
        assertNull(KeyTarget.of(ClaudeskView(ws, Inbound.Focus(true, null, Panel.Other))))
        val t = KeyTarget.of(ClaudeskView(ws, Inbound.Focus(true, "b", Panel.Prompt)))
        assertEquals("prompt → name-b", t?.text, "panel first: a long name is cut, never the panel")
        assertEquals("target-prompt", t?.tag)
        assertEquals(
            "terminal → name-a · Claudesk is behind",
            KeyTarget.of(ClaudeskView(ws, Inbound.Focus(false, "a", Panel.Terminal)))?.text,
        )
        assertEquals("target-picker", KeyTarget.of(ClaudeskView(ws, Inbound.Focus(true, "a", Panel.Picker)))?.tag)
        val alone = KeyTarget.of(ClaudeskView(emptyList(), Inbound.Focus(true, null, Panel.Picker)))
        assertEquals("picker", alone?.text, "the picker with no workspace open")
        assertEquals("target-picker", alone?.tag)
    }
}

/** M5 WP6 Phase 2 codify: the Companion screen's one enable rule (`CompanionController.enabled`, pure). */
class CompanionGateTest {
    private val controller = CompanionController(StubActions(), shortcuts = { Press.NotSent }, log = {})

    private fun ctx(
        commands: Set<Command> = Command.entries.toSet(),
        center: String? = "a",
        panel: Panel = Panel.Terminal,
    ) = KeyContext.of(
        ClaudeskView(
            listOf(WorkspaceItem(1, "a", "a", DisplayState.Idle, false, "claude", commands)),
            Inbound.Focus(true, center, panel),
        ),
    )

    private fun on(
        k: CompanionKey,
        linkUp: Boolean = true,
        hidReady: Boolean = true,
        dictating: Boolean = false,
        ctx: KeyContext = ctx(),
    ) = controller.enabled(k, dictating, linkUp, hidReady, ctx)

    @Test
    fun `link keys follow the link only, never HID readiness`() {
        for (k in CompanionKey.LINK.filter { it.workspace == 0 || it.workspace == 1 }) {
            assertTrue(on(k, linkUp = true, hidReady = false), "$k up on the link, HID down")
            assertTrue(!on(k, linkUp = false, hidReady = true), "$k link down: disabled even with HID ready (no keystroke)")
        }
    }

    @Test
    fun `HID keys follow HID readiness only`() {
        for (k in CompanionKey.entries.filter { it !in CompanionKey.LINK }) {
            assertTrue(on(k, linkUp = false, hidReady = true), "$k")
            assertTrue(!on(k, linkUp = true, hidReady = false), "$k")
        }
    }

    @Test
    fun `an agent key needs a workspace in its slot`() {
        assertTrue(on(CompanionKey.Agent1))
        assertTrue(!on(CompanionKey.Agent2), "slot 2 is empty")
        assertTrue(on(CompanionKey.NewWorkspace), "New has no slot")
    }

    @Test
    fun `the keys need a workspace in focus, the tiles don't`() {
        val none = ctx(center = null, panel = Panel.Other)
        for (k in CompanionKey.KEYS) assertTrue(!on(k, ctx = none), "$k")
        assertTrue(on(CompanionKey.Agent1, ctx = none))
        assertTrue(on(CompanionKey.FocusClaudesk, ctx = none))
    }

    @Test
    fun `with the picker open only up, down, Return and Esc work it, with or without a workspace`() {
        for (c in listOf("a", null)) {
            val picker = ctx(center = c, panel = Panel.Picker)
            assertEquals(CompanionKey.PICKER, CompanionKey.KEYS.filter { on(it, ctx = picker) }.toSet(), "center=$c")
            assertTrue(!on(CompanionKey.Clear, ctx = picker) && !on(CompanionKey.Restore, ctx = picker), "center=$c")
            assertTrue(on(CompanionKey.Agent1, ctx = picker) && on(CompanionKey.FocusClaudesk, ctx = picker))
        }
    }

    @Test
    fun `Clear and Restore are shown and enabled only while the center-stage workspace offers them`() {
        val only = ctx(commands = setOf(Command.Clear))
        assertTrue(controller.visible(CompanionKey.Clear, only) && on(CompanionKey.Clear, ctx = only))
        assertTrue(!controller.visible(CompanionKey.Restore, only) && !on(CompanionKey.Restore, ctx = only))
        val neither = ctx(commands = emptySet())
        assertTrue(!controller.visible(CompanionKey.Clear, neither) && !controller.visible(CompanionKey.Restore, neither))
        // No workspace (the link down clears the view): they stay in place, disabled.
        val down = KeyContext.of(ClaudeskView())
        for (k in listOf(CompanionKey.Clear, CompanionKey.Restore)) {
            assertTrue(controller.visible(k, down) && !on(k, linkUp = false, ctx = down) && !on(k, ctx = down), "$k")
        }
        assertTrue(CompanionKey.entries.filter { it.command == null }.all { controller.visible(it, neither) })
    }

    @Test
    fun `RC is shown only where Claudesk offers it, and off while its last tap waits (M6)`() {
        val today = ctx(commands = setOf(Command.Clear, Command.SessionRestore))
        assertTrue(!controller.visible(CompanionKey.RemoteControl, today) && !on(CompanionKey.RemoteControl, ctx = today))
        assertTrue(controller.visible(CompanionKey.RemoteControl, ctx()) && on(CompanionKey.RemoteControl))
        assertTrue(!on(CompanionKey.RemoteControl, dictating = true))
        assertTrue(!on(CompanionKey.RemoteControl, ctx = ctx(panel = Panel.Picker)))
        val waiting = CompanionKey.LINK.filter { controller.enabled(it, false, true, false, ctx(), rcWaiting = true) }.toSet()
        assertEquals(CompanionKey.LINK.filter { on(it) }.toSet() - CompanionKey.RemoteControl, waiting, "every other key works on")
    }

    @Test
    fun `the scroll strip needs the link, a workspace and no picker, never HID`() {
        assertTrue(controller.scrollEnabled(linkUp = true, ctx = ctx()))
        assertTrue(!controller.scrollEnabled(linkUp = false, ctx = ctx()))
        assertTrue(!controller.scrollEnabled(linkUp = true, ctx = ctx(center = null, panel = Panel.Other)))
        assertTrue(!controller.scrollEnabled(linkUp = true, ctx = ctx(panel = Panel.Picker)))
    }

    @Test
    fun `Clear needs a second tap within three seconds on the same workspace`() {
        val arm = ClearArm("a", atMs = 1_000)
        assertTrue(arm.confirms("a", 1_400) && arm.confirms("a", 4_000))
        assertTrue(!arm.confirms("a", 4_001), "too late")
        assertTrue(!arm.confirms("b", 1_400), "another workspace is at center stage now")
        assertTrue(!arm.confirms(null, 1_400))
    }

    @Test
    fun `dictation still turns the focus-moving keys off`() {
        assertTrue(!on(CompanionKey.Agent1, dictating = true))
        assertTrue(!on(CompanionKey.NewWorkspace, dictating = true))
        assertTrue(!on(CompanionKey.Clear, dictating = true) && !on(CompanionKey.Restore, dictating = true))
        assertTrue(on(CompanionKey.FocusClaudesk, dictating = true), "activate doesn't move focus inside Claudesk")
    }

    @Test
    fun `while dictating the keys work only once they land in the pinned workspace's Prompt (M5 WP8)`() {
        fun typing(
            ctx: KeyContext,
            pinned: String?,
        ) = CompanionKey.KEYS.filter { controller.enabled(it, true, linkUp = true, hidReady = false, ctx = ctx, pinned = pinned) }.toSet()

        assertTrue(typing(ctx(panel = Panel.Terminal), "a").isEmpty(), "until the first words land, keys go to the terminal")
        assertEquals(CompanionKey.KEYS - CompanionKey.Esc, typing(ctx(panel = Panel.Prompt), "a"), "Esc stays off while dictating")
        assertTrue(typing(ctx(panel = Panel.Prompt), "b").isEmpty(), "another workspace's Prompt isn't where the words go")
        assertTrue(on(CompanionKey.Tok1, ctx = ctx(panel = Panel.Terminal)), "idle: the terminal takes keys as before")
    }

    @Test
    fun `Dictate needs the link, a workspace and no picker, never HID, and can always be stopped`() {
        assertTrue(controller.dictateEnabled(dictating = false, linkUp = true, ctx = ctx()))
        assertTrue(!controller.dictateEnabled(dictating = false, linkUp = false, ctx = ctx()))
        assertTrue(!controller.dictateEnabled(dictating = false, linkUp = true, ctx = ctx(center = null, panel = Panel.Other)))
        assertTrue(!controller.dictateEnabled(dictating = false, linkUp = true, ctx = ctx(panel = Panel.Picker)))
        assertTrue(controller.dictateEnabled(dictating = true, linkUp = false, ctx = ctx(center = null, panel = Panel.Other)))
    }
}
