package com.claudesk.companion.debugprobe

import com.claudesk.companion.debugprobe.ProbeChordSpec.Parsed
import com.claudesk.companion.hid.HidItem
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProbeChordSpecTest {
    private val cmdShift = 0x08 or 0x02

    @Test
    fun `panel letters are cmd-shift chords`() {
        val p = assertIs<Parsed.Ok>(ProbeChordSpec.parse("O,D,T,E"))
        assertEquals(
            listOf(0x12, 0x07, 0x17, 0x08).map { HidItem.Chord(cmdShift, it) },
            p.items,
        )
        assertEquals(listOf("O", "D", "T", "E"), p.names)
    }

    @Test
    fun `a wait between chords becomes a queue wait`() {
        val p = assertIs<Parsed.Ok>(ProbeChordSpec.parse("D, w150 ,O"))
        assertEquals(HidItem.Wait(150), p.items[1])
        assertEquals(listOf("D", "w150", "O"), p.names)
    }

    @Test
    fun `agent keys are cmd-shift 1 to 9 only`() {
        assertEquals(HidItem.Chord(cmdShift, 0x1E), assertIs<Parsed.Ok>(ProbeChordSpec.parse("agent1")).items.single())
        assertEquals(HidItem.Chord(cmdShift, 0x26), assertIs<Parsed.Ok>(ProbeChordSpec.parse("agent9")).items.single())
        assertIs<Parsed.Refused>(ProbeChordSpec.parse("agent0"))
        assertIs<Parsed.Refused>(ProbeChordSpec.parse("agent10"))
    }

    @Test
    fun `anything that could send or submit is refused, and refuses the whole spec`() {
        for (bad in listOf("enter", "cmdEnter", "⌘↵", "⇧⌘↵", "Return", "O,enter", "o", "N", "P", "K", "", "O,,D", "w0", "w2001", "w-5")) {
            assertIs<Parsed.Refused>(ProbeChordSpec.parse(bad), bad)
        }
        assertIs<Parsed.Refused>(ProbeChordSpec.parse(null))
    }

    @Test
    fun `clearing tokens are cmd-A and backspace`() {
        assertEquals(
            listOf(HidItem.Chord(0x08, 0x04), HidItem.Key(0x2A)),
            assertIs<Parsed.Ok>(ProbeChordSpec.parse("selall,bksp")).items,
        )
    }

    @Test
    fun `a spec has a bounded length`() {
        assertIs<Parsed.Ok>(ProbeChordSpec.parse(List(ProbeChordSpec.MAX_TOKENS) { "O" }.joinToString(",")))
        assertIs<Parsed.Refused>(ProbeChordSpec.parse(List(ProbeChordSpec.MAX_TOKENS + 1) { "O" }.joinToString(",")))
    }

    @Test
    fun `markers are short plain ascii`() {
        assertTrue(ProbeChordSpec.markerOk("wp1-A-DO-7"))
        for (bad in listOf(null, "", "a b", "x\n", "é", "a;b", "x".repeat(ProbeChordSpec.MAX_MARKER + 1))) {
            assertFalse(ProbeChordSpec.markerOk(bad), bad.toString())
        }
    }
}

class HidProbePaceTest {
    private val keys = listOf(HidItem.Key(0x04), HidItem.Key(0x05))

    @Test
    fun `no pace sends the keys as they are`() {
        assertEquals(keys, HidProbeActivity.paced(keys, 0))
    }

    @Test
    fun `a pace puts a wait after every key`() {
        assertEquals(
            listOf(HidItem.Key(0x04), HidItem.Wait(15), HidItem.Key(0x05), HidItem.Wait(15)),
            HidProbeActivity.paced(keys, 15),
        )
    }
}
