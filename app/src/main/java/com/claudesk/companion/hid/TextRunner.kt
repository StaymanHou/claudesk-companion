package com.claudesk.companion.hid

/** How a [HidItem.TextRun] ended: counts only, never which keys. */
sealed interface TextResult {
    /** Keys whose press reached the Mac. */
    val sent: Int
    val total: Int

    /** Every key was sent. */
    data class Typed(
        override val total: Int,
    ) : TextResult {
        override val sent get() = total
    }

    /** The run was cancelled ([HidItem.TextRun.cancel]) after [sent] keys; nothing was sent after it. */
    data class Stopped(
        override val sent: Int,
        override val total: Int,
    ) : TextResult

    /** The link dropped after [sent] keys: a send failed (or threw), and nothing was sent after it. */
    data class Dropped(
        override val sent: Int,
        override val total: Int,
    ) : TextResult

    /** The link wasn't ready when the item reached the HID thread, or another run was still typing: nothing sent. */
    data class Refused(
        override val total: Int,
    ) : TextResult {
        override val sent get() = 0
    }

    /**
     * No keyboard service was running to take it: nothing sent. Also the safety deadline's answer when a run's
     * result never came in time: then [sent] is unknown, not zero (some keys may have been typed), so a caller
     * must not resend the text on this result.
     */
    data class NotRunning(
        override val total: Int,
    ) : TextResult {
        override val sent get() = 0
    }
}

/**
 * Types a [HidItem.TextRun] on the shared [KeyRun] loop (M4 WP4; arch → `HidItem.TextRun`), at
 * [TEXT_PACE_MS] between keys, checking the run's cancel flag between keys. The run is finished on every path, even if the link throws. On the device it runs on the HID thread
 * and blocks it for the whole text (about 24 ms a key); in the debug dry run, on its own thread against a link
 * that sends nothing ([HidHub.sendTextRun]).
 *
 * As for [SecretRun], the first failed send is the only drop a run can see: the link's readiness is checked
 * once, before the run ([dispatch]), and every link change waits behind the run on the HID thread.
 */
object TextRunner {
    /**
     * The pause between a text run's keys, on top of the report gaps: none. WP1 (2026-12-15) typed 1,749 keys
     * at M2's timing (press, 12 ms, release, 12 ms) with none lost or repeated (`probes.md` §M4 WP1).
     */
    const val TEXT_PACE_MS = 0L

    /**
     * What the HID thread does with a text run, given [LinkController]'s answer to it ([actions]): when the
     * link isn't ready (no `Send`), it runs the refusal's actions through [exec] and finishes the run as
     * refused, with nothing typed. Otherwise it runs the other actions, then [type]s it.
     */
    fun dispatch(
        run: HidItem.TextRun,
        actions: List<LinkController.Action>,
        exec: (List<LinkController.Action>) -> Unit,
        type: (HidItem.TextRun) -> TextResult,
    ): TextResult {
        if (actions.none { it is LinkController.Action.Send }) {
            exec(actions)
            val refused = TextResult.Refused(run.size)
            run.finish(refused)
            return refused
        }
        exec(actions.filterNot { it is LinkController.Action.Send })
        return type(run)
    }

    fun run(
        run: HidItem.TextRun,
        link: KeyLink,
    ): TextResult {
        var sent = 0
        try {
            val total = run.size
            val outcome =
                KeyRun.type(
                    size = total,
                    packed = run::packed,
                    paceMs = TEXT_PACE_MS,
                    link = link,
                    progress = { sent = it },
                    cancelled = { run.isCancelled },
                )
            val result =
                when (outcome) {
                    is KeyRun.Outcome.Completed -> TextResult.Typed(total)
                    is KeyRun.Outcome.Dropped -> TextResult.Dropped(outcome.sent, total)
                    is KeyRun.Outcome.Cancelled -> TextResult.Stopped(outcome.sent, total)
                }
            run.finish(result)
            return result
        } finally {
            // Only reached first if the link threw: finish is a no-op after the line above.
            run.finish(TextResult.Dropped(sent, run.size))
        }
    }
}
