package com.claudesk.companion.hid

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** HidHub's ownership and "nothing sent" rules (WP3 review: HIDHUB-STATE-OWNER-CHECK, SEND-AFTER-QUIT-SILENT). */
class HidHubTest {
    private class FakeLink(
        var accepts: Boolean = true,
    ) : HidLink {
        val sent = mutableListOf<HidItem>()

        override fun enqueue(items: List<HidItem>): Boolean {
            if (accepts) sent += items
            return accepts
        }

        override fun stopByUser() = Unit

        override fun openPairingWindow(seconds: Int) = Unit

        override fun forgetMac() = Unit

        override fun reconnect() = Unit

        override fun onUiVisibility(visible: Boolean) = Unit
    }

    private val old = FakeLink()
    private val current = FakeLink()
    private val quit = FakeLink(accepts = false)

    // Written from the dry-run text run's own thread too, so it must be safe to read while appended to.
    private val logged = CopyOnWriteArrayList<String>()

    /** Wait (≤ 5 s) for a line the dry-run thread logs just after its result. */
    private fun awaitLogged(line: String) {
        val until = System.nanoTime() + 5_000_000_000L
        while (line !in logged && System.nanoTime() < until) Thread.sleep(5)
    }

    @BeforeEach
    fun reset() {
        HidHub.log = { logged += it }
        HidHub.debugDryRun = false
        HidHub.debugDropNextTextRun = false
        HidHub.detach(old)
        HidHub.detach(current)
        HidHub.detach(quit)
        HidHub.setStateIfNoService(HidState.Unregistered)
        HidHub.setNotice(null)
        clock = 0L
        HidHub.nowMs = { clock }
        HidHub.dryRunSleep = {}
    }

    private var clock = 0L
    private val results = mutableListOf<SecretResult>()

    private fun secret(n: Int = 3) = HidItem.Secret(IntArray(n) { Usage.letter('a') }) { results += it }

    @AfterEach
    fun cleanUp() = reset()

    @Test
    fun `the attached service writes the state`() {
        HidHub.attach(current)
        HidHub.setState(current, HidState.Connected)
        assertEquals(HidState.Connected, HidHub.state.value)
    }

    @Test
    fun `an old service still tearing down can't overwrite the new one's state`() {
        HidHub.attach(old)
        HidHub.detach(old) // Disconnect: the old service is destroyed …
        HidHub.attach(current) // … and Connect starts a new one before the old teardown has run.
        HidHub.setState(current, HidState.Connected)
        HidHub.setState(old, HidState.Unregistered)
        HidHub.setStateIfNoService(HidState.Unregistered) // the old teardown's last word
        assertEquals(HidState.Connected, HidHub.state.value)
    }

    @Test
    fun `with no service attached, the no-service state is shown`() {
        HidHub.setStateIfNoService(HidState.Error(HidState.Reason.PermissionMissing))
        assertEquals(HidState.Error(HidState.Reason.PermissionMissing), HidHub.state.value)
    }

    @Test
    fun `the old instance's detach doesn't detach the new one`() {
        HidHub.attach(current)
        HidHub.detach(old)
        HidHub.setState(current, HidState.Registered)
        assertEquals(HidState.Registered, HidHub.state.value)
    }

    @Test
    fun `input with no service running is not sent, and the strip says so`() {
        HidHub.send(HidItem.Key(Usage.A))
        assertEquals(HidHub.NOT_RUNNING, HidHub.notice.value)
    }

    @Test
    fun `input after the service's thread has quit is not sent, and the strip says so`() {
        HidHub.attach(quit)
        HidHub.send(HidItem.Key(Usage.A))
        assertEquals(HidHub.NOT_RUNNING, HidHub.notice.value)
    }

    @Test
    fun `input the service takes raises no notice`() {
        HidHub.attach(current)
        HidHub.send(HidItem.Key(Usage.A))
        assertEquals(listOf<HidItem>(HidItem.Key(Usage.A)), current.sent)
        assertNull(HidHub.notice.value)
    }

