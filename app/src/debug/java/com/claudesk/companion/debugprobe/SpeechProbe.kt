package com.claudesk.companion.debugprobe

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.claudesk.companion.speech.RecognizerErrors
import java.io.File

/**
 * M4 WP2 (debug builds only): what the Pixel's recognizers do with long, paused dictation. Questions
 * (`wbs.md` WP2): does `EXTRA_SEGMENTED_SESSION` hold one session across pauses, how often do partials
 * arrive, do biasing strings fix the product terms, and how do the on-device and default recognizers
 * compare? Audio is our own TTS of the WP4 prompts (`probes/m4wp2/make-audio.sh`), played in real time
 * through a pipe given as `EXTRA_AUDIO_SOURCE`, so nobody speaks and nothing plays aloud.
 *
 * One [Config] runs prompts `from..to`. Each prompt gets a **fresh recognizer, destroyed when the prompt
 * ends** on every path (the M1 probe destroyed it on its first callback: WP4b MINOR). Two capture
 * strategies:
 * - **segmented:** one session, `EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE`; segments arrive in
 *   `onSegmentResults` and the session ends at `onEndOfSegmentedSession` after the audio ends;
 * - **restart:** a session ends at the first pause, so another starts on the same recognizer with a new
 *   pipe after each result, as the M1 probe did with the mic; audio played between sessions is lost and
 *   counted (`lostMs`).
 *
 * Result line (the scorer `probes/wp4/score-dictation.sh` groups by `network=`, so it carries the
 * configuration label): `PROBE dictate network=<label> recognizer=… seg=… bias=… offline=… idx=N
 * ms=… audioMs=… segments=… empties=… lostMs=… partials=… firstPartialMs=… heard=… err=… text=…`.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU) // segmented sessions, audio-source input, biasing, support checks
class SpeechProbe(
    private val activity: Activity,
) {
    data class Config(
        val recognizer: String,
        val segmented: Boolean,
        /** What ends a segmented session: `audio` (the source ends) or `silence` ([silenceMs] of quiet, as a mic would). */
        val segMode: String,
        val silenceMs: Int,
        val trace: Boolean,
        val biasing: Boolean,
        val preferOffline: Boolean,
        /** M4 WP9: `off`, or `quality` / `latency` for `EXTRA_ENABLE_FORMATTING` (punctuation and capitals). */
        val formatting: String = "off",
        val audioPrefix: String,
        val from: Int,
        val to: Int,
        val label: String,
        /** M5 WP1: the BCP-47 tag for `EXTRA_LANGUAGE` (en-US unless the driver passes `--es lang`). */
        val lang: String = EN_US,
    )

    /** The live transcript of the prompt being played, for the screen. */
    val live = mutableStateOf<String?>(null)

    private val main = Handler(Looper.getMainLooper())
    private var run: Run? = null
    private var stopped = false

    private class Run(
        val config: Config,
        val idx: Int,
        val recognizer: SpeechRecognizer,
        val feeder: AudioFeeder,
    ) {
        val started = SystemClock.elapsedRealtime()
        val segments = mutableListOf<String>()
        var empties = 0
        var partials = 0
        var firstPartialMs = -1L
        var feedStarted = 0L
        var eof = false
        var sessionOpen = false
        var readEnd: ParcelFileDescriptor? = null
        var lastPartial = ""
        var done = false
    }

    /**
     * `probe=caps`: availability, and en-US support per recognizer (every callback logged and numbered).
     * M5 WP1: [lang] is the language asked about too (`lang=`, `langStatus=`, and `matches=`, the recognizer's own
     * tags for that language, e.g. `cmn-Hans-CN` for zh-CN).
     */
    fun caps(lang: String = EN_US) {
        ProbeLog.result(
            "speech-caps",
            "sdk" to Build.VERSION.SDK_INT,
            "available" to SpeechRecognizer.isRecognitionAvailable(activity),
            "onDevice" to SpeechRecognizer.isOnDeviceRecognitionAvailable(activity),
            "mic" to micGranted(),
        )
        support(lang)
    }

    /** [support]'s recognizers still waiting for late callbacks; [stop] destroys them if it comes first. */
    private val supportRecognizers = mutableListOf<SpeechRecognizer>()

    private fun support(lang: String) {
        val recognizers =
            buildList {
                if (SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)) {
                    add("ondevice" to SpeechRecognizer.createOnDeviceSpeechRecognizer(activity))
                }
                add("default" to SpeechRecognizer.createSpeechRecognizer(activity))
            }
        for ((name, rec) in recognizers) {
            supportRecognizers += rec
            var cb = 0
            var firstOk = true
            val callback =
                object : RecognitionSupportCallback {
                    override fun onSupportResult(s: RecognitionSupport) {
                        cb++
                        ProbeLog.result(
                            "speech-support",
                            "recognizer" to name,
                            "cb" to cb,
                            "result" to "ok",
                            "first" to firstOk,
                            "enUS" to enUs(s),
                            "lang" to lang,
                            "langStatus" to status(s, lang),
                            "matches" to matches(s, lang),
                            "installed" to s.installedOnDeviceLanguages.size,
                            "online" to s.onlineLanguages.size,
                        )
                        firstOk = false
                    }

                    override fun onError(error: Int) {
                        cb++
                        ProbeLog.result("speech-support", "recognizer" to name, "cb" to cb, "result" to "error", "err" to errorName(error))
                    }
                }
            rec.checkRecognitionSupport(baseIntent(lang), ContextCompat.getMainExecutor(activity), callback)
            // Later callbacks are counted, never acted on (WP4b: error 14, then `ok` twice); destroy once they've had time.
            main.postDelayed({ if (supportRecognizers.remove(rec)) rec.destroy() }, SUPPORT_WAIT_MS)
        }
    }

    /**
     * M5 WP1 `probe=download`: asks the on-device recognizer to fetch [lang]'s model
     * (`triggerModelDownload`, API 34). Logs `scheduled`, progress at each 25 % step, then `success` or `error`
     * with the elapsed ms. Nothing is downloaded for a language that's already installed (it reports success).
     */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun download(lang: String) {
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)) {
            ProbeLog.result("speech-download", "lang" to lang, "result" to "ondevice-unavailable")
            return
        }
        val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(activity)
        val t0 = SystemClock.elapsedRealtime()
        var lastStep = -1
        ProbeLog.result("speech-download", "lang" to lang, "result" to "start")
        val done = { result: String, extra: Pair<String, Any?>? ->
            ProbeLog.result(
                "speech-download",
                "lang" to lang,
                "result" to result,
                "ms" to SystemClock.elapsedRealtime() - t0,
                *listOfNotNull(extra).toTypedArray(),
            )
            main.post { rec.destroy() }
            Unit
        }
        rec.triggerModelDownload(
            baseIntent(lang),
            ContextCompat.getMainExecutor(activity),
            object : android.speech.ModelDownloadListener {
                override fun onProgress(completedPercent: Int) {
                    val step = completedPercent / 25
                    if (step != lastStep) {
                        lastStep = step
                        ProbeLog.result("speech-download", "lang" to lang, "result" to "progress", "pct" to completedPercent)
                    }
                }

                override fun onSuccess() {
                    done("success", null)
                }

                override fun onScheduled() {
                    done("scheduled", null)
                }

                override fun onError(error: Int) {
                    done("error", "err" to errorName(error))
                }
            },
        )
    }

    /** `probe=dictate`. Indices are 1-based and inclusive. */
    fun dictate(config: Config) {
        // Logged first, so the driver knows the run's intent landed (it aborts fast otherwise) and reads a failed
        // precondition's `err=` instead of reporting that the probe never started.
        ProbeLog.result("dictate", "network" to config.label, "start" to "${config.from}-${config.to}")
        when {
            !micGranted() -> fail(config, "no-mic-permission")
            config.recognizer == "ondevice" && !SpeechRecognizer.isOnDeviceRecognitionAvailable(activity) ->
                fail(config, "ondevice-unavailable")
            else -> {
                stopped = false
                begin(config, config.from)
            }
        }
    }

    fun stop() {
        stopped = true
        main.removeCallbacksAndMessages(null)
        // That also drops [support]'s delayed destroys.
        supportRecognizers.forEach { it.destroy() }
        supportRecognizers.clear()
        run?.let { end(it) }
        run = null
        live.value = null
    }

    private fun fail(
        config: Config,
        err: String,
    ) = ProbeLog.result("dictate", "network" to config.label, "err" to err, "done" to "0/0")

    private fun begin(
        config: Config,
        idx: Int,
    ) {
        val file = File(activity.filesDir, "speech/${config.audioPrefix}${"%02d".format(idx)}.pcm")
        if (!file.isFile) {
            ProbeLog.result("dictate", "network" to config.label, "idx" to idx, "err" to "no-audio-file", "text" to "")
            next(config, idx)
            return
        }
        val rec =
            if (config.recognizer == "ondevice") {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(activity)
            } else {
                SpeechRecognizer.createSpeechRecognizer(activity)
            }
        lateinit var r: Run
        val feeder = AudioFeeder(file) { main.post { onEof(r) } }
        r = Run(config, idx, rec, feeder)
        run = r
        live.value = null
        rec.setRecognitionListener(listener(r))
        session(r)
        main.postDelayed({ if (run === r && !r.done) finish(r, "timeout") }, feeder.audioMs + PROMPT_SLACK_MS)
    }

    /** Opens one recognizer session fed by a new pipe. */
    private fun session(r: Run) {
        val pipe = ParcelFileDescriptor.createPipe()
        r.readEnd?.close()
        r.readEnd = pipe[0]
        r.feeder.attach(ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]))
        r.sessionOpen = true
        r.recognizer.startListening(intentFor(r.config, pipe[0]))
    }

    private fun listener(r: Run) =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                trace(r, "ready")
                if (r.feedStarted == 0L) {
                    r.feedStarted = SystemClock.elapsedRealtime()
                    r.feeder.start()
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (p.isNullOrBlank() || r.done) return
                r.partials++
                r.lastPartial = p.trim()
                if (r.firstPartialMs < 0 && r.feedStarted > 0) r.firstPartialMs = SystemClock.elapsedRealtime() - r.feedStarted
                live.value = (r.segments + p.trim()).joinToString(" ")
            }

            override fun onSegmentResults(segmentResults: Bundle) {
                trace(r, "segment", words(segmentResults))
                addText(r, segmentResults)
            }

            override fun onEndOfSegmentedSession() {
                trace(r, "endOfSession")
                r.sessionOpen = false
                if (!r.done) finish(r, "none")
            }

            override fun onResults(results: Bundle?) {
                trace(r, "results", words(results))
                r.sessionOpen = false
                addText(r, results)
                continueOrFinish(r)
            }

            override fun onError(error: Int) {
                trace(r, "error", errorName(error))
                r.sessionOpen = false
                if (r.done) return
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    r.empties++
                    continueOrFinish(r)
                } else {
                    finish(r, errorName(error))
                }
            }

            override fun onBeginningOfSpeech() = trace(r, "speechBegin")

            override fun onRmsChanged(rmsdB: Float) = Unit

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() = trace(r, "speechEnd")

            override fun onEvent(
                eventType: Int,
                params: Bundle?,
            ) = Unit
        }

    private fun trace(
        r: Run,
        ev: String,
        detail: Any? = null,
    ) {
        if (!r.config.trace) return
        ProbeLog.result("trace", "idx" to r.idx, "t" to SystemClock.elapsedRealtime() - r.started, "ev" to ev, "detail" to detail)
    }

    private fun words(b: Bundle?): Int =
        b
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.split(' ')
            ?.count { it.isNotBlank() } ?: 0

    private fun addText(
        r: Run,
        b: Bundle?,
    ) {
        if (r.done) return
        val text = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        if (text.isNullOrBlank()) r.empties++ else r.segments.add(text.trim())
        live.value = r.segments.joinToString(" ").ifEmpty { null }
    }

    private fun onEof(r: Run) {
        if (run !== r || r.done) return
        r.eof = true
        // Close the pipe: the recognizer reads end-of-stream and delivers what it has.
        r.feeder.detach()
        if (!r.sessionOpen && !r.config.segmented) finish(r, "none")
    }

    /** Restart strategy: after a session's result, start the next one unless the audio is over. */
    private fun continueOrFinish(r: Run) {
        if (run !== r || r.done) return
        if (r.config.segmented || r.eof) {
            finish(r, "none")
        } else {
            r.feeder.detach()
            session(r)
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
            "network" to r.config.label,
            "recognizer" to r.config.recognizer,
            "seg" to (if (r.config.segmented) r.config.segMode else "restart"),
            "bias" to r.config.biasing,
            "offline" to r.config.preferOffline,
            "fmt" to r.config.formatting,
            "voice" to r.config.audioPrefix,
            "lang" to r.config.lang,
            "idx" to r.idx,
            "ms" to SystemClock.elapsedRealtime() - r.started,
            "audioMs" to r.feeder.audioMs,
            "segments" to r.segments.size,
            "empties" to r.empties,
            "lostMs" to r.feeder.lostMs,
            "partials" to r.partials,
            "firstPartialMs" to r.firstPartialMs,
            "heard" to (r.segments.isNotEmpty() || r.partials > 0),
            "lastPartialWords" to r.lastPartial.split(' ').count { it.isNotBlank() },
            "err" to err,
            // Last, so a parser can take everything after "text=".
            "text" to r.segments.joinToString(" "),
        )
        end(r)
        next(r.config, r.idx)
    }

    private fun next(
        config: Config,
        idx: Int,
    ) {
        if (idx < config.to) {
            main.postDelayed({ if (!stopped && run?.done != false) begin(config, idx + 1) }, NEXT_PROMPT_GAP_MS)
        } else {
            ProbeLog.result("dictate", "network" to config.label, "done" to "$idx/${config.to}")
            run = null
        }
    }

    /** Every exit: stop the feeder, close the pipe ends, destroy the recognizer. */
    private fun end(r: Run) {
        r.done = true
        r.feeder.halt()
        r.readEnd?.close()
        r.readEnd = null
        r.recognizer.destroy()
    }

    private fun baseIntent(lang: String = EN_US) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)

    private fun intentFor(
        c: Config,
        audio: ParcelFileDescriptor,
    ): Intent {
        val i =
            baseIntent(c.lang)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, c.preferOffline)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audio)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AudioFeeder.SAMPLE_RATE)
        if (c.segmented) {
            if (c.segMode == "silence") {
                i.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
                i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, c.silenceMs.toLong())
            } else {
                i.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
            }
        }
        if (c.biasing) i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(BIASING))
        when (c.formatting) {
            "quality" -> i.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
            "latency" -> i.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_LATENCY)
        }
        return i
    }

    private fun micGranted() =
        ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun enUs(s: RecognitionSupport): String =
        when {
            s.installedOnDeviceLanguages.any { it.equals(EN_US, true) } -> "installed"
            s.pendingOnDeviceLanguages.any { it.equals(EN_US, true) } -> "pending"
            s.supportedOnDeviceLanguages.any { it.equals(EN_US, true) } -> "supported"
            s.onlineLanguages.any { it.equals(EN_US, true) } -> "online-only"
            else -> "none"
        }

    /**
     * [lang]'s status as the recognizer lists it: an **exact tag** match (case-insensitive). M5 WP1 verify-self: a
     * family match (zh-CN ~ cmn-Hans-CN) read `installed` for a tag the recognizer then refused with
     * LANGUAGE_NOT_SUPPORTED, so only the exact tag counts; `matches=` shows the family's tags.
     */
    private fun status(
        s: RecognitionSupport,
        lang: String,
    ): String {
        fun has(list: List<String>) = list.any { it.equals(lang, true) }
        return when {
            has(s.installedOnDeviceLanguages) -> "installed"
            has(s.pendingOnDeviceLanguages) -> "pending"
            has(s.supportedOnDeviceLanguages) -> "supported"
            has(s.onlineLanguages) -> "online-only"
            else -> "none"
        }
    }

    /** Every tag the recognizer lists for [lang]'s language (any region), comma-joined: tags only, no text. */
    private fun matches(
        s: RecognitionSupport,
        lang: String,
    ): String {
        val want =
            family(
                java.util.Locale
                    .forLanguageTag(lang)
                    .language,
            )
        return (s.installedOnDeviceLanguages + s.pendingOnDeviceLanguages + s.supportedOnDeviceLanguages + s.onlineLanguages)
            .filter {
                family(
                    java.util.Locale
                        .forLanguageTag(it)
                        .language,
                ) == want
            }.distinct()
            .joinToString(",")
            .ifEmpty { "none" }
    }

    companion object {
        private const val EN_US = "en-US"

        /** Mandarin is tagged `zh` or `cmn` depending on the recognizer: one family. */
        private fun family(language: String) = if (language == "cmn") "zh" else language

        private const val NEXT_PROMPT_GAP_MS = 1_500L
        private const val PROMPT_SLACK_MS = 45_000L
        private const val SUPPORT_WAIT_MS = 5_000L

        /** The product terms WP4 saw misheard, plus the project's other jargon in the prompt set. */
        val BIASING =
            listOf(
                "Claudesk",
                "FileVault",
                "Tailscale",
                "adb",
                "OnePlus",
                "Pixel",
                "logcat",
                "keystore",
                "trackpoint",
                "handoff",
            )

        fun errorName(e: Int): String = RecognizerErrors.name(e)
    }
}
