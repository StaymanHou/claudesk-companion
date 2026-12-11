package com.claudesk.companion.hid

/**
 * When the service gives up the HID registration after the UI has gone (spec AC18; pure, `IdleStopPolicyTest`).
 * The countdown starts when the UI goes to the background and is cancelled when it comes back; at
 * [limitMs] (10 min by default, a DataStore setting) the service unregisters and stops. A UI that comes and
 * goes several times keeps the time it first left: only a return cancels.
 */
class IdleStopPolicy(
    private val limitMs: () -> Long,
    private val now: () -> Long,
) {
    private var goneSince: Long? = null

    /** The UI went to the background: returns the delay until [shouldStop] becomes true. */
    fun onUiGone(): Long {
        val since = goneSince ?: now().also { goneSince = it }
        return (limitMs() - (now() - since)).coerceAtLeast(0)
    }

    /** The UI is back: no stop. */
    fun onUiBack() {
        goneSince = null
    }

    fun shouldStop(): Boolean = goneSince?.let { now() - it >= limitMs() } ?: false
}
