package com.claudesk.companion.hid

import com.claudesk.companion.DebugHooks
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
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

        /** How many items one [enqueue] takes before the thread "quits". */
        var takes = Int.MAX_VALUE

        override fun enqueue(items: List<HidItem>): Int {
            val taken = if (accepts) items.take(takes) else emptyList()
            sent += taken
            return taken.size
        }

        override fun stopByUser() = Unit

        override fun openPairingWindow(seconds: Int) = Unit

        override fun forgetMac() = Unit

        override fun reconnect() = Unit

        override fun onUiVisibility(visible: Boolean) = Unit

        override fun onPairedMacOverridden() = Unit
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
        DebugHooks.dryRun = false
        HidHub.detach(old)
        HidHub.detach(current)
        HidHub.detach(quit)
        HidHub.setStateIfNoService(HidState.Unregistered)
        HidHub.setNotice(null)
        // A test that failed before finishing its secret must not leave the next ones refused: run its deadline out.
        HidHub.nowMs = { Long.MAX_VALUE }
        HidHub.typingSecret()
        clock = 0L
        HidHub.nowMs = { clock }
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
        assertEquals(HidHub.NOT_RUNNING, HidHub.notice.value?.text)
    }

    @Test
    fun `input after the service's thread has quit is not sent, and the strip says so`() {
        HidHub.attach(quit)
        HidHub.send(HidItem.Key(Usage.A))
        assertEquals(HidHub.NOT_RUNNING, HidHub.notice.value?.text)
    }

    @Test
    fun `a service that quits partway through a run says only part was sent`() {
        HidHub.attach(current)
        current.takes = 1
        val outcome = HidHub.send(listOf(HidItem.Key(Usage.A), HidItem.Key(Usage.ENTER)))
        assertEquals(SendOutcome.NotRunning, outcome)
        assertEquals(HidHub.STOPPED_PARTWAY, HidHub.notice.value?.text)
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
        assertEquals("Not sent: 🙂 日", HidHub.notice.value?.text)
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
        assertEquals(HidHub.NOT_READY, HidHub.notice.value?.text)
    }

    @Test
    fun `a dry run sends nothing and logs kinds and counts only`() {
        HidHub.attach(current)
        DebugHooks.dryRun = true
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
        DebugHooks.dryRun = true
        HidHub.send(HidItem.Key(Usage.A))
        assertNull(HidHub.notice.value)
    }

    @Test
    fun `a dry-run secret sends nothing, logs one count-only line, and is reported typed and zeroed`() {
        HidHub.attach(current)
        DebugHooks.dryRun = true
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
        assertEquals(HidHub.NOT_RUNNING, HidHub.notice.value?.text)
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
        DebugHooks.dryRun = true
        assertEquals(SendOutcome.DryRun, HidHub.send(HidItem.Key(Usage.ENTER)))
        DebugHooks.dryRun = false
        val s = secret()
        HidHub.sendSecret(s)
        assertEquals(SendOutcome.Refused, HidHub.send(HidItem.Key(Usage.ENTER)))
        s.finish(SecretResult.Typed(3))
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
        assertEquals(HidHub.TYPING_PASSWORD, HidHub.notice.value?.text)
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
        DebugHooks.dryRun = true
        HidHub.send(HidItem.Key(Usage.ENTER))
        assertEquals(start + 4, HidHub.inputSeq.value)
        HidHub.sendSecret(secret(2))
        DebugHooks.dryRun = false
        HidHub.sendSecret(secret(2))
        assertEquals(start + 4, HidHub.inputSeq.value, "the password is not the operator's input")
        (current.sent.last() as HidItem.Secret).finish(SecretResult.Typed(2))
    }
}
