package com.claudesk.companion.ui.companion

import com.claudesk.companion.speech.DictationView

/**
 * What the Dictate/Send key's face says (M4 WP5 spec AC 10, 11, 13): the dictation view lives on the key
 * itself, so the rest of the Companion screen never moves. Pure; unit-tested.
 * - [title]: the state ("Dictate", "Listening · on-device", "Typing…", "Not typed — say it again:");
 * - [body]: the live partial (its tail, bounded to two lines) or the words a link drop left untyped; never
 *   editable, never logged;
 * - [detail]: the gesture hint, the segments waiting, or the recognizer's error by name.
 * M4 WP9: a swipe while dictating arms "send after the last words" ([SENDING]); a cancelled send says so.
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
    val notSent = if (v.sendCancelled != null) "not sent · " else ""
    return when {
        armed && v.active && !v.sendArmed -> DictateFace("Dictate", detail = "release to stop + send ⌘↵")
        armed && !v.active -> DictateFace("Dictate", detail = "release to send ⌘↵")
        v.listening ->
            DictateFace(
                title = listOfNotNull("Listening", v.recognizer?.let(::recognizerLabel)).joinToString(" · "),
                body = partialTail(v.partial),
                detail = listOfNotNull(waiting, "tap: stop · swipe up: stop + send").joinToString(" · "),
            )
        v.sendArmed -> DictateFace(SENDING, detail = listOfNotNull(waiting, "tap: don't send").joinToString(" · "))
        v.active -> DictateFace("Typing…", detail = notSent + (waiting ?: "the last words"))
        v.unsent != null -> DictateFace(NOT_TYPED, body = v.unsent, detail = notSent + "tap: dictate", unsent = true)
        v.error != null -> DictateFace("Dictate", detail = "Recognizer error: ${v.error} · ${notSent}tap: dictate")
        v.sendCancelled != null -> DictateFace("Dictate", detail = "${cancelledWhy(v.sendCancelled)} · tap: dictate")
        else -> DictateFace("Dictate", detail = "tap: dictate · swipe up: send ⌘↵")
    }
}

/** Why the armed send didn't go out, as the idle key says it until the next dictation. */
private fun cancelledWhy(reason: String): String =
    when (reason) {
        "timeout" -> "Not sent: the recognizer didn't finish"
        "left" -> "Not sent: Companion was left"
        "tap" -> "Not sent"
        else -> "Not sent ($reason)"
    }

const val SENDING = "Sending after the last words…"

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
