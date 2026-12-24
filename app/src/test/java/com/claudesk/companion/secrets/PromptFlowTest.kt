package com.claudesk.companion.secrets

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import javax.crypto.Cipher
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/**
 * The Set flow through [PromptFlow] + [SetSteps], over the real vault on the fake key store (WP3 review
 * MAJORs SHEET-CONTROLLER-INLINE-UNTESTED and SHEET-BEGIN-NOT-ZEROED-ON-CANCEL). Every path checks that
 * the Save copy ends zeroed and that no key is left behind.
 */
class PromptFlowTest {
    @TempDir
    lateinit var dir: File

    private val keys = FakeVaultKeyStore()
    private val vault by lazy { PasswordVault(keys, FileBlobStore(dir)) }
    private val threads = QueuedThreads()
    private val prompt = FakePrompt()
    private val ends = mutableListOf<FlowEnd<StoreResult>>()
    private val logs = mutableListOf<String>()
    private val flow by lazy { PromptFlow<PasswordVault.StoreSession, StoreResult>(prompt, threads, { logs += it }, { ends += it }) }

    // Obvious dummies, never a real password.
    private fun dummy(text: String = "dummy-Pw!1") = text.toCharArray()

    private fun zeroed(a: CharArray) = a.all { it == '\u0000' }

    private fun read(): CharArray {
        val session = assertIs<BeginUnlock.Ready>(vault.beginUnlock()).session
        return assertIs<UnlockResult.Ok<CharArray>>(vault.withPassword(session) { it.copyOf() }).value
    }

    /** Runs posted work in order, one background task then one main task, so tests can stop in between. */
    class QueuedThreads : FlowThreads {
        val bg = ArrayDeque<() -> Unit>()
        val ui = ArrayDeque<() -> Unit>()

        override fun background(task: () -> Unit) {
            bg.addLast(task)
        }

        override fun main(task: () -> Unit) {
            ui.addLast(task)
        }

        fun runBackground() {
            while (bg.isNotEmpty()) bg.removeFirst()()
        }

        fun runAll() {
            while (bg.isNotEmpty() || ui.isNotEmpty()) {
                bg.removeFirstOrNull()?.invoke()
                ui.removeFirstOrNull()?.invoke()
            }
        }
    }

    class FakePrompt : PromptPort {
        val launched = mutableListOf<Pair<Cipher, PromptCopy>>()
        var cancels = 0

        /** No gate: nothing opens. */
        var missing = false
        val open get() = launched.size > cancels

        override fun launch(
            cipher: Cipher,
            copy: PromptCopy,
        ): Boolean {
            if (missing) return false
            launched += cipher to copy
            return true
        }

        override fun cancel() {
            cancels++
        }
    }

    private fun startSet(pw: CharArray): CharArray {
        assertTrue(flow.start(SetSteps(vault, pw)))
        threads.runAll()
        return pw
    }

    private fun authenticate() = flow.onOutcome(PromptOutcome.Authenticated(prompt.launched.last().first))

    @Test
    fun `Set stores the password, reports Stored, and zeroes the copy`() {
        val pw = startSet(dummy("first-one"))
        assertEquals(1, prompt.launched.size)
        assertEquals(PromptCopy.SET, prompt.launched.single().second)
        assertTrue(flow.busy.value)
        assertFalse(zeroed(pw), "the copy is kept while the prompt is open")
        authenticate()
        threads.runAll()
        assertEquals(listOf<FlowEnd<StoreResult>>(FlowEnd.Done(StoreResult.Stored)), ends)
        assertTrue(zeroed(pw))
        assertFalse(flow.busy.value)
        assertContentEquals(dummy("first-one"), read())
        assertEquals(setOf(Slot.A.alias), keys.aliases())
    }

    @Test
    fun `a cancelled prompt drops the new key, keeps the stored password, and zeroes the copy`() {
        startSet(dummy("keep-me"))
        authenticate()
        threads.runAll()
        val pw = startSet(dummy("not-this"))
        assertEquals(setOf(Slot.A.alias, Slot.B.alias), keys.aliases())
        flow.onOutcome(PromptOutcome.Cancelled)
        threads.runAll()
        assertEquals(FlowEnd.PromptClosed(PromptOutcome.Cancelled), ends.last())
        assertTrue(zeroed(pw))
        assertEquals(setOf(Slot.A.alias), keys.aliases(), "the Replace's key is gone at once")
        assertContentEquals(dummy("keep-me"), read())
        assertFalse(flow.busy.value)
    }

    @Test
    fun `every failure outcome ends the run with the outcome, drops the key, and zeroes the copy`() {
        for (outcome in listOf(
            PromptOutcome.Lockout,
            PromptOutcome.LockoutPermanent,
            PromptOutcome.NoBiometric,
            PromptOutcome.Error(7),
        )) {
            val pw = startSet(dummy())
            flow.onOutcome(outcome)
            threads.runAll()
            assertEquals(FlowEnd.PromptClosed(outcome), ends.last(), outcome.logName)
            assertTrue(zeroed(pw), outcome.logName)
            assertTrue(keys.aliases().isEmpty(), outcome.logName)
            assertEquals(VaultState.Empty, vault.state.value)
            assertFalse(flow.busy.value)
        }
    }

