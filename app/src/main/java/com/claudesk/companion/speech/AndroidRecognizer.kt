package com.claudesk.companion.speech

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi

/**
 * [RecognizerPort] over the platform `SpeechRecognizer` (M4 WP5; WP2's choices, `probes.md` §M4 WP2):
 * - **the on-device recognizer**, the default one only when on-device is unavailable;
 * - **our own audio piped in as `EXTRA_AUDIO_SOURCE`, in a segmented session ended by the audio source**: the
 *   only mode that holds one session across pauses. [stop] closes the pipe; segments arrive until
 *   `onEndOfSegmentedSession`;
 * - partials on, no biasing strings (no effect in WP2);
 * - **formatting on** (M4 WP9, `EXTRA_ENABLE_FORMATTING` = quality): the on-device recognizer then punctuates and
 *   capitalizes its segments, at the same accuracy and latency (`probes.md` §M4 WP9). Spoken "comma"/"period"
 *   stay words either way.
 *
 * Main thread only (the platform's rule; its callbacks come there too). [destroy] releases the recognizer, the
 * audio and the pipe on every exit. Events carry text, which stays in memory: never logged.
 */
class AndroidRecognizer(
    private val context: Context,
    private val audioSource: () -> AudioSource,
    private val log: (String) -> Unit = {},
) : RecognizerPort {
    private var recognizer: SpeechRecognizer? = null
    private var audio: AudioSource? = null
    private var readEnd: ParcelFileDescriptor? = null
    private var onEvent: ((RecognizerEvent) -> Unit)? = null

    override fun start(
        language: DictationLanguage,
        onEvent: (RecognizerEvent) -> Unit,
    ) {
        destroy()
        this.onEvent = onEvent
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            emit(RecognizerEvent.Error("ANDROID_TOO_OLD"))
            return
        }
        open(language)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun open(language: DictationLanguage) {
        val onDevice = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val rec =
            when {
                onDevice -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                !language.onDeviceOnly &&
                    SpeechRecognizer.isRecognitionAvailable(
                        context,
                    ) -> SpeechRecognizer.createSpeechRecognizer(context)
                else -> {
                    emit(RecognizerEvent.Error("RECOGNIZER_UNAVAILABLE"))
                    return
                }
            }
        val name = if (onDevice) "ondevice" else "default"
        val pipe =
            try {
                ParcelFileDescriptor.createPipe()
            } catch (_: java.io.IOException) {
                rec.destroy()
                emit(RecognizerEvent.Error("PIPE"))
                return
            }
        val source = audioSource()
        recognizer = rec
        audio = source
        readEnd = pipe[0]
        rec.setRecognitionListener(listener(rec, name))
        log("dictation: lang=${language.tag}")
        rec.startListening(intent(pipe[0], language))
        // Audio starts at once (the pipe holds ~2 s), so the first word isn't lost waiting for onReadyForSpeech.
        source.start(ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]))
    }

    override fun stop() {
        audio?.stop()
    }

    override fun destroy() {
        onEvent = null
        audio?.stop()
        audio = null
        readEnd?.close()
        readEnd = null
        recognizer?.destroy()
        recognizer = null
    }

    private fun emit(e: RecognizerEvent) {
        onEvent?.invoke(e)
    }

    private fun listener(
        rec: SpeechRecognizer,
        name: String,
    ) = object : RecognitionListener {
        private fun live() = recognizer === rec

        override fun onReadyForSpeech(params: Bundle?) {
            if (live()) emit(RecognizerEvent.Ready(name))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val p = first(partialResults) ?: return
            if (live()) emit(RecognizerEvent.Partial(p))
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            val s = first(segmentResults) ?: return
            if (live()) emit(RecognizerEvent.Segment(s))
        }

        override fun onEndOfSegmentedSession() {
            if (live()) emit(RecognizerEvent.End)
        }

        // Not expected in a segmented session; if a recognizer ends that way, its text is the last segment.
        override fun onResults(results: Bundle?) {
            if (!live()) return
            first(results)?.let { emit(RecognizerEvent.Segment(it)) }
            if (live()) emit(RecognizerEvent.End)
        }

        override fun onError(error: Int) {
            if (live()) emit(RecognizerEvent.Error(RecognizerErrors.name(error)))
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onEvent(
            eventType: Int,
            params: Bundle?,
        ) = Unit
    }

    private fun first(b: Bundle?): String? =
        b
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.takeIf { it.isNotBlank() }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun intent(
        audio: ParcelFileDescriptor,
        language: DictationLanguage,
    ): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audio)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AudioSource.SAMPLE_RATE)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
            .putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
}

/** `SpeechRecognizer` error codes by name, for the screen and the log (M4 WP2's mapping). */
object RecognizerErrors {
    // API 33/34 constants, written as literals so minSdk 31 needs no InlinedApi exception.
    private const val ERROR_CANNOT_CHECK_SUPPORT = 14
    private const val ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS = 15

    fun name(e: Int): String =
        when (e) {
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "NETWORK_TIMEOUT"
            SpeechRecognizer.ERROR_NETWORK -> "NETWORK"
            SpeechRecognizer.ERROR_AUDIO -> "AUDIO"
            SpeechRecognizer.ERROR_SERVER -> "SERVER"
            SpeechRecognizer.ERROR_CLIENT -> "CLIENT"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "SPEECH_TIMEOUT"
            SpeechRecognizer.ERROR_NO_MATCH -> "NO_MATCH"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "RECOGNIZER_BUSY"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "INSUFFICIENT_PERMISSIONS"
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "TOO_MANY_REQUESTS"
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "SERVER_DISCONNECTED"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "LANGUAGE_NOT_SUPPORTED"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "LANGUAGE_UNAVAILABLE"
            ERROR_CANNOT_CHECK_SUPPORT -> "CANNOT_CHECK_SUPPORT"
            ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS -> "CANNOT_LISTEN_TO_DOWNLOAD_EVENTS"
            else -> "code$e"
        }
}
