package com.claudesk.companion.secrets

/**
 * The stored password's file format (arch → Milestone 3 design detail → PasswordVault):
 * `[version = 1][IV length = 12][IV][ciphertext + GCM tag]`. Pure.
 *
 * The bytes are ciphertext only. The key that opens them never leaves the phone's Keystore, so a copy of
 * the file is useless anywhere else.
 */
object VaultBlob {
    const val VERSION: Byte = 1
    const val IV_LENGTH = 12

    /** The GCM tag is 16 bytes, so a valid blob carries at least one byte more than the tag. */
    private const val TAG_LENGTH = 16
    private const val HEADER = 2

    class Decoded(
        val iv: ByteArray,
        val ciphertext: ByteArray,
    )

    enum class Malformed { TRUNCATED, WRONG_VERSION, WRONG_IV_LENGTH }

    /** Either a [Decoded] blob or why it isn't one. */
    sealed interface Result {
        class Ok(
            val blob: Decoded,
        ) : Result

        data class Bad(
            val reason: Malformed,
        ) : Result
    }

    fun encode(
        iv: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray {
        require(iv.size == IV_LENGTH) { "IV must be $IV_LENGTH bytes" }
        require(ciphertext.size > TAG_LENGTH) { "ciphertext must hold at least one byte plus the GCM tag" }
        return byteArrayOf(VERSION, IV_LENGTH.toByte()) + iv + ciphertext
    }

    fun decode(bytes: ByteArray): Result {
        if (bytes.size < HEADER) return Result.Bad(Malformed.TRUNCATED)
        if (bytes[0] != VERSION) return Result.Bad(Malformed.WRONG_VERSION)
        if (bytes[1].toInt() != IV_LENGTH) return Result.Bad(Malformed.WRONG_IV_LENGTH)
        if (bytes.size <= HEADER + IV_LENGTH + TAG_LENGTH) return Result.Bad(Malformed.TRUNCATED)
        val iv = bytes.copyOfRange(HEADER, HEADER + IV_LENGTH)
        val ciphertext = bytes.copyOfRange(HEADER + IV_LENGTH, bytes.size)
        return Result.Ok(Decoded(iv, ciphertext))
    }
}
