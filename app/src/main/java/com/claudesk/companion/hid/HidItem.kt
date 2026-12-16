package com.claudesk.companion.hid

import java.util.concurrent.atomic.AtomicBoolean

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

    /**
     * The stored Mac password's keys as **one** queue item (M3 WP4; arch → Unlocker → `HidItem.Secret`), so
     * no other input interleaves with it. Each key is packed as `usage | mods << 8` (see
     * `unlock.UnlockKeys`). It takes ownership of [keys].
     *
     * Deliberately **not** a data class: no structural `equals`/`hashCode` over the keys, and a redacted
     * [toString] (`Secret(N keys)`). It never runs as [steps]: the HID thread types it with [SecretRun],
     * one key at a time, stopping at the first failed send. [finish] zeroes the keys and reports the result,
     * exactly once, on every path (typed, dropped, refused, not running, the dry run).
     */
    class Secret(
        private val keys: IntArray,
        private val onResult: (SecretResult) -> Unit,
    ) : HidItem {
        /** How many keys it had; still right after the keys are zeroed. */
        val size: Int = keys.size

        private val finished = AtomicBoolean(false)

        /** [HidHub]'s own hook, run just before [onResult]: it stops refusing other input. */
        @Volatile
        internal var afterFinish: (() -> Unit)? = null

        internal fun usage(i: Int): Int = keys[i] and 0xFF

        internal fun mods(i: Int): Int = (keys[i] shr 8) and 0xFF

        internal val isZeroed: Boolean get() = keys.all { it == 0 }

        val isFinished: Boolean get() = finished.get()

        /** Zero the keys, then report [result]: only the first call reports, every call zeroes. Any thread. */
        fun finish(result: SecretResult) {
            keys.fill(0)
            if (!finished.compareAndSet(false, true)) return
            afterFinish?.invoke()
            onResult(result)
        }

        override fun toString() = "Secret($size keys)"
    }

    /**
     * A long text as **one** queue item (M4 WP4; arch → `HidItem.TextRun`): a delivered prompt, typed by
     * [TextRunner] on the shared [KeyRun] loop at [TextRunner.TEXT_PACE_MS], so nothing else interleaves with
     * it. Each key is packed as `usage | mods << 8` ([KeyRun.pack]); it takes ownership of [keys].
     *
     * Not a data class: compared by identity, and a redacted [toString] (`TextRun(N keys)`), so a log line
     * can never spell the prompt. [cancel] asks the run to stop between keys (Stop). [finish] reports the
     * result exactly once, on every path (typed, stopped, dropped, refused, not running).
     */
    class TextRun(
        private val keys: IntArray,
        private val onResult: (TextResult) -> Unit,
    ) : HidItem {
        val size: Int = keys.size

        private val finished = AtomicBoolean(false)
        private val cancelled = AtomicBoolean(false)

        /** [HidHub]'s own hook, run just before [onResult]: it stops refusing other input and clears the progress. */
        @Volatile
        internal var afterFinish: ((TextResult) -> Unit)? = null

        /** [HidHub]'s progress hook: keys whose press reached the link so far. Called on the typing thread. */
        @Volatile
        internal var onProgress: ((Int) -> Unit)? = null

        internal fun packed(i: Int): Int = keys[i]

        /** Ask the run to stop before its next key (any thread). A run not yet started stops before its first. */
        fun cancel() {
            cancelled.set(true)
        }

        val isCancelled: Boolean get() = cancelled.get()

        val isFinished: Boolean get() = finished.get()

        /** Report [result]: only the first call reports. Any thread. */
        fun finish(result: TextResult) {
            if (!finished.compareAndSet(false, true)) return
            afterFinish?.invoke(result)
            onResult(result)
        }

        override fun toString() = "TextRun($size keys)"
    }
}

/** How a [HidItem.Secret] run ended: counts only, never which keys. */
sealed interface SecretResult {
    /** Keys whose press reached the Mac. */
    val sent: Int
    val total: Int

    /** Every key was sent. */
    data class Typed(
        override val total: Int,
    ) : SecretResult {
        override val sent get() = total
    }

    /** The link dropped after [sent] keys: a send failed (or threw), and nothing was sent after it. */
    data class Dropped(
        override val sent: Int,
        override val total: Int,
    ) : SecretResult

    /** The link wasn't ready when the item reached the HID thread, or another secret was still typing: nothing sent. */
    data class Refused(
        override val total: Int,
    ) : SecretResult {
        override val sent get() = 0
    }

    /** No keyboard service was running to take it: nothing sent. */
    data class NotRunning(
        override val total: Int,
    ) : SecretResult {
        override val sent get() = 0
    }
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
        // A list of its reports would be an un-zeroable copy of the password's keys.
        is HidItem.Secret -> error("a Secret is typed by SecretRun, never expanded into steps")
        is HidItem.TextRun -> error("a TextRun is typed by TextRunner, never expanded into steps")
    }
}

/** Number of reports an item sends (the refusal log's "N reports"). A run of keys is counted, not expanded. */
fun HidItem.reportCount(): Int =
    when (this) {
        is HidItem.Secret -> 2 * size
        is HidItem.TextRun -> 2 * size
        else -> steps().count { it is HidStep.Report }
    }

private fun kb(
    mods: Int,
    usage: Int?,
) = HidStep.Report(HidDescriptor.KEYBOARD_ID, HidDescriptor.keyboardReport(mods, listOfNotNull(usage)))

/** Fixed sequences for the debug buttons (WP3.7 device check), not a text mapper. */
object DebugSequences {
    val HELLO: List<HidItem> = KeyMapper.type("hello").keys
    val CMD_SHIFT_O: HidItem = HidItem.Chord(HidDescriptor.MOD_GUI or HidDescriptor.MOD_SHIFT, Usage.letter('o'))
    val CMD_ENTER: HidItem = HidItem.Chord(HidDescriptor.MOD_GUI, Usage.ENTER)
}
