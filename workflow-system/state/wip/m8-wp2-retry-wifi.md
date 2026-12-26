---
drive_mode: autopilot
---

# Feature: M8 WP2 — Retry Wi-Fi whenever Claudesk can't be reached

**Workflow:** feature
**State:** ship (complete)
**Created:** 2026-12-26
**Backlog item:** SURFACE-2026-12-25-LINK-RETRY-WIFI-WHEN-UNREACHABLE

## Problem Statement
When Claudesk can't be reached on Wi-Fi, the strip offers Scan code and Use tailnet, while Wi-Fi is retried with a growing pause (up to 30 s). The operator wants to try again at once. `LinkHub.retryWifi()` does that already, but the strip offers it only after the tailnet has failed. [Updated 2026-12-26: the operator wants the line on one row like the Bluetooth row, the rest in a menu.] The line keeps one button, Retry Wi-Fi; Scan code and Use tailnet move to the Claudesk panel. Design: `arch.md` → "Milestone 8 design detail" → Link line. Phone only; no 3rd party.

## Work Tree

- [x] Phase 1: Retry Wi-Fi on the link line
  **Observable outcomes:**
  - CLI: `LinkViewTest` passes with: `AskLeg` → Retry Wi-Fi; grant missing → Allow; tailnet failed → Retry Wi-Fi; `ClaudeskPanelModelTest`: the panel offers Scan code and Use tailnet (the last only with a tailnet address); `./scripts/verify-auto.sh` exits 0
  - CLI (Pixel, debug build, the operator's pairing set aside and put back): with the link pointed at an unreachable address, the link line is one row (text, Retry Wi-Fi, Claudesk) and the Claudesk panel offers Scan code and Use tailnet; `check-ui-safe-area.sh` exits 0; a screenshot at the largest font size shows no clipped label
  - CLI (Pixel): a tap on Retry Wi-Fi logs `link: leg choice=retry_wifi`, and a new Wi-Fi round starts without waiting for the backoff
  **Alignment questions:**
  - none
  - [x] P1.1 `LinkView.actions: List<StripAction>` in place of `action` / `action2`; `linkView` rules; `LinkViewTest` (superseded by P1.3: one `action`)
  - [x] P1.2 `ConnectionStrip`: draw the list in order; its own line whenever Wi-Fi is being asked about; wraps rather than clips (superseded by P1.3)
  - [x] verify-auto (gate OK, 40 s, 2026-12-26)
  - [x] P1.3 one-row line; Scan code and Use tailnet in the Claudesk panel (P1.verify-human.2)
  - [x] verify-self (on the Pixel, 2026-12-26; run directly with the driver, not by the runner subagent, so one session held the phone, as in M6 WP2) — evidence: `probes/m5wp6/drive-companion-link.sh retry probes/m5wp6/run-2026-12-26-m8wp2-b` → exit 0, 0 failed (after P1.3)
    - [x] one row, as tall as the Bluetooth line, at the operator's font size, also when the tailnet didn't answer; the panel offers Scan code and Use tailnet, and the latter works — evidence: the driver's `one row`, `panel` and `tailnet=failed` checks; safe area OK; screenshots looked at. The four-button panel first opened half-way with Unpair under the gesture bar; it now opens fully (checked)
    - [x] a tap tries at once — evidence: `leg choice=retry_wifi`, new Wi-Fi try 0.01 s later (background tries 8 s apart), up on Wi-Fi with the stand-in; the tailnet never tried
  - [x] verify-human (operator, 2026-12-26)
    - [x] P1.verify-human.1 the strip as it looks and works on the phone (operator, 2026-12-26: good)
    - [x] P1.verify-human.2 the link line fits one row like the Bluetooth row (operator, 2026-12-26: move things into a menu if needed); rebuilt, operator 2026-12-26: good
  - [x] verify-codify — `LinkViewTest` + `ClaudeskPanelModelTest` (rules), `drive-companion-link.sh retry` (the real strip and panel), its self-test
    Test scope: full — last phase. Gate OK (1080 unit tests, 0 failed); `probes/test-check-probes.sh` 139 passed, 1 failed: the known `m5wp1/test-drive-link.sh` (SURFACE-2026-12-26-M5WP1-DRIVE-LINK-SELFTEST-MOBILE-DATA)

## Current Node
- **Path:** Feature > review-quality
- **Active scope:** review-quality
- **Blocked:** none
- **Unvisited:** none
- **Open discoveries:** key rows crushed at the largest font size (backlog)

## Discoveries
- [SURFACED-2026-12-26] Phase 1 — SURFACE-2026-12-26-COMPANION-KEYS-CRUSHED-AT-LARGEST-FONT: at font size 2.0 the Companion token, phrase and arrow rows shrink to slivers.
