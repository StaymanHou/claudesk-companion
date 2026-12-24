package com.claudesk.companion

import android.content.Context
import android.content.Intent
import android.util.Log
import com.claudesk.companion.companion.CompanionHub
import com.claudesk.companion.companion.CompanionTuning
import com.claudesk.companion.debugprobe.FileSource
import com.claudesk.companion.link.HostPort
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkKey
import com.claudesk.companion.link.LinkStore
import com.claudesk.companion.link.PairPayload
import com.claudesk.companion.link.Request
import com.claudesk.companion.settings.CompanionSettings
import com.claudesk.companion.ui.Mode
import com.claudesk.companion.ui.keyboard.EditorFlags
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * M4 WP3 debug-only tuning extras (src/debug; the release build's twin does nothing). Memory only: a process
 * restart restores the defaults.
 *
 *   am start … --es uiMode <Mode>    M5 WP4: save KeyboardMouse | Companion as the last mode, so a clear-task relaunch
 *                                    opens in it (a driver picks a mode without tapping the tab)
 *   am start … --ei sendSwipeDp N    the Dictate/Send key's swipe-to-send threshold in dp (0 or less: the default)
 *   am start … --ei scrollFlingDp N  M5 WP7: the next release on the scroll strip flings at N dp/s (used once; adb's
 *                                    own touches are too slow to flick)
 *   am start … --es dictationAudio N M4 WP5: the next dictations read `files/speech/N` (raw 16 kHz mono s16le, from
 *                                    `probes/m4wp2/make-audio.sh`) in real time instead of the microphone, then
 *                                    silence until the stop tap. `"''"` goes back to the microphone. A missing
 *                                    file is refused and logged. Nothing is played aloud.
 *   am start … --es dictationLang <tag>  M5 WP8: save the Dictate language (`en-US` | `cmn-Hans-CN`), if it isn't the
 *                                    current one (a driver sets it up and puts the operator's back without a tap).
 *
 *   am start … --ei imeInputType N   M4 WP7: "Type here" sessions report inputType N until reset (negative: the
 *   am start … --ei imeOptions N     pinned `EditorFlags` value), so a probe can see what Gboard offers (its mic)
 *                                    under other flags. Logged on the session start line as usual.
 *
 *   am start … --ez rcRecordOpen true|false  M6 WP2: RC logs `companion rc open recorded` instead of opening the
 *                                    Claude app, so a driver keeps the phone on Companion. Until reset.
 *
 * The operator tries values by feel at verify-human; the chosen one goes into `CompanionTuning`'s default.
 *
 * M5 WP4 (the Claudesk link, until WP5's pairing; each is consumed, so a recreated activity doesn't repeat it):
 *   am start … --es linkSeed <uri>   store the pins from a pairing-QR-form URI (the stand-in's payload.uri; its code
 *                                    is ignored) as if pairing had finished, then reconnect. Nothing about the URI is
 *                                    logged but whether it parsed and had a lan= address.
 *   am start … --ez linkExportCert true  make the link key if needed and write its certificate (public only) to
 *                                    files/link/client.pem, for the stand-in's pins dir (adb exec-out run-as … cat).
 *   am start … --ez linkForget true  unpair (WP5: LinkHub.unpair, the panel's path: `unpair {}` if the link is up,
 *                                    then the pins and the link key are deleted; the link reads "not paired").
 *   am start … --ez linkOff true     stop the link (pins kept) and hold it off, also across the activity coming
 *                                    back; linkSeed, linkReconnect (or linkForget) let it connect again.
 *   am start … --ez linkReconnect true  drop the connection and connect again with the stored pins (clears linkOff's
 *                                    hold; e.g. to try Wi-Fi after a hello taught the phone its address).
 *   am start … --es linkStaleLan <host:port>  M5 WP9: put this in place of the last code's Wi-Fi address, then
 *                                    reconnect, as if the Mac had moved (its name and the pin stay). Never logged.
 *   am start … --es linkRequest <kind>  send one request and log its result; **only to the WP3 stand-in** (refused
 *                                    unless hello.claudesk_version ends in "-stand-in", so it can never act on a real
 *                                    Claudesk). Kinds: activate | keys-over-limit (65 keys: refused locally, nothing
 *                                    sent) | picker-bad (a raw `picker` with `action: []`: Claudesk answers
 *                                    bad_request) | focus-ws1 (focus_workspace ws-1) | focus-ws1x3 (three of
 *                                    those back to back).
 *
 * M5 WP5 (pairing):
 *   am start … --es pairPayload <uri>  pair with the Claudesk in a pairing-QR URI (the stand-in's payload.uri), the
 *                                    scan bypassed: the real PairingFlow runs (logs `pair: state=…`, the URI's length
 *                                    only). Not limited to the stand-in: pairing is what the operator does anyway.
 *   am start … --ez pairCancel true  cancel a pairing in progress (the panel's Cancel).
 *
 * M5 WP6 (the drivers give back the operator's real pairing):
 *   am start … --ez linkPinsSave true     copy the stored pins (address(es) + Claudesk's certificate pin, or "not
 *                                    paired") to files/link/pins-backup, before a driver seeds stand-in pins. Logs
 *                                    `link: debug pins saved paired=yes|no` only.
 *   am start … --ez linkPinsRestore true  put that backup back (or clear the pins if it said not paired), delete it,
 *                                    and reconnect: the link comes back to the real Claudesk with no QR (the phone's
 *                                    key and Claudesk's pin of it never changed). Logs `link: debug pins restored
 *                                    paired=yes|no`, or `… restore skipped reason=no_backup`.
 */
object CompanionDebugExtras {
    fun handle(
        context: Context,
        intent: Intent?,
    ) {
        if (intent == null) return
        ProbeClip.handle(context, intent)
        DebugOverrides.handle(context, intent)
        handleLink(context, intent)
        intent.getStringExtra(UI_MODE)?.let { name ->
            intent.removeExtra(UI_MODE)
            // Saved as the last mode, so a clear-task relaunch opens in it: a driver picks a mode without a tap (WP4 P5.3).
            if (Mode.fromName(name).name == name) {
                runBlocking { CompanionSettings(context).setLastMode(name) }
                Log.i(AppInfo.LOG_TAG, "debug uiMode=$name")
            } else {
                Log.i(AppInfo.LOG_TAG, "debug uiMode refused (unknown)")
            }
        }
        if (intent.hasExtra(DICTATION_AUDIO)) {
            val name = intent.getStringExtra(DICTATION_AUDIO)?.takeIf { it.isNotBlank() }
            val file = name?.let { File(File(context.filesDir, "speech"), it) }
            when {
                file == null -> {
                    DebugHooks.audioOverride = null
                    Log.i(AppInfo.LOG_TAG, "dictation: audio=mic")
                }
                !file.isFile -> Log.i(AppInfo.LOG_TAG, "dictation: audio file refused (missing)")
                else -> {
                    DebugHooks.audioOverride = { FileSource(file) { Log.i(AppInfo.LOG_TAG, it) } }
                    Log.i(AppInfo.LOG_TAG, "dictation: audio=file")
                }
            }
        }
        intent.getStringExtra(DICTATION_LANG)?.let { tag ->
            intent.removeExtra(DICTATION_LANG)
            val d = CompanionHub.controller.dictation
            if (d.voice.value.language.tag != tag) d.switchLanguage()
            Log.i(AppInfo.LOG_TAG, "dictation: debug lang=${d.voice.value.language.tag}")
        }
        if (intent.hasExtra(SEND_SWIPE_DP)) {
            val dp = intent.getIntExtra(SEND_SWIPE_DP, 0)
            DebugHooks.sendSwipeDp = dp.takeIf { it > 0 }
            Log.i(AppInfo.LOG_TAG, "companion sendSwipeDp=${CompanionTuning.sendSwipeDp}")
        }
        if (intent.hasExtra(SCROLL_FLING_DP)) {
            DebugHooks.flingDpPerSec = intent.getIntExtra(SCROLL_FLING_DP, 0).coerceAtLeast(0)
            Log.i(AppInfo.LOG_TAG, "companion scrollFlingDp=${DebugHooks.flingDpPerSec}")
        }
        if (intent.hasExtra(RC_RECORD_OPEN)) {
            DebugHooks.recordSessionOpen = intent.getBooleanExtra(RC_RECORD_OPEN, false)
            Log.i(AppInfo.LOG_TAG, "companion rc recordOpen=${DebugHooks.recordSessionOpen}")
        }
        if (intent.hasExtra(IME_INPUT_TYPE)) {
            val v = intent.getIntExtra(IME_INPUT_TYPE, -1)
            DebugHooks.imeInputType = v.takeIf { it >= 0 }
            Log.i(AppInfo.LOG_TAG, "companion imeInputType=${EditorFlags.inputType().toString(16)}")
        }
        if (intent.hasExtra(IME_OPTIONS)) {
            val v = intent.getIntExtra(IME_OPTIONS, -1)
            DebugHooks.imeOptions = v.takeIf { it >= 0 }
            Log.i(AppInfo.LOG_TAG, "companion imeOptions=${EditorFlags.imeOptions().toString(16)}")
        }
    }

    private fun handleLink(
        context: Context,
        intent: Intent,
    ) {
        val app = context.applicationContext
        val seed = intent.getStringExtra(LINK_SEED)?.also { intent.removeExtra(LINK_SEED) }
        val export = intent.getBooleanExtra(LINK_EXPORT_CERT, false).also { intent.removeExtra(LINK_EXPORT_CERT) }
        val forget = intent.getBooleanExtra(LINK_FORGET, false).also { intent.removeExtra(LINK_FORGET) }
        val off = intent.getBooleanExtra(LINK_OFF, false).also { intent.removeExtra(LINK_OFF) }
        val reconnect = intent.getBooleanExtra(LINK_RECONNECT, false).also { intent.removeExtra(LINK_RECONNECT) }
        val staleLan = HostPort.parse(intent.getStringExtra(LINK_STALE_LAN)).also { intent.removeExtra(LINK_STALE_LAN) }
        val req = intent.getStringExtra(LINK_REQUEST)?.also { intent.removeExtra(LINK_REQUEST) }
        val save = intent.getBooleanExtra(LINK_PINS_SAVE, false).also { intent.removeExtra(LINK_PINS_SAVE) }
        val restore = intent.getBooleanExtra(LINK_PINS_RESTORE, false).also { intent.removeExtra(LINK_PINS_RESTORE) }
        intent.getStringExtra(PAIR_PAYLOAD)?.also { intent.removeExtra(PAIR_PAYLOAD) }?.let {
            noteDebugPins(app, PairPayload.parse(it, requireCode = true))
            LinkHub.pairUri(app, it)
        }
        if (intent.getBooleanExtra(PAIR_CANCEL, false).also { intent.removeExtra(PAIR_CANCEL) }) LinkHub.cancelPairing()
        if (seed == null && !export && !forget && !off && !reconnect && req == null && !save && !restore && staleLan == null) return
        // Keystore and DataStore calls stay off the main thread. A throw (a locked key, a failed write) is logged by
        // class, so a driver sees a refusal instead of a crashed debug app (WP5 Phase 1, review MINOR).
        Thread({
            runCatching {
                if (save) savePins(app)
                if (staleLan != null) {
                    runBlocking { LinkStore(app).setLan(staleLan) }
                    Log.i(AppInfo.LOG_TAG, "link: debug stale lan")
                }
                linkDebug(app, seed, export, forget, off, reconnect || staleLan != null, req)
                if (restore) restorePins(app)
            }.onFailure {
                Log.i(AppInfo.LOG_TAG, "link: debug error err=${it.javaClass.simpleName}")
            }
        }, "link-debug").start()
    }

    private fun backupFile(app: Context) = File(File(app.filesDir, "link").apply { mkdirs() }, "pins-backup")

    private fun debugPinsFile(app: Context) = File(File(app.filesDir, "link").apply { mkdirs() }, "debug-pins")

    /** The fingerprints a debug extra stored or paired with, so a real pairing can be told from a stand-in's. */
    private fun debugPins(app: Context): Set<String>? = debugPinsFile(app).takeIf { it.isFile }?.readLines()?.toSet()

    private fun noteDebugPins(
        app: Context,
        parsed: PairPayload.Parsed,
    ) {
        if (parsed is PairPayload.Parsed.Ok) debugPinsFile(app).appendText(parsed.payload.fingerprint + "\n")
    }

    private fun savePins(app: Context) {
        val pins = runBlocking { LinkStore(app).pins() }
        if (!PinsBackup.saveTo(backupFile(app), pins, debugPins(app))) {
            Log.i(AppInfo.LOG_TAG, "link: debug pins save skipped reason=backup_exists")
            return
        }
        Log.i(AppInfo.LOG_TAG, "link: debug pins saved paired=${if (pins != null) "yes" else "no"}")
    }

    private fun restorePins(app: Context) {
        val f = backupFile(app)
        if (!f.exists()) {
            Log.i(AppInfo.LOG_TAG, "link: debug pins restore skipped reason=no_backup")
            return
        }
        val text = f.readText()
        val payload = PinsBackup.parse(text)
        runBlocking {
            val store = LinkStore(app)
            if (payload != null) store.setPins(payload) else store.clear()
            PinsBackup.macName(text)?.let { store.setMacName(it) } // after setPins, which forgets it
        }
        f.delete()
        Log.i(AppInfo.LOG_TAG, "link: debug pins restored paired=${if (payload != null) "yes" else "no"}")
        LinkHub.restart(app)
    }

    private fun linkDebug(
        app: Context,
        seed: String?,
        export: Boolean,
        forget: Boolean,
        off: Boolean,
        reconnect: Boolean,
        req: String?,
    ) {
        run {
            if (off) LinkHub.stop("debug_off", hold = true)
            if (forget) LinkHub.unpair(app)
            if (export) {
                val info = LinkKey.ensure()
                val dir = File(app.filesDir, "link").apply { mkdirs() }
                File(dir, "client.pem").writeText(LinkKey.certificatePem())
                Log.i(
                    AppInfo.LOG_TAG,
                    "link: key level=${info.level.wire} gen_ms=${info.generatedMs ?: "existing"} " +
                        "unlocked_required=${info.unlockedDeviceRequired}",
                )
                Log.i(AppInfo.LOG_TAG, "link: cert exported")
            }
            if (seed != null) {
                when (val p = PairPayload.parse(seed, requireCode = false)) {
                    is PairPayload.Parsed.Ok -> {
                        noteDebugPins(app, p)
                        runBlocking { LinkStore(app).setPins(p.payload) }
                        Log.i(AppInfo.LOG_TAG, "link: seeded lan=${if (p.payload.lan != null) "yes" else "no"}")
                        LinkHub.restart(app)
                    }
                    is PairPayload.Parsed.Invalid -> Log.i(AppInfo.LOG_TAG, "link: seed refused reason=${p.reason.name}")
                }
            }
            if (reconnect) {
                Log.i(AppInfo.LOG_TAG, "link: debug reconnect")
                LinkHub.restart(app)
            }
            if (req != null) debugRequest(req)
        }
    }

    private const val UI_MODE = "uiMode"
    private const val LINK_STALE_LAN = "linkStaleLan"
    private const val LINK_SEED = "linkSeed"
    private const val LINK_EXPORT_CERT = "linkExportCert"
    private const val LINK_FORGET = "linkForget"
    private const val LINK_OFF = "linkOff"
    private const val LINK_RECONNECT = "linkReconnect"
    private const val LINK_REQUEST = "linkRequest"
    private const val LINK_PINS_SAVE = "linkPinsSave"
    private const val LINK_PINS_RESTORE = "linkPinsRestore"
    private const val PAIR_PAYLOAD = "pairPayload"
    private const val PAIR_CANCEL = "pairCancel"

    /** One request to the stand-in only (see the header): a real Claudesk would act on it. */
    private fun debugRequest(kind: String) {
        val version = LinkHub.claudeskVersion
        if (version == null || !version.endsWith("-stand-in")) {
            Log.i(AppInfo.LOG_TAG, "link: request refused (not the stand-in)")
            return
        }
        val done: (LinkHub.RequestResult) -> Unit = { Log.i(AppInfo.LOG_TAG, "link: debug request kind=$kind outcome=${outcome(it)}") }
        when (kind) {
            "activate" -> LinkHub.request(Request.Activate, onResult = done)
            "keys-over-limit" -> LinkHub.request(Request.Keys("ws-1", List(65) { "up" }), onResult = done)
            "focus-ws1" -> LinkHub.request(Request.FocusWorkspace("ws-1"), onResult = done)
            // WP6 Phase 1: three back to back, for the head-of-line clock against the stand-in's `--fault slow=4`.
            "focus-ws1x3" -> repeat(3) { LinkHub.request(Request.FocusWorkspace("ws-1"), onResult = done) }
            "picker-bad" -> LinkHub.sendRawForDebug("""{"type":"picker","req_id":"dbg-1","action":[]}""")
            else -> Log.i(AppInfo.LOG_TAG, "link: debug request refused (unknown kind)")
        }
    }

    private fun outcome(r: LinkHub.RequestResult): String =
        when (r) {
            LinkHub.RequestResult.Ok -> "ok"
            is LinkHub.RequestResult.Error -> "error code=${r.error.code.wire}"
            is LinkHub.RequestResult.RefusedLocally -> "refused_locally reason=${r.reason}"
            LinkHub.RequestResult.TimedOut -> "timed_out"
            LinkHub.RequestResult.Dropped -> "dropped"
            LinkHub.RequestResult.LinkOff -> "link_off"
        }

    private const val DICTATION_AUDIO = "dictationAudio"
    private const val DICTATION_LANG = "dictationLang"
    private const val SEND_SWIPE_DP = "sendSwipeDp"
    private const val SCROLL_FLING_DP = "scrollFlingDp"
    private const val RC_RECORD_OPEN = "rcRecordOpen"
    private const val IME_INPUT_TYPE = "imeInputType"
    private const val IME_OPTIONS = "imeOptions"
}
