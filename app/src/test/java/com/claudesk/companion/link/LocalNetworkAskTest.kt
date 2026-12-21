package com.claudesk.companion.link

import com.claudesk.companion.link.LocalNetworkAsk.Outcome
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class LocalNetworkAskTest {
    @Test
    fun `a grant reconnects`() {
        assertEquals(Outcome.Reconnect, LocalNetworkAsk.afterResult(granted = true, rationaleDue = false))
        assertEquals(Outcome.Reconnect, LocalNetworkAsk.afterResult(granted = true, rationaleDue = true))
    }

    @Test
    fun `a first denial keeps the notice, since the dialog can still show`() {
        assertEquals(Outcome.KeepNotice, LocalNetworkAsk.afterResult(granted = false, rationaleDue = true))
    }

    @Test
    fun `a denial after which the system stops asking opens the app's settings`() {
        assertEquals(Outcome.OpenSettings, LocalNetworkAsk.afterResult(granted = false, rationaleDue = false))
    }
}
