package com.claudesk.companion.secrets

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * The vault's two key/file slots. A Replace writes the slot not in use and deletes the old one only once
 * the new blob is on disk, so a Replace cancelled at the biometric prompt keeps the old password.
 */
enum class Slot(
    val alias: String,
    val fileName: String,
) {
    A("mac-password-a", "vault-a.bin"),
    B("mac-password-b", "vault-b.bin"),
    ;

    val other: Slot get() = if (this == A) B else A
}

/** Where the ciphertext lives, one blob per [Slot]. */
interface BlobStore {
    fun read(slot: Slot): ByteArray?

    /** Replace the slot's blob in one step: a reader sees the old blob or the new one, never half. */
    fun write(
        slot: Slot,
        bytes: ByteArray,
    )

    /** Overwrite the slot's blob with zeros, then delete it. No-op when absent. Throws `IOException` if it stays. */
    fun clear(slot: Slot)

    /** When the slot's blob was written (epoch ms), or null when absent. */
    fun modifiedAt(slot: Slot): Long?
}

/**
 * The blobs as files in [dir], which on the phone is `noBackupFilesDir`: outside Auto Backup, on top of
 * the manifest's exclusions (stored-password condition 4). Plain `java.io`, so it is tested on the JVM.
 */
class FileBlobStore(
    private val dir: File,
) : BlobStore {
    private fun file(slot: Slot) = File(dir, slot.fileName)

    override fun read(slot: Slot): ByteArray? = file(slot).takeIf { it.isFile }?.readBytes()

    override fun write(
        slot: Slot,
        bytes: ByteArray,
    ) {
        dir.mkdirs()
        val tmp = File(dir, "${slot.fileName}.tmp")
        FileOutputStream(tmp).use {
            it.write(bytes)
            it.fd.sync()
        }
        check(tmp.renameTo(file(slot))) { "could not move the vault blob into place" }
    }

    override fun clear(slot: Slot) {
        for (f in listOf(file(slot), File(dir, "${slot.fileName}.tmp"))) {
            if (!f.isFile) continue
            FileOutputStream(f).use {
                it.write(ByteArray(f.length().toInt()))
                it.fd.sync()
            }
            if (!f.delete()) throw IOException("could not delete a vault blob")
        }
    }

    override fun modifiedAt(slot: Slot): Long? = file(slot).takeIf { it.isFile }?.lastModified()
}
