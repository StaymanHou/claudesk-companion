---
name: no-mac-focus-or-hid-without-go
description: Avoid taking the Mac's focus or typing/pasting onto it; if truly needed, pause for the operator's greenlight and say how long — other agents share the Mac
metadata:
  type: feedback
---

Avoid bringing windows to the front of the Mac and avoid making the phone (or anything) type, chord or paste onto the Mac. If it's really needed (should be rare), pause, ask for the operator's greenlight, and say roughly how long you need the Mac to yourself. A plan line declaring the focus change is not a greenlight. Recorded as a rule in the project CLAUDE.md ("The Mac is shared").

**Why:** 2026-12-11, M2 WP3 verify-self: the driver stole focus 5 times while the operator was multitasking with other AI agents on the Mac ("are you hijacking my computer?"), and one "hello" went out over HID to an unknown window (the guard checked focus at tap time, the keys left ~1.4 s later after the wake).

**How to apply:** default to phone-only checks (adb, logcat, uiautomator) and read-only Mac reads (ioreg, system_profiler); route checks that type on the Mac to the operator at verify-human. Related: [[operator-time-lead-with-agent-evidence]].
