package com.claudesk.companion.companion

import com.claudesk.companion.hid.TextResult
import com.claudesk.companion.link.Command
import com.claudesk.companion.link.ScrollPanel

/**
 * Companion's [ClaudeskActions] while M5 moves them onto the link (WP6–WP8): each call goes to exactly one carrier, and
 * a call on the link never falls back to HID (prior `companion-talks-to-claudesk-not-the-os`).
 * - **On the link:** the agent tiles, New workspace, Focus Claudesk (WP6 Phase 2); tokens, ⏎, arrows and Esc as `keys`
 *   to the focused workspace (WP6 Phase 3); Clear, Restore, the short replies, the project picker and
 *   the scroll strip (WP7).
 * - **Still HID until their WP:** Dictate's focus/text and the swipe's ⌘↵ + ⌘⇧K (WP8, as one gesture: the protocol
 *   has no "show Docs").
 * Retires once nothing is left on HID (WP8): then [LinkClaudeskActions] is Companion's only `ClaudeskActions`.
 */
class CompanionActions(
    private val link: LinkClaudeskActions,
    private val hid: ClaudeskActions,
) : ClaudeskActions {
    override fun focusWorkspace(n: Int): Press = link.focusWorkspace(n)

    override fun newWorkspace(): Press = link.newWorkspace()

    override fun focusClaudesk(): Press = link.focusClaudesk()

    override fun runCommand(
        command: Command,
        on: String?,
    ): Press = link.runCommand(command, on)

    override fun phrase(phrase: Phrase): Press = link.phrase(phrase)

    override fun focusPrompt(): Press = hid.focusPrompt()

    override fun deliverText(
        text: String,
        onResult: (TextResult) -> Unit,
    ) = hid.deliverText(text, onResult)

    override fun sendPrompt(): Press = hid.sendPrompt()

    override fun showDocs(): Press = hid.showDocs()

    override fun typeToken(token: Token): Press = link.typeToken(token)

    override fun arrow(dir: Arrow): Press = link.arrow(dir)

    override fun enter(): Press = link.enter()

    override fun escape(): Press = link.escape()

    override fun scrollSession(panel: ScrollPanel): ScrollSession = link.scrollSession(panel)
}
