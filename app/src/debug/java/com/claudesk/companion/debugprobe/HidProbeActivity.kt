package com.claudesk.companion.debugprobe

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Base64
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.claudesk.companion.DebugHooks
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidItem
import com.claudesk.companion.hid.HidService
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.hid.KeyMapper
import com.claudesk.companion.hid.TypeResult
import com.claudesk.companion.hid.Usage
import com.claudesk.companion.ui.theme.CompanionTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * M4 WP1 (debug builds only): sends the focus probe's chords, marker and burst over the app's one HID queue,
 * from `am start` extras, so `probes/m4wp1/drive-focus.sh` never taps the phone or Gboard. It is an app
 * activity like MainActivity: while it is in front it counts as the app's UI, so once started the link connects and stays.
 *
 *   am start -n com.claudesk.companion.debug/com.claudesk.companion.debugprobe.HidProbeActivity \
 *     [--ez hidDryRun true|false]               true: the app's dry run (nothing reaches the Mac; each send logs a
 *                                               summary). false: live, and the only thing that starts the debug HID service
 *     [--es probeChords D,w150,O]               chords from [ProbeChordSpec]'s allow-list (never ⌘↵, ⇧⌘↵ or Return)
 *     [--es probeMarker wp1-A-1 [--ez probeReturn true]]  a short ASCII marker, then optionally one Return
 *     [--es probeTextB64 <base64 UTF-8> [--ei probePaceMs N]]  the burst, with an N ms wait after every key
 *
 * In one intent they run in that order. Every result is one `PROBE hid…` line (ProbeLog): chord names and
 * counts only, never the marker or the text (M4 hygiene). Outside the dry run nothing is sent until the link
 * is ready (up to [READY_TIMEOUT_MS]), and nothing is queued for later (prior visible-block-over-silent-buffer).
 */
class HidProbeActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProbeLog.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            CompanionTheme {
                Surface(Modifier.fillMaxSize()) {
                    val dry by HidHub.dryRun.collectAsState()
                    val state by HidHub.state.collectAsState()
                    Column(Modifier.safeDrawingPadding().padding(12.dp)) {
                        Text("HID probe (debug)", style = MaterialTheme.typography.titleMedium)
                        if (dry) Text(HidHub.DRY_RUN_BANNER, color = MaterialTheme.colorScheme.error)
                        Text("Link: $state", style = MaterialTheme.typography.bodySmall)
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

    override fun onStart() {
        super.onStart()
        HidHub.uiStarted()
    }

    /**
     * Start the debug HID service, only on an explicit `--ez hidDryRun false`: never on a bare (re)launch. The
     * system recreates this activity without its extras (e.g. after a package update), and the service must
     * not come up then, next to the release app's (run one app's HID service at a time).
     */
    private fun startLink() {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            ProbeLog.result("hidprobe", "error" to "no-bluetooth-connect")
        } else if (!HidHub.userStopped.value) {
            HidService.start(this)
        }
    }

    override fun onStop() {
        HidHub.uiStopped()
        super.onStop()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun handle(intent: Intent?) {
        if (intent == null) return
        if (intent.hasExtra(EXTRA_DRY_RUN)) {
            DebugHooks.dryRun = intent.getBooleanExtra(EXTRA_DRY_RUN, false)
            ProbeLog.result("hiddry", "on" to DebugHooks.dryRun)
            if (!DebugHooks.dryRun) startLink()
        }
        val chords = intent.getStringExtra(EXTRA_CHORDS)
        val marker = intent.getStringExtra(EXTRA_MARKER)
        val markerReturn = intent.getBooleanExtra(EXTRA_RETURN, false)
        val textB64 = intent.getStringExtra(EXTRA_TEXT_B64)
        val paceMs = intent.getIntExtra(EXTRA_PACE_MS, 0)
        if (chords == null && marker == null && textB64 == null) return

        // Validate everything before sending anything: a bad part refuses the whole intent.
        val parsedChords = chords?.let { ProbeChordSpec.parse(it) }
        if (parsedChords is ProbeChordSpec.Parsed.Refused) return ProbeLog.result("hidchords", "refused" to parsedChords.reason)
        if (marker != null && !ProbeChordSpec.markerOk(marker)) return ProbeLog.result("hidmarker", "refused" to "not-plain-ascii")
        if (paceMs !in 0..MAX_PACE_MS) return ProbeLog.result("hidtext", "refused" to "pace-out-of-range")
        val text = textB64?.let { decode(it) ?: return ProbeLog.result("hidtext", "refused" to "bad-base64") }
        val typed = text?.let { KeyMapper.type(it) }
        if (typed is TypeResult.Untypable) return ProbeLog.result("hidtext", "refused" to "untypable", "chars" to typed.chars.size)

        scope.launch {
            if (!DebugHooks.dryRun) {
                val ready = withTimeoutOrNull(READY_TIMEOUT_MS) { HidHub.state.first { it == HidState.Connected } }
                if (ready == null) return@launch ProbeLog.result("hidprobe", "refused" to "link-not-ready", "state" to HidHub.state.value)
            }
            (parsedChords as? ProbeChordSpec.Parsed.Ok)?.let {
                HidHub.send(it.items)
                ProbeLog.result("hidchords", "names" to it.names.joinToString(","), "items" to it.items.size)
            }
            if (marker != null) {
                val keys = KeyMapper.type(marker).keys + if (markerReturn) listOf(HidItem.Key(Usage.ENTER)) else emptyList()
                HidHub.send(keys)
                ProbeLog.result("hidmarker", "chars" to marker.length, "return" to markerReturn)
            }
            if (typed != null) {
                val items = paced(typed.keys, paceMs)
                HidHub.send(items)
                ProbeLog.result("hidtext", "keys" to typed.keys.size, "pace" to paceMs, "items" to items.size)
            }
        }
    }

    private fun decode(b64: String): String? =
        try {
            String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            null
        }

    companion object {
        const val EXTRA_DRY_RUN = "hidDryRun"
        const val EXTRA_CHORDS = "probeChords"
        const val EXTRA_MARKER = "probeMarker"
        const val EXTRA_RETURN = "probeReturn"
        const val EXTRA_TEXT_B64 = "probeTextB64"
        const val EXTRA_PACE_MS = "probePaceMs"
        const val READY_TIMEOUT_MS = 8_000L
        const val MAX_PACE_MS = 100

        /** [keys] with a [paceMs] wait after each one (none when 0): the M4 WP1 burst probe's pace. */
        fun paced(
            keys: List<HidItem.Key>,
            paceMs: Int,
        ): List<HidItem> = if (paceMs <= 0) keys else keys.flatMap { listOf(it, HidItem.Wait(paceMs.toLong())) }
    }
}
