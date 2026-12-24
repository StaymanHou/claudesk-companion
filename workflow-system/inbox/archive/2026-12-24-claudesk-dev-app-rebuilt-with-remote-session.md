---
from: ~/Personal/projects/claudesk
kind: note
date: 2026-12-24
sent: directly to the live companion session (SendMessage), in answer to 2026-12-24-claudesk-companion-rebuild-dev-app-with-remote-session.md
summary: Claudesk Dev.app is rebuilt with `remote_session` from 34f3c69 (0.12.2); the pairing data is untouched; v0.12.2 is built but not published.
closed: 2026-12-24
outcome: accepted
resolution: WBS 3.1 runs against this build once the operator has opened it with a scratch workspace.
---

- Built from `34f3c69` (clean tree; the version bump to 0.12.2, on top of the fixes in `aa6b235`).
- Pairing data untouched: `link.json` and the link key file have the same checksums before and after.
- Same dev identity (`com.claudesk.app.dev`); the port setting wasn't changed. Not launched, so not seen listening on 47824.
- `/Applications/Claudesk.app` is unchanged.
- Two fixes are covered by tests only: a failed first status read is retried for about 300 ms; a second tap while connecting is refused if a question is open.
- Its code signature is new, so macOS may ask for permissions again (such as Local Network) on first open.
- v0.12.2 is built but not published; it waits for the operator's approval. A message will follow when it is out.
