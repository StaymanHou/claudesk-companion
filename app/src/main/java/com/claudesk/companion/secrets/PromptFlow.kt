package com.claudesk.companion.secrets

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.crypto.Cipher

/** Opens and closes the biometric prompt: [BiometricGate] in the app, a fake in tests. */
interface PromptPort {
    /** False when there is no prompt to open: no outcome will follow, so the run must end here. */
    fun launch(
        cipher: Cipher,
        copy: PromptCopy,
    ): Boolean

    fun cancel()
}

/**
 * Where a [PromptFlow]'s work runs. Vault work (Keystore, StrongBox) goes to [background]; the flow's own
 * state changes only on [main]. **Neither may be tied to a screen's lifetime** (e.g. a composition's
 * coroutine scope): a task that is dropped when the screen closes is a password copy that is never zeroed
 * (WP3 review MAJOR SHEET-BEGIN-NOT-ZEROED-ON-CANCEL). In the app this is [VaultThreads].
 */
interface FlowThreads {
    fun background(task: () -> Unit)

    fun main(task: () -> Unit)
}

/** What [PromptSteps.begin] came back with: a session for the prompt, or a result that ends the run at once. */
sealed interface Begun<out S, out R> {
    class Ready<S>(
        val session: S,
    ) : Begun<S, Nothing>

    class Stopped<R>(
        val result: R,
    ) : Begun<Nothing, R>
}

/** How a run ended, for the screen that started it. A run ended by [PromptFlow.dispose] reports nothing. */
sealed interface FlowEnd<out R> {
    /** The steps' own result: begin stopped, or the authorised step completed. */
    data class Done<R>(
        val result: R,
    ) : FlowEnd<R>

    /** The prompt closed without authorising (cancelled, lockout, no biometric, an error). */
    data class PromptClosed(
        val outcome: PromptOutcome,
    ) : FlowEnd<Nothing>
}

/**
 * One kind of run through the prompt (Set, and from M3 WP4 Phase 3, Unlock). [begin], [complete] and
 * [abandon] run on the background thread; [release] runs exactly once per run, after the last use of
 * anything the run holds (a Set zeroes its password copy there).
 */
interface PromptSteps<S : Any, R> {
    val copy: PromptCopy

    fun begin(): Begun<S, R>

    fun cipher(session: S): Cipher

    /** After a strong biometric authorised [session]'s cipher. */
    fun complete(session: S): R

    /** A session that will never reach [complete] (cancelled, retried, or its screen closed). */
    fun abandon(session: S)

    fun release()
}

/**
 * The begin → prompt → use sequence shared by every vault operation that needs a biometric (arch →
 * Milestone 3 design detail), out of Compose so every path is unit-tested (WP3 review MAJOR
 * SHEET-CONTROLLER-INLINE-UNTESTED). One run at a time. All calls but the [FlowThreads.background] work
 * happen on the main thread.
 *
 * - "Try face again" abandons the session and begins again with a fresh cipher, keeping what the run holds.
 * - Any other outcome without authorisation abandons the session and releases the run.
 * - [dispose] (the screen closed) closes an open prompt, abandons its session and releases the run,
 *   whatever stage it is at. A run still beginning is released when its begin returns. A run already
 *   authorised completes (the operator passed the biometric) and is released after, but reports nothing.
 */
class PromptFlow<S : Any, R>(
    private val prompt: PromptPort,
    private val threads: FlowThreads,
    private val log: (String) -> Unit,
    private val onEnd: (FlowEnd<R>) -> Unit,
) {
    private val _busy = MutableStateFlow(false)

    /** True from [start] until the run ends: the screen disables its action meanwhile. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var run: Run<S, R>? = null
    private var disposed = false

    private class Run<S : Any, R>(
        val steps: PromptSteps<S, R>,
    ) {
        /** The session whose prompt is open, or null while beginning or completing ([dispose] then leaves the release to them). */
        var session: S? = null
        private var released = false

        fun release() {
            if (released) return
            released = true
            steps.release()
        }
    }

    /**
     * Start a run, which takes ownership of [steps]. When a run is already going, or the flow is disposed,
     * nothing starts and [steps] are released at once; returns false.
     */
    fun start(steps: PromptSteps<S, R>): Boolean {
        if (disposed || run != null) {
            steps.release()
            return false
        }
        val r = Run(steps)
        run = r
        _busy.value = true
        begin(r, drop = null)
        return true
    }

    /** The prompt's result. Ignored unless this flow's prompt is open. */
    fun onOutcome(outcome: PromptOutcome) {
        val r = run ?: return
        val s = r.session ?: return
        r.session = null
        when (outcome) {
            is PromptOutcome.Authenticated -> complete(r, s)
            PromptOutcome.TryAgain -> begin(r, drop = s)
            else -> {
                threads.background { r.steps.abandon(s) }
                finish(r, FlowEnd.PromptClosed(outcome))
            }
        }
    }

    /** The screen is going away: nothing more is reported, and nothing is left behind. */
    fun dispose() {
        if (disposed) return
        disposed = true
        val r = run ?: return
        run = null
        _busy.value = false
        val s = r.session
        if (s != null) {
            r.session = null
            prompt.cancel()
            threads.background { r.steps.abandon(s) }
            r.release()
            // The prompt's callback goes away with the screen, so no result follows: say so here.
            log("prompt result=dropped (closed)")
        }
        // Still beginning: began() releases it. Completing: complete() releases it.
    }

    private fun begin(
        r: Run<S, R>,
        drop: S?,
    ) {
        threads.background {
            var begun: Begun<S, R>? = null
            try {
                drop?.let(r.steps::abandon)
                begun = r.steps.begin()
            } finally {
                val b = begun
                threads.main { began(r, b) }
            }
        }
    }

    private fun began(
        r: Run<S, R>,
        b: Begun<S, R>?,
    ) {
        if (run !== r) {
            // Disposed while beginning.
            if (b is Begun.Ready) threads.background { r.steps.abandon(b.session) }
            r.release()
            return
        }
        when (b) {
            is Begun.Ready -> {
                r.session = b.session
                if (!prompt.launch(r.steps.cipher(b.session), r.steps.copy)) {
                    log("prompt not opened (no gate)")
                    onOutcome(PromptOutcome.Error(PromptOutcome.NO_GATE))
                }
            }
            is Begun.Stopped -> finish(r, FlowEnd.Done(b.result))
            null -> finish(r, null)
        }
    }

    private fun complete(
        r: Run<S, R>,
        s: S,
    ) {
        threads.background {
            var end: FlowEnd<R>? = null
            try {
                end = FlowEnd.Done(r.steps.complete(s))
            } finally {
                val e = end
                threads.main {
                    r.release()
                    if (run === r) finish(r, e)
                }
            }
        }
    }

    private fun finish(
        r: Run<S, R>,
        end: FlowEnd<R>?,
    ) {
        run = null
        _busy.value = false
        r.release()
        end?.let(onEnd)
    }
}
