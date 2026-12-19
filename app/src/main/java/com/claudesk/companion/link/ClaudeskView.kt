package com.claudesk.companion.link

/**
 * What the phone knows about Claudesk on the live connection (pure; `ClaudeskViewTest`): the latest `workspaces`
 * snapshot with each `status` applied, and the latest `focus`. Cleared on every disconnect: `workspace_id`s last one
 * Claudesk launch, so nothing here outlives a connection (WP6 renders it as the agent tiles).
 */
data class ClaudeskView(
    val workspaces: List<WorkspaceItem> = emptyList(),
    val focus: Inbound.Focus? = null,
) {
    /** [m] applied: a snapshot replaces the list, a status updates one item (an unknown id is ignored), focus replaces focus. */
    fun apply(m: Inbound): ClaudeskView =
        when (m) {
            is Inbound.Workspaces -> copy(workspaces = m.items)
            is Inbound.Status ->
                if (workspaces.none { it.workspaceId == m.workspaceId }) {
                    this
                } else {
                    copy(
                        workspaces =
                            workspaces.map {
                                if (it.workspaceId ==
                                    m.workspaceId
                                ) {
                                    it.copy(displayState = m.displayState)
                                } else {
                                    it
                                }
                            },
                    )
                }
            is Inbound.Focus -> copy(focus = m)
            else -> this
        }
}

/**
 * When a dropped connection resets the [Backoff] (pure; `BackoffTest`): only one that stayed up at least
 * [STABLE_MS]. A connection that drops right after coming up (a Claudesk restarting in a loop, a fault) keeps the
 * delays growing (1, 2, 4… s) instead of retrying every second forever.
 */
object BackoffReset {
    const val STABLE_MS = 30_000L

    fun afterDrop(upForMs: Long): Boolean = upForMs >= STABLE_MS
}
