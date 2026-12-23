package com.claudesk.companion.speech

import com.claudesk.companion.speech.DictationLanguage.Chinese
import com.claudesk.companion.speech.DictationLanguage.English
import com.claudesk.companion.speech.LanguageModelPort.Download
import com.claudesk.companion.speech.LanguageModelPort.Support
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The language model's states (M5 WP8): looked for once, downloaded when missing, retried on a tap. */
class LanguageModelsTest {
    private val port =
        object : LanguageModelPort {
            val checks = mutableListOf<Pair<String, (Support) -> Unit>>()
            val downloads = mutableListOf<Pair<String, (Download) -> Unit>>()

            override fun check(
                tag: String,
                onResult: (Support) -> Unit,
            ) {
                checks += tag to onResult
            }

            override fun download(
                tag: String,
                onEvent: (Download) -> Unit,
            ) {
                downloads += tag to onEvent
            }
        }
    private val heard = mutableListOf<ModelState>()
    private val models = LanguageModels(port).also { it.onChange = { s -> heard += s } }
    private val ready get() = heard.count { it == ModelState.Ready }

    private fun ensure(l: DictationLanguage = Chinese) = models.ensure(l)

    @Test
    fun `English is ready without looking`() {
        ensure(English)
        assertEquals(1, ready)
        assertTrue(port.checks.isEmpty())
    }

    @Test
    fun `an installed model is looked for once, by the recognizer's own tag, then ready at once`() {
        ensure()
        assertEquals(ModelState.Checking, models.state.value)
        ensure() // a second tap meanwhile
        assertEquals(listOf("cmn-Hans-CN"), port.checks.map { it.first })
        port.checks.single().second(Support.Installed)
        assertEquals(ModelState.Ready, models.state.value)
        assertEquals(1, ready)
        ensure()
        assertEquals(1, port.checks.size)
        assertEquals(2, ready)
    }

    @Test
    fun `a missing model is downloaded once, with progress`() {
        ensure()
        port.checks.single().second(Support.Downloadable)
        assertEquals(ModelState.Downloading(null), models.state.value)
        val on = port.downloads.single().second
        on(Download.Progress(42))
        assertEquals(ModelState.Downloading(42), models.state.value)
        ensure()
        assertEquals(1 to 1, port.checks.size to port.downloads.size)
        on(Download.Done)
        assertEquals(ModelState.Ready, models.state.value)
        ensure()
        assertEquals(1, port.checks.size, "known now")
    }

    @Test
    fun `a failed or scheduled download, or a failed check, is looked at again on the next tap`() {
        ensure()
        port.checks.last().second(Support.Failed("NO_ANSWER"))
        assertEquals(ModelState.Failed("NO_ANSWER"), models.state.value)
        ensure()
        port.checks.last().second(Support.Downloadable)
        port.downloads.last().second(Download.Failed("NETWORK"))
        assertEquals(ModelState.Failed("NETWORK"), models.state.value)
        ensure()
        port.checks.last().second(Support.Downloadable)
        port.downloads.last().second(Download.Scheduled)
        assertEquals(ModelState.Scheduled, models.state.value)
        ensure()
        assertEquals(4, port.checks.size)
        assertEquals(0, ready)
    }

    @Test
    fun `a language the phone doesn't have stays unsupported`() {
        ensure()
        port.checks.single().second(Support.Unsupported)
        ensure()
        assertEquals(ModelState.Unsupported, models.state.value)
        assertEquals(1 to 0, port.checks.size to ready)
    }

    @Test
    fun `the state shown is the current language's, while the other one's download goes on`() {
        ensure()
        port.checks.single().second(Support.Downloadable)
        models.show(English)
        assertEquals(ModelState.Ready, models.state.value)
        port.downloads.single().second(Download.Progress(80))
        assertEquals(ModelState.Ready, models.state.value)
        models.show(Chinese)
        assertEquals(ModelState.Downloading(80), models.state.value)
    }

    @Test
    fun `a model the recognizer said is missing is looked for again`() {
        ensure()
        port.checks.last().second(Support.Installed)
        models.forget(Chinese)
        ensure()
        assertEquals(2, port.checks.size)
        models.forget(English)
        ensure(English)
        assertEquals(2, port.checks.size, "English is never looked for")
    }
}