    @Test
    fun `a prompt that can't open ends the run instead of leaving it busy with the password`() {
        prompt.missing = true
        val pw = startSet(dummy())
        threads.runAll()
        assertEquals(FlowEnd.PromptClosed(PromptOutcome.Error(PromptOutcome.NO_GATE)), ends.last())
        assertTrue(zeroed(pw))
        assertTrue(keys.aliases().isEmpty())
        assertFalse(flow.busy.value)
    }

    @Test
    fun `a begin the vault refuses never opens the prompt, reports why, and zeroes the copy`() {
        keys.refuseGenerate = VaultFailure.NO_BIOMETRIC
        val pw = startSet(dummy())
        assertTrue(prompt.launched.isEmpty())
        assertEquals(listOf<FlowEnd<StoreResult>>(FlowEnd.Done(StoreResult.Failed(VaultFailure.NO_BIOMETRIC))), ends)
        assertTrue(zeroed(pw))
        assertFalse(flow.busy.value)
    }

    @Test
    fun `Try face again begins afresh with a new cipher and keeps the same copy until it is stored`() {
        val pw = startSet(dummy("retry-me"))
        val firstCipher = prompt.launched.single().first
        flow.onOutcome(PromptOutcome.TryAgain)
        threads.runAll()
        assertEquals(2, prompt.launched.size)
        assertNotSame(firstCipher, prompt.launched.last().first)
        assertEquals(2, keys.generated)
        assertFalse(zeroed(pw), "not zeroed between tries")
        assertTrue(ends.isEmpty())
        assertTrue(flow.busy.value)
        authenticate()
        threads.runAll()
        assertEquals(FlowEnd.Done(StoreResult.Stored), ends.single())
        assertTrue(zeroed(pw))
        assertContentEquals(dummy("retry-me"), read())
        assertEquals(1, keys.aliases().size, "the first try's key is gone")
    }

    @Test
    fun `a second Save while busy is refused and its copy zeroed at once`() {
        val first = startSet(dummy("first"))
        val second = dummy("second")
        assertFalse(flow.start(SetSteps(vault, second)))
        assertTrue(zeroed(second))
        assertFalse(zeroed(first))
        assertEquals(1, prompt.launched.size)
    }

    @Test
    fun `closing the sheet while beginStore runs zeroes the copy and drops the new key, and reports nothing`() {
        val pw = dummy()
        assertTrue(flow.start(SetSteps(vault, pw)))
        threads.runBackground() // beginStore has made the key; its result hasn't reached the main thread yet
        assertEquals(1, keys.aliases().size)
        flow.dispose()
        assertFalse(flow.busy.value)
        threads.runAll()
        assertTrue(zeroed(pw))
        assertTrue(keys.aliases().isEmpty())
        assertTrue(prompt.launched.isEmpty(), "no prompt opens after the sheet closed")
        assertTrue(ends.isEmpty())
    }

    @Test
    fun `closing the sheet before beginStore even ran zeroes the copy and leaves no key`() {
        val pw = dummy()
        assertTrue(flow.start(SetSteps(vault, pw)))
        flow.dispose()
        threads.runAll()
        assertTrue(zeroed(pw))
        assertTrue(keys.aliases().isEmpty())
        assertTrue(prompt.launched.isEmpty())
    }

    @Test
    fun `closing the sheet during a Try face again re-begin zeroes the copy and leaves no key`() {
        val pw = startSet(dummy())
        flow.onOutcome(PromptOutcome.TryAgain)
        threads.runBackground()
        flow.dispose()
        threads.runAll()
        assertTrue(zeroed(pw))
        assertTrue(keys.aliases().isEmpty())
        assertEquals(1, prompt.launched.size)
    }

    @Test
    fun `closing the sheet while the prompt is open cancels it, zeroes the copy, drops the key, and logs it`() {
        val pw = startSet(dummy())
        flow.dispose()
        assertEquals(1, prompt.cancels)
        assertTrue(zeroed(pw), "zeroed at once")
        threads.runAll()
        assertTrue(keys.aliases().isEmpty())
        assertEquals(listOf("prompt result=dropped (closed)"), logs)
        flow.onOutcome(PromptOutcome.Cancelled) // the cancel's own result, if any, is ignored
        threads.runAll()
        assertTrue(ends.isEmpty())
    }

    @Test
    fun `closing the sheet after the biometric passed still stores, zeroes the copy, and reports nothing`() {
        val pw = startSet(dummy("passed"))
        authenticate()
        flow.dispose()
        assertFalse(zeroed(pw), "store hasn't run yet: the copy must not be zeroed under it")
        threads.runAll()
        assertTrue(zeroed(pw))
        assertTrue(ends.isEmpty())
        assertContentEquals(dummy("passed"), read())
    }

    @Test
    fun `an outcome with no prompt open is ignored, and a disposed flow starts nothing`() {
        flow.onOutcome(PromptOutcome.Cancelled)
        assertTrue(ends.isEmpty())
        flow.dispose()
        val pw = dummy()
        assertFalse(flow.start(SetSteps(vault, pw)))
        assertTrue(zeroed(pw))
        threads.runAll()
        assertTrue(keys.aliases().isEmpty())
    }

    @Test
    fun `a refused password ends as Refused and is zeroed`() {
        val pw = startSet(dummy("tab\there"))
        authenticate()
        threads.runAll()
        assertIs<StoreResult.Refused>(assertIs<FlowEnd.Done<StoreResult>>(ends.single()).result)
        assertTrue(zeroed(pw))
        assertTrue(keys.aliases().isEmpty())
    }
}
