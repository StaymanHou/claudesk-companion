---
workflow: task
state: close (completed 2026-12-24)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Paydown WP7 — fixes the operator can see

**Workflow:** task
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
Small faults show in daily use: a quick arrow tap can vanish, Allow looks dead after it worked, a recognizer failure looks idle, and a few messages say the wrong thing.

## Context
- `workflow-system/product/paydown-2026-12-wbs.md` → WP7

## Work Tree

- [x] T1 KeyRepeat sends the first press on touch-down; Companion's workaround goes
- [x] T2 The Claudesk panel after Allow
- [x] T3 Dictate: an error tone (silence stays idle); a repeated swipe isn't counted
- [x] T4 Notices: typed Reconnect, a partial send, the notification title, the unreadable password

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete
- **Blocked:** none
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** each fix has a unit test, and the gate passes.
**Verification command:** `./scripts/verify-auto.sh`
**Expected result:** `verify-auto: OK`

## Verification Result

**Status:** PASS (off the phone)
**Date:** 2026-12-24
**Evidence:** `verify-auto: OK`. The first run failed one test, which caught a wrong change of mine (below).
**Notes:** `drive-keyboard.sh dry` gained a quick-tap case; it runs with WP8's phone check.

## Retrospect
- **What changed in our understanding:** the Pair again text's order is deliberate: the address code comes first so nobody unpairs by accident. The backlog's suggestion to reorder it was wrong, and the operator's approved text stays.
- **Assumptions that held:** Companion's touch-down fix was right for the keyboard row too.
- **Assumptions that were wrong:** not every recognizer "error" is one: silence reports as `NO_MATCH`.
- **Approach delta:** `KeyRepeat.during` now holds the fix, so Companion's workaround is gone.

**Closure notice:** Paydown WP7 is complete; it reaches the phone with the release build (WP10). Requester = operator, closure notice for self-record.
