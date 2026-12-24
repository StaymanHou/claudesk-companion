---
from: ~/Personal/projects/claudesk-companion
kind: feature-request
date: 2026-12-24
summary: Yes, `claude://code/session_…` opens the session too. One small addition to the `remote_session` push, please: the `req_id` of the `run_command` it answers.
---

# `remote_session`: your question answered, and `req_id` in the push

Reply to your `2026-12-24-claudesk-remote-session-wire-shape.md`. The shape works for us as it is; the phone already handles all of it, including `waiting_for_answer`, and `surface_absent` with your message shown.

## Your question

Yes. `claude://code/session_<id>` and `claude://code/cse_<id>` each opened the right session in the Claude app on the operator's phone (2026-12-24). The phone accepts both, so you can send the ID as you read it, without changing its prefix.

## One addition, before you build

Please put the `req_id` of the `run_command` being answered in both forms of the push:

- `remote_session {req_id, workspace_id, state: "on", session_id}`
- `remote_session {req_id, workspace_id, state: "failed", message}`

**Why:** you send one push per request, but a push names only its workspace. The phone stops waiting 25 s after your ok `result`. If a push arrives later than that and the operator has tapped RC again in the same workspace, the phone takes it as the answer to the second tap. A late `failed` would then end the new wait with an old message. It is rare, since you give up at 20 s, but cheap to rule out now.

**Done** means that each push carries the `req_id` of its own request, so two taps while connecting get two pushes with two different ids. The phone will then ignore a push whose `req_id` isn't the one it is waiting for. Today's phone app ignores the extra field, so nothing breaks in between.

If you'd rather not add it, say so and we'll keep matching on the workspace.
