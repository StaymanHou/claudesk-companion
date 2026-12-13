package com.claudesk.companion.debugprobe

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import java.io.File
import java.io.IOException

/**
 * M4 WP2 (debug builds only): one machine-readable line per probe step, `PROBE <name> key=value …`,
 * under the app's `Companion` tag and appended to `files/probe.log`
 * (`adb shell run-as com.claudesk.companion.debug cat files/probe.log`), which survives logcat's ring
 * buffer wrapping during a long run. Ported from the M1 harness (tag `m1-probe-harness`).
 *
 * The only text it carries is the recognizers' transcript of our own TTS fixture
 * (`probes/wp4/assets/dictation-prompts.txt`), never anything the operator said or typed.
 */
object ProbeLog {
    private const val TAG = "Companion"
    private const val FILE_NAME = "probe.log"
    private const val MAX_LINES = 40

    private var file: File? = null

    /** The newest lines first, for the probe's screen. */
    val lines = mutableStateListOf<String>()

    fun init(context: Context) {
        file = File(context.filesDir, FILE_NAME)
    }

    fun result(
        name: String,
        vararg fields: Pair<String, Any?>,
    ) {
        val body = fields.joinToString(" ") { (k, v) -> "$k=${clean(v)}" }
        val line = "PROBE $name $body".trimEnd()
        Log.i(TAG, line)
        try {
            file?.appendText("${System.currentTimeMillis()} $line\n")
        } catch (e: IOException) {
            Log.w(TAG, "probe.log append failed: ${e.message}")
        }
        lines.add(0, line)
        if (lines.size > MAX_LINES) lines.removeAt(lines.lastIndex)
    }

    /** Spaces would break `key=value` parsing, so they become underscores (the scorer turns them back). */
    private fun clean(v: Any?): String = (v?.toString() ?: "null").replace(Regex("\\s+"), "_")
}
