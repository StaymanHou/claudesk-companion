package com.claudesk.companion.ui.companion

import com.claudesk.companion.companion.DictationVoice
import com.claudesk.companion.speech.DictationLanguage
import com.claudesk.companion.speech.DictationView
import com.claudesk.companion.speech.ModelState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictateFaceTest {
    private fun face(
        v: DictationView,
        armed: Boolean = false,
        voice: DictationVoice = DictationVoice(),
    ) = dictateFace(v, armed, voice)

    @Test
    fun `idle shows the two gestures`() {
        assertEquals(DictateFace("Dictate · English", detail = "tap: dictate · hold: 中文 · swipe up: send"), face(DictationView()))
    }

    @Test
    fun `listening shows the recognizer, the partial and the stop gesture`() {
        val f = face(DictationView(listening = true, recognizer = "ondevice", partial = "open the panel"))
        assertEquals("Listening · English · on-device", f.title)
        assertEquals("open the panel", f.body)
        assertEquals("tap: stop · swipe up: stop + send", f.detail)
        assertEquals("Listening · English · default recognizer", face(DictationView(listening = true, recognizer = "default")).title)
        assertEquals("Listening · English", face(DictationView(listening = true)).title, "before the recognizer is ready")
    }

    private val zh = DictationVoice(DictationLanguage.Chinese)

    @Test
    fun `the key names its language, idle and listening, and how to switch (M5 WP8)`() {
        assertEquals("Dictate · 中文", face(DictationView(), voice = zh).title)
        assertEquals("tap: dictate · hold: English · swipe up: send", face(DictationView(), voice = zh).detail)
        assertEquals("Listening · 中文 · on-device", face(DictationView(listening = true, recognizer = "ondevice"), voice = zh).title)
    }

    @Test
    fun `while its model isn't there the key says what is happening and how to go back`() {
        fun detail(m: ModelState) = face(DictationView(), voice = zh.copy(model = m)).detail
        assertEquals("tap: dictate · hold: English", detail(ModelState.Unknown))
        assertEquals("Looking for the 中文 model…", detail(ModelState.Checking))
        assertEquals("Downloading the 中文 model… · hold: English", detail(ModelState.Downloading(null)))
        assertEquals("Downloading the 中文 model 42 % · hold: English", detail(ModelState.Downloading(42)))
        assertEquals("Android will download 中文 soon · tap: check · hold: English", detail(ModelState.Scheduled))
        assertEquals("中文 model: NETWORK · tap: try again · hold: English", detail(ModelState.Failed("NETWORK")))
        assertEquals("This phone can't recognize 中文 · hold: English", detail(ModelState.Unsupported))
    }

    @Test
    fun `segments waiting behind a typing run are counted`() {
        assertEquals(
            "2 waiting · tap: stop · swipe up: stop + send",
            face(DictationView(listening = true, typing = true, waiting = 2)).detail,
        )
        assertEquals("1 waiting", face(DictationView(finishing = true, typing = true, waiting = 1)).detail)
    }

    @Test
    fun `after the stop tap, while the last words type, it says so`() {
        assertEquals(DictateFace("Typing…", detail = "the last words"), face(DictationView(finishing = true)))
        assertEquals("Typing…", face(DictationView(typing = true)).title)
    }

    @Test
    fun `a link drop shows the untyped words until the next tap`() {
        val f = face(DictationView(unsent = "world second part"))
        assertEquals(NOT_TYPED, f.title)
        assertEquals("world second part", f.body)
        assertTrue(f.unsent)
        assertEquals("tap: dictate", f.detail)
    }

    @Test
    fun `words that may have arrived say to check the Mac first (M5 WP8)`() {
        val v = DictationView(unsent = "world", unconfirmed = true)
        assertEquals(UNCONFIRMED, face(v).title)
        assertEquals("world", face(v).body)
        assertEquals(DictateTone.NotTyped, dictateTone(v))
    }

    @Test
    fun `a recognizer error is named`() {
        assertEquals("Recognizer error: NO_MATCH · tap: dictate", face(DictationView(error = "NO_MATCH")).detail)
    }

    @Test
    fun `an armed swipe says releasing sends, or stops and sends while dictating`() {
        assertEquals("release to send", face(DictationView(), armed = true).detail)
        assertEquals("release to stop + send", face(DictationView(listening = true), armed = true).detail)
        assertEquals("release to stop + send", face(DictationView(typing = true), armed = true).detail)
    }

    @Test
    fun `an armed send says it waits for the last words, and how to cancel it (M4 WP9)`() {
        assertEquals(DictateFace(SENDING, detail = "tap: don't send"), face(DictationView(finishing = true, sendArmed = true)))
        assertEquals("1 waiting · tap: don't send", face(DictationView(typing = true, waiting = 1, sendArmed = true)).detail)
        assertEquals(SENDING, face(DictationView(typing = true, sendArmed = true), armed = true).title, "a second swipe changes nothing")
    }

    @Test
    fun `a cancelled send says it wasn't sent, until the next dictation`() {
        assertEquals("Not sent · tap: dictate", face(DictationView(sendCancelled = "tap")).detail)
        assertEquals("Not sent: the recognizer didn't finish · tap: dictate", face(DictationView(sendCancelled = "timeout")).detail)
        assertEquals("Not sent: Companion was left · tap: dictate", face(DictationView(sendCancelled = "left")).detail)
        assertEquals("not sent · the last words", face(DictationView(typing = true, sendCancelled = "tap")).detail)
        val drop = face(DictationView(unsent = "there", sendCancelled = "drop"))
        assertEquals(NOT_TYPED, drop.title)
        assertEquals("not sent · tap: dictate", drop.detail)
        assertEquals(
            "Recognizer error: CLIENT · not sent · tap: dictate",
            face(DictationView(error = "CLIENT", sendCancelled = "error")).detail,
        )
    }

    @Test
    fun `the partial is bounded to its tail, about two lines`() {
        val long = (1..40).joinToString(" ") { "word$it" }
        val t = partialTail(long)!!
        assertTrue(t.startsWith("…"))
        assertTrue(t.length <= PARTIAL_TAIL_CHARS)
        assertTrue(t.endsWith("word40"), "the words just said stay visible")
        assertNull(partialTail("   "))
        assertEquals("short", partialTail(" short "))
        val zh = partialTail("一".repeat(60) + "刚说的话")!!
        assertTrue(zh.startsWith("…一") && zh.endsWith("刚说的话"))
        assertEquals(1 + 39, zh.length, "a Chinese character takes two places")
        assertEquals("一".repeat(40), partialTail("一".repeat(40)), "just fits")
    }

    // ---------- M4 WP9: the key's colour by state ----------

    @Test
    fun `each state has its tone`() {
        assertEquals(DictateTone.Idle, dictateTone(DictationView()))
        assertEquals(DictateTone.Listening, dictateTone(DictationView(listening = true, recognizer = "ondevice")))
        assertEquals(DictateTone.Typing, dictateTone(DictationView(finishing = true)))
        assertEquals(DictateTone.Typing, dictateTone(DictationView(typing = true, waiting = 2)))
        assertEquals(DictateTone.SendArmed, dictateTone(DictationView(finishing = true, sendArmed = true)))
        assertEquals(DictateTone.NotTyped, dictateTone(DictationView(unsent = "there")))
        assertEquals(DictateTone.Error, dictateTone(DictationView(error = "CLIENT")))
    }

    @Test
    fun `precedence - listening over typing, an armed send over typing, untyped words over idle`() {
        assertEquals(DictateTone.Listening, dictateTone(DictationView(listening = true, typing = true, waiting = 1)))
        assertEquals(DictateTone.SendArmed, dictateTone(DictationView(typing = true, waiting = 1, sendArmed = true)))
        assertEquals(DictateTone.NotTyped, dictateTone(DictationView(unsent = "x", sendCancelled = "drop")))
        assertEquals(DictateTone.Idle, dictateTone(DictationView(error = "NO_MATCH", sendCancelled = "error")), "silence idles")
        assertEquals(DictateTone.Idle, dictateTone(DictationView(error = "SPEECH_TIMEOUT")), "silence idles")
        assertEquals(DictateTone.NotTyped, dictateTone(DictationView(unsent = "x", error = "CLIENT")), "the words matter more")
        assertEquals(DictateTone.Idle, dictateTone(DictationView(sendCancelled = "tap")))
    }

    @Test
    fun `the device check reads the tone from its tag and TalkBack from its state, both distinct`() {
        assertEquals("dictate:listening", DictateTone.Listening.tag)
        assertEquals("dictate:sendarmed", DictateTone.SendArmed.tag)
        assertEquals(
            DictateTone.entries.size,
            DictateTone.entries
                .map { it.tag }
                .toSet()
                .size,
        )
        assertEquals(
            DictateTone.entries.size,
            DictateTone.entries
                .map { it.state }
                .toSet()
                .size,
        )
    }

    // ---------- the palette (operator 2026-12-18: red for errors only, listening blue) ----------

    private val background = 0xFF121214

    private fun rgb(argb: Long) = Triple((argb shr 16 and 0xFF).toInt(), (argb shr 8 and 0xFF).toInt(), (argb and 0xFF).toInt())

    /** Hue in degrees (0–360) of an opaque colour. */
    private fun hue(argb: Long): Double {
        val (r, g, b) = rgb(argb)
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        if (max == min) return 0.0
        val d = (max - min).toDouble()
        val h =
            when (max) {
                r -> 60 * (((g - b) / d) % 6)
                g -> 60 * ((b - r) / d + 2)
                else -> 60 * ((r - g) / d + 4)
            }
        return (h + 360) % 360
    }

    private fun isRed(argb: Long) = hue(argb).let { it <= 15 || it >= 345 } && rgb(argb).let { (r, g, b) -> r > g && r > b }

    /** The fill as it lands on the background (what the device check's screenshot samples measure). */
    private fun onBackground(tone: DictateTone): Triple<Int, Int, Int> {
        val f = DictatePalette.fill(tone) ?: return rgb(background)
        val a = (f ushr 24 and 0xFF) / 255.0
        val (fr, fg, fb) = rgb(f)
        val (br, bg, bb) = rgb(background)
        return Triple(
            Math.round(a * fr + (1 - a) * br).toInt(),
            Math.round(a * fg + (1 - a) * bg).toInt(),
            Math.round(a * fb + (1 - a) * bb).toInt(),
        )
    }

    @Test
    fun `red marks errors only - the untyped-words and recognizer-failure edges, never another state's fill or edge`() {
        assertTrue(isRed(DictatePalette.ERROR_RED))
        val errors = setOf(DictateTone.NotTyped, DictateTone.Error)
        for (t in errors) assertEquals(DictatePalette.ERROR_RED, DictatePalette.edge(t))
        for (t in DictateTone.entries - errors) {
            DictatePalette.fill(t)?.let { assertTrue(!isRed(it or 0xFF000000), "$t fill is red") }
            DictatePalette.edge(t)?.let { assertTrue(!isRed(it), "$t edge is red") }
        }
    }

    @Test
    fun `listening, the dominant state, is blue and the strongest fill`() {
        val listening = checkNotNull(DictatePalette.fill(DictateTone.Listening))
        assertTrue(hue(listening or 0xFF000000) in 200.0..240.0, "blue hue")
        val alphas = DictateTone.entries.mapNotNull { DictatePalette.fill(it) }.map { it ushr 24 }
        assertEquals(listening ushr 24, alphas.max())
    }

    @Test
    fun `fills on the background stay at least 60 apart pairwise, idle included`() {
        val tones = listOf(DictateTone.Idle, DictateTone.Listening, DictateTone.Typing, DictateTone.SendArmed)
        for (a in tones) {
            for (b in tones) {
                if (a.ordinal >= b.ordinal) continue
                val (ar, ag, ab) = onBackground(a)
                val (br, bg, bb) = onBackground(b)
                val d = kotlin.math.abs(ar - br) + kotlin.math.abs(ag - bg) + kotlin.math.abs(ab - bb)
                assertTrue(d >= 60, "$a vs $b: $d")
            }
        }
    }

    @Test
    fun `untyped words show only an edge, idle only the outline`() {
        kotlin.test.assertNull(DictatePalette.fill(DictateTone.NotTyped))
        kotlin.test.assertNull(DictatePalette.fill(DictateTone.Error))
        kotlin.test.assertNull(DictatePalette.fill(DictateTone.Idle))
        kotlin.test.assertNull(DictatePalette.edge(DictateTone.Idle))
    }
}
