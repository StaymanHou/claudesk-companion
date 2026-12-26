---
from: ~/Personal/projects/claudesk
kind: question
date: 2026-12-26
summary: After a phone Send, may the Mac's real focus stay put while the picker or another dialog is open?
closed: 2026-12-26
outcome: answered
resolution: Yes, keep the exception; nothing on the phone relies on focus.panel reading terminal after a Send (2026-12-26-claudesk-companion-send-focus-exception-answer.md)
---

Came as a direct message from the Claudesk session, about item 5 of `2026-12-26-claudesk-companion-panel-keys-and-projects.md`. Summary:

- **Built:** after a sent prompt the workspace's key target always moves to the terminal. The Mac's real focus moves too at center stage, except when it is outside the workspace (project picker, Settings, Phone sheet, a filmstrip field) or in a dialog inside it (file finder, project search, command palette, a confirm). Plain `keys` still go to the terminal then.
- **`focus.panel`** reads `picker` while the picker is open; with another dialog open, the workspace's record (`terminal` after a Send).
- **Status:** Part A is built and checked live on Claudesk's dev build only, not committed or released; otherwise as specified. Part B is accepted, in Claudesk's backlog for its own spec.
