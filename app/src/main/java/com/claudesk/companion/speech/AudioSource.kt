package com.claudesk.companion.speech

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import java.io.IOException
import java.io.OutputStream

/**
 * Where dictation's audio comes from: 16 kHz mono 16-bit PCM written into the recognizer's pipe on the
 * source's own thread (M4 WP5; WP2's capture choice). [MicSource] in the app; debug builds can swap in a file
 * (`--es dictationAudio`, verify-self without speaking).
 */
interface AudioSource {
    /** Start writing into [out]; the source closes [out] when it ends. */
    fun start(out: OutputStream)

    /** The operator stopped: stop writing and close the pipe, so the recognizer reads end-of-stream. */
    fun stop()

    companion object {
        const val SAMPLE_RATE = 16_000
        const val BYTES_PER_SEC = SAMPLE_RATE * 2
    }
}

/** The phone's microphone through `AudioRecord` (`VOICE_RECOGNITION`), only while dictation listens. */
class MicSource(
    private val context: Context,
    private val log: (String) -> Unit = {},
) : AudioSource {
    @Volatile private var stopped = false

    override fun start(out: OutputStream) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            log("dictation: mic refused (no permission)")
            closeQuietly(out)
            return
        }
        val min = AudioRecord.getMinBufferSize(AudioSource.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec =
            try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    AudioSource.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(min, AudioSource.BYTES_PER_SEC / 2),
                )
            } catch (e: IllegalArgumentException) {
                log("dictation: mic unavailable (${e.javaClass.simpleName})")
                closeQuietly(out)
                return
            } catch (e: SecurityException) {
                log("dictation: mic unavailable (${e.javaClass.simpleName})")
                closeQuietly(out)
                return
            }
        Thread({ record(rec, out) }, "dictation-mic").apply { isDaemon = true }.start()
    }

    override fun stop() {
        stopped = true
    }

    private fun record(
        rec: AudioRecord,
        out: OutputStream,
    ) {
        val buf = ByteArray(CHUNK_BYTES)
        try {
            if (rec.state == AudioRecord.STATE_INITIALIZED) {
                rec.startRecording()
                while (!stopped) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n < 0) break
                    if (n > 0) out.write(buf, 0, n)
                }
            } else {
                log("dictation: mic unavailable (not initialized)")
            }
        } catch (_: IOException) {
            // The recognizer closed its end: the session is over.
        } catch (_: IllegalStateException) {
            // Recording couldn't start.
        } finally {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.stop()
            rec.release()
            closeQuietly(out)
        }
    }

    private companion object {
        const val CHUNK_BYTES = 640 // 20 ms
    }
}

internal fun closeQuietly(out: OutputStream) {
    try {
        out.close()
    } catch (_: IOException) {
        // Already closed by the reader.
    }
}
