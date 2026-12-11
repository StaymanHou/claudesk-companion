package com.claudesk.companion.hid

/**
 * One unit of work on the HID thread's queue (arch: "atomic key items"). The thread runs every step
 * of an item before it looks at the next one, so a key's release can never fall behind other input
 * (WP1 saw `11111111111` / `ttest` when it did) and a chord's modifiers can't leak into later keys.
 */
sealed interface HidItem {
    /** Press [usage] with [mods] held, then release everything. Typing. */
    data class Key(
        val usage: Int,
        val mods: Int = 0,
    ) : HidItem

    /** Modifiers down, then the key, then all up. Shortcuts such as ⌘⇧O. */
    data class Chord(
        val mods: Int,
        val usage: Int,
    ) : HidItem

    /** Pause the queue for [ms] (macros: e.g. wait for Spotlight to open). Sends nothing. */
    data class Wait(
        val ms: Long,
    ) : HidItem

    /** One mouse report. */
    data class Pointer(
        val buttons: Int = 0,
        val dx: Int = 0,
        val dy: Int = 0,
        val wheel: Int = 0,
        val pan: Int = 0,
    ) : HidItem
}

/** What the HID thread does for an item, in order. */
sealed interface HidStep {
    data class Report(
        val id: Int,
        val bytes: ByteArray,
    ) : HidStep {
        override fun equals(other: Any?) = other is Report && other.id == id && other.bytes.contentEquals(bytes)

        override fun hashCode() = 31 * id + bytes.contentHashCode()

        override fun toString() = "Report($id, ${bytes.joinToString(" ") { "%02x".format(it) }})"
    }

    data class Sleep(
        val ms: Long,
    ) : HidStep
}

/** Gap after each keyboard report: what the M1 harness used, and the Mac kept every key. */
const val KEY_GAP_MS = 12L

fun HidItem.steps(): List<HidStep> {
    val release = HidStep.Report(HidDescriptor.KEYBOARD_ID, HidDescriptor.keyboardReport())
    val gap = HidStep.Sleep(KEY_GAP_MS)
    return when (this) {
        is HidItem.Key ->
            listOf(kb(mods, usage), gap, release, gap)
        is HidItem.Chord ->
            listOf(kb(mods, null), gap, kb(mods, usage), gap, release, gap)
        is HidItem.Wait ->
            listOf(HidStep.Sleep(ms))
        is HidItem.Pointer ->
            listOf(HidStep.Report(HidDescriptor.MOUSE_ID, HidDescriptor.mouseReport(buttons, dx, dy, wheel, pan)))
    }
}

/** Number of reports an item sends (the wake log's "dropped k reports"). */
fun HidItem.reportCount(): Int = steps().count { it is HidStep.Report }

private fun kb(
    mods: Int,
    usage: Int?,
) = HidStep.Report(HidDescriptor.KEYBOARD_ID, HidDescriptor.keyboardReport(mods, listOfNotNull(usage)))

/** HID keyboard usages the debug buttons need (WP4's `KeyMapper` owns the full US ANSI table). */
object Usage {
    const val A = 0x04
    const val ENTER = 0x28

    /** Usage of lower-case letter [c] (a–z). */
    fun letter(c: Char): Int {
        require(c in 'a'..'z') { "not a lower-case letter: $c" }
        return A + (c - 'a')
    }
}

/** Fixed sequences for the debug buttons (WP3.7 device check), not a text mapper. */
object DebugSequences {
    val HELLO: List<HidItem> = "hello".map { HidItem.Key(Usage.letter(it)) }
    val CMD_SHIFT_O: HidItem = HidItem.Chord(HidDescriptor.MOD_GUI or HidDescriptor.MOD_SHIFT, Usage.letter('o'))
    val CMD_ENTER: HidItem = HidItem.Chord(HidDescriptor.MOD_GUI, Usage.ENTER)
}
