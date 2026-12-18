package com.claudesk.companion.hid

import android.content.Context
import android.util.Log
import com.claudesk.companion.AppInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The process-wide handle on the HID link: the UI reads [state], [notice] and [userStopped] and calls
 * [send], [disconnect], [connect] and [reconnect]; the running [HidService] attaches itself here. Keeping
 * it in one place means the UI never needs a bound-service connection, and input sent while no service
 * runs is dropped with a notice rather than lost silently.
 */
object HidHub {
    private val _state = MutableStateFlow<HidState>(HidState.Unregistered)
    val state: StateFlow<HidState> = _state.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)

    /** The last refused-input or failed-connect notice for the connection strip; null when none. */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _userStopped = MutableStateFlow(false)

    /**
     * The operator tapped Disconnect. Holds until they tap Connect or the process starts fresh (spec
     * Assumed #7): coming back to the app does not undo it.
     */
    val userStopped: StateFlow<Boolean> = _userStopped.asStateFlow()

    private val _paired = MutableStateFlow(true)

    /** Whether a Mac is remembered (the strip offers Pair when not). */
    val paired: StateFlow<Boolean> = _paired.asStateFlow()

    private val _pairing = MutableStateFlow<String?>(null)

    /** The Mac panel's pairing / forget message (instructions while discoverable, the bond-removal steps after Forget). */
    val pairing: StateFlow<String?> = _pairing.asStateFlow()

    @Volatile
    private var service: HidLink? = null

    private val presence = UiPresence()

    /** Whether any app activity is started (MainActivity onStart/onStop); drives the idle stop. */
    val uiVisible: Boolean
        get() = synchronized(presence) { presence.visible }

    /** Debug builds only (MainActivity `--ei idleStopSec N`): overrides the idle stop time. Memory only. */
    @Volatile
    var debugIdleStopMs: Long? = null

    /** Debug builds only (`--es fakePairedMac <addr>`): stands in for the remembered Mac. Memory only, never stored. */
    @Volatile
    var debugFakePairedMac: String? = null

    /**
     * Debug builds only (`--ez hidDryRun true`): nothing goes to the Mac. Each [send] logs one summary line
     * instead (item kinds and counts, never usages or text), so a phone-side check can tap Gboard with the
     * link up and type nothing on the shared Mac. Memory only.
     */
    var debugDryRun: Boolean
        get() = _dryRun.value
        set(on) {
            _dryRun.value = on
        }

    private val _dryRun = MutableStateFlow(false)

    /** [debugDryRun] for the UI, which shows [DRY_RUN_BANNER] while it is on. */
    val dryRun: StateFlow<Boolean> = _dryRun.asStateFlow()

    /** Where the hub's log lines go (tag `Companion`); tests swap it. */
    internal var log: (String) -> Unit = { Log.i(AppInfo.LOG_TAG, it) }

    // The notice sendText last set for untypable characters, so the next fully typed text can clear it.
    @Volatile
    private var untypableNotice: String? = null

    private val _inputSeq = MutableStateFlow(0)

    /**
     * Counts the operator's input reaching the hub ([send], each pointer gesture), dry run included, never
     * the stored password ([sendSecret]). The Unlock key's "⏎ Log in" offer ends when it moves (M3 WP4).
     */
    val inputSeq: StateFlow<Int> = _inputSeq.asStateFlow()

    /**
     * Queue [items] for the Mac, in order. With no running service (or one that has just quit) nothing is
     * sent, and the strip says so. The result says which (M4 WP3: Companion keys give a `Reject` haptic on a
     * press that wasn't sent); callers that don't need it ignore it.
     */
    fun send(items: List<HidItem>): SendOutcome {
        _inputSeq.update { it + 1 }
        // Refused, not queued behind the run (prior visible-block-over-silent-buffer). Checked before the dry
        // run, so a dry-run text run refuses other input as a real one does (M4 WP4 device check).
        refusal(items.size)?.let { return it }
        clearRunEndNotice()
        if (debugDryRun) {
            log("HID dry-run: ${summary(items)}")
            return SendOutcome.DryRun
        }
        return deliver(items)
    }

    /** Refuse input while a run of keys types: the log line and the strip's notice name which run. */
    private fun refusal(items: Int): SendOutcome? {
        val run = busy() ?: return null
        val what = if (run is HidItem.TextRun) "the prompt" else "the password"
        log("HID input refused (typing $what, $items items)")
        _notice.value = typingNotice(run)
        return SendOutcome.Refused
    }

    private fun typingNotice(run: HidItem): String = if (run is HidItem.TextRun) TYPING_PROMPT else TYPING_PASSWORD

    private fun deliver(items: List<HidItem>): SendOutcome {
        busy()?.let {
            _notice.value = typingNotice(it)
            return SendOutcome.Refused
        }
        // Nothing reaches the Mac during a dry run, whatever path got here: a trackpad gesture that started during
        // a dry-run text run takes the real path (so it is refused), and must not send for real once the run ends.
        if (debugDryRun) return SendOutcome.DryRun
        val s = service
        if (s == null || !s.enqueue(items)) {
            _notice.value = NOT_RUNNING
            return SendOutcome.NotRunning
        }
        return SendOutcome.Queued
    }

    private val runLock = Any()

    /** The one run of keys typing now ([HidItem.Secret] or [HidItem.TextRun]); every other input is refused. */
    @Volatile
    private var runInFlight: HidItem? = null
    private var runSince = 0L

    /** The clock for a run's safety deadline (monotonic ms); tests swap it. */
    internal var nowMs: () -> Long = { System.nanoTime() / 1_000_000 }

    /**
     * Type the stored password's keys on the Mac as one item (M3 WP4; arch → Unlocker). [secret] reports
     * its result once, from whichever thread ends it (the HID thread for a real run), and its keys are
     * zeroed on every path:
     * - **dry run:** nothing is sent; one `HID dry-run: secret: N keys` line, reported as typed;
     * - another secret (or a text run) still typing: refused;
     * - no running service: refused as not running, with the strip's notice;
     * - otherwise queued, and until it reports, every other input is refused with [TYPING_PASSWORD].
     */
    fun sendSecret(secret: HidItem.Secret) {
        if (debugDryRun) {
            if (busy() is HidItem.TextRun) {
                log("HID secret refused (typing the prompt)")
                secret.finish(SecretResult.Refused(secret.size))
                return
            }
            log("HID dry-run: secret: ${secret.size} keys")
            secret.finish(SecretResult.Typed(secret.size))
            return
        }
        // Results (callbacks) are reported only after the lock is released, so a caller's callback can never
        // run under the hub's lock.
        var expired: HidItem? = null
        var blocker: HidItem? = null
        synchronized(runLock) {
            expired = expireLocked()
            blocker = runInFlight
            if (blocker == null) {
                runInFlight = secret
                runSince = nowMs()
                secret.afterFinish = {
                    synchronized(runLock) { if (runInFlight === secret) runInFlight = null }
                }
            }
        }
        expired?.let(::finishExpired)
        if (blocker != null) {
            val why = if (blocker is HidItem.TextRun) "typing the prompt" else "another is still typing"
            log("HID secret refused ($why)")
            secret.finish(SecretResult.Refused(secret.size))
            return
        }
        val s = service
        if (s == null || !s.enqueue(listOf(secret))) {
            _notice.value = NOT_RUNNING
            secret.finish(SecretResult.NotRunning(secret.size))
        }
    }

    /**
     * Debug dry run only (M4 WP5, `--ez dictationDropNext true`): the next dry-run text run ends `Dropped` after
     * half its keys, as a link drop mid-segment would, so a device check can see dictation's drop path without
     * breaking the real link. Consumed by that run; ignored outside the dry run.
     */
    @Volatile
    var debugDropNextTextRun: Boolean = false

    /**
     * Debug dry run only (M4 WP9, `--ei dryRunTextScale N`): the dry-run text run's sleeps are multiplied by N, so
     * a device check has time to tap while the last words of a dictation type. 1 = real timing. Ignored outside
     * the dry run (only the dry-run links read it).
     */
    @Volatile
    var debugDryRunTextScale: Int = 1

    /** Debug dry run only: the dry-run text run's sleeps (real time on the phone); tests swap it. */
    internal var dryRunSleep: (Long) -> Unit = { Thread.sleep(it) }

    /**
     * Type [text] on the Mac as **one** stoppable item (M4 WP4; arch → `HidItem.TextRun`): one dictated segment
     * (near-streaming). Untypable characters are named on the strip, as [sendText] does, and the typable rest is
     * typed. [onResult] gets the run's result once, from whichever thread ends it ([TextResult]); with nothing
     * typable it gets `Typed(0)` at once.
     * - **dry run:** nothing is sent. The same loop walks the keys at real timing on its own thread against a
     *   link that sends nothing, so the refusal of other input and [stopTextRun] behave as in a real run;
     *   it logs `HID dry-run: text: N keys`, then `HID dry-run: text: typed|stopped n/N`;
     * - another run (a secret, or text) still typing: refused (and its untypable characters aren't named);
     * - no running service: not running, with the strip's notice;
     * - otherwise queued; until it reports, every other input is refused with [TYPING_PROMPT]. [stopTextRun]
     *   stops it between keys.
     *
     * One run at a time: a caller with more text (e.g. the next dictated segment) sends it from [onResult],
     * never by queuing it here.
     */
    fun sendTextRun(
        text: CharSequence,
        onResult: (TextResult) -> Unit,
    ): TypeResult {
        _inputSeq.update { it + 1 }
        val r = KeyMapper.type(text)
        if (r.keys.isEmpty()) {
            noteUntypable(r)
            onResult(TextResult.Typed(0))
            return r
        }
        if (startTextRun(HidItem.TextRun(IntArray(r.keys.size) { KeyRun.pack(r.keys[it]) }, onResult))) noteUntypable(r)
        return r
    }

    /** Start [run]; false when another run holds the slot (then [run] is finished as refused). */
    private fun startTextRun(run: HidItem.TextRun): Boolean {
        var expired: HidItem? = null
        var blocker: HidItem? = null
        synchronized(runLock) {
            expired = expireLocked()
            blocker = runInFlight
            if (blocker == null) {
                runInFlight = run
                runSince = nowMs()
            }
        }
        expired?.let(::finishExpired)
        if (blocker != null) {
            log(if (blocker is HidItem.Secret) "HID text refused (typing the password)" else "HID text refused (another is still typing)")
            _notice.value = typingNotice(blocker)
            run.finish(TextResult.Refused(run.size))
            return false
        }
        // The hook goes on only once the run owns the slot, so a refused run can't touch the slot or the notice.
        run.afterFinish = { result ->
            synchronized(runLock) { if (runInFlight === run) runInFlight = null }
            runEnded(result)
        }
        clearRunEndNotice()
        if (debugDryRun) {
            log("HID dry-run: text: ${run.size} keys")
            val link = if (debugDropNextTextRun) droppingLink(run.size / 2) else dryRunLink
            debugDropNextTextRun = false
            Thread({
                val res = TextRunner.run(run, link)
                log("HID dry-run: text: ${outcomeWord(res)} ${res.sent}/${res.total}")
            }, "hid-dry-run-text").apply { isDaemon = true }.start()
            return true
        }
        val s = service
        if (s == null || !s.enqueue(listOf(run))) {
            _notice.value = NOT_RUNNING
            run.finish(TextResult.NotRunning(run.size))
        }
        return true
    }

    /** A dry-run link whose sends fail from key [after] on: a link drop mid-run, for the debug drop hook. */
    private fun droppingLink(after: Int) =
        object : KeyLink {
            private var presses = 0

            override fun send(
                id: Int,
                report: ByteArray,
            ): Boolean {
                // A key is a press report then a release report; count presses (any non-empty report).
                if (report.any { it != 0.toByte() }) presses++
                return presses <= after
            }

            override fun sleep(ms: Long) = dryRunSleep(ms * debugDryRunTextScale)
        }

    private val dryRunLink =
        object : KeyLink {
            override fun send(
                id: Int,
                report: ByteArray,
            ) = true

            override fun sleep(ms: Long) = dryRunSleep(ms * debugDryRunTextScale)
        }

    private fun outcomeWord(r: TextResult): String =
        when (r) {
            is TextResult.Typed -> "typed"
            is TextResult.Stopped -> "stopped"
            is TextResult.Dropped -> "dropped"
            is TextResult.Refused -> "refused"
            is TextResult.NotRunning -> "not running"
        }

    // The notice a stopped or dropped text run left, so the next input can clear it.
    @Volatile
    private var runEndNotice: String? = null

    /** What the strip says once a text run ends short; a full run clears the "typing" notice. */
    private fun runEnded(r: TextResult) {
        val n =
            when (r) {
                is TextResult.Stopped -> stoppedNotice(r.sent, r.total)
                is TextResult.Dropped -> droppedNotice(r.sent, r.total)
                else -> null
            }
        if (n != null) {
            runEndNotice = n
            _notice.value = n
        } else if (_notice.value == TYPING_PROMPT) {
            _notice.value = null
        }
    }

    private fun clearRunEndNotice() {
        val n = runEndNotice ?: return
        if (_notice.value == n) _notice.value = null
        runEndNotice = null
    }

    /**
     * Stop the text run typing now, before its next key. Reserved: no caller since M4 WP5 (dictation lets a
     * segment finish on stop or leave, and a drop ends the run by itself; there is no Stop button). Does nothing
     * when none types.
     */
    fun stopTextRun() {
        val run = busy() as? HidItem.TextRun ?: return
        log("HID text: stop requested")
        run.cancel()
    }

    /** Whether a secret is being typed now, so other input is refused. */
    fun typingSecret(): Boolean = busy() is HidItem.Secret

    /** Whether a text run is being typed now, so other input is refused (M4 WP4). */
    fun typingText(): Boolean = busy() is HidItem.TextRun

    /** The run of keys typing now, if any, after the safety deadline has had its say. */
    private fun busy(): HidItem? {
        var expired: HidItem? = null
        val run =
            synchronized(runLock) {
                expired = expireLocked()
                runInFlight
            }
        // Outside the lock (see sendSecret).
        expired?.let(::finishExpired)
        return run
    }

    /**
     * Finish a run whose result never came. A secret's keys are zeroed too: a HID thread that quit without
     * running it never will, and if it is somehow still typing, the rest of the keys go out as nothing. A text
     * run is cancelled too, so a loop still somehow typing stops at its next key.
     */
    private fun finishExpired(run: HidItem) {
        when (run) {
            is HidItem.Secret -> run.finish(SecretResult.NotRunning(run.size))
            is HidItem.TextRun -> {
                run.cancel()
                run.finish(TextResult.NotRunning(run.size))
            }
            else -> Unit
        }
    }

    /**
     * Safety net: a result that never comes (the HID thread gone without running it) must not block the
     * keyboard for good. A full secret takes about size × 64 ms, a text run about size × 24 ms. Returns the
     * expired run, for the caller to finish once the lock is released.
     */
    private fun expireLocked(): HidItem? {
        val run = runInFlight ?: return null
        val budget =
            when (run) {
                is HidItem.Secret -> run.size * SECRET_MS_PER_KEY + SECRET_GRACE_MS
                is HidItem.TextRun -> run.size * TEXT_MS_PER_KEY + TEXT_GRACE_MS
                else -> return null
            }
        if (nowMs() - runSince <= budget) return null
        val kind = if (run is HidItem.TextRun) "text" else "secret"
        log("HID $kind: no result in time, input unblocked")
        runInFlight = null
        return run
    }

    /**
     * A sink for one pointer gesture (WP5): its reports go to the same queue as keys, but it logs once per
     * gesture, not once per report ([PointerSink]). "Ready" is the strip's state: the link is up and the Mac
     * takes input.
     */
    fun openPointerSink(): PointerSink {
        _inputSeq.update { it + 1 }
        if (busy() == null) clearRunEndNotice()
        return HubPointerSink(
            // A gesture that starts while a run types takes the real path, so it is refused like any input,
            // dry run included (M4 WP4). `deliver` still sends nothing in a dry run if the run ends mid-gesture.
            dryRun = debugDryRun && busy() == null,
            linkReady = { _state.value == HidState.Connected && busy() == null },
            deliver = { deliver(listOf(it)) }, // its outcome isn't needed: a gesture logs one summary
            log = { log(it) },
        )
    }

    fun send(item: HidItem): SendOutcome = send(listOf(item))

    /**
     * Type [text] on the Mac (US layout, [KeyMapper]): every typable character is queued in order. Any
     * character that can't be typed is named on the strip ("Not sent: 🙂"), never dropped silently; the
     * next fully typed text clears that notice.
     */
    fun sendText(text: CharSequence): TypeResult {
        val r = KeyMapper.type(text)
        if (r.keys.isNotEmpty()) send(r.keys)
        noteUntypable(r)
        return r
    }

    /** Name [r]'s untypable characters on the strip, or clear the last such notice once a text types in full. */
    private fun noteUntypable(r: TypeResult) {
        when (r) {
            is TypeResult.Untypable -> {
                log("HID text untypable=${r.chars.size}")
                val n = notSent(r.chars)
                untypableNotice = n
                _notice.value = n
            }
            is TypeResult.Typed ->
                if (untypableNotice != null && _notice.value == untypableNotice) {
                    _notice.value = null
                    untypableNotice = null
                }
        }
    }

    /** Unregister and stop now (strip, Mac panel or notification). */
    fun disconnect() {
        _userStopped.value = true
        service?.stopByUser()
    }

    /** Undo [disconnect]: start the service again (from the foreground UI). */
    fun connect(context: Context) {
        _userStopped.value = false
        _notice.value = null
        HidService.start(context)
    }

    /** The phone is discoverable for [seconds] (Pair a Mac): the first computer that connects becomes the remembered Mac. */
    fun startPairing(seconds: Int) {
        _pairing.value = PAIRING_STEPS
        service?.openPairingWindow(seconds)
    }

    /** The discoverable request was refused or cancelled. */
    fun pairingCancelled() {
        _pairing.value = null
    }

    /** Forget this Mac: clear the remembered Mac, stop automatic adoption, drop the link. */
    fun forget() {
        _pairing.value = FORGET_STEPS
        service?.forgetMac()
    }

    /** Connect now if the link is down (Reconnect), sending nothing. */
    fun reconnect() {
        _notice.value = null
        service?.reconnect() ?: run { _notice.value = NOT_RUNNING }
    }

    fun uiStarted() {
        synchronized(presence) { presence.onStart() }?.let { service?.onUiVisibility(it) }
    }

    fun uiStopped() {
        synchronized(presence) { presence.onStop() }?.let { service?.onUiVisibility(it) }
    }

    internal fun attach(s: HidLink) {
        service = s
    }

    /** Whether [s] is the attached service, the only one allowed to write [state]. */
    internal fun isAttached(s: HidLink): Boolean = service === s

    internal fun detach(s: HidLink) {
        if (service === s) service = null
    }

    /** The attached service's state write; ignored from any other instance (an old one still tearing down). */
    internal fun setState(
        owner: HidLink,
        s: HidState,
    ) {
        if (service === owner) _state.value = s
    }

    /**
     * A state for while no service runs: the activity's "Bluetooth permission missing", or a torn-down
     * service's last word. Ignored while a service is attached, since that service owns the state.
     */
    fun setStateIfNoService(s: HidState) {
        if (service == null) _state.value = s
    }

    internal fun setNotice(text: String?) {
        _notice.value = text
    }

    internal fun setPaired(p: Boolean) {
        _paired.value = p
    }

    internal fun setPairingMessage(text: String?) {
        _pairing.value = text
    }

    /** The strip's notice for characters that couldn't be typed: each named once, in order. */
    fun notSent(chars: List<String>): String = "Not sent: " + chars.distinct().joinToString(" ")

    /** One dry-run line's body: item kinds and counts, never usages (they would spell the text). */
    fun summary(items: List<HidItem>): String {
        val keys = items.count { it is HidItem.Key }
        val chords = items.count { it is HidItem.Chord }
        val waits = items.count { it is HidItem.Wait }
        val pointers = items.count { it is HidItem.Pointer }
        return "${items.size} items (keys=$keys chords=$chords waits=$waits pointers=$pointers)"
    }

    // Nothing is ever queued (prior visible-block-over-silent-buffer): every notice says "nothing sent".

    /** Shown on screen for the whole dry run; `dry_tap` (scripts/lib-adb-guard.sh) refuses to tap without it. */
    const val DRY_RUN_BANNER = "Dry run — nothing reaches the Mac"

    const val NOT_RUNNING = "Keyboard service not running — nothing sent"
    const val TYPING_PASSWORD = "Typing the password — nothing else sent"
    const val TYPING_PROMPT = "Typing the prompt — nothing else sent"

    fun stoppedNotice(
        sent: Int,
        total: Int,
    ): String = "Stopped after $sent of $total keys — the rest wasn't sent"

    fun droppedNotice(
        sent: Int,
        total: Int,
    ): String = "Link dropped after $sent of $total keys — the rest wasn't sent"

    /** Whether [n] is a text run's stop/drop notice (the strip keeps it even when the link is Off). */
    fun isRunEndNotice(n: String): Boolean = n.startsWith("Stopped after ") || n.startsWith("Link dropped after ")

    private const val SECRET_MS_PER_KEY = 200L
    private const val SECRET_GRACE_MS = 10_000L

    // A text run's key takes about 24 ms (two 12 ms report gaps, a 0 ms pace); the budget is four times that.
    private const val TEXT_MS_PER_KEY = 100L
    private const val TEXT_GRACE_MS = 10_000L
    const val NOT_READY = "Not connected yet — nothing sent"
    const val CONNECT_FAILED = "Couldn't reach the Mac"
    const val NO_PAIRED_MAC = "No Mac paired — nothing sent"

    const val PAIRING_STEPS =
        "This phone is visible to the Mac. On the Mac: System Settings → Bluetooth → find this phone → Connect, " +
            "then confirm the same code on both. If Keyboard Setup Assistant opens, choose ANSI."
    const val PAIRED = "Paired with the Mac."
    const val PAIRING_TIMED_OUT = "Not paired: the phone is no longer visible. Tap Pair a Mac to try again."
    const val FORGET_STEPS =
        "Forgotten. To remove the pairing completely: on this phone, Settings → Connected devices → the Mac → Forget; " +
            "on the Mac, System Settings → Bluetooth → ⓘ next to this phone → Forget This Device."
}

/** What became of one [HidHub.send]. */
enum class SendOutcome {
    /** Handed to the running service's queue. */
    Queued,

    /** The debug dry run: logged, nothing sent. */
    DryRun,

    /** Refused while a run of keys types, the stored password or a text run (nothing queued behind it). */
    Refused,

    /** No running service took it; the strip says so. */
    NotRunning,
    ;

    /** Whether the press counts as made: queued, or logged in the dry run. */
    val sent: Boolean get() = this == Queued || this == DryRun
}

/**
 * What [HidHub] asks of the running service. [HidService] is the one implementation; the seam lets the
 * hub's ownership and notice rules be tested without an Android service.
 */
interface HidLink {
    /** Queue [items] in order (any thread); false when the link's thread has already quit and took nothing. */
    fun enqueue(items: List<HidItem>): Boolean

    fun stopByUser()

    fun openPairingWindow(seconds: Int)

    fun forgetMac()

    fun reconnect()

    fun onUiVisibility(visible: Boolean)
}
