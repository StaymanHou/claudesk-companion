package com.claudesk.companion.probe

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * WBS 4.3 on the `<oneplus>`: the platform default recognizer only (on-device
 * recognition and audio-file input need API 31/33; those rows wait for the Pixel, M3).
 *
 * `probe=dictate network=<online|airplane> from=<n> to=<m>` walks prompts n..m from
 * `assets/dictation-prompts.txt` (`probes/wp4/assets/`). The operator's real dictation
 * is long (median ~100 words), and a SpeechRecognizer session ends at the first pause,
 * so each prompt runs in **continuous mode**: the recognizer is restarted after every
 * segment and the segments are joined, until the operator taps **Next** ([next]). Then
 * one result line is logged: the joined text, how many segments it took, and the time
 * spent between segments (where words can be lost). A fatal error (anything but
 * NO_MATCH / SPEECH_TIMEOUT, e.g. LANGUAGE_UNAVAILABLE offline) ends the prompt at once.
 */
class SpeechProbe(
    private val activity: FragmentActivity,
) {
    /** The prompt being read right now (null when idle); MainActivity shows it large. */
    val showing = mutableStateOf<String?>(null)

    /** P3.6 streaming: the recognized text so far (final segments + the live partial). */
    val live = mutableStateOf<String?>(null)

    private val prompts: List<String> by lazy {
        activity.assets
            .open(PROMPTS_ASSET)
            .bufferedReader()
            .readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
    private var recognizer: SpeechRecognizer? = null
    private var run: Run? = null

    /** One prompt's state while it is being dictated. */
    private class Run(
        val network: String,
        val idx: Int,
        val last: Int,
    ) {
        val started = SystemClock.elapsedRealtime()
        val segments = mutableListOf<String>()
        var empties = 0
        var gapMs = 0L
        var segmentEnded = 0L
        var segmentStarted = 0L
        var partials = 0
        var speechStarted = 0L
        var firstPartialMs = -1L
        var finishing = false
        var done = false
    }

    /** `probe=speech-caps`. */
    fun caps() {
        val services =
            activity.packageManager
                .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
                .joinToString(",") { "${it.serviceInfo.packageName}/${it.serviceInfo.name}" }
        ProbeLog.result(
            "speech-caps",
            "sdk" to Build.VERSION.SDK_INT,
            "available" to SpeechRecognizer.isRecognitionAvailable(activity),
            "onDevice" to onDeviceAvailable(),
            "services" to services.ifEmpty { "none" },
            "mic" to micGranted(),
            "prompts" to prompts.size,
        )
        support()
    }

    /**
     * WP4b: which recognizers can do en-US, and whether offline (installed on device).
     * One `PROBE speech-support` line per recognizer (on-device, default), API 33+.
     * `enUS` = installed | pending | supported (downloadable) | online-only | none.
     */
    private fun support() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            ProbeLog.result("speech-support", "recognizer" to "all", "result" to "n/a(API${Build.VERSION.SDK_INT})")
            return
        }
        val recognizers =
            buildList {
                if (SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)) {
                    add("on-device" to SpeechRecognizer.createOnDeviceSpeechRecognizer(activity))
                } else {
                    ProbeLog.result("speech-support", "recognizer" to "on-device", "result" to "unavailable")
                }
                add("default" to SpeechRecognizer.createSpeechRecognizer(activity))
            }
        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, EN_US)
        for ((name, rec) in recognizers) {
            // Some recognizer services call back more than once (seen on the Pixel 8a's
            // default service: an error, then two results), so every callback is numbered.
            var cb = 0
            val callback =
                object : android.speech.RecognitionSupportCallback {
                    override fun onSupportResult(s: android.speech.RecognitionSupport) {
                        cb++
                        val enUs =
                            when {
                                s.installedOnDeviceLanguages.any { it.equals(EN_US, true) } -> "installed"
                                s.pendingOnDeviceLanguages.any { it.equals(EN_US, true) } -> "pending"
                                s.supportedOnDeviceLanguages.any { it.equals(EN_US, true) } -> "supported"
                                s.onlineLanguages.any { it.equals(EN_US, true) } -> "online-only"
                                else -> "none"
                            }
                        ProbeLog.result(
                            "speech-support",
                            "recognizer" to name,
                            "cb" to cb,
                            "result" to "ok",
                            "enUS" to enUs,
                            "installed" to s.installedOnDeviceLanguages.size,
                            "pending" to s.pendingOnDeviceLanguages.size,
                            "supported" to s.supportedOnDeviceLanguages.size,
                            "online" to s.onlineLanguages.size,
                        )
                        rec.destroy()
                    }

                    override fun onError(error: Int) {
                        cb++
                        ProbeLog.result("speech-support", "recognizer" to name, "cb" to cb, "result" to "error", "err" to errorName(error))
                        rec.destroy()
                    }
                }
            try {
                rec.checkRecognitionSupport(intent, ContextCompat.getMainExecutor(activity), callback)
            } catch (e: RuntimeException) {
                ProbeLog.result("speech-support", "recognizer" to name, "result" to "exception", "exception" to e.javaClass.simpleName)
                rec.destroy()
            }
        }
    }

    /** `probe=dictate`. Indices are 1-based and inclusive. */
    fun dictate(
        network: String,
        from: Int,
        to: Int,
    ) {
        if (!micGranted()) {
            ProbeLog.result("dictate", "network" to network, "err" to "no-mic-permission")
            return
        }
        val last = minOf(to, prompts.size)
        if (from < 1 || from > last) {
            ProbeLog.result("dictate", "network" to network, "err" to "bad-range", "from" to from, "to" to to)
            return
        }
        begin(Run(network, from, last))
    }

    /** `probe=next` / the Next button: the operator has finished reading this prompt. */
    fun next() {
        val r = run ?: return
        if (r.finishing) return
        r.finishing = true
        // stopListening delivers the current segment's final result (or an error).
        recognizer?.stopListening()
        activity.window.decorView.postDelayed({ if (run === r && !r.done) finish(r, "none") }, FINISH_TIMEOUT_MS)
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
        run = null
        showing.value = null
        live.value = null
    }

    private fun begin(r: Run) {
        run = r
        live.value = null
        showing.value = "${r.idx}/${r.last} · ${r.network} · tap Next when done\n\n${prompts[r.idx - 1]}"
        segment(r)
    }

    private fun segment(r: Run) {
        recognizer?.destroy()
        val rec = SpeechRecognizer.createSpeechRecognizer(activity)
        recognizer = rec
        rec.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (r.segmentEnded > 0) r.gapMs += SystemClock.elapsedRealtime() - r.segmentEnded
                    r.segmentStarted = SystemClock.elapsedRealtime()
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (p.isNullOrBlank()) return
                    r.partials++
                    // Latency from the start of speech to the first words on screen.
                    if (r.firstPartialMs < 0 && r.speechStarted > 0) r.firstPartialMs = SystemClock.elapsedRealtime() - r.speechStarted
                    live.value = (r.segments + p.trim()).joinToString(" ")
                }

                override fun onBeginningOfSpeech() {
                    if (r.speechStarted == 0L) r.speechStarted = SystemClock.elapsedRealtime()
                }

                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) r.segments.add(text.trim()) else r.empties++
                    live.value = r.segments.joinToString(" ").ifEmpty { null }
                    continueOrFinish(r)
                }

                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        r.empties++
                        continueOrFinish(r)
                    } else {
                        finish(r, errorName(error))
                    }
                }

                override fun onRmsChanged(rmsdB: Float) = Unit

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() = Unit

                override fun onEvent(
                    eventType: Int,
                    params: Bundle?,
                ) = Unit
            },
        )
        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, r.network == "airplane")
                // Hints only: many recognizer services ignore them. `segments=` shows whether they held.
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_HINT_MS)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_HINT_MS)
        rec.startListening(intent)
    }

    private fun continueOrFinish(r: Run) {
        if (run !== r || r.done) return
        if (r.finishing) {
            finish(r, "none")
        } else {
            r.segmentEnded = SystemClock.elapsedRealtime()
            segment(r)
        }
    }

    private fun finish(
        r: Run,
        err: String,
    ) {
        if (r.done) return
        r.done = true
        ProbeLog.result(
            "dictate",
            "recognizer" to "default",
            "network" to r.network,
            "idx" to r.idx,
            "ms" to SystemClock.elapsedRealtime() - r.started,
            "segments" to r.segments.size,
            "empties" to r.empties,
            "gapMs" to r.gapMs,
            "partials" to r.partials,
            "firstPartialMs" to r.firstPartialMs,
            "err" to err,
            // Last, so a parser can take everything after "text=".
            "text" to r.segments.joinToString(" "),
        )
        if (r.idx < r.last) {
            activity.window.decorView.postDelayed({ if (run === r) begin(Run(r.network, r.idx + 1, r.last)) }, NEXT_PROMPT_GAP_MS)
        } else {
            ProbeLog.result("dictate", "network" to r.network, "done" to "${r.idx}/${r.last}")
            stop()
        }
    }

    private fun micGranted() =
        ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun onDeviceAvailable(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(activity).toString()
        } else {
            "n/a(API${Build.VERSION.SDK_INT})"
        }

    private fun errorName(e: Int): String =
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
            // API 31 constants, but older recognizer services return them too (seen on API 28).
            ERROR_TOO_MANY_REQUESTS -> "TOO_MANY_REQUESTS"
            ERROR_SERVER_DISCONNECTED -> "SERVER_DISCONNECTED"
            ERROR_LANGUAGE_NOT_SUPPORTED -> "LANGUAGE_NOT_SUPPORTED"
            ERROR_LANGUAGE_UNAVAILABLE -> "LANGUAGE_UNAVAILABLE"
            ERROR_CANNOT_CHECK_SUPPORT -> "CANNOT_CHECK_SUPPORT"
            else -> "code$e"
        }

    companion object {
        private const val PROMPTS_ASSET = "dictation-prompts.txt"
        private const val EN_US = "en-US"
        private const val NEXT_PROMPT_GAP_MS = 1500L
        private const val FINISH_TIMEOUT_MS = 4000L
        private const val SILENCE_HINT_MS = 3000L
        private const val ERROR_TOO_MANY_REQUESTS = 10
        private const val ERROR_SERVER_DISCONNECTED = 11
        private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        private const val ERROR_LANGUAGE_UNAVAILABLE = 13
        private const val ERROR_CANNOT_CHECK_SUPPORT = 14
    }
}
