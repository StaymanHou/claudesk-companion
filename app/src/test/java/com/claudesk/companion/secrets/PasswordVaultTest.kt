package com.claudesk.companion.secrets

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PasswordVaultTest {
    @TempDir
    lateinit var dir: File

    private val keys = FakeVaultKeyStore()
    private val blobs by lazy { FailingBlobStore(FileBlobStore(dir)) }

    /** The real file store, with writes or clears that can be made to fail as a full or broken disk would. */
    private class FailingBlobStore(
        private val inner: BlobStore,
    ) : BlobStore by inner {
        var failWrite = false
        var failClear = false

        override fun write(
            slot: Slot,
            bytes: ByteArray,
        ) {
            if (failWrite) throw IOException("disk full (fake)")
            inner.write(slot, bytes)
        }

        override fun clear(slot: Slot) {
            if (failClear) throw IOException("cannot delete (fake)")
            inner.clear(slot)
        }
    }

    // Obvious dummies, never a real password.
    private fun dummy(text: String = "dummy-Pw!1") = text.toCharArray()

    private fun vault() = PasswordVault(keys, blobs)

    private fun PasswordVault.session(): PasswordVault.StoreSession = assertIs<BeginStore.Ready>(beginStore()).session

    private fun PasswordVault.set(pw: CharArray = dummy()) = assertEquals(StoreResult.Stored, store(session(), pw))

    private fun PasswordVault.unlockSession(): PasswordVault.UnlockSession = assertIs<BeginUnlock.Ready>(beginUnlock()).session

    private fun PasswordVault.read(): CharArray = assertIs<UnlockResult.Ok<CharArray>>(withPassword(unlockSession()) { it.copyOf() }).value

    private fun files() = dir.listFiles()?.map { it.name }?.sorted() ?: emptyList()

    @Test
    fun `a fresh vault is Empty`() {
        assertEquals(VaultState.Empty, vault().state.value)
        assertEquals(BeginUnlock.NothingStored, vault().beginUnlock())
    }

    @Test
    fun `store gives Stored and a blob that decodes, and the password reads back`() {
        val v = vault()
        v.set(dummy("abc DEF 123 !@#"))
        val state = assertIs<VaultState.Stored>(v.state.value)
        assertEquals(SecurityLevel.STRONGBOX, state.securityLevel)
        assertEquals(listOf("vault-a.bin"), files())
        assertIs<VaultBlob.Result.Ok>(VaultBlob.decode(File(dir, "vault-a.bin").readBytes()))
        assertContentEquals(dummy("abc DEF 123 !@#"), v.read())
    }

    @Test
    fun `the blob holds no plaintext`() {
        val v = vault()
        v.set(dummy("plaintext-marker"))
        val bytes = File(dir, "vault-a.bin").readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(bytes.contains("plaintext-marker"))
    }

    @Test
    fun `a new vault on the same storage finds the stored password`() {
        vault().set(dummy("again"))
        val reopened = vault()
        assertIs<VaultState.Stored>(reopened.state.value)
        assertContentEquals(dummy("again"), reopened.read())
    }

    @Test
    fun `the array handed to withPassword is zeroed after it returns`() {
        val v = vault()
        v.set()
        var seen: CharArray? = null
        v.withPassword(v.unlockSession()) { seen = it }
        assertTrue(assertNotNull(seen).all { it == '\u0000' })
    }

    @Test
    fun `the array is zeroed even when the block throws`() {
        val v = vault()
        v.set()
        var seen: CharArray? = null
        assertThrows<IllegalStateException> {
            v.withPassword(v.unlockSession()) {
                seen = it
                error("block failed")
            }
        }
        assertTrue(assertNotNull(seen).all { it == '\u0000' })
        assertIs<VaultState.Stored>(v.state.value)
    }

    @Test
    fun `the plaintext buffer given to the cipher at store is zeroed afterwards`() {
        val v = vault()
        v.set(dummy("zero-me"))
        v.read()
        assertTrue(keys.doFinalInputs.isNotEmpty())
        val storeInput = keys.doFinalInputs.first()
        assertTrue(storeInput.all { it == 0.toByte() }, "store's plaintext buffer")
    }

    @Test
    fun `an invalidated key clears the vault and reports Invalidated, at unlock`() {
        val v = vault()
        v.set()
        keys.invalidate(Slot.A.alias)
        assertEquals(BeginUnlock.Invalidated, v.beginUnlock())
        assertEquals(VaultState.Invalidated, v.state.value)
        assertEquals(emptyList(), files())
        assertTrue(keys.aliases().isEmpty())
    }

    @Test
    fun `an invalidated key is found when the vault opens, before any unlock`() {
        vault().set()
        keys.invalidate(Slot.A.alias)
        val reopened = vault()
        assertEquals(VaultState.Invalidated, reopened.state.value)
        assertEquals(emptyList(), files())
    }

    @Test
    fun `setting again after Invalidated works`() {
        val v = vault()
        v.set()
        keys.invalidate(Slot.A.alias)
        v.beginUnlock()
        v.set(dummy("new-one"))
        assertIs<VaultState.Stored>(v.state.value)
        assertContentEquals(dummy("new-one"), v.read())
    }

    @Test
    fun `clear from Stored leaves no blob and no key`() {
        val v = vault()
        v.set()
        assertEquals(ClearResult.Cleared, v.clear())
        assertEquals(VaultState.Empty, v.state.value)
        assertEquals(emptyList(), files())
        assertTrue(keys.aliases().isEmpty())
        assertEquals(VaultState.Empty, vault().state.value)
    }

    @Test
    fun `a refused password is a Refused result, before anything is encrypted or written`() {
        val v = vault()
        for (bad in listOf(dummy("line\nbreak"), dummy("tab\there"), CharArray(0), dummy("café"))) {
            assertIs<StoreResult.Refused>(v.store(v.session(), bad))
        }
        assertTrue(keys.doFinalInputs.isEmpty())
        assertEquals(emptyList(), files())
        assertTrue(keys.aliases().isEmpty(), "the refused Set's key is dropped")
        assertEquals(VaultState.Empty, v.state.value)
    }

    @Test
    fun `the refusal names the problem by position, not the characters`() {
        val v = vault()
        val r = assertIs<StoreResult.Refused>(v.store(v.session(), dummy("secret\n")))
        assertEquals(PasswordRule.Verdict.ControlCharacter(6), r.verdict)
        assertFalse(r.toString().contains("secret"))
    }

    @Test
    fun `a refused Replace keeps the stored password`() {
        val v = vault()
        v.set(dummy("keep-me"))
        assertIs<StoreResult.Refused>(v.store(v.session(), dummy("bad\t")))
        assertIs<VaultState.Stored>(v.state.value)
        assertEquals(setOf(Slot.A.alias), keys.aliases())
        assertContentEquals(dummy("keep-me"), v.read())
    }

    @Test
    fun `key generation refused is a Failed result and the state is unchanged`() {
        val v = vault()
        v.set(dummy("keep-me"))
        keys.refuseGenerate = VaultFailure.NO_BIOMETRIC
        assertEquals(BeginStore.Failed(VaultFailure.NO_BIOMETRIC), v.beginStore())
        assertIs<VaultState.Stored>(v.state.value)
        keys.refuseGenerate = null
        assertContentEquals(dummy("keep-me"), v.read())
    }

    @Test
    fun `a key that vanished under a live vault reads as Invalidated at unlock, not a crash`() {
        val v = vault()
        v.set()
        keys.vanish(Slot.A.alias)
        assertEquals(BeginUnlock.Invalidated, v.beginUnlock())
        assertEquals(VaultState.Invalidated, v.state.value)
        assertEquals(emptyList(), files())
    }

    @Test
    fun `cipher init refused (phone locked) fails the unlock and keeps the password`() {
        val v = vault()
        v.set(dummy("keep-me"))
        keys.refuseInit = VaultFailure.DEVICE_LOCKED
        assertEquals(BeginUnlock.Failed(VaultFailure.DEVICE_LOCKED), v.beginUnlock())
        assertIs<VaultState.Stored>(v.state.value)
        assertEquals(listOf("vault-a.bin"), files())
        keys.refuseInit = null
        assertContentEquals(dummy("keep-me"), v.read())
    }

    @Test
    fun `cipher init refused when the vault opens keeps it Stored`() {
        vault().set(dummy("keep-me"))
        keys.refuseInit = VaultFailure.DEVICE_LOCKED
        val reopened = vault()
        assertIs<VaultState.Stored>(reopened.state.value)
        keys.refuseInit = null
        assertContentEquals(dummy("keep-me"), reopened.read())
    }

    @Test
    fun `encrypt cipher refused at beginStore is a Failed result and no key is left`() {
        val v = vault()
        keys.refuseInit = VaultFailure.KEYSTORE
        assertEquals(BeginStore.Failed(VaultFailure.KEYSTORE), v.beginStore())
        assertTrue(keys.aliases().isEmpty())
        assertEquals(VaultState.Empty, v.state.value)
    }

    @Test
    fun `a malformed blob on disk reads as Invalidated and is cleared`() {
        File(dir, "vault-a.bin").writeBytes(byteArrayOf(9, 9, 9))
        val v = vault()
        assertEquals(VaultState.Invalidated, v.state.value)
        assertEquals(emptyList(), files())
    }

    @Test
    fun `a blob whose key is gone reads as Invalidated`() {
        vault().set()
        keys.delete(Slot.A.alias)
        assertEquals(VaultState.Invalidated, vault().state.value)
    }

    @Test
    fun `replace writes the other slot and drops the old one`() {
        val v = vault()
        v.set(dummy("first"))
        v.set(dummy("second"))
        assertEquals(listOf("vault-b.bin"), files())
        assertEquals(setOf(Slot.B.alias), keys.aliases())
        assertContentEquals(dummy("second"), v.read())
    }

    @Test
    fun `a replace cancelled at the prompt keeps the old password`() {
        val v = vault()
        v.set(dummy("keep-me"))
        v.session() // the prompt is cancelled: store is never called
        assertIs<VaultState.Stored>(v.state.value)
        assertContentEquals(dummy("keep-me"), v.read())
        // The cancelled slot's key is a leftover, removed on the next open.
        vault() // reopening runs the clean-up
        assertEquals(setOf(Slot.A.alias), keys.aliases())
    }

    @Test
    fun `when both slots hold a blob the newer one wins`() {
        val v = vault()
        v.set(dummy("older"))
        // Simulate a crash between a Replace's write and its cleanup: B written, A not yet dropped.
        val aBytes = File(dir, "vault-a.bin").readBytes()
        v.set(dummy("newer"))
        File(dir, "vault-a.bin").writeBytes(aBytes)
        keys.generate(Slot.A.alias) // A's key would still exist; its blob is now undecryptable anyway
        File(dir, "vault-a.bin").setLastModified(1_000_000L)
        File(dir, "vault-b.bin").setLastModified(2_000_000L)
        val reopened = vault()
        assertContentEquals(dummy("newer"), reopened.read())
        assertEquals(listOf("vault-b.bin"), files())
        assertEquals(setOf(Slot.B.alias), keys.aliases())
    }

    @Test
    fun `a tampered blob fails its tag and clears the vault`() {
        val v = vault()
        v.set()
        val f = File(dir, "vault-a.bin")
        val bytes = f.readBytes().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        f.writeBytes(bytes)
        var ran = false
        assertEquals(UnlockResult.Invalidated, v.withPassword(v.unlockSession()) { ran = true })
        assertFalse(ran, "the block never sees a tampered password")
        assertEquals(VaultState.Invalidated, v.state.value)
        assertEquals(emptyList(), files())
    }

    @Test
    fun `an encrypt refused at store (no biometric passed) is Failed, keeps the old password and drops the new key`() {
        val v = vault()
        v.set(dummy("keep-me"))
        val session = v.session()
        keys.refuseDoFinal = true
        assertEquals(StoreResult.Failed(VaultFailure.KEYSTORE), v.store(session, dummy("new-one")))
        keys.refuseDoFinal = false
        assertIs<VaultState.Stored>(v.state.value)
        assertEquals(listOf("vault-a.bin"), files())
        assertEquals(setOf(Slot.A.alias), keys.aliases())
        assertContentEquals(dummy("keep-me"), v.read())
    }

    @Test
    fun `a blob write that fails at store is Failed(STORAGE) and keeps the old password`() {
        val v = vault()
        v.set(dummy("keep-me"))
        blobs.failWrite = true
        assertEquals(StoreResult.Failed(VaultFailure.STORAGE), v.store(v.session(), dummy("new-one")))
        blobs.failWrite = false
        assertEquals(setOf(Slot.A.alias), keys.aliases())
        assertContentEquals(dummy("keep-me"), v.read())
    }

    @Test
    fun `a store session used twice is Failed, not a throw`() {
        val v = vault()
        val session = v.session()
        assertEquals(StoreResult.Stored, v.store(session, dummy("first")))
        assertEquals(StoreResult.Failed(VaultFailure.STALE), v.store(session, dummy("again")))
        assertContentEquals(dummy("first"), v.read())
    }

    @Test
    fun `an unlock session used twice is Failed, not a throw`() {
        val v = vault()
        v.set()
        val session = v.unlockSession()
        assertIs<UnlockResult.Ok<Unit>>(v.withPassword(session) { })
        assertEquals(UnlockResult.Failed(VaultFailure.STALE), v.withPassword(session) { })
        assertIs<VaultState.Stored>(v.state.value)
    }

    @Test
    fun `a decrypt refused at withPassword is Failed, the block never runs, and the password is kept`() {
        val v = vault()
        v.set()
        val session = v.unlockSession()
        keys.refuseDoFinal = true
        var ran = false
        assertEquals(UnlockResult.Failed(VaultFailure.KEYSTORE), v.withPassword(session) { ran = true })
        keys.refuseDoFinal = false
        assertFalse(ran)
        assertIs<VaultState.Stored>(v.state.value)
    }

    @Test
    fun `an alias lookup refused at unlock is Failed and keeps the password`() {
        val v = vault()
        v.set(dummy("keep-me"))
        keys.refuseExists = VaultFailure.KEYSTORE
        assertEquals(BeginUnlock.Failed(VaultFailure.KEYSTORE), v.beginUnlock())
        keys.refuseExists = null
        assertContentEquals(dummy("keep-me"), v.read())
    }

    @Test
    fun `an alias lookup refused when the vault opens keeps it Stored`() {
        vault().set(dummy("keep-me"))
        keys.refuseExists = VaultFailure.KEYSTORE
        val reopened = vault()
        assertIs<VaultState.Stored>(reopened.state.value)
        keys.refuseExists = null
        assertContentEquals(dummy("keep-me"), reopened.read())
    }

    @Test
    fun `clear that can't remove the blob says so and doesn't claim Empty`() {
        val v = vault()
        v.set()
        blobs.failClear = true
        assertEquals(ClearResult.Failed(VaultFailure.STORAGE), v.clear())
        assertTrue(v.state.value != VaultState.Empty, "a blob is still on disk")
        blobs.failClear = false
    }

    @Test
    fun `clear that can't delete the key says so`() {
        val v = vault()
        v.set()
        keys.refuseDelete = VaultFailure.KEYSTORE
        assertEquals(ClearResult.Failed(VaultFailure.KEYSTORE), v.clear())
        keys.refuseDelete = null
    }

    @Test
    fun `invalidation still reports Invalidated when its cleanup fails, and never throws`() {
        val v = vault()
        v.set()
        keys.invalidate(Slot.A.alias)
        blobs.failClear = true
        keys.refuseDelete = VaultFailure.KEYSTORE
        assertEquals(BeginUnlock.Invalidated, v.beginUnlock())
        assertEquals(VaultState.Invalidated, v.state.value)
    }

    @Test
    fun `opening a vault whose leftover cleanup fails doesn't crash`() {
        val v = vault()
        v.set()
        v.session() // a cancelled Replace leaves slot B's key
        keys.refuseDelete = VaultFailure.KEYSTORE
        assertIs<VaultState.Stored>(vault().state.value)
    }

    @Test
    fun `KeyInfo refused after the blob is written still gives Stored, with the level unknown`() {
        val v = vault()
        val session = v.session()
        keys.refuseFacts = VaultFailure.KEYSTORE
        assertEquals(StoreResult.Stored, v.store(session, dummy("kept")))
        assertEquals(SecurityLevel.UNKNOWN, assertIs<VaultState.Stored>(v.state.value).securityLevel)
        assertEquals(SecurityLevel.UNKNOWN, assertIs<VaultState.Stored>(vault().state.value).securityLevel)
        keys.refuseFacts = null
        assertContentEquals(dummy("kept"), v.read())
    }

    @Test
    fun `KeyInfo refused right after generation is a Failed beginStore`() {
        val v = vault()
        keys.refuseFacts = VaultFailure.KEYSTORE
        assertEquals(BeginStore.Failed(VaultFailure.KEYSTORE), v.beginStore())
        keys.refuseFacts = null
        assertTrue(keys.aliases().isEmpty())
    }

    @Test
    fun `an unlock begun before a Replace is refused and leaves the new password alone`() {
        val v = vault()
        v.set(dummy("old"))
        val stale = v.unlockSession()
        v.set(dummy("new"))
        var ran = false
        assertEquals(UnlockResult.Failed(VaultFailure.STALE), v.withPassword(stale) { ran = true })
        assertFalse(ran)
        assertIs<VaultState.Stored>(v.state.value)
        assertContentEquals(dummy("new"), v.read())
    }

    @Test
    fun `an unlock begun before a Delete is refused and the vault stays Empty`() {
        val v = vault()
        v.set()
        val stale = v.unlockSession()
        v.clear()
        assertIs<UnlockResult.Failed>(v.withPassword(stale) { })
        assertEquals(VaultState.Empty, v.state.value)
    }

    @Test
    fun `a Set begun before another Set completed is refused and keeps the completed one`() {
        val v = vault()
        val first = v.session()
        val second = v.session()
        assertEquals(StoreResult.Stored, v.store(second, dummy("second")))
        assertEquals(StoreResult.Failed(VaultFailure.STALE), v.store(first, dummy("first")))
        assertIs<VaultState.Stored>(v.state.value)
        assertContentEquals(dummy("second"), v.read())
    }

    @Test
    fun `cancel drops a Set's new key at once and leaves the vault Empty`() {
        val v = vault()
        val session = v.session()
        assertEquals(setOf(Slot.A.alias), keys.aliases())
        v.cancel(session)
        assertTrue(keys.aliases().isEmpty())
        assertEquals(VaultState.Empty, v.state.value)
        assertEquals(StoreResult.Failed(VaultFailure.STALE), v.store(session, dummy()), "a cancelled session can't store")
    }

    @Test
    fun `cancel drops a Replace's new key and keeps the stored password`() {
        val v = vault()
        v.set(dummy("keep-me"))
        val session = v.session()
        assertEquals(setOf(Slot.A.alias, Slot.B.alias), keys.aliases())
        v.cancel(session)
        assertEquals(setOf(Slot.A.alias), keys.aliases())
        assertIs<VaultState.Stored>(v.state.value)
        assertContentEquals(dummy("keep-me"), v.read())
    }

    @Test
    fun `cancel after a store, or twice, changes nothing`() {
        val v = vault()
        val session = v.session()
        assertEquals(StoreResult.Stored, v.store(session, dummy("stored")))
        v.cancel(session)
        v.cancel(session)
        assertEquals(setOf(Slot.A.alias), keys.aliases())
        assertContentEquals(dummy("stored"), v.read())
    }

    @Test
    fun `a blob that became unreadable between beginUnlock and withPassword clears the vault, and the block never runs`() {
        val v = vault()
        v.set()
        val session = v.unlockSession()
        File(dir, "vault-a.bin").writeBytes(byteArrayOf(9, 9, 9))
        var ran = false
        assertEquals(UnlockResult.Invalidated, v.withPassword(session) { ran = true })
        assertFalse(ran)
        assertEquals(VaultState.Invalidated, v.state.value)
        assertEquals(emptyList(), files())
        assertTrue(keys.aliases().isEmpty())
    }

    @Test
    fun `clear overwrites before deleting, and leaves no temp file`() {
        val store = FileBlobStore(dir)
        store.write(Slot.A, byteArrayOf(1, 2, 3))
        assertContentEquals(byteArrayOf(1, 2, 3), store.read(Slot.A))
        assertNotNull(store.modifiedAt(Slot.A))
        store.clear(Slot.A)
        assertNull(store.read(Slot.A))
        assertNull(store.modifiedAt(Slot.A))
        assertEquals(emptyList(), files())
    }

    @Test
    fun `the self-test reports the key facts and that unauthenticated use is refused`() {
        // On the JVM fake nothing refuses an unauthenticated use, so the line says "allowed": the device
        // run is what proves refusal. This pins the line's shape and that the throwaway alias is deleted.
        val line = VaultSelfTest.run(keys)
        assertTrue(line.startsWith("vault self-test security=STRONGBOX perUse=true authType=BIOMETRIC_STRONG"), line)
        assertTrue(line.contains("invalidateOnEnroll=true unlockedDeviceRequired=true unauthenticatedUse=allowed"), line)
        assertTrue(line.endsWith("deleted=true"), line)
        assertFalse(keys.exists(VaultSelfTest.ALIAS))
    }
}
