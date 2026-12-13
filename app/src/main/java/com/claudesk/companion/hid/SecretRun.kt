package com.claudesk.companion.hid

/**
 * What [SecretRun] needs from the HID link: the service's on the HID thread, a fake in tests. There is no
 * "is the link ready?" call: a run blocks the HID thread, so nothing that would change the answer can land
 * until it ends (see [SecretRun]). [send] failing is the only drop a run can see.
 */
interface SecretLink {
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

/**
 * Types a [HidItem.Secret] (arch → Unlocker): for each key, press (with Shift if the character needs it),
 * wait [KEY_GAP_MS], release, wait [KEY_GAP_MS], then [KEY_PACE_MS] before the next key. Each press report
 * is zeroed once sent. The secret is finished (keys zeroed, result reported) on every path, even if the
 * link throws. Runs on the HID thread, blocking it for the whole password (about 1.5 s for 20 characters).
 *
 * **What stops a dropped run: the first failed send**, and nothing else. It ends the run as
 * [SecretResult.Dropped] with how far it got, and sends nothing after it. The link's readiness is checked
 * once, before the run ([dispatch]). It isn't re-checked per key, because it can't change mid-run: the
 * profile callbacks and every host or link change (Pair, Forget, Disconnect) are posted to the HID thread
 * this run is blocking. The Bluetooth stack tracks the connection on its own threads, so a drop shows up
 * as `sendReport` returning false.
 */
object SecretRun {
    /**
     * The pause between keys, on top of the report gaps. Paced by default rather than probed: Gboard typing
     * at the FileVault probe sent a key every few hundred ms, while this sends the whole password at once.
     * Tunable if the acceptance unlock ever shows a short dot count.
     */
    const val KEY_PACE_MS = 40L

    /**
     * What the HID thread does with a secret, given [LinkController]'s answer to it ([actions]): when the
     * link isn't ready (no `Send`), it runs the refusal's actions (log, notice, a connect request) through
     * [exec] and finishes the secret as refused, zeroed, with nothing typed. Otherwise it runs the other
     * actions, then [type]s it. Pure, so the refusal path is unit-tested apart from the service.
     */
    fun dispatch(
        secret: HidItem.Secret,
        actions: List<LinkController.Action>,
        exec: (List<LinkController.Action>) -> Unit,
        type: (HidItem.Secret) -> SecretResult,
    ): SecretResult {
        if (actions.none { it is LinkController.Action.Send }) {
            exec(actions)
            val refused = SecretResult.Refused(secret.size)
            secret.finish(refused)
            return refused
        }
        exec(actions.filterNot { it is LinkController.Action.Send })
        return type(secret)
    }

    fun run(
        secret: HidItem.Secret,
        link: SecretLink,
    ): SecretResult {
        val progress = IntArray(1)
        try {
            val result = type(secret, link, progress)
            secret.finish(result)
            return result
        } finally {
            // Only reached first if the link threw: finish is a no-op after the line above.
            secret.finish(SecretResult.Dropped(progress[0], secret.size))
        }
    }

    private fun type(
        secret: HidItem.Secret,
        link: SecretLink,
        progress: IntArray,
    ): SecretResult {
        val total = secret.size
        for (i in 0 until total) {
            val press = HidDescriptor.keyboardReport(secret.mods(i), listOf(secret.usage(i)))
            val pressed =
                try {
                    link.send(HidDescriptor.KEYBOARD_ID, press)
                } finally {
                    press.fill(0)
                }
            if (!pressed) return SecretResult.Dropped(i, total)
            progress[0] = i + 1
            link.sleep(KEY_GAP_MS)
            if (!link.send(HidDescriptor.KEYBOARD_ID, HidDescriptor.keyboardReport())) return SecretResult.Dropped(i + 1, total)
            link.sleep(KEY_GAP_MS)
            if (i < total - 1) link.sleep(KEY_PACE_MS)
        }
        return SecretResult.Typed(total)
    }
}
