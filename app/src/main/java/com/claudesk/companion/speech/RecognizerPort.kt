package com.claudesk.companion.speech

/**
 * The speech recognizer as [DictationSession] sees it (M4 WP5; arch → Dictation): one listening session at a
 * time. The adapter is [AndroidRecognizer]; tests drive a fake. Events arrive on the session's thread (the
 * adapter's main thread).
 */
interface RecognizerPort {
    /** Start listening; events go to [onEvent] until [RecognizerEvent.End], an error, or [destroy]. */
    fun start(
        language: DictationLanguage,
        onEvent: (RecognizerEvent) -> Unit,
    )

    /** The operator stopped: close the audio, so the session drains its last segment and ends ([RecognizerEvent.End]). */
    fun stop()

    /** Release everything now; no event after it. Safe to call more than once. */
    fun destroy()
}

/** What the recognizer reports. Text stays in memory: never logged (M4 rule). */
sealed interface RecognizerEvent {
    /** Listening began on [recognizer] (`ondevice` or `default`). */
    data class Ready(
        val recognizer: String,
    ) : RecognizerEvent

    /** The words in flight; revises itself until the segment commits. */
    data class Partial(
        val text: String,
    ) : RecognizerEvent

    /** One finished segment (about when the operator paused). */
    data class Segment(
        val text: String,
    ) : RecognizerEvent

    /** The session ended after [RecognizerPort.stop]: no more segments. */
    data object End : RecognizerEvent

    /** Listening failed; [name] is the recognizer's error name (`NO_MATCH`, `CLIENT`, …). */
    data class Error(
        val name: String,
    ) : RecognizerEvent
}
