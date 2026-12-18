package com.claudesk.companion.companion

import com.claudesk.companion.hid.HidDescriptor.MOD_CTRL
import com.claudesk.companion.hid.HidDescriptor.MOD_GUI
import com.claudesk.companion.hid.HidDescriptor.MOD_SHIFT
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.SendOutcome
import com.claudesk.companion.hid.TextResult
import com.claudesk.companion.hid.Usage
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The key sequences behind every Companion action (arch → "`ClaudeskActions` / `HidClaudeskActions`"). */
class HidClaudeskActionsTest {
    private val sent = mutableListOf<List<HidItem>>()
    private var outcome = SendOutcome.Queued
    private val actions =
        HidClaudeskActions(send = {
            sent += it
            outcome
        })

    @ParameterizedTest
    @ValueSource(ints = [1, 2, 3, 4, 5, 6, 7, 8, 9])
    fun `workspace n is one chord, cmd shift digit n`(n: Int) {
        assertEquals(Press.Sent, actions.focusWorkspace(n))
        assertEquals(listOf(listOf<HidItem>(HidItem.Chord(MOD_GUI or MOD_SHIFT, 0x1E + n - 1))), sent)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 10, -1])
    fun `a workspace outside 1 to 9 sends nothing`(n: Int) {
        assertEquals(Press.NotSent, actions.focusWorkspace(n))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `focusPrompt is a bare cmd shift O and sendPrompt is cmd return`() {
        actions.focusPrompt()
        actions.sendPrompt()
        assertEquals(
            listOf(
                listOf<HidItem>(HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('o'))),
                listOf<HidItem>(HidItem.Chord(MOD_GUI, Usage.ENTER)),
            ),
            sent,
        )
    }

    @Test
    fun `deliverText is one text run of exactly the text, never focusing or sending, and passes the result back`() {
        val runs = mutableListOf<String>()
        val a =
            HidClaudeskActions(
                send = {
                    sent += it
                    outcome
                },
                textRun = { t, r ->
                    runs += t
                    r(TextResult.Dropped(2, t.length))
                },
            )
        var got: TextResult? = null
        a.deliverText(" hello world") { got = it }
        assertEquals(listOf(" hello world"), runs)
        assertEquals(TextResult.Dropped(2, 12), got)
        assertTrue(sent.isEmpty(), "no chord: no focus, no cmd return")
    }

    @Test
    fun `newWorkspace is cmd shift N, one chord`() {
        assertEquals(Press.Sent, actions.newWorkspace())
        assertEquals(listOf(listOf<HidItem>(HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('n')))), sent)
    }

    @Test
    fun `showDocs is cmd shift K`() {
        assertEquals(Press.Sent, actions.showDocs())
        assertEquals(listOf(listOf<HidItem>(HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('k')))), sent)
    }

    @Test
    fun `tokens type as on a US keyboard, a letter with shift`() {
        actions.typeToken(Token.One)
        actions.typeToken(Token.Five)
        actions.typeToken(Token.A)
        actions.typeToken(Token.C)
        assertEquals(
            listOf(
                listOf<HidItem>(HidItem.Key(0x1E)),
                listOf<HidItem>(HidItem.Key(0x22)),
                listOf<HidItem>(HidItem.Key(Usage.letter('a'), MOD_SHIFT)),
                listOf<HidItem>(HidItem.Key(Usage.letter('c'), MOD_SHIFT)),
            ),
            sent,
        )
    }

    @Test
    fun `every token is one key`() {
        for (t in Token.entries) assertEquals(1, HidClaudeskActions.token(t).size, t.name)
    }

    @Test
    fun `return, escape and the arrows are bare keys`() {
        actions.enter()
        actions.escape()
        for (a in Arrow.entries) actions.arrow(a)
        assertEquals(
            listOf(Usage.ENTER, Usage.ESCAPE, Usage.UP, Usage.DOWN, Usage.LEFT, Usage.RIGHT).map { listOf<HidItem>(HidItem.Key(it)) },
            sent,
        )
    }

    @Test
    fun `the shortcuts are their chords`() {
        for (s in Shortcut.entries) actions.shortcut(s)
        assertEquals(
            listOf(
                HidItem.Chord(MOD_GUI, Usage.TAB),
                HidItem.Chord(MOD_GUI, Usage.SPACE),
                HidItem.Chord(MOD_CTRL, Usage.UP),
                HidItem.Chord(MOD_GUI, Usage.letter('c')),
                HidItem.Chord(MOD_GUI, Usage.letter('v')),
                HidItem.Chord(MOD_GUI, Usage.letter('z')),
            ).map { listOf<HidItem>(it) },
            sent,
        )
    }

    @Test
    fun `a scroll gesture sends the homing batch once, then wheel reports through a sink it closes`() {
        val sink = FakeSink()
        val a =
            HidClaudeskActions(send = {
                sent += it
                outcome
            }, openSink = { sink })
        val s = a.scrollSession()
        assertEquals(Press.Sent, s.begin())
        s.wheel(2)
        s.wheel(0)
        s.wheel(-1)
        s.close()
        assertEquals(listOf(PointerHoming.items()), sent, "one batch: home + nudge")
        assertEquals(listOf(HidItem.Pointer(wheel = 2), HidItem.Pointer(wheel = -1)), sink.reports, "no empty wheel report")
        assertTrue(sink.closed)
    }

    @Test
    fun `a refused scroll gesture opens no sink and sends no wheel`() {
        val sink = FakeSink()
        outcome = SendOutcome.Refused
        val a =
            HidClaudeskActions(send = {
                sent += it
                outcome
            }, openSink = { sink })
        val s = a.scrollSession()
        assertEquals(Press.Refused, s.begin())
        s.wheel(3)
        s.close()
        assertTrue(sink.reports.isEmpty() && !sink.closed)
    }

    private class FakeSink : com.claudesk.companion.hid.PointerSink {
        val reports = mutableListOf<HidItem.Pointer>()
        var closed = false
        override val ready = true

        override fun send(report: HidItem.Pointer) {
            reports += report
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun `the hub's outcome becomes the press result`() {
        outcome = SendOutcome.DryRun
        assertEquals(Press.Sent, actions.enter())
        outcome = SendOutcome.Refused
        assertEquals(Press.Refused, actions.enter())
        outcome = SendOutcome.NotRunning
        assertEquals(Press.NotSent, actions.enter())
    }
}
