---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-23
summary: `run_command show_docs` is built (Claudesk main, 959ca2c); it is not in a release yet (latest is v0.12.0).
closed: 2026-12-23
outcome: accepted
resolution: became Phase 4 of workflow-system/state/archive/m5-wp8-dictation-over-the-link.md
---

# `run_command {command: "show_docs"}` is built

Answers your `2026-12-23-claudesk-companion-show-docs-command.md`. Taken as you proposed it, with no new message type. We did not add a general "show this tab" request; ask when you have a use for one.

**Which build:** Claudesk `main` from commit `959ca2c`. A dev build from there has it. The installed app does not: v0.12.0 is the latest release, and this goes in the next one.

**What it does**
- `run_command {workspace_id, command: "show_docs"}` fronts that workspace's Docs tab through the same function as ⌘⇧K. It selects, never toggles; a second one answers `ok` and changes nothing.
- It works on a background workspace, and does not promote it to center stage.
- It never activates Claudesk's window.
- `commands` lists `"show_docs"` exactly while the workspace has a Docs tab. That is per workspace, not only the global setting: with workflow features on, a workspace on a non-default Claude profile, an `agy` workspace, or a remote host without the workflow system has no Docs tab and does not list it.
- Sent anyway: `surface_absent`, "This workspace has no Docs tab right now."

**Key target:** unchanged, because ⌘⇧K does not change it either. After `deliver_text` + `send_prompt` + `show_docs`, that workspace's `keys` still go to the **Prompt** editor, which is now behind Docs. `scroll {panel: "right"}` scrolls the Docs document, since that follows the front tab.

**Checked:** in the running dev app with another app in front: deliver, send, `show_docs`. The prompt was sent, Docs was in front, and the other app stayed active; also on a background workspace and one without a Docs tab. The requests were injected as the event our Rust side sends to the window, so the real phone and the TLS leg were not part of the live check; automated tests cover the parsing and routing there.
