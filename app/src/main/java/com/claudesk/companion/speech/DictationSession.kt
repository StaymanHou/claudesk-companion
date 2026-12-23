package com.claudesk.companion.speech

import com.claudesk.companion.link.LinkProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Near-streaming dictation (M4 WP5, over the Claudesk link since M5 WP8; arch → Dictation), pure: no Android imports,
 * unit-tested over fake events.
 *
 * [start] pins one workspace and listens through [port]; each committed segment, after [VocabularyFixups], goes to
 * [sink] for that workspace's Prompt, joined to the text before it as [Joining] says. One delivery at a time: a segment that arrives while the previous one is on its way
 * **waits here, in order**, and goes on that one's `ok`; one longer than protocol v1 takes goes in [TextPieces]. That is
 * a pipeline of the operator's own speech, not input queued for a link that isn't up.
 *
 * [stop] closes the audio; the segments still coming up to [RecognizerEvent.End] are delivered (they're what the
 * operator said). A delivery that fails or [linkLost] ends the dictation at once: listening stops, nothing waiting is
 * delivered or retried later (prior `visible-block-over-silent-buffer`), and the words are kept in
 * [DictationView.unsent] for the screen to show until the next [start] (spec AC 10: show, don't retry). When the piece
 * on its way got no clear answer it **may have arrived**: [DictationView.unconfirmed] says so, so the operator looks
 * before saying it again.
 *
 * **Stop, then send** (M4 WP9): [armSend] while dictation is active (stopping it first if it listens) holds one
 * send, which runs only at a **clean end**: the recognizer's [RecognizerEvent.End] came, every segment was delivered
 * and none waits. A failed delivery, a recognizer error, the [endTimeout], or [cancelSend] (a tap, the
 * mode left) cancels it, and the reason stays in [DictationView.sendCancelled] until the next [start]. Never an
 * automatic Send: the operator's swipe armed it.
 *
 * **One thread:** every call, and the sink's result callbacks, must come on one thread (the main thread: the
 * hub posts the link's results there). The sink may also call back synchronously.
 *
 * Logs carry counts and states only, never text (M4 rule).
 */
class DictationSession(
    private val port: RecognizerPort,
    private val sink: TextSink,
    private val log: (String) -> Unit = {},
) {
    private val _view = MutableStateFlow(DictationView())

    /** What the Dictate key shows, and whether dictation is active (for the key gating). */
    val view: StateFlow<DictationView> = _view.asStateFlow()

    private var phase: Phase = Phase.Done
    private var recognizer: String? = null
    private var partial = ""
    private var error: String? = null
    private var unsent: String? = null
    private var unconfirmed = false

    // The armed send (M4 WP9): run once at a clean end, or cancelled with a reason.
    private var sendDue: (() -> Unit)? = null
    private var sendCancelled: String? = null

    // Each waiting segment with its fixup count (for the log line when it types).
    private val waiting = ArrayDeque<Pair<String, Int>>()
    private var typing: Outgoing? = null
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

    /** The workspace this dictation goes to, pinned by [start]; it keeps its value until the next one. */
    var workspaceId: String? = null
        private set

    private var language = DictationLanguage.English

    // What each workspace's Prompt is known to end in; absent: ordinary text, or unknown.
    private val edges = mutableMapOf<String, Joining.Edge>()

    /** One segment on its way: the [piece] sent now and those still to follow. */
    private class Outgoing(
        val piece: String,
        val rest: List<String>,
    )

    private enum class Phase { Listening, Finishing, Done, Failed, Dropped }

    /** Start listening in [language], for [workspaceId]'s Prompt. False (and nothing happens) while a dictation is still active. */
    fun start(
        workspaceId: String,
        language: DictationLanguage = DictationLanguage.English,
    ): Boolean {
        if (_view.value.active) return false
        this.workspaceId = workspaceId
        this.language = language
        generation++
        phase = Phase.Listening
        recognizer = null
        partial = ""
        error = null
        unsent = null
        unconfirmed = false
        sendDue = null
        sendCancelled = null
        segments = 0
        portLive = true
        log("dictation: listening")
        publish()
        port.start(language, ::onEvent)
        return true
    }

    /** The last dictation's recognizer error has been dealt with: stop showing it. */
    fun clearError() {
        if (phase != Phase.Failed || _view.value.active) return
        phase = Phase.Done
        publish()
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

    /** The Claudesk link went down: end now, keep what wasn't delivered for the screen. */
    fun linkLost() {
        if (!_view.value.active || phase == Phase.Dropped) return
        log("dictation: link lost")
        enterDropped()
        // A segment on its way reports its own end first, so it goes ahead of the waiting ones.
        if (typing == null) finishDrop(outgoing = null) else publish()
    }

    /** ⏎ (a newline) went to [workspaceId]'s Prompt: no space before the next segment. */
    fun noteNewline(workspaceId: String) {
        edges[workspaceId] = Joining.Edge.Break
    }

    /** A key typed a character in [workspaceId]'s Prompt: the next segment is joined with a space. */
    fun noteTyped(workspaceId: String) {
        edges -= workspaceId
    }

    /** The companion's own Send emptied [workspaceId]'s Prompt, so its next dictation starts with no space. */
    fun notePromptSent(workspaceId: String) {
        edges[workspaceId] = Joining.Edge.Break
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
                // The fix-ups are English mishearings: Chinese speech goes as it was heard.
                val heard = e.text.trim()
                val (text, fixups) = if (language == DictationLanguage.English) VocabularyFixups.applyCounting(heard) else heard to 0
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

    // Deliver the next waiting segment when nothing is on its way. Re-entrant safe: a sink that answers synchronously
    // lands in onDelivered, whose pump() returns at once and lets this loop carry on.
    private fun pump() {
        if (pumping) {
            publish()
            return
        }
        pumping = true
        try {
            val ws = workspaceId
            while (ws != null && typing == null && waiting.isNotEmpty() && phase != Phase.Dropped) {
                val (segment, fixups) = waiting.removeFirst()
                val text = Joining.join(edges[ws] ?: Joining.Edge.Text, segment)
                segments++
                // marks: the punctuation the recognizer added (M4 WP9 formatting), a count only, never the text.
                log(
                    "dictation: segment $segments bytes=${LinkProtocol.utf8Bytes(
                        text,
                    )} fixups=$fixups marks=${text.count { it in Joining.CLOSING_MARKS }}",
                )
                deliver(ws, TextPieces.split(text))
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

    private fun deliver(
        ws: String,
        pieces: List<String>,
    ) {
        val out = Outgoing(pieces.first(), pieces.drop(1))
        typing = out
        sink.deliver(ws, out.piece) { onDelivered(ws, out, it) }
    }

    private fun onDelivered(
        ws: String,
        out: Outgoing,
        d: Delivery,
    ) {
        if (typing !== out) return
        typing = null
        if (d == Delivery.Delivered) {
            edges[ws] = Joining.edgeOf(out.piece)
            when {
                phase == Phase.Dropped -> finishDrop(outgoing = out.rest)
                out.rest.isNotEmpty() -> deliver(ws, out.rest)
            }
        } else {
            enterDropped()
            finishDrop(outgoing = listOf(out.piece) + out.rest, unconfirmed = d == Delivery.Unconfirmed)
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

    // Keep what wasn't delivered, in spoken order, for the screen: never delivered, never retried. What is on its way is
    // one text cut into pieces, so it joins back without spaces.
    private fun finishDrop(
        outgoing: List<String>?,
        unconfirmed: Boolean = false,
    ) {
        val parts = listOf(outgoing.orEmpty().joinToString("")) + waiting.map { it.first }
        waiting.clear()
        workspaceId?.let { edges -= it }
        unsent = parts.filter { it.isNotBlank() }.joinToString(" ") { it.trim() }.ifEmpty { null }
        this.unconfirmed = unconfirmed
        log("dictation: dropped unsent=${unsent?.let(LinkProtocol::utf8Bytes) ?: 0} bytes" + if (unconfirmed) " unconfirmed" else "")
        publish()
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
                unconfirmed = phase == Phase.Dropped && unsent != null && unconfirmed,
                workspaceId = workspaceId,
                sendArmed = sendDue != null,
                sendCancelled = sendCancelled,
            )
        _view.value = v
        if (wasActive && !v.active) log("dictation: idle")
        wasActive = v.active
    }
}

/** What the Dictate key shows (spec AC 13) and whether dictation is active (spec AC 7–9). */
data class DictationView(
    val listening: Boolean = false,
    val finishing: Boolean = false,
    /** `ondevice` or `default`, once listening began. */
    val recognizer: String? = null,
    val partial: String = "",
    /** Segments waiting behind the one on its way. */
    val waiting: Int = 0,
    /** A segment is on its way to Claudesk. */
    val typing: Boolean = false,
    /** The recognizer's error name, until the next start. */
    val error: String? = null,
    /** The words a drop or a refusal left undelivered, until the next start: shown, never delivered. */
    val unsent: String? = null,
    /** The first of [unsent] went out with no clear answer: it may be in the Prompt already. */
    val unconfirmed: Boolean = false,
    /** The workspace the current (or last) dictation is pinned to. */
    val workspaceId: String? = null,
    /** A swipe armed a send for the clean end (M4 WP9). */
    val sendArmed: Boolean = false,
    /** Why an armed send was cancelled (`drop`, `error`, `timeout`, `tap`, `left`), until the next start. */
    val sendCancelled: String? = null,
) {
    /** Listening, finishing, or segments typing or waiting: focus-moving keys and Send are off. */
    val active: Boolean get() = listening || finishing || typing || waiting > 0
}
