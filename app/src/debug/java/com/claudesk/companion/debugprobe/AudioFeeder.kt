package com.claudesk.companion.debugprobe

import android.os.SystemClock
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream

/**
 * M4 WP2 (debug builds only): plays a raw PCM file (16 kHz mono s16le) into the recognizer **in real
 * time**, the way a microphone would, through whichever pipe is attached.
 *
 * Between recognizer sessions (the restart-per-segment strategy) no pipe is attached and the audio that
 * plays meanwhile is **dropped and counted** ([lostMs]): that is exactly what a live microphone loses in
 * a restart gap. At the end of the file it plays [TAIL_MS] of silence, so the last words get a natural
 * endpoint, and then calls [onEof] (on this thread; the caller posts it to the main thread).
 */
class AudioFeeder(
    private val file: File,
    private val onEof: () -> Unit,
) : Thread("probe-audio-feeder") {
    @Volatile private var out: OutputStream? = null

    @Volatile private var stopped = false

    @Volatile var lostBytes = 0L
        private set

    val lostMs: Long get() = lostBytes * 1000 / BYTES_PER_SEC

    /** The file's length in ms of audio. */
    val audioMs: Long = file.length() * 1000 / BYTES_PER_SEC

    fun attach(stream: OutputStream) {
        out = stream
    }

    /** Stops feeding the current pipe and closes it: the recognizer reads end-of-stream. */
    fun detach() {
        val o = out
        out = null
        try {
            o?.close()
        } catch (_: IOException) {
            // Already closed by the reader.
        }
    }

    fun halt() {
        stopped = true
        detach()
        interrupt()
    }

    override fun run() {
        val start = SystemClock.elapsedRealtime()
        var played = 0L
        val buf = ByteArray(CHUNK_BYTES)
        try {
            FileInputStream(file).use { input ->
                while (!stopped) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    played += n
                    write(buf, n)
                    pace(start, played)
                }
            }
            buf.fill(0)
            var tail = TAIL_MS * BYTES_PER_SEC / 1000
            while (!stopped && tail > 0) {
                val n = minOf(tail, CHUNK_BYTES.toLong()).toInt()
                played += n
                tail -= n
                write(buf, n)
                pace(start, played)
            }
        } catch (_: InterruptedException) {
            return
        } catch (_: IOException) {
            // Unreadable file: the run ends as if the audio ended.
        }
        if (!stopped) onEof()
    }

    private fun write(
        buf: ByteArray,
        n: Int,
    ) {
        val o = out
        if (o == null) {
            lostBytes += n
            return
        }
        try {
            o.write(buf, 0, n)
        } catch (_: IOException) {
            // The recognizer closed its end (session over): drop, like a microphone nobody listens to.
            lostBytes += n
            if (out === o) out = null
        }
    }

    private fun pace(
        start: Long,
        played: Long,
    ) {
        val wait = start + played * 1000 / BYTES_PER_SEC - SystemClock.elapsedRealtime()
        if (wait > 0) sleep(wait)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val BYTES_PER_SEC = SAMPLE_RATE * 2L
        private const val CHUNK_BYTES = 640 // 20 ms
        private const val TAIL_MS = 1_500L
    }
}
