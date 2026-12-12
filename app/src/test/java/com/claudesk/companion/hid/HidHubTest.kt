package com.claudesk.companion.hid

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

    private val logged = mutableListOf<String>()

    @BeforeEach
    fun reset() {
        HidHub.log = { logged += it }
        HidHub.debugDryRun = false
        HidHub.detach(old)
        HidHub.detach(current)
        HidHub.detach(quit)
        HidHub.setStateIfNoService(HidState.Unregistered)
        HidHub.setNotice(null)
    }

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
}
