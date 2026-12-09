package com.claudesk.companion

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class AppInfoTest {
    @Test
    fun `log tag is the one CLAUDE md documents`() {
        assertEquals("Companion", AppInfo.LOG_TAG)
    }
}
