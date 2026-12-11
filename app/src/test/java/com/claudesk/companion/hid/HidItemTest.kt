package com.claudesk.companion.hid

import com.claudesk.companion.hid.HidStep.Report
import com.claudesk.companion.hid.HidStep.Sleep
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals

class HidItemTest {
    private fun kb(vararg b: Int) = Report(1, ByteArray(8) { if (it < b.size) b[it].toByte() else 0 })

    private val up = kb()
    private val gap = Sleep(KEY_GAP_MS)

    @Test
    fun `a key is press then release, each followed by the gap`() {
        assertEquals(listOf(kb(0x02, 0, 0x04), gap, up, gap), HidItem.Key(0x04, HidDescriptor.MOD_SHIFT).steps())
    }

    @Test
    fun `a chord presses its modifiers first, then the key, then releases everything`() {
        assertEquals(
            listOf(kb(0x0a), gap, kb(0x0a, 0, 0x12), gap, up, gap),
            DebugSequences.CMD_SHIFT_O.steps(),
        )
    }

    @Test
    fun `cmd-enter is GUI plus Return`() {
        assertEquals(HidItem.Chord(0x08, 0x28), DebugSequences.CMD_ENTER)
    }

    @Test
    fun `a wait sleeps and sends nothing`() {
        assertEquals(listOf(Sleep(250)), HidItem.Wait(250).steps())
        assertEquals(0, HidItem.Wait(250).reportCount())
    }

    @Test
    fun `a pointer item is one mouse report`() {
        assertEquals(
            listOf(Report(2, byteArrayOf(1, 5, -5, 0, 0))),
            HidItem.Pointer(buttons = 1, dx = 5, dy = -5).steps(),
        )
    }

    @Test
    fun `report counts`() {
        assertEquals(2, HidItem.Key(0x04).reportCount())
        assertEquals(3, DebugSequences.CMD_ENTER.reportCount())
        assertEquals(1, HidItem.Pointer().reportCount())
    }

    @Test
    fun `hello is five plain key items with the right usages`() {
        assertEquals(listOf(0x0b, 0x08, 0x0f, 0x0f, 0x12).map { HidItem.Key(it) }, DebugSequences.HELLO)
    }

    @Test
    fun `letter usage covers a to z only`() {
        assertEquals(0x04, Usage.letter('a'))
        assertEquals(0x1d, Usage.letter('z'))
        assertThrows<IllegalArgumentException> { Usage.letter('A') }
    }

    @Test
    fun `reports compare by content`() {
        assertEquals(Report(1, byteArrayOf(1, 2)), Report(1, byteArrayOf(1, 2)))
        assertEquals(Report(1, byteArrayOf(1, 2)).hashCode(), Report(1, byteArrayOf(1, 2)).hashCode())
    }
}
