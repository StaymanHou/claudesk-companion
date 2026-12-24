package com.claudesk.companion.hid

/**
 * The link to the Mac as pure decisions (arch: "Connect and readiness", revised 2026-12-11).
 *
 * - **Block, don't buffer** (prior `visible-block-over-silent-buffer`): input is sent only when the link is
 *   [Phase.Ready]; otherwise it is refused at once with a visible notice and never queued. Buffered keys
 *   flushed at Bluetooth CONNECTED reached the Mac only partly (Phase 2 verify-human).
 * - **Ready ≠ connected:** after CONNECTED the link settles for [settleMs] before it is ready. Measured on
 *   the Pixel 8a + the Mac (3 trials): the Mac's setProtocol arrives 8–16 ms and its HID device appears
 *   57–82 ms after CONNECTED, so 300 ms is about 3× the worst case.
 * - **Proactive connect:** [requestConnect] (the UI is in front, or Reconnect) connects with nothing
 *   queued. One retry at [retryAtMs]; after [timeoutMs] (5 s by default) the attempt fails and the strip offers Reconnect.
 * - **Wake log** (the WP6 soak instrument): one line per requested connect, "ready in N ms" or "failed".
 *
 * Not thread-safe: `HidService` calls it only from its HID thread. [now] is injected for tests.
 */
class LinkController(
    private val timeoutMs: () -> Long,
    private val retryAtMs: Long = DEFAULT_RETRY_AT_MS,
    private val settleMs: Long = DEFAULT_SETTLE_MS,
    private val now: () -> Long,
) {
    enum class Phase { Down, Connecting, Settling, Ready }

    enum class Refusal { NotReady, NoPairedMac }

    sealed interface Action {
        /** Send this item now (the link is ready). */
        data class Send(
            val item: HidItem,
        ) : Action

        /** Ask the stack to connect to the paired Mac. */
        data object Connect : Action

        /** Call [onTick] again after [delayMs]. */
        data class Schedule(
            val delayMs: Long,
        ) : Action

        /** One log line (the wake log). */
        data class Log(
            val line: String,
        ) : Action

        /** Input was not sent (nothing is queued); the UI shows why. */
        data class Refused(
            val reports: Int,
            val reason: Refusal,
        ) : Action

        /** The requested connect didn't come up in time; the UI offers Reconnect. */
        data object Failed : Action

        /** The link became ready for keys. */
        data object Ready : Action
    }

    var phase: Phase = Phase.Down
        private set

    private var connectStartedAt: Long? = null

    // This attempt's own limit: the setting can change while it runs, and the last tick is scheduled from it.
    private var connectTimeoutMs = 0L
    private var settleStartedAt: Long? = null
    private var retried = false

    fun onInput(
        item: HidItem,
        hasPairedMac: Boolean,
    ): List<Action> {
        if (phase == Phase.Ready) return listOf(Action.Send(item))
        if (!hasPairedMac) return listOf(Action.Refused(item.reportCount(), Refusal.NoPairedMac))
        return listOf(Action.Refused(item.reportCount(), Refusal.NotReady)) + requestConnect(hasPairedMac)
    }

    /** Connect now if the link is down (UI in front, Reconnect, or input while down). Sends nothing. */
    fun requestConnect(hasPairedMac: Boolean): List<Action> {
        if (phase != Phase.Down || !hasPairedMac) return emptyList()
        phase = Phase.Connecting
        connectStartedAt = now()
        retried = false
        val timeout = timeoutMs()
        connectTimeoutMs = timeout
        return buildList {
            add(Action.Connect)
            if (retryAtMs < timeout) add(Action.Schedule(retryAtMs))
            add(Action.Schedule(timeout))
        }
    }

    /** Bluetooth reports the Mac connected (ours or host-initiated): settle before keys. */
    fun onConnected(): List<Action> {
        if (phase == Phase.Settling || phase == Phase.Ready) return emptyList()
        phase = Phase.Settling
        settleStartedAt = now()
        return listOf(Action.Schedule(settleMs))
    }

    /** The link is gone (the Mac dropped it, or a report failed to send). Nothing is re-queued. */
    fun onDisconnected() {
        phase = Phase.Down
        connectStartedAt = null
        settleStartedAt = null
    }

    fun onTick(): List<Action> {
        val t = now()
        when (phase) {
            Phase.Settling -> {
                val since = settleStartedAt ?: return emptyList()
                if (t - since < settleMs) return emptyList()
                phase = Phase.Ready
                val started = connectStartedAt
                connectStartedAt = null
                val line =
                    if (started != null) "HID connect requested → ready in ${t - started} ms" else "HID link ready (Mac-initiated)"
                return listOf(Action.Log(line), Action.Ready)
            }
            Phase.Connecting -> {
                val started = connectStartedAt ?: return emptyList()
                val elapsed = t - started
                if (elapsed >= connectTimeoutMs) {
                    phase = Phase.Down
                    connectStartedAt = null
                    return listOf(Action.Log("HID connect failed after $elapsed ms"), Action.Failed)
                }
                if (elapsed >= retryAtMs && !retried) {
                    retried = true
                    return listOf(Action.Connect)
                }
                return emptyList()
            }
            else -> return emptyList()
        }
    }

    companion object {
        // 5 s (operator, 2026-12-11): connects took 0.7–3.3 s on the Pixel; after a Bluetooth restart the Mac
        // answered at 2.97 s, too close to the first 3 s value.
        const val DEFAULT_TIMEOUT_MS = 5_000L
        const val DEFAULT_RETRY_AT_MS = 1_500L
        const val DEFAULT_SETTLE_MS = 300L
    }
}
