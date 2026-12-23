package com.claudesk.companion.companion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.claudesk.companion.AppInfo
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LinkState
import com.claudesk.companion.settings.CompanionSettings
import com.claudesk.companion.speech.AndroidLanguageModels
import com.claudesk.companion.speech.AndroidRecognizer
import com.claudesk.companion.speech.AudioSource
import com.claudesk.companion.speech.DictationLanguage
import com.claudesk.companion.speech.DictationSession
import com.claudesk.companion.speech.DictationView
import com.claudesk.companion.speech.LanguageModels
import com.claudesk.companion.speech.MicSource
import com.claudesk.companion.speech.ModelState
import com.claudesk.companion.speech.TextSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** The Dictate key's half of Companion mode (M4 WP5), as [CompanionController] sees it. */
interface Dictation {
    val view: StateFlow<DictationView>

    /** The language a tap listens in, and whether its model is on the phone (M5 WP8). */
    val voice: StateFlow<DictationVoice>

    /** A long press on Dictate: the other language, from the next dictation on. Refused while one is active. */
    fun switchLanguage(): Press

    /**
     * A tap on Dictate: start (for the workspace at center stage, pinned), stop while listening, or cancel an
     * armed send (M4 WP9: a tap never sends).
     */
    fun tap(): Press

    /**
     * A swipe up while dictation is active (M4 WP9): stop if listening, and run [send] with the pinned workspace once
     * every segment has been delivered. [Press.Sent] when armed, [Press.Refused] when nothing can be armed (idle, dropped, failed).
     */
    fun stopAndSend(send: (workspaceId: String) -> Unit): Press

    /** The answer to the microphone permission dialog a [tap] opened. */
    fun onMicResult(granted: Boolean)

    /** Companion mode or the app left the front: stop listening; what was said still types. */
    fun leave()

    /** Whether the Claudesk link is up. Going false ends a dictation. */
    fun linkUsable(usable: Boolean)

    /** The companion's Send emptied [workspaceId]'s Prompt. */
    fun notePromptSent(workspaceId: String)

    /** ⏎, or another key, went out: it counts for the spacing only when it landed in a Prompt. */
    fun noteNewline()

    fun noteTyped()
}

/** What the Dictate key says about the language: which one, and its model's [ModelState]. */
data class DictationVoice(
    val language: DictationLanguage = DictationLanguage.English,
    val model: ModelState = ModelState.Ready,
)

/** No dictation (tests, and anything built before the hub). */
object NoDictation : Dictation {
    override val view: StateFlow<DictationView> = MutableStateFlow(DictationView())

    override val voice: StateFlow<DictationVoice> = MutableStateFlow(DictationVoice())

    override fun switchLanguage(): Press = Press.NotSent

    override fun tap(): Press = Press.NotSent

    override fun stopAndSend(send: (workspaceId: String) -> Unit): Press = Press.Refused

    override fun onMicResult(granted: Boolean) = Unit

    override fun leave() = Unit

    override fun linkUsable(usable: Boolean) = Unit

    override fun notePromptSent(workspaceId: String) = Unit

    override fun noteNewline() = Unit

    override fun noteTyped() = Unit
}

/**
 * The Dictate tap's rules (spec AC 1, 3): the first tap asks for the microphone; with it, the workspace at
 * center stage is **pinned** and listening starts (nothing without one: [pin]); a tap while listening stops; a tap while an
 * armed send waits cancels it (M4 WP9); a tap while the last segments still type is otherwise refused. A swipe
 * while active ([stopAndSend]) stops and arms one send for the clean end; leaving cancels an armed send. After a stop, [endTimeoutMs] later the session is told to give up waiting
 * for the recognizer's end. Pure apart from its injected ports; unit-tested.
 */
