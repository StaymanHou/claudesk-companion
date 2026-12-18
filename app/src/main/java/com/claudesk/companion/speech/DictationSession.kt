package com.claudesk.companion.speech

import com.claudesk.companion.hid.TextResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Near-streaming dictation (M4 WP5; arch → Dictation), pure: no Android imports, unit-tested over fake events.
 *
 * [start] listens through [port]; each committed segment, after [VocabularyFixups], goes to [sink] as one text
 * run at the Prompt editor's caret, joined to the text before it by one space (none after a line break or
 * right after the companion's own Send). One run at a time: a segment that arrives while the previous one types
 * **waits here, in order**, and goes from that run's result. That is a pipeline of the operator's own speech,
 * not input queued for a link that isn't ready.
 *
 * [stop] closes the audio; the segments still coming up to [RecognizerEvent.End] are typed (they're what the
 * operator said). A run that ends short (`Dropped`, `Stopped`, `Refused`, `NotRunning`) or [linkLost] ends the
 * dictation at once: listening stops, nothing waiting is typed or retried later (prior
 * `visible-block-over-silent-buffer`), and the words that weren't typed are kept in [DictationView.unsent] for
 * the screen to show until the next [start] (spec AC 10: show, don't retry).
 *
 * **Stop, then send** (M4 WP9): [armSend] while dictation is active (stopping it first if it listens) holds one
 * send, which runs only at a **clean end**: the recognizer's [RecognizerEvent.End] came, every segment typed in
 * full and none waits. A drop or a short run, a recognizer error, the [endTimeout], or [cancelSend] (a tap, the
 * mode left) cancels it, and the reason stays in [DictationView.sendCancelled] until the next [start]. Never an
 * automatic Send: the operator's swipe armed it.
 *
 * **One thread:** every call, and the sink's result callbacks, must come on one thread (the main thread: the
 * hub posts the HID thread's results there). The sink may also call back synchronously.
 *
 * Logs carry counts and states only, never text (M4 rule).
 */
class DictationSession(
    private val port: RecognizerPort,
    private val sink: TextSink,
    private val log: (String) -> Unit = {},
    private val keyCount: (String) -> Int = { it.codePointCount(0, it.length) },
) {
    private val _view = MutableStateFlow(DictationView())

    /** What the Dictate key shows, and whether dictation is active (for the key gating). */
    val view: StateFlow<DictationView> = _view.asStateFlow()

    private var phase: Phase = Phase.Done
    private var recognizer: String? = null
    private var partial = ""
    private var error: String? = null
    private var unsent: String? = null

    // The armed send (M4 WP9): run once at a clean end, or cancelled with a reason.
    private var sendDue: (() -> Unit)? = null
    private var sendCancelled: String? = null

    // Each waiting segment with its fixup count (for the log line when it types).
    private val waiting = ArrayDeque<Pair<String, Int>>()
    private var typing: String? = null
    private var segments = 0

    /**
     * Which dictation this is: bumped by every [start]. A timer that belongs to an earlier dictation (its
     * [endTimeout]) must not end a later one (review CRITICAL, 2026-12-16).
     */
    var generation = 0
        private set
    private var portLive = false
    private var pumping = false
    private var wasActive = false

    // Whether the caret is known to follow a line break or an empty Prompt (no leading space then).
    private var atBreak = false

    private enum class Phase { Listening, Finishing, Done, Failed, Dropped }

    /** Start listening. False (and nothing happens) while a dictation is still active. */
    fun start(): Boolean {
        if (_view.value.active) return false
        generation++
        phase = Phase.Listening
        recognizer = null
        partial = ""
        error = null
        unsent = null
        sendDue = null
        sendCancelled = null
        segments = 0
        portLive = true
        log("dictation: listening")
        publish()
        port.start(::onEvent)
        return true
    }

    /** The operator's stop tap: close the audio; the last segments still type. */
    fun stop(reason: String = "tap") {
        if (phase != Phase.Listening) return
        phase = Phase.Finishing
        log(if (reason == "tap") "dictation: stop" else "dictation: stop reason=$reason")
        publish()
        port.stop()
    }

    /**
     * The operator's swipe while dictation is active: hold [send] until a clean end (see the class doc), stopping
     * first if it still listens. False (nothing armed) when idle, or once the dictation has dropped or failed,
     * since it can no longer end cleanly. A second arm while one is held keeps the first.
     */
    fun armSend(send: () -> Unit): Boolean {
        if (!_view.value.active || phase == Phase.Dropped || phase == Phase.Failed) return false
        if (sendDue != null) return true
        sendDue = send
        sendCancelled = null
        log("dictation: send armed")
        if (phase == Phase.Listening) stop("send") else publish()
        return true
    }

    /** Drop the armed send ([reason]: `tap`, `left`, …); whatever is typing still finishes. */
    fun cancelSend(reason: String) {
        if (dropSend(reason)) publish()
    }

    // Cancel the armed send without publishing (the caller publishes its own state change). True if one was armed.
    private fun dropSend(reason: String): Boolean {
        if (sendDue == null) return false
        sendDue = null
        sendCancelled = reason
        log("dictation: send cancelled reason=$reason")
        return true
    }

    /**
     * The dictation [generation] didn't end in time after [stop]: release the recognizer; segments already
     * received still type. Ignored when a later dictation has started since (its own timer covers it).
     */
    fun endTimeout(generation: Int) {
        if (generation != this.generation || phase != Phase.Finishing) return
        log("dictation: end timeout")
        // The recognizer never finished, so the last words may be missing: never send a cut-off prompt.
        dropSend("timeout")
        phase = Phase.Done
        destroyPort()
        publish()
    }

    /** The HID link went down: end now, keep what wasn't typed for the screen. */
    fun linkLost() {
        if (!_view.value.active || phase == Phase.Dropped) return
        log("dictation: link lost")
        enterDropped()
        // A segment still typing reports its own result first, so its untyped rest goes ahead of the waiting ones.
        if (typing == null) finishDrop(typingRest = null) else publish()
    }

    /** ⏎ (a newline in the Prompt editor) was typed between segments: no space before the next one. */
    fun noteNewline() {
        atBreak = true
    }

    /** A token key typed a character between segments: the next segment is joined with a space. */
    fun noteTyped() {
        atBreak = false
    }

    /** The companion's own Send went out: the Prompt is empty, so the next dictation starts with no space. */
    fun notePromptSent() {
        atBreak = true
    }

    private fun onEvent(e: RecognizerEvent) {
        if (!portLive) return
        when (e) {
            is RecognizerEvent.Ready -> {
                recognizer = e.recognizer
                log("dictation: start recognizer=${e.recognizer}")
            }
            is RecognizerEvent.Partial -> partial = e.text
            is RecognizerEvent.Segment -> {
                partial = ""
                val (text, fixups) = VocabularyFixups.applyCounting(e.text.trim())
                if (text.isNotEmpty()) {
                    waiting.addLast(text to fixups)
                    if (typing != null) log("dictation: waiting=${waiting.size}")
                }
            }
            RecognizerEvent.End -> {
                phase = Phase.Done
                destroyPort()
            }
            is RecognizerEvent.Error -> {
                error = e.name
                phase = Phase.Failed
                log("dictation: error=${e.name}")
                dropSend("error")
                destroyPort()
            }
        }
        pump()
    }

    // Send the next waiting segment when nothing types. Re-entrant safe: a sink that answers synchronously
    // lands in onDelivered, whose pump() returns at once and lets this loop carry on.
    private fun pump() {
        if (pumping) {
            publish()
            return
        }
        pumping = true
        try {
            while (typing == null && waiting.isNotEmpty() && phase != Phase.Dropped) {
                val (segment, fixups) = waiting.removeFirst()
                // No space after a line break, or before a segment that starts with punctuation (M4 WP9).
                val text = (if (atBreak || segment.first() in CLOSING_PUNCTUATION) "" else " ") + segment
                typing = text
                segments++
                // marks: the punctuation the recognizer added (M4 WP9 formatting), a count only, never the text.
                log("dictation: segment $segments keys=${keyCount(text)} fixups=$fixups marks=${text.count { it in MARKS }}")
                sink.deliver(text) { r -> onDelivered(text, r) }
            }
        } finally {
            pumping = false
        }
        // The clean end (the recognizer ended, nothing types or waits) takes the armed send, so the idle view
        // published here no longer shows it armed; the send runs once, after `idle`.
        val due = sendDue?.takeIf { phase == Phase.Done && typing == null && waiting.isEmpty() }
        if (due != null) sendDue = null
        publish()
        if (due != null) {
            log("dictation: send")
            due()
        }
    }

    private fun onDelivered(
        text: String,
        r: TextResult,
    ) {
        if (typing !== text) return
        typing = null
        when {
            r !is TextResult.Typed -> {
                enterDropped()
                finishDrop(typingRest = rest(text, r))
            }
            phase == Phase.Dropped -> {
                atBreak = text.endsWith('\n')
                finishDrop(typingRest = null)
            }
            else -> atBreak = text.endsWith('\n')
        }
        pump()
    }

    // Listening ends at once; nothing more is sent (pump stops at Dropped).
    private fun enterDropped() {
        if (phase == Phase.Dropped) return
        if (phase == Phase.Listening || phase == Phase.Finishing) destroyPort()
        phase = Phase.Dropped
        partial = ""
        dropSend("drop")
    }

    // Keep what wasn't typed, in spoken order, for the screen: never typed, never retried.
    private fun finishDrop(typingRest: String?) {
        val parts = listOfNotNull(typingRest) + waiting.map { it.first }
        waiting.clear()
        atBreak = false
        unsent = parts.filter { it.isNotBlank() }.joinToString(" ") { it.trim() }.ifEmpty { null }
        log("dictation: dropped unsent=${unsent?.let(keyCount) ?: 0} keys")
        publish()
    }

    // The part of a short run that wasn't typed: from the character whose keys weren't all sent. [sent] counts
    // keys, and a character can take two (a dead-key accent) or none (untypable, skipped by the run), so walk
    // the text by [keyCount]; a character cut halfway is shown whole. NotRunning's sent count is unknown, so
    // the whole segment is shown.
    private fun rest(
        text: String,
        r: TextResult,
    ): String {
        val sent = if (r is TextResult.NotRunning) 0 else r.sent
        var keys = 0
        var i = 0
        while (i < text.length) {
            val end = text.offsetByCodePoints(i, 1)
            val k = keyCount(text.substring(i, end))
            if (keys + k > sent) break
            keys += k
            i = end
        }
        return text.substring(i)
    }

    private fun destroyPort() {
        if (!portLive) return
        portLive = false
        port.destroy()
        log("dictation: recognizer destroyed")
    }

    private fun publish() {
        val v =
            DictationView(
                listening = phase == Phase.Listening,
                finishing = phase == Phase.Finishing,
                recognizer = recognizer,
                partial = partial,
                waiting = waiting.size,
                typing = typing != null,
                error = if (phase == Phase.Failed) error else null,
                unsent = if (phase == Phase.Dropped) unsent else null,
                sendArmed = sendDue != null,
                sendCancelled = sendCancelled,
            )
        _view.value = v
        if (wasActive && !v.active) log("dictation: idle")
        wasActive = v.active
    }
}

/** Marks that attach to the word before them: a segment starting with one is joined without a space. */
private const val CLOSING_PUNCTUATION = ".,;:?!"

/** The punctuation a segment's `marks=` count covers in the log. */
private const val MARKS = ".,;:?!"

/** Types one segment and reports its result once (on the session's thread, or synchronously). */
fun interface TextSink {
    fun deliver(
        text: String,
        onResult: (TextResult) -> Unit,
    )
}

/** What the Dictate key shows (spec AC 13) and whether dictation is active (spec AC 7–9). */
data class DictationView(
    val listening: Boolean = false,
    val finishing: Boolean = false,
    /** `ondevice` or `default`, once listening began. */
    val recognizer: String? = null,
    val partial: String = "",
    /** Segments waiting behind the one typing. */
    val waiting: Int = 0,
    val typing: Boolean = false,
    /** The recognizer's error name, until the next start. */
    val error: String? = null,
    /** The words a link drop left untyped, until the next start: shown, never typed. */
    val unsent: String? = null,
    /** A swipe armed a send for the clean end (M4 WP9). */
    val sendArmed: Boolean = false,
    /** Why an armed send was cancelled (`drop`, `error`, `timeout`, `tap`, `left`), until the next start. */
    val sendCancelled: String? = null,
) {
    /** Listening, finishing, or segments typing or waiting: focus-moving keys and Send are off. */
    val active: Boolean get() = listening || finishing || typing || waiting > 0
}
