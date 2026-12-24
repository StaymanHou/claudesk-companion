---
workflow: task
state: close (completed 2026-12-24)
created: 2026-12-24
docs-only: false
drive_mode: autopilot
---

# Task: Fix the four minor review findings on the RC key

**Workflow:** task
**State:** close (completed 2026-12-24)
**Created:** 2026-12-24

## Problem Statement
Four minor findings from the M6 WP2 review are open; the first can close a healthy link when opening the Claude app throws.

## Context
- `workflow-system/state/backlog-quality-findings.md` → m6-wp2-rc-key (four findings), stub in `backlog.md`
- `link/LinkEngine.kt` (`onLine`, `settle`), `companion/SessionHandoff.kt`, `companion/LinkClaudeskActions.kt`, `probes/m6wp2/drive-rc.sh`

## Work Tree

- [x] T1 Guard the push listener as `settle` does; an opener that throws gives a notice; tests for both
- [x] T2 `opener` and `timer` are required parameters
- [x] T3 `onLinkDown` reads its state in one block
- [x] T4 The driver's session-ID check removes the known word, not the line; self-test case

## Current Node
- **Path:** Task > closed
- **Active scope:** all complete, ready for close
- **Blocked:** none
- **Open discoveries:** none

## Discoveries

## Verification Observable

**Observable:** a push listener or an opener that throws costs neither the link nor the operator's notice, and the driver's log check finds an ID on a `session_restore` line.
**Verification command:** `./scripts/verify-auto.sh`; `bash probes/m6wp2/test-drive-rc.sh`; the two new tests again with the fixes taken out
**Expected result:** the gate and the self-test pass; without the fixes exactly the two new tests fail

## Verification Result

**Status:** PASS
**Date:** 2026-12-24
**Evidence:** `verify-auto: OK`; `test-drive-rc: 33 passed, 0 failed`; with the fixes taken out `54 tests completed, 2 failed` (the two new ones), then restored.
**Notes:** JVM and self-test evidence. The RC driver's run on the phone follows with the other phone checks. T2 and T3 are covered by the compiler and the existing link-drop test.

## Retrospect
- **What changed in our understanding:** guarding the listener alone keeps the link but not the notice: the wait has already ended when the app is opened, so the opener needed its own catch.
- **Assumptions that held:** the four fixes were independent and small.
- **Assumptions that were wrong:** none.
- **Approach delta:** the link-drop fix reads the flag after ending the wait, which needs no threading contract; the review had offered one block or a stated contract.