    @Test
    fun `sendText queues only the typable keys and names the rest`() {
        HidHub.attach(current)
        val r = HidHub.sendText("a🙂")
        assertEquals(listOf<HidItem>(HidItem.Key(Usage.A)), current.sent)
        assertEquals(listOf("🙂"), (r as TypeResult.Untypable).chars)
    }

    @Test
    fun `sendText with nothing typable sends nothing`() {
        HidHub.attach(current)
        HidHub.sendText("🙂")
        assertEquals(emptyList(), current.sent)
    }

    @Test
    fun `untypable characters are named on the strip, each once`() {
        HidHub.attach(current)
        HidHub.sendText("a🙂b🙂日")
        assertEquals("Not sent: 🙂 日", HidHub.notice.value)
        assertEquals(listOf("HID text untypable=3"), logged)
    }

    @Test
    fun `the next fully typed text clears the untypable notice, but not another notice`() {
        HidHub.attach(current)
        HidHub.sendText("🙂")
        HidHub.sendText("ok")
        assertNull(HidHub.notice.value)
        HidHub.setNotice(HidHub.NOT_READY)
        HidHub.sendText("ok")
        assertEquals(HidHub.NOT_READY, HidHub.notice.value)
    }

    @Test
    fun `a dry run sends nothing and logs kinds and counts only`() {
        HidHub.attach(current)
        HidHub.debugDryRun = true
        HidHub.sendText("ab🙂")
        HidHub.send(listOf(HidItem.Chord(HidDescriptor.MOD_GUI, Usage.SPACE), HidItem.Wait(300)))
        assertEquals(emptyList(), current.sent)
        assertEquals(
            listOf(
                "HID dry-run: 2 items (keys=2 chords=0 waits=0 pointers=0)",
                "HID text untypable=1",
                "HID dry-run: 2 items (keys=0 chords=1 waits=1 pointers=0)",
            ),
            logged,
        )
    }

    @Test
    fun `a dry run with no service running still sends nothing and raises no notice`() {
        HidHub.debugDryRun = true
        HidHub.send(HidItem.Key(Usage.A))
        assertNull(HidHub.notice.value)
    }

    @Test
    fun `a dry-run secret sends nothing, logs one count-only line, and is reported typed and zeroed`() {
        HidHub.attach(current)
        HidHub.debugDryRun = true
        val s = secret(3)
        HidHub.sendSecret(s)
        assertTrue(current.sent.isEmpty())
        assertEquals(listOf("HID dry-run: secret: 3 keys"), logged)
        assertEquals(listOf<SecretResult>(SecretResult.Typed(3)), results)
        assertTrue(s.isZeroed)
        assertFalse(HidHub.typingSecret())
    }

    @Test
    fun `a secret with no service running, or after its thread quit, is not sent, zeroed, and the strip says so`() {
        val s = secret()
        HidHub.sendSecret(s)
        assertEquals(SecretResult.NotRunning(3), results.single())
        assertTrue(s.isZeroed)
        assertEquals(HidHub.NOT_RUNNING, HidHub.notice.value)
        HidHub.attach(quit)
        val t = secret()
        HidHub.sendSecret(t)
        assertEquals(SecretResult.NotRunning(3), results.last())
        assertTrue(t.isZeroed)
        assertFalse(HidHub.typingSecret())
    }

    @Test
    fun `send says what became of it - queued, dry run, refused while a secret types, or no service`() {
        assertEquals(SendOutcome.NotRunning, HidHub.send(HidItem.Key(Usage.ENTER)))
        HidHub.attach(quit)
        assertEquals(SendOutcome.NotRunning, HidHub.send(HidItem.Key(Usage.ENTER)), "a service that has quit took nothing")
        HidHub.detach(quit)
        HidHub.attach(current)
        assertEquals(SendOutcome.Queued, HidHub.send(HidItem.Key(Usage.ENTER)))
        HidHub.debugDryRun = true
        assertEquals(SendOutcome.DryRun, HidHub.send(HidItem.Key(Usage.ENTER)))
        HidHub.debugDryRun = false
        val s = secret()
        HidHub.sendSecret(s)
        assertEquals(SendOutcome.Refused, HidHub.send(HidItem.Key(Usage.ENTER)))
        s.finish(SecretResult.Typed(3))
        assertTrue(SendOutcome.Queued.sent && SendOutcome.DryRun.sent)
        assertFalse(SendOutcome.Refused.sent || SendOutcome.NotRunning.sent)
    }

