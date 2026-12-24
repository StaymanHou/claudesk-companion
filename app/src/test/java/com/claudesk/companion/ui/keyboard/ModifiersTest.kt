package com.claudesk.companion.ui.keyboard

import com.claudesk.companion.hid.HidDescriptor.MOD_ALT
import com.claudesk.companion.hid.HidDescriptor.MOD_GUI
import com.claudesk.companion.hid.HidDescriptor.MOD_SHIFT
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.KeyMapper
import com.claudesk.companion.hid.Usage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The modifier row, Launch Claudesk and hold-to-repeat, as pure rules (WP4 Phase 3). */
class ModifiersTest {
    private val off = ModifierRowState()

    @Test
    fun `a tap arms a modifier for one key, then it turns off`() {
        val armed = off.tap(StickyMod.Cmd)
        assertEquals(ModState.Armed, armed.state(StickyMod.Cmd))
        assertEquals(MOD_GUI, armed.bits)
        assertEquals(ModState.Off, armed.consume().state(StickyMod.Cmd))
    }

    @Test
    fun `a second tap disarms it without a key`() {
        assertEquals(off, off.tap(StickyMod.Cmd).tap(StickyMod.Cmd).consume())
        assertEquals(ModState.Off, off.tap(StickyMod.Cmd).tap(StickyMod.Cmd).state(StickyMod.Cmd))
    }

    @Test
    fun `a long press locks it through any number of keys, and a tap turns it off`() {
        val locked = off.longPress(StickyMod.Shift)
        assertEquals(ModState.Locked, locked.consume().consume().state(StickyMod.Shift))
        assertEquals(MOD_SHIFT, locked.consume().bits)
        assertEquals(ModState.Off, locked.tap(StickyMod.Shift).state(StickyMod.Shift))
    }

    @Test
    fun `several modifiers combine, and only the armed ones go after a key`() {
        val m = off.tap(StickyMod.Cmd).longPress(StickyMod.Shift)
        assertEquals(MOD_GUI or MOD_SHIFT, m.bits)
        assertEquals("⇧⌘", m.caps)
        assertEquals(MOD_SHIFT, m.consume().bits)
    }

    @Test
    fun `nothing armed is no bits`() {
        assertEquals(0, off.bits)
        assertEquals("", off.caps)
    }

    @Test
    fun `row keys are plain keys, or chords with the armed modifiers`() {
        assertEquals(HidItem.Key(Usage.ESCAPE), RowKey.Esc.item(0))
        assertEquals(HidItem.Chord(MOD_GUI, Usage.LEFT), RowKey.Left.item(MOD_GUI))
        assertEquals(HidItem.Key(Usage.BACKSPACE), RowKey.Delete.item(0))
        assertEquals(HidItem.Key(Usage.ENTER), RowKey.Return.item(0))
    }

    @Test
    fun `the row has the twelve keys, and arrows and Delete repeat`() {
        assertEquals(listOf("⌘", "⌥", "⌃", "⇧"), StickyMod.entries.map { it.cap })
        assertEquals(
            listOf("Esc", "Tab", "Left arrow", "Up arrow", "Down arrow", "Right arrow", "Delete", "Return").map { "$it key" },
            RowKey.entries.map { it.label },
        )
        assertEquals(setOf(RowKey.Left, RowKey.Up, RowKey.Down, RowKey.Right, RowKey.Delete), RowKey.entries.filter { it.repeats }.toSet())
    }

    @Test
    fun `the input-safety pin knows every row key and modifier state by its description`() {
        val script = java.io.File(System.getProperty("companion.repoRoot"), "scripts/check-adb-input-safety.sh").readText()
        assertTrue("for st in ${ModState.entries.joinToString(" ") { it.said }}; do" in script, "the modifier states")
        val labels =
            Regex("(?m)^HID_LABELS.*").findAll(script).flatMap { l ->
                Regex("'([^']*)'").findAll(l.value).map { it.groupValues[1] }
            }
        for (k in RowKey.entries) assertTrue(labels.any { it in k.label }, k.label)
    }

    @Test
    fun `armed command plus a typed s is command-S, and the rest of the text is typed plainly`() {
        assertEquals(WithMods.Send(listOf(HidItem.Chord(MOD_GUI, Usage.letter('s')))), withMods(ImeAction.Type("s"), MOD_GUI, "⌘"))
        assertEquals(
            WithMods.Send(listOf(HidItem.Chord(MOD_GUI, Usage.letter('a'))), rest = "bc"),
            withMods(ImeAction.Type("abc"), MOD_GUI, "⌘"),
        )
    }

