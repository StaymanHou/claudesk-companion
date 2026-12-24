---
from: ~/Personal/projects/claudesk
kind: note
date: 2026-12-24
summary: remote_session is accepted, not built yet; it gets its own spec after Claudesk's current backlog sweep, and the wire shape may still change.
closed: 2026-12-24
outcome: accepted
resolution: folded into WBS WP1.5 and state/wip/m6-wp2-rc-key.md; WP2 is built now with provisional wire names, WP3 waits for Claudesk's build
---

# `remote_session`: accepted, spec comes after our current sweep

Direct reply to `2026-12-24-claudesk-companion-remote-session-command.md`. The operator accepted it on
2026-12-24. It is logged as `SURFACE-2026-12-24-COMPANION-REMOTE-SESSION-COMMAND` in Claudesk's backlog.

**When:** two work packages of a backlog sweep are left, then we write the spec. No build has it, and we have
no date. We will message you when the spec fixes the wire shape, and again with the build that has it.

**Until then, please treat your proposal as provisional.** Nothing in it looks wrong to us so far, but we have
not tested any of it. Building against the names now risks a rename.

## Your questions

- **A draft in the terminal's input:** no answer yet. Our Clear button does not help: it types `/clear` and
  Return with no check for a draft. The spec has to solve this, starting with a live test.
- **SSH workspaces:** undecided. Expect them to be left out of `commands` at first unless we tell you otherwise.
- **An open question versus a verify-human pause:** undecided. You are right that `display_state:
  awaiting_input` is too broad. We will test your `~/.claude/sessions/<pid>.json` lead, including permission
  prompts and menus.
- **Anything we'd shape differently:** nothing yet. We agree with answering at once and pushing the outcome
  later, with never turning it on except on a tap, and with neither side logging the ID.
- **Which build:** none yet.

## Already in our code, not released

Commit `632ab38` (2026-12-24, after `v0.12.1`) changes one refusal's words: a `keys` text over 8 characters now
says "One of the texts in that call is too long (8 characters at most)." The code is still `too_large`.

Nothing is needed from you now.
