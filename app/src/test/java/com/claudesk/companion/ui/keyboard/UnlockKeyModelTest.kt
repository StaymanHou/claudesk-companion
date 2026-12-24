package com.claudesk.companion.ui.keyboard

import com.claudesk.companion.secrets.FlowEnd
import com.claudesk.companion.secrets.PromptOutcome
import com.claudesk.companion.secrets.SecurityLevel
import com.claudesk.companion.secrets.VaultState
import com.claudesk.companion.ui.password.PasswordSheetModel
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Unlock key's pure rules ([UnlockKeyModel]); its run is `unlock/UnlockFlowTest`'s. */
class UnlockKeyModelTest {
    @Test
    fun `the Unlock key - stored and ready unlocks, stored and not ready is disabled, empty or invalidated opens the sheet`() {
        val stored = VaultState.Stored(SecurityLevel.STRONGBOX, 0L)
        assertEquals(UnlockKeyView(true, UnlockKeyAction.Unlock), UnlockKeyModel.view(stored, linkReady = true, busy = false))
        assertEquals(UnlockKeyView(false, UnlockKeyAction.Unlock), UnlockKeyModel.view(stored, linkReady = false, busy = false))
        assertEquals(UnlockKeyView(false, UnlockKeyAction.Unlock), UnlockKeyModel.view(stored, linkReady = true, busy = true))
        for (s in listOf(VaultState.Empty, VaultState.Invalidated)) {
            assertEquals(UnlockKeyView(true, UnlockKeyAction.OpenSheet), UnlockKeyModel.view(s, linkReady = false, busy = false))
        }
        assertEquals(UnlockKeyView(false, null), UnlockKeyModel.view(null, linkReady = true, busy = false))
    }

    @Test
    fun `after a fully typed password the key offers Log in for 60 s, until other input or a link drop`() {
        val t = UnlockKeyModel.Typed(atMs = 1_000L, inputSeq = 7)
        assertTrue(UnlockKeyModel.loginOffered(t, nowMs = 1_000L, inputSeq = 7, linkReady = true))
        assertTrue(UnlockKeyModel.loginOffered(t, nowMs = 60_999L, inputSeq = 7, linkReady = true))
        assertFalse(UnlockKeyModel.loginOffered(t, nowMs = 61_000L, inputSeq = 7, linkReady = true), "the window ends at 60 s")
        assertFalse(UnlockKeyModel.loginOffered(t, nowMs = 2_000L, inputSeq = 8, linkReady = true), "other input ends it")
        assertFalse(UnlockKeyModel.loginOffered(t, nowMs = 2_000L, inputSeq = 7, linkReady = false), "a link drop ends it")
        assertFalse(UnlockKeyModel.loginOffered(null, nowMs = 2_000L, inputSeq = 7, linkReady = true))
    }

    @Test
    fun `the offered key reads Log in, otherwise Unlock`() {
        val stored = VaultState.Stored(SecurityLevel.STRONGBOX, 0L)
        val login = UnlockKeyModel.view(stored, linkReady = true, busy = false, loginOffered = true)
        assertEquals(UnlockKeyView(true, UnlockKeyAction.LogIn), login)
        assertEquals("⏎ Log in", UnlockKeyModel.label(login.action))
        assertEquals("Unlock", UnlockKeyModel.label(UnlockKeyModel.view(stored, linkReady = true, busy = false).action))
        assertEquals(
            UnlockKeyView(false, UnlockKeyAction.Unlock),
            UnlockKeyModel.view(stored, linkReady = true, busy = true, loginOffered = true),
            "a prompt already open wins",
        )
    }

    @Test
    fun `the Unlock key's lockout says so`() {
        assertEquals(
            PasswordSheetModel.LOCKOUT,
            UnlockKeyModel.endMessage(FlowEnd.PromptClosed(PromptOutcome.Lockout)),
        )
        assertNull(UnlockKeyModel.endMessage(FlowEnd.PromptClosed(PromptOutcome.Cancelled)))
    }
}
