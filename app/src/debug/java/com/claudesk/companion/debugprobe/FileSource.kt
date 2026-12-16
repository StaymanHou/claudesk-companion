package com.claudesk.companion.debugprobe

import android.os.SystemClock
import com.claudesk.companion.speech.AudioSource
import com.claudesk.companion.speech.closeQuietly
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream

/**
 * M4 WP5 (debug builds only, `--es dictationAudio <name>`): dictation's audio from a raw PCM file (16 kHz mono
 * s16le, `probes/m4wp2/make-audio.sh`) instead of the microphone, played **in real time** as a microphone
 * would deliver it, then **silence until [stop]**, like a quiet room, so the stop tap ends the session exactly
 * as it does with the mic. Nothing is played aloud.
 */
class FileSource(
    private val file: File,
    private val log: (String) -> Unit,
) : AudioSource {
    @Volatile private var stopped = false

    override fun start(out: OutputStream) {
        Thread({ play(out) }, "dictation-file").apply { isDaemon = true }.start()
    }

    override fun stop() {
        stopped = true
    }

    private fun play(out: OutputStream) {
        val start = SystemClock.elapsedRealtime()
        var played = 0L
        val buf = ByteArray(CHUNK_BYTES)
        try {
            FileInputStream(file).use { input ->
                while (!stopped) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    played += n
                    pace(start, played)
                }
            }
            log("dictation: audio file ended (silence until stop)")
            buf.fill(0)
            while (!stopped) {
                out.write(buf)
                played += buf.size
                pace(start, played)
            }
        } catch (_: IOException) {
            // Unreadable file, or the recognizer closed its end: the audio ends here.
        } catch (_: InterruptedException) {
            // Shutting down.
        } finally {
            closeQuietly(out)
        }
    }

    private fun pace(
        start: Long,
        played: Long,
    ) {
        val wait = start + played * 1000 / AudioSource.BYTES_PER_SEC - SystemClock.elapsedRealtime()
        if (wait > 0) Thread.sleep(wait)
    }

    private companion object {
        const val CHUNK_BYTES = 640 // 20 ms
    }
}
