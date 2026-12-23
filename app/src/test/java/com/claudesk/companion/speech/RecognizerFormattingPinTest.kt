package com.claudesk.companion.speech

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertTrue

/**
 * M4 WP9: dictation's punctuation comes from the on-device recognizer's formatting (`probes.md` §M4 WP9; operator,
 * 2026-12-18: "good enough, keep it"). `AndroidRecognizer` builds a platform `Intent`, which a JVM test can't
 * construct, so the extra is pinned in its source: dropping it would silently bring back unpunctuated prompts.
 */
class RecognizerFormattingPinTest {
    private val source = File("src/main/java/com/claudesk/companion/speech/AndroidRecognizer.kt").readText()

    @Test
    fun `the recognizer intent asks for formatting at quality`() {
        assertTrue(
            ".putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)" in source,
            "AndroidRecognizer must set EXTRA_ENABLE_FORMATTING = FORMATTING_OPTIMIZE_QUALITY",
        )
    }

    @Test
    fun `it listens in the language it is given, by the recognizer's own tag (M5 WP8)`() {
        assertTrue(".putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)" in source)
        assertTrue(DictationLanguage.Chinese.tag == "cmn-Hans-CN", "both recognizers refuse zh-CN (M5 WP1)")
    }

    @Test
    fun `and still no biasing strings (WP2) or spoken-punctuation fixups (WP9 probe)`() {
        assertTrue("EXTRA_BIASING_STRINGS" !in source)
        assertTrue(VocabularyFixups.LIST.none { it.heard in setOf("comma", "period", "full stop", "question mark") })
    }
}
