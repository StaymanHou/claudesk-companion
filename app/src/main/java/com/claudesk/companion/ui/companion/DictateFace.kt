package com.claudesk.companion.ui.companion

import com.claudesk.companion.speech.DictationView

/**
 * What the Dictate/Send key's face says (M4 WP5 spec AC 10, 11, 13): the dictation view lives on the key
 * itself, so the rest of the Companion screen never moves. Pure; unit-tested.
 * - [title]: the state ("Dictate", "Listening · on-device", "Typing…", "Not typed — say it again:");
 * - [body]: the live partial (its tail, bounded to two lines) or the words a drop left undelivered; never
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
        armed && v.active && !v.sendArmed -> DictateFace("Dictate", detail = "release to stop + send")
        armed && !v.active -> DictateFace("Dictate", detail = "release to send")
        v.listening ->
            DictateFace(
                title = listOfNotNull("Listening", v.recognizer?.let(::recognizerLabel)).joinToString(" · "),
                body = partialTail(v.partial),
                detail = listOfNotNull(waiting, "tap: stop · swipe up: stop + send").joinToString(" · "),
            )
        v.sendArmed -> DictateFace(SENDING, detail = listOfNotNull(waiting, "tap: don't send").joinToString(" · "))
        v.active -> DictateFace("Typing…", detail = notSent + (waiting ?: "the last words"))
        v.unsent != null ->
            DictateFace(
                if (v.unconfirmed) UNCONFIRMED else NOT_TYPED,
                body = v.unsent,
                detail = notSent + "tap: dictate",
                unsent = true,
            )
        v.error != null -> DictateFace("Dictate", detail = "Recognizer error: ${v.error} · ${notSent}tap: dictate")
        v.sendCancelled != null -> DictateFace("Dictate", detail = "${cancelledWhy(v.sendCancelled)} · tap: dictate")
        else -> DictateFace("Dictate", detail = "tap: dictate · swipe up: send")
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

/** The link dropped with these words on their way: saying them again could type them twice (M5 WP8). */
const val UNCONFIRMED = "May have arrived — check the Mac:"

/** About two lines of the 14 sp partial across the full-width key on the Pixel. */
const val PARTIAL_TAIL_CHARS = 80

/**
 * The Dictate key's colour by state (M4 WP9; operator: listening vs idle "not as easy to tell"), pure. [state] is
 * the key's accessibility `stateDescription`; [tag] its test tag, exported as `resource-id` so a device check reads
 * the state from a `uiautomator dump` (which has no state-description attribute).
 */
enum class DictateTone(
    val state: String,
) {
    Idle("idle"),
    Listening("listening"),
    Typing("typing"),
    SendArmed("sending after the last words"),
    NotTyped("not typed"),
    ;

    val tag: String get() = "dictate:" + name.lowercase()
}

/** Listening first, then an armed send, then the last words typing, then untyped words after a drop. */
fun dictateTone(v: DictationView): DictateTone =
    when {
        v.listening -> DictateTone.Listening
        v.sendArmed -> DictateTone.SendArmed
        v.active -> DictateTone.Typing
        v.unsent != null -> DictateTone.NotTyped
        else -> DictateTone.Idle
    }

/**
 * The Dictate key's colours per [DictateTone], as ARGB (dark only; pure, so a JVM test pins the rule). **Red is for
 * errors only** (operator, 2026-12-18): listening, the state seen most, is the strongest fill, blue; amber while the
 * last words type; green while a send waits for them; untyped words after a drop get a red edge and title and no
 * fill. Fills composited on the 0xFF121214 background stay >= 60 apart (summed RGB) pairwise, as the device check's
 * screenshot samples measure.
 */
object DictatePalette {
    const val LISTENING: Long = 0xFF3D7BE0
    const val TYPING: Long = 0xFFE69A3C
    const val SEND_ARMED: Long = 0xFF4CC23A

    /** The key's one red: untyped words after a drop (an error). */
    const val ERROR_RED: Long = 0xFFE5534B

    /** The fill, with its alpha, or null for none (idle; untyped words show only an edge). */
    fun fill(tone: DictateTone): Long? =
        when (tone) {
            DictateTone.Idle, DictateTone.NotTyped -> null
            DictateTone.Listening -> withAlpha(LISTENING, 0.40f)
            DictateTone.Typing -> withAlpha(TYPING, 0.34f)
            DictateTone.SendArmed -> withAlpha(SEND_ARMED, 0.30f)
        }

    /** The edge, or null for the theme's outline (idle). */
    fun edge(tone: DictateTone): Long? =
        when (tone) {
            DictateTone.Idle -> null
            DictateTone.Listening -> LISTENING
            DictateTone.Typing -> TYPING
            DictateTone.SendArmed -> SEND_ARMED
            DictateTone.NotTyped -> ERROR_RED
        }

    fun withAlpha(
        argb: Long,
        alpha: Float,
    ): Long = (Math.round(alpha * 255).toLong() shl 24) or (argb and 0xFFFFFF)
}
