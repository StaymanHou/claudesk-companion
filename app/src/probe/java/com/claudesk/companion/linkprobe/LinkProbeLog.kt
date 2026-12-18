package com.claudesk.companion.linkprobe

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import java.io.File
import java.io.IOException

/**
 * M5 WP1 (probe build only): one machine-readable line per probe step, `PROBE <name> key=value …`, under
 * the app's `Companion` tag and appended to `files/probe.log`
 * (`adb shell run-as com.claudesk.companion.probe cat files/probe.log`), which outlives logcat's ring buffer.
 *
 * M5 rule: **no addresses, ports, fingerprints or certificate bytes in a line**: the leg name, counts,
 * timings and exception class names only (an exception's message can carry the address, so it is never logged).
 */
object LinkProbeLog {
    private const val TAG = "Companion"
    private const val FILE_NAME = "probe.log"
    private const val MAX_LINES = 40

    @Volatile private var file: File? = null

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
            Log.w(TAG, "probe.log append failed: ${e.javaClass.simpleName}")
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            lines.add(0, line)
            if (lines.size > MAX_LINES) lines.removeAt(lines.lastIndex)
        }
    }

    private fun clean(v: Any?): String = (v?.toString() ?: "null").replace(Regex("\\s+"), "_")
}
