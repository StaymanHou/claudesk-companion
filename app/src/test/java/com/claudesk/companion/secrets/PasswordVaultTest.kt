package com.claudesk.companion.secrets

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import javax.crypto.AEADBadTagException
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
    private val blobs by lazy { FileBlobStore(dir) }

    // Obvious dummies, never a real password.
    private fun dummy(text: String = "dummy-Pw!1") = text.toCharArray()

    private fun vault() = PasswordVault(keys, blobs)

    private fun PasswordVault.set(pw: CharArray = dummy()) = store(beginStore(), pw)

    private fun PasswordVault.read(): CharArray {
        val session = assertNotNull(beginUnlock())
        return withPassword(session) { it.copyOf() }
    }

    private fun files() = dir.listFiles()?.map { it.name }?.sorted() ?: emptyList()

    @Test
    fun `a fresh vault is Empty`() {
        assertEquals(VaultState.Empty, vault().state.value)
        assertNull(vault().beginUnlock())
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
        v.withPassword(assertNotNull(v.beginUnlock())) { seen = it }
        assertTrue(assertNotNull(seen).all { it == '\u0000' })
    }

    @Test
    fun `the array is zeroed even when the block throws`() {
        val v = vault()
        v.set()
        var seen: CharArray? = null
        assertThrows<IllegalStateException> {
            v.withPassword(assertNotNull(v.beginUnlock())) {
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
        assertNull(v.beginUnlock())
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
        v.clear()
        assertEquals(VaultState.Empty, v.state.value)
        assertEquals(emptyList(), files())
        assertTrue(keys.aliases().isEmpty())
        assertEquals(VaultState.Empty, vault().state.value)
    }

    @Test
    fun `a refused password throws before anything is encrypted or written`() {
        val v = vault()
        val session = v.beginStore()
        for (bad in listOf(dummy("line\nbreak"), dummy("tab\there"), CharArray(0), dummy("café"))) {
            assertThrows<IllegalArgumentException> { v.store(session, bad) }
        }
        assertTrue(keys.doFinalInputs.isEmpty())
        assertEquals(emptyList(), files())
        assertEquals(VaultState.Empty, v.state.value)
    }

    @Test
    fun `the refusal message names the problem, not the characters`() {
        val v = vault()
        val e = assertThrows<IllegalArgumentException> { v.store(v.beginStore(), dummy("secret\n")) }
        assertFalse(assertNotNull(e.message).contains("secret"))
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
        v.beginStore() // the prompt is cancelled: store is never called
        assertIs<VaultState.Stored>(v.state.value)
        assertContentEquals(dummy("keep-me"), v.read())
        // The cancelled slot's key is a leftover, removed on the next open.
        assertEquals(setOf(Slot.A.alias), vault().let { keys.aliases() })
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
        val session = assertNotNull(v.beginUnlock())
        assertThrows<AEADBadTagException> { v.withPassword(session) { } }
        assertEquals(VaultState.Invalidated, v.state.value)
        assertEquals(emptyList(), files())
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
