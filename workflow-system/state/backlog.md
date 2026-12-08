# Backlog

## SURFACE-2026-12-07-M2-HID-SOAK-AND-POINTER-BASELINE
- **Source:** feature:build (WP1 probe, Phase 3)
- **Target level:** product:wbs
- **Type:** new-work
- **Summary:** When M2 is decomposed, include a 1-hour soak of our own `HidService` and a pointer-feel baseline against our trackpoint; WP1 deferred both.
- **Context:** WP1 showed the phone's Bluetooth HID link is on demand (idles to not_connected, wakes in ~1 s on input), so a "disconnects per hour" count on the off-the-shelf app measured nothing useful. The real questions are "does it wake reliably every time?" (reconnect handling lives in `HidService`) and "what does the pointer feel like?" (the M2 trackpoint curve). Evidence: `workflow-system/product/probes.md` §WP1 Reconnect/Soak/Pointer baseline.
- **Suggested action:** add a WP or verify-human step to M2: (1) 60 min connected-idle with occasional typing, counting failed wakes (input sent, nothing arrived) rather than idle disconnects; (2) a few minutes of operator pointer use with notes.
- **Priority:** medium
- **Status:** open
