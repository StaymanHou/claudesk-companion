package com.claudesk.companion.companion

import com.claudesk.companion.pointer.ScrollMapper
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The scroll strip's gesture and fling decisions (M5 WP7 review MAJOR): 10 dp a line, one event every 20 ms. */
class ScrollGestureTest {
    private class FakeSession : ScrollSession {
        val calls = mutableListOf<String>()
        var room = true

        override fun begin(): Press = Press.Sent

        override fun scroll(lines: Int): Boolean {
            calls += "scroll $lines"
            return room
        }

        override fun close() {
            calls += "close"
        }

        override fun stop() {
            calls += "stop"
        }
    }

    private val sessions = mutableListOf<FakeSession>()
    private var refuse = false
    private var begins = 0
    private var refusals = 0
    private var forced = 0
    private var now = 0L
    private val g =
        ScrollGesture(
            begin = {
                begins++
                if (refuse) null else FakeSession().also { sessions += it }
            },
            onRefused = { refusals++ },
            takeForcedFling = { forced.also { forced = 0 } },
            newMapper = { ScrollMapper(10f) },
        )

    private fun tick(): Long {
        now += 20_000_000L
        return now
    }

    // The first event only starts the mapper's clock, so a drag is a zero move and then [dy].
    private fun drag(vararg dy: Float) {
        g.drag(tick(), 0f)
        for (d in dy) g.drag(tick(), d)
    }

    @Test
    fun `the session opens with the first whole line, not with the press`() {
        g.press()
        drag(-4f)
        assertEquals(0, begins, "less than a line")
        g.drag(tick(), -8f)
        assertEquals(listOf("scroll 1"), sessions.single().calls)
        g.drag(tick(), -30f)
        assertEquals(1, begins)
        assertEquals(listOf("scroll 1", "scroll 3"), sessions.single().calls)
    }

    @Test
    fun `a refused begin is reported once and nothing scrolls until the next press`() {
        refuse = true
        g.press()
        drag(-20f, -20f, -20f)
        assertEquals(1 to 1, begins to refusals)
        assertNull(g.release(-900f), "nothing to fling")
        refuse = false
        g.press()
        drag(-20f)
        assertEquals(listOf("scroll 2"), sessions.single().calls)
    }

    @Test
    fun `a slow release closes the session, once`() {
        g.press()
        drag(-20f)
        assertNull(g.release(-49f))
        g.end()
        g.end()
        assertEquals(listOf("scroll 2", "close"), sessions.single().calls)
    }

    @Test
    fun `a flick hands the open session to the fling, which closes it`() {
        g.press()
        drag(-20f)
        val f = assertNotNull(g.release(-600f))
        g.end()
        assertEquals(-600f, f.velocityDp)
        assertTrue(f.drag(tick(), -30f))
        assertTrue(f.drag(tick(), -1f), "less than a line keeps going")
        sessions.single().room = false
        assertTrue(!f.drag(tick(), -30f), "nothing more that way")
        f.end()
        assertEquals("close", sessions.single().calls.last())
        assertEquals(1, sessions.single().calls.count { it == "close" })
    }

    @Test
    fun `a press during a fling stops it and opens no session`() {
        g.press()
        drag(-20f)
        g.release(-600f)
        g.press()
        assertEquals("stop", sessions.single().calls.last())
        assertNull(g.release(0f))
        g.end()
        assertEquals(1, begins, "a press that only stops a fling isn't a scroll")
        g.press()
        assertEquals(1, sessions.single().calls.count { it == "stop" }, "stopped once")
    }

    @Test
    fun `a cancelled gesture closes its session`() {
        g.press()
        drag(20f)
        g.end()
        assertEquals(listOf("scroll -2", "close"), sessions.single().calls)
    }

    @Test
    fun `the debug speed replaces the finger's own in the drag's direction, once`() {
        forced = 3000
        g.press()
        assertNull(g.release(0f))
        assertEquals(3000, forced, "a tap doesn't use it up")
        drag(-20f)
        assertEquals(-3000f, g.release(0f)?.velocityDp)
        g.press()
        drag(20f)
        assertNull(g.release(0f), "used once")
    }
}
