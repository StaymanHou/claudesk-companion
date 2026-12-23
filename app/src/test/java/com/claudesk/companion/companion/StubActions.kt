package com.claudesk.companion.companion

import com.claudesk.companion.link.Command
import com.claudesk.companion.link.ScrollPanel
import com.claudesk.companion.speech.Delivery

/** A [ClaudeskActions] that sends nothing and reports every call by name to [r]; tests override what they need. */
open class StubActions(
    private val result: () -> Press = { Press.NotSent },
) : ClaudeskActions {
    open fun r(call: String): Press = result()

    override fun focusWorkspace(n: Int) = r("workspace $n")

    override fun newWorkspace() = r("newWorkspace")

    override fun deliverText(
        workspaceId: String,
        text: String,
        onResult: (Delivery) -> Unit,
    ) {
        r("deliver $workspaceId ${text.length}")
    }

    override fun sendPrompt(
        workspaceId: String?,
        onSent: (String) -> Unit,
    ) = r("sendPrompt ${workspaceId ?: "center"}").also { if (it.sent) onSent(workspaceId ?: "center") }

    override fun typeToken(token: Token) = r("token ${token.text}")

    override fun arrow(dir: Arrow) = r("arrow $dir")

    override fun enter() = r("enter")

    override fun escape() = r("escape")

    override fun focusClaudesk() = r("focusClaudesk")

    override fun runCommand(
        command: Command,
        on: String?,
    ) = r("command ${command.wire}" + if (on != null) " on $on" else "")

    override fun phrase(phrase: Phrase) = r("phrase ${phrase.text}")

    override fun scrollSession(panel: ScrollPanel): ScrollSession = ScrollSession.None
}
