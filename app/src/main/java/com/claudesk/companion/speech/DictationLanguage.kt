package com.claudesk.companion.speech

/**
 * A language Dictate listens in (M5 WP8). [tag] is the on-device recognizer's own name for it: both of the Pixel's
 * recognizers refuse `zh-CN` (M5 WP1).
 */
enum class DictationLanguage(
    val tag: String,
    /** As the key shows it. */
    val label: String,
    /** English also runs on the default recognizer when there is no on-device one; Chinese is on-device only. */
    val onDeviceOnly: Boolean,
) {
    English("en-US", "English", false),
    Chinese("cmn-Hans-CN", "中文", true),
    ;

    val other: DictationLanguage get() = if (this == English) Chinese else English

    companion object {
        fun of(tag: String?): DictationLanguage = entries.firstOrNull { it.tag == tag } ?: English
    }
}
