package com.claudesk.companion

import android.content.Context
import android.content.Intent
import android.util.Log
import com.claudesk.companion.companion.CompanionTuning
import com.claudesk.companion.companion.DictationHub
import com.claudesk.companion.debugprobe.FileSource
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.ui.keyboard.EditorFlags
import java.io.File

/**
 * M4 WP3 debug-only tuning extras (src/debug; the release build's twin does nothing). Memory only: a process
 * restart restores the defaults.
 *
 *   am start … --ei sendSwipeDp N    the Dictate/Send key's swipe-to-send threshold in dp (0 or less: the default)
 *   am start … --ei stripInsetDp N   the scroll strip's inset from the 16 dp padding in dp (negative: the default)
 *   am start … --ei textRunDemo N    M4 WP4: send N characters of generated ASCII text as one text run, **dry run
 *                                    only** (refused, and logged, while `hidDryRun` is off: it would type on the
 *                                    Mac). Pass `--ez hidDryRun true` in the same start. The extra is consumed, so
 *                                    a recreated activity doesn't send it again.
 *   am start … --es dictationAudio N M4 WP5: the next dictations read `files/speech/N` (raw 16 kHz mono s16le, from
 *                                    `probes/m4wp2/make-audio.sh`) in real time instead of the microphone, then
 *                                    silence until the stop tap. `"''"` goes back to the microphone. A missing
 *                                    file is refused and logged. Nothing is played aloud.
 *   am start … --ez dictationDropNext true  M4 WP5: the next dry-run text run ends Dropped after half its keys (a
 *                                    link drop mid-segment), **dry run only** (refused, and logged, otherwise).
 *
 *   am start … --ei dryRunTextScale N  M4 WP9: the dry run's text runs take N times their real time (1–20; 1 or
 *                                    less: real timing), so a device check can tap while a dictation's last
 *                                    words type. Only the dry run's links read it.
 *
 *   am start … --ei imeInputType N   M4 WP7: the next "Type here" session reports inputType N (negative: the
 *   am start … --ei imeOptions N     pinned `EditorFlags` value), so a probe can see what Gboard offers (its mic)
 *                                    under other flags. Logged on the session start line as usual.
 *
 * The operator tries values by feel at verify-human; the chosen one goes into `CompanionTuning`'s default.
 */
object CompanionDebugExtras {
    fun handle(
        context: Context,
        intent: Intent?,
    ) {
        if (intent == null) return
        if (intent.hasExtra(DICTATION_DROP_NEXT)) {
            val on = intent.getBooleanExtra(DICTATION_DROP_NEXT, false)
            intent.removeExtra(DICTATION_DROP_NEXT)
            if (on && !HidHub.debugDryRun) {
                Log.i(AppInfo.LOG_TAG, "dictation: dropNext refused (dry run off)")
            } else {
                HidHub.debugDropNextTextRun = on
                Log.i(AppInfo.LOG_TAG, "dictation: dropNext=$on")
            }
        }
        if (intent.hasExtra(DICTATION_AUDIO)) {
            val name = intent.getStringExtra(DICTATION_AUDIO)?.takeIf { it.isNotBlank() }
            val file = name?.let { File(File(context.filesDir, "speech"), it) }
            when {
                file == null -> {
                    DictationHub.audioOverride = null
                    Log.i(AppInfo.LOG_TAG, "dictation: audio=mic")
                }
                !file.isFile -> Log.i(AppInfo.LOG_TAG, "dictation: audio file refused (missing)")
                else -> {
                    DictationHub.audioOverride = { FileSource(file) { Log.i(AppInfo.LOG_TAG, it) } }
                    Log.i(AppInfo.LOG_TAG, "dictation: audio=file")
                }
            }
        }
        if (intent.hasExtra(DRY_RUN_TEXT_SCALE)) {
            HidHub.debugDryRunTextScale = intent.getIntExtra(DRY_RUN_TEXT_SCALE, 1).coerceIn(1, 20)
            Log.i(AppInfo.LOG_TAG, "companion dryRunTextScale=${HidHub.debugDryRunTextScale}")
        }
        if (intent.hasExtra(SEND_SWIPE_DP)) {
            val dp = intent.getIntExtra(SEND_SWIPE_DP, 0)
            CompanionTuning.sendSwipeDp = if (dp > 0) dp else CompanionTuning.DEFAULT_SEND_SWIPE_DP
            Log.i(AppInfo.LOG_TAG, "companion sendSwipeDp=${CompanionTuning.sendSwipeDp}")
        }
        if (intent.hasExtra(STRIP_INSET_DP)) {
            val dp = intent.getIntExtra(STRIP_INSET_DP, -1)
            CompanionTuning.stripInsetDp = if (dp >= 0) dp else CompanionTuning.DEFAULT_STRIP_INSET_DP
            Log.i(AppInfo.LOG_TAG, "companion stripInsetDp=${CompanionTuning.stripInsetDp}")
        }
        if (intent.hasExtra(IME_INPUT_TYPE)) {
            val v = intent.getIntExtra(IME_INPUT_TYPE, -1)
            EditorFlags.debugInputType = v.takeIf { it >= 0 }
            Log.i(AppInfo.LOG_TAG, "companion imeInputType=${EditorFlags.inputType().toString(16)}")
        }
        if (intent.hasExtra(IME_OPTIONS)) {
            val v = intent.getIntExtra(IME_OPTIONS, -1)
            EditorFlags.debugImeOptions = v.takeIf { it >= 0 }
            Log.i(AppInfo.LOG_TAG, "companion imeOptions=${EditorFlags.imeOptions().toString(16)}")
        }
        if (intent.hasExtra(TEXT_RUN_DEMO)) {
            val n = intent.getIntExtra(TEXT_RUN_DEMO, 0)
            intent.removeExtra(TEXT_RUN_DEMO)
            if (!HidHub.debugDryRun) {
                Log.i(AppInfo.LOG_TAG, "companion textRunDemo refused (dry run off)")
            } else if (n > 0) {
                Log.i(AppInfo.LOG_TAG, "companion textRunDemo chars=$n")
                HidHub.sendTextRun(demoText(n)) {}
            }
        }
    }

    /**
     * [n] characters of plain ASCII prose, deterministic, with line breaks. Every sentence holds
     * [DEMO_MARKER], a word nothing else logs, so a device check can grep the log for leaked text.
     */
    fun demoText(n: Int): String {
        val sentence = "The $DEMO_MARKER sings over the quiet harbour, and the tide comes in at seven. "
        val b = StringBuilder(n + sentence.length)
        var line = 0
        while (b.length < n) {
            b.append(sentence)
            if (++line % 3 == 0) b.setCharAt(b.length - 1, '\n')
        }
        b.setLength(n)
        return b.toString()
    }

    const val DEMO_MARKER = "zebrafinch"

    private const val TEXT_RUN_DEMO = "textRunDemo"
    private const val DICTATION_AUDIO = "dictationAudio"
    private const val DICTATION_DROP_NEXT = "dictationDropNext"
    private const val SEND_SWIPE_DP = "sendSwipeDp"
    private const val DRY_RUN_TEXT_SCALE = "dryRunTextScale"
    private const val STRIP_INSET_DP = "stripInsetDp"
    private const val IME_INPUT_TYPE = "imeInputType"
    private const val IME_OPTIONS = "imeOptions"
}
