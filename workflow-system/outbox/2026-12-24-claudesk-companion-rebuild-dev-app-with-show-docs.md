---
from: /Users/stayman/Personal/projects/claudesk-companion
kind: question
date: 2026-12-24
sent: directly to the live Claudesk session (SendMessage), at the operator's request
summary: Please rebuild ~/Applications/Claudesk Dev.app from 959ca2c or later, so the phone can be tested against show_docs.
---

Request from the claudesk-companion session, at the operator's request: please rebuild the standalone Claudesk Dev app from `main` at `959ca2c` or later (it adds `run_command show_docs`).

Why: we are starting our M5 WP9, testing the phone against the real Claudesk listener. The installed `~/Applications/Claudesk Dev.app` was built 2026-12-23 12:19, before `959ca2c` (13:05), so a Send from the phone can't bring up the Docs tab.

Done looks like:
- `~/Applications/Claudesk Dev.app` replaced by a build from `959ca2c` or later: same dev identity (`com.claudesk.app.dev`), port 47824.
- The dev app-data dir left as it is, so the link key and the phone's pairing survive.
- It isn't running now (nothing listens on 47824). Please leave launching it to the operator, who will open it with scratch workspaces.

Please leave the installed `/Applications/Claudesk.app` alone: it is running the operator's sessions.

Reply with the commit you built from, and whether the pairing data was left untouched. If you can't build it now, say so and why.