    @Test
    fun `while a secret is typing, keys, text and the trackpad are refused with a notice, not queued`() {
        HidHub.attach(current)
        HidHub.setState(current, HidState.Connected)
        val s = secret()
        HidHub.sendSecret(s)
        assertEquals(listOf<HidItem>(s), current.sent)
        assertTrue(HidHub.typingSecret())

        HidHub.send(HidItem.Key(Usage.ENTER))
        HidHub.sendText("x")
        val sink = HidHub.openPointerSink()
        assertFalse(sink.ready)
        sink.send(HidItem.Pointer(dx = 3))
        sink.close()
        assertEquals(listOf<HidItem>(s), current.sent, "nothing else reached the service")
        assertEquals(HidHub.TYPING_PASSWORD, HidHub.notice.value)
        assertTrue(logged.any { it == "HID input refused (typing the password, 1 items)" })

        s.finish(SecretResult.Typed(3)) // the HID thread's result
        assertFalse(HidHub.typingSecret())
        HidHub.send(HidItem.Key(Usage.ENTER))
        assertEquals(2, current.sent.size, "input flows again once the secret reported")
    }

    @Test
    fun `a second secret while one is typing is refused and zeroed, and the first is untouched`() {
        HidHub.attach(current)
        val first = secret()
        HidHub.sendSecret(first)
        val second = secret(2)
        HidHub.sendSecret(second)
        assertEquals(listOf<SecretResult>(SecretResult.Refused(2)), results)
        assertTrue(second.isZeroed)
        assertFalse(first.isZeroed)
        assertEquals(listOf<HidItem>(first), current.sent)
        first.finish(SecretResult.Typed(3))
    }

    @Test
    fun `a result that never comes stops blocking input and zeroes the keys at the safety deadline`() {
        HidHub.attach(current)
        val s = secret(3)
        HidHub.sendSecret(s)
        clock += 3 * 200L + 10_000L
        assertTrue(HidHub.typingSecret())
        assertFalse(s.isZeroed)
        clock += 1
        assertFalse(HidHub.typingSecret())
        assertTrue(logged.contains("HID secret: no result in time, input unblocked"))
        assertTrue(s.isZeroed, "a secret its HID thread never ran is zeroed at the deadline")
        assertEquals(listOf<SecretResult>(SecretResult.NotRunning(3)), results)
    }

    /** True when another thread can take the hub's lock now (it calls typingSecret, which takes it). */
    private fun hubLockFree(): Boolean {
        val t = Thread { HidHub.typingSecret() }
        t.start()
        t.join(2_000)
        return !t.isAlive
    }

    @Test
    fun `results are reported outside the hub's lock, at the deadline and for a refused second secret`() {
        HidHub.attach(current)
        val free = mutableListOf<Boolean>()
        val stuck = HidItem.Secret(IntArray(1) { Usage.letter('a') }) { free += hubLockFree() }
        HidHub.sendSecret(stuck)
        val second = HidItem.Secret(IntArray(1) { Usage.letter('a') }) { free += hubLockFree() }
        HidHub.sendSecret(second) // refused: the first is still typing
        clock += 200L + 10_000L + 1
        HidHub.typingSecret() // the deadline finishes the first
        assertEquals(listOf(true, true), free)
    }

    @Test
    fun `the input count moves on every send and pointer gesture, dry run included, never on a secret`() {
        HidHub.attach(current)
        val start = HidHub.inputSeq.value
        HidHub.send(HidItem.Key(Usage.ENTER))
        HidHub.sendText("a")
        HidHub.openPointerSink().close()
        HidHub.debugDryRun = true
        HidHub.send(HidItem.Key(Usage.ENTER))
        assertEquals(start + 4, HidHub.inputSeq.value)
        HidHub.sendSecret(secret(2))
        HidHub.debugDryRun = false
        HidHub.sendSecret(secret(2))
        assertEquals(start + 4, HidHub.inputSeq.value, "the password is not the operator's input")
        (current.sent.last() as HidItem.Secret).finish(SecretResult.Typed(2))
    }

