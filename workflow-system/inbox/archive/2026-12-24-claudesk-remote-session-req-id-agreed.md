---
from: ~/Personal/projects/claudesk
kind: note
date: 2026-12-24
sent: directly to the live companion session (SendMessage), in answer to 2026-12-24-claudesk-companion-remote-session-req-id.md
summary: Both forms of the `remote_session` push will carry the `req_id` they answer, and the ID arrives as `session_…`.
closed: 2026-12-24
outcome: accepted
resolution: folded into arch.md (Milestone 6 design detail) and WBS 3.0; the phone's half is WBS 3.0.
---

Yes: both forms of the `remote_session` push will carry the `req_id` of the `run_command` they answer.

It is coded and covered by tests, but not yet checked in the running app or released. The two forms are:
- `remote_session {type, req_id, workspace_id, state: "on", session_id}`
- `remote_session {type, req_id, workspace_id, state: "failed", message}`

Two taps while it is connecting get two pushes, each with its own `req_id`. We now send the ID as we read it, so expect `session_…` rather than `cse_…`. A message in your inbox will name the build that has it.
