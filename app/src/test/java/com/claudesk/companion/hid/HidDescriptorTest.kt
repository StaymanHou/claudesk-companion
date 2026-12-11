package com.claudesk.companion.hid

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class HidDescriptorTest {
    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02x".format(it) }

    /** The M1 harness's keyboard collection (`HidProbe.DESCRIPTOR`, tag m1-probe-harness), verbatim. */
    private val harnessKeyboard =
        "05 01 09 06 a1 01 85 01 " +
            "05 07 19 e0 29 e7 15 00 25 01 75 01 95 08 81 02 " +
            "95 01 75 08 81 01 " +
            "95 06 75 08 15 00 25 65 05 07 19 00 29 65 81 00 " +
            "c0"

    private val mouse =
        "05 01 09 02 a1 01 85 02 09 01 a1 00 " +
            "05 09 19 01 29 03 15 00 25 01 95 03 75 01 81 02 " +
            "95 01 75 05 81 03 " +
            "05 01 09 30 09 31 09 38 15 81 25 7f 75 08 95 03 81 06 " +
            "05 0c 0a 38 02 15 81 25 7f 75 08 95 01 81 06 " +
            "c0 c0"

    @Test
    fun `descriptor bytes are the harness keyboard plus the mouse with AC Pan`() {
        assertEquals("$harnessKeyboard $mouse", hex(HidDescriptor.bytes()))
    }

    @Test
    fun `bytes() returns a fresh copy each time`() {
        val a = HidDescriptor.bytes()
        a[0] = 0
        assertEquals(0x05, HidDescriptor.bytes()[0].toInt())
    }

    @Test
    fun `report ids and sizes`() {
        assertEquals(1, HidDescriptor.KEYBOARD_ID)
        assertEquals(2, HidDescriptor.MOUSE_ID)
        assertEquals(8, HidDescriptor.keyboardReport().size)
        assertEquals(5, HidDescriptor.mouseReport().size)
    }

    @Test
    fun `keyboard report is modifier, reserved, then up to six keys`() {
        assertEquals("00 00 00 00 00 00 00 00", hex(HidDescriptor.keyboardReport()))
        assertEquals(
            "0a 00 12 00 00 00 00 00",
            hex(HidDescriptor.keyboardReport(HidDescriptor.MOD_GUI or HidDescriptor.MOD_SHIFT, listOf(0x12))),
        )
        assertEquals("00 00 01 02 03 04 05 06", hex(HidDescriptor.keyboardReport(0, listOf(1, 2, 3, 4, 5, 6))))
    }

    @Test
    fun `keyboard report refuses a seventh key and out-of-range values`() {
        assertThrows<IllegalArgumentException> { HidDescriptor.keyboardReport(0, listOf(1, 2, 3, 4, 5, 6, 7)) }
        assertThrows<IllegalArgumentException> { HidDescriptor.keyboardReport(0x100) }
        assertThrows<IllegalArgumentException> { HidDescriptor.keyboardReport(0, listOf(0x100)) }
    }

    @Test
    fun `modifier bits are the left-hand ones`() {
        assertEquals(
            listOf(0x01, 0x02, 0x04, 0x08),
            listOf(HidDescriptor.MOD_CTRL, HidDescriptor.MOD_SHIFT, HidDescriptor.MOD_ALT, HidDescriptor.MOD_GUI),
        )
    }

    @Test
    fun `mouse report packs buttons, motion, wheel and pan`() {
        assertContentEquals(
            byteArrayOf(0x05, 10, -3, 1, -1),
            HidDescriptor.mouseReport(buttons = 0x05, dx = 10, dy = -3, wheel = 1, pan = -1),
        )
    }

    @Test
    fun `mouse report clamps to plus or minus 127 and masks buttons to three`() {
        assertEquals("07 7f 81 7f 81", hex(HidDescriptor.mouseReport(buttons = 0xFF, dx = 500, dy = -500, wheel = 128, pan = -128)))
    }
}
