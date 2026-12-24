package com.claudesk.companion.companion

import com.claudesk.companion.speech.LanguageModelPort

/** A [LanguageModelPort] whose check and download answer when the test says. */
class FakeModels : LanguageModelPort {
    var onCheck: ((LanguageModelPort.Support) -> Unit)? = null
    var checks = 0
    var downloads = 0
    var onDownload: ((LanguageModelPort.Download) -> Unit)? = null

    override fun check(
        tag: String,
        onResult: (LanguageModelPort.Support) -> Unit,
    ) {
        checks++
        onCheck = onResult
    }

    override fun download(
        tag: String,
        onEvent: (LanguageModelPort.Download) -> Unit,
    ) {
        downloads++
        onDownload = onEvent
    }
}

/** For tests that never tap RC: opens nothing. */
object NoSessionOpener : SessionOpener {
    override fun inFront() = false

    override fun open(sessionId: String) = false
}

/** For tests that never tap RC: the task never runs. */
val NoHandoffTimer = HandoffTimer { _, _ -> {} }
