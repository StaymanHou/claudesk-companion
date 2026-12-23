package com.claudesk.companion.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.ModelDownloadListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat

/**
 * [LanguageModelPort] over the on-device `SpeechRecognizer` (M5 WP8; how it behaves: `probes.md` §M5 WP1). Each call has
 * its own recognizer, released once it has reported. Checking needs API 33 and downloading 34; the Pixel has both.
 */
class AndroidLanguageModels(
    private val context: Context,
) : LanguageModelPort {
    private val main = Handler(Looper.getMainLooper())

    private fun intent(tag: String): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)

    override fun check(
        tag: String,
        onResult: (LanguageModelPort.Support) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            onResult(LanguageModelPort.Support.Unsupported)
        } else {
            checkSupport(tag, onResult)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun checkSupport(
        tag: String,
        onResult: (LanguageModelPort.Support) -> Unit,
    ) {
        val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        var done = false
        var error = "NO_ANSWER"

        fun end(s: LanguageModelPort.Support) {
            if (done) return
            done = true
            main.post { rec.destroy() }
            onResult(s)
        }
        rec.checkRecognitionSupport(
            intent(tag),
            ContextCompat.getMainExecutor(context),
            object : RecognitionSupportCallback {
                override fun onSupportResult(s: RecognitionSupport) =
                    end(
                        when (tag) {
                            in s.installedOnDeviceLanguages -> LanguageModelPort.Support.Installed
                            in s.supportedOnDeviceLanguages, in s.pendingOnDeviceLanguages -> LanguageModelPort.Support.Downloadable
                            else -> LanguageModelPort.Support.Unsupported
                        },
                    )

                // The Pixel can answer an error first and the real result right after (M1 WP4b), so an error waits.
                override fun onError(e: Int) {
                    error = RecognizerErrors.name(e)
                }
            },
        )
        main.postDelayed({ end(LanguageModelPort.Support.Failed(error)) }, CHECK_TIMEOUT_MS)
    }

    override fun download(
        tag: String,
        onEvent: (LanguageModelPort.Download) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            onEvent(LanguageModelPort.Download.Failed("ANDROID_TOO_OLD"))
        } else {
            triggerDownload(tag, onEvent)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun triggerDownload(
        tag: String,
        onEvent: (LanguageModelPort.Download) -> Unit,
    ) {
        val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        var done = false

        fun end(e: LanguageModelPort.Download) {
            if (done) return
            done = true
            main.post { rec.destroy() }
            onEvent(e)
        }
        // A speech service that dies says nothing: without this the key would say "Downloading" until the app restarts.
        val stalled = Runnable { end(LanguageModelPort.Download.Failed("NO_ANSWER")) }

        fun heard() {
            main.removeCallbacks(stalled)
            if (!done) main.postDelayed(stalled, DOWNLOAD_STALL_MS)
        }
        heard()
        rec.triggerModelDownload(
            intent(tag),
            ContextCompat.getMainExecutor(context),
            object : ModelDownloadListener {
                override fun onProgress(completedPercent: Int) {
                    if (done) return
                    heard()
                    onEvent(LanguageModelPort.Download.Progress(completedPercent))
                }

                override fun onSuccess() = end(LanguageModelPort.Download.Done)

                override fun onScheduled() = end(LanguageModelPort.Download.Scheduled)

                override fun onError(error: Int) = end(LanguageModelPort.Download.Failed(RecognizerErrors.name(error)))
            },
        )
    }

    private companion object {
        const val CHECK_TIMEOUT_MS = 4_000L

        /** Silence this long ends a download (the whole one took 4 min on Wi-Fi, M5 WP1); a tap then looks again. */
        const val DOWNLOAD_STALL_MS = 10 * 60_000L
    }
}
