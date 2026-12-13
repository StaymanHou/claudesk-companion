package com.claudesk.companion.unlock

import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.SecretResult
import com.claudesk.companion.hid.Usage
import com.claudesk.companion.secrets.BeginStore
import com.claudesk.companion.secrets.FakeVaultKeyStore
import com.claudesk.companion.secrets.FileBlobStore
import com.claudesk.companion.secrets.FlowEnd
import com.claudesk.companion.secrets.PasswordRule
import com.claudesk.companion.secrets.PasswordVault
import com.claudesk.companion.secrets.PromptCopy
import com.claudesk.companion.secrets.PromptFlow
import com.claudesk.companion.secrets.PromptFlowTest
import com.claudesk.companion.secrets.PromptOutcome
import com.claudesk.companion.secrets.Slot
import com.claudesk.companion.secrets.StoreResult
import com.claudesk.companion.secrets.VaultFailure
import com.claudesk.companion.secrets.VaultState
import com.claudesk.companion.ui.keyboard.UnlockKeyAction
import com.claudesk.companion.ui.keyboard.UnlockKeyModel
import com.claudesk.companion.ui.keyboard.UnlockKeyView
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Unlock key's run (M3 WP4 Phase 3): [PromptFlow] + [UnlockSteps] over the real vault on the fake key
 * store, [HidUnlocker] over a captured send, and the key's pure rules ([UnlockKeyModel]).
 */
class UnlockFlowTest {
    @TempDir
    lateinit var dir: File

    private val keys = FakeVaultKeyStore()
    private val vault by lazy { PasswordVault(keys, FileBlobStore(dir)) }
    private val threads = PromptFlowTest.QueuedThreads()
    private val prompt = PromptFlowTest.FakePrompt()
    private val ends = mutableListOf<FlowEnd<UnlockEnd>>()
    private val flow by lazy { PromptFlow<PasswordVault.UnlockSession, UnlockEnd>(prompt, threads, {}, { ends += it }) }

    private val sent = mutableListOf<HidItem.Secret>()
    private val notices = mutableListOf<String?>()
    private val unlocker by lazy { HidUnlocker(send = { sent += it }, notice = { notices += it }) }

    // Obvious dummies, never a real password.
    private fun store(pw: String = "dummy-Pw!1") {
        val session = assertIs<BeginStore.Ready>(vault.beginStore()).session
        assertEquals(StoreResult.Stored, vault.store(session, pw.toCharArray()))
    }

    private fun tapUnlock() {
        assertTrue(flow.start(UnlockSteps(vault, unlocker)))
        threads.runAll()
    }

    private fun authenticate() {
        flow.onOutcome(PromptOutcome.Authenticated(prompt.launched.last().first))
        threads.runAll()
    }

    private fun HidItem.Secret.chars(): List<Pair<Int, Int>> = (0 until size).map { usage(it) to mods(it) }

    @Test
    fun `Unlock decrypts, sends one secret of the password's keys with the Unlock prompt copy, and ends Started`() {
        store("aB1!")
        tapUnlock()
        assertEquals(PromptCopy.UNLOCK, prompt.launched.single().second)
        assertEquals("Unlock the Mac", PromptCopy.UNLOCK.title)
        assertEquals("Types your Mac password. No Enter.", PromptCopy.UNLOCK.subtitle)
        authenticate()
        assertEquals(listOf<FlowEnd<UnlockEnd>>(FlowEnd.Done(UnlockEnd.Started)), ends)
        val s = sent.single()
        assertEquals(4, s.size)
        assertEquals(listOf(Usage.letter('a') to 0, Usage.letter('b') to 2, 0x1E to 0, 0x1E to 2), s.chars())
        assertTrue(s.chars().none { it.first == Usage.ENTER }, "never Return")
    }

    @Test
    fun `the typing's result reaches the strip as counts only`() {
        store("abc")
        tapUnlock()
        authenticate()
        sent.single().finish(SecretResult.Typed(3))
        assertEquals("Password typed (3 characters). Press ⏎ to log in.", notices.last())
        assertTrue(sent.single().isZeroed)
    }

    @Test
    fun `Try face again begins a fresh unlock with a new cipher, and nothing is sent until it passes`() {
        store()
        tapUnlock()
        val first = prompt.launched.single().first
        flow.onOutcome(PromptOutcome.TryAgain)
        threads.runAll()
        assertEquals(2, prompt.launched.size)
        assertNotSame(first, prompt.launched.last().first)
        assertTrue(sent.isEmpty())
        authenticate()
        assertEquals(1, sent.size)
    }

