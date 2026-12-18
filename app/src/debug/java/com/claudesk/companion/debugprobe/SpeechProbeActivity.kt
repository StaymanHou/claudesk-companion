package com.claudesk.companion.debugprobe

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.claudesk.companion.ui.theme.CompanionTheme

/**
 * M4 WP2 (debug builds only): the speech probe's screen and entry point. It never touches `HidHub` or
 * `HidService`, so a probe run leaves the release app's Mac link alone. Driven by
 * `probes/m4wp2/run-probe.sh`:
 *
 *   am start -n com.claudesk.companion.debug/com.claudesk.companion.debugprobe.SpeechProbeActivity \
 *     --es probe caps
 *   am start … --es probe dictate --es recognizer ondevice|default --ez segmented true|false \
 *    --ez biasing true|false --ez preferOffline true|false --es audio p --ei from 1 --ei to 10 --es label <cfg>
 *     [--es segMode audio|silence] [--ei silenceMs 4000] [--ez trace true] [--es formatting off|quality|latency]
 *
 * `audio` is the file prefix under `files/speech/` (`p01.pcm` …). Results: `files/probe.log` and logcat.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU) // the probe's APIs; only ever started on the Pixel (API 37)
class SpeechProbeActivity : ComponentActivity() {
    private lateinit var probe: SpeechProbe

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProbeLog.init(this)
        probe = SpeechProbe(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            CompanionTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(12.dp)) {
                        Text("Speech probe (debug)", style = MaterialTheme.typography.titleMedium)
                        Text(probe.live.value ?: "", style = MaterialTheme.typography.bodySmall)
                        LazyColumn { items(ProbeLog.lines) { Text(it, style = MaterialTheme.typography.labelSmall) } }
                    }
                }
            }
        }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onDestroy() {
        probe.stop()
        super.onDestroy()
    }

    private fun handle(intent: Intent?) {
        when (intent?.getStringExtra("probe")) {
            "caps" -> probe.caps(intent.getStringExtra("lang") ?: "en-US")
            "download" ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    probe.download(intent.getStringExtra("lang") ?: "en-US")
                }
            "dictate" -> {
                probe.stop()
                val recognizer = intent.getStringExtra("recognizer") ?: "default"
                val segmented = intent.getBooleanExtra("segmented", false)
                val biasing = intent.getBooleanExtra("biasing", false)
                val offline = intent.getBooleanExtra("preferOffline", false)
                val audio = intent.getStringExtra("audio") ?: "p"
                val segMode = intent.getStringExtra("segMode") ?: "audio"
                val formatting = intent.getStringExtra("formatting") ?: "off"
                val label =
                    intent.getStringExtra("label")
                        ?: listOf(recognizer, if (segmented) "seg-$segMode" else "restart", if (biasing) "bias" else "nobias")
                            .plus(if (offline) listOf("offline") else emptyList())
                            .plus(if (formatting != "off") listOf("fmt-$formatting") else emptyList())
                            .joinToString("-")
                probe.dictate(
                    SpeechProbe.Config(
                        recognizer = recognizer,
                        segmented = segmented,
                        segMode = segMode,
                        silenceMs = intent.getIntExtra("silenceMs", SILENCE_MS),
                        trace = intent.getBooleanExtra("trace", false),
                        biasing = biasing,
                        preferOffline = offline,
                        formatting = formatting,
                        audioPrefix = audio,
                        from = intent.getIntExtra("from", 1),
                        to = intent.getIntExtra("to", 1),
                        label = label,
                        lang = intent.getStringExtra("lang") ?: "en-US",
                    ),
                )
            }
            "stop" -> probe.stop()
        }
    }

    private companion object {
        /** A silence-ended session closes after this much quiet: longer than a thinking pause mid-prompt. */
        const val SILENCE_MS = 4_000
    }
}
