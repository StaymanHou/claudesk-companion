package com.claudesk.companion.ui.companion

import com.claudesk.companion.speech.DictationView
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictateFaceTest {
    private fun face(
        v: DictationView,
        armed: Boolean = false,
    ) = dictateFace(v, armed)

    @Test
    fun `idle shows the two gestures`() {
        assertEquals(DictateFace("Dictate", detail = "tap: dictate · swipe up: send ⌘↵"), face(DictationView()))
    }

    @Test
    fun `listening shows the recognizer, the partial and the stop gesture`() {
        val f = face(DictationView(listening = true, recognizer = "ondevice", partial = "open the panel"))
        assertEquals("Listening · on-device", f.title)
        assertEquals("open the panel", f.body)
        assertEquals("tap: stop · swipe up: stop + send", f.detail)
        assertEquals("Listening · default recognizer", face(DictationView(listening = true, recognizer = "default")).title)
        assertEquals("Listening", face(DictationView(listening = true)).title, "before the recognizer is ready")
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
    fun `a recognizer error is named`() {
        assertEquals("Recognizer error: NO_MATCH · tap: dictate", face(DictationView(error = "NO_MATCH")).detail)
    }

    @Test
    fun `an armed swipe says releasing sends, or stops and sends while dictating`() {
        assertEquals("release to send ⌘↵", face(DictationView(), armed = true).detail)
        assertEquals("release to stop + send ⌘↵", face(DictationView(listening = true), armed = true).detail)
        assertEquals("release to stop + send ⌘↵", face(DictationView(typing = true), armed = true).detail)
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
    }

    @Test
    fun `precedence - listening over typing, an armed send over typing, untyped words over idle`() {
        assertEquals(DictateTone.Listening, dictateTone(DictationView(listening = true, typing = true, waiting = 1)))
        assertEquals(DictateTone.SendArmed, dictateTone(DictationView(typing = true, waiting = 1, sendArmed = true)))
        assertEquals(DictateTone.NotTyped, dictateTone(DictationView(unsent = "x", sendCancelled = "drop")))
        assertEquals(DictateTone.Idle, dictateTone(DictationView(error = "NO_MATCH", sendCancelled = "error")), "an error idles")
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
}
