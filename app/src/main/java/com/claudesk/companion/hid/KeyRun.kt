package com.claudesk.companion.hid

/**
 * What a [KeyRun] needs from the HID link: the service's on the HID thread, a fake in tests, a link that sends
 * nothing in the debug dry run. There is no "is the link ready?" call: a run blocks the HID thread, so nothing
 * that would change the answer can land until it ends (see [SecretRun]). [send] failing is the only drop a run
 * can see.
 */
interface KeyLink {
    /**
     * Send one report; false when the link failed (the service has already dropped it). On the device this
     * is `BluetoothHidDevice.sendReport`, which the Bluetooth stack answers from its own connection state.
     */
    fun send(
        id: Int,
        report: ByteArray,
    ): Boolean

    fun sleep(ms: Long)
}

/** The stored password's name for [KeyLink] (M3 WP4), kept so the secret's tests and callers read unchanged. */
typealias SecretLink = KeyLink

/**
 * The one loop that types a run of keys (M4 WP4, generalized from M3's [SecretRun]): for each key, press (with
 * its modifiers), wait [KEY_GAP_MS], release, wait [KEY_GAP_MS], then the run's pace before the next key.
 * Each press report is zeroed once sent. Shared by [HidItem.Secret] (40 ms pace) and [HidItem.TextRun] (0 ms).
 *
 * It ends at the first of:
 * - the last key: [Outcome.Completed];
 * - a failed send: [Outcome.Dropped] with how far it got, and nothing is sent after it;
 * - [cancelled] answering true, checked between keys (after a key's release, so no key is ever left held):
 *   [Outcome.Cancelled].
 */
object KeyRun {
    sealed interface Outcome {
        /** Keys whose press reached the link. */
        val sent: Int

        data class Completed(
            override val sent: Int,
        ) : Outcome

        data class Dropped(
            override val sent: Int,
        ) : Outcome

        data class Cancelled(
            override val sent: Int,
        ) : Outcome
    }

    /**
     * Type [size] keys, key `i` packed as `usage | mods << 8` ([packed]). [progress] gets the count of keys
     * whose press reached the link, after each one. Exceptions from [link] propagate: the caller finishes its
     * item from a `finally` with the last [progress] it saw.
     */
    fun type(
        size: Int,
        packed: (Int) -> Int,
        paceMs: Long,
        link: KeyLink,
        progress: (Int) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): Outcome {
        for (i in 0 until size) {
            if (cancelled()) return Outcome.Cancelled(i)
            val key = packed(i)
            val press = HidDescriptor.keyboardReport((key shr 8) and 0xFF, listOf(key and 0xFF))
            val pressed =
                try {
                    link.send(HidDescriptor.KEYBOARD_ID, press)
                } finally {
                    press.fill(0)
                }
            if (!pressed) return Outcome.Dropped(i)
            progress(i + 1)
            link.sleep(KEY_GAP_MS)
            if (!link.send(HidDescriptor.KEYBOARD_ID, HidDescriptor.keyboardReport())) return Outcome.Dropped(i + 1)
            link.sleep(KEY_GAP_MS)
            if (paceMs > 0 && i < size - 1) link.sleep(paceMs)
        }
        return Outcome.Completed(size)
    }

    /** Pack a key item as a run stores it: `usage | mods << 8`. */
    fun pack(key: HidItem.Key): Int = (key.usage and 0xFF) or ((key.mods and 0xFF) shl 8)
}
