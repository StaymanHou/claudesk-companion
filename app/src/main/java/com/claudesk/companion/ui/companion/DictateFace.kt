package com.claudesk.companion.ui.companion

import com.claudesk.companion.companion.DictationVoice
import com.claudesk.companion.speech.DictationView
import com.claudesk.companion.speech.Joining
import com.claudesk.companion.speech.ModelState

/**
 * What the Dictate/Send key's face says (M4 WP5 spec AC 10, 11, 13): the dictation view lives on the key
 * itself, so the rest of the Companion screen never moves. Pure; unit-tested.
 * - [title]: the state ("Dictate · English", "Listening · 中文 · on-device", "Typing…", "Not typed — say it again:");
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
    voice: DictationVoice = DictationVoice(),
): DictateFace {
    val idle = "Dictate · ${voice.language.label}"
    val hold = "hold: ${voice.language.other.label}"
    val waiting = if (v.waiting > 0) "${v.waiting} waiting" else null
    val notSent = if (v.sendCancelled != null) "not sent · " else ""
    return when {
        armed && v.active && !v.sendArmed -> DictateFace(idle, detail = "release to stop + send")
        armed && !v.active -> DictateFace(idle, detail = "release to send")
        v.listening ->
            DictateFace(
                title = listOfNotNull("Listening", voice.language.label, v.recognizer?.let(::recognizerLabel)).joinToString(" · "),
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
        v.error != null -> DictateFace(idle, detail = "Recognizer error: ${v.error} · ${notSent}tap: dictate")
        v.sendCancelled != null -> DictateFace(idle, detail = "${cancelledWhy(v.sendCancelled)} · tap: dictate")
        voice.model != ModelState.Ready -> DictateFace(idle, detail = modelDetail(voice, hold))
        else -> DictateFace(idle, detail = "tap: dictate · $hold · swipe up: send")
    }
}

/** What the idle key says while its language can't be listened to yet (M5 WP8). */
private fun modelDetail(
    voice: DictationVoice,
    hold: String,
): String {
    val l = voice.language.label
    return when (val m = voice.model) {
        ModelState.Ready, ModelState.Unknown -> "tap: dictate · $hold"
        ModelState.Checking -> "Looking for the $l model…"
        is ModelState.Downloading -> "Downloading the $l model" + (m.percent?.let { " $it %" } ?: "…") + " · $hold"
        ModelState.Scheduled -> "Android will download $l soon · tap: check · $hold"
        is ModelState.Failed -> "$l model: ${m.name} · tap: try again · $hold"
        ModelState.Unsupported -> "This phone can't recognize $l · $hold"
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

/**
 * The end of the partial (the words just said), bounded to about two lines; null when there is none. A Chinese character
 * takes the room of two Latin ones (M5 WP8: the newest words fell off the key).
 */
fun partialTail(partial: String): String? {
    val p = partial.trim()
    if (p.isEmpty()) return null

    fun width(cp: Int) = if (Joining.isWide(cp)) 2 else 1
    if (p.codePoints().map(::width).sum() <= PARTIAL_TAIL_CHARS) return p
    var room = PARTIAL_TAIL_CHARS - 1 // for the …
    var start = p.length
    while (start > 0) {
        val cp = p.codePointBefore(start)
        room -= width(cp)
        if (room < 0) break
        start -= Character.charCount(cp)
    }
    return "…" + p.substring(start).trimStart()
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
    Error("recognizer error"),
    ;

    val tag: String get() = "dictate:" + name.lowercase()
}

/** Listening first, then an armed send, then the last words typing, then untyped words after a drop, then a recognizer failure. */
fun dictateTone(v: DictationView): DictateTone =
    when {
        v.listening -> DictateTone.Listening
        v.sendArmed -> DictateTone.SendArmed
        v.active -> DictateTone.Typing
        v.unsent != null -> DictateTone.NotTyped
        v.error != null && v.error !in NOTHING_HEARD -> DictateTone.Error
        else -> DictateTone.Idle
    }

/** The recognizer's names for plain silence: not a failure, so the key goes back to idle (its detail still says it). */
private val NOTHING_HEARD = setOf("NO_MATCH", "SPEECH_TIMEOUT")

/**
 * The Dictate key's colours per [DictateTone], as ARGB (dark only; pure, so a JVM test pins the rule). **Red is for
 * errors only** (operator, 2026-12-18): listening, the state seen most, is the strongest fill, blue; amber while the
 * last words type; green while a send waits for them; untyped words after a drop get a red edge and title and no
 * fill, and a recognizer failure a red edge. Fills composited on the 0xFF121214 background stay >= 60 apart (summed RGB) pairwise, as the device check's
 * screenshot samples measure.
 */
object DictatePalette {
    const val LISTENING: Long = 0xFF3D7BE0
    const val TYPING: Long = 0xFFE69A3C
    const val SEND_ARMED: Long = 0xFF4CC23A

    /** The key's one red: untyped words after a drop, or a recognizer failure. */
    const val ERROR_RED: Long = 0xFFE5534B

    /** The fill, with its alpha, or null for none (idle; untyped words show only an edge). */
    fun fill(tone: DictateTone): Long? =
        when (tone) {
            DictateTone.Idle, DictateTone.NotTyped, DictateTone.Error -> null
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
            DictateTone.NotTyped, DictateTone.Error -> ERROR_RED
        }

    fun withAlpha(
        argb: Long,
        alpha: Float,
    ): Long = (Math.round(alpha * 255).toLong() shl 24) or (argb and 0xFFFFFF)
}
