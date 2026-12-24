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

    private val _notice = MutableStateFlow<HidNotice?>(null)

    /** The last refused-input or failed-connect notice for the connection strip; null when none. */
    val notice: StateFlow<HidNotice?> = _notice.asStateFlow()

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
        // Refused, not queued behind the password (prior visible-block-over-silent-buffer).
        refusal(items.size)?.let { return it }
        if (debugDryRun) {
            log("HID dry-run: ${summary(items)}")
            return SendOutcome.DryRun
        }
        return deliver(items)
    }

    /** Refuse input while the stored password types: a log line and the strip's notice. */
    private fun refusal(items: Int): SendOutcome? {
        if (busy() == null) return null
        log("HID input refused (typing the password, $items items)")
        setNotice(TYPING_PASSWORD)
        return SendOutcome.Refused
    }

    private fun deliver(items: List<HidItem>): SendOutcome {
        if (busy() != null) {
            setNotice(TYPING_PASSWORD)
            return SendOutcome.Refused
        }
        // Nothing reaches the Mac during a dry run, whatever path got here (a trackpad gesture that started before it).
        if (debugDryRun) return SendOutcome.DryRun
        val s = service
        val taken = s?.enqueue(items) ?: 0
        if (taken < items.size) {
            setNotice(if (taken == 0) NOT_RUNNING else STOPPED_PARTWAY)
            return SendOutcome.NotRunning
        }
        return SendOutcome.Queued
    }

    private val runLock = Any()

    /** The stored password's run of keys typing now, if any; every other input is refused. */
    @Volatile
    private var runInFlight: HidItem.Secret? = null
    private var runSince = 0L

    /** The clock for a run's safety deadline (monotonic ms); tests swap it. */
    internal var nowMs: () -> Long = { System.nanoTime() / 1_000_000 }

    /**
     * Type the stored password's keys on the Mac as one item (M3 WP4; arch → Unlocker). [secret] reports
     * its result once, from whichever thread ends it (the HID thread for a real run), and its keys are
     * zeroed on every path:
     * - **dry run:** nothing is sent; one `HID dry-run: secret: N keys` line, reported as typed;
     * - another secret still typing: refused;
     * - no running service: refused as not running, with the strip's notice;
     * - otherwise queued, and until it reports, every other input is refused with [TYPING_PASSWORD].
     */
    fun sendSecret(secret: HidItem.Secret) {
        if (debugDryRun) {
            log("HID dry-run: secret: ${secret.size} keys")
            secret.finish(SecretResult.Typed(secret.size))
            return
        }
        // Results (callbacks) are reported only after the lock is released, so a caller's callback can never
        // run under the hub's lock.
        var expired: HidItem.Secret? = null
        var blocked = false
        synchronized(runLock) {
            expired = expireLocked()
            blocked = runInFlight != null
            if (!blocked) {
                runInFlight = secret
                runSince = nowMs()
                secret.afterFinish = {
                    synchronized(runLock) { if (runInFlight === secret) runInFlight = null }
                }
            }
        }
        expired?.let(::finishExpired)
        if (blocked) {
            log("HID secret refused (another is still typing)")
            secret.finish(SecretResult.Refused(secret.size))
            return
        }
        val s = service
        if (s == null || s.enqueue(listOf(secret)) == 0) {
            setNotice(NOT_RUNNING)
            secret.finish(SecretResult.NotRunning(secret.size))
        }
    }

    /** Whether a secret is being typed now, so other input is refused. */
    fun typingSecret(): Boolean = busy() != null

    /** The secret typing now, if any, after the safety deadline has had its say. */
    private fun busy(): HidItem.Secret? {
        var expired: HidItem.Secret? = null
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
     * Finish a secret whose result never came. Its keys are zeroed too: a HID thread that quit without running it
     * never will, and if it is somehow still typing, the rest of the keys go out as nothing.
     */
    private fun finishExpired(run: HidItem.Secret) = run.finish(SecretResult.NotRunning(run.size))

    /**
     * Safety net: a result that never comes (the HID thread gone without running it) must not block the
     * keyboard for good. A full secret takes about size × 64 ms. Returns the
     * expired run, for the caller to finish once the lock is released.
     */
    private fun expireLocked(): HidItem.Secret? {
        val run = runInFlight ?: return null
        val budget = run.size * SECRET_MS_PER_KEY + SECRET_GRACE_MS
        if (nowMs() - runSince <= budget) return null
        log("HID secret: no result in time, input unblocked")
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
                setNotice(n)
            }
            is TypeResult.Typed ->
                if (untypableNotice != null && _notice.value?.text == untypableNotice) {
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
        service?.reconnect() ?: run { setNotice(NOT_RUNNING) }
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
    internal fun setStateIfNoService(s: HidState) {
        if (service == null) _state.value = s
    }

    internal fun setNotice(text: String?) {
        _notice.value = text?.let { HidNotice(it) }
    }

    /** The connect attempt gave up: the strip says so and offers Reconnect. */
    internal fun connectFailed() {
        _notice.value = HidNotice(CONNECT_FAILED, offersReconnect = true)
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

    // Nothing is ever queued (prior visible-block-over-silent-buffer): a notice says what wasn't sent.

    /** Shown on screen for the whole dry run; `dry_tap` (scripts/lib-adb-guard.sh) refuses to tap without it. */
    const val DRY_RUN_BANNER = "Dry run — nothing reaches the Mac"

    const val NOT_RUNNING = "Keyboard service not running — nothing sent"
    const val STOPPED_PARTWAY = "Keyboard service stopped — only part of that was sent"
    const val TYPING_PASSWORD = "Typing the password — nothing else sent"

    private const val SECRET_MS_PER_KEY = 200L
    private const val SECRET_GRACE_MS = 10_000L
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

/** One line under the strip's state. [offersReconnect]: the connect gave up, so the strip's button is Reconnect. */
data class HidNotice(
    val text: String,
    val offersReconnect: Boolean = false,
)

/** What became of one [HidHub.send]. */
enum class SendOutcome {
    /** Handed to the running service's queue. */
    Queued,

    /** The debug dry run: logged, nothing sent. */
    DryRun,

    /** Refused while the stored password types (nothing queued behind it). */
    Refused,

    /** No running service took it, or not all of it; the strip says which. */
    NotRunning,
}

/**
 * What [HidHub] asks of the running service. [HidService] is the one implementation; the seam lets the
 * hub's ownership and notice rules be tested without an Android service.
 */
interface HidLink {
    /** Queue [items] in order (any thread); how many were taken: fewer than all once the link's thread has quit. */
    fun enqueue(items: List<HidItem>): Int

    fun stopByUser()

    fun openPairingWindow(seconds: Int)

    fun forgetMac()

    fun reconnect()

    fun onUiVisibility(visible: Boolean)
}