    @Test
    fun `a shifted character keeps its Shift under the armed modifier`() {
        assertEquals(
            WithMods.Send(listOf(HidItem.Chord(MOD_GUI or MOD_SHIFT, Usage.letter('o')))),
            withMods(ImeAction.Type("O"), MOD_GUI, "⌘"),
        )
    }

    @Test
    fun `armed command plus a character that needs an Option sequence is refused, nothing sent`() {
        assertEquals(WithMods.Refused("⌘ + é can't be sent — nothing sent"), withMods(ImeAction.Type("é"), MOD_GUI, "⌘"))
        assertEquals(WithMods.Refused("⌘ + 🙂 can't be sent — nothing sent"), withMods(ImeAction.Type("🙂"), MOD_GUI, "⌘"))
    }

    @Test
    fun `armed modifiers apply to the first of the keyboard's keys only`() {
        val keys = ImeAction.Keys(listOf(HidItem.Key(Usage.BACKSPACE), HidItem.Key(Usage.BACKSPACE)))
        assertEquals(
            WithMods.Send(listOf(HidItem.Chord(MOD_ALT, Usage.BACKSPACE), HidItem.Key(Usage.BACKSPACE))),
            withMods(keys, MOD_ALT, "⌥"),
        )
    }

    @Test
    fun `Launch Claudesk is Spotlight, a wait, the name, a wait, then Return`() {
        assertEquals(
            listOf<HidItem>(HidItem.Chord(MOD_GUI, Usage.SPACE), HidItem.Wait(300)) +
                KeyMapper.type("Claudesk").keys +
                listOf(HidItem.Wait(300), HidItem.Key(Usage.ENTER)),
            LaunchClaudesk.items,
        )
        assertEquals(8, KeyMapper.type("Claudesk").keys.size)
        assertEquals(HidItem.Key(Usage.letter('c'), MOD_SHIFT), LaunchClaudesk.items[2], "capital C")
    }

    @Test
    fun `Launch Claudesk never presses Return before the name is typed`() {
        val enter = LaunchClaudesk.items.indexOfFirst { it == HidItem.Key(Usage.ENTER) }
        assertEquals(LaunchClaudesk.items.lastIndex, enter)
        assertTrue(LaunchClaudesk.items.count { it is HidItem.Wait } == 2)
    }

    @Test
    fun `a held key sends at once, again after 400 ms, then every 50 ms, until released`() {
        val events = mutableListOf<String>()
        val release = CancellationException("finger lifted")
        runBlocking {
            try {
                events += "key" // the press itself, which `during` sends
                KeyRepeat.repeats(
                    send = { events += "key" },
                    wait = { ms ->
                        if (events.count { it.startsWith("wait") } == 4) throw release
                        events += "wait $ms"
                    },
                )
            } catch (e: CancellationException) {
                assertEquals(release, e)
            }
        }
        assertEquals(
            listOf("key", "wait 400", "key", "wait 50", "key", "wait 50", "key", "wait 50", "key"),
            events,
        )
    }

    @Test
    fun `each repeat is one whole key item, so the HID key is never left held`() {
        val sent = mutableListOf<HidItem>()
        runBlocking {
            try {
                KeyRepeat.repeats(send = { sent += RowKey.Left.item(0) }, wait = { if (sent.size == 3) throw CancellationException() })
            } catch (_: CancellationException) {
            }
        }
        assertEquals(List<HidItem>(3) { HidItem.Key(Usage.LEFT) }, sent)
    }

    @Test
    fun `a tap that lifts at once still sends its key, exactly once`() {
        var sends = 0
        var repeats = 0
        runBlocking {
            // The release returns before the launched repeat has had any chance to run.
            KeyRepeat.during(this, send = { sends++ }, repeat = { repeats++ }) { assertEquals(1, sends, "sent on touch-down") }
            delay(20)
        }
        assertEquals(1 to 0, sends to repeats)
    }

    @Test
    fun `releasing the key stops the repeat`() {
        var sends = 0
        runBlocking {
            KeyRepeat.during(this, { sends++ }, wait = { delay(5) }) { delay(30) }
            val atRelease = sends
            delay(60)
            assertEquals(atRelease, sends, "no key after release")
        }
        assertTrue(sends >= 2)
    }

    @Test
    fun `a gesture cancelled mid-hold (the key disabled when the link drops) stops the repeat too`() {
        var sends = 0
        runBlocking {
            try {
                KeyRepeat.during(this, { sends++ }, wait = { delay(5) }) {
                    delay(30)
                    throw CancellationException("pointerInput restarted: enabled became false")
                }
            } catch (_: CancellationException) {
            }
            val atCancel = sends
            delay(60)
            assertEquals(atCancel, sends, "the repeat must not outlive a cancelled gesture")
        }
        assertTrue(sends >= 2)
    }
}
