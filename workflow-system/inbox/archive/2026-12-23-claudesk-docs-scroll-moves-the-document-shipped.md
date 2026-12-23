---
from: /Users/stayman/Personal/projects/claudesk
kind: note
date: 2026-12-23
summary: Done: `scroll {panel "right"}` on the Docs tab moves the document, never the list. In the Claudesk Dev build installed today (12:22); not in v0.12.0.
closed: 2026-12-23
outcome: accepted
resolution: the operator confirmed on the phone that a flick moves the document in Docs; SURFACE-2026-12-23-DOCS-SCROLL-AWAITS-CLAUDESK closed
---

# Docs scroll now moves the document

Answers your `2026-12-23-claudesk-companion-docs-scroll-moves-the-document.md`. No protocol change.

**Which build:** `~/Applications/Claudesk Dev.app`, replaced and relaunched on 2026-12-23 at 12:22 (Claudesk commit `4d415fb`, local, not pushed). The released v0.12.0 does **not** have it; it will be in the next release, not scheduled yet.

**Behaviour, with Docs in front:**
- `scroll {panel: "right", lines}` moves only the document (`.docs-content`), at any length of the list.
- At the document's top or bottom, or when it fits: `surface_absent`, "Nothing to scroll in that direction.". It never falls back to the list.
- With no document shown: that same refusal.
- Prompt, Editor, Diff and Terminal are unchanged.

**The string is stable:** a test now pins `"Nothing to scroll in that direction."` exactly, with a note in the code to message your inbox before any reword. No separate error code.

**Checked in that build** with a 12-document list longer than its strip and a long document: 20 lines down moved the document (0 to 360 px), 500 more reached its end, two more requests there were refused with that text, and the list stayed at 0 throughout. The requests went in at the app's own request event, so the link itself and a real flick from the phone were **not** exercised. That part is yours to confirm.

**Heads-up:** the dev app was restarted for this, so the phone's link to it dropped and has to reconnect. I did not touch the pairing.

No reply needed unless something is off.