    @Test
    fun `a cancelled or failed prompt sends nothing and keeps the password`() {
        store("keep-me")
        for (o in listOf(PromptOutcome.Cancelled, PromptOutcome.Lockout, PromptOutcome.Error(5))) {
            tapUnlock()
            flow.onOutcome(o)
            threads.runAll()
            assertEquals(FlowEnd.PromptClosed(o), ends.last())
        }
        assertTrue(sent.isEmpty())
        assertIs<VaultState.Stored>(vault.state.value)
    }

    @Test
    fun `nothing stored ends without a prompt, and the key opens the sheet`() {
        tapUnlock()
        assertTrue(prompt.launched.isEmpty())
        val end = ends.single()
        assertEquals(FlowEnd.Done(UnlockEnd.NothingStored), end)
        assertTrue(UnlockKeyModel.opensSheet(end))
        assertNull(UnlockKeyModel.endMessage(end))
    }

    @Test
    fun `an invalidated key ends without a prompt and opens the sheet, which says set again`() {
        store()
        keys.invalidate(Slot.A.alias)
        tapUnlock()
        assertTrue(prompt.launched.isEmpty())
        assertEquals(FlowEnd.Done(UnlockEnd.Invalidated), ends.single())
        assertTrue(UnlockKeyModel.opensSheet(ends.single()))
        assertEquals(VaultState.Invalidated, vault.state.value)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a locked phone at begin keeps the password and says why`() {
        store()
        keys.refuseInit = VaultFailure.DEVICE_LOCKED
        tapUnlock()
        val end = ends.single()
        assertEquals(FlowEnd.Done(UnlockEnd.Failed(VaultFailure.DEVICE_LOCKED)), end)
        assertEquals("Unlock the phone, then try again", UnlockKeyModel.endMessage(end))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `leaving the screen while the prompt is open cancels it and sends nothing`() {
        store()
        tapUnlock()
        flow.dispose()
        threads.runAll()
        assertEquals(1, prompt.cancels)
        assertTrue(sent.isEmpty())
        assertTrue(ends.isEmpty())
    }

    @Test
    fun `HidUnlocker never enqueues Return, for every allowed character`() {
        for (c in ' '..'~') {
            unlocker.unlock(charArrayOf(c))
            assertTrue(sent.last().chars().none { it.first == Usage.ENTER || it.first == Usage.TAB }, "U+%04X".format(c.code))
        }
        assertEquals(95, sent.size)
    }

    @Test
    fun `HidUnlocker refuses a password it can't type, sends nothing, and says so without the character`() {
        val r = unlocker.unlock("ab\ncd".toCharArray())
        assertEquals(UnlockStart.Refused(PasswordRule.Verdict.ControlCharacter(2)), r)
        assertTrue(sent.isEmpty())
        assertEquals(UnlockMessages.keysRefused(PasswordRule.Verdict.ControlCharacter(2)), notices.single())
    }

    @Test
    fun `the vault zeroes the plaintext after the unlocker has queued its keys`() {
        store("zero-me")
        var seen: CharArray? = null
        val spy =
            object : Unlocker {
                override fun unlock(password: CharArray): UnlockStart {
                    seen = password
                    return unlocker.unlock(password)
                }
            }
        assertTrue(flow.start(UnlockSteps(vault, spy)))
        threads.runAll()
        authenticate()
        assertTrue(seen!!.all { it == '\u0000' })
        assertEquals(7, sent.single().size, "the secret kept its own copy of the keys")
    }

    @Test
    fun `strip messages carry counts only`() {
        assertEquals("Password typed (1 character). Press ⏎ to log in.", UnlockMessages.result(SecretResult.Typed(1)))
        assertEquals(
            "Link dropped after 3 of 12 characters. Clear the field on the Mac.",
            UnlockMessages.result(SecretResult.Dropped(3, 12)),
        )
        assertEquals(UnlockMessages.NOT_CONNECTED, UnlockMessages.result(SecretResult.Refused(12)))
        assertEquals(HidHub.NOT_RUNNING, UnlockMessages.result(SecretResult.NotRunning(12)))
    }

