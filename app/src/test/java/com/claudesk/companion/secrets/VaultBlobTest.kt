package com.claudesk.companion.secrets

import com.claudesk.companion.secrets.VaultBlob.Malformed
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class VaultBlobTest {
    private val iv = ByteArray(12) { it.toByte() }
    private val ct = ByteArray(24) { (100 + it).toByte() }

    @Test
    fun `round trip`() {
        val bytes = VaultBlob.encode(iv, ct)
        assertEquals(1 + 1 + 12 + 24, bytes.size)
        assertEquals(VaultBlob.VERSION, bytes[0])
        assertEquals(12.toByte(), bytes[1])
        val ok = assertIs<VaultBlob.Result.Ok>(VaultBlob.decode(bytes))
        assertContentEquals(iv, ok.blob.iv)
        assertContentEquals(ct, ok.blob.ciphertext)
    }

    @Test
    fun `truncated input is rejected`() {
        val bytes = VaultBlob.encode(iv, ct)
        for (n in listOf(0, 1, 2, 13, 14, 30)) {
            assertEquals(
                VaultBlob.Result.Bad(Malformed.TRUNCATED),
                VaultBlob.decode(bytes.copyOf(n)),
                "length $n",
            )
        }
    }

    @Test
    fun `a blob with no ciphertext beyond the tag is truncated`() {
        val bytes = byteArrayOf(1, 12) + iv + ByteArray(16)
        assertEquals(VaultBlob.Result.Bad(Malformed.TRUNCATED), VaultBlob.decode(bytes))
    }

    @Test
    fun `a future version is rejected`() {
        val bytes = VaultBlob.encode(iv, ct).also { it[0] = 2 }
        assertEquals(VaultBlob.Result.Bad(Malformed.WRONG_VERSION), VaultBlob.decode(bytes))
    }

    @Test
    fun `an IV length other than 12 is rejected`() {
        val bytes = VaultBlob.encode(iv, ct).also { it[1] = 16 }
        assertEquals(VaultBlob.Result.Bad(Malformed.WRONG_IV_LENGTH), VaultBlob.decode(bytes))
    }

    @Test
    fun `encode refuses a wrong IV or an empty ciphertext`() {
        assertThrows<IllegalArgumentException> { VaultBlob.encode(ByteArray(16), ct) }
        assertThrows<IllegalArgumentException> { VaultBlob.encode(iv, ByteArray(16)) }
    }
}