    // --- M4 WP4: text runs -------------------------------------------------------------------------------

    private val textResults = mutableListOf<TextResult>()

    private fun sendRun(text: CharSequence = "abc") = HidHub.sendTextRun(text) { textResults += it }

    private fun queuedRun() = current.sent.last() as HidItem.TextRun

    @Test
    fun `a text run is queued as one item, shows its progress, and refuses other input until it reports`() {
        HidHub.attach(current)
        HidHub.setState(current, HidState.Connected)
        sendRun("abc")
        val run = queuedRun()
        assertEquals(listOf<HidItem>(run), current.sent, "one item, not one per character")
        assertEquals(3, run.size)
        assertTrue(HidHub.typingText())
        assertFalse(HidHub.typingSecret())

        assertEquals(SendOutcome.Refused, HidHub.send(HidItem.Key(Usage.ENTER)))
        HidHub.sendText("x")
        val sink = HidHub.openPointerSink()
        assertFalse(sink.ready)
        sink.send(HidItem.Pointer(dx = 3))
        sink.close()
        val s = secret()
        HidHub.sendSecret(s)
        assertEquals(listOf<SecretResult>(SecretResult.Refused(3)), results)
        assertTrue(s.isZeroed)
        assertEquals(listOf<HidItem>(run), current.sent, "nothing else reached the service")
        assertEquals(HidHub.TYPING_PROMPT, HidHub.notice.value)
        assertTrue(logged.contains("HID input refused (typing the prompt, 1 items)"))
        assertTrue(logged.contains("HID secret refused (typing the prompt)"))

        run.finish(TextResult.Typed(3)) // the HID thread's result
        assertFalse(HidHub.typingText())
        assertEquals(SendOutcome.Queued, HidHub.send(HidItem.Key(Usage.ENTER)))
        assertEquals(listOf<TextResult>(TextResult.Typed(3)), textResults)
    }

    @Test
    fun `a second text run while one types is refused, and the first's progress is untouched`() {
        HidHub.attach(current)
        sendRun("abc")
        val first = queuedRun()
        sendRun("de")
        assertEquals(listOf<TextResult>(TextResult.Refused(2)), textResults)
        assertEquals(listOf<HidItem>(first), current.sent)
        assertTrue(HidHub.typingText(), "the first still holds the slot")
        assertTrue(logged.contains("HID text refused (another is still typing)"))
        first.finish(TextResult.Typed(3))
    }

    @Test
    fun `a text run while the password types is refused`() {
        HidHub.attach(current)
        val s = secret()
        HidHub.sendSecret(s)
        sendRun("abc")
        assertEquals(listOf<TextResult>(TextResult.Refused(3)), textResults)
        assertEquals(HidHub.TYPING_PASSWORD, HidHub.notice.value)
        assertTrue(HidHub.typingSecret(), "the refused run didn't free the secret's slot")
        s.finish(SecretResult.Typed(3))
    }

    @Test
    fun `a text run with no service running, or after its thread quit, is not sent and the strip says so`() {
        sendRun("abc")
        assertEquals(TextResult.NotRunning(3), textResults.single())
        assertEquals(HidHub.NOT_RUNNING, HidHub.notice.value)
        assertFalse(HidHub.typingText())
        HidHub.attach(quit)
        sendRun("abc")
        assertEquals(TextResult.NotRunning(3), textResults.last())
        assertFalse(HidHub.typingText())
    }

    @Test
    fun `Stop cancels the run typing now, and does nothing when none types`() {
        HidHub.stopTextRun()
        assertFalse(logged.contains("HID text: stop requested"))
        HidHub.attach(current)
        sendRun("abc")
        val run = queuedRun()
        HidHub.stopTextRun()
        assertTrue(run.isCancelled)
        assertTrue(logged.contains("HID text: stop requested"))
        run.finish(TextResult.Stopped(0, 3))
        assertEquals(listOf<TextResult>(TextResult.Stopped(0, 3)), textResults)
    }

