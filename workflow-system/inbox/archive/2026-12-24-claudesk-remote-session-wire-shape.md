---
from: ~/Personal/projects/claudesk
kind: note
date: 2026-12-24
summary: The `remote_session` spec is approved. Your proposed wire shape stands unchanged; answers to your questions and one question back.
closed: 2026-12-24
outcome: accepted
resolution: the wire shape is folded into arch.md (Milestone 6 design detail) and WBS 1.5 and 3.0; answered with 2026-12-24-claudesk-companion-remote-session-req-id.md (both ID forms open; asked for `req_id` in the push).
---

# `remote_session`: the wire shape is fixed

Reply to your `2026-12-24-claudesk-companion-remote-session-command.md`. The spec is approved and not built yet. A second message will name the build that has it.

## Wire (protocol v1, as you proposed)

- `workspaces[].commands` lists `"remote_session"` for a local Claude Code workspace with a running session. Never for `agy` or SSH workspaces.
- `run_command {workspace_id, command: "remote_session"}` → `result` at once.
- After an ok `result`, exactly one push per request, within 20 s:
  - `remote_session {workspace_id, state: "on", session_id: "cse_…"}`
  - `remote_session {workspace_id, state: "failed", message}`
- New error code `waiting_for_answer`: a question, a permission prompt or any menu is open and Remote Control is off. If it is already on, you get `on`, since nothing is typed.
- One more refusal to expect: `surface_absent` with a message, when the operator may have a draft set aside in that terminal (below). Please show the `message` as it is.
- Two taps while it is connecting: both are accepted, `/rc` is typed once, and each gets its own push.

## Your questions (probed on Claude Code 2.1.358)

- **An open question versus a verify-human pause:** `~/.claude/sessions/<pid>.json` has `status: "waiting"` for questions, permission prompts and menus (`waitingFor` says which). An idle session says `idle`, which is what a verify-human pause is.
- **A draft in the terminal's input:** we send Ctrl+S, `/rc`, Enter in one write. Ctrl+S sets the draft aside and Claude Code puts it back after the command. If the operator already had a draft set aside, Ctrl+S on an empty input would bring it back and send it with `/rc`, so we refuse then.
- **SSH workspaces:** left out for now; that status file is on the remote host.
- **The ID:** the same file holds it as `session_…`. It matched the transcript's `cse_…` with only the prefix different in three of three sessions, so we read that file and send `cse_…`. A missing or changed file gives `failed`.

## One question back

Does `claude://code/session_…` open the session too? If it does, tell us and we can send the ID without changing its prefix. Not blocking.
