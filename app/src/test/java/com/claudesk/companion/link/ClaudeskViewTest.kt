package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClaudeskViewTest {
    private fun item(
        id: String,
        name: String,
        state: DisplayState = DisplayState.Idle,
    ) = WorkspaceItem(1, id, name, state, remote = false, agent = "claude", commands = emptySet())

    private val snap = Inbound.Workspaces(listOf(item("ws-1", "alpha"), item("ws-2", "beta", DisplayState.Running)))

    @Test
    fun `a snapshot replaces the list, a status updates one item`() {
        val v = ClaudeskView().apply(snap).apply(Inbound.Status("ws-2", DisplayState.AwaitingInput, null))
        assertEquals(listOf(DisplayState.Idle, DisplayState.AwaitingInput), v.workspaces.map { it.displayState })
    }

    @Test
    fun `a status for an id not in the snapshot is ignored`() {
        val v = ClaudeskView().apply(snap)
        assertSame(v, v.apply(Inbound.Status("ws-9", DisplayState.Running, null)))
    }

    @Test
    fun `a new snapshot after a Claudesk restart drops the old ids entirely`() {
        val before = ClaudeskView().apply(snap)
        val after = before.apply(Inbound.Workspaces(listOf(item("ws-1", "beta"))))
        assertEquals(listOf("beta"), after.workspaces.map { it.name })
        assertFalse(after.workspaces.any { it.name == "alpha" })
    }

    @Test
    fun `focus replaces focus, other messages change nothing`() {
        val f = Inbound.Focus(claudeskActive = false, workspaceId = "ws-2", panel = Panel.Prompt)
        val v = ClaudeskView().apply(snap).apply(f)
        assertEquals(f, v.focus)
        assertSame(v, v.apply(Inbound.Ping))
        assertSame(v, v.apply(Inbound.Result("r1", true, null)))
    }

    @Test
    fun `the backoff resets only after a connection that stayed up 30 s`() {
        assertFalse(BackoffReset.afterDrop(1_000))
        assertFalse(BackoffReset.afterDrop(29_999))
        assertTrue(BackoffReset.afterDrop(30_000))
    }
}