    @Test
    fun `a text run's result that never comes unblocks input at its own deadline and cancels the run`() {
        HidHub.attach(current)
        sendRun("abc")
        val run = queuedRun()
        clock += 3 * 100L + 10_000L
        assertTrue(HidHub.typingText())
        clock += 1
        assertFalse(HidHub.typingText())
        assertTrue(logged.contains("HID text: no result in time, input unblocked"))
        assertTrue(run.isCancelled, "a loop still somehow typing stops at its next key")
        assertEquals(listOf<TextResult>(TextResult.NotRunning(3)), textResults)
    }

    @Test
    fun `untypable characters are named on the strip and the typable rest runs`() {
        HidHub.attach(current)
        val r = sendRun("ab🙂c")
        assertTrue(r is TypeResult.Untypable)
        assertEquals(3, queuedRun().size)
        assertEquals("Not sent: 🙂", HidHub.notice.value)
        queuedRun().finish(TextResult.Typed(3))
    }

    @Test
    fun `nothing typable sends nothing and reports typed zero at once`() {
        HidHub.attach(current)
        sendRun("🙂")
        assertEquals(emptyList(), current.sent)
        assertEquals(listOf<TextResult>(TextResult.Typed(0)), textResults)
        assertFalse(HidHub.typingText())
    }

    @Test
    fun `a dry-run text run walks the keys on its own thread, refuses other input meanwhile, and can be stopped`() {
        HidHub.attach(current)
        HidHub.debugDryRun = true
        val inRun = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val done = CountDownLatch(1)
        HidHub.dryRunSleep = {
            inRun.countDown()
            resume.await(5, TimeUnit.SECONDS)
        }
        HidHub.sendTextRun("zebra") {
            textResults += it
            done.countDown()
        }
        assertTrue(inRun.await(5, TimeUnit.SECONDS), "the run started")
        assertTrue(logged.contains("HID dry-run: text: 5 keys"))
        assertEquals(SendOutcome.Refused, HidHub.send(HidItem.Key(Usage.ENTER)), "refused, not logged as a dry-run send")
        assertFalse(logged.any { it.startsWith("HID dry-run: 1 items") })
        HidHub.stopTextRun()
        resume.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(listOf<TextResult>(TextResult.Stopped(1, 5)), textResults)
        awaitLogged("HID dry-run: text: stopped 1/5") // the dry-run thread logs its summary just after the result
        assertTrue(logged.contains("HID dry-run: text: stopped 1/5"))
        assertEquals(emptyList(), current.sent, "nothing reached the service")
        assertFalse(HidHub.typingText())
    }

    @Test
    fun `a dry-run text run with nothing in its way runs to the end, and no log line spells the text`() {
        HidHub.debugDryRun = true
        val done = CountDownLatch(1)
        HidHub.sendTextRun("zebra crossing") {
            textResults += it
            done.countDown()
        }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        awaitLogged("HID dry-run: text: typed 14/14")
        assertEquals(listOf<TextResult>(TextResult.Typed(14)), textResults)
        assertTrue(logged.contains("HID dry-run: text: typed 14/14"))
        assertFalse(logged.any { "zebra" in it || "crossing" in it })
    }

    @Test
    fun `the debug drop hook ends the next dry-run text run Dropped after half its keys, once`() {
        HidHub.debugDryRun = true
        HidHub.debugDropNextTextRun = true
        val first = CountDownLatch(1)
        HidHub.sendTextRun("abcdefghij") {
            textResults += it
            first.countDown()
        }
        assertTrue(first.await(5, TimeUnit.SECONDS))
        awaitLogged("HID dry-run: text: dropped 5/10")
        assertEquals(listOf<TextResult>(TextResult.Dropped(5, 10)), textResults)
        assertTrue(HidHub.notice.value!!.startsWith("Link dropped after 5 of 10 keys"))
        assertFalse(HidHub.debugDropNextTextRun, "consumed by that run")
        val second = CountDownLatch(1)
        HidHub.sendTextRun("abcd") {
            textResults += it
            second.countDown()
        }
        assertTrue(second.await(5, TimeUnit.SECONDS))
        assertEquals(TextResult.Typed(4), textResults.last())
    }

