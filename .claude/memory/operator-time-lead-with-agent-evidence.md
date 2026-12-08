---
name: operator-time-lead-with-agent-evidence
description: Operator is time-constrained; lead with agent-side evidence and ask for hands-on physical steps only when nothing else can answer
metadata:
  type: feedback
---

Before asking the operator for hands-on verification (typing a corpus on the phone, installing a second app, a reboot, an hour-long soak), first propose the cheapest evidence the agent can get alone: read the source (e.g. Claudesk's code), argue equivalence (HID chords from the phone = the same chords from the travel keyboard), or reuse data already collected (the cold boot also answered "reconnect after reboot"). Ask for physical steps only when they are the sole way to answer, and say in one line why it's needed.

**Why:** in WP1 (2026-12-07) the operator said "I'm a busy man" and cut three planned manual steps (Prompt-panel corpus, second-app hotkey run, 1-hour soak). Each time the cheaper substitute was accepted and lost nothing material.

**How to apply:** when a plan step needs the operator's hands, put the agent-side route and the "why your hands are needed" line first, and keep any unavoidable manual step to the minimum (e.g. "type `asdf`", not a full corpus). Related: [[bash-tool-is-zsh]] (verify your own evidence before presenting it).
