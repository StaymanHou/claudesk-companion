package com.claudesk.companion.probe

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity

/** The app's log tag: `adb logcat -s Companion:*`. */
const val TAG = "Companion"

/**
 * Milestone 1 probe harness (throwaway). Each WP4 probe runs from a button, or from adb:
 *
 *   adb shell am start -n com.claudesk.companion.probe.debug/com.claudesk.companion.probe.MainActivity \
 *     --es probe keystore [--es regen true]
 *     --es probe dictate --es network online --es from 1 --es to 10
 *     --es probe hid-type --es text wp4_chord
 *
 * and logs one `PROBE <name> key=value …` line per step (see [ProbeLog]).
 * FragmentActivity, because BiometricPrompt needs one.
 */
class MainActivity : FragmentActivity() {
    private lateinit var keystore: KeystoreProbe
    private lateinit var speech: SpeechProbe
    private lateinit var hidProbe: HidProbe

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(
            TAG,
            "harness started version=${BuildConfig.VERSION_NAME} " +
                "id=${BuildConfig.APPLICATION_ID} sdk=${Build.VERSION.SDK_INT}",
        )
        ProbeLog.init(this)
        keystore = KeystoreProbe(this)
        speech = SpeechProbe(this)
        hidProbe = HidProbe(applicationContext)
        val probes: List<Pair<String, () -> Unit>> =
            listOf(
                "keystore" to { keystore.keystore(regen = false) },
                "keystore regen" to { keystore.keystore(regen = true) },
                "crypt" to { keystore.crypt() },
                "crypt-reset" to { keystore.cryptReset() },
                "speech-caps" to { speech.caps() },
                "dictate 1-10" to { speech.dictate("online", 1, 10) },
                "stop" to { speech.stop() },
                "hid-register" to { hidProbe.register() },
                "hid-connect" to { hidProbe.connect(null) },
                "hid-type wp4" to { hidProbe.type("wp4") },
            )
        setContent {
            // Dark only, like Claudesk and the product app.
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Companion probe harness", style = MaterialTheme.typography.headlineSmall)
                        Text("Android API ${Build.VERSION.SDK_INT} · ${BuildConfig.VERSION_NAME}")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            probes.forEach { (label, run) -> OutlinedButton(onClick = run) { Text(label) } }
                        }
                        speech.showing.value?.let { prompt ->
                            // Long prompts: scroll if needed; Next stays reachable above the text.
                            Button(
                                onClick = { speech.next() },
                                modifier = Modifier.fillMaxWidth().height(72.dp),
                            ) { Text("Next", style = MaterialTheme.typography.headlineSmall) }
                            speech.live.value?.let { live ->
                                Text("heard: $live", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                            }
                            Text(
                                prompt,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                            )
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(ProbeLog.lines) { line ->
                                Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
        if (savedInstanceState == null) dispatch(intent)
    }

    override fun onDestroy() {
        speech.stop()
        hidProbe.release()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        dispatch(intent)
    }

    /** Runs the probe named by the `probe` extra, if any. */
    private fun dispatch(intent: Intent) {
        val probe = intent.getStringExtra("probe") ?: return
        val regen = intent.getStringExtra("regen") == "true"
        when (probe) {
            "keystore" -> keystore.keystore(regen)
            "crypt" -> keystore.crypt()
            "crypt-reset" -> keystore.cryptReset()
            "speech-caps" -> speech.caps()
            "dictate" ->
                speech.dictate(
                    network = intent.getStringExtra("network") ?: "online",
                    from = intent.getStringExtra("from")?.toIntOrNull() ?: 1,
                    to = intent.getStringExtra("to")?.toIntOrNull() ?: Int.MAX_VALUE,
                )
            "next" -> speech.next()
            "stop" -> speech.stop()
            "bt-enable" -> hidProbe.enableBluetooth()
            "hid-register" -> hidProbe.register()
            "hid-connect" -> hidProbe.connect(intent.getStringExtra("mac"))
            // `_` stands for a space (adb shell quoting); `\n` is not passed this way.
            "hid-type" -> hidProbe.type((intent.getStringExtra("text") ?: "").replace('_', ' '))
            "hid-chord" -> hidProbe.chord(intent.getStringExtra("chord") ?: "")
            else -> ProbeLog.result("dispatch", "result" to "unknown-probe", "probe" to probe)
        }
    }
}
