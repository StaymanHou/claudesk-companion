package com.claudesk.companion.probe

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateListOf

/**
 * One machine-readable result line per probe step, under the `Companion` tag:
 * `PROBE <name> key=value key=value …`. The agent reads these from logcat; the
 * screen shows the same lines. Values never contain secrets (the dummy secret
 * itself is never logged, only whether the round trip matched).
 *
 * Every line is also appended to `files/probe.log` (app-private), because Android 9's
 * 1 MB log buffer rolled over during WP4's 7-minute dictation run and lost results:
 * `adb shell run-as com.claudesk.companion.probe.debug cat files/probe.log`.
 */
object ProbeLog {
    private var file: java.io.File? = null

    fun init(context: Context) {
        file = java.io.File(context.filesDir, FILE_NAME)
    }

    /** The last lines, newest first, for the on-screen list. */
    val lines = mutableStateListOf<String>()

    fun result(
        name: String,
        vararg fields: Pair<String, Any?>,
    ) {
        val body = fields.joinToString(" ") { (k, v) -> "$k=${clean(v)}" }
        val line = "PROBE $name $body".trimEnd()
        Log.i(TAG, line)
        try {
            file?.appendText("${System.currentTimeMillis()} $line\n")
        } catch (e: java.io.IOException) {
            Log.w(TAG, "probe.log append failed: ${e.message}")
        }
        lines.add(0, line)
        if (lines.size > MAX_LINES) lines.removeAt(lines.lastIndex)
    }

    /** Spaces would break `key=value` parsing, so they become underscores. */
    private fun clean(v: Any?): String = (v?.toString() ?: "null").replace(Regex("\\s+"), "_")

    private const val MAX_LINES = 40
    private const val FILE_NAME = "probe.log"
}
