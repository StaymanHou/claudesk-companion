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

## Code-quality findings — wp1-phone-bt-keyboard-probe (2026-12-07)
- **Pointer:** 6 findings (1 MAJOR: hygiene scan narrower than the no-real-names convention; 5 MINOR: fail-open name sources, Tailscale names, diff-corpus substitution tag, usage exit code, malformed-baseline handling) in [`workflow-system/state/backlog-quality-findings.md`](backlog-quality-findings.md)
- **Priority:** medium (MAJOR), low (rest)
- **Status:** pending
- **Pickup shape:** one small task before WP3/WP4 reuse `probes/check-probes.sh` and `diff-corpus.sh`; each finding names its file:line and a suggested fix.
