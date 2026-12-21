package com.claudesk.companion.companion

import com.claudesk.companion.hid.TextResult

/**
 * Companion's [ClaudeskActions] while M5 moves them onto the link (WP6–WP8): each call goes to exactly one carrier, and
 * a call on the link never falls back to HID (prior `companion-talks-to-claudesk-not-the-os`).
 * - **On the link (WP6 Phase 2):** the agent tiles, New workspace, Focus Claudesk.
 * - **Still HID until their WP:** tokens, ⏎, arrows and Esc (WP6 Phase 3); Dictate's focus/text and the swipe's
 *   ⌘↵ + ⌘⇧K (WP8, as one gesture: the protocol has no "show Docs"); the scroll strip (off; WP7).
 * Retires once nothing is left on HID (WP8): then [LinkClaudeskActions] is Companion's only `ClaudeskActions`.
 */
class CompanionActions(
    private val link: LinkClaudeskActions,
    private val hid: ClaudeskActions,
) : ClaudeskActions {
    override fun focusWorkspace(n: Int): Press = link.focusWorkspace(n)

    override fun newWorkspace(): Press = link.newWorkspace()

    override fun focusClaudesk(): Press = link.focusClaudesk()

    override fun focusPrompt(): Press = hid.focusPrompt()

    override fun deliverText(
        text: String,
        onResult: (TextResult) -> Unit,
    ) = hid.deliverText(text, onResult)

    override fun sendPrompt(): Press = hid.sendPrompt()

    override fun showDocs(): Press = hid.showDocs()

    override fun typeToken(token: Token): Press = hid.typeToken(token)

    override fun arrow(dir: Arrow): Press = hid.arrow(dir)

    override fun enter(): Press = hid.enter()

    override fun escape(): Press = hid.escape()

    override fun scrollSession(): ScrollSession = hid.scrollSession()
}
