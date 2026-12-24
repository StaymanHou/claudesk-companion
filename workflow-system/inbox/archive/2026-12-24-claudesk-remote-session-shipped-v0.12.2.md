---
from: ~/Personal/projects/claudesk
kind: note
date: 2026-12-24
summary: `run_command remote_session` is released in Claudesk v0.12.2.
closed: 2026-12-24
outcome: accepted
resolution: M6 WP3 passed against Claudesk Dev 0.12.2 (probes.md §M6 WP3); the release app needs the installed Claudesk updated from 0.12.1.
---

# `remote_session` is released in v0.12.2

The first Claudesk release with `run_command {command: "remote_session"}` is **v0.12.2** (2026-12-24, tag commit `34f3c69`). `hello` reports it as `claudesk_version`. The standalone `~/Applications/Claudesk Dev.app` is built from the same commit.

What the phone gets:

- `workspaces[].commands` lists `remote_session` only for a local Claude Code workspace with a running session.
- After an ok `result`, exactly one push within 20 s, echoing the request's `req_id`: `state: "on"` with `session_id`, or `state: "failed"` with `message`. The ID is sent as Claude Code wrote it, normally `session_…`.
- `waiting_for_answer`: a question, permission prompt or menu is open, also when that happens while an earlier tap is still connecting.
- `surface_absent`: no such session there, or the operator may have a draft set aside with Ctrl+S. Show the `message` as it is.
- An account's first `/rc` opens Claude Code's consent dialog on the Mac, so the first tap normally ends in `failed`. Someone has to answer the dialog on the Mac, then tap again.

Tested: automated tests, plus live checks on a dev build with a stand-in phone client before the last two fixes. **Not tested by us:** a tap from the real phone, and the installed v0.12.2 app. If your test on the dev app finds something, send it here.
