package com.claudesk.companion

import com.claudesk.companion.speech.AudioSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Every switch a device check can flip, in one place. **Only `src/debug` sets them** (`DebugOverrides`,
 * `CompanionDebugExtras`, the probes) and tests; `src/main` only reads, which `scripts/test-verify-auto.sh` pins, so a
 * release build always runs on the values below. Memory only: a process restart clears them.
 */
object DebugHooks {
    private val _dryRun = MutableStateFlow(false)

    /**
     * `--ez hidDryRun true`: nothing goes to the Mac. Each send logs one summary line instead (item kinds and counts,
     * never usages or text), so a phone-side check can tap Gboard with the link up and type nothing on the shared Mac.
     */
    var dryRun: Boolean
        get() = _dryRun.value
        set(on) {
            _dryRun.value = on
        }

    /** [dryRun] for the UI, which shows `HidHub.DRY_RUN_BANNER` while it is on. */
    val dryRunState: StateFlow<Boolean> = _dryRun.asStateFlow()

    /** `--ei idleStopSec N`: the idle stop time, for the keyboard service and the link. */
    @Volatile
    var idleStopMs: Long? = null

    /** `--es fakePairedMac <addr>`: stands in for the remembered Mac; never stored. */
    @Volatile
    var fakePairedMac: String? = null

    /** `--es dictationAudio <file>`: the next dictations read this instead of the microphone. */
    @Volatile
    var audioOverride: (() -> AudioSource)? = null

    /** `--ei sendSwipeDp N`: the Dictate/Send key's swipe threshold. */
    @Volatile
    var sendSwipeDp: Int? = null

    /**
     * `--ei scrollFlingDp N`: the next release on the scroll strip flings at N dp/s, whatever the finger's own speed,
     * since adb's touch stream is too slow to flick. Used once ([takeFling]).
     */
    @Volatile
    var flingDpPerSec: Int = 0

    fun takeFling(): Int = flingDpPerSec.also { flingDpPerSec = 0 }

    /** `--ez rcRecordOpen true`: the RC key logs that it would open the Claude app, and doesn't. */
    @Volatile
    var recordSessionOpen = false

    /** `--ei imeInputType N` / `--ei imeOptions N`: what "Type here" reports to the keyboard until reset (null). */
    @Volatile
    var imeInputType: Int? = null

    @Volatile
    var imeOptions: Int? = null
}
