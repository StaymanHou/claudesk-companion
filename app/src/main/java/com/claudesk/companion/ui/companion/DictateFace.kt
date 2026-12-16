package com.claudesk.companion.ui.companion

import com.claudesk.companion.speech.DictationView

/**
 * What the Dictate/Send key's face says (M4 WP5 spec AC 10, 11, 13): the dictation view lives on the key
 * itself, so the rest of the Companion screen never moves. Pure; unit-tested.
 * - [title]: the state ("Dictate", "Listening · on-device", "Typing…", "Not typed — say it again:");
 * - [body]: the live partial (its tail, bounded to two lines) or the words a link drop left untyped; never
 *   editable, never logged;
 * - [detail]: the gesture hint, the segments waiting, or the recognizer's error by name.
 */
data class DictateFace(
    val title: String,
    val body: String? = null,
    val detail: String,
    /** True when [body] holds untyped words (shown scrollable, until the next tap). */
    val unsent: Boolean = false,
)

fun dictateFace(
    v: DictationView,
    armed: Boolean,
): DictateFace {
    val waiting = if (v.waiting > 0) "${v.waiting} waiting" else null
    return when {
        armed -> DictateFace("Dictate", detail = "release to send ⌘↵")
        v.listening ->
            DictateFace(
                title = listOfNotNull("Listening", v.recognizer?.let(::recognizerLabel)).joinToString(" · "),
                body = partialTail(v.partial),
                detail = listOfNotNull(waiting, "tap: stop").joinToString(" · "),
            )
        v.active -> DictateFace("Typing…", detail = waiting ?: "the last words")
        v.unsent != null -> DictateFace(NOT_TYPED, body = v.unsent, detail = "tap: dictate", unsent = true)
        v.error != null -> DictateFace("Dictate", detail = "Recognizer error: ${v.error} · tap: dictate")
        else -> DictateFace("Dictate", detail = "tap: dictate · swipe up: send ⌘↵")
    }
}

/** The recognizer as the operator reads it: `ondevice` → "on-device". */
fun recognizerLabel(name: String): String =
    when (name) {
        "ondevice" -> "on-device"
        "default" -> "default recognizer"
        else -> name
    }

/** The end of the partial (the words just said), bounded to about two lines; null when there is none. */
fun partialTail(partial: String): String? {
    val p = partial.trim()
    if (p.isEmpty()) return null
    return if (p.length <= PARTIAL_TAIL_CHARS) p else "…" + p.takeLast(PARTIAL_TAIL_CHARS - 1).trimStart()
}

const val NOT_TYPED = "Not typed — say it again:"

/** About two lines of the 14 sp partial across the full-width key on the Pixel. */
const val PARTIAL_TAIL_CHARS = 80