    @Test
    fun `the Unlock key - stored and ready unlocks, stored and not ready is disabled, empty or invalidated opens the sheet`() {
        val stored = VaultState.Stored(com.claudesk.companion.secrets.SecurityLevel.STRONGBOX, 0L)
        assertEquals(UnlockKeyView(true, UnlockKeyAction.Unlock), UnlockKeyModel.view(stored, linkReady = true, busy = false))
        assertEquals(UnlockKeyView(false, UnlockKeyAction.Unlock), UnlockKeyModel.view(stored, linkReady = false, busy = false))
        assertEquals(UnlockKeyView(false, UnlockKeyAction.Unlock), UnlockKeyModel.view(stored, linkReady = true, busy = true))
        for (s in listOf(VaultState.Empty, VaultState.Invalidated)) {
            assertEquals(UnlockKeyView(true, UnlockKeyAction.OpenSheet), UnlockKeyModel.view(s, linkReady = false, busy = false))
        }
        assertEquals(UnlockKeyView(false, null), UnlockKeyModel.view(null, linkReady = true, busy = false))
    }

    @Test
    fun `a stored password round-trips through Unlock unchanged`() {
        store("Round-trip 9?")
        var copy: CharArray? = null
        val spy =
            object : Unlocker {
                override fun unlock(password: CharArray): UnlockStart {
                    copy = password.copyOf()
                    return UnlockStart.Queued
                }
            }
        assertTrue(flow.start(UnlockSteps(vault, spy)))
        threads.runAll()
        authenticate()
        assertContentEquals("Round-trip 9?".toCharArray(), copy)
    }

    @Test
    fun `after a fully typed password the key offers Log in for 60 s, until other input or a link drop`() {
        val t = UnlockKeyModel.Typed(atMs = 1_000L, inputSeq = 7)
        assertTrue(UnlockKeyModel.loginOffered(t, nowMs = 1_000L, inputSeq = 7, linkReady = true))
        assertTrue(UnlockKeyModel.loginOffered(t, nowMs = 60_999L, inputSeq = 7, linkReady = true))
        assertFalse(UnlockKeyModel.loginOffered(t, nowMs = 61_000L, inputSeq = 7, linkReady = true), "the window ends at 60 s")
        assertFalse(UnlockKeyModel.loginOffered(t, nowMs = 2_000L, inputSeq = 8, linkReady = true), "other input ends it")
        assertFalse(UnlockKeyModel.loginOffered(t, nowMs = 2_000L, inputSeq = 7, linkReady = false), "a link drop ends it")
        assertFalse(UnlockKeyModel.loginOffered(null, nowMs = 2_000L, inputSeq = 7, linkReady = true))
    }

    @Test
    fun `the offered key reads Log in, otherwise Unlock`() {
        val stored = VaultState.Stored(com.claudesk.companion.secrets.SecurityLevel.STRONGBOX, 0L)
        val login = UnlockKeyModel.view(stored, linkReady = true, busy = false, loginOffered = true)
        assertEquals(UnlockKeyView(true, UnlockKeyAction.LogIn), login)
        assertEquals("⏎ Log in", UnlockKeyModel.label(login.action))
        assertEquals("Unlock", UnlockKeyModel.label(UnlockKeyModel.view(stored, linkReady = true, busy = false).action))
        assertEquals(
            UnlockKeyView(false, UnlockKeyAction.Unlock),
            UnlockKeyModel.view(stored, linkReady = true, busy = true, loginOffered = true),
            "a prompt already open wins",
        )
    }

    @Test
    fun `only a fully typed password arms the Log in offer`() {
        var armed = 0
        val u = HidUnlocker(send = { sent += it }, notice = { notices += it }, onTyped = { armed++ })
        for (r in listOf(SecretResult.Dropped(1, 3), SecretResult.Refused(3), SecretResult.NotRunning(3))) {
            u.unlock("abc".toCharArray())
            sent.last().finish(r)
        }
        assertEquals(0, armed)
        u.unlock("abc".toCharArray())
        sent.last().finish(SecretResult.Typed(3))
        assertEquals(1, armed)
    }

    @Test
    fun `the Unlock key's lockout says so`() {
        assertEquals(
            com.claudesk.companion.ui.password.PasswordSheetModel.LOCKOUT,
            UnlockKeyModel.endMessage(FlowEnd.PromptClosed(PromptOutcome.Lockout)),
        )
        assertNull(UnlockKeyModel.endMessage(FlowEnd.PromptClosed(PromptOutcome.Cancelled)))
    }
}
