package com.claudesk.companion.linkprobe

import android.content.Intent
import android.os.Bundle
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.claudesk.companion.ui.theme.CompanionTheme

/**
 * M5 WP1 (probe build only): the link probe's screen and entry point, driven by `probes/m5wp1/drive-link.sh`:
 *
 *   am start -f 0x24000000 -n com.claudesk.companion.probe/com.claudesk.companion.linkprobe.LinkProbeActivity \
 *     --es probe key|export|connect --es run <id> --es ks strongbox|tee \
 *     [--es host <addr> --ei port <p> --es pin <sha256 hex> --es leg wifi|tailnet --ei n 5 --ei timeoutMs 5000]
 *   am start … --es probe scanner-module|scan --es run <id>      (Google's code scanner, [ScannerProbe])
 *
 * Each intent logs `PROBE intent run=<id> probe=<cmd>` at once, so the driver can tell a landed intent from a
 * swallowed one. It never starts `HidService` and never touches the debug or release app's data.
 */
class LinkProbeActivity : ComponentActivity() {
    private lateinit var probe: LinkProbe
    private lateinit var scanner: ScannerProbe

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LinkProbeLog.init(this)
        probe = LinkProbe(applicationContext)
        scanner = ScannerProbe(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            CompanionTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(12.dp)) {
                        Text("Link probe (M5 WP1)", style = MaterialTheme.typography.titleMedium)
                        LazyColumn { items(LinkProbeLog.lines) { Text(it, style = MaterialTheme.typography.labelSmall) } }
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

    private fun handle(intent: Intent) {
        val cmd = intent.getStringExtra("probe") ?: return
        val run = intent.getStringExtra("run") ?: "none"
        LinkProbeLog.result("intent", "run" to run, "probe" to cmd)
        when (cmd) {
            "scanner-module" -> return scanner.module(run)
            "scan" -> return scanner.scan(run)
        }
        val store = ProbeKeys.parse(intent.getStringExtra("ks"))
        if (store == null) {
            LinkProbeLog.result("intent", "run" to run, "ok" to false, "err" to "ks")
            return
        }
        when (cmd) {
            "key" -> probe.submit { probe.key(run, store) }
            "export" -> probe.submit { probe.export(run, store) }
            "connect" -> {
                val host = intent.getStringExtra("host")
                val pin = intent.getStringExtra("pin")
                val port = intent.getIntExtra("port", -1)
                if (host.isNullOrBlank() || pin.isNullOrBlank() || port !in 1..65535) {
                    LinkProbeLog.result("intent", "run" to run, "ok" to false, "err" to "args")
                    return
                }
                val leg = intent.getStringExtra("leg") ?: "unknown"
                val n = intent.getIntExtra("n", 1).coerceIn(1, 50)
                val timeoutMs = intent.getIntExtra("timeoutMs", 5000).coerceIn(500, 60_000)
                probe.submit { probe.connect(run, store, host, port, pin, leg, n, timeoutMs) }
            }
            else -> LinkProbeLog.result("intent", "run" to run, "ok" to false, "err" to "unknown")
        }
    }
}
