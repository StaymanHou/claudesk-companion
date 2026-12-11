package com.claudesk.companion.hid

/**
 * The HID report descriptor and report builders (pure; byte-exact JVM tests in `HidDescriptorTest`).
 *
 * - Report 1, keyboard: the standard 8-byte boot layout (modifier byte, reserved byte, 6 key slots).
 *   Identical to the M1 probe harness's keyboard collection (`HidProbe.kt`, tag `m1-probe-harness`).
 * - Report 2, mouse: 3 buttons + 5 bits padding, 8-bit relative X, Y, vertical wheel, and AC Pan
 *   (Consumer page, usage 0x0238) for horizontal scroll: 5 data bytes.
 *
 * Our own code (arch: "M2 HID code provenance"); nothing is copied from GPL sources.
 */
object HidDescriptor {
    const val KEYBOARD_ID = 1
    const val MOUSE_ID = 2
    const val KEYBOARD_REPORT_BYTES = 8
    const val MOUSE_REPORT_BYTES = 5
    const val MAX_KEYS = 6

    /** Modifier bits in the keyboard report's first byte (left-hand keys). */
    const val MOD_CTRL = 0x01
    const val MOD_SHIFT = 0x02
    const val MOD_ALT = 0x04 // ⌥
    const val MOD_GUI = 0x08 // ⌘

    private const val REL_MIN = -127
    private const val REL_MAX = 127

    @Suppress("ktlint:standard:argument-list-wrapping")
    private val BYTES: IntArray =
        intArrayOf(
            // Keyboard: Generic Desktop / Keyboard, application collection, report 1
            0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
            // 8 modifier bits (usages 0xE0–0xE7)
            0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
            // reserved byte
            0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
            // 6 key slots, usages 0x00–0x65
            0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
            0xC0,
            // Mouse: Generic Desktop / Mouse, application collection, report 2; pointer, physical collection
            0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x02, 0x09, 0x01, 0xA1, 0x00,
            // 3 buttons + 5 bits padding
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x05, 0x81, 0x03,
            // X, Y, wheel: 8-bit relative, -127..127
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
            // AC Pan (Consumer 0x0238): 8-bit relative, -127..127
            0x05, 0x0C, 0x0A, 0x38, 0x02, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x01, 0x81, 0x06,
            0xC0, 0xC0,
        )

    /** A fresh copy of the descriptor bytes (for `BluetoothHidDeviceAppSdpSettings`). */
    fun bytes(): ByteArray = ByteArray(BYTES.size) { BYTES[it].toByte() }

    /** Report 1: [mods] held with up to six [keys] (HID usages) down. More than six is a caller bug. */
    fun keyboardReport(
        mods: Int = 0,
        keys: List<Int> = emptyList(),
    ): ByteArray {
        require(keys.size <= MAX_KEYS) { "at most $MAX_KEYS keys per report" }
        require(mods in 0..0xFF) { "modifier byte out of range" }
        val r = ByteArray(KEYBOARD_REPORT_BYTES)
        r[0] = mods.toByte()
        keys.forEachIndexed { i, k ->
            require(k in 0..0xFF) { "key usage out of range" }
            r[2 + i] = k.toByte()
        }
        return r
    }

    /** Report 2: [buttons] bits 0–2 (left, right, middle); motion, wheel and pan clamped to ±127. */
    fun mouseReport(
        buttons: Int = 0,
        dx: Int = 0,
        dy: Int = 0,
        wheel: Int = 0,
        pan: Int = 0,
    ): ByteArray =
        byteArrayOf(
            (buttons and 0x07).toByte(),
            clamp(dx).toByte(),
            clamp(dy).toByte(),
            clamp(wheel).toByte(),
            clamp(pan).toByte(),
        )

    private fun clamp(v: Int) = v.coerceIn(REL_MIN, REL_MAX)
}
