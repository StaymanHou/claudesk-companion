package com.claudesk.companion.companion

import com.claudesk.companion.speech.LanguageModelPort

/** A [LanguageModelPort] whose check and download answer when the test says. */
class FakeModels : LanguageModelPort {
    var onCheck: ((LanguageModelPort.Support) -> Unit)? = null
    var onDownload: ((LanguageModelPort.Download) -> Unit)? = null

    override fun check(
        tag: String,
        onResult: (LanguageModelPort.Support) -> Unit,
    ) {
        onCheck = onResult
    }

    override fun download(
        tag: String,
        onEvent: (LanguageModelPort.Download) -> Unit,
    ) {
        onDownload = onEvent
    }
}