class DictationController(
    private val session: DictationSession,
    /** The workspace a dictation started now goes to, or null when there is none (the link down, the picker open). */
    private val pin: () -> String?,
    /** The workspace whose Prompt Companion's keys land in now, or null when they land elsewhere. */
    private val promptTarget: () -> String?,
    private val micGranted: () -> Boolean,
    /** Open the permission dialog; false when no screen can show it. */
    private val askMic: () -> Boolean,
    private val notice: (String) -> Unit,
    private val schedule: (Long, () -> Unit) -> Unit,
    private val log: (String) -> Unit = {},
    private val endTimeoutMs: Long = END_TIMEOUT_MS,
    private val models: LanguageModels,
    initialLanguage: DictationLanguage = DictationLanguage.English,
    private val saveLanguage: (DictationLanguage) -> Unit = {},
) : Dictation {
    override val view: StateFlow<DictationView> = session.view

    private var language = initialLanguage
    private val _voice = MutableStateFlow(DictationVoice(language))
    override val voice: StateFlow<DictationVoice> = _voice.asStateFlow()

    // A tap that waits for its language's model: the workspace pinned at that tap. Every path to a start goes through
    // [modelChanged], so it doesn't matter who asked for the check.
    private var startFor: String? = null

    init {
        models.onChange = ::modelChanged
        models.show(language)
    }

    private fun modelChanged(s: ModelState) {
        _voice.value = DictationVoice(language, s)
        if (s == ModelState.Checking || s == ModelState.Unknown) return
        val ws = startFor ?: return
        // A model that has to be downloaded first starts nothing by itself: minutes later it would surprise.
        startFor = null
        if (s == ModelState.Ready) session.start(ws, language)
    }

    override fun switchLanguage(): Press {
        if (session.view.value.active) return Press.Refused
        startFor = null
        language = language.other
        log("dictation: language=${language.tag}")
        saveLanguage(language)
        models.ensure(language)
        return Press.Sent
    }

    override fun tap(): Press {
        val v = session.view.value
        return when {
            v.listening -> {
                stop("tap")
                Press.Sent
            }
            v.sendArmed -> {
                session.cancelSend("tap")
                Press.Sent
            }
            v.active -> Press.Refused
            !micGranted() -> {
                if (!askMic()) notice(MIC_NEEDED)
                Press.NotSent
            }
            else -> begin()
        }
    }

    override fun onMicResult(granted: Boolean) {
        if (granted) {
            log("dictation: mic permission granted")
            if (!session.view.value.active) begin()
        } else {
            log("dictation: mic permission denied")
            notice(MIC_NEEDED)
        }
    }

    override fun stopAndSend(send: (workspaceId: String) -> Unit): Press {
        val listening = session.view.value.listening
        val ws = session.workspaceId ?: return Press.Refused
        if (!session.armSend { send(ws) }) return Press.Refused
        // armSend stopped a listening session (reason=send): its end timeout starts here, as for a tap's stop.
        if (listening) scheduleEndTimeout()
        return Press.Sent
    }

    override fun leave() {
        startFor = null
        // Nothing sends while the operator isn't on Companion mode; what was said still types.
        session.cancelSend("left")
        if (session.view.value.listening) stop("left")
    }

    /** The link went down mid-dictation (spec AC 10): end now, nothing queued or retried, the untyped words shown. */
    override fun linkUsable(usable: Boolean) {
        if (usable) return
        startFor = null
        session.linkLost()
    }

    override fun notePromptSent(workspaceId: String) = session.notePromptSent(workspaceId)

    override fun noteNewline() {
        promptTarget()?.let(session::noteNewline)
    }

    override fun noteTyped() {
        promptTarget()?.let(session::noteTyped)
    }

    private fun begin(): Press {
        val ws = pin()
        if (ws == null) {
            log("dictation: not started (no workspace)")
            return Press.NotSent
        }
        if (session.view.value.error in MODEL_ERRORS) {
            session.clearError() // so it makes the model be looked for once, and the key shows how that goes
            models.forget(language)
        }
        startFor = ws
        models.ensure(language)
        // Listening already, or as soon as the check finds the model.
        return if (session.view.value.active || startFor != null) Press.Sent else Press.Refused
    }

    private fun stop(reason: String) {
        session.stop(reason)
        scheduleEndTimeout()
    }

    private fun scheduleEndTimeout() {
        // Tied to this dictation: a later one started within the timeout keeps its own recognizer.
        val gen = session.generation
        schedule(endTimeoutMs) { session.endTimeout(gen) }
    }

    companion object {
        /** Recognizer errors that mean the model isn't there after all, so the next tap looks again. */
        private val MODEL_ERRORS = setOf("LANGUAGE_UNAVAILABLE", "LANGUAGE_NOT_SUPPORTED")

        const val MIC_NEEDED = "Microphone permission needed for Dictate"

        /** How long a stopped session may take to deliver its last segment before the recognizer is released. */
        const val END_TIMEOUT_MS = 8_000L
    }
}

/**
 * The one dictation for the app's process. [attach] gives it the application context (`MainActivity.onCreate`,
 * via [CompanionHub.attach]); the activity sets [askMic] while it is alive, since only it can show the
 * permission dialog. Everything runs on the main thread: the link's results are posted there.
 */
object DictationHub {
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var appContext: Context? = null

    /** Debug builds only (`--es dictationAudio`): the next dictations read this instead of the microphone. */
    @Volatile
    var audioOverride: (() -> AudioSource)? = null

    /** Opens the microphone permission dialog; set by the activity while it exists. */
    @Volatile
    var askMic: (() -> Unit)? = null

    fun attach(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private fun log(s: String) {
        Log.i(AppInfo.LOG_TAG, s)
    }

    @Volatile
    private var built = false

    /**
     * Build the one dictation (call once: [CompanionHub.controller]). Each call would make a second recognizer,
     * session and link watcher, so a second call is refused.
     */
    @Synchronized
    fun controller(actions: LinkClaudeskActions): DictationController {
        check(!built) { "DictationHub.controller is built once" }
        built = true
        val ctx = checkNotNull(appContext) { "DictationHub.attach first" }
        val recognizer =
            AndroidRecognizer(ctx, audioSource = { audioOverride?.invoke() ?: MicSource(ctx, ::log) }, log = ::log)
        val sink = TextSink { ws, text, onResult -> actions.deliverText(ws, text) { r -> main.post { onResult(r) } } }
        val session = DictationSession(recognizer, sink, log = ::log)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val settings = CompanionSettings(ctx)
        val models = LanguageModels(AndroidLanguageModels(ctx), ::log)
        val controller =
            DictationController(
                session = session,
                pin = { KeyContext.of(LinkHub.view.value).dictateTo.takeIf { LinkHub.state.value is LinkState.Up } },
                promptTarget = { KeyContext.of(LinkHub.view.value).prompt },
                micGranted = {
                    audioOverride != null ||
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                },
                askMic = {
                    askMic?.let {
                        it()
                        true
                    } ?: false
                },
                notice = actions::say,
                schedule = { ms, f -> main.postDelayed(f, ms) },
                log = ::log,
                models = models,
                initialLanguage = DictationLanguage.of(runBlocking { settings.dictationLanguage() }),
                saveLanguage = { l -> scope.launch { settings.setDictationLanguage(l.tag) } },
            )
        // A drop of the Claudesk link mid-dictation ends it at once.
        scope.launch {
            LinkHub.state
                .map { it is LinkState.Up }
                .distinctUntilChanged()
                .collect { controller.linkUsable(it) }
        }
        return controller
    }
}
