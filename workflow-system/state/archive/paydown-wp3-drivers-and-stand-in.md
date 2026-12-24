---
workflow: task
state: close (completed 2026-12-24)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Paydown WP3 — device drivers and stand-in tests

**Workflow:** task
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
Several phone drivers can leave the phone or the Mac in a wrong state, or pass a check that saw nothing, and two stand-in tests fail now and then on a busy Mac.

## Context
- `workflow-system/product/paydown-2026-12-wbs.md` → WP3
- `scripts/lib-adb-guard.sh`, `scripts/lib-mac-focus.sh`, `probes/m2wp4/`, `probes/m2wp5/`, `probes/m3wp3/`, `probes/m3wp4/`, `probes/m5wp3/`

## Work Tree

- [x] T1 lib-adb-guard: pop-ups always restored; `log_mark` / `log_since`; one touch stream
- [x] T2 Drivers: greenlight first, clock marks, live-buffer reads, run-as failure, speed back to 1.00×
- [x] T3 check-ime-bridge: wait for the banner, exact mic key pinned, debug HID service stopped at exit
- [x] T4 Stand-in tests: wait for `got hello`, a longer pair wait
- [x] T5 Self-tests for all of it; the stand-in test repeated under load

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete
- **Blocked:** none
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** the self-tests reproduce each fixed fault against a stub phone, and the gate and the full guard suite pass.
**Verification command:** `./scripts/verify-auto.sh`; `bash probes/test-check-probes.sh`
**Expected result:** exit 0 for both

## Verification Result

**Status:** PASS (off the phone)
**Date:** 2026-12-24
**Evidence:** `verify-auto: OK`; `108 passed, 0 failed`. New cases: a trap set after the last guard, a cleanup that calls guard, a subshell, a bad log mark, and `mac`/`launch` without the greenlight.
**Notes:** the drivers themselves have not been run on the phone yet. That run is batched with WP8's device check, with the operator's OK.

## Retrospect
- **What changed in our understanding:** the pairing flake is not the short pair wait: it also hit a case with the default wait.
- **Assumptions that held:** the lib's waits count tries, so a stub sleep is safe in tests.
- **Assumptions that were wrong:** `$RANDOM` with a fixed seed repeats in every `$(…)`.
- **Approach delta:** the stand-in test was split into groups (54 s to 24 s), and the flake finding stays open, reworded.

**Closure notice:** Paydown WP3 is complete except for the phone run. Requester = operator, closure notice for self-record.