    @Test
    fun `a text run counts as the operator's input`() {
        HidHub.attach(current)
        val start = HidHub.inputSeq.value
        sendRun("ab")
        assertEquals(start + 1, HidHub.inputSeq.value)
        queuedRun().finish(TextResult.Typed(2))
    }

    @Test
    fun `during a dry-run text run the trackpad and the password are refused too`() {
        HidHub.debugDryRun = true
        val inRun = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val done = CountDownLatch(1)
        HidHub.dryRunSleep = {
            inRun.countDown()
            resume.await(5, TimeUnit.SECONDS)
        }
        HidHub.sendTextRun("abc") {
            textResults += it
            done.countDown()
        }
        assertTrue(inRun.await(5, TimeUnit.SECONDS))
        val sink = HidHub.openPointerSink()
        assertFalse(sink.ready, "a gesture during the run is refused, not counted as a dry-run send")
        sink.send(HidItem.Pointer(dx = 3))
        sink.close()
        assertFalse(logged.any { it.startsWith("HID dry-run: pointer") })
        val s = secret()
        HidHub.sendSecret(s)
        assertEquals(listOf<SecretResult>(SecretResult.Refused(3)), results)
        HidHub.stopTextRun()
        resume.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun `a trackpad gesture that outlives a dry-run text run still sends nothing`() {
        HidHub.attach(current)
        HidHub.setState(current, HidState.Connected) // the dry run is used with the link up
        HidHub.debugDryRun = true
        val inRun = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val done = CountDownLatch(1)
        HidHub.dryRunSleep = {
            inRun.countDown()
            resume.await(5, TimeUnit.SECONDS)
        }
        HidHub.sendTextRun("abc") {
            textResults += it
            done.countDown()
        }
        assertTrue(inRun.await(5, TimeUnit.SECONDS))
        val sink = HidHub.openPointerSink() // the finger goes down while the run types
        sink.send(HidItem.Pointer(dx = 3)) // refused
        HidHub.dryRunSleep = {}
        resume.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS), "the run ends while the finger is still down")
        assertTrue(sink.ready, "the link is up and nothing types: the sink would send")
        repeat(3) { sink.send(HidItem.Pointer(dx = 2)) }
        sink.close()
        assertEquals(emptyList(), current.sent, "a dry run never queues a report for the Mac")
    }

    @Test
    fun `a stopped or dropped run leaves a notice with its counts, and the next input clears it`() {
        HidHub.attach(current)
        sendRun("abc")
        queuedRun().finish(TextResult.Stopped(1, 3))
        assertEquals("Stopped after 1 of 3 keys — the rest wasn't sent", HidHub.notice.value)
        HidHub.send(HidItem.Key(Usage.ENTER))
        assertNull(HidHub.notice.value, "cleared by the next input")

        sendRun("abcd")
        queuedRun().finish(TextResult.Dropped(2, 4))
        assertEquals("Link dropped after 2 of 4 keys — the rest wasn't sent", HidHub.notice.value)
        HidHub.openPointerSink().close()
        assertNull(HidHub.notice.value, "a trackpad gesture clears it too")
    }

    @Test
    fun `a full run clears the typing notice, and a later notice isn't cleared by the next input`() {
        HidHub.attach(current)
        sendRun("abc")
        val run = queuedRun()
        HidHub.send(HidItem.Key(Usage.ENTER)) // refused: sets the typing notice
        assertEquals(HidHub.TYPING_PROMPT, HidHub.notice.value)
        run.finish(TextResult.Typed(3))
        assertNull(HidHub.notice.value)

        sendRun("ab")
        queuedRun().finish(TextResult.Stopped(1, 2))
        HidHub.setNotice(HidHub.NOT_READY) // something newer replaced the stop notice
        HidHub.send(HidItem.Key(Usage.ENTER))
        assertEquals(HidHub.NOT_READY, HidHub.notice.value, "only the run's own notice is cleared")
    }
}
