package com.claudesk.companion.speech

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether a language's recognition model is on the phone. */
sealed interface ModelState {
    /** Not looked yet. */
    data object Unknown : ModelState

    data object Checking : ModelState

    data object Ready : ModelState

    /** [percent] is null until Android reports progress. */
    data class Downloading(
        val percent: Int?,
    ) : ModelState

    /** Android took the request and will download it when it sees fit; a tap looks again. */
    data object Scheduled : ModelState

    /** The check or the download failed; [name] is the recognizer's error name. A tap tries again. */
    data class Failed(
        val name: String,
    ) : ModelState

    /** The recognizer doesn't have this language. */
    data object Unsupported : ModelState
}

/** What [LanguageModels] needs of the platform: [AndroidLanguageModels] in production, a fake in tests. Main thread. */
interface LanguageModelPort {
    /** Reports one [Support], once. */
    fun check(
        tag: String,
        onResult: (Support) -> Unit,
    )

    /** Reports progress any number of times, then one end. */
    fun download(
        tag: String,
        onEvent: (Download) -> Unit,
    )

    sealed interface Support {
        data object Installed : Support

        data object Downloadable : Support

        data object Unsupported : Support

        data class Failed(
            val name: String,
        ) : Support
    }

    sealed interface Download {
        data class Progress(
            val percent: Int,
        ) : Download

        data object Done : Download

        data object Scheduled : Download

        data class Failed(
            val name: String,
        ) : Download
    }
}

/**
 * The model behind a [DictationLanguage] (M5 WP8, WBS 8.2; pure, `LanguageModelsTest`): [ensure] looks whether it is on
 * the phone and, if not, downloads it (once, about 4 minutes; operator-visible on the key). English is taken as there:
 * M4 has always started it without looking, and a missing model shows as the recognizer's own error. One thread.
 */
class LanguageModels(
    private val port: LanguageModelPort,
    private val log: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow<ModelState>(ModelState.Ready)

    /** The state for the language last passed to [show] or [ensure]. */
    val state: StateFlow<ModelState> = _state.asStateFlow()

    /** Hears [state] at every change and every [show], on the caller's thread: the one owner of a start that waits for it. */
    var onChange: (ModelState) -> Unit = {}

    private var language = DictationLanguage.English
    private val states = mutableMapOf<DictationLanguage, ModelState>()

    private fun of(l: DictationLanguage): ModelState = states[l] ?: if (l.onDeviceOnly) ModelState.Unknown else ModelState.Ready

    private fun set(
        l: DictationLanguage,
        s: ModelState,
    ) {
        states[l] = s
        if (l == language) publish(s)
    }

    fun show(l: DictationLanguage) {
        language = l
        publish(of(l))
    }

    private fun publish(s: ModelState) {
        _state.value = s
        onChange(s)
    }

    /** The recognizer said this language isn't there after all: look again at the next [ensure]. */
    fun forget(l: DictationLanguage) {
        if (l.onDeviceOnly) set(l, ModelState.Unknown)
    }

    /**
     * Make sure [l] can be recognized: look for its model unless it is known, and download it if it is missing.
     * [onChange] hears where that stands. A check or download already running isn't started twice.
     */
    fun ensure(l: DictationLanguage) {
        language = l
        when (val s = of(l)) {
            ModelState.Ready, ModelState.Checking, is ModelState.Downloading, ModelState.Unsupported -> publish(s)
            // Not published: an old failure must not end the start that asks for this new look.
            ModelState.Unknown, ModelState.Scheduled, is ModelState.Failed -> check(l)
        }
    }

    private fun check(l: DictationLanguage) {
        set(l, ModelState.Checking)
        port.check(l.tag) { s ->
            log("dictation: model lang=${l.tag} ${word(s)}")
            when (s) {
                LanguageModelPort.Support.Installed -> set(l, ModelState.Ready)
                LanguageModelPort.Support.Downloadable -> download(l)
                LanguageModelPort.Support.Unsupported -> set(l, ModelState.Unsupported)
                is LanguageModelPort.Support.Failed -> set(l, ModelState.Failed(s.name))
            }
        }
    }

    private fun download(l: DictationLanguage) {
        set(l, ModelState.Downloading(null))
        log("dictation: model lang=${l.tag} download started")
        port.download(l.tag) { e ->
            if (of(l) !is ModelState.Downloading) return@download // already ended
            when (e) {
                is LanguageModelPort.Download.Progress -> set(l, ModelState.Downloading(e.percent.coerceIn(0, 100)))
                LanguageModelPort.Download.Done -> set(l, ModelState.Ready)
                LanguageModelPort.Download.Scheduled -> set(l, ModelState.Scheduled)
                is LanguageModelPort.Download.Failed -> set(l, ModelState.Failed(e.name))
            }
            if (e !is LanguageModelPort.Download.Progress) log("dictation: model lang=${l.tag} download ${word(e)}")
        }
    }

    private fun word(s: LanguageModelPort.Support): String =
        when (s) {
            LanguageModelPort.Support.Installed -> "installed"
            LanguageModelPort.Support.Downloadable -> "not installed"
            LanguageModelPort.Support.Unsupported -> "unsupported"
            is LanguageModelPort.Support.Failed -> "check failed err=${s.name}"
        }

    private fun word(e: LanguageModelPort.Download): String =
        when (e) {
            LanguageModelPort.Download.Done -> "done"
            LanguageModelPort.Download.Scheduled -> "scheduled"
            is LanguageModelPort.Download.Failed -> "failed err=${e.name}"
            is LanguageModelPort.Download.Progress -> "${e.percent}%"
        }
}
