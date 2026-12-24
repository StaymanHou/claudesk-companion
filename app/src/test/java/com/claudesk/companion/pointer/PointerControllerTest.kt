package com.claudesk.companion.pointer

import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.PointerSink
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The gesture stop rules (spec AC 5, the WP4 CRITICAL rule): a cancelled gesture sends nothing more. */
class PointerControllerTest {
    private class FakeSink(
        var linkReady: Boolean = true,
    ) : PointerSink {
        val sent = mutableListOf<HidItem.Pointer>()
        var closed = false

        override val ready get() = linkReady

        override fun send(report: HidItem.Pointer) {
            if (!closed) sent += report
        }

        override fun close() {
            closed = true
        }
    }

    private val sinks = mutableListOf<FakeSink>()
    private var nextReady = true

    private val controller =
        PointerController(open = { FakeSink(nextReady).also { sinks += it } })

    private val left = PointerController.LEFT
    private val frameNs = 8_333_333L

    private fun motion() = PointerMotion(TrackpadGain())

    /** A finger sweeping along [axis] at 600 dp/s from frame [t] (ns), past the slop from the start. */
    private fun sweep(
        t: () -> Long,
        axis: Vec2,
    ): () -> Vec2 = { axis * (10f + 600f * t() / 1e9f) }

    @Test
    fun `a tap clicks, press then buttons-up`() {
        controller.holdButton(left) { }
        assertEquals(listOf(HidItem.Pointer(buttons = 1), HidItem.Pointer(buttons = 0)), sinks.single().sent)
        assertTrue(sinks.single().closed)
        assertEquals(0, controller.buttons)
    }

    @Test
    fun `a trackpad touch sends paced motion and stops when released`() =
        runBlocking {
            var t = 0L
            var frames = 0
            controller.track(this, motion(), frame = {
                yield()
                frames++
                t += frameNs
                t
            }, position = sweep({ t }, Vec2(1f, 0f))) {
                while (frames < 120) yield()
            }
            val sink = sinks.single()
            assertTrue(sink.closed)
            assertTrue(sink.sent.size in 90..101, "${sink.sent.size} reports")
            assertTrue(sink.sent.all { it.dx > 0 && it.dy == 0 && it.buttons == 0 })
            val after = sink.sent.size
            repeat(20) { yield() }
            assertEquals(after, sink.sent.size)
        }

    @Test
    fun `a push cancelled mid-gesture sends nothing more`() =
        runBlocking {
            val outer = this
            var t = 0L
            val gesture =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    controller.track(outer, motion(), frame = {
                        yield()
                        t += frameNs
                        t
                    }, position = sweep({ t }, Vec2(1f, 0f))) { awaitCancellation() }
                }
            repeat(30) { yield() }
            gesture.cancel() // the control was disabled mid-push (the link dropped)
            gesture.join()
            val sink = sinks.single()
            val before = sink.sent.size
            assertTrue(before > 0)
            assertTrue(sink.closed)
            repeat(30) { yield() } // the frame loop lives in the outer scope: it must be stopped too
            assertEquals(before, sink.sent.size)
        }

    @Test
    fun `motion while Left is held carries the button (a drag), then buttons-up`() =
        runBlocking {
            var t = 0L
            var frames = 0
            controller.holdButton(left) {
                controller.track(this, motion(), frame = {
                    yield()
                    frames++
                    t += frameNs
                    t
                }, position = sweep({ t }, Vec2(0f, 1f))) { while (frames < 30) yield() }
            }
            val (buttonSink, pushSink) = sinks
            assertTrue(pushSink.sent.isNotEmpty() && pushSink.sent.all { it.buttons == 1 && it.dy > 0 })
            assertEquals(listOf(HidItem.Pointer(buttons = 1), HidItem.Pointer(buttons = 0)), buttonSink.sent)
        }

    @Test
    fun `a drag cancelled with the link ready sends exactly one buttons-up`() =
        runBlocking {
            val gesture = launch(start = CoroutineStart.UNDISPATCHED) { controller.holdButton(left) { awaitCancellation() } }
            gesture.cancel()
            gesture.join()
            assertEquals(listOf(HidItem.Pointer(buttons = 1), HidItem.Pointer(buttons = 0)), sinks.single().sent)
            assertEquals(0, controller.buttons)
        }

    @Test
    fun `a drag cancelled after the link dropped sends nothing more (the Mac's disconnect released it)`() =
        runBlocking {
            val gesture = launch(start = CoroutineStart.UNDISPATCHED) { controller.holdButton(left) { awaitCancellation() } }
            sinks.single().linkReady = false
            gesture.cancel()
            gesture.join()
            assertEquals(listOf(HidItem.Pointer(buttons = 1)), sinks.single().sent)
            assertTrue(sinks.single().closed)
            assertEquals(0, controller.buttons)
        }

    @Test
    fun `a scroll drag sends wheel counts and closes its sink, even when it throws`() {
        val result =
            runCatching {
                controller.scroll(ScrollMapper()) { move ->
                    move(0L, 0f, -ScrollMapper.DP_PER_NOTCH * 2)
                    move(20_000_000L, 0f, 0f)
                    throw IllegalStateException("gesture cancelled")
                }
            }
        assertTrue(result.isFailure)
        val sink = sinks.single()
        assertEquals(listOf(HidItem.Pointer(wheel = 2)), sink.sent)
        assertTrue(sink.closed)
    }
}
